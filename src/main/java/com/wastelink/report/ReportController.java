package com.wastelink.report;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.wastelink.contract.ContractType;

@RestController
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    /**
     * 汇总统计。
     *
     * @param groupBy        COUNTERPARTY 按合作方 / MONTH 按月 / TIER 按热值档位
     * @param direction      SALES 本企业作为卖方（默认）/ PURCHASES 作为买方
     * @param includePending 是否包含未确认的结算单
     */
    @GetMapping("/api/reports/summary")
    public ReportService.Summary summary(@RequestParam(defaultValue = "MONTH") ReportService.GroupBy groupBy,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                         @RequestParam(defaultValue = "SALES") String direction,
                                         @RequestParam(required = false) ContractType contractType,
                                         @RequestParam(defaultValue = "false") boolean includePending) {
        return service.summary(groupBy, from, to, direction, contractType, includePending);
    }
}
