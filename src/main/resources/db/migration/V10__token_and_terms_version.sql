-- 账号凭证版本：改角色、停用启用、改密码、重置密码时加 1，之前签发的登录令牌随即失效
ALTER TABLE app_user ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;
-- 合同条款版本：每次修改加 1，确认时须带上本人看到的版本，避免确认了没看过的条款
ALTER TABLE contract ADD COLUMN terms_version INTEGER NOT NULL DEFAULT 0;
