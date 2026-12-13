package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.UploadedMaterialFile;
import com.courseshare.backend.repository.UploadedMaterialFileRepository;
import org.springframework.security.core.Authentication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 资料文件上传（落本地磁盘，按 yyyyMM 分目录）。
 * 上传成功后返回相对 URL，前端再调 POST /api/materials 建立资料记录。
 */
@RestController
@RequestMapping("/api/uploads")
public class UploadController {

    private static final long MAX_BYTES = 50L * 1024 * 1024;

    // 仅允许安全的文档 / 图片类型；拒绝 html/svg/脚本等可在同源执行的类型，防止存储型 XSS。
    // csv/md/markdown/rtf/json/xml 与 AI 解析器（ParserRegistry）对齐，否则「能解析却传不上来」。
    private static final Set<String> ALLOWED_EXT = Set.of(
            "pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx",
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "txt", "zip",
            "csv", "md", "markdown", "rtf", "json", "xml");

    @Value("${courseshare.upload.dir:./uploads}")
    private String uploadDir;

    private final UploadedMaterialFileRepository uploadedFiles;

    public UploadController(UploadedMaterialFileRepository uploadedFiles) {
        this.uploadedFiles = uploadedFiles;
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                   Authentication authentication) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件为空");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("单份文件不能超过 50MB");
        }

        String original = StringUtils.cleanPath(
                file.getOriginalFilename() == null ? "file" : file.getOriginalFilename());
        if (original.contains("..") || original.contains("/") || original.isEmpty() || original.length() > 255) {
            throw new IllegalArgumentException("文件名不合法");
        }

        String ext = "";
        int dot = original.lastIndexOf('.');
        if (dot >= 0 && dot < original.length() - 1) {
            String candidate = original.substring(dot + 1).toLowerCase();
            if (candidate.matches("[a-z0-9]{1,10}")) {
                ext = "." + candidate;
            }
        }
        // 仅允许安全的文档 / 图片类型；拒绝 html/svg/脚本等可在同源执行的类型，防存储型 XSS
        if (!ALLOWED_EXT.contains(ext.isEmpty() ? "" : ext.substring(1))) {
            throw new IllegalArgumentException("不支持的文件类型，仅允许文档与图片");
        }

        String month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String storedName = UUID.randomUUID().toString().replace("-", "") + ext;

        Path dir = Paths.get(uploadDir, month).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        Path target = dir.resolve(storedName).normalize();
        if (!target.startsWith(dir)) {
            throw new IllegalArgumentException("文件名不合法");
        }
        file.transferTo(target.toFile());

        UploadedMaterialFile upload = new UploadedMaterialFile();
        upload.setUrl("/api/files/" + month + "/" + storedName);
        upload.setOwner(authentication.getName());
        upload.setFileName(original);
        upload.setSize(file.getSize());
        try {
            uploadedFiles.save(upload);
        } catch (RuntimeException e) {
            Files.deleteIfExists(target);
            throw e;
        }

        Map<String, Object> data = new LinkedHashMap<>();
        // 走 /api/files/**：dev 由 vite 的 /api 代理转发，生产由 Nginx 的 /api 反代，无需额外配置
        data.put("url", upload.getUrl());
        data.put("fileName", original);
        data.put("size", file.getSize());
        return ApiResponse.ok(data);
    }
}
