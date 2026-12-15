-- 需求 3.1：企业内按分配看数据。负责人看本企业全部合同；主管、操作员只看分配给自己的合同及其下数据
CREATE TABLE contract_assignment (
    contract_id     BIGINT      NOT NULL REFERENCES contract (id),
    user_id         BIGINT      NOT NULL REFERENCES app_user (id),
    tenant_id       BIGINT      NOT NULL REFERENCES tenant (id),   -- 被分配账号所属企业（合同一方）
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (contract_id, user_id)
);
CREATE INDEX idx_contract_assignment_user ON contract_assignment (user_id);

-- 上线前已有的主管、操作员保持原来能看到的范围：分配本企业参与的全部合同
INSERT INTO contract_assignment (contract_id, user_id, tenant_id)
SELECT c.id, u.id, u.tenant_id
FROM app_user u
JOIN contract c ON c.seller_tenant_id = u.tenant_id OR c.buyer_tenant_id = u.tenant_id
WHERE u.role IN ('SUPERVISOR', 'OPERATOR');
