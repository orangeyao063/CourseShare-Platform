package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Course;
import com.courseshare.backend.entity.DownloadLog;
import com.courseshare.backend.entity.Material;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.repository.DownloadLogRepository;
import com.courseshare.backend.repository.MaterialRepository;
import com.courseshare.backend.repository.UploadedMaterialFileRepository;
import com.courseshare.backend.repository.UserRepository;
import com.courseshare.backend.service.MaterialIndexService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/materials")
public class MaterialController {

    private final MaterialRepository materialRepository;
    private final CourseRepository courseRepository;
    private final DownloadLogRepository downloadLogRepository;

    private final UploadedMaterialFileRepository uploadedFiles;
    private final UserRepository users;
    private final MaterialIndexService indexing;

    public MaterialController(MaterialRepository materialRepository,
                              CourseRepository courseRepository,
                              DownloadLogRepository downloadLogRepository,
                              UploadedMaterialFileRepository uploadedFiles,
                              UserRepository users,
                              MaterialIndexService indexing) {
        this.materialRepository = materialRepository;
        this.courseRepository = courseRepository;
        this.downloadLogRepository = downloadLogRepository;
        this.uploadedFiles = uploadedFiles;
        this.users = users;
        this.indexing = indexing;
    }

    /** 下载计数去重窗口：同一 IP + 同一资料在此时间内只计一次，避免连点/脚本刷量。 */
    private static final long DOWNLOAD_DEDUP_MS = 5_000L;
    private static final Map<String, Long> RECENT_DOWNLOADS = new ConcurrentHashMap<>();

    @GetMapping
    public ApiResponse<List<Material>> listByCourse(@RequestParam String courseId) {
        return ApiResponse.ok(materialRepository.findByCourseIdAndStatus(courseId, "active"));
    }

