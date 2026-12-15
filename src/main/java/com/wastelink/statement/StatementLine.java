package com.wastelink.statement;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;

/** 对账单明细快照：生成后不再变化，数据库触发器禁止修改和删除。 */
@Entity
@Immutable
@Table(name = "statement_line")
@Getter
@Setter
public class StatementLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long ticketId;
    private String ticketNo;
    private String plateNo;
    private Instant weighedAt;
    private BigDecimal netWeight;
    private boolean settled;
    private String settlementNo;
    private String tierLabel;
    private BigDecimal unitPrice;
    private BigDecimal amount;
}
