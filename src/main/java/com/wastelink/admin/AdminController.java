package com.wastelink.admin;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import com.wastelink.common.PageResult;
import com.wastelink.common.TenantType;
import com.wastelink.pricing.PriceTemplate;
import com.wastelink.pricing.PriceTemplateRepository;
import com.wastelink.pricing.PricingRules;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantDtos;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.user.AppUserRepository;
import com.wastelink.user.UserDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/** 平台管理员接口。路径 /api/admin/** 由安全配置限定为 PLATFORM_ADMIN。 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final TenantRepository tenants;
    private final AppUserRepository users;
    private final PriceTemplateRepository templates;

    public AdminController(TenantRepository tenants, AppUserRepository users, PriceTemplateRepository templates) {
        this.tenants = tenants;
        this.users = users;
        this.templates = templates;
    }

    @GetMapping("/tenants")
    public ApiResponse<PageResult<TenantDtos.TenantView>> tenants(@RequestParam(required = false) TenantType type,
                                                                  @RequestParam(required = false) Tenant.Status status,
                                                                  @RequestParam(required = false) String keyword,
                                                                  @RequestParam(defaultValue = "0") int page,
                                                                  @RequestParam(defaultValue = "20") int size) {
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        return ApiResponse.ok(PageResult.of(tenants.search(type, status, kw, PageRequest.of(page, Math.min(size, 100))),
                TenantDtos.TenantView::of));
    }

    @GetMapping("/tenants/{id}/users")
    public ApiResponse<List<UserDtos.UserView>> tenantUsers(@PathVariable Long id) {
        return ApiResponse.ok(users.findByTenantIdOrderById(id).stream().map(UserDtos.UserView::of).toList());
    }

    public record StatusRequest(Tenant.Status status) {
    }

    public record RejectRequest(@NotBlank(message = "请写明不通过的原因") @Size(max = 500) String reason) {
    }

    /** 待审核的企业数，用于管理页角标 */
    @GetMapping("/tenants/pending-count")
    public ApiResponse<Long> pendingCount() {
        return ApiResponse.ok(tenants.countByStatus(Tenant.Status.PENDING_REVIEW));
    }

    /** 审核通过：企业负责人即可登录 */
    @PostMapping("/tenants/{id}/approve")
    @Transactional
    public ApiResponse<TenantDtos.TenantView> approve(@PathVariable Long id) {
        Tenant t = pending(id);
        t.setStatus(Tenant.Status.ACTIVE);
        t.setReviewNote(null);
        t.setReviewedAt(Instant.now());
        return ApiResponse.ok(TenantDtos.TenantView.of(t));
    }

    /** 审核不通过：必须写明原因，企业登录时会看到 */
    @PostMapping("/tenants/{id}/reject")
    @Transactional
    public ApiResponse<TenantDtos.TenantView> reject(@PathVariable Long id, @Valid @RequestBody RejectRequest req) {
        Tenant t = pending(id);
        t.setStatus(Tenant.Status.REJECTED);
        t.setReviewNote(req.reason().trim());
        t.setReviewedAt(Instant.now());
        return ApiResponse.ok(TenantDtos.TenantView.of(t));
    }

    private Tenant pending(Long id) {
        Tenant t = tenants.findById(id).orElseThrow(() -> BizException.notFound("企业"));
        if (t.getStatus() != Tenant.Status.PENDING_REVIEW) {
            throw BizException.conflict("该企业不在待审核状态");
        }
        return t;
    }

    /** 启用 / 停用已审核通过的企业。停用后该企业所有账号立即无法使用。 */
    @PostMapping("/tenants/{id}/status")
    @Transactional
    public ApiResponse<TenantDtos.TenantView> setStatus(@PathVariable Long id, @RequestBody StatusRequest req) {
        if (req.status() != Tenant.Status.ACTIVE && req.status() != Tenant.Status.DISABLED) {
            throw BizException.badRequest("只能启用或停用企业；注册审核请用“通过”或“不通过”");
        }
        Tenant t = tenants.findById(id).orElseThrow(() -> BizException.notFound("企业"));
        if (t.getStatus() == Tenant.Status.PENDING_REVIEW || t.getStatus() == Tenant.Status.REJECTED) {
            throw BizException.conflict("该企业尚未通过注册审核");
        }
        t.setStatus(req.status());
        return ApiResponse.ok(TenantDtos.TenantView.of(t));
    }

    @GetMapping("/price-template")
    @Transactional(readOnly = true)
    public ApiResponse<PricingRules> getTemplate() {
        return ApiResponse.ok(loadTemplate().toRules());
    }

    /** 修改平台默认价格模板。只影响之后新建的合同，已签合同保留各自的快照。 */
    @PutMapping("/price-template")
    @Transactional
    public ApiResponse<PricingRules> updateTemplate(@Valid @RequestBody PricingRules rules) {
        PriceTemplate t = loadTemplate();
        t.apply(rules);
        return ApiResponse.ok(templates.saveAndFlush(t).toRules());
    }

    private PriceTemplate loadTemplate() {
        return templates.findByDefaultTemplateTrue().orElseThrow(() -> BizException.notFound("平台默认价格模板"));
    }
}
