package com.wastelink.tenant;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import com.wastelink.common.TenantType;
import com.wastelink.common.UserRole;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {
    private final TenantRepository repo;

    public TenantController(TenantRepository repo) {
        this.repo = repo;
    }

    /** 本企业资料 */
    @GetMapping("/me")
    public ApiResponse<TenantDtos.TenantView> me() {
        return ApiResponse.ok(TenantDtos.TenantView.of(load()));
    }

    /** 修改本企业资料（负责人）。企业类型和信用代码不可改。 */
    @PutMapping("/me")
    @Transactional
    public ApiResponse<TenantDtos.TenantView> update(@Valid @RequestBody TenantDtos.UpdateProfileRequest req) {
        SecurityUtils.requireRole(UserRole.OWNER);
        Tenant t = load();
        t.setName(req.name().trim());
        t.setContactName(req.contactName());
        t.setContactPhone(req.contactPhone());
        t.setAddress(req.address());
        return ApiResponse.ok(TenantDtos.TenantView.of(t));
    }

    /** 企业名录，用于签合同时选择对方。 */
    @GetMapping("/directory")
    public ApiResponse<List<TenantDtos.DirectoryEntry>> directory(@RequestParam(required = false) TenantType type,
                                                                 @RequestParam(required = false) String keyword) {
        SecurityUtils.tenantId();
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        return ApiResponse.ok(repo.directory(type, kw, PageRequest.of(0, 500)).stream()
                .map(TenantDtos.DirectoryEntry::of).toList());
    }

    private Tenant load() {
        return repo.findById(SecurityUtils.tenantId()).orElseThrow(() -> BizException.notFound("企业"));
    }
}
