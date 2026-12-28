package com.wastelink.weighbridge;

import com.wastelink.common.BizException;
import com.wastelink.contract.Contract;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 地磅单 CSV 导入。首行为表头：磅单号,车牌号,司机,毛重(吨),皮重(吨),过磅时间,备注
 * 过磅时间格式：yyyy-MM-dd HH:mm 或 yyyy-MM-dd HH:mm:ss。
 * 编码自动识别：UTF-8（可带 BOM）或 GBK（Excel 默认另存的 CSV）。
 * 任意一行有错则整批不导入，返回全部错误行。
 */
@Component
public class TicketCsvImporter {
    static final int MAX_ROWS = 5000;
    private static final DateTimeFormatter[] FORMATS = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy/M/d H:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy/M/d H:mm"),
    };

    private final TicketService service;
    private final WeighbridgeTicketRepository tickets;
    private final Validator validator;
    private final TicketChain chain;

    public TicketCsvImporter(TicketService service, WeighbridgeTicketRepository tickets, Validator validator,
                             TicketChain chain) {
        this.chain = chain;
        this.service = service;
        this.tickets = tickets;
        this.validator = validator;
    }

    @Transactional
    public TicketDtos.ImportResult importCsv(Long myTenantId, Long contractId, InputStream in) throws IOException {
        Contract c = service.loadSupplyContractAsBuyer(contractId, myTenantId);
        List<CsvParser.Row> rows = read(in);
        List<TicketDtos.ImportError> errors = new ArrayList<>();
        List<WeighbridgeTicket> ok = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (CsvParser.Row row : rows) {
            try {
                List<String> f = row.fields();
                if (f.size() < 6) {
                    throw BizException.badRequest("列数不足，应为：磅单号,车牌号,司机,毛重,皮重,过磅时间,备注");
                }
                String no = f.get(0).trim();
                if (no.isEmpty()) {
                    throw BizException.badRequest("磅单号为空");
                }
                if (!seen.add(no)) {
                    throw BizException.badRequest("磅单号 " + no + " 在文件中重复");
                }
                var req = new TicketDtos.TicketRequest(no, contractId, f.get(1).trim(),
                        f.get(2).isBlank() ? null : f.get(2).trim(), decimal(f.get(3), "毛重"), decimal(f.get(4), "皮重"),
                        time(f.get(5)), f.size() > 6 && !f.get(6).isBlank() ? f.get(6).trim() : null);
                // 和手工录入用同一套校验（长度、数值范围），错误按行报告
                var violations = validator.validate(req);
                if (!violations.isEmpty()) {
                    throw BizException.badRequest(violations.stream().map(v -> v.getMessage()).sorted()
                            .collect(java.util.stream.Collectors.joining("；")));
                }
                WeighbridgeTicket t = new WeighbridgeTicket();
                t.setIncineratorTenantId(myTenantId);
                service.fill(t, req, c);
                ok.add(t);
            } catch (BizException e) {
                errors.add(new TicketDtos.ImportError(row.line(), e.getMessage()));
            }
        }
        if (!seen.isEmpty()) {
            tickets.findByIncineratorTenantIdAndTicketNoIn(myTenantId, seen).forEach(t ->
                    errors.add(new TicketDtos.ImportError(0, "磅单号 " + t.getTicketNo() + " 已存在")));
        }
        if (!errors.isEmpty()) {
            return new TicketDtos.ImportResult(0, errors);
        }
        if (ok.isEmpty()) {
            throw BizException.badRequest("文件中没有数据行");
        }
        tickets.saveAll(ok);
        ok.forEach(t -> chain.applyDefaults(t, c));
        return new TicketDtos.ImportResult(ok.size(), List.of());
    }

    static String decode(byte[] bytes) {
        try {
            String s = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            return s.startsWith("\uFEFF") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            return new String(bytes, Charset.forName("GB18030"));
        }
    }

    /** 返回数据行（不含表头） */
    private static List<CsvParser.Row> read(InputStream in) throws IOException {
        List<CsvParser.Row> rows = CsvParser.parse(decode(in.readAllBytes()));
        if (rows.isEmpty()) {
            throw BizException.badRequest("文件为空");
        }
        if (rows.size() - 1 > MAX_ROWS) {
            throw BizException.badRequest("单次最多导入 " + MAX_ROWS + " 行");
        }
        return rows.subList(1, rows.size());
    }

    private static BigDecimal decimal(String s, String field) {
        try {
            return new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            throw BizException.badRequest(field + "“" + s.trim() + "”不是有效数字");
        }
    }

    private static LocalDateTime time(String s) {
        String v = s.trim();
        for (DateTimeFormatter f : FORMATS) {
            try {
                return LocalDateTime.parse(v, f);
            } catch (DateTimeParseException ignored) {
                // 尝试下一种格式
            }
        }
        throw BizException.badRequest("过磅时间“" + v + "”格式不正确，应为 yyyy-MM-dd HH:mm");
    }
}
