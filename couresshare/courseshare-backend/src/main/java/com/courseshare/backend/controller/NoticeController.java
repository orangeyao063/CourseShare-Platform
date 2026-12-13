package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Notice;
import com.courseshare.backend.repository.NoticeRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/notices")
public class NoticeController {

    private final NoticeRepository noticeRepository;

    public NoticeController(NoticeRepository noticeRepository) {
        this.noticeRepository = noticeRepository;
    }

    /** 公开：只返回有效公告。 */
    @GetMapping
    public ApiResponse<List<Notice>> publicList() {
        List<Notice> active = noticeRepository.findAll().stream()
                .filter(n -> Boolean.TRUE.equals(n.getActive())).toList();
        return ApiResponse.ok(active);
    }

    @GetMapping("/{id}")
    public ApiResponse<Notice> get(@PathVariable Long id) {
        return ApiResponse.ok(noticeRepository.findById(id).orElse(null));
    }

    @PostMapping
    public ApiResponse<Notice> create(@RequestBody Notice notice) {
        if (notice.getActive() == null) notice.setActive(true);
        if (notice.getPinned() == null) notice.setPinned(false);
        notice.setCreatedAt(LocalDateTime.now());
        notice.setUpdatedAt(LocalDateTime.now());
        notice.setCreatedBy(SecurityContextHolder.getContext().getAuthentication().getName());
        return ApiResponse.ok(noticeRepository.save(notice));
    }

    @PutMapping("/{id}")
    public ApiResponse<Notice> update(@PathVariable Long id, @RequestBody Notice notice) {
        notice.setId(id);
        return ApiResponse.ok(noticeRepository.save(notice));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        noticeRepository.deleteById(id);
        return ApiResponse.ok();
    }
}
