package com.wastelink.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** 对账单操作记录：只增不改。 */
@Entity
@Immutable
@Table(name = "statement_log")
@Getter
@Setter
public class StatementLog {
    public enum Action {
        GENERATED("生成对账单"), CONFIRMED("确认"), DISPUTED("提出异议"), CANCELLED("撤回");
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
    private Long statementId;
    private Long tenantId;
    private Long userId;
    private String operator;
    @Enumerated(EnumType.STRING)
    private Action action;
    private String detail;
    private String reason;
    @Column(updatable = false)
    private Instant createdAt = Instant.now();
}
