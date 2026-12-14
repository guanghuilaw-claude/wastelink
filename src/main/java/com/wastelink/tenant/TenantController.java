package com.wastelink.tenant;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.wastelink.tenant.TenantDtos.CreateUserRequest;
import com.wastelink.tenant.TenantDtos.PartnerView;
import com.wastelink.tenant.TenantDtos.ResetPasswordRequest;
import com.wastelink.tenant.TenantDtos.TenantView;
import com.wastelink.tenant.TenantDtos.UpdateTenantRequest;
import com.wastelink.tenant.TenantDtos.UpdateUserRequest;
import com.wastelink.tenant.TenantDtos.UserView;

import jakarta.validation.Valid;

@RestController
public class TenantController {

    private final TenantService service;

    public TenantController(TenantService service) {
        this.service = service;
    }

    @GetMapping("/api/tenant")
    public TenantView myTenant() {
        return service.myTenant();
    }

    @PutMapping("/api/tenant")
    public TenantView updateMyTenant(@Valid @RequestBody UpdateTenantRequest req) {
        return service.updateMyTenant(req);
    }

    @GetMapping("/api/partners")
    public List<PartnerView> partners(@RequestParam(required = false) TenantType type,
                                      @RequestParam(required = false) String keyword) {
        return service.searchPartners(type, keyword);
    }

    @GetMapping("/api/users")
    public List<UserView> users() {
        return service.listUsers();
    }

    @PostMapping("/api/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserView createUser(@Valid @RequestBody CreateUserRequest req) {
        return service.createUser(req);
    }

    @PutMapping("/api/users/{id}")
    public UserView updateUser(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest req) {
        return service.updateUser(id, req);
    }

    @PostMapping("/api/users/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@PathVariable Long id, @Valid @RequestBody ResetPasswordRequest req) {
        service.resetPassword(id, req.password());
    }
}
