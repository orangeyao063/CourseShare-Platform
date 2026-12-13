package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Course;
import com.courseshare.backend.entity.Material;
import com.courseshare.backend.repository.CollegeRepository;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.repository.DiscussionRepository;
import com.courseshare.backend.repository.MaterialRepository;
import com.courseshare.backend.service.MaterialIndexService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/courses")
public class CourseController {

    private final CourseRepository courseRepository;
    private final MaterialIndexService materialIndexService;
    private final MaterialRepository materialRepository;
    private final DiscussionRepository discussionRepository;
    private final CollegeRepository collegeRepository;

    public CourseController(CourseRepository courseRepository, MaterialRepository materialRepository,
                            DiscussionRepository discussionRepository, CollegeRepository collegeRepository,
                            MaterialIndexService materialIndexService) {
        this.courseRepository = courseRepository;
        this.materialIndexService = materialIndexService;
        this.materialRepository = materialRepository;
        this.discussionRepository = discussionRepository;
        this.collegeRepository = collegeRepository;
    }

    @GetMapping
    public ApiResponse<List<Course>> list(@RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        Page<Course> p = courseRepository.findAll(PageRequest.of(page, size));
        List<Course> courses = p.getContent();
        applyMaterialCounts(courses);
        applyDiscussionCounts(courses);
        return ApiResponse.ok(courses);
    }

    @GetMapping("/{id}")
    public ApiResponse<Course> get(@PathVariable String id) {
        Course course = courseRepository.findById(id).orElse(null);
        if (course != null) {
            applyMaterialCounts(List.of(course));
            applyDiscussionCounts(List.of(course));
        }
        return ApiResponse.ok(course);
    }

    @PostMapping
    public ApiResponse<Course> create(@Valid @RequestBody Course course, Authentication authentication) {
        validateDept(course);
        if (course.getCredits() == null) {
            course.setCredits(BigDecimal.ZERO);
        }
        boolean admin = authentication.getAuthorities().stream().anyMatch(authority ->
                "ROLE_ADMIN".equals(authority.getAuthority()) || "ROLE_SUPER".equals(authority.getAuthority()));
        if (!admin || course.getId() == null || course.getId().isBlank()) {
            course.setId("course-" + UUID.randomUUID());
        } else if (courseRepository.existsById(course.getId())) {
            throw new IllegalArgumentException("课程 ID 已存在，请使用编辑接口");
        }
        if (!admin) {
            course.setCreatorOpenid(authentication.getName());
            course.setClaimStatus("unclaimed");
            course.setClaimedBy(null);
        }
        if (course.getCreatedAt() == null) {
            course.setCreatedAt(java.time.LocalDateTime.now());
        }
        if (course.getCoverLabel() == null || course.getCoverLabel().isBlank()) {
            String name = course.getName() == null ? "" : course.getName().trim();
            course.setCoverLabel(name.isEmpty() ? "课" : name.substring(0, 1));
        }
        return ApiResponse.ok(courseRepository.save(course));
    }

    @PutMapping("/{id}")
    @Transactional
    public ApiResponse<Course> update(@PathVariable String id, @Valid @RequestBody UpdateCourseRequest request) {
        Course course = courseRepository.findForUpdate(id)
                .orElseThrow(() -> new IllegalArgumentException("课程不存在"));
        if (request.dept() != null && !Objects.equals(request.dept().trim(), course.getDept())) {
            course.setDept(request.dept().trim());
            validateDept(course);
        }
        if (request.name() != null) course.setName(request.name());
        if (request.teacher() != null) course.setTeacher(request.teacher());
        if (request.semester() != null) course.setSemester(request.semester());
        if (request.credits() != null) course.setCredits(request.credits());
        if (request.description() != null) course.setDescription(request.description());
        return ApiResponse.ok(courseRepository.save(course));
    }

    public record UpdateCourseRequest(String name, String teacher, String dept, String semester,
                                      @PositiveOrZero(message = "学分不能为负数")
                                      @Digits(integer = 10, fraction = 2, message = "学分最多保留两位小数")
                                      BigDecimal credits, String description) {
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        materialIndexService.deleteCourse(id);
        return ApiResponse.ok();
    }

    /**
     * 学院目录是权威来源：dept 必须能在 colleges 表里找到。
     * 允许空 dept（历史课程可能没有学院），但非空值不允许是「计算机学院」这种不存在的学院。
     */
    private void validateDept(Course course) {
        String dept = course.getDept();
        if (dept == null || dept.isBlank()) {
            return;
        }
        String normalized = dept.trim();
        if (!collegeRepository.existsByName(normalized)) {
            throw new IllegalArgumentException("学院不存在：" + normalized + "，请先在学院管理中添加");
        }
    }

    /**
     * 用 materials 表实时统计覆盖 course 上的冗余计数字段。
     * 背景：material_count / has_materials 只在「接口上传」时自增，
     * 用 mysqldump 直接导库会导致字段与真实数据不一致（有资料却显示 0 份）。
     * 这里只改内存中的对象、不落库，保证列表/详情永远反映真实数量。
     */
    private void applyMaterialCounts(List<Course> courses) {
        if (courses == null || courses.isEmpty()) {
            return;
        }
        Map<String, Integer> counts = new HashMap<>();
        for (Material material : materialRepository.findAll()) {
            String courseId = material.getCourseId();
            if (courseId == null || courseId.isBlank()) {
                continue;
            }
            String status = material.getStatus();
            if (status != null && !"active".equalsIgnoreCase(status)) {
                continue;
            }
            counts.merge(courseId, 1, Integer::sum);
        }
        for (Course course : courses) {
            int count = counts.getOrDefault(course.getId(), 0);
            course.setMaterialCount(count);
            course.setHasMaterials(count > 0);
        }
    }

    /**
     * 用 discussions 表实时统计覆盖 course 上的 transient discussionCount 字段。
     * 背景与 materialCount 同理：讨论数不冗余落库，列表/详情永远反映真实数量，
     * 供前端「类型 = 讨论」筛选使用。
     */
    private void applyDiscussionCounts(List<Course> courses) {
        if (courses == null || courses.isEmpty()) {
            return;
        }
        Map<String, Integer> counts = new HashMap<>();
        for (Object[] row : discussionRepository.countByCourseIdGrouped()) {
            String courseId = (String) row[0];
            Long cnt = (Long) row[1];
            counts.put(courseId, cnt.intValue());
        }
        for (Course course : courses) {
            course.setDiscussionCount(counts.getOrDefault(course.getId(), 0));
        }
    }
}
