package com.wastelink.user;

import com.wastelink.common.ApiResponse;
import com.wastelink.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 统一登录入口：所有角色（含平台管理员）共用。 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    public ApiResponse<UserDtos.RegisterResponse> register(@Valid @RequestBody UserDtos.RegisterRequest req) {
        return ApiResponse.ok(auth.register(req));
    }

    @PostMapping("/login")
    public ApiResponse<UserDtos.LoginResponse> login(@Valid @RequestBody UserDtos.LoginRequest req,
                                                     HttpServletRequest http) {
        return ApiResponse.ok(auth.login(req, http.getRemoteAddr()));
    }

    @PostMapping("/wx-login")
    public ApiResponse<UserDtos.WxLoginResponse> wxLogin(@Valid @RequestBody UserDtos.WxLoginRequest req) {
        return ApiResponse.ok(auth.wxLogin(req));
    }

    @PostMapping("/wx-bind")
    public ApiResponse<UserDtos.LoginResponse> wxBind(@Valid @RequestBody UserDtos.WxBindRequest req,
                                                      HttpServletRequest http) {
        return ApiResponse.ok(auth.wxBind(req, http.getRemoteAddr()));
    }

    @PostMapping("/wx-unbind")
    public ApiResponse<Void> wxUnbind() {
        auth.wxUnbind(SecurityUtils.current().userId());
        return ApiResponse.ok();
    }

    @GetMapping("/me")
    public ApiResponse<UserDtos.AccountInfo> me() {
        return ApiResponse.ok(auth.me(SecurityUtils.current().userId()));
    }

    @PostMapping("/password")
    public ApiResponse<UserDtos.LoginResponse> changePassword(@Valid @RequestBody UserDtos.ChangePasswordRequest req) {
        return ApiResponse.ok(auth.changePassword(SecurityUtils.current().userId(), req));
    }
}
