package com.wastelink.platform;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.wastelink.common.BusinessException;
import com.wastelink.common.PageResult;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantDtos.TenantView;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.tenant.TenantStatus;
import com.wastelink.tenant.TenantType;

import jakarta.validation.constraints.NotNull;

/** 平台管理员：租户管理。路径 /api/platform/** 仅平台管理员可访问。 */
@RestController
@RequestMapping("/api/platform")
public class PlatformController {

    private final TenantRepository tenants;

    public PlatformController(TenantRepository tenants) {
        this.tenants = tenants;
    }

    public record StatusRequest(@NotNull TenantStatus status) {
    }

    @GetMapping("/tenants")
    @Transactional(readOnly = true)
    public PageResult<TenantView> tenants(@RequestParam(required = false) TenantType type,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        return PageResult.of(tenants.searchAll(type, kw,
                PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "id"))), TenantView::of);
    }

    @PutMapping("/tenants/{id}/status")
    @Transactional
    public TenantView setStatus(@PathVariable Long id, @RequestBody @jakarta.validation.Valid StatusRequest req) {
        Tenant t = tenants.findById(id).orElseThrow(() -> BusinessException.notFound("企业"));
        t.setStatus(req.status());
        return TenantView.of(t);
    }
}
