package com.wastelink.wechat;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 微信小程序配置。appid、secret 通过环境变量 WX_APPID、WX_SECRET 设置。
 * mock=true 时不调微信接口，openid 直接取 "mock-" + code，只用于开发和测试。
 */
@ConfigurationProperties(prefix = "wastelink.wechat")
public record WechatProperties(String appid, String secret, boolean mock) {
}
