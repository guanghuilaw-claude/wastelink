-- 二期 AI：平台统一配置的大模型（需求第 10 节）。可以接入多家，按用途选用。

CREATE TABLE ai_model (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(100) NOT NULL,          -- 显示名称，如“DeepSeek 对话”
    base_url        VARCHAR(300) NOT NULL,          -- 兼容 OpenAI 接口的地址，如 https://api.deepseek.com/v1
    model_name      VARCHAR(100) NOT NULL,          -- 调用时的模型名，如 deepseek-chat
    api_key_enc     VARCHAR(1000),                  -- 加密后的 API 密钥，页面上不回显
    api_key_tail    VARCHAR(8),                     -- 密钥末 4 位，便于辨认
    vision          BOOLEAN      NOT NULL DEFAULT FALSE,  -- 能否看图片
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    remark          VARCHAR(300),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 每种用途选用哪个模型；没有选的用途不能使用
CREATE TABLE ai_feature (
    feature         VARCHAR(30)  PRIMARY KEY,
    model_id        BIGINT       REFERENCES ai_model (id),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
