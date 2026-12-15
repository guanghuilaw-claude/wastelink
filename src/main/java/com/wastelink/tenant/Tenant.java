package com.wastelink.tenant;

import com.wastelink.common.BaseEntity;
import com.wastelink.common.TenantType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "tenant")
@Getter
@Setter
public class Tenant extends BaseEntity {
    /** PENDING_REVIEW 待审核；ACTIVE 正常；REJECTED 审核未通过；DISABLED 平台停用 */
    public enum Status {
        PENDING_REVIEW("待审核"), ACTIVE("正常"), REJECTED("未通过"), DISABLED("已停用");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private String name;
    @Enumerated(EnumType.STRING)
    private TenantType type;
    private String creditCode;
    private String contactName;
    private String contactPhone;
    private String address;
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING_REVIEW;
    /** 驳回原因 */
    private String reviewNote;
    private Instant reviewedAt;
}
