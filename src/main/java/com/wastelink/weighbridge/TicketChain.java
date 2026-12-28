package com.wastelink.weighbridge;

import com.wastelink.access.ContractAccess;
import com.wastelink.common.BizException;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 地磅单的买卖链：焚烧厂 ← 供货合同卖方 ← 它的上游 ← … 每一层由买料的那家自己关联，彼此看不到对方那层的合同。
 * 调用方须先锁住地磅单行（{@link WeighbridgeTicketRepository#findForUpdate}），避免两层同时改动。
 */
@Component
class TicketChain {
    private final TicketLinkRepository links;
    private final ContractRepository contracts;
    private final ContractAccess access;
    private final JdbcTemplate jdbc;

    TicketChain(TicketLinkRepository links, ContractRepository contracts, ContractAccess access, JdbcTemplate jdbc) {
        this.links = links;
        this.contracts = contracts;
        this.access = access;
        this.jdbc = jdbc;
    }

    /** 本企业设置（或用 null 取消）这一车的上游收购合同 */
    void setUpstream(WeighbridgeTicket t, Long me, Long upstreamId) {
        Contract supply = contracts.findById(t.getContractId()).orElseThrow();
        List<TicketLink> chain = new ArrayList<>(links.findByTicketId(t.getId()));
        // 只有这一车的卖方才有上游可言；不在链上的企业按看不到处理
        Contract sale = me.equals(supply.getSellerTenantId()) ? supply
                : bySeller(chain, me).flatMap(l -> contracts.findById(l.getContractId())).orElse(null);
        access.require(sale, "地磅单");

        TicketLink mine = byBuyer(chain, me).orElse(null);
        if (mine != null) {
            if (mine.getContractId().equals(upstreamId)) {
                return;
            }
            ensureCanUnlink(t, mine, chain);
        }
        if (upstreamId == null) {
            if (mine != null) {
                links.delete(mine);
            }
            return;
        }

        Contract up = contracts.findById(upstreamId)
                .filter(c -> c.getType() == Contract.Type.PURCHASE && me.equals(c.getBuyerTenantId()) && access.canSee(c))
                .orElseThrow(() -> BizException.notFound("收购合同"));
        if (up.getStatus() != Contract.Status.ACTIVE) {
            throw BizException.badRequest("收购合同未生效");
        }
        LocalDate day = day(t);
        if (!up.coversDate(day)) {
            throw BizException.badRequest("过磅日期 " + day + " 不在该收购合同有效期（"
                    + up.getStartDate() + " 至 " + up.getEndDate() + "）内");
        }
        if (mine != null) {
            chain.remove(mine);
        }
        if (members(supply, chain).contains(up.getSellerTenantId())) {
            throw BizException.badRequest("这份合同的卖方已经在这一车的买卖链里，不能再作为上游");
        }
        TicketLink l = mine != null ? mine : new TicketLink();
        l.setTicketId(t.getId());
        l.setContract(up);
        chain.add(links.save(l));
        extend(t, supply, chain);
    }

    /** 新录入的车次：按各层的默认上游依次关联 */
    void applyDefaults(WeighbridgeTicket t, Contract supply) {
        extend(t, supply, new ArrayList<>());
    }

    /** 焚烧厂改了供货合同或过磅日期（未结算才能改）：去掉不再成立的关联，再按默认上游补上 */
    void afterEdit(WeighbridgeTicket t, Contract supply, boolean contractChanged) {
        List<TicketLink> chain = new ArrayList<>(links.findByTicketId(t.getId()));
        List<TicketLink> kept = new ArrayList<>();
        if (!contractChanged) {
            // 从焚烧厂一侧往上走，断在哪一层，更上游的也随之解除
            Optional<TicketLink> next = byBuyer(chain, supply.getSellerTenantId());
            while (next.isPresent() && contracts.findById(next.get().getContractId()).orElseThrow().coversDate(day(t))) {
                kept.add(next.get());
                next = byBuyer(chain, next.get().getSellerTenantId());
            }
        }
        chain.removeAll(kept);
        links.deleteAll(chain);
        links.flush();
        extend(t, supply, kept);
    }

    private void extend(WeighbridgeTicket t, Contract supply, List<TicketLink> chain) {
        Contract sale = supply;
        for (var l = byBuyer(chain, sale.getSellerTenantId()); l.isPresent(); l = byBuyer(chain, sale.getSellerTenantId())) {
            sale = contracts.findById(l.get().getContractId()).orElseThrow();
        }
        Set<Long> members = members(supply, chain);
        while (sale.getDefaultUpstreamId() != null) {
            Contract up = contracts.findById(sale.getDefaultUpstreamId()).orElseThrow();
            if (up.getStatus() != Contract.Status.ACTIVE || !up.coversDate(day(t))
                    || !members.add(up.getSellerTenantId())) {
                return;
            }
            TicketLink l = new TicketLink();
            l.setTicketId(t.getId());
            l.setContract(up);
            links.save(l);
            sale = up;
        }
    }

    private void ensureCanUnlink(WeighbridgeTicket t, TicketLink mine, List<TicketLink> chain) {
        if (!access.scope().allows(mine.getContractId())) {
            throw BizException.badRequest("这一车已关联本企业另一份收购合同，该合同没有分配给你，请由负责人或经办人修改");
        }
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM settlement_item WHERE ticket_id = ? AND contract_id = ? AND active",
                Integer.class, t.getId(), mine.getContractId());
        if (n != null && n > 0) {
            throw BizException.badRequest("该地磅单已在收购合同下结算，不能更改关联");
        }
        if (byBuyer(chain, mine.getSellerTenantId()).isPresent()) {
            throw BizException.badRequest("上游企业已经接着关联了它的收购合同，须由上游先取消关联");
        }
    }

    private static Set<Long> members(Contract supply, List<TicketLink> chain) {
        Set<Long> s = new HashSet<>(List.of(supply.getBuyerTenantId(), supply.getSellerTenantId()));
        chain.forEach(l -> s.add(l.getSellerTenantId()));
        return s;
    }

    private static Optional<TicketLink> byBuyer(List<TicketLink> chain, Long tenantId) {
        return chain.stream().filter(l -> l.getBuyerTenantId().equals(tenantId)).findFirst();
    }

    private static Optional<TicketLink> bySeller(List<TicketLink> chain, Long tenantId) {
        return chain.stream().filter(l -> l.getSellerTenantId().equals(tenantId)).findFirst();
    }

    private static LocalDate day(WeighbridgeTicket t) {
        return t.getWeighedAt().atZone(TicketService.ZONE).toLocalDate();
    }
}
