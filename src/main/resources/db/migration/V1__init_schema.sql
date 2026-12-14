-- WasteLink 初始表结构

-- 企业（租户）。一家企业只有一个角色定位。
CREATE TABLE tenant (
    id                BIGSERIAL PRIMARY KEY,
    name              VARCHAR(128) NOT NULL,
    credit_code       VARCHAR(32)  NOT NULL UNIQUE,          -- 统一社会信用代码
    tenant_type       VARCHAR(32)  NOT NULL,                 -- SUPPLIER / SERVICE_PROVIDER / INCINERATOR
    contact_name      VARCHAR(64),
    contact_phone     VARCHAR(32),
    address           VARCHAR(256),
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE / DISABLED
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_tenant_type CHECK (tenant_type IN ('SUPPLIER','SERVICE_PROVIDER','INCINERATOR')),
    CONSTRAINT ck_tenant_status CHECK (status IN ('ACTIVE','DISABLED'))
);

-- 账号。平台管理员 tenant_id 为空。
CREATE TABLE app_user (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT       REFERENCES tenant(id),
    username          VARCHAR(64)  NOT NULL UNIQUE,
    password_hash     VARCHAR(100) NOT NULL,
    display_name      VARCHAR(64)  NOT NULL,
    phone             VARCHAR(32),
    role              VARCHAR(32)  NOT NULL,                 -- PLATFORM_ADMIN / OWNER / SUPERVISOR / OPERATOR
    enabled           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_user_role CHECK (role IN ('PLATFORM_ADMIN','OWNER','SUPERVISOR','OPERATOR')),
    CONSTRAINT ck_user_tenant CHECK ((role = 'PLATFORM_ADMIN') = (tenant_id IS NULL))
);
CREATE INDEX idx_user_tenant ON app_user(tenant_id);

