package com.wastelink.platform;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 首个平台管理员账号，仅在库里还没有平台管理员时创建。 */
@ConfigurationProperties(prefix = "wastelink.admin")
public record AdminProperties(String username, String password) {
}
