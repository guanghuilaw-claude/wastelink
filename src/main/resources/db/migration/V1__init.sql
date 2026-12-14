-- WasteLink 初始表结构
-- 金额 numeric(14,2)；重量（吨）numeric(12,3)；热值（大卡）integer；含水率（%）numeric(5,2)

-- 企业（租户）。一家企业只有一个角色定位。
CREATE TABLE tenant (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(200) NOT NULL,
    type            VARCHAR(20)  NOT NULL CHECK (type IN ('SUPPLIER', 'SUPPLY_CHAIN', 'INCINERATOR')),
    credit_code     VARCHAR(32)  NOT NULL UNIQUE,          -- 统一社会信用代码
    contact_name    VARCHAR(50),
    contact_phone   VARCHAR(30),
    address         VARCHAR(300),
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 账号。平台管理员 tenant_id 为空。
CREATE TABLE app_user (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT REFERENCES tenant (id),
    username        VARCHAR(50)  NOT NULL UNIQUE,
    password_hash   VARCHAR(100) NOT NULL,
    display_name    VARCHAR(50)  NOT NULL,
    phone           VARCHAR(30),
    role            VARCHAR(20)  NOT NULL CHECK (role IN ('OWNER', 'SUPERVISOR', 'OPERATOR', 'PLATFORM_ADMIN')),
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_admin_no_tenant CHECK ((role = 'PLATFORM_ADMIN') = (tenant_id IS NULL))
);
CREATE INDEX idx_user_tenant ON app_user (tenant_id);

-- 平台价格模板（默认供货价）
CREATE TABLE price_template (
    id                          BIGSERIAL PRIMARY KEY,
    name                        VARCHAR(100) NOT NULL,
    is_default                  BOOLEAN      NOT NULL DEFAULT FALSE,
    moisture_threshold          NUMERIC(5, 2) NOT NULL,   -- 超过此含水率降价
    moisture_deduction_rate     NUMERIC(5, 4) NOT NULL,   -- 降价比例，0.10 = 10%
    moisture_reject_threshold   NUMERIC(5, 2) NOT NULL,   -- 超过此含水率拒收
    created_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_price_template_default ON price_template (is_default) WHERE is_default;

-- 热值档位：[min_calorific, max_calorific)，max 为空表示无上限。
-- rejected = true 拒收；unit_price 为空且未拒收 = 双方议定。
CREATE TABLE price_template_tier (
    id              BIGSERIAL PRIMARY KEY,
    template_id     BIGINT  NOT NULL REFERENCES price_template (id) ON DELETE CASCADE,
    min_calorific   INTEGER NOT NULL,
    max_calorific   INTEGER,
    unit_price      NUMERIC(10, 2),
    rejected        BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order      INTEGER NOT NULL
);
CREATE INDEX idx_tpl_tier_template ON price_template_tier (template_id);

-- 合同。PURCHASE：供应端 → 供应链服务企业（收购）；SUPPLY：→ 焚烧厂（供货）。
CREATE TABLE contract (
    id                          BIGSERIAL PRIMARY KEY,
    contract_no                 VARCHAR(40)  NOT NULL UNIQUE,
    name                        VARCHAR(200) NOT NULL,
    type                        VARCHAR(20)  NOT NULL CHECK (type IN ('PURCHASE', 'SUPPLY')),
    seller_tenant_id            BIGINT       NOT NULL REFERENCES tenant (id),
    buyer_tenant_id             BIGINT       NOT NULL REFERENCES tenant (id),
    created_by_tenant_id        BIGINT       NOT NULL REFERENCES tenant (id),
    waste_type                  VARCHAR(100) NOT NULL,          -- 固废品类，如“造纸污泥”
    start_date                  DATE         NOT NULL,
    end_date                    DATE         NOT NULL,
    moisture_threshold          NUMERIC(5, 2) NOT NULL,
    moisture_deduction_rate     NUMERIC(5, 4) NOT NULL,
    moisture_reject_threshold   NUMERIC(5, 2) NOT NULL,
    status                      VARCHAR(20)  NOT NULL CHECK (status IN ('PENDING', 'ACTIVE', 'TERMINATED')),
    seller_confirmed            BOOLEAN      NOT NULL DEFAULT FALSE,
    buyer_confirmed             BOOLEAN      NOT NULL DEFAULT FALSE,
    remark                      VARCHAR(1000),
    created_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_contract_parties CHECK (seller_tenant_id <> buyer_tenant_id),
    CONSTRAINT chk_contract_dates CHECK (end_date >= start_date)
);
CREATE INDEX idx_contract_seller ON contract (seller_tenant_id);
CREATE INDEX idx_contract_buyer ON contract (buyer_tenant_id);

-- 合同内的价格档位（签订时从模板复制，双方可改）
CREATE TABLE contract_price_tier (
    id              BIGSERIAL PRIMARY KEY,
    contract_id     BIGINT  NOT NULL REFERENCES contract (id) ON DELETE CASCADE,
    min_calorific   INTEGER NOT NULL,
    max_calorific   INTEGER,
    unit_price      NUMERIC(10, 2),
    rejected        BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order      INTEGER NOT NULL
);
CREATE INDEX idx_contract_tier_contract ON contract_price_tier (contract_id);

-- 车辆
CREATE TABLE vehicle (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT      NOT NULL REFERENCES tenant (id),
    plate_no            VARCHAR(20) NOT NULL,
    vehicle_type        VARCHAR(50),
    load_capacity_ton   NUMERIC(8, 2),
    enabled             BOOLEAN     NOT NULL DEFAULT TRUE,
    remark              VARCHAR(500),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_vehicle_plate UNIQUE (tenant_id, plate_no)
);

-- 司机（不设账号）。EMPLOYED 雇佣，AFFILIATED 挂靠。
CREATE TABLE driver (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT      NOT NULL REFERENCES tenant (id),
    name                VARCHAR(50) NOT NULL,
    phone               VARCHAR(30),
    id_card_no          VARCHAR(30),
    license_no          VARCHAR(30),
    employment_type     VARCHAR(20) NOT NULL CHECK (employment_type IN ('EMPLOYED', 'AFFILIATED')),
    enabled             BOOLEAN     NOT NULL DEFAULT TRUE,
    remark              VARCHAR(500),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_driver_tenant ON driver (tenant_id);

-- 车辆、司机归属哪份合同
CREATE TABLE contract_vehicle (
    contract_id BIGINT NOT NULL REFERENCES contract (id) ON DELETE CASCADE,
    vehicle_id  BIGINT NOT NULL REFERENCES vehicle (id) ON DELETE CASCADE,
    PRIMARY KEY (contract_id, vehicle_id)
);
CREATE TABLE contract_driver (
    contract_id BIGINT NOT NULL REFERENCES contract (id) ON DELETE CASCADE,
    driver_id   BIGINT NOT NULL REFERENCES driver (id) ON DELETE CASCADE,
    PRIMARY KEY (contract_id, driver_id)
);

-- 第三方检测报告
CREATE TABLE quality_report (
    id                      BIGSERIAL PRIMARY KEY,
    report_no               VARCHAR(60)  NOT NULL,
    contract_id             BIGINT       NOT NULL REFERENCES contract (id),
    uploaded_by_tenant_id   BIGINT       NOT NULL REFERENCES tenant (id),
    lab_name                VARCHAR(200) NOT NULL,           -- 检测机构
    sampled_on              DATE,
    reported_on             DATE         NOT NULL,
    calorific_value         INTEGER      NOT NULL CHECK (calorific_value >= 0),               -- 低位热值，大卡
    moisture                NUMERIC(5, 2) NOT NULL CHECK (moisture >= 0 AND moisture <= 100),  -- 含水率 %
    file_name               VARCHAR(255),
    file_path               VARCHAR(500),
    status                  VARCHAR(20)  NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED')),
    confirmed_at            TIMESTAMPTZ,
    remark                  VARCHAR(500),
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_report_no UNIQUE (contract_id, report_no)
);

-- 地磅单（焚烧厂出具），重量单位吨
CREATE TABLE weighbridge_ticket (
    id                  BIGSERIAL PRIMARY KEY,
    ticket_no           VARCHAR(60)   NOT NULL,
    contract_id         BIGINT        NOT NULL REFERENCES contract (id),   -- 供货合同（→ 焚烧厂）
    source_contract_id  BIGINT        REFERENCES contract (id),            -- 对应的收购合同（可选）
    incinerator_tenant_id BIGINT      NOT NULL REFERENCES tenant (id),
    plate_no            VARCHAR(20)   NOT NULL,
    driver_name         VARCHAR(50),
    vehicle_id          BIGINT        REFERENCES vehicle (id),
    driver_id           BIGINT        REFERENCES driver (id),
    gross_weight        NUMERIC(12, 3) NOT NULL,
    tare_weight         NUMERIC(12, 3) NOT NULL,
    net_weight          NUMERIC(12, 3) NOT NULL,
    weighed_at          TIMESTAMPTZ   NOT NULL,
    quality_report_id   BIGINT        REFERENCES quality_report (id),
    remark              VARCHAR(500),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_ticket_no UNIQUE (incinerator_tenant_id, ticket_no),
    CONSTRAINT chk_ticket_weight CHECK (gross_weight >= tare_weight AND tare_weight >= 0 AND net_weight = gross_weight - tare_weight)
);
CREATE INDEX idx_ticket_contract ON weighbridge_ticket (contract_id, weighed_at);
CREATE INDEX idx_ticket_source_contract ON weighbridge_ticket (source_contract_id, weighed_at);

-- 结算单
CREATE TABLE settlement (
    id                  BIGSERIAL PRIMARY KEY,
    settlement_no       VARCHAR(40)   NOT NULL UNIQUE,
    contract_id         BIGINT        NOT NULL REFERENCES contract (id),
    seller_tenant_id    BIGINT        NOT NULL REFERENCES tenant (id),
    buyer_tenant_id     BIGINT        NOT NULL REFERENCES tenant (id),
    created_by_tenant_id BIGINT       NOT NULL REFERENCES tenant (id),
    period_start        DATE          NOT NULL,
    period_end          DATE          NOT NULL,
    total_net_weight    NUMERIC(14, 3) NOT NULL,
    settled_weight      NUMERIC(14, 3) NOT NULL,   -- 计价吨数（不含拒收）
    total_amount        NUMERIC(14, 2) NOT NULL,
    status              VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED')),
    seller_confirmed    BOOLEAN       NOT NULL DEFAULT FALSE,
    buyer_confirmed     BOOLEAN       NOT NULL DEFAULT FALSE,
    remark              VARCHAR(500),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_settlement_contract ON settlement (contract_id);

-- 结算明细：每张地磅单一行。result：PRICED 已计价 / REJECTED 拒收 / NEGOTIATION 待议价
CREATE TABLE settlement_item (
    id                  BIGSERIAL PRIMARY KEY,
    settlement_id       BIGINT        NOT NULL REFERENCES settlement (id) ON DELETE CASCADE,
    ticket_id           BIGINT        NOT NULL REFERENCES weighbridge_ticket (id),
    contract_id         BIGINT        NOT NULL REFERENCES contract (id),
    net_weight          NUMERIC(12, 3) NOT NULL,
    calorific_value     INTEGER       NOT NULL,
    moisture            NUMERIC(5, 2) NOT NULL,
    tier_label          VARCHAR(50)   NOT NULL,
    base_price          NUMERIC(10, 2),
    deduction_rate      NUMERIC(5, 4) NOT NULL,
    unit_price          NUMERIC(10, 2),
    amount              NUMERIC(14, 2) NOT NULL,
    result              VARCHAR(20)   NOT NULL CHECK (result IN ('PRICED', 'REJECTED', 'NEGOTIATION')),
    note                VARCHAR(200),
    active              BOOLEAN       NOT NULL DEFAULT TRUE   -- 结算单作废时置为 false，地磅单可重新结算
);
-- 同一张地磅单在同一份合同下只能进一张有效结算单
CREATE UNIQUE INDEX uq_settlement_item_ticket ON settlement_item (contract_id, ticket_id) WHERE active;

-- 平台默认价格模板（需求文档 v2.0 第 6 节）
INSERT INTO price_template (name, is_default, moisture_threshold, moisture_deduction_rate, moisture_reject_threshold)
VALUES ('平台默认供货价', TRUE, 46.00, 0.1000, 60.00);

INSERT INTO price_template_tier (template_id, min_calorific, max_calorific, unit_price, rejected, sort_order)
SELECT id, v.min_c, v.max_c, v.price, v.rej, v.ord
FROM price_template,
     (VALUES (0,    2200, NULL::NUMERIC, TRUE,  1),
             (2200, 2500, 50.00,         FALSE, 2),
             (2500, 3000, 60.00,         FALSE, 3),
             (3000, 4000, 80.00,         FALSE, 4),
             (4000, 5000, 90.00,         FALSE, 5),
             (5000, NULL, NULL,          FALSE, 6)) AS v(min_c, max_c, price, rej, ord)
WHERE is_default;