-- 价格模板（平台维护）。
CREATE TABLE price_template (
    id                         BIGSERIAL PRIMARY KEY,
    name                       VARCHAR(64)   NOT NULL,
    is_default                 BOOLEAN       NOT NULL DEFAULT FALSE,
    moisture_discount_threshold NUMERIC(5,2),             -- 含水率超过此值降价（%）
    moisture_discount_rate     NUMERIC(5,4),              -- 降价比例，0.1000 = 10%
    moisture_reject_threshold  NUMERIC(5,2),              -- 含水率超过此值拒收（%）
    created_at                 TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at                 TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uk_price_template_default ON price_template(is_default) WHERE is_default;

-- 热值档位：区间 [min_kcal, max_kcal)，max 为空表示无上限。分界值归高一档。
CREATE TABLE price_template_tier (
    id            BIGSERIAL PRIMARY KEY,
    template_id   BIGINT       NOT NULL REFERENCES price_template(id) ON DELETE CASCADE,
    min_kcal      INTEGER,                                 -- 为空表示无下限
    max_kcal      INTEGER,
    tier_type     VARCHAR(16)  NOT NULL,                   -- PRICED / REJECT / NEGOTIATED
    price         NUMERIC(12,2),                           -- 元/吨
    sort_order    INTEGER      NOT NULL,              -- 从 0 开始
    CONSTRAINT ck_tpl_tier_type CHECK (tier_type IN ('PRICED','REJECT','NEGOTIATED')),
    CONSTRAINT ck_tpl_tier_price CHECK (tier_type <> 'PRICED' OR price IS NOT NULL)
);

-- 合同。PURCHASE：供应端(卖)→供应链服务企业(买)；SUPPLY：供应链服务企业(卖)→垃圾焚烧厂(买)
CREATE TABLE contract (
    id                          BIGSERIAL PRIMARY KEY,
    contract_no                 VARCHAR(64)  NOT NULL UNIQUE,
    contract_type               VARCHAR(16)  NOT NULL,
    title                       VARCHAR(128) NOT NULL,
    waste_type                  VARCHAR(64),                -- 固废品类，如“造纸污泥”
    seller_tenant_id            BIGINT       NOT NULL REFERENCES tenant(id),
    buyer_tenant_id             BIGINT       NOT NULL REFERENCES tenant(id),
    created_by_tenant_id        BIGINT       NOT NULL REFERENCES tenant(id),
    submitted_by_tenant_id      BIGINT       REFERENCES tenant(id),
    start_date                  DATE         NOT NULL,
    end_date                    DATE         NOT NULL,
    moisture_discount_threshold NUMERIC(5,2),
    moisture_discount_rate      NUMERIC(5,4),
    moisture_reject_threshold   NUMERIC(5,2),
    status                      VARCHAR(24)  NOT NULL DEFAULT 'DRAFT', -- DRAFT / PENDING_CONFIRM / ACTIVE / TERMINATED
    remark                      VARCHAR(1000),
    activated_at                TIMESTAMPTZ,
    version                     BIGINT       NOT NULL DEFAULT 0,
    created_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_contract_type CHECK (contract_type IN ('PURCHASE','SUPPLY')),
    CONSTRAINT ck_contract_status CHECK (status IN ('DRAFT','PENDING_CONFIRM','ACTIVE','TERMINATED')),
    CONSTRAINT ck_contract_parties CHECK (seller_tenant_id <> buyer_tenant_id),
    CONSTRAINT ck_contract_dates CHECK (end_date >= start_date)
);
CREATE INDEX idx_contract_seller ON contract(seller_tenant_id);
CREATE INDEX idx_contract_buyer ON contract(buyer_tenant_id);

CREATE TABLE contract_price_tier (
    id            BIGSERIAL PRIMARY KEY,
    contract_id   BIGINT       NOT NULL REFERENCES contract(id) ON DELETE CASCADE,
    min_kcal      INTEGER,
    max_kcal      INTEGER,
    tier_type     VARCHAR(16)  NOT NULL,
    price         NUMERIC(12,2),
    sort_order    INTEGER      NOT NULL,              -- 从 0 开始
    CONSTRAINT ck_ct_tier_type CHECK (tier_type IN ('PRICED','REJECT','NEGOTIATED')),
    CONSTRAINT ck_ct_tier_price CHECK (tier_type <> 'PRICED' OR price IS NOT NULL)
);
CREATE INDEX idx_contract_tier_contract ON contract_price_tier(contract_id);

-- 车辆、司机（归属企业）
CREATE TABLE vehicle (
    id            BIGSERIAL PRIMARY KEY,
    tenant_id     BIGINT       NOT NULL REFERENCES tenant(id),
    plate_no      VARCHAR(16)  NOT NULL,
    vehicle_type  VARCHAR(32),
    load_capacity_ton NUMERIC(8,2),
    remark        VARCHAR(256),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_vehicle_plate UNIQUE (tenant_id, plate_no)
);

CREATE TABLE driver (
    id            BIGSERIAL PRIMARY KEY,
    tenant_id     BIGINT       NOT NULL REFERENCES tenant(id),
    name          VARCHAR(32)  NOT NULL,
    phone         VARCHAR(32),
    id_card_no    VARCHAR(32),
    license_no    VARCHAR(32),
    employment_type VARCHAR(16) NOT NULL,                  -- EMPLOYED 雇佣 / AFFILIATED 挂靠
    remark        VARCHAR(256),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_driver_employment CHECK (employment_type IN ('EMPLOYED','AFFILIATED'))
);
CREATE INDEX idx_driver_tenant ON driver(tenant_id);

-- 车辆、司机与合同的关联（运营归属哪份合同）
CREATE TABLE contract_vehicle (
    contract_id   BIGINT NOT NULL REFERENCES contract(id) ON DELETE CASCADE,
    vehicle_id    BIGINT NOT NULL REFERENCES vehicle(id),
    PRIMARY KEY (contract_id, vehicle_id)
);
CREATE TABLE contract_driver (
    contract_id   BIGINT NOT NULL REFERENCES contract(id) ON DELETE CASCADE,
    driver_id     BIGINT NOT NULL REFERENCES driver(id),
    PRIMARY KEY (contract_id, driver_id)
);

-- 第三方检测报告。一份报告可覆盖多张地磅单。
CREATE TABLE inspection_report (
    id                   BIGSERIAL PRIMARY KEY,
    contract_id          BIGINT        NOT NULL REFERENCES contract(id),
    report_no            VARCHAR(64)   NOT NULL,
    agency               VARCHAR(128)  NOT NULL,           -- 检测机构
    sampled_at           DATE,
    lhv_kcal             INTEGER       NOT NULL,           -- 低位热值（大卡/千克）
    moisture_pct         NUMERIC(5,2)  NOT NULL,           -- 含水率（%）
    file_name            VARCHAR(256),
    file_path            VARCHAR(512),
    file_content_type    VARCHAR(128),
    uploaded_by_tenant_id BIGINT       NOT NULL REFERENCES tenant(id),
    uploaded_by_user_id  BIGINT        NOT NULL REFERENCES app_user(id),
    status               VARCHAR(16)   NOT NULL DEFAULT 'PENDING',   -- PENDING / CONFIRMED / REJECTED
    confirmed_by_user_id BIGINT        REFERENCES app_user(id),
    confirmed_at         TIMESTAMPTZ,
    reject_reason        VARCHAR(256),
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_report_status CHECK (status IN ('PENDING','CONFIRMED','REJECTED')),
    CONSTRAINT ck_report_moisture CHECK (moisture_pct >= 0 AND moisture_pct <= 100),
    CONSTRAINT uk_report_no UNIQUE (contract_id, report_no)
);

-- 地磅单（焚烧厂录入）。
-- supply_contract_id：供应链服务企业→焚烧厂的供货合同（必填）
-- purchase_contract_id：这车货来源的收购合同（供应端→服务企业，可选，由服务企业补填）
CREATE TABLE weighbill (
    id                    BIGSERIAL PRIMARY KEY,
    tenant_id             BIGINT        NOT NULL REFERENCES tenant(id),   -- 录入的焚烧厂
    supply_contract_id    BIGINT        NOT NULL REFERENCES contract(id),
    purchase_contract_id  BIGINT        REFERENCES contract(id),
    inspection_report_id  BIGINT        REFERENCES inspection_report(id),
    bill_no               VARCHAR(64)   NOT NULL,
    plate_no              VARCHAR(16)   NOT NULL,
    driver_name           VARCHAR(32),
    gross_ton             NUMERIC(10,3) NOT NULL,
    tare_ton              NUMERIC(10,3) NOT NULL,
    net_ton               NUMERIC(10,3) NOT NULL,
    weighed_at            TIMESTAMPTZ   NOT NULL,
    remark                VARCHAR(256),
    created_by_user_id    BIGINT        NOT NULL REFERENCES app_user(id),
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_weighbill_no UNIQUE (tenant_id, bill_no),
    CONSTRAINT ck_weighbill_weight CHECK (gross_ton > tare_ton AND tare_ton >= 0 AND net_ton = gross_ton - tare_ton)
);
CREATE INDEX idx_weighbill_supply ON weighbill(supply_contract_id, weighed_at);
CREATE INDEX idx_weighbill_purchase ON weighbill(purchase_contract_id, weighed_at);

-- 结算单
CREATE TABLE settlement (
    id                    BIGSERIAL PRIMARY KEY,
    settlement_no         VARCHAR(64)   NOT NULL UNIQUE,
    contract_id           BIGINT        NOT NULL REFERENCES contract(id),
    seller_tenant_id      BIGINT        NOT NULL REFERENCES tenant(id),
    buyer_tenant_id       BIGINT        NOT NULL REFERENCES tenant(id),
    period_start          DATE          NOT NULL,
    period_end            DATE          NOT NULL,
    total_net_ton         NUMERIC(14,3) NOT NULL DEFAULT 0,  -- 计价吨数（不含拒收）
    rejected_net_ton      NUMERIC(14,3) NOT NULL DEFAULT 0,
    total_amount          NUMERIC(16,2) NOT NULL DEFAULT 0,
    status                VARCHAR(24)   NOT NULL DEFAULT 'DRAFT', -- DRAFT / PENDING_CONFIRM / CONFIRMED / CANCELLED
    seller_confirmed_at   TIMESTAMPTZ,
    seller_confirmed_by   BIGINT        REFERENCES app_user(id),
    buyer_confirmed_at    TIMESTAMPTZ,
    buyer_confirmed_by    BIGINT        REFERENCES app_user(id),
    created_by_tenant_id  BIGINT        NOT NULL REFERENCES tenant(id),
    created_by_user_id    BIGINT        NOT NULL REFERENCES app_user(id),
    remark                VARCHAR(512),
    version               BIGINT        NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_settlement_status CHECK (status IN ('DRAFT','PENDING_CONFIRM','CONFIRMED','CANCELLED'))
);
CREATE INDEX idx_settlement_contract ON settlement(contract_id);

CREATE TABLE settlement_line (
    id                BIGSERIAL PRIMARY KEY,
    settlement_id     BIGINT        NOT NULL REFERENCES settlement(id) ON DELETE CASCADE,
    weighbill_id      BIGINT        NOT NULL REFERENCES weighbill(id),
    contract_id       BIGINT        NOT NULL REFERENCES contract(id),
    active            BOOLEAN       NOT NULL DEFAULT TRUE,   -- 结算单取消后置为 false，释放地磅单
    net_ton           NUMERIC(10,3) NOT NULL,
    lhv_kcal          INTEGER       NOT NULL,
    moisture_pct      NUMERIC(5,2)  NOT NULL,
    outcome           VARCHAR(16)   NOT NULL,              -- PRICED / REJECTED / NEEDS_PRICE
    base_price        NUMERIC(12,2),
    discount_rate     NUMERIC(5,4),
    unit_price        NUMERIC(12,2),
    amount            NUMERIC(14,2),
    manual_price      BOOLEAN       NOT NULL DEFAULT FALSE,
    note              VARCHAR(256),
    CONSTRAINT ck_line_outcome CHECK (outcome IN ('PRICED','REJECTED','NEEDS_PRICE'))
);
-- 同一合同下，一张地磅单只能出现在一张有效结算单里
CREATE UNIQUE INDEX uk_line_weighbill_contract ON settlement_line(weighbill_id, contract_id) WHERE active;

-- 默认价格模板（需求文档 v2.0 第 6 节）
INSERT INTO price_template (name, is_default, moisture_discount_threshold, moisture_discount_rate, moisture_reject_threshold)
VALUES ('平台默认供货价（v2.0）', TRUE, 46.00, 0.1000, 60.00);

INSERT INTO price_template_tier (template_id, min_kcal, max_kcal, tier_type, price, sort_order)
SELECT id, v.min_kcal, v.max_kcal, v.tier_type, v.price, v.sort_order
FROM price_template,
     (VALUES (NULL::int, 2200, 'REJECT',     NULL::numeric, 0),
             (2200,      2500, 'PRICED',     50.00,         1),
             (2500,      3000, 'PRICED',     60.00,         2),
             (3000,      4000, 'PRICED',     80.00,         3),
             (4000,      5000, 'PRICED',     90.00,         4),
             (5000,      NULL, 'NEGOTIATED', NULL,          5)) AS v(min_kcal, max_kcal, tier_type, price, sort_order)
WHERE price_template.is_default;
