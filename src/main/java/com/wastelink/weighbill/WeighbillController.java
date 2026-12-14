package com.wastelink.weighbill;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.wastelink.common.PageResult;
import com.wastelink.weighbill.WeighbillDtos.ImportResult;
import com.wastelink.weighbill.WeighbillDtos.LinkPurchaseRequest;
import com.wastelink.weighbill.WeighbillDtos.WeighbillRequest;
import com.wastelink.weighbill.WeighbillDtos.WeighbillView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/weighbills")
public class WeighbillController {

    private final WeighbillService service;

    public WeighbillController(WeighbillService service) {
        this.service = service;
    }

    @GetMapping
    public PageResult<WeighbillView> list(@RequestParam(required = false) Long contractId,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                          @RequestParam(defaultValue = "false") boolean withoutReport,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "50") int size) {
        return service.list(contractId, from, to, withoutReport, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WeighbillView create(@Valid @RequestBody WeighbillRequest req) {
        return service.create(req);
    }

    @PutMapping("/{id}")
    public WeighbillView update(@PathVariable Long id, @Valid @RequestBody WeighbillRequest req) {
        return service.update(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportResult importCsv(@RequestParam Long supplyContractId, @RequestPart("file") MultipartFile file) {
        return service.importCsv(supplyContractId, file);
    }

    /** 导入模板（UTF-8 带 BOM，Excel 可直接打开）。 */
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> importTemplate() {
        String csv = "﻿" + String.join(",", WeighbillService.CSV_HEADER) + "\n"
                + "BD20270115001,粤B12345,王师傅,45.320,15.100,2027-01-15 08:30\n";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''%E5%9C%B0%E7%A3%85%E5%8D%95%E5%AF%BC%E5%85%A5%E6%A8%A1%E6%9D%BF.csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    @PutMapping("/purchase-contract")
    public List<WeighbillView> linkPurchaseContract(@Valid @RequestBody LinkPurchaseRequest req) {
        return service.linkPurchaseContract(req);
    }
}
