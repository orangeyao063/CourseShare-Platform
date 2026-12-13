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

package com.nageoffer.ai.ragent.agent.open;

import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.knowledge.service.CourseKbBindingService;
import com.nageoffer.ai.ragent.user.service.ExternalUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import com.nageoffer.ai.ragent.knowledge.controller.request.KnowledgeDocumentUploadRequest;
import com.nageoffer.ai.ragent.knowledge.controller.vo.KnowledgeDocumentVO;
import com.nageoffer.ai.ragent.knowledge.service.KnowledgeDocumentService;

/**
 * 对外开放的课程知识库接口
 * <p>
 * 业务系统在**资料上传成功后**调用 {@code /kb/sync}，把课程与知识库绑定起来。
 * 只查不建的 {@code /kb/lookup} 供检索前判断"这门课有没有资料"。
 */
@Slf4j
@RestController
@RequestMapping("/open/v1/kb")
@RequiredArgsConstructor
public class OpenKbController {

    private static final String HEADER_EXTERNAL_USER = "X-External-User";

    private final CourseKbBindingService courseKbBindingService;
    private final KnowledgeDocumentService knowledgeDocumentService;
    private final ExternalUserService externalUserService;

    /**
     * 确保课程有对应知识库：有则返回，没有就建
     */
    @PostMapping("/sync")
    public Result<BindingVO> sync(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                  @RequestBody SyncRequest requestParam) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            CourseKbBindingService.Binding binding =
                    courseKbBindingService.sync(requestParam.courseId(), requestParam.courseName());
            return Results.success(new BindingVO(binding.kbId(), binding.collectionName(), binding.created()));
        } finally {
            UserContext.clear();
        }
    }

    /**
     * 只查不建：返回 null 表示这门课还没有资料
     */
    @GetMapping("/lookup")
    public Result<BindingVO> lookup(@RequestParam String courseId) {
        CourseKbBindingService.Binding binding = courseKbBindingService.findOnly(courseId);
        if (binding == null) {
            return Results.success(null);
        }
        return Results.success(new BindingVO(binding.kbId(), binding.collectionName(), false));
    }

    /**
     * 上传一份课程资料并立即开始分块索引。
     * <p>
     * 两步合一：业务系统传完文件就想要"能用"，让它再调一次分块接口纯属多余。
     * 分块本身是异步的（走消息队列），所以这里返回时状态还是 RUNNING，
     * 业务系统需要的话再调 {@code /docs/{docId}/status} 轮询。
     *
     * @param kbId  该课程绑定的知识库 ID（先调 /kb/sync 拿）
     * @param file  资料文件
     * @param chunk 是否立即分块，默认 true
     */
    @PostMapping(value = "/docs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<DocVO> uploadDoc(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                   @RequestParam String kbId,
                                   @RequestPart("file") MultipartFile file,
                                   @RequestParam(defaultValue = "true") boolean chunk,
                                   @RequestParam(required = false) String documentId) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            KnowledgeDocumentUploadRequest request = new KnowledgeDocumentUploadRequest();
            // 来源类型与处理模式都是必填；业务系统只会传文件、走默认分块管线
            request.setSourceType("file");
            request.setProcessMode("chunk");
            if (documentId != null && !documentId.matches("cs[0-9a-f]{18}")) {
                throw new ClientException("资料文档 ID 格式无效");
            }
            KnowledgeDocumentVO document = documentId == null ? null : findInKb(kbId, documentId);
            if (document == null) {
                document = documentId == null ? knowledgeDocumentService.upload(kbId, request, file)
                        : knowledgeDocumentService.upload(kbId, request, file, documentId);
            }
            if (chunk && "pending".equals(document.getStatus())) {
                knowledgeDocumentService.startChunk(document.getId());
            }
            log.info("课程资料已入库: kbId={}, docId={}, name={}, chunk={}",
                    kbId, document.getId(), document.getDocName(), chunk);
            return Results.success(new DocVO(document.getId(), document.getDocName(), document.getStatus()));
        } finally {
            UserContext.clear();
        }
    }

    /**
     * 查文档索引状态：PENDING / RUNNING / SUCCESS / FAILED
     */
    @GetMapping("/docs/{docId}/status")
    public Result<DocVO> docStatus(@PathVariable String docId) {
        KnowledgeDocumentVO document = knowledgeDocumentService.find(docId);
        if (document == null) {
            return Results.success(null);
        }
        return Results.success(new DocVO(document.getId(), document.getDocName(), document.getStatus()));
    }

    @PostMapping("/docs/{docId}/chunk")
    public Result<Void> startChunk(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                   @PathVariable String docId, @RequestParam String courseId) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            KnowledgeDocumentVO document = findInCourse(courseId, docId);
            if (document == null) {
                throw new ClientException("文档不存在");
            }
            if ("pending".equals(document.getStatus()) || "failed".equals(document.getStatus())) {
                knowledgeDocumentService.startChunk(docId);
            }
            return Results.success();
        } finally {
            UserContext.clear();
        }
    }

    @DeleteMapping("/docs/{docId}")
    public Result<Void> deleteDoc(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                  @PathVariable String docId, @RequestParam String courseId) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            if (findInCourse(courseId, docId) != null) {
                knowledgeDocumentService.delete(docId);
            }
            return Results.success();
        } finally {
            UserContext.clear();
        }
    }

    private KnowledgeDocumentVO findInCourse(String courseId, String docId) {
        CourseKbBindingService.Binding binding = courseKbBindingService.findOnly(courseId);
        if (binding == null) {
            if (knowledgeDocumentService.find(docId) != null) {
                throw new ClientException("课程尚未绑定知识库");
            }
            return null;
        }
        return findInKb(binding.kbId(), docId);
    }

    private KnowledgeDocumentVO findInKb(String kbId, String docId) {
        KnowledgeDocumentVO document = knowledgeDocumentService.find(docId);
        if (document != null && !kbId.equals(document.getKbId())) {
            throw new ClientException("文档不属于该知识库");
        }
        return document;
    }

    /**
     * @param courseId   业务系统的课程 ID
     * @param courseName 课程名，用于知识库展示名
     */
    public record SyncRequest(String courseId, String courseName) {
    }

    /**
     * @param kbId           知识库 ID
     * @param collectionName 向量集合名，检索时按它限定范围
     * @param created        本次是否新建
     */
    public record BindingVO(String kbId, String collectionName, boolean created) {
    }

    /**
     * @param docId   文档 ID
     * @param docName 文档名
     * @param status  索引状态
     */
    public record DocVO(String docId, String docName, String status) {
    }
}
