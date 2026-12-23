package com.wastelink.user;

import com.wastelink.common.BaseEntity;
import com.wastelink.common.UserRole;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;

@Entity
@Table(name = "app_user")
@Getter
@Setter
// 只更新改过的列：登录时记 lastLoginAt 不能把别人刚改的角色、版本号写回旧值
@DynamicUpdate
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
    /** 写进登录令牌；对不上即失效 */
    private int tokenVersion;

    /** 让此前签发的登录令牌全部失效 */
    public void revokeTokens() {
        tokenVersion++;
    }
}
