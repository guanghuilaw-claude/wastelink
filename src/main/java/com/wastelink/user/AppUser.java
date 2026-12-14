package com.wastelink.user;

import com.wastelink.common.BaseEntity;
import com.wastelink.common.UserRole;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "app_user")
@Getter
@Setter
public class AppUser extends BaseEntity {
    private Long tenantId;
    private String username;
    private String passwordHash;
    private String displayName;
    private String phone;
    @Enumerated(EnumType.STRING)
    private UserRole role;
    private boolean enabled = true;
    private Instant lastLoginAt;
    /** 绑定的微信小程序 openid；不对外返回 */
    private String wxOpenid;
    private Instant wxBoundAt;
}
