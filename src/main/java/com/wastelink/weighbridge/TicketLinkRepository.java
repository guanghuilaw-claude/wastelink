package com.wastelink.weighbridge;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TicketLinkRepository extends JpaRepository<TicketLink, Long> {
    List<TicketLink> findByTicketId(Long ticketId);

    List<TicketLink> findByTicketIdIn(Collection<Long> ticketIds);
}
