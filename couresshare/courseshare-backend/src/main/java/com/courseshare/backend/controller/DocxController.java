package com.courseshare.backend.controller;

import com.courseshare.backend.service.DocxWriter;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 把 AI 回答 / 简答题的 Markdown 导出成真正的 Word（.docx）。
 * 前端「下载 Word」按钮调用；只在本机生成，不依赖外部服务。
 */
@RestController
@RequestMapping("/api/ai")
public class DocxController {

    private static final MediaType DOCX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    public record DocxRequest(String title, String markdown) {
    }

    @PostMapping("/docx")
    public ResponseEntity<byte[]> docx(@RequestBody(required = false) DocxRequest request) throws IOException {
        String title = request == null || request.title() == null || request.title().isBlank()
                ? "课享文档" : request.title().trim();
        String markdown = request == null || request.markdown() == null ? "" : request.markdown();

        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            DocxWriter.write(doc, title, markdown);
            doc.write(out);
            byte[] bytes = out.toByteArray();

            String filename = sanitize(title) + ".docx";
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(DOCX);
            headers.setContentLength(bytes.length);
            headers.set(HttpHeaders.CONTENT_DISPOSITION,
                    "attachment; filename*=UTF-8''"
                            + URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20"));
            return new ResponseEntity<>(bytes, headers, HttpStatus.OK);
        }
    }

    private String sanitize(String name) {
        String cleaned = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return cleaned.isEmpty() ? "课享文档" : cleaned;
    }
}