    @GetMapping("/mine")
    public ApiResponse<List<Map<String, Object>>> mine(Authentication authentication) {
        Map<String, String> courseNames = new HashMap<>();
        for (Course course : courseRepository.findAll()) {
            courseNames.put(course.getId(), course.getName());
        }

        List<Material> matched = materialRepository.findByUploaderOpenidOrderByCreatedAtDesc(authentication.getName());

        List<Map<String, Object>> result = new ArrayList<>();
        for (Material material : matched) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", material.getId());
            row.put("title", material.getTitle());
            row.put("fileName", material.getFileName());
            row.put("fileUrl", material.getFileUrl());
            row.put("fileSize", material.getFileSize());
            row.put("courseId", material.getCourseId());
            row.put("courseName", courseNames.getOrDefault(material.getCourseId(), ""));
            row.put("uploaderName", material.getUploaderName());
            row.put("downloads", material.getDownloads());
            row.put("status", material.getStatus());
            row.put("indexStatus", material.getIndexStatus());
            row.put("indexError", material.getIndexError());
            row.put("canRetryIndex", indexing.canRetry(material));
            row.put("createdAt", material.getCreatedAt());
            result.add(row);
        }
        return ApiResponse.ok(result);
    }

    @GetMapping("/{id}")
    public ApiResponse<Material> get(@PathVariable String id) {
        return ApiResponse.ok(materialRepository.findByIdAndStatus(id, "active").orElse(null));
    }

    /**
     * 下载计数：资料 downloads +1、所属课程 downloads +1，并写入 download_logs。
     *
     * 为什么要前端上报：文件由 /api/files/** 静态返回，后端感知不到"下载完成"这件事，
     * 因此由前端在触发下载时调一次。SecurityConfig 中 POST /api/materials/** 已要求登录。
     */
    @PostMapping("/{id}/download")
    @Transactional
    public ApiResponse<Map<String, Object>> recordDownload(@PathVariable String id,
                                                           Authentication authentication,
                                                           HttpServletRequest request) {
        Material material = materialRepository.findByIdAndStatus(id, "active").orElse(null);
        if (material == null) {
            return ApiResponse.fail(404, "资料不存在");
        }

        // 去重：同一 IP + 同一资料短时间内只计一次（返回当前值，前端不会显示成 0）
        String dedupKey = clientIp(request) + ":" + id;
        long nowMs = System.currentTimeMillis();
        Long lastHit = RECENT_DOWNLOADS.get(dedupKey);
        if (lastHit != null && nowMs - lastHit < DOWNLOAD_DEDUP_MS) {
            return ApiResponse.ok(Map.of("downloads",
                    material.getDownloads() == null ? 0 : material.getDownloads()));
        }
        if (RECENT_DOWNLOADS.size() > 5000) {
            RECENT_DOWNLOADS.clear();
        }
        RECENT_DOWNLOADS.put(dedupKey, nowMs);

        courseRepository.incrementDownloads(material.getCourseId());
        if (materialRepository.incrementDownloads(id) == 0) {
            throw new IllegalArgumentException("资料不存在");
        }

        DownloadLog downloadLog = new DownloadLog();
        downloadLog.setMaterialId(id);
        downloadLog.setOpenid(authentication != null && authentication.getName() != null
                ? authentication.getName() : "anonymous");
        downloadLog.setCreatedAt(LocalDateTime.now());
        downloadLogRepository.save(downloadLog);

        return ApiResponse.ok(Map.of("downloads", materialRepository.downloadCount(id)));
    }

    @PostMapping
    @Transactional
    public ApiResponse<Material> create(@RequestBody CreateMaterialRequest request, Authentication authentication) {
        if (request.fileUrl() == null || !request.fileUrl().matches("/api/files/[0-9]{6}/[0-9a-f]{32}[.][a-z0-9]{1,10}")) {
            throw new IllegalArgumentException("请先上传资料文件");
        }
        String owner = authentication.getName();
        var upload = uploadedFiles.findById(request.fileUrl())
                .orElseThrow(() -> new IllegalArgumentException("请先上传资料文件"));
        if (!owner.equals(upload.getOwner())) {
            throw new AccessDeniedException("无权使用该文件");
        }
        if (request.courseId() == null || request.courseId().isBlank()) {
            throw new IllegalArgumentException("请选择课程");
        }
        Course course = courseRepository.findForUpdate(request.courseId())
                .orElseThrow(() -> new IllegalArgumentException("课程不存在"));
        if (course.getStatus() != null && !"active".equals(course.getStatus())) {
            throw new AccessDeniedException("该课程不可上传资料");
        }
        if (request.title() == null || request.title().isBlank() || request.title().strip().length() > 120) {
            throw new IllegalArgumentException("资料标题须为 1 至 120 个字符");
        }

        Material material = new Material();
        material.setId("m-" + java.util.UUID.randomUUID().toString().replace("-", ""));
        material.setCourseId(course.getId());
        material.setTitle(request.title().strip());
        material.setFileName(upload.getFileName());
        material.setFileUrl(upload.getUrl());
        material.setFileSizeBytes(upload.getSize());
        material.setFileSize(request.fileSize() == null || request.fileSize().length() > 20
                ? Long.toString(upload.getSize()) + " B" : request.fileSize());
        material.setStorageMode("local");
        material.setUploaderOpenid(owner);
        material.setUploaderName(users.findById(owner).map(user -> user.getName()).orElse(""));
        material.setCreatedAt(LocalDateTime.now());
        indexing.prepare(material);
        Material saved = materialRepository.save(material);

        int count = course.getMaterialCount() == null ? 0 : course.getMaterialCount();
        course.setMaterialCount(count + 1);
        course.setHasMaterials(true);
        return ApiResponse.ok(saved);
    }

    @PostMapping("/{id}/index/retry")
    public ApiResponse<Void> retryIndex(@PathVariable String id, Authentication authentication) {
        indexing.retry(id, authentication.getName());
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        indexing.deleteMaterial(id);
        return ApiResponse.ok();
    }

    public record CreateMaterialRequest(String courseId, String title, String fileUrl, String fileSize) {
    }

    /** 取真实客户端 IP：经 Nginx 反代时优先 X-Forwarded-For 的第一段。 */
    private String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
