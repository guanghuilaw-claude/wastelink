package com.wastelink.ai;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** 平台接入的一个大模型（兼容 OpenAI 的对话接口）。 */
@Entity
@Table(name = "ai_model")
@Getter
@Setter
public class AiModel extends BaseEntity {
    private String name;
    private String baseUrl;
    private String modelName;
    private String apiKeyEnc;
    private String apiKeyTail;
    private boolean vision;
    private boolean enabled = true;
    private String remark;
}
