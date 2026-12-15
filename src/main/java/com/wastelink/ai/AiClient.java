package com.wastelink.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wastelink.common.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 调用兼容 OpenAI 对话接口（POST {baseUrl}/chat/completions）的大模型。
 * DeepSeek、通义千问（兼容模式）、Kimi、智谱、豆包等都提供这种接口，接一家新模型只需在后台填地址、模型名和密钥。
 */
@Component
public class AiClient {
    private static final Logger log = LoggerFactory.getLogger(AiClient.class);

    public record Message(String role, String content) {
        public static Message system(String text) {
            return new Message("system", text);
        }

        public static Message user(String text) {
            return new Message("user", text);
        }
    }

    private final AiModelRepository models;
    private final AiKeyCipher cipher;
    private final ObjectMapper om;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public AiClient(AiModelRepository models, AiKeyCipher cipher, ObjectMapper om,
                    org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.models = models;
        this.cipher = cipher;
        this.om = om;
        this.jdbc = jdbc;
    }

    /** 按用途调用平台选定的模型 */
    public String chat(AiFeature feature, List<Message> messages) {
        return chat(modelFor(feature), messages);
    }

    public AiModel modelFor(AiFeature feature) {
        Long id = jdbc.query("SELECT model_id FROM ai_feature WHERE feature = ?",
                rs -> rs.next() ? (Long) rs.getObject(1, Long.class) : null, feature.name());
        AiModel m = id == null ? null : models.findById(id).orElse(null);
        if (m == null || !m.isEnabled()) {
            throw BizException.badRequest("平台还没有为“" + feature.label() + "”配置可用的 AI 模型，请联系平台管理员");
        }
        return m;
    }

    public String chat(AiModel m, List<Message> messages) {
        if (m.getApiKeyEnc() == null) {
            throw BizException.badRequest("模型“" + m.getName() + "”还没有填写 API 密钥");
        }
        String key = cipher.decrypt(m.getApiKeyEnc());
        String body;
        try {
            body = om.writeValueAsString(Map.of("model", m.getModelName(), "messages", messages,
                    "temperature", 0.3, "stream", false));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(chatUrl(m.getBaseUrl())))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + key)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> res;
        try {
            res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.net.http.HttpTimeoutException e) {
            throw unavailable(m, "响应超时");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(m, "请求被中断");
        } catch (Exception e) {
            log.warn("调用模型 {} 失败", m.getName(), e);
            throw unavailable(m, "连不上模型服务，请检查接口地址和服务器网络");
        }
        JsonNode json;
        try {
            json = om.readTree(res.body());
        } catch (Exception e) {
            json = null;
        }
        if (res.statusCode() != 200) {
            String detail = json == null ? null : json.at("/error/message").asText(null);
            String why = switch (res.statusCode()) {
                case 401, 403 -> "API 密钥无效或没有权限";
                case 404 -> "接口地址或模型名不对";
                case 429 -> "调用太频繁或额度用完";
                default -> "模型服务返回错误 " + res.statusCode();
            };
            log.warn("模型 {} 返回 {}：{}", m.getName(), res.statusCode(), res.body());
            throw unavailable(m, detail == null ? why : why + "（" + truncate(detail, 120) + "）");
        }
        String text = json == null ? null : json.at("/choices/0/message/content").asText(null);
        if (text == null) {
            throw unavailable(m, "返回内容格式不对，确认它兼容 OpenAI 对话接口");
        }
        return text.trim();
    }

    static String chatUrl(String baseUrl) {
        String b = baseUrl.trim().replaceAll("/+$", "");
        return b.endsWith("/chat/completions") ? b : b + "/chat/completions";
    }

    private static BizException unavailable(AiModel m, String why) {
        return new BizException(HttpStatus.BAD_GATEWAY, "AI 模型“" + m.getName() + "”调用失败：" + why);
    }

    private static String truncate(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }
}
