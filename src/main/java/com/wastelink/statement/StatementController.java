package com.wastelink.statement;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.PageResult;
import com.wastelink.common.UserRole;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/statements")
public class StatementController {
    private final StatementService service;
    private final StatementPdf pdf;

    public StatementController(StatementService service, StatementPdf pdf) {
        this.service = service;
        this.pdf = pdf;
    }

    @GetMapping
    public ApiResponse<PageResult<StatementDtos.StatementView>> list(
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) Statement.Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(SecurityUtils.tenantId(), contractId, status, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<StatementDtos.StatementView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id, SecurityUtils.tenantId()));
    }

    @PostMapping
    public ApiResponse<StatementDtos.StatementView> generate(@Valid @RequestBody StatementDtos.GenerateRequest req) {
        requireManager();
        return ApiResponse.ok(service.generate(SecurityUtils.tenantId(), req));
    }

    @PostMapping("/{id}/confirm")
    public ApiResponse<StatementDtos.StatementView> confirm(@PathVariable Long id) {
        requireManager();
        return ApiResponse.ok(service.confirm(id, SecurityUtils.tenantId()));
    }

    @PostMapping("/{id}/dispute")
    public ApiResponse<StatementDtos.StatementView> dispute(@PathVariable Long id,
                                                            @Valid @RequestBody StatementDtos.DisputeRequest req) {
        requireManager();
        return ApiResponse.ok(service.dispute(id, SecurityUtils.tenantId(), req.reason()));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<StatementDtos.StatementView> cancel(@PathVariable Long id) {
        requireManager();
        return ApiResponse.ok(service.cancel(id, SecurityUtils.tenantId()));
    }

    @GetMapping("/{id}/logs")
    public ApiResponse<List<StatementDtos.LogView>> logs(@PathVariable Long id) {
        return ApiResponse.ok(service.logs(id, SecurityUtils.tenantId()));
    }

    /** 导出 PDF：能看到对账单的人都能导出 */
    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> exportPdf(@PathVariable Long id) {
        StatementDtos.StatementView s = service.get(id, SecurityUtils.tenantId());
        byte[] body = pdf.render(s);
        String name = "对账单-" + s.statementNo() + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
                .body(body);
    }

    /** 生成、确认、提出异议、撤回限负责人和主管 */
    private static void requireManager() {
        SecurityUtils.requireRole(UserRole.OWNER, UserRole.SUPERVISOR);
    }
}
