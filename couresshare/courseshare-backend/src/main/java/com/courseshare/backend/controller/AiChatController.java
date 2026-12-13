package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Course;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.service.RagentClient;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * AI 学习助手入口（学生端）。
 *
 * <p>为什么由课享后端转发而不是前端直连 AI 平台：用户只登录了课享，直连会暴露第二套账号体系，
 * 也会把 AI 平台的管理接口暴露到浏览器可及的范围。这里用服务间密钥替用户"代问"，
 * 前端始终只知道课享自己的 JWT。
 */
@RestController
@RequestMapping("/api/ai")
public class AiChatController {

    private static final Logger log = LoggerFactory.getLogger(AiChatController.class);
    private static final long MAX_AUDIO_BYTES = 5L * 1024 * 1024;

    private final RagentClient ragentClient;
    private final CourseRepository courseRepository;

    public AiChatController(RagentClient ragentClient, CourseRepository courseRepository) {
        this.ragentClient = ragentClient;
        this.courseRepository = courseRepository;
    }

    @GetMapping("/model-config")
    public ApiResponse<Object> getModelConfig(Authentication authentication) {
        return modelConfig(authentication, HttpMethod.GET, null);
    }

    @PutMapping("/model-config")
    public ApiResponse<Object> saveModelConfig(@RequestBody RagentClient.ModelKeyRequest body, Authentication authentication) {
        return modelConfig(authentication, HttpMethod.PUT, body);
    }

    @DeleteMapping("/model-config")
    public ApiResponse<Object> removeModelConfig(Authentication authentication) {
        return modelConfig(authentication, HttpMethod.DELETE, null);
    }

    private ApiResponse<Object> modelConfig(Authentication authentication, HttpMethod method, RagentClient.ModelKeyRequest body) {
        if (authentication == null) {
            return ApiResponse.fail(401, "请先登录");
        }
        if (!ragentClient.isEnabled()) {
            return ApiResponse.fail(503, "AI 助手暂未开启");
        }
        try {
            return agentResponse(ragentClient.modelConfig(authentication.getName(), method, body), "模型设置暂时不可用");
        } catch (Exception e) {
            log.warn("模型设置请求失败: {}", e.getClass().getSimpleName());
            return ApiResponse.fail(502, "模型设置暂时不可用");
        }
    }

