package com.wastelink.platform;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.wastelink.tenant.AppUser;
import com.wastelink.tenant.AppUserRepository;
import com.wastelink.tenant.UserRole;

@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminProperties props;
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrap(AdminProperties props, AppUserRepository users, PasswordEncoder passwordEncoder) {
        this.props = props;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.existsByRole(UserRole.PLATFORM_ADMIN)) {
            return;
        }
        if (!StringUtils.hasText(props.username()) || !StringUtils.hasText(props.password())) {
            log.warn("尚无平台管理员，且未配置 WASTELINK_ADMIN_USERNAME / WASTELINK_ADMIN_PASSWORD，跳过初始化");
            return;
        }
        if (props.password().length() < 12) {
            throw new IllegalStateException("平台管理员初始密码至少 12 位");
        }
        users.save(new AppUser(null, props.username(), passwordEncoder.encode(props.password()), "平台管理员",
                UserRole.PLATFORM_ADMIN));
        log.info("已创建平台管理员账号 {}", props.username());
    }
}
