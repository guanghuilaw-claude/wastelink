package com.wastelink.tenant;

import com.wastelink.common.BaseEntity;
import com.wastelink.common.TenantType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "tenant")
@Getter
@Setter
public class Tenant extends BaseEntity {
    public enum Status { ACTIVE, DISABLED }

    private String name;
    @Enumerated(EnumType.STRING)
    private TenantType type;
    private String creditCode;
    private String contactName;
    private String contactPhone;
    private String address;
    @Enumerated(EnumType.STRING)
    private Status status = Status.ACTIVE;
}
