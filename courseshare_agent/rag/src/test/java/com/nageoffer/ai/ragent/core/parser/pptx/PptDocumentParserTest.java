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

import com.nageoffer.ai.ragent.core.parser.model.Block;
import com.nageoffer.ai.ragent.core.parser.model.HeadingBlock;
import com.nageoffer.ai.ragent.core.parser.model.ListBlock;
import com.nageoffer.ai.ragent.core.parser.model.ParagraphBlock;
import com.nageoffer.ai.ragent.core.parser.model.ParsedDocument;
import com.nageoffer.ai.ragent.core.parser.model.TableBlock;
import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFNotes;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xslf.usermodel.XSLFTextParagraph;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PPT 解析器回归：用 POI 现场造一份多页课件，验证标题/正文/列表/表格/备注/页码都能取到
 */
class PptDocumentParserTest {

    private static final String PPTX_MIME =
            "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    private final PptDocumentParser parser = new PptDocumentParser();

    @Test
    @DisplayName("按页取标题、正文、列表、表格与备注，页码写进溯源")
    void parseStructuredReadsSlides() throws Exception {
        byte[] content = buildDeck();

        ParsedDocument document = parser.parseStructured(content, PPTX_MIME, Map.of("sourceFile", "数据结构.pptx"));

        List<Block> blocks = document.blocks();
        assertFalse(blocks.isEmpty(), "解析结果不应为空");

        // 两页 → 两个一级标题，页码在前
        List<HeadingBlock> headings = blocks.stream()
                .filter(HeadingBlock.class::isInstance)
                .map(HeadingBlock.class::cast)
                .toList();
        assertEquals(2, headings.size());
        assertEquals("第 1 页 · 第一章 绪论", headings.get(0).text());
        assertEquals("第 2 页 · 第二章 线性表", headings.get(1).text());
        assertEquals(1, headings.get(0).provenance().slideNo());
        assertEquals(2, headings.get(1).provenance().slideNo());

        // 第一页正文与项目符号列表都保留
        assertTrue(blocks.stream()
                .filter(ParagraphBlock.class::isInstance)
                .map(ParagraphBlock.class::cast)
                .anyMatch(p -> p.text().contains("课程介绍正文")), "应有正文段落");
        Optional<ListBlock> list = blocks.stream()
                .filter(ListBlock.class::isInstance)
                .map(ListBlock.class::cast)
                .findFirst();
        assertTrue(list.isPresent(), "项目符号应产出列表块");
        assertTrue(list.get().items().contains("第一个要点"));
        assertFalse(Boolean.TRUE.equals(list.get().ordered()));

        // 第二页表格：首行当表头
        Optional<TableBlock> table = blocks.stream()
                .filter(TableBlock.class::isInstance)
                .map(TableBlock.class::cast)
                .findFirst();
        assertTrue(table.isPresent(), "应产出表格块");
        assertEquals(List.of("结构", "特点"), table.get().headers());
        assertEquals(List.of(List.of("数组", "随机访问")), table.get().rows());

        // 讲者备注进正文，带前缀
        assertTrue(blocks.stream()
                .filter(ParagraphBlock.class::isInstance)
                .map(ParagraphBlock.class::cast)
                .anyMatch(p -> p.text().equals("【备注】这一页要强调随机访问的代价")), "应包含讲者备注");

        assertEquals(2, document.metadata().get("slideCount"));
        assertEquals("Ppt", document.metadata().get("parser"));
    }

    @Test
    @DisplayName("空字节直接报错，不返回空文档糊弄上游")
    void emptyInputRejected() {
        Exception error = org.junit.jupiter.api.Assertions.assertThrows(
                RuntimeException.class,
                () -> parser.parseStructured(new byte[0], PPTX_MIME, Map.of()));
        assertTrue(error.getMessage().contains("为空"));
    }

    /**
     * 注册表启动自检会把 ppt/pptx 探测成 MIME 再要求精确认领；
     * 这里用同一个探测器复核，避免「启动即失败」这种代价最大的错误
     */
    @Test
    @DisplayName("认领的 MIME 覆盖自检清单里的 ppt/pptx")
    void mimeClaimsCoverRegistrySelfCheck() throws Exception {
        org.apache.tika.Tika tika = new org.apache.tika.Tika();
        java.util.Set<String> claimed = parser.supportedMimeTypes()
                .get(com.nageoffer.ai.ragent.core.parser.registry.ParseProfile.FAST);
        for (String extension : List.of("ppt", "pptx")) {
            String mime = tika.detect("probe." + extension);
            assertTrue(claimed.contains(mime), "未认领 " + extension + " → " + mime);
        }
    }

    /**
     * 两页课件：第一页标题 + 正文 + 项目符号 + 备注；第二页标题 + 表格
     */
    private byte[] buildDeck() throws Exception {
        try (XMLSlideShow show = new XMLSlideShow(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSLFSlide first = show.createSlide();
            XSLFTextShape firstTitle = first.createTextBox();
            firstTitle.getTextParagraphs().get(0).addNewTextRun().setText("第一章 绪论");
            firstTitle.setPlaceholder(Placeholder.TITLE);

            XSLFTextBox body = first.createTextBox();
            body.getTextParagraphs().get(0).addNewTextRun().setText("课程介绍正文：本课程讲数据结构。");

            XSLFTextBox bullets = first.createTextBox();
            XSLFTextParagraph bullet1 = bullets.addNewTextParagraph();
            bullet1.setBullet(true);
            bullet1.addNewTextRun().setText("第一个要点");
            XSLFTextParagraph bullet2 = bullets.addNewTextParagraph();
            bullet2.setBullet(true);
            bullet2.addNewTextRun().setText("第二个要点");

            // 备注写进 body 占位符：真实课件就是这么存的，自建文本框保存后不一定留在 notes 里
            XSLFNotes notes = show.getNotesSlide(first);
            XSLFTextShape notesBody = (XSLFTextShape) notes.getPlaceholder(Placeholder.BODY);
            assertTrue(notesBody != null, "备注页应有 body 占位符");
            notesBody.setText("这一页要强调随机访问的代价");

            XSLFSlide second = show.createSlide();
            XSLFTextShape secondTitle = second.createTextBox();
            secondTitle.getTextParagraphs().get(0).addNewTextRun().setText("第二章 线性表");
            secondTitle.setPlaceholder(Placeholder.TITLE);

            XSLFTable table = second.createTable(2, 2);
            table.getCell(0, 0).setText("结构");
            table.getCell(0, 1).setText("特点");
            table.getCell(1, 0).setText("数组");
            table.getCell(1, 1).setText("随机访问");

            show.write(out);
            return out.toByteArray();
        }
    }
}
