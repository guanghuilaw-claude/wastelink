package com.wastelink.quality;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wastelink.common.BizException;
import jakarta.validation.Validator;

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
    private final ObjectMapper om;
    private final Validator validator;

    public ReportController(ReportService service, ObjectMapper om, Validator validator) {
        this.service = service;
        this.om = om;
        this.validator = validator;
    }

    /** multipart：data 为 JSON（ReportRequest），file 为报告扫描件（可选，PDF/JPG/PNG） */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ReportDtos.ReportView> upload(@Valid @RequestPart("data") ReportDtos.ReportRequest data,
                                                     @RequestPart(value = "file", required = false) MultipartFile file) {
        return ApiResponse.ok(service.upload(SecurityUtils.tenantId(), data, file));
    }

    /**
     * 小程序上传：wx.uploadFile 只能带文本表单字段，data 以 JSON 字符串传，file 为拍摄的报告照片（必传）。
     */
    @PostMapping(value = "/mp", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ReportDtos.ReportView> uploadFromMiniProgram(@RequestParam("data") String data,
                                                                    @RequestPart("file") MultipartFile file) {
        ReportDtos.ReportRequest req;
        try {
            req = om.readValue(data, ReportDtos.ReportRequest.class);
        } catch (JsonProcessingException e) {
            throw BizException.badRequest("报告信息格式不正确");
        }
        var errors = validator.validate(req);
        if (!errors.isEmpty()) {
            throw BizException.badRequest(errors.iterator().next().getMessage());
        }
        if (file.isEmpty()) {
            throw BizException.badRequest("请拍摄或选择检测报告照片");
        }
        return ApiResponse.ok(service.upload(SecurityUtils.tenantId(), req, file));
    }

    @GetMapping
    public ApiResponse<List<ReportDtos.ReportView>> list(@RequestParam Long contractId) {
        return ApiResponse.ok(service.listByContract(contractId, SecurityUtils.tenantId()));
    }

    @GetMapping("/pending")
    public ApiResponse<List<ReportDtos.PendingView>> pending() {
        return ApiResponse.ok(service.awaitingMyReview(SecurityUtils.tenantId()));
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
