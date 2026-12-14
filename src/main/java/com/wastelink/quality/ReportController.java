package com.wastelink.quality;

import com.wastelink.common.ApiResponse;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/quality-reports")
public class ReportController {
    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    /** multipart：data 为 JSON（ReportRequest），file 为报告扫描件（可选，PDF/JPG/PNG） */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ReportDtos.ReportView> upload(@Valid @RequestPart("data") ReportDtos.ReportRequest data,
                                                     @RequestPart(value = "file", required = false) MultipartFile file) {
        return ApiResponse.ok(service.upload(SecurityUtils.tenantId(), data, file));
    }

    @GetMapping
    public ApiResponse<List<ReportDtos.ReportView>> list(@RequestParam Long contractId) {
        return ApiResponse.ok(service.listByContract(contractId, SecurityUtils.tenantId()));
    }

    @GetMapping("/{id}")
    public ApiResponse<ReportDtos.ReportView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id, SecurityUtils.tenantId()));
    }

    @PostMapping("/{id}/review")
    public ApiResponse<ReportDtos.ReportView> review(@PathVariable Long id,
                                                     @Valid @RequestBody ReportDtos.ReviewRequest req) {
        return ApiResponse.ok(service.review(id, SecurityUtils.tenantId(), req));
    }

    @PostMapping("/{id}/tickets")
    public ApiResponse<ReportDtos.ReportView> link(@PathVariable Long id, @Valid @RequestBody ReportDtos.LinkRequest req) {
        return ApiResponse.ok(service.linkTickets(id, SecurityUtils.tenantId(), req.ticketIds()));
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id) {
        ReportService.FileRef f = service.file(id, SecurityUtils.tenantId());
        Resource res = new FileSystemResource(f.path());
        MediaType type = MediaTypeFactory.getMediaType(res).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(f.fileName() == null ? "report" : f.fileName(), StandardCharsets.UTF_8)
                        .build().toString())
                .body(res);
    }
}
