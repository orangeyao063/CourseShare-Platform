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

package com.nageoffer.ai.ragent.knowledge.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.knowledge.controller.request.KnowledgeBaseCreateRequest;
import com.nageoffer.ai.ragent.knowledge.dao.entity.CourseKbBindingDO;
import com.nageoffer.ai.ragent.knowledge.dao.mapper.CourseKbBindingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * 课程知识库绑定：一门课一个库，按需创建
 * <p>
 * 「按需」指**课程第一次有资料上传时**，而不是课程导入时——
 * 学生课表里十几门课，绝大多数没有上传资料，提前建库只会得到一堆空集合，
 * 检索时还要额外处理"库存在但没有内容"这种状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseKbBindingService {

    private final CourseKbBindingMapper bindingMapper;
    private final KnowledgeBaseService knowledgeBaseService;

    /**
     * 建库使用的向量模型，与全局默认保持一致
     */
    @Value("${ai.embedding.default-model:qwen-emb-8b}")
    private String embeddingModel;

    /**
     * 取课程对应的知识库，不存在则建一个
     *
     * @param courseId   课程 ID（业务系统主键）
     * @param courseName 课程名，用于建库时的展示名
     */
    public Binding sync(String courseId, String courseName) {
        if (StrUtil.isBlank(courseId)) {
            throw new ServiceException("缺少课程ID");
        }
        String normalizedCourseId = courseId.trim();
        CourseKbBindingDO existing = find(normalizedCourseId);
        if (existing != null) {
            return new Binding(existing.getKbId(), existing.getCollectionName(), false);
        }

        String collectionName = toCollectionName(normalizedCourseId);
        String kbName = StrUtil.blankToDefault(StrUtil.trimToEmpty(courseName), normalizedCourseId);
        KnowledgeBaseCreateRequest request = new KnowledgeBaseCreateRequest();
        // 展示名加前缀，管理后台里一眼能看出是课程自动建的库
        request.setName(StrUtil.sub("课程-" + kbName, 0, 100));
        request.setEmbeddingModel(embeddingModel);
        request.setCollectionName(collectionName);
        String kbId = knowledgeBaseService.create(request);

        try {
            bindingMapper.insert(CourseKbBindingDO.builder()
                    .courseId(normalizedCourseId)
                    .courseName(kbName)
                    .kbId(kbId)
                    .collectionName(collectionName)
                    .createTime(new Date())
                    .updateTime(new Date())
                    .deleted(0)
                    .build());
            log.info("课程知识库已创建: courseId={}, courseName={}, kbId={}, collection={}",
                    normalizedCourseId, kbName, kbId, collectionName);
            return new Binding(kbId, collectionName, true);
        } catch (DuplicateKeyException e) {
            // 并发上传两份资料会同时走到这里，后到的回查即可；已建的空库留着无害
            CourseKbBindingDO concurrent = find(normalizedCourseId);
            if (concurrent == null) {
                throw new ServiceException("课程知识库创建冲突，请重试");
            }
            return new Binding(concurrent.getKbId(), concurrent.getCollectionName(), false);
        }
    }

    /**
     * 只查不建，供检索时使用：没绑定就说明这门课还没资料，别顺手建个空库
     */
    public Binding findOnly(String courseId) {
        if (StrUtil.isBlank(courseId)) {
            return null;
        }
        CourseKbBindingDO existing = find(courseId.trim());
        return existing == null ? null
                : new Binding(existing.getKbId(), existing.getCollectionName(), false);
    }

    private CourseKbBindingDO find(String courseId) {
        return bindingMapper.selectOne(Wrappers.lambdaQuery(CourseKbBindingDO.class)
                .eq(CourseKbBindingDO::getCourseId, courseId)
                .last("limit 1"));
    }

    /**
     * 由课程 ID 派生 collection 名
     * <p>
     * 课程 ID 可能含中文、横线、大写，而集合名只接受小写字母数字下划线且有长度上限。
     * 净化之后不同 ID 可能撞成同一个名字（{@code course-1} 与 {@code course_1}），
     * 所以尾部缀一段 ID 哈希，保证唯一。
     */
    private String toCollectionName(String courseId) {
        String safe = courseId.toLowerCase().replaceAll("[^a-z0-9]+", "_");
        if (safe.length() > 40) {
            safe = safe.substring(0, 40);
        }
        String suffix = DigestUtil.md5Hex(courseId).substring(0, 8);
        return "cs_" + safe + "_" + suffix;
    }

    /**
     * 绑定结果
     *
     * @param created 本次调用是否真的新建了库
     */
    public record Binding(String kbId, String collectionName, boolean created) {
    }
}
