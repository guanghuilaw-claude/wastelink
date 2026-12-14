package com.wastelink.fleet;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** 司机。不设平台账号，由所属企业录入。 */
@Entity
@Table(name = "driver")
@Getter
@Setter
public class Driver extends BaseEntity {
    public enum EmploymentType {
        EMPLOYED("雇佣"), AFFILIATED("挂靠");
        private final String label;

        EmploymentType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private Long tenantId;
    private String name;
    private String phone;
    private String idCardNo;
    private String licenseNo;
    @Enumerated(EnumType.STRING)
    private EmploymentType employmentType;
    private boolean enabled = true;
    private String remark;
}
