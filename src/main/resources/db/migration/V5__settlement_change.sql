-- 需求 6.6：已确认结算单的修改申请与操作记录

-- 曾经双方确认过的结算单不能作废
ALTER TABLE settlement ADD COLUMN confirmed_once BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE settlement SET confirmed_once = TRUE WHERE status = 'CONFIRMED';

-- 进行中的修改申请（同一时间最多一条）
ALTER TABLE settlement ADD COLUMN change_requested_by_tenant_id BIGINT REFERENCES tenant (id);
ALTER TABLE settlement ADD COLUMN change_reason VARCHAR(500);
ALTER TABLE settlement ADD COLUMN change_requested_at TIMESTAMPTZ;

-- 操作记录：只增不改
CREATE TABLE settlement_log (
    id              BIGSERIAL PRIMARY KEY,
    settlement_id   BIGINT       NOT NULL REFERENCES settlement (id),
    tenant_id       BIGINT       NOT NULL REFERENCES tenant (id),
    user_id         BIGINT       NOT NULL REFERENCES app_user (id),
    operator        VARCHAR(100) NOT NULL,   -- 操作时的账号姓名快照
    action          VARCHAR(30)  NOT NULL,
    detail          VARCHAR(500),
    reason          VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_settlement_log ON settlement_log (settlement_id, id);

CREATE FUNCTION settlement_log_readonly() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '结算单操作记录不能修改或删除';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_settlement_log_readonly
    BEFORE UPDATE OR DELETE ON settlement_log
    FOR EACH ROW EXECUTE FUNCTION settlement_log_readonly();