    /**
     * 流式提问。响应是 SSE，前端用 fetch 的 ReadableStream 逐帧渲染。
     *
     * @param question       用户问题
     * @param conversationId 会话ID，为空表示开新会话
     * @param courseId       课程ID，后续用于限定检索范围
     */
    @GetMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void chat(@RequestParam String question,
                     @RequestParam(required = false) String conversationId,
                     @RequestParam(required = false) String courseId,
                     Authentication authentication,
                     HttpServletResponse response) throws IOException {

        if (!ragentClient.isEnabled()) {
            writeJsonError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "AI 助手暂未开启，请联系管理员");
            return;
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
            return;
        }
        if (question == null || question.isBlank()) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST, "问题不能为空");
            return;
        }

        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        // 部署在 nginx 后面时不加这个会被整段缓冲，流式就退化成"转圈等到全部返回"
        response.setHeader("X-Accel-Buffering", "no");

        try {
            ragentClient.streamChat(openid, withCourseContext(question.trim(), courseId), conversationId, courseId,
                    response.getOutputStream());
        } catch (Exception e) {
            log.warn("AI 对话转发失败, openid={}, 原因={}", openid, e.getMessage());
            writeStreamError(response, "AI 服务暂时不可用，请稍后再试");
        }
    }

    /**
     * 拍照问课件：用户选一张图片 + 一句话，AI 结合图片与本课资料作答。
     *
     * <p>图片不落库、不进题库，只在本次请求内传给视觉模型；回答走与 /chat 相同的 SSE 通道。
     */
    @PostMapping(value = "/vision", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void vision(@RequestParam("image") MultipartFile image,
                       @RequestParam String question,
                       @RequestParam(required = false) String courseId,
                       Authentication authentication,
                       HttpServletResponse response) throws IOException {
        if (!ragentClient.isEnabled()) {
            writeJsonError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "AI 助手暂未开启，请联系管理员");
            return;
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
            return;
        }
        if (image == null || image.isEmpty()) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST, "请先选择图片");
            return;
        }
        if (image.getSize() > 10L * 1024 * 1024) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST, "图片不能超过 10MB");
            return;
        }
        if (question == null || question.isBlank()) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST, "请输入想问的问题");
            return;
        }

        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");

        try {
            ragentClient.streamVisionChat(openid, image.getBytes(), image.getContentType(),
                    image.getOriginalFilename(), withCourseContext(question.trim(), courseId), courseId,
                    response.getOutputStream());
        } catch (Exception e) {
            log.warn("拍照问课件转发失败, openid={}, 原因={}", openid, e.getMessage());
            writeStreamError(response, "图片识别服务暂时不可用，请稍后再试");
        }
    }

    @PostMapping(value = "/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Object>> transcribe(@RequestParam("audio") MultipartFile audio,
                                                           Authentication authentication) {
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ResponseEntity.status(401).body(ApiResponse.fail(401, "请先登录"));
        }
        if (!ragentClient.isEnabled()) {
            return ResponseEntity.status(503).body(ApiResponse.fail(503, "AI 助手暂未开启"));
        }
        if (audio.isEmpty() || audio.getSize() > MAX_AUDIO_BYTES) {
            return ResponseEntity.badRequest().body(ApiResponse.fail(400, "录音为空或超过 5 MB"));
        }
        try {
            return ResponseEntity.ok(agentResponse(ragentClient.transcribe(openid, audio), "语音识别失败，请重试"));
        } catch (Exception e) {
            log.warn("语音识别转发失败: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(502).body(ApiResponse.fail(502, "语音识别服务暂时不可用，请稍后重试"));
        }
    }

    /**
     * 「我的」页 AI 个性化卡片：长期记忆 + 学习足迹。
     */
    @GetMapping("/profile")
    public ApiResponse<Object> profile(Authentication authentication) {
        if (!ragentClient.isEnabled()) {
            return ApiResponse.fail(503, "AI 助手暂未开启，请联系管理员");
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ApiResponse.fail(401, "请先登录");
        }
        try {
            Map<String, Object> response = ragentClient.fetchProfile(openid);
            Object data = response == null ? null : response.get("data");
            return ApiResponse.ok(data);
        } catch (Exception e) {
            log.warn("读取 AI 个性化失败, openid={}, 原因={}", openid, e.getMessage());
            return ApiResponse.fail(502, "AI 记忆暂不可用");
        }
    }

    /** 忘掉单条记忆 */
    @DeleteMapping("/profile/memory/{id}")
    public ApiResponse<Object> forgetMemory(@PathVariable String id, Authentication authentication) {
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ApiResponse.fail(401, "请先登录");
        }
        try {
            ragentClient.forgetMemory(openid, id);
            return ApiResponse.ok(null);
        } catch (Exception e) {
            log.warn("忘掉记忆失败, openid={}, id={}, 原因={}", openid, id, e.getMessage());
            return ApiResponse.fail(502, "操作失败，请稍后再试");
        }
    }

    /** 清空全部记忆 */
    @DeleteMapping("/profile/memory")
    public ApiResponse<Object> forgetAllMemory(Authentication authentication) {
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ApiResponse.fail(401, "请先登录");
        }
        try {
            ragentClient.forgetAllMemory(openid);
            return ApiResponse.ok(null);
        } catch (Exception e) {
            log.warn("清空记忆失败, openid={}, 原因={}", openid, e.getMessage());
            return ApiResponse.fail(502, "操作失败，请稍后再试");
        }
    }

    /**
     * 给问题带上课程上下文前缀。
     *
     * <p>courseId 在 AI 侧只用于限定检索范围，模型本身并不知道当前是哪门课，
     * 之前会出现"页面明明显示了课程名，AI 还反问哪门课"的割裂体验。
     * 把课程名拼进问题文本，模型能直接看到；会话标题也会随之带上课程名，便于历史回看。
     */
    private String withCourseContext(String question, String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return question;
        }
        String courseName = courseRepository.findById(courseId)
                .map(Course::getName)
                .orElse(null);
        if (courseName == null || courseName.isBlank()) {
            return question;
        }
        return "（当前课程：" + courseName + "）" + question;
    }

    /**
     * 生成练习题。
     *
     * <p>非流式：出题是"一次拿到整卷"，前端要拿结构化题目渲染答题卡，流式反而无从下手。
     * 耗时通常 20~60 秒（检索 + 一次生成 + 入库），前端要显示加载态。
     *
     * @param payload {topic, count, types[], difficulty}
     */
    @PostMapping("/exercises")
    public ApiResponse<Object> exercises(@RequestBody Map<String, Object> payload, Authentication authentication) {
        if (!ragentClient.isEnabled()) {
            return ApiResponse.fail(503, "AI 助手暂未开启，请联系管理员");
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ApiResponse.fail(401, "请先登录");
        }
        if (payload == null || payload.get("topic") == null || String.valueOf(payload.get("topic")).isBlank()) {
            return ApiResponse.fail(400, "请先说明要针对哪部分内容出题");
        }

        try {
            Map<String, Object> response = ragentClient.generateExercises(openid, payload);
            Object data = response == null ? null : response.get("data");
            if (data == null) {
                String message = response == null ? "出题失败" : String.valueOf(response.get("message"));
                log.warn("AI 出题未返回数据, openid={}, message={}", openid, message);
                return ApiResponse.fail(502, message == null || "null".equals(message) ? "出题失败，请换个范围再试" : message);
            }
            return ApiResponse.ok(data);
        } catch (Exception e) {
            log.warn("AI 出题失败, openid={}, 原因={}", openid, e.getMessage());
            return ApiResponse.fail(502, "出题失败，请稍后再试");
        }
    }

    /**
     * 下载题目文档（Markdown）。
     *
     * <p>文件由 AI 侧生成（题目页 + 答案页），这里只做转发和文件头，
     * 不重新拼装内容——导出格式应当只有一处定义。
     */
    @GetMapping("/exercises/{setId}/export")
    public void exportExercises(@PathVariable String setId,
                                Authentication authentication,
                                HttpServletResponse response) throws IOException {
        if (!ragentClient.isEnabled()) {
            writeJsonError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "AI 助手暂未开启，请联系管理员");
            return;
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
            return;
        }
        try {
            RagentClient.ExportedFile file = ragentClient.exportExercises(openid, setId);
            byte[] content = file.content() == null ? new byte[0] : file.content();
            response.setContentType("text/markdown;charset=UTF-8");
            response.setHeader("Content-Disposition", org.springframework.http.ContentDisposition
                    .attachment()
                    .filename(file.filename(), StandardCharsets.UTF_8)
                    .build()
                    .toString());
            response.getOutputStream().write(content);
            response.flushBuffer();
        } catch (Exception e) {
            log.warn("导出题目文档失败, setId={}, 原因={}", setId, e.getMessage());
            writeJsonError(response, HttpServletResponse.SC_BAD_GATEWAY, "导出失败，请稍后再试");
        }
    }

    /**
     * 练习页拉取套卷详情（含题目与答案）。
     */
    @GetMapping("/exercises/{setId}")
    public ApiResponse<Object> exerciseSet(@PathVariable String setId, Authentication authentication) {
        if (!ragentClient.isEnabled()) {
            return ApiResponse.fail(503, "AI 助手暂未开启，请联系管理员");
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ApiResponse.fail(401, "请先登录");
        }
        try {
            return agentResponse(ragentClient.fetchExerciseSet(openid, setId), "加载练习失败，请稍后再试");
        } catch (Exception e) {
            log.warn("拉取套卷详情失败, setId={}, 原因={}", setId, e.getMessage());
            return ApiResponse.fail(502, "加载练习失败，请稍后再试");
        }
    }

    /**
     * 错题本：拉取作答记录（默认只看答错的，按提交时间倒序）。
     */
    @GetMapping("/exercises/attempts")
    public ApiResponse<Object> attempts(@RequestParam(required = false) String courseId,
                                        @RequestParam(defaultValue = "true") boolean wrongOnly,
                                        @RequestParam(defaultValue = "50") int limit,
                                        Authentication authentication) {
        if (!ragentClient.isEnabled()) {
            return ApiResponse.fail(503, "AI 助手暂未开启，请联系管理员");
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ApiResponse.fail(401, "请先登录");
        }
        try {
            return agentResponse(ragentClient.listAttempts(openid, courseId, wrongOnly, limit), "加载错题本失败，请稍后再试");
        } catch (Exception e) {
            log.warn("拉取作答记录失败, openid={}, 原因={}", openid, e.getMessage());
            return ApiResponse.fail(502, "加载错题本失败，请稍后再试");
        }
    }

    /**
     * 提交作答：仅传每题所选下标，判分与薄弱点刷新都在 AI 侧完成。
     *
     * @param payload {setId, courseId, items:[{exerciseId, pickedIndex}]}
     */
    @PostMapping("/exercises/attempt")
    public ApiResponse<Object> attempt(@RequestBody Map<String, Object> payload, Authentication authentication) {
        if (!ragentClient.isEnabled()) {
            return ApiResponse.fail(503, "AI 助手暂未开启，请联系管理员");
        }
        String openid = authentication == null ? null : authentication.getName();
        if (openid == null || openid.isBlank()) {
            return ApiResponse.fail(401, "请先登录");
        }
        if (payload == null || payload.get("items") == null) {
            return ApiResponse.fail(400, "缺少作答内容");
        }
        try {
            return agentResponse(ragentClient.submitAttempts(openid, payload), "提交失败，请稍后再试");
        } catch (Exception e) {
            log.warn("提交作答失败, openid={}, 原因={}", openid, e.getMessage());
            return ApiResponse.fail(502, "提交失败，请稍后再试");
        }
    }

    private ApiResponse<Object> agentResponse(Map<String, Object> response, String fallback) {
        if (response != null && "0".equals(String.valueOf(response.get("code"))) && response.get("data") != null) {
            return ApiResponse.ok(response.get("data"));
        }
        Object message = response == null ? null : response.get("message");
        return ApiResponse.fail(502, message instanceof String text && !text.isBlank() ? text : fallback);
    }

    /** 还没开始写流：正常返回 JSON 错误，前端能按统一结构处理 */
    private void writeJsonError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + message + "\",\"data\":null}");
        response.getWriter().flush();
    }

    /**
     * 已经开始写流：状态码改不了了，只能补一个错误帧。
     * 前端收到后结束渲染并提示，否则用户会以为"AI 说完了"，实际上是被中途掐断。
     */
    private void writeStreamError(HttpServletResponse response, String message) {
        if (response.isCommitted()) {
            try {
                OutputStream out = response.getOutputStream();
                out.write(("event: error\ndata:{\"message\":\"" + message + "\"}\n\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException ignored) {
                // 客户端可能已经断开，这里没有补救手段，也不再往上抛
            }
            return;
        }
        try {
            writeJsonError(response, HttpServletResponse.SC_BAD_GATEWAY, message);
        } catch (IOException ignored) {
            // 同上
        }
    }
}
