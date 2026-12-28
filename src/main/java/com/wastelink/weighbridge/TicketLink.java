package com.wastelink.weighbridge;

import com.wastelink.common.BaseEntity;
import com.wastelink.contract.Contract;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** 地磅单在买卖链上的一层：买方（供应链服务企业）按哪份收购合同向上游买的这一车。 */
@Entity
@Table(name = "ticket_link")
@Getter
@Setter
public class TicketLink extends BaseEntity {
    private Long ticketId;
    private Long contractId;
    private Long sellerTenantId;
    private Long buyerTenantId;

    void setContract(Contract c) {
        contractId = c.getId();
        sellerTenantId = c.getSellerTenantId();
        buyerTenantId = c.getBuyerTenantId();
    }
}
