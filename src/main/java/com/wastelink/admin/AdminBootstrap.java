package com.wastelink.admin;

import com.wastelink.common.UserRole;
import com.wastelink.user.AppUser;
import com.wastelink.user.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** 首次启动时创建平台管理员（需配置 ADMIN_PASSWORD）。 */
@Component
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final AdminProperties props;

    public AdminBootstrap(AppUserRepository users, PasswordEncoder encoder, AdminProperties props) {
        this.users = users;
        this.encoder = encoder;
        this.props = props;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.existsByRole(UserRole.PLATFORM_ADMIN)) {
            return;
        }
        if (!StringUtils.hasText(props.password()) || props.password().length() < 8) {
            log.warn("尚无平台管理员。设置环境变量 ADMIN_PASSWORD（至少 8 位）后重启即可创建管理员账号 {}",
                    props.username());
            return;
        }
        AppUser u = new AppUser();
        u.setUsername(props.username());
        u.setPasswordHash(encoder.encode(props.password()));
        u.setDisplayName("平台管理员");
        u.setRole(UserRole.PLATFORM_ADMIN);
        users.save(u);
        log.info("已创建平台管理员账号 {}", props.username());
    }
}
