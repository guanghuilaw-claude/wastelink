package com.wastelink.weighbridge;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class CsvDecodeTest {
    static final String TEXT = "磅单号,车牌号,司机\nBD-1,浙A12345,张三\n";

    @Test
    void 识别UTF8和BOM() {
        assertThat(TicketCsvImporter.decode(TEXT.getBytes(StandardCharsets.UTF_8))).isEqualTo(TEXT);
        assertThat(TicketCsvImporter.decode(("﻿" + TEXT).getBytes(StandardCharsets.UTF_8))).isEqualTo(TEXT);
    }

    @Test
    void 识别GBK() {
        assertThat(TicketCsvImporter.decode(TEXT.getBytes(Charset.forName("GBK")))).isEqualTo(TEXT);
    }
}
