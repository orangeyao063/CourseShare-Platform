package com.courseshare.backend.service;

import org.apache.poi.xwpf.usermodel.BreakType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;

/**
 * 把 AI 回答 / 简答题的 Markdown 渲染成 Word（.docx）。
 * <p>
 * 只覆盖课享实际会产出的语法：标题、列表、加粗、代码块、分隔线；
 * 中文用「宋体」字体名，Word 打开时用系统字体渲染，不需要打包字体文件。
 */
public final class DocxWriter {

    private DocxWriter() {
    }

    public static void write(XWPFDocument doc, String title, String markdown) {
        if (title != null && !title.isBlank()) {
            addHeading(doc, title.trim(), 18);
        }
        String text = markdown == null ? "" : markdown;
        String[] lines = text.split("\\R", -1);
        boolean code = false;
        for (String raw : lines) {
            String line = raw == null ? "" : raw.stripTrailing();
            String trimmed = line.strip();
            if (trimmed.startsWith("```")) {
                code = !code;
                continue;
            }
            if (trimmed.isEmpty()) {
                doc.createParagraph();
                continue;
            }
            if (code) {
                addCode(doc, line);
                continue;
            }
            if (trimmed.startsWith("### ")) {
                addHeading(doc, trimmed.substring(4), 13);
                continue;
            }
            if (trimmed.startsWith("## ")) {
                addHeading(doc, trimmed.substring(3), 15);
                continue;
            }
            if (trimmed.startsWith("# ")) {
                addHeading(doc, trimmed.substring(2), 18);
                continue;
            }
            if (trimmed.equals("---") || trimmed.equals("***")) {
                addPageBreak(doc);
                continue;
            }
            if (trimmed.matches("^[-*+]\\s+.*")) {
                addBullet(doc, trimmed.replaceFirst("^[-*+]\\s+", ""));
                continue;
            }
            if (trimmed.matches("^\\d+[.)]\\s+.*")) {
                addIndented(doc, trimmed);
                continue;
            }
            if (trimmed.startsWith("> ")) {
                addQuote(doc, trimmed.substring(2));
                continue;
            }
            addParagraph(doc, trimmed);
        }
    }

    private static void addHeading(XWPFDocument doc, String text, int size) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(160);
        p.setSpacingAfter(100);
        XWPFRun r = p.createRun();
        r.setText(stripInlineMarkdown(text));
        style(r, size, true);
    }

    private static void addParagraph(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(80);
        p.setSpacingBetween(1.25);
        addInline(p, text, 11);
    }

    private static void addBullet(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(60);
        p.setIndentationLeft(360);
        addInline(p, "• " + text, 11);
    }

    private static void addIndented(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(60);
        p.setIndentationLeft(360);
        addInline(p, text, 11);
    }

    private static void addQuote(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(80);
        p.setIndentationLeft(360);
        XWPFRun r = p.createRun();
        r.setText(stripInlineMarkdown(text));
        r.setItalic(true);
        r.setColor("666666");
        style(r, 10, false);
    }

    private static void addCode(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(0);
        p.setIndentationLeft(240);
        XWPFRun r = p.createRun();
        r.setText(text);
        r.setFontFamily("Consolas");
        r.setFontSize(9);
        r.setColor("333333");
    }

    private static void addPageBreak(XWPFDocument doc) {
        XWPFParagraph p = doc.createParagraph();
        p.createRun().addBreak(BreakType.PAGE);
    }

    private static void addInline(XWPFParagraph p, String text, int size) {
        String cleaned = text.replaceAll("\\[([^\\]]+)]\\([^)]*\\)", "$1");
        String[] parts = cleaned.split("\\*\\*", -1);
        boolean bold = false;
        for (String part : parts) {
            if (part.isEmpty()) {
                bold = !bold;
                continue;
            }
            XWPFRun r = p.createRun();
            r.setText(part);
            style(r, size, bold);
            bold = !bold;
        }
    }

    private static void style(XWPFRun r, int size, boolean bold) {
        r.setBold(bold);
        r.setFontSize(size);
        r.setFontFamily("宋体", XWPFRun.FontCharRange.eastAsia);
        r.setFontFamily("Calibri");
    }

    private static String stripInlineMarkdown(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("**", "").replace("`", "");
    }
}
