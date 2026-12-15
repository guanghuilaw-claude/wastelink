package com.wastelink.ai;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import jakarta.validation.Valid;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 平台管理员配置 AI 模型（需求第 10 节：平台统一选模型，企业不能自选）。 */
@RestController
@RequestMapping("/api/admin/ai")
public class AiAdminController {
    private final AiModelRepository models;
    private final AiKeyCipher cipher;
    private final AiClient client;
    private final JdbcTemplate jdbc;

    public AiAdminController(AiModelRepository models, AiKeyCipher cipher, AiClient client, JdbcTemplate jdbc) {
        this.models = models;
        this.cipher = cipher;
        this.client = client;
        this.jdbc = jdbc;
    }

    @GetMapping("/models")
    public ApiResponse<List<AiDtos.ModelView>> list() {
        Map<Long, String> usedFor = bindings().entrySet().stream()
                .collect(Collectors.groupingBy(Map.Entry::getValue,
                        Collectors.mapping(e -> e.getKey().label(), Collectors.joining("、"))));
        return ApiResponse.ok(models.findAllByOrderByIdAsc().stream().map(m -> view(m, usedFor.get(m.getId()))).toList());
    }

    @PostMapping("/models")
    @Transactional
    public ApiResponse<AiDtos.ModelView> create(@Valid @RequestBody AiDtos.ModelRequest req) {
        AiModel m = new AiModel();
        apply(m, req);
        return ApiResponse.ok(view(models.save(m), null));
    }

    @PutMapping("/models/{id}")
    @Transactional
    public ApiResponse<AiDtos.ModelView> update(@PathVariable Long id, @Valid @RequestBody AiDtos.ModelRequest req) {
        AiModel m = load(id);
        List<AiFeature> used = usedBy(id);
        if (!req.enabled() && !used.isEmpty()) {
            throw BizException.badRequest("该模型正用于“" + labels(used) + "”，请先在用途里换成别的模型再停用");
        }
        if (!req.vision() && used.stream().anyMatch(AiFeature::needsVision)) {
            throw BizException.badRequest("该模型正用于需要看图片的“" + labels(used.stream().filter(AiFeature::needsVision).toList()) + "”，不能取消“能看图片”");
        }
        apply(m, req);
        return ApiResponse.ok(view(m, used.isEmpty() ? null : labels(used)));
    }

    @DeleteMapping("/models/{id}")
    @Transactional
    public ApiResponse<Void> delete(@PathVariable Long id) {
        AiModel m = load(id);
        List<AiFeature> used = usedBy(id);
        if (!used.isEmpty()) {
            throw BizException.badRequest("该模型正用于“" + labels(used) + "”，请先在用途里换成别的模型");
        }
        models.delete(m);
        return ApiResponse.ok();
    }

    /** 发一句话测试连通性：地址、模型名、密钥都对才会成功 */
    @PostMapping("/models/{id}/test")
    public ApiResponse<AiDtos.TestResult> test(@PathVariable Long id) {
        AiModel m = load(id);
        long t0 = System.currentTimeMillis();
        String reply = client.chat(m, List.of(AiClient.Message.user("这是连接测试，请只回复“连接成功”四个字。")));
        return ApiResponse.ok(new AiDtos.TestResult(reply.length() > 200 ? reply.substring(0, 200) : reply,
                System.currentTimeMillis() - t0));
    }

    @GetMapping("/features")
    public ApiResponse<List<AiDtos.FeatureView>> features() {
        Map<AiFeature, Long> b = bindings();
        Map<Long, String> names = models.findAllById(b.values()).stream()
                .collect(Collectors.toMap(AiModel::getId, AiModel::getName));
        return ApiResponse.ok(Arrays.stream(AiFeature.values()).map(f -> new AiDtos.FeatureView(f, f.label(),
                f.description(), f.needsVision(), b.get(f), names.get(b.get(f)))).toList());
    }

    /** 为某个用途选模型；modelId 为空表示停用该用途 */
    @PutMapping("/features/{feature}")
    @Transactional
    public ApiResponse<Void> setFeature(@PathVariable AiFeature feature, @RequestBody AiDtos.FeatureRequest req) {
        if (req.modelId() != null) {
            AiModel m = load(req.modelId());
            if (!m.isEnabled()) {
                throw BizException.badRequest("模型“" + m.getName() + "”已停用");
            }
            if (feature.needsVision() && !m.isVision()) {
                throw BizException.badRequest("“" + feature.label() + "”需要能看图片的模型，“" + m.getName() + "”没有标记为能看图片");
            }
        }
        jdbc.update("""
                INSERT INTO ai_feature (feature, model_id, updated_at) VALUES (?, ?, now())
                ON CONFLICT (feature) DO UPDATE SET model_id = EXCLUDED.model_id, updated_at = now()
                """, feature.name(), req.modelId());
        return ApiResponse.ok();
    }

    private void apply(AiModel m, AiDtos.ModelRequest req) {
        m.setName(req.name().trim());
        m.setBaseUrl(req.baseUrl().trim().replaceAll("/+$", ""));
        m.setModelName(req.modelName().trim());
        m.setVision(req.vision());
        m.setEnabled(req.enabled());
        m.setRemark(StringUtils.hasText(req.remark()) ? req.remark().trim() : null);
        if (StringUtils.hasText(req.apiKey())) {
            String k = req.apiKey().trim();
            m.setApiKeyEnc(cipher.encrypt(k));
            m.setApiKeyTail(k.length() > 4 ? k.substring(k.length() - 4) : null);
        }
    }

    private AiModel load(Long id) {
        return models.findById(id).orElseThrow(() -> BizException.notFound("模型"));
    }

    private Map<AiFeature, Long> bindings() {
        Map<AiFeature, Long> map = new HashMap<>();
        jdbc.query("SELECT feature, model_id FROM ai_feature WHERE model_id IS NOT NULL", rs -> {
            try {
                map.put(AiFeature.valueOf(rs.getString(1)), rs.getLong(2));
            } catch (IllegalArgumentException ignored) {
                // 已下线的用途
            }
        });
        return map;
    }

    private List<AiFeature> usedBy(Long modelId) {
        return bindings().entrySet().stream().filter(e -> e.getValue().equals(modelId)).map(Map.Entry::getKey).toList();
    }

    private static String labels(List<AiFeature> fs) {
        return fs.stream().map(AiFeature::label).collect(Collectors.joining("、"));
    }

    private static AiDtos.ModelView view(AiModel m, String usedFor) {
        return new AiDtos.ModelView(m.getId(), m.getName(), m.getBaseUrl(), m.getModelName(), m.getApiKeyEnc() != null,
                m.getApiKeyEnc() == null ? null : "****" + (m.getApiKeyTail() == null ? "" : m.getApiKeyTail()),
                m.isVision(), m.isEnabled(), m.getRemark(), usedFor, m.getUpdatedAt());
    }
}
