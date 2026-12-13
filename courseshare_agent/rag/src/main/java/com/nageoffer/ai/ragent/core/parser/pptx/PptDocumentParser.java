/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.nageoffer.ai.ragent.core.parser.pptx;

import cn.hutool.core.util.StrUtil;
import com.nageoffer.ai.ragent.core.parser.DocumentParser;
import com.nageoffer.ai.ragent.core.parser.ParserType;
import com.nageoffer.ai.ragent.core.parser.model.Block;
import com.nageoffer.ai.ragent.core.parser.model.HeadingBlock;
import com.nageoffer.ai.ragent.core.parser.model.ListBlock;
import com.nageoffer.ai.ragent.core.parser.model.ParagraphBlock;
import com.nageoffer.ai.ragent.core.parser.model.ParsedDocument;
import com.nageoffer.ai.ragent.core.parser.model.Provenance;
import com.nageoffer.ai.ragent.core.parser.model.TableBlock;
import com.nageoffer.ai.ragent.core.parser.registry.ParseProfile;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hslf.usermodel.HSLFSlide;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hslf.usermodel.HSLFTable;
import org.apache.poi.hslf.usermodel.HSLFTextShape;
import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFNotes;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTextParagraph;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PPT / PPTX 解析器（Apache POI，本地直提）
 * <p>
 * 为什么不用 MinerU：课件绝大多数是文字版，MinerU 要外部 Key、要排队、还要把整份课件传出去；
 * 而它对问答真正有用的产出（标题层级、正文、列表、表格）POI 就能拿到，只是不还原图示与动画。
 * 所以 PPT 走本地，MinerU 留给扫描版 PDF 这类本地怎么都提不干净的格式。
 * <p>
 * 输出约定：**每一页一个一级标题**（{@code 第 N 页 · 页标题}），页码同时写进 {@link Provenance#slideNo()}，
 * 这样「第 5 页讲了什么」这类提问既能命中章节，也能在引用面板显示页码。
 * <p>
 * 讲者备注一并收进正文（前缀 {@code 【备注】}）：课件备注往往就是老师口述的讲解，问答价值高于提纲。
 */
@Slf4j
@Component
public class PptDocumentParser implements DocumentParser {

    /**
     * options 字段：文件名，写入 Provenance.sourceFile
     */
    public static final String OPT_SOURCE_FILE = "sourceFile";

    private static final Set<String> MIME_TYPES = Set.of(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
            "application/vnd.ms-powerpoint"
    );

    private static final String UNTITLED = "（无标题页）";

    private static final String NOTE_PREFIX = "【备注】";

    @Override
    public String getParserType() {
        return ParserType.PPT.getType();
    }

    @Override
    public Map<ParseProfile, Set<String>> supportedMimeTypes() {
        return Map.of(ParseProfile.FAST, MIME_TYPES);
    }

    @Override
    public ParsedDocument parseStructured(byte[] content, String mimeType, Map<String, Object> options) {
        if (content == null || content.length == 0) {
            throw new ServiceException("PPT 解析输入字节为空");
        }
        String sourceFile = options == null ? null : StrUtil.toStringOrNull(options.get(OPT_SOURCE_FILE));
        if (StrUtil.isBlank(sourceFile)) {
            sourceFile = "ppt";
        }
        boolean legacy = isLegacyPpt(mimeType, sourceFile);

        List<Block> blocks = legacy
                ? parseLegacy(content, sourceFile)
                : parseOoxml(content, sourceFile);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("parser", getParserType());
        metadata.put("slideCount", countSlides(blocks));
        metadata.put("legacyFormat", legacy);
        log.info("PPT 解析完成: file={}, 格式={}, 块数={}", sourceFile, legacy ? "ppt" : "pptx", blocks.size());
        return ParsedDocument.of(blocks, metadata);
    }

    /**
     * 老格式 .ppt 与 .pptx 的 MIME 不同，但 Tika 偶尔把 pptx 探成 ms-powerpoint，故再用文件名兜一层
     */
    private boolean isLegacyPpt(String mimeType, String sourceFile) {
        String lower = StrUtil.nullToEmpty(mimeType).toLowerCase();
        if (lower.contains("presentationml") || lower.contains("slideshow")) {
            return false;
        }
        return lower.contains("ms-powerpoint") || StrUtil.endWithIgnoreCase(sourceFile, ".ppt");
    }

    private List<Block> parseOoxml(byte[] content, String sourceFile) {
        List<Block> blocks = new ArrayList<>();
        try (XMLSlideShow show = new XMLSlideShow(new ByteArrayInputStream(content))) {
            int pageNo = 0;
            for (XSLFSlide slide : show.getSlides()) {
                pageNo++;
                Provenance prov = Provenance.ofSlide(sourceFile, pageNo);
                String title = null;
                List<Block> body = new ArrayList<>();
                for (XSLFShape shape : slide.getShapes()) {
                    if (shape instanceof XSLFTable table) {
                        appendTable(body, prov, table.getRows().stream()
                                .map(row -> row.getCells().stream()
                                        .map(XSLFTableCell::getText)
                                        .toList())
                                .toList());
                        continue;
                    }
                    if (!(shape instanceof XSLFTextShape textShape)) {
                        continue;
                    }
                    boolean titleShape = textShape.getPlaceholder() == Placeholder.TITLE
                            || textShape.getPlaceholder() == Placeholder.CENTERED_TITLE;
                    if (titleShape && title == null) {
                        title = normalize(textShape.getText());
                        continue;
                    }
                    appendParagraphs(body, prov, textShape.getTextParagraphs().stream()
                            .map(p -> new TextLine(p.getText(), p.isBullet()))
                            .toList());
                }
                appendSlide(blocks, prov, title, body);
                appendNotes(blocks, prov, notesText(slide.getNotes()));
            }
            return blocks;
        } catch (IOException e) {
            throw new ServiceException("PPTX 解析失败: " + e.getMessage());
        }
    }

    /**
     * 老格式 .ppt 走 HSLF：它的段落 API 与 XSLF 不同且没有可靠的占位符枚举，
     * 这里按「首个单行短文本当标题、其余按行成段」处理——结构精度换兼容性，老课件能读出来就够
     */
    private List<Block> parseLegacy(byte[] content, String sourceFile) {
        List<Block> blocks = new ArrayList<>();
        try (HSLFSlideShow show = new HSLFSlideShow(new ByteArrayInputStream(content))) {
            int pageNo = 0;
            for (HSLFSlide slide : show.getSlides()) {
                pageNo++;
                Provenance prov = Provenance.ofSlide(sourceFile, pageNo);
                String title = null;
                List<Block> body = new ArrayList<>();
                for (org.apache.poi.hslf.usermodel.HSLFShape shape : slide.getShapes()) {
                    if (shape instanceof HSLFTable table) {
                        List<List<String>> rows = new ArrayList<>();
                        for (int r = 0; r < table.getNumberOfRows(); r++) {
                            List<String> cells = new ArrayList<>();
                            for (int c = 0; c < table.getNumberOfColumns(); c++) {
                                cells.add(table.getCell(r, c) == null ? "" : table.getCell(r, c).getText());
                            }
                            rows.add(cells);
                        }
                        appendTable(body, prov, rows);
                        continue;
                    }
                    if (!(shape instanceof HSLFTextShape textShape)) {
                        continue;
                    }
                    String text = normalize(textShape.getText());
                    if (StrUtil.isBlank(text)) {
                        continue;
                    }
                    if (title == null && !text.contains("\n") && text.length() <= 60) {
                        title = text;
                        continue;
                    }
                    for (String line : text.split("\n")) {
                        if (StrUtil.isNotBlank(line)) {
                            body.add(new ParagraphBlock(prov, line.trim()));
                        }
                    }
                }
                appendSlide(blocks, prov, title, body);
                appendNotes(blocks, prov, notesText(slide.getNotes()));
            }
            return blocks;
        } catch (IOException e) {
            throw new ServiceException("PPT 解析失败: " + e.getMessage());
        }
    }

    /**
     * 一页 = 一个一级标题 + 该页正文；标题缺失时不编造，用占位符说明
     */
    private void appendSlide(List<Block> blocks, Provenance prov, String title, List<Block> body) {
        String heading = StrUtil.isBlank(title)
                ? "第 " + prov.slideNo() + " 页 · " + UNTITLED
                : "第 " + prov.slideNo() + " 页 · " + title;
        blocks.add(new HeadingBlock(prov, 1, heading));
        blocks.addAll(body);
    }

    private void appendNotes(List<Block> blocks, Provenance prov, String notes) {
        if (StrUtil.isBlank(notes)) {
            return;
        }
        blocks.add(new ParagraphBlock(prov, NOTE_PREFIX + notes));
    }

    /**
     * 段落与列表分开：项目符号是课件的主要结构信息，压成一段会丢掉层级
     */
    private void appendParagraphs(List<Block> target, Provenance prov, List<TextLine> lines) {
        List<String> bullets = new ArrayList<>();
        for (TextLine line : lines) {
            String text = normalize(line.text());
            if (StrUtil.isBlank(text)) {
                continue;
            }
            if (line.bullet()) {
                bullets.add(text);
                continue;
            }
            flushBullets(target, prov, bullets);
            target.add(new ParagraphBlock(prov, text));
        }
        flushBullets(target, prov, bullets);
    }

    private void flushBullets(List<Block> target, Provenance prov, List<String> bullets) {
        if (!bullets.isEmpty()) {
            target.add(new ListBlock(prov, false, List.copyOf(bullets)));
            bullets.clear();
        }
    }

    private void appendTable(List<Block> target, Provenance prov, List<List<String>> rows) {
        List<List<String>> cleaned = new ArrayList<>();
        for (List<String> row : rows) {
            List<String> cells = new ArrayList<>(row.size());
            for (String cell : row) {
                cells.add(normalize(cell));
            }
            if (cells.stream().anyMatch(StrUtil::isNotBlank)) {
                cleaned.add(cells);
            }
        }
        if (cleaned.isEmpty()) {
            return;
        }
        List<String> headers = cleaned.get(0);
        List<List<String>> body = cleaned.size() > 1 ? cleaned.subList(1, cleaned.size()) : List.of();
        target.add(new TableBlock(prov, headers, List.copyOf(body)));
    }

    /**
     * 只取备注正文，跳过页脚/日期/页码占位符
     * <p>
     * 备注页自带这三个占位符，全量遍历会把「1.7.2013」这类日期当成老师的讲解写进知识库
     */
    private String notesText(XSLFNotes notes) {
        if (notes == null) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (XSLFShape shape : notes.getShapes()) {
            if (!(shape instanceof XSLFTextShape textShape)) {
                continue;
            }
            Placeholder placeholder = textShape.getPlaceholder();
            if (placeholder != null && placeholder != Placeholder.BODY) {
                continue;
            }
            String text = normalize(textShape.getText());
            if (StrUtil.isNotBlank(text)) {
                parts.add(text);
            }
        }
        return String.join("\n", parts);
    }

    private String notesText(org.apache.poi.hslf.usermodel.HSLFNotes notes) {
        if (notes == null) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (org.apache.poi.hslf.usermodel.HSLFShape shape : notes.getShapes()) {
            if (shape instanceof HSLFTextShape textShape) {
                String text = normalize(textShape.getText());
                if (StrUtil.isNotBlank(text)) {
                    parts.add(text);
                }
            }
        }
        return String.join("\n", parts);
    }

    /**
     * 归一化：POI 取出的文本带零宽字符与制表，且常有多余空行，直接入库会污染向量
     */
    private String normalize(String text) {
        if (text == null) {
            return null;
        }
        String cleaned = text.replace('\u000b', '\n')
                .replace("\u00a0", " ")
                .replace("\u200b", "")
                .replace("\t", " ");
        List<String> lines = new ArrayList<>();
        for (String line : cleaned.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                lines.add(trimmed);
            }
        }
        return String.join("\n", lines).trim();
    }

    /**
     * metadata 用的页数：一级标题就是一个页标题，按前缀数比再遍历一遍省事
     */
    private int countSlides(List<Block> blocks) {
        int count = 0;
        for (Block block : blocks) {
            if (block instanceof HeadingBlock heading && heading.text().startsWith("第 ")) {
                count++;
            }
        }
        return count;
    }

    /**
     * 段落中间表示：POI 的两种 SlideShow 泛型不同，先归一成这个再走同一套组装逻辑
     */
    private record TextLine(String text, boolean bullet) {
    }
}
