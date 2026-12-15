-- 需求 6.5：未抽检车次按合同约定的“未抽检单价”计价（不扣含水率）；未约定则结算时人工定价
ALTER TABLE contract ADD COLUMN unsampled_price NUMERIC(10, 2) CHECK (unsampled_price >= 0);

-- 未抽检车次没有检测数据
ALTER TABLE settlement_item ALTER COLUMN calorific_value DROP NOT NULL;
ALTER TABLE settlement_item ALTER COLUMN moisture DROP NOT NULL;
