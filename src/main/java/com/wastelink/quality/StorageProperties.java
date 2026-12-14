package com.wastelink.quality;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wastelink.storage")
public record StorageProperties(String reportDir) {
}
