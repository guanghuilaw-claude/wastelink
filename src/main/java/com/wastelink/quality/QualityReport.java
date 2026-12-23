package com.wastelink.quality;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** 第三方检测报告。热值、含水率以报告为准。 */
@Entity
@Table(name = "quality_report")
@Getter
@Setter
public class QualityReport extends BaseEntity {
    public enum Status {
        PENDING("待焚烧厂确认"), CONFIRMED("已确认"), REJECTED("已退回");
        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private String reportNo;
    private Long contractId;
    private Long uploadedByTenantId;
    private String labName;
    private LocalDate sampledOn;
    private LocalDate reportedOn;
    private Integer calorificValue;
    private BigDecimal moisture;
    private String fileName;
    private String filePath;
    @Enumerated(EnumType.STRING)
    private Status status;
    private Instant confirmedAt;
    private String remark;
    /** 内容版本：关联的磅单有增减时加 1，确认时核对 */
    private int revision;
}
