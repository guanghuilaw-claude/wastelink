-- 企业注册审核（需求 18）：注册后待平台审核，通过才能登录；驳回须写明原因。
-- 已有企业视为审核通过。
ALTER TABLE tenant DROP CONSTRAINT tenant_status_check;
ALTER TABLE tenant ADD CONSTRAINT tenant_status_check
    CHECK (status IN ('PENDING_REVIEW', 'ACTIVE', 'REJECTED', 'DISABLED'));
ALTER TABLE tenant ADD COLUMN review_note VARCHAR(500);   -- 驳回原因
ALTER TABLE tenant ADD COLUMN reviewed_at TIMESTAMPTZ;
UPDATE tenant SET reviewed_at = created_at;
CREATE INDEX idx_tenant_status ON tenant (status);
