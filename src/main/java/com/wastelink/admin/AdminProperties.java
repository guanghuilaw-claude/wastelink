package com.wastelink.admin;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wastelink.admin")
public record AdminProperties(String username, String password) {
}
