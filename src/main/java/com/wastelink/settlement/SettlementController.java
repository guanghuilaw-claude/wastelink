package com.wastelink.settlement;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.PageResult;
import com.wastelink.common.UserRole;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/settlements")
public class SettlementController {
    private final SettlementService service;

    public SettlementController(SettlementService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResult<SettlementDtos.SettlementView>> list(
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) Settlement.Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(SecurityUtils.tenantId(), contractId, status, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<SettlementDtos.SettlementView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id, SecurityUtils.tenantId()));
    }

    @PostMapping
    public ApiResponse<SettlementDtos.SettlementView> generate(@Valid @RequestBody SettlementDtos.GenerateRequest req) {
        requireManager();
        return ApiResponse.ok(service.generate(SecurityUtils.tenantId(), req));
    }

    @PutMapping("/{id}/items/{itemId}/price")
    public ApiResponse<SettlementDtos.SettlementView> price(@PathVariable Long id, @PathVariable Long itemId,
                                                            @Valid @RequestBody SettlementDtos.PriceRequest req) {
        requireManager();
        return ApiResponse.ok(service.setNegotiatedPrice(id, itemId, SecurityUtils.tenantId(), req));
    }

    @PostMapping("/{id}/confirm")
    public ApiResponse<SettlementDtos.SettlementView> confirm(@PathVariable Long id) {
        requireManager();
        return ApiResponse.ok(service.confirm(id, SecurityUtils.tenantId()));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<SettlementDtos.SettlementView> cancel(@PathVariable Long id) {
        requireManager();
        return ApiResponse.ok(service.cancel(id, SecurityUtils.tenantId()));
    }

    /** 生成、议价、确认、作废结算单限负责人和主管 */
    private static void requireManager() {
        SecurityUtils.requireRole(UserRole.OWNER, UserRole.SUPERVISOR);
    }
}
