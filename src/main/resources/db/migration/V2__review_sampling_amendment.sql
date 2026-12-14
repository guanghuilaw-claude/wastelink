-- 1. 企业注册需平台审核
ALTER TABLE tenant DROP CONSTRAINT ck_tenant_status;
ALTER TABLE tenant ADD CONSTRAINT ck_tenant_status
    CHECK (status IN ('PENDING_REVIEW','ACTIVE','REJECTED','DISABLED'));
ALTER TABLE tenant ALTER COLUMN status SET DEFAULT 'PENDING_REVIEW';
ALTER TABLE tenant ADD COLUMN review_remark VARCHAR(256);
ALTER TABLE tenant ADD COLUMN reviewed_at TIMESTAMPTZ;
ALTER TABLE tenant ADD COLUMN reviewed_by BIGINT REFERENCES app_user(id);

-- 2. 检测为抽检：未抽检的磅单按合同约定的“未抽检单价”计价，未约定则人工填价
ALTER TABLE contract ADD COLUMN unsampled_unit_price NUMERIC(12,2);

ALTER TABLE settlement_line ALTER COLUMN lhv_kcal DROP NOT NULL;
ALTER TABLE settlement_line ALTER COLUMN moisture_pct DROP NOT NULL;
ALTER TABLE settlement_line ADD COLUMN basis VARCHAR(16) NOT NULL DEFAULT 'SAMPLED';  -- SAMPLED 抽检 / UNSAMPLED 未抽检
ALTER TABLE settlement_line ADD COLUMN inspection_report_id BIGINT REFERENCES inspection_report(id);
ALTER TABLE settlement_line ADD CONSTRAINT ck_line_basis CHECK (basis IN ('SAMPLED','UNSAMPLED'));
ALTER TABLE settlement_line ALTER COLUMN basis DROP DEFAULT;

-- 3. 已确认的结算单不能作废；修改需双方同意
ALTER TABLE settlement DROP CONSTRAINT ck_settlement_status;
ALTER TABLE settlement ADD CONSTRAINT ck_settlement_status
    CHECK (status IN ('DRAFT','PENDING_CONFIRM','CONFIRMED','AMENDMENT_REQUESTED','CANCELLED'));
ALTER TABLE settlement ADD COLUMN ever_confirmed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE settlement ADD COLUMN amendment_requested_by_tenant_id BIGINT REFERENCES tenant(id);
ALTER TABLE settlement ADD COLUMN amendment_reason VARCHAR(512);
ALTER TABLE settlement ADD COLUMN amendment_count INTEGER NOT NULL DEFAULT 0;

-- 结算单操作记录（审计）
CREATE TABLE settlement_log (
    id             BIGSERIAL PRIMARY KEY,
    settlement_id  BIGINT       NOT NULL REFERENCES settlement(id) ON DELETE CASCADE,
    tenant_id      BIGINT       NOT NULL REFERENCES tenant(id),
    user_id        BIGINT       NOT NULL REFERENCES app_user(id),
    action         VARCHAR(32)  NOT NULL,
    detail         VARCHAR(512),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_settlement_log ON settlement_log(settlement_id, id);
