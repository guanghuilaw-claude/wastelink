package com.wastelink.wechat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wastelink.common.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 调用微信 code2Session，用小程序 wx.login 拿到的 code 换取 openid。 */
@Component
public class WechatClient {
    private static final Logger log = LoggerFactory.getLogger(WechatClient.class);
    private final WechatProperties props;
    private final ObjectMapper om;
    private final RestClient http = RestClient.create("https://api.weixin.qq.com");

    public WechatClient(WechatProperties props, ObjectMapper om) {
        this.props = props;
        this.om = om;
    }

    public String openid(String code) {
        if (!StringUtils.hasText(code) || code.length() > 128) {
            throw BizException.badRequest("微信登录凭证无效，请重试");
        }
        if (props.mock()) {
            return "mock-" + code;
        }
        if (!StringUtils.hasText(props.appid()) || !StringUtils.hasText(props.secret())) {
            throw BizException.badRequest("平台尚未配置微信小程序，请使用账号密码登录");
        }
        JsonNode r;
        try {
            // 微信返回的 Content-Type 是 text/plain，按字符串取再解析
            String body = http.get()
                    .uri(u -> u.path("/sns/jscode2session")
                            .queryParam("appid", props.appid())
                            .queryParam("secret", props.secret())
                            .queryParam("js_code", code)
                            .queryParam("grant_type", "authorization_code").build())
                    .retrieve().body(String.class);
            r = om.readTree(body == null ? "{}" : body);
        } catch (RestClientException | java.io.IOException e) {
            log.warn("调用微信 code2Session 失败", e);
            throw BizException.badRequest("暂时连不上微信，请稍后再试");
        }
        String openid = r.path("openid").asText(null);
        if (!StringUtils.hasText(openid)) {
            log.warn("code2Session 返回错误：errcode={} errmsg={}", r.path("errcode").asText(), r.path("errmsg").asText());
            throw BizException.badRequest("微信登录凭证已失效，请重试");
        }
        return openid;
    }
}
