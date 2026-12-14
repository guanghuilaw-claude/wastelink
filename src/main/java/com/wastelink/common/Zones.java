package com.wastelink.common;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/** 业务时区：日期边界（合同期、结算期）一律按北京时间。 */
public final class Zones {

    public static final ZoneId CN = ZoneId.of("Asia/Shanghai");

    private Zones() {
    }

    public static LocalDate dateOf(OffsetDateTime t) {
        return t.atZoneSameInstant(CN).toLocalDate();
    }

    public static OffsetDateTime startOf(LocalDate d) {
        return d.atStartOfDay(CN).toOffsetDateTime();
    }
}
