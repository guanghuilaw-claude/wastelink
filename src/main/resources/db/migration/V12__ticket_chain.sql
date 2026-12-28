-- 多级供应链：一张地磅单可以逐层关联多份收购合同（供应端 → 供应链企业C → 供应链企业B → 供应链企业A → 焚烧厂）
-- 供货合同仍在 weighbridge_ticket.contract_id；每一层买料的合同在这里各占一行
CREATE TABLE ticket_link (
    id                  BIGSERIAL PRIMARY KEY,
    ticket_id           BIGINT      NOT NULL REFERENCES weighbridge_ticket (id) ON DELETE CASCADE,
    contract_id         BIGINT      NOT NULL REFERENCES contract (id),
    seller_tenant_id    BIGINT      NOT NULL REFERENCES tenant (id),   -- 合同双方签订后不变，存一份便于按企业查
    buyer_tenant_id     BIGINT      NOT NULL REFERENCES tenant (id),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ticket_link_buyer UNIQUE (ticket_id, buyer_tenant_id),    -- 每家每车只有一个上游
    CONSTRAINT uq_ticket_link_seller UNIQUE (ticket_id, seller_tenant_id)   -- 每家每车只卖一次
);
CREATE INDEX idx_ticket_link_contract ON ticket_link (contract_id);

-- 原来的单个“关联收购合同”迁移过来，然后去掉旧列
INSERT INTO ticket_link (ticket_id, contract_id, seller_tenant_id, buyer_tenant_id)
SELECT t.id, c.id, c.seller_tenant_id, c.buyer_tenant_id
FROM weighbridge_ticket t JOIN contract c ON c.id = t.source_contract_id;
ALTER TABLE weighbridge_ticket DROP COLUMN source_contract_id;

-- 地磅单涉及的全部合同：供货合同 + 各层收购合同
CREATE VIEW ticket_contract AS
SELECT id AS ticket_id, contract_id FROM weighbridge_ticket
UNION ALL
SELECT ticket_id, contract_id FROM ticket_link;

-- 卖方给自己的卖料合同指定的默认上游（收购）合同，新车次自动关联；只有卖方看得到
ALTER TABLE contract ADD COLUMN default_upstream_id BIGINT REFERENCES contract (id);
