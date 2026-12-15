-- 需求 6.5（12-15 更新）：未抽检即视为合格，按合同约定的“合格单价”计价，合同必填。
-- 原“未抽检单价”改名为“合格单价”；早先签的合同可能为空，结算时这类车次仍待人工定价。
ALTER TABLE contract RENAME COLUMN unsampled_price TO qualified_price;
COMMENT ON COLUMN contract.qualified_price IS '合格单价（元/吨）：未抽检车次视为合格，按此单价计价，不扣含水率';
