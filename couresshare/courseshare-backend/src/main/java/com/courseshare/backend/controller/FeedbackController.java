package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Feedback;
import com.courseshare.backend.repository.FeedbackRepository;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {

    private final FeedbackRepository feedbackRepository;

    public FeedbackController(FeedbackRepository feedbackRepository) {
        this.feedbackRepository = feedbackRepository;
    }

    /** 用户提交意见反馈（需登录）。 */
    @PostMapping
    public ApiResponse<Feedback> submit(@RequestBody Feedback feedback) {
        if (feedback == null) feedback = new Feedback();
        if (feedback.getContent() == null || feedback.getContent().trim().isEmpty()) {
            return ApiResponse.fail(400, "反馈内容不能为空");
        }
        // 只保留合理长度，其余由实体默认值兜底
        Feedback entity = new Feedback();
        entity.setUserOpenid(feedback.getUserOpenid() == null ? "" : feedback.getUserOpenid());
        entity.setUserName(feedback.getUserName() == null ? "" : feedback.getUserName());
        entity.setType(feedback.getType() == null || feedback.getType().isEmpty() ? "建议" : feedback.getType());
        entity.setContent(feedback.getContent().trim().length() > 1000
                ? feedback.getContent().trim().substring(0, 1000) : feedback.getContent().trim());
        entity.setContact(feedback.getContact() == null ? "" : feedback.getContact());
        entity.setStatus("new");
        entity.setCreatedAt(LocalDateTime.now());
        return ApiResponse.ok(feedbackRepository.save(entity));
    }

    /** 管理端查看用户提交的意见反馈，按时间倒序（最新在前）。 */
    @GetMapping
    public ApiResponse<List<Feedback>> list() {
        return ApiResponse.ok(feedbackRepository.findAllByOrderByCreatedAtDescIdDesc());
    }

    /** 管理端标记反馈状态：new（待处理）/ handled（已处理）/ ignored（不处理）。 */
    @PutMapping("/{id}/status")
    public ApiResponse<Feedback> updateStatus(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        Feedback entity = feedbackRepository.findById(id).orElse(null);
        if (entity == null) {
            return ApiResponse.fail(404, "反馈不存在或已被删除");
        }
        String status = body == null ? null : body.get("status");
        if (status == null || !(status.equals("new") || status.equals("handled") || status.equals("ignored"))) {
            return ApiResponse.fail(400, "反馈状态不合法");
        }
        entity.setStatus(status);
        return ApiResponse.ok(feedbackRepository.save(entity));
    }
}
