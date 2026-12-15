-- 对账单（需求第 10 节）：一份合同在一段时间内的往来明细和合计。
-- 一方生成后发给合同对方在线确认，确认后锁定；明细是生成时的快照。

CREATE TABLE statement (
    id                   BIGSERIAL PRIMARY KEY,
    statement_no         VARCHAR(40)    NOT NULL UNIQUE,
    contract_id          BIGINT         NOT NULL REFERENCES contract (id),
    seller_tenant_id     BIGINT         NOT NULL REFERENCES tenant (id),
    buyer_tenant_id      BIGINT         NOT NULL REFERENCES tenant (id),
    created_by_tenant_id BIGINT         NOT NULL REFERENCES tenant (id),
    period_start         DATE           NOT NULL,
    period_end           DATE           NOT NULL,
    ticket_count         INTEGER        NOT NULL,
    total_net_weight     NUMERIC(14, 3) NOT NULL,
    settled_count        INTEGER        NOT NULL,
    settled_weight       NUMERIC(14, 3) NOT NULL,
    settled_amount       NUMERIC(14, 2) NOT NULL,
    unsettled_count      INTEGER        NOT NULL,
    unsettled_weight     NUMERIC(14, 3) NOT NULL,
    status               VARCHAR(20)    NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'DISPUTED', 'CANCELLED')),
    seller_confirmed_at  TIMESTAMPTZ,
    buyer_confirmed_at   TIMESTAMPTZ,
    dispute_reason       VARCHAR(500),
    remark               VARCHAR(500),
    created_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_statement_contract ON statement (contract_id, period_start);

-- 明细快照：每张地磅单一行。settled 为假表示期间内尚未结算（含结算单待确认）
CREATE TABLE statement_line (
    id              BIGSERIAL PRIMARY KEY,
    statement_id    BIGINT         NOT NULL REFERENCES statement (id),
    ticket_id       BIGINT         NOT NULL REFERENCES weighbridge_ticket (id),
    ticket_no       VARCHAR(60)    NOT NULL,
    plate_no        VARCHAR(20),
    weighed_at      TIMESTAMPTZ    NOT NULL,
    net_weight      NUMERIC(12, 3) NOT NULL,
    settled         BOOLEAN        NOT NULL,
    settlement_no   VARCHAR(40),
    tier_label      VARCHAR(50),
    unit_price      NUMERIC(10, 2),
    amount          NUMERIC(14, 2)
);
CREATE INDEX idx_statement_line ON statement_line (statement_id, id);

-- 操作记录：只增不改
CREATE TABLE statement_log (
    id              BIGSERIAL PRIMARY KEY,
    statement_id    BIGINT       NOT NULL REFERENCES statement (id),
    tenant_id       BIGINT       NOT NULL REFERENCES tenant (id),
    user_id         BIGINT       NOT NULL REFERENCES app_user (id),
    operator        VARCHAR(100) NOT NULL,
    action          VARCHAR(30)  NOT NULL,
    detail          VARCHAR(500),
    reason          VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_statement_log ON statement_log (statement_id, id);

CREATE FUNCTION statement_readonly() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '对账单明细和操作记录不能修改或删除';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_statement_line_readonly
    BEFORE UPDATE OR DELETE ON statement_line
    FOR EACH ROW EXECUTE FUNCTION statement_readonly();
CREATE TRIGGER trg_statement_log_readonly
    BEFORE UPDATE OR DELETE ON statement_log
    FOR EACH ROW EXECUTE FUNCTION statement_readonly();

-- 已确认的对账单锁定：不能再改，也不能删除
CREATE FUNCTION statement_locked() RETURNS trigger AS $$
BEGIN
    IF OLD.status = 'CONFIRMED' THEN
        RAISE EXCEPTION '已确认的对账单已锁定，不能修改或删除';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_statement_locked
    BEFORE UPDATE OR DELETE ON statement
    FOR EACH ROW EXECUTE FUNCTION statement_locked();
