package com.wastelink.contract;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.PageResult;
import com.wastelink.common.TenantType;
import com.wastelink.common.UserRole;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/contracts")
public class ContractController {
    private final ContractService service;

    public ContractController(ContractService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResult<ContractDtos.ContractSummary>> list(
            @RequestParam(required = false) Contract.Status status,
            @RequestParam(required = false) Contract.Type type,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        return ApiResponse.ok(service.search(SecurityUtils.tenantId(), status, type, kw, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<ContractDtos.ContractView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id, SecurityUtils.tenantId()));
    }

    @PostMapping
    public ApiResponse<ContractDtos.ContractView> create(@Valid @RequestBody ContractDtos.CreateRequest req) {
        requireManager();
        return ApiResponse.ok(service.create(SecurityUtils.tenantId(), req));
    }

    @PutMapping("/{id}")
    public ApiResponse<ContractDtos.ContractView> update(@PathVariable Long id,
                                                         @Valid @RequestBody ContractDtos.UpdateRequest req) {
        requireManager();
        return ApiResponse.ok(service.update(id, SecurityUtils.tenantId(), req));
    }

    @PostMapping("/{id}/confirm")
    public ApiResponse<ContractDtos.ContractView> confirm(@PathVariable Long id,
                                                          @RequestParam(required = false) Integer termsVersion) {
        requireManager();
        return ApiResponse.ok(service.confirm(id, SecurityUtils.tenantId(), termsVersion));
    }

    @PostMapping("/{id}/terminate")
    public ApiResponse<ContractDtos.ContractView> terminate(@PathVariable Long id) {
        SecurityUtils.requireRole(UserRole.OWNER);
        return ApiResponse.ok(service.terminate(id, SecurityUtils.tenantId()));
    }

    @PutMapping("/{id}/fleet")
    public ApiResponse<ContractDtos.ContractView> setFleet(@PathVariable Long id,
                                                           @Valid @RequestBody ContractDtos.FleetRequest req) {
        return ApiResponse.ok(service.setFleet(id, SecurityUtils.tenantId(), req));
    }

    /** 卖方指定默认上游合同，新车次自动关联 */
    @PutMapping("/{id}/default-upstream")
    public ApiResponse<ContractDtos.ContractView> setDefaultUpstream(@PathVariable Long id,
                                                                     @RequestBody ContractDtos.DefaultUpstreamRequest req) {
        SecurityUtils.requireTenantType(TenantType.SUPPLY_CHAIN);
        requireManager();
        return ApiResponse.ok(service.setDefaultUpstream(id, SecurityUtils.tenantId(), req.contractId()));
    }

    /** 本企业哪些主管、操作员负责这份合同（负责人操作） */
    @GetMapping("/{id}/members")
    public ApiResponse<java.util.List<ContractDtos.Member>> members(@PathVariable Long id) {
        SecurityUtils.requireRole(UserRole.OWNER);
        return ApiResponse.ok(service.members(id, SecurityUtils.tenantId()));
    }

    @PutMapping("/{id}/members")
    public ApiResponse<java.util.List<ContractDtos.Member>> setMembers(@PathVariable Long id,
                                                                     @Valid @RequestBody ContractDtos.MembersRequest req) {
        SecurityUtils.requireRole(UserRole.OWNER);
        return ApiResponse.ok(service.setMembers(id, SecurityUtils.tenantId(), req.userIds()));
    }

    /** 新建、修改、确认合同限负责人和主管 */
    private static void requireManager() {
        SecurityUtils.requireRole(UserRole.OWNER, UserRole.SUPERVISOR);
    }
}
