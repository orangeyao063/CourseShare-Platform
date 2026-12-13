package com.courseshare.backend;

import com.courseshare.backend.service.DocxWriter;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DocxWriterTest {

    @Test
    void writesChineseDocx() throws Exception {
        XWPFDocument doc = new XWPFDocument();
        DocxWriter.write(doc, "测试文档",
                "# 简答题\n\n1. **题目**：数据库索引的作用？\n   参考答案：加速查询。\n\n- 列表项\n\n```\ncode\n```");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        doc.write(out);
        assertTrue(out.size() > 0);
        Files.write(Path.of("target/docx-smoke.docx"), out.toByteArray());

        try (XWPFDocument read = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()));
             XWPFWordExtractor extractor = new XWPFWordExtractor(read)) {
            String text = extractor.getText();
            assertTrue(text.contains("测试文档"), "标题缺失: " + text);
            assertTrue(text.contains("数据库索引"), "题目缺失: " + text);
            assertTrue(text.contains("加速查询"), "答案缺失: " + text);
        }
    }
}
