package com.wastelink.inspection;

import java.nio.charset.StandardCharsets;

import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import com.wastelink.inspection.InspectionDtos.LinkRequest;
import com.wastelink.inspection.InspectionDtos.RejectRequest;
import com.wastelink.inspection.InspectionDtos.ReportMeta;
import com.wastelink.inspection.InspectionDtos.ReportView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/inspection-reports")
public class InspectionController {

    private final InspectionService service;

    public InspectionController(InspectionService service) {
        this.service = service;
    }

    @GetMapping
    public PageResult<ReportView> list(@RequestParam(required = false) Long contractId,
                                       @RequestParam(required = false) ReportStatus status,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return service.list(contractId, status, page, size);
    }

    @GetMapping("/{id}")
    public ReportView get(@PathVariable Long id) {
        return service.get(id);
    }

    /** multipart：meta 为 JSON，file 为报告文件（PDF/JPG/PNG）。 */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReportView upload(@Valid @RequestPart("meta") ReportMeta meta, @RequestPart("file") MultipartFile file) {
        return service.upload(meta, file);
    }

    @PutMapping("/{id}/weighbills")
    public ReportView link(@PathVariable Long id, @Valid @RequestBody LinkRequest req) {
        return service.linkWeighbills(id, req.weighbillIds());
    }

    @PostMapping("/{id}/confirm")
    public ReportView confirm(@PathVariable Long id) {
        return service.confirm(id);
    }

    @PostMapping("/{id}/reject")
    public ReportView reject(@PathVariable Long id, @Valid @RequestBody RejectRequest req) {
        return service.reject(id, req.reason());
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id) {
        InspectionService.FileDownload f = service.file(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(f.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(f.contentType()))
                .body(f.resource());
    }
}
