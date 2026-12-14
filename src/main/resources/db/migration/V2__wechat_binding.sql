-- 微信小程序登录：账号绑定微信 openid（一个微信只能绑定一个账号）
ALTER TABLE app_user ADD COLUMN wx_openid VARCHAR(64);
ALTER TABLE app_user ADD COLUMN wx_bound_at TIMESTAMPTZ;
CREATE UNIQUE INDEX uk_app_user_wx_openid ON app_user (wx_openid) WHERE wx_openid IS NOT NULL;
