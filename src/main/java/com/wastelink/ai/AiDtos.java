package com.wastelink.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AiDtos {
    private AiDtos() {
    }

    /** apiKey 留空：新建时表示暂不填写，修改时表示保持原密钥 */
    public record ModelRequest(
            @NotBlank(message = "请填写名称") @Size(max = 100) String name,
            @NotBlank(message = "请填写接口地址") @Size(max = 300)
            @Pattern(regexp = "^https?://\\S+$", message = "接口地址须以 http:// 或 https:// 开头") String baseUrl,
            @NotBlank(message = "请填写模型名") @Size(max = 100) String modelName,
            @Size(max = 300) String apiKey,
            boolean vision,
            boolean enabled,
            @Size(max = 300) String remark) {
    }

    public record ModelView(Long id, String name, String baseUrl, String modelName, boolean hasKey, String keyHint,
                            boolean vision, boolean enabled, String remark, String usedFor, Instant updatedAt) {
    }

    public record FeatureView(AiFeature feature, String label, String description, boolean needsVision,
                              Long modelId, String modelName) {
    }

    public record FeatureRequest(Long modelId) {
    }

    public record TestResult(String reply, long millis) {
    }
}
