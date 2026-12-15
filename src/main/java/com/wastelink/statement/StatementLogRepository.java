package com.wastelink.statement;

import org.springframework.data.repository.Repository;

import java.util.List;

/** 只提供新增和查询，不提供修改、删除。 */
public interface StatementLogRepository extends Repository<StatementLog, Long> {
    StatementLog save(StatementLog log);

    List<StatementLog> findByStatementIdOrderByIdAsc(Long statementId);
}
