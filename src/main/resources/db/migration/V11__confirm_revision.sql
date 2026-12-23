-- 内容版本：确认时须带上本人页面上看到的版本，避免确认了没看过的内容
ALTER TABLE settlement ADD COLUMN revision INTEGER NOT NULL DEFAULT 0;      -- 改价、同意修改时加 1
ALTER TABLE quality_report ADD COLUMN revision INTEGER NOT NULL DEFAULT 0;  -- 关联的磅单有增减时加 1
