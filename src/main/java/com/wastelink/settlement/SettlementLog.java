package com.wastelink.settlement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** 结算单操作记录（需求 6.6）：只增不改，数据库触发器禁止修改和删除。 */
@Entity
@Immutable
@Table(name = "settlement_log")
@Getter
@Setter
public class SettlementLog {
    public enum Action {
        GENERATED("生成结算单"),
        PRICED("填写单价"),
        OVERRIDDEN("人工改价"),
        CONFIRMED("确认"),
        CANCELLED("作废"),
        CHANGE_REQUESTED("申请修改"),
        CHANGE_APPROVED("同意修改"),
        CHANGE_REJECTED("不同意修改");

        private final String label;

        Action(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long settlementId;
    private Long tenantId;
    private Long userId;
    private String operator;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Action action;
    private String detail;
    private String reason;
    @Column(updatable = false)
    private Instant createdAt = Instant.now();
}
