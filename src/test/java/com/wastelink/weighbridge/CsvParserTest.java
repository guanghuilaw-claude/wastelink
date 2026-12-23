package com.wastelink.weighbridge;

import com.wastelink.common.BizException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvParserTest {

    @Test
    void 引号内的逗号引号换行原样保留_行号按文件计() {
        var rows = CsvParser.parse("a,b\r\n1,\"夜班,含\"\"杂物\"\"\"\r\n2,\"第一行\n第二行\"\n3,x\n");
        assertThat(rows).extracting(CsvParser.Row::line).containsExactly(1, 2, 3, 5);
        assertThat(rows.get(1).fields()).containsExactly("1", "夜班,含\"杂物\"");
        assertThat(rows.get(2).fields()).containsExactly("2", "第一行\n第二行");
    }

    @Test
    void 空行和只有逗号的行跳过_末尾没有换行也能读到() {
        var rows = CsvParser.parse("a,b\n\n,,\n1,");
        assertThat(rows).extracting(CsvParser.Row::fields).containsExactly(List.of("a", "b"), List.of("1", ""));
        assertThat(rows.get(1).line()).isEqualTo(4);
    }

    @Test
    void 引号没有闭合时指出行号() {
        assertThatThrownBy(() -> CsvParser.parse("a\n\"没闭合,1\n2\n"))
                .isInstanceOf(BizException.class).hasMessageContaining("第 2 行");
    }
}
