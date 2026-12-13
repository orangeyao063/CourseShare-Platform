package com.courseshare.backend.service;

import com.courseshare.backend.entity.Course;
import com.courseshare.backend.entity.Material;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.repository.MaterialRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class MaterialIndexService {

    private final MaterialRepository materials;
    private final CourseRepository courses;
    private final RagentClient agent;
    private final TransactionTemplate transactions;

    @Value("${courseshare.upload.dir:./uploads}")
    private String uploadDir;

    public void prepare(Material material) {
        material.setAgentDocId("cs" + UUID.randomUUID().toString().replace("-", "").substring(0, 18));
        setStatus(material, agent.isEnabled() ? "PENDING" : "SKIPPED",
                agent.isEnabled() ? null : "AI 能力未启用");
    }

    @Scheduled(fixedDelay = 5000)
    void poll() {
        if (!agent.isEnabled()) {
            return;
        }
        for (String id : materials.findPendingIndexIds(PageRequest.of(0, 25))) {
            try {
                transactions.executeWithoutResult(tx -> materials.findForIndexUpdate(id).ifPresent(this::advance));
            } catch (RuntimeException e) {
                log.warn("资料索引状态更新失败, materialId={}", id, e);
            }
        }
    }

    private void advance(Material material) {
        String phase = material.getIndexStatus();
        if (!"active".equals(material.getStatus()) || material.getAgentDocId() == null
                || !("PENDING".equals(phase) || "INDEXING".equals(phase))) {
            return;
        }
        String owner = material.getUploaderOpenid();
        String courseId = material.getCourseId();
        String docId = material.getAgentDocId();
        try {
            String status = agent.documentStatus(owner, docId);
            if ("PENDING".equals(phase) && status == null) {
                String courseName = courses.findById(courseId).orElseThrow().getName();
                String kbId = agent.syncCourseKb(owner, courseId, courseName);
                if (kbId == null || !docId.equals(agent.uploadDocument(owner, kbId,
                        resolveLocalFile(material.getFileUrl()).toFile(), material.getFileName(), docId))) {
                    throw new IllegalStateException("Agent 未接受资料文档");
                }
                status = "pending";
            }
            if (status == null) {
                setStatus(material, "FAILED", "AI 文档不存在，可重试");
                return;
            }
            switch (status.toLowerCase(Locale.ROOT)) {
                case "success" -> setStatus(material, "SUCCESS", null);
                case "running" -> setStatus(material, "INDEXING", null);
                case "pending", "failed" -> {
                    if ("PENDING".equals(phase)) {
                        agent.startDocumentIndex(owner, courseId, docId);
                        setStatus(material, "INDEXING", null);
                    } else {
                        setStatus(material, "FAILED", "资料解析失败，可重试");
                    }
                }
                default -> setStatus(material, "FAILED", "AI 返回了未知索引状态");
            }
        } catch (Exception e) {
            log.warn("资料索引请求失败, materialId={}", material.getId(), e);
            setStatus(material, "PENDING".equals(phase) ? "FAILED" : "INDEXING",
                    "无法确认 AI 索引状态");
        }
    }

    @Transactional
    public void retry(String id, String owner) {
        Material material = materials.findForIndexUpdate(id)
                .orElseThrow(() -> new IllegalArgumentException("资料不存在"));
        if (!owner.equals(material.getUploaderOpenid())) {
            throw new AccessDeniedException("无权重试该资料");
        }
        if (!canRetry(material)) {
            throw new IllegalArgumentException("该资料当前无法重试索引");
        }
        setStatus(material, "PENDING", null);
    }

    public boolean canRetry(Material material) {
        return agent.isEnabled() && material.getAgentDocId() != null && "active".equals(material.getStatus())
                && ("FAILED".equals(material.getIndexStatus()) || "SKIPPED".equals(material.getIndexStatus()));
    }

    @Transactional
    public void setMaterialVisibility(String id, boolean visible) {
        String courseId = materials.findCourseIdByMaterialId(id).orElse(null);
        if (courseId == null) {
            return;
        }
        var course = courses.findForUpdate(courseId);
        materials.findForIndexUpdate(id).ifPresent(material -> {
            if (visible && "removed".equals(material.getStatus())) {
                material.setStatus("active");
                if (material.getAgentDocId() != null) {
                    // Agent 的逻辑删除会保留旧主键，恢复资料时分配新文档 ID。
                    prepare(material);
                }
            } else if (!visible && !"removed".equals(material.getStatus())) {
                deleteIndex(material);
                boolean unmappedIndex = material.getAgentDocId() == null
                        && material.getIndexStatus() != null && !"SKIPPED".equals(material.getIndexStatus());
                material.setStatus("removed");
                setStatus(material, "SKIPPED", unmappedIndex
                        ? "历史资料缺少 AI 文档 ID，请核对后清理对应索引" : null);
            }
            course.ifPresent(this::updateVisibleMaterialCount);
        });
    }

    @Transactional
    public void deleteMaterial(String id) {
        String courseId = materials.findCourseIdByMaterialId(id).orElse(null);
        if (courseId == null) {
            return;
        }
        var course = courses.findForUpdate(courseId);
        materials.findForIndexUpdate(id).ifPresent(material -> {
            deleteIndex(material);
            materials.delete(material);
            course.ifPresent(this::updateVisibleMaterialCount);
        });
    }

    private void updateVisibleMaterialCount(Course course) {
        int count = Math.toIntExact(materials.countByCourseIdAndStatus(course.getId(), "active"));
        course.setMaterialCount(count);
        course.setHasMaterials(count > 0);
    }

    public void deleteCourse(String courseId) {
        // Each completed removal stays committed if a later document is still being indexed.
        for (String materialId : materials.findIdsByCourseId(courseId)) {
            transactions.executeWithoutResult(tx -> deleteMaterial(materialId));
        }
        transactions.executeWithoutResult(tx -> courses.findForUpdate(courseId).ifPresent(course -> {
            if (materials.existsByCourseId(courseId)) {
                throw new IllegalArgumentException("课程还有新上传的资料，请重试删除");
            }
            courses.delete(course);
        }));
    }

    private void deleteIndex(Material material) {
        if (material.getAgentDocId() == null || "SKIPPED".equals(material.getIndexStatus())) {
            return;
        }
        if (!agent.isEnabled()) {
            throw new IllegalArgumentException("请先启用 AI 服务，再移除已提交索引的资料");
        }
        try {
            agent.deleteDocument(material.getUploaderOpenid(), material.getCourseId(), material.getAgentDocId());
        } catch (RuntimeException e) {
            log.warn("移除资料索引失败, materialId={}", material.getId(), e);
            throw new IllegalArgumentException("AI 索引暂无法删除，请在解析结束后重试");
        }
    }

    static void setStatus(Material material, String status, String error) {
        material.setIndexStatus(status);
        material.setIndexError(error);
        material.setUpdatedAt(LocalDateTime.now());
    }

    private Path resolveLocalFile(String url) throws IOException {
        if (url == null || !url.matches("/api/files/[0-9]{6}/[0-9a-f]{32}[.][a-z0-9]{1,10}")) {
            throw new IOException("资料文件地址无效");
        }
        Path root = Path.of(uploadDir).toRealPath();
        Path file = root.resolve(url.substring("/api/files/".length())).toRealPath();
        if (!file.startsWith(root) || !Files.isRegularFile(file) || Files.size(file) > 50L * 1024 * 1024) {
            throw new IOException("资料文件不在上传目录内或大小超限");
        }
        return file;
    }
}
