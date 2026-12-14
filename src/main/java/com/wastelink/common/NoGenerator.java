package com.wastelink.common;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/** 业务编号生成：前缀 + 年月日时分秒 + 4 位随机数，如 HT20261214153000-0427。 */
public final class NoGenerator {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private NoGenerator() {
    }

    public static String next(String prefix) {
        return prefix + LocalDateTime.now(ZONE).format(FMT) + "-"
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }
}
