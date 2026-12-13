package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Material;
import com.courseshare.backend.entity.Report;
import com.courseshare.backend.repository.MaterialRepository;
import com.courseshare.backend.repository.ReportRepository;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportRepository reportRepository;
    private final MaterialRepository materialRepository;

    public ReportController(ReportRepository reportRepository, MaterialRepository materialRepository) {
        this.reportRepository = reportRepository;
        this.materialRepository = materialRepository;
    }

    @PostMapping
    public ApiResponse<Report> submit(@RequestBody ReportRequest request, Authentication authentication) {
        if (authentication == null) {
            return ApiResponse.fail(401, "请先登录");
        }
        if (isBlank(request.targetType()) || isBlank(request.targetId())) {
            throw new IllegalArgumentException("举报信息不完整");
        }
        if (request.reason() != null && request.reason().length() > 255) {
            throw new IllegalArgumentException("举报说明不能超过 255 字");
        }
        Report report = new Report();
        report.setReporterOpenid(authentication.getName());
        report.setTargetType(request.targetType());
        report.setTargetId(request.targetId());
        report.setTargetTitle(request.targetTitle());
        report.setReportType(request.reportType());
        report.setReason(request.reason());
        report.setCreatedAt(LocalDateTime.now());
        // 顺手把目标标题带出来，方便管理端展示「举报了什么」而无需再查一次
        if ("material".equals(report.getTargetType())) {
            Material m = materialRepository.findById(report.getTargetId()).orElse(null);
            if (m != null) report.setTargetTitle(m.getTitle());
        }
        return ApiResponse.ok(reportRepository.save(report));
    }

    public record ReportRequest(String targetType, String targetId, String targetTitle, String reportType, String reason) {
    }

    /** 管理员：列出待处理举报。 */
    @GetMapping("/pending")
    public ApiResponse<List<Report>> pending() {
        List<Report> list = reportRepository.findAll().stream()
                .filter(r -> "pending".equals(r.getStatus())).toList();
        return ApiResponse.ok(list);
    }

    @PostMapping("/{id}/handle")
    public ApiResponse<Report> handle(@PathVariable Long id, @RequestBody(required = false) java.util.Map<String, String> body) {
        Report report = reportRepository.findById(id).orElse(null);
        if (report == null) return ApiResponse.ok();
        report.setStatus("handled");
        report.setHandled(true);
        if (body != null) report.setHandler(body.get("handler"));
        return ApiResponse.ok(reportRepository.save(report));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
