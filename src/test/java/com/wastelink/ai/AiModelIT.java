package com.wastelink.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.wastelink.TestDbConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** 平台配置 AI 模型：密钥加密不回显、按用途选模型、调用兼容 OpenAI 的接口（用本地假服务代替真实模型）。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestDbConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AiModelIT {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper om;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AiClient client;

    HttpServer fake;
    String baseUrl;
    final AtomicReference<String> lastBody = new AtomicReference<>();

    @BeforeAll
    void startFakeModel() throws Exception {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/v1/chat/completions", ex -> {
            lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            boolean ok = "Bearer sk-test-1234".equals(ex.getRequestHeaders().getFirst("Authorization"));
            String body = ok ? "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\" 连接成功 \"}}]}"
                    : "{\"error\":{\"message\":\"Incorrect API key\"}}";
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(ok ? 200 : 401, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        fake.start();
        baseUrl = "http://127.0.0.1:" + fake.getAddress().getPort() + "/v1/";
    }

    @AfterAll
    void stop() {
        fake.stop(0);
    }

    JsonNode call(MockHttpServletRequestBuilder req, String token, Object body, int expect) throws Exception {
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(body));
        }
        var res = mvc.perform(req).andReturn().getResponse();
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as(text).isEqualTo(expect);
        return om.readTree(text);
    }

    JsonNode ok(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        return call(req, token, body, 200).get("data");
    }

    Map<String, Object> model(String name, String key, boolean vision, boolean enabled) {
        var m = new java.util.HashMap<String, Object>();
        m.put("name", name);
        m.put("baseUrl", baseUrl);
        m.put("modelName", "deepseek-chat");
        m.put("apiKey", key);
        m.put("vision", vision);
        m.put("enabled", enabled);
        return m;
    }

    @Test
    void 平台统一配置模型_按用途选用_密钥加密不回显() throws Exception {
        String admin = ok(post("/api/auth/login"), null, Map.of("username", "admin", "password", "admin-test-pass"))
                .get("token").asText();

        // 用途未配置时不能调用
        assertThat(ok(get("/api/admin/ai/features"), admin, null)).hasSize(AiFeature.values().length);
        try {
            client.chat(AiFeature.REPORT_WRITING, List.of(AiClient.Message.user("你好")));
            throw new AssertionError("应当报错");
        } catch (com.wastelink.common.BizException e) {
            assertThat(e.getMessage()).contains("还没有为“报告分析文字”配置");
        }

        // 地址格式校验
        var bad = model("坏地址", "sk-x", false, true);
        bad.put("baseUrl", "ftp://x");
        call(post("/api/admin/ai/models"), admin, bad, 400);

        JsonNode m = ok(post("/api/admin/ai/models"), admin, model("DeepSeek", "sk-test-1234", false, true));
        long id = m.get("id").asLong();
        assertThat(m.get("baseUrl").asText()).doesNotEndWith("/");
        assertThat(m.get("keyHint").asText()).isEqualTo("****1234");
        assertThat(m.toString()).doesNotContain("sk-test");
        // 数据库里是密文
        String enc = jdbc.queryForObject("SELECT api_key_enc FROM ai_model WHERE id = ?", String.class, id);
        assertThat(enc).doesNotContain("sk-test");

        // 测试连通：请求带上模型名和密钥，回复去掉首尾空白
        JsonNode t = ok(post("/api/admin/ai/models/" + id + "/test"), admin, null);
        assertThat(t.get("reply").asText()).isEqualTo("连接成功");
        assertThat(lastBody.get()).contains("\"model\":\"deepseek-chat\"");

        // 修改时密钥留空保持原样；填错密钥时测试失败并给出中文原因
        var keep = model("DeepSeek 对话", "", false, true);
        assertThat(ok(put("/api/admin/ai/models/" + id), admin, keep).get("keyHint").asText()).isEqualTo("****1234");
        long wrong = ok(post("/api/admin/ai/models"), admin, model("错密钥", "sk-wrong-9999", false, true)).get("id").asLong();
        JsonNode err = call(post("/api/admin/ai/models/" + wrong + "/test"), admin, null, 502);
        assertThat(err.get("message").asText()).contains("API 密钥无效");

        // 检测报告识别需要能看图片的模型
        call(put("/api/admin/ai/features/REPORT_OCR"), admin, Map.of("modelId", id), 400);
        ok(put("/api/admin/ai/features/REPORT_WRITING"), admin, Map.of("modelId", id));
        assertThat(client.chat(AiFeature.REPORT_WRITING, List.of(AiClient.Message.user("你好")))).isEqualTo("连接成功");

        // 正在使用的模型不能删除、不能停用
        call(delete("/api/admin/ai/models/" + id), admin, null, 400);
        call(put("/api/admin/ai/models/" + id), admin, model("DeepSeek 对话", "", false, false), 400);
        JsonNode list = ok(get("/api/admin/ai/models"), admin, null);
        assertThat(list.get(0).get("usedFor").asText()).isEqualTo("报告分析文字");

        // 换成不用后可以删除
        var none = new java.util.HashMap<String, Object>();
        none.put("modelId", null);
        ok(put("/api/admin/ai/features/REPORT_WRITING"), admin, none);
        ok(delete("/api/admin/ai/models/" + id), admin, null);
        ok(delete("/api/admin/ai/models/" + wrong), admin, null);
        assertThat(ok(get("/api/admin/ai/models"), admin, null)).isEmpty();

        // 企业账号不能访问平台配置
        call(get("/api/admin/ai/models"), null, null, 401);
    }
}
