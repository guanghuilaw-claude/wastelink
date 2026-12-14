package com.wastelink;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class WasteLinkApplication {

    public static void main(String[] args) {
        SpringApplication.run(WasteLinkApplication.class, args);
    }
}
