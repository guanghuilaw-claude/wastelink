package com.wastelink.contract;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.wastelink.common.PageResult;
import com.wastelink.contract.ContractDtos.ContractSummary;
import com.wastelink.contract.ContractDtos.ContractView;
import com.wastelink.contract.ContractDtos.CreateContractRequest;
import com.wastelink.contract.ContractDtos.FleetAssignmentRequest;
import com.wastelink.contract.ContractDtos.UpdateContractRequest;
import com.wastelink.pricing.PriceQuote;
import com.wastelink.pricing.PricingDtos.QuoteRequest;
import com.wastelink.pricing.PricingDtos.QuoteView;
import com.wastelink.pricing.PricingEngine;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/contracts")
public class ContractController {

    private final ContractService service;

    public ContractController(ContractService service) {
        this.service = service;
    }

    @GetMapping
    public PageResult<ContractSummary> list(@RequestParam(required = false) ContractType type,
                                            @RequestParam(required = false) ContractStatus status,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return service.list(type, status, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContractView create(@Valid @RequestBody CreateContractRequest req) {
        return service.create(req);
    }

    @GetMapping("/{id}")
    public ContractView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public ContractView update(@PathVariable Long id, @Valid @RequestBody UpdateContractRequest req) {
        return service.update(id, req);
    }

    @PostMapping("/{id}/submit")
    public ContractView submit(@PathVariable Long id) {
        return service.submit(id);
    }

    @PostMapping("/{id}/confirm")
    public ContractView confirm(@PathVariable Long id) {
        return service.confirm(id);
    }

    @PostMapping("/{id}/send-back")
    public ContractView sendBack(@PathVariable Long id) {
        return service.sendBack(id);
    }

    @PostMapping("/{id}/terminate")
    public ContractView terminate(@PathVariable Long id) {
        return service.terminate(id);
    }

    @PutMapping("/{id}/fleet")
    public ContractView assignFleet(@PathVariable Long id, @Valid @RequestBody FleetAssignmentRequest req) {
        return service.assignFleet(id, req);
    }

    /** 按合同价格试算。 */
    @PostMapping("/{id}/quote")
    public QuoteView quote(@PathVariable Long id, @Valid @RequestBody QuoteRequest req) {
        PriceQuote q = PricingEngine.quote(service.ruleForCurrentTenant(id), req.lhvKcal(), req.moisturePct());
        return QuoteView.of(q, req.netTon());
    }
}
