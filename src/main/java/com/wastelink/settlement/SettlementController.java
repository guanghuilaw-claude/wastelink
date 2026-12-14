package com.wastelink.settlement;

import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
import com.wastelink.settlement.SettlementDtos.GenerateRequest;
import com.wastelink.settlement.SettlementDtos.LinePriceRequest;
import com.wastelink.settlement.SettlementDtos.ReasonRequest;
import com.wastelink.settlement.SettlementDtos.SettlementSummary;
import com.wastelink.settlement.SettlementDtos.SettlementView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/settlements")
public class SettlementController {

    private final SettlementService service;

    public SettlementController(SettlementService service) {
        this.service = service;
    }

    @GetMapping
    public PageResult<SettlementSummary> list(@RequestParam(required = false) Long contractId,
                                              @RequestParam(required = false) SettlementStatus status,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return service.list(contractId, status, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SettlementView generate(@Valid @RequestBody GenerateRequest req) {
        return service.generate(req);
    }

    @GetMapping("/{id}")
    public SettlementView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PutMapping("/{id}/lines/{lineId}/price")
    public SettlementView setLinePrice(@PathVariable Long id, @PathVariable Long lineId,
                                       @Valid @RequestBody LinePriceRequest req) {
        return service.setLinePrice(id, lineId, req.unitPrice(), req.reason());
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    public SettlementView removeLine(@PathVariable Long id, @PathVariable Long lineId,
                                     @Valid @RequestBody ReasonRequest req) {
        return service.removeLine(id, lineId, req.reason());
    }

    @PostMapping("/{id}/submit")
    public SettlementView submit(@PathVariable Long id) {
        return service.submit(id);
    }

    @PostMapping("/{id}/confirm")
    public SettlementView confirm(@PathVariable Long id) {
        return service.confirm(id);
    }

    @PostMapping("/{id}/send-back")
    public SettlementView sendBack(@PathVariable Long id, @Valid @RequestBody ReasonRequest req) {
        return service.sendBack(id, req.reason());
    }

    /** 作废：仅限从未双方确认过的结算单。 */
    @PostMapping("/{id}/cancel")
    public SettlementView cancel(@PathVariable Long id, @Valid @RequestBody ReasonRequest req) {
        return service.cancel(id, req.reason());
    }

    /** 已确认的结算单申请修改。 */
    @PostMapping("/{id}/amendment")
    public SettlementView requestAmendment(@PathVariable Long id, @Valid @RequestBody ReasonRequest req) {
        return service.requestAmendment(id, req.reason());
    }

    /** 合同对方同意修改：结算单回到草稿。 */
    @PostMapping("/{id}/amendment/approve")
    public SettlementView approveAmendment(@PathVariable Long id) {
        return service.approveAmendment(id);
    }

    @PostMapping("/{id}/amendment/reject")
    public SettlementView rejectAmendment(@PathVariable Long id, @Valid @RequestBody ReasonRequest req) {
        return service.rejectAmendment(id, req.reason());
    }

    @PostMapping("/{id}/amendment/withdraw")
    public SettlementView withdrawAmendment(@PathVariable Long id) {
        return service.withdrawAmendment(id);
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("结算单-" + id + ".csv", StandardCharsets.UTF_8).build().toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(service.exportCsv(id).getBytes(StandardCharsets.UTF_8));
    }
}
