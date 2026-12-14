package com.wastelink.platform;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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

import com.wastelink.common.BusinessException;
import com.wastelink.common.PageResult;
import com.wastelink.security.CurrentUser;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantDtos.TenantView;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.tenant.TenantStatus;
import com.wastelink.tenant.TenantType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 平台管理员：企业审核与启停。路径 /api/platform/** 仅平台管理员可访问。 */
@RestController
@RequestMapping("/api/platform")
public class PlatformController {

    private final TenantRepository tenants;

    public PlatformController(TenantRepository tenants) {
        this.tenants = tenants;
    }

    public record StatusRequest(@NotNull TenantStatus status) {
    }

    public record ApproveRequest(@Size(max = 256) String remark) {
    }

    public record RejectRequest(@NotBlank(message = "请填写驳回原因") @Size(max = 256) String reason) {
    }

    /** 企业列表；审核队列用 status=PENDING_REVIEW。 */
    @GetMapping("/tenants")
    @Transactional(readOnly = true)
    public PageResult<TenantView> tenants(@RequestParam(required = false) TenantType type,
                                          @RequestParam(required = false) TenantStatus status,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        return PageResult.of(tenants.searchAll(type, status, kw,
                PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "id"))), TenantView::of);
    }

    /** 审核通过。审核未通过的企业也可以在复核后通过。 */
    @PostMapping("/tenants/{id}/approve")
    @Transactional
    public TenantView approve(@PathVariable Long id, @Valid @RequestBody(required = false) ApproveRequest req) {
        Tenant t = load(id);
        if (t.getStatus() != TenantStatus.PENDING_REVIEW && t.getStatus() != TenantStatus.REJECTED) {
            throw BusinessException.badRequest("该企业当前状态为“" + t.getStatus().label() + "”，无需审核");
        }
        t.review(true, req == null ? null : req.remark(), CurrentUser.get().userId());
        return TenantView.of(t);
    }

    @PostMapping("/tenants/{id}/reject")
    @Transactional
    public TenantView reject(@PathVariable Long id, @Valid @RequestBody RejectRequest req) {
        Tenant t = load(id);
        if (t.getStatus() != TenantStatus.PENDING_REVIEW) {
            throw BusinessException.badRequest("只有待审核的企业可以驳回");
        }
        t.review(false, req.reason(), CurrentUser.get().userId());
        return TenantView.of(t);
    }

    /** 停用 / 恢复已审核通过的企业。 */
    @PutMapping("/tenants/{id}/status")
    @Transactional
    public TenantView setStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest req) {
        Tenant t = load(id);
        boolean allowed = (t.getStatus() == TenantStatus.ACTIVE && req.status() == TenantStatus.DISABLED)
                || (t.getStatus() == TenantStatus.DISABLED && req.status() == TenantStatus.ACTIVE);
        if (!allowed) {
            throw BusinessException.badRequest("只能停用正常企业或恢复已停用企业；待审核企业请走审核");
        }
        t.setStatus(req.status());
        return TenantView.of(t);
    }

    private Tenant load(Long id) {
        return tenants.findById(id).orElseThrow(() -> BusinessException.notFound("企业"));
    }
}
