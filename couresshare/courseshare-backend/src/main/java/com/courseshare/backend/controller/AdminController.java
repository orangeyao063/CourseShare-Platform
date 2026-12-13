package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.*;
import com.courseshare.backend.repository.*;
import com.courseshare.backend.service.MaterialIndexService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 管理端专用接口（SecurityConfig 已限制为 ROLE_ADMIN / ROLE_SUPER）。
 * 覆盖：用户管理、教师审批、资料治理、举报处理、公告（读）、管理员账号、
 * 统计、课程 / 学院目录替换、语录设置与排序。
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserRepository userRepository;
    private final AdminRepository adminRepository;
    private final MaterialRepository materialRepository;
    private final ReportRepository reportRepository;
    private final CourseRepository courseRepository;
    private final CollegeRepository collegeRepository;
    private final QuoteRepository quoteRepository;
    private final QuoteSettingRepository quoteSettingRepository;
    private final MaterialIndexService materialIndexService;
    private final ObjectMapper objectMapper;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AdminController(UserRepository userRepository,
                           AdminRepository adminRepository,
                           MaterialRepository materialRepository,
                           ReportRepository reportRepository,
                           CourseRepository courseRepository,
                           CollegeRepository collegeRepository,
                           QuoteRepository quoteRepository,
                           QuoteSettingRepository quoteSettingRepository,
                           MaterialIndexService materialIndexService, ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.adminRepository = adminRepository;
        this.materialRepository = materialRepository;
        this.reportRepository = reportRepository;
        this.courseRepository = courseRepository;
        this.collegeRepository = collegeRepository;
        this.quoteRepository = quoteRepository;
        this.quoteSettingRepository = quoteSettingRepository;
        this.materialIndexService = materialIndexService;
        this.objectMapper = objectMapper;
    }

    // ───────────── 当前管理员 ─────────────

    @GetMapping("/me")
    public ApiResponse<Admin> me() {
        Long id = currentAdminId();
        return ApiResponse.ok(id == null ? null : adminRepository.findById(id).orElse(null));
    }

    @PostMapping("/me/password")
    public ApiResponse<Void> changePassword(@RequestBody Map<String, String> body) {
        Long id = currentAdminId();
        Admin admin = id == null ? null : adminRepository.findById(id).orElse(null);
        if (admin == null) throw new IllegalArgumentException("管理员不存在");
        String oldPassword = body.get("oldPassword");
        String newPassword = body.get("newPassword");
        if (newPassword == null || newPassword.length() < 8) {
            throw new IllegalArgumentException("新密码至少 8 位");
        }
        if (!encoder.matches(oldPassword, admin.getPasswordHash())) {
            throw new IllegalArgumentException("原密码错误");
        }
        admin.setPasswordHash(encoder.encode(newPassword));
        adminRepository.save(admin);
        return ApiResponse.ok();
    }

    // ───────────── 用户管理 ─────────────

    @GetMapping("/users")
    public ApiResponse<List<User>> listUsers(@RequestParam(required = false) String keyword) {
        List<User> all = userRepository.findAll();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.toLowerCase();
            all = all.stream().filter(u ->
                contains(u.getName(), k) || contains(u.getOpenid(), k) ||
                contains(u.getStudentId(), k) || contains(u.getCollege(), k)
            ).collect(Collectors.toList());
        }
        return ApiResponse.ok(all);
    }

    @PostMapping("/users/{openid}/ban")
    public ApiResponse<User> ban(@PathVariable String openid,
                                @RequestBody(required = false) Map<String, String> body) {
        User user = userRepository.findById(openid).orElse(null);
        if (user == null) return ApiResponse.ok();
        user.setBanned(true);
        user.setBannedReason(body != null ? body.get("reason") : null);
        user.setBannedAt(LocalDateTime.now());
        user.setBannedBy(currentAdmin());
        return ApiResponse.ok(userRepository.save(user));
    }

    @PostMapping("/users/{openid}/unban")
    public ApiResponse<User> unban(@PathVariable String openid) {
        User user = userRepository.findById(openid).orElse(null);
        if (user == null) return ApiResponse.ok();
        user.setBanned(false);
        user.setUnbannedAt(LocalDateTime.now());
        user.setUnbannedBy(currentAdmin());
        return ApiResponse.ok(userRepository.save(user));
    }

    // ───────────── 教师审批 ─────────────

    @GetMapping("/teacher-approvals")
    public ApiResponse<List<User>> teacherApprovals() {
        List<User> pending = userRepository.findAll().stream()
                .filter(u -> Boolean.TRUE.equals(u.getTeacherPending())).toList();
        return ApiResponse.ok(pending);
    }

    @PostMapping("/teacher-approvals/{openid}/approve")
    public ApiResponse<Void> approveTeacher(@PathVariable String openid) {
        User user = userRepository.findById(openid).orElse(null);
        if (user != null) {
            user.setTeacherPending(false);
            user.setTeacherCertified(true);
            user.setUpdatedAt(LocalDateTime.now());
            userRepository.save(user);
        }
        return ApiResponse.ok();
    }

    @PostMapping("/teacher-approvals/{openid}/reject")
    public ApiResponse<Void> rejectTeacher(@PathVariable String openid) {
        User user = userRepository.findById(openid).orElse(null);
        if (user != null) {
            user.setTeacherPending(false);
            user.setUpdatedAt(LocalDateTime.now());
            userRepository.save(user);
        }
        return ApiResponse.ok();
    }

    // ───────────── 资料治理 ─────────────

    @GetMapping("/materials")
    public ApiResponse<List<Material>> listMaterials() {
        return ApiResponse.ok(materialRepository.findAll());
    }

    @PostMapping("/materials/{id}/remove")
    public ApiResponse<Void> removeMaterial(@PathVariable String id) {
        materialIndexService.setMaterialVisibility(id, false);
        return ApiResponse.ok();
    }

    @PostMapping("/materials/{id}/restore")
    public ApiResponse<Void> restoreMaterial(@PathVariable String id) {
        materialIndexService.setMaterialVisibility(id, true);
        return ApiResponse.ok();
    }

    @DeleteMapping("/materials/{id}")
    public ApiResponse<Void> deleteMaterial(@PathVariable String id) {
        materialIndexService.deleteMaterial(id);
        return ApiResponse.ok();
    }

    @GetMapping("/materials/{id}/file-url")
    public ApiResponse<Map<String, String>> materialFileUrl(@PathVariable String id) {
        Material m = materialRepository.findById(id).orElse(null);
        String url = m != null ? (m.getFileUrl() != null ? m.getFileUrl() : "") : "";
        return ApiResponse.ok(Map.of("url", url));
    }

    // ───────────── 举报处理 ─────────────

    @GetMapping("/reports")
    public ApiResponse<List<Report>> listReports() {
        return ApiResponse.ok(reportRepository.findAll());
    }

    @PostMapping("/reports/{id}/resolve")
    public ApiResponse<Void> resolveReport(@PathVariable Long id,
                                          @RequestBody(required = false) Map<String, String> body) {
        Report report = reportRepository.findById(id).orElse(null);
        if (report == null) return ApiResponse.ok();
        String action = body != null ? body.get("resolveAction") : null;
        if ("remove".equals(action) && "material".equals(report.getTargetType())) {
            materialIndexService.setMaterialVisibility(report.getTargetId(), false);
        }
        report.setStatus("handled");
        report.setHandled(true);
        report.setHandler(currentAdmin());
        report.setHandledAt(LocalDateTime.now());
        reportRepository.save(report);
        return ApiResponse.ok();
    }

    // ───────────── 管理员账号 ─────────────

    @GetMapping("/admins")
    public ApiResponse<List<Admin>> listAdmins() {
        return ApiResponse.ok(adminRepository.findAll());
    }

    @PostMapping("/admins")
    public ApiResponse<Void> addAdmin(@RequestBody Map<String, String> body) {
        // 仅超级管理员可创建管理员账号，避免普通管理员自行提权
        Long meId = currentAdminId();
        Admin me = meId == null ? null : adminRepository.findById(meId).orElse(null);
        if (me == null || !"super".equalsIgnoreCase(me.getRole())) {
            throw new IllegalArgumentException("只有超级管理员可以创建管理员账号");
        }
        String username = body.get("username");
        String password = body.get("password");
        String role = body.get("role");
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalArgumentException("账号与密码不能为空");
        }
        if (password.length() < 8) {
            throw new IllegalArgumentException("密码至少 8 位");
        }
        if (adminRepository.findByUsername(username) != null) {
            throw new IllegalArgumentException("管理员账号已存在");
        }
        Admin admin = new Admin();
        admin.setUsername(username);
        admin.setPasswordHash(encoder.encode(password));
        admin.setRole(role == null || role.isBlank() ? "admin" : role);
        admin.setCreatedAt(LocalDateTime.now());
        adminRepository.save(admin);
        return ApiResponse.ok();
    }

    @DeleteMapping("/admins/{id}")
    @Transactional
    public ApiResponse<Void> removeAdmin(@PathVariable Long id) {
        Long current = currentAdminId();
        List<Admin> supers = adminRepository.findSuperAdminsForUpdate();
        if (current == null || supers.stream().noneMatch(admin -> current.equals(admin.getId()))) {
            throw new AccessDeniedException("只有超级管理员可以删除管理员");
        }
        if (current.equals(id)) {
            throw new IllegalArgumentException("不能删除当前登录的管理员账号");
        }
        adminRepository.deleteById(id);
        return ApiResponse.ok();
    }

    // ───────────── 统计 ─────────────

    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> stats() {
        List<User> users = userRepository.findAll();
        long teachers = users.stream().filter(u -> Boolean.TRUE.equals(u.getTeacherCertified())).count();
        long pendingTeachers = users.stream().filter(u -> Boolean.TRUE.equals(u.getTeacherPending())).count();
        long banned = users.stream().filter(u -> Boolean.TRUE.equals(u.getBanned())).count();

        List<Material> materials = materialRepository.findAll();
        long takenDown = materials.stream().filter(m -> "removed".equals(m.getStatus())).count();

        Map<String, Object> usersStat = new LinkedHashMap<>();
        usersStat.put("total", users.size());
        usersStat.put("teachers", teachers);
        usersStat.put("pendingTeachers", pendingTeachers);
        usersStat.put("banned", banned);

        Map<String, Object> materialsStat = new LinkedHashMap<>();
        materialsStat.put("total", materials.size());
        materialsStat.put("takenDown", takenDown);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("users", usersStat);
        result.put("materials", materialsStat);
        result.put("generatedAt", LocalDateTime.now().toString());
        return ApiResponse.ok(result);
    }

    // ───────────── 课程导入 / 学院目录替换 ─────────────

    @PostMapping("/courses/replace")
    @Transactional
    public ApiResponse<Void> replaceCourses(@Valid @RequestBody CourseImport request) {
        Set<String> validDepts = collegeRepository.findAll().stream()
                .map(College::getName)
                .collect(Collectors.toSet());
        Set<String> incomingIds = new HashSet<>();
        for (CourseImportRow row : request.courses()) {
            if (!incomingIds.add(row.id().strip().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("课程 ID 重复：" + row.id());
            }
            if (row.dept() != null && !row.dept().isBlank() && !validDepts.contains(row.dept().strip())) {
                throw new IllegalArgumentException("学院不存在：" + row.dept());
            }
            if (row.tags() != null) {
                try {
                    var tags = objectMapper.readTree(row.tags());
                    if (tags == null || !tags.isArray()) {
                        throw new IllegalArgumentException("课程标签须为 JSON 字符串数组");
                    }
                    for (var tag : tags) {
                        if (!tag.isTextual()) {
                            throw new IllegalArgumentException("课程标签须为 JSON 字符串数组");
                        }
                    }
                } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                    throw new IllegalArgumentException("课程标签须为 JSON 数组");
                }
            }
        }

        for (CourseImportRow row : request.courses().stream().sorted(Comparator.comparing(CourseImportRow::id)).toList()) {
            String id = row.id().strip();
            Course course = courseRepository.findForUpdate(id).orElseGet(() -> {
                Course created = new Course();
                created.setId(id);
                created.setCreatedAt(LocalDateTime.now());
                if (row.source() != null) {
                    created.setSource(row.source());
                }
                return created;
            });
            course.setName(row.name().strip());
            course.setTeacher(Objects.toString(row.teacher(), ""));
            course.setDept(Objects.toString(row.dept(), "").strip());
            course.setSemester(Objects.toString(row.semester(), ""));
            course.setCredits(row.credits() == null ? BigDecimal.ZERO : row.credits());
            course.setDescription(Objects.toString(row.description(), ""));
            course.setTags(row.tags());
            courseRepository.save(course);
        }
        return ApiResponse.ok();
    }

    public record CourseImport(@NotEmpty @Size(max = 2000) List<@NotNull @Valid CourseImportRow> courses) {
    }

    public record CourseImportRow(
            @NotBlank @Size(max = 64) String id,
            @NotBlank @Size(max = 40) String name,
            @Size(max = 20) String teacher,
            @Size(max = 60) String dept,
            @Size(max = 40) String semester,
            @PositiveOrZero(message = "学分不能为负数")
            @Digits(integer = 10, fraction = 2, message = "学分最多保留两位小数") BigDecimal credits,
            @Size(max = 200) String description,
            @Size(max = 4000) String tags,
            @Size(max = 20) String source) {
    }

    @PostMapping("/colleges/replace")
    public ApiResponse<Void> replaceColleges(@RequestBody Map<String, Object> body) {
        List<?> raw = body == null ? null : (List<?>) body.get("names");
        List<String> names = raw == null ? Collections.emptyList()
                : raw.stream().map(o -> o == null ? "" : o.toString())
                    .filter(s -> !s.isBlank()).distinct().toList();

        collegeRepository.deleteAll();
        for (String name : names) {
            College college = new College();
            college.setName(name);
            college.setCreatedAt(LocalDateTime.now());
            college.setUpdatedAt(LocalDateTime.now());
            collegeRepository.save(college);
        }
        return ApiResponse.ok();
    }

    // ───────────── 语录设置 / 排序 ─────────────

    @GetMapping("/quotes/settings")
    public ApiResponse<QuoteSetting> quoteSettings() {
        return ApiResponse.ok(quoteSettingRepository.findById(1).orElseGet(QuoteSetting::new));
    }

    @PutMapping("/quotes/settings")
    public ApiResponse<QuoteSetting> updateQuoteSettings(@RequestBody Map<String, Object> body) {
        QuoteSetting s = quoteSettingRepository.findById(1).orElseGet(QuoteSetting::new);
        if (body.containsKey("enabled")) s.setEnabled(Boolean.parseBoolean(String.valueOf(body.get("enabled"))));
        if (body.containsKey("intervalSeconds")) s.setIntervalSeconds(intVal(body, "intervalSeconds"));
        s.setVersion((s.getVersion() == null ? 0 : s.getVersion()) + 1);
        return ApiResponse.ok(quoteSettingRepository.save(s));
    }

    @PostMapping("/quotes/reorder")
    public ApiResponse<Void> reorderQuotes(@RequestBody Map<String, Object> body) {
        List<?> raw = body == null ? null : (List<?>) body.get("quoteIds");
        if (raw != null) {
            int order = 0;
            for (Object idObj : raw) {
                Long qid;
                try {
                    qid = Long.parseLong(String.valueOf(idObj));
                } catch (NumberFormatException ignored) {
                    continue;
                }
                Quote q = quoteRepository.findById(qid).orElse(null);
                if (q != null) {
                    q.setSortOrder(order++);
                    q.setUpdatedAt(LocalDateTime.now());
                    quoteRepository.save(q);
                }
            }
        }
        return ApiResponse.ok();
    }

    // ───────────── 工具 ─────────────

    private String currentAdmin() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private Long currentAdminId() {
        String subject = currentAdmin();
        if (subject != null && subject.startsWith("admin:")) {
            try {
                return Long.parseLong(subject.substring("admin:".length()));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase().contains(needle);
    }

    private static int intVal(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s && !s.isBlank()) {
            try { return Integer.parseInt(s); } catch (NumberFormatException ignored) { }
        }
        return 0;
    }
}
