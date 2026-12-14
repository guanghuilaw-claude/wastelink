package com.wastelink;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** 认证走 JWT，不需要 Spring Security 默认的内存用户 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class WasteLinkApplication {
    public static void main(String[] args) {
        SpringApplication.run(WasteLinkApplication.class, args);
    }
}
