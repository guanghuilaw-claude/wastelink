package com.wastelink.weighbridge;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import com.wastelink.common.PageResult;
import com.wastelink.common.TenantType;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {
    private final TicketService service;
    private final TicketCsvImporter importer;

    public TicketController(TicketService service, TicketCsvImporter importer) {
        this.service = service;
        this.importer = importer;
    }

    /** 查询地磅单；日期为北京时间，含起止两天。 */
    @GetMapping
    public ApiResponse<PageResult<TicketDtos.TicketView>> list(
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String plateNo,
            @RequestParam(required = false) Boolean hasReport,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.search(SecurityUtils.tenantId(), contractId,
                from == null ? null : TicketService.toInstant(from.atStartOfDay()),
                to == null ? null : TicketService.toInstant(to.plusDays(1).atStartOfDay()),
                StringUtils.hasText(plateNo) ? plateNo.trim().toUpperCase() : null, hasReport, page, size));
    }

    @PostMapping
    public ApiResponse<TicketDtos.TicketView> create(@Valid @RequestBody TicketDtos.TicketRequest req) {
        SecurityUtils.requireTenantType(TenantType.INCINERATOR);
        return ApiResponse.ok(service.create(SecurityUtils.tenantId(), req));
    }

    @PutMapping("/{id}")
    public ApiResponse<TicketDtos.TicketView> update(@PathVariable Long id,
                                                     @Valid @RequestBody TicketDtos.TicketRequest req) {
        SecurityUtils.requireTenantType(TenantType.INCINERATOR);
        return ApiResponse.ok(service.update(id, SecurityUtils.tenantId(), req));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        SecurityUtils.requireTenantType(TenantType.INCINERATOR);
        service.delete(id, SecurityUtils.tenantId());
        return ApiResponse.ok();
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<TicketDtos.ImportResult> importCsv(@RequestParam Long contractId,
                                                          @RequestPart("file") MultipartFile file) throws IOException {
        SecurityUtils.requireTenantType(TenantType.INCINERATOR);
        if (file.isEmpty()) {
            throw BizException.badRequest("请选择文件");
        }
        return ApiResponse.ok(importer.importCsv(SecurityUtils.tenantId(), contractId, file.getInputStream()));
    }

    @PutMapping("/{id}/source-contract")
    public ApiResponse<TicketDtos.TicketView> setSource(@PathVariable Long id,
                                                        @RequestBody TicketDtos.SourceContractRequest req) {
        SecurityUtils.requireTenantType(TenantType.SUPPLY_CHAIN);
        return ApiResponse.ok(service.setSourceContract(id, SecurityUtils.tenantId(), req.sourceContractId()));
    }
}
