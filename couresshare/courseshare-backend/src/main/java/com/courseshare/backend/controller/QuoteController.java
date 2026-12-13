package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Quote;
import com.courseshare.backend.repository.QuoteRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/quotes")
public class QuoteController {

    private final QuoteRepository quoteRepository;

    public QuoteController(QuoteRepository quoteRepository) {
        this.quoteRepository = quoteRepository;
    }

    /** 公开：首页轮播用，只返回启用且未删除的语录。 */
    @GetMapping("/rotation")
    public ApiResponse<List<Quote>> rotation() {
        List<Quote> list = quoteRepository.findAll().stream()
                .filter(q -> Boolean.TRUE.equals(q.getEnabled()) && !Boolean.TRUE.equals(q.getDeleted()))
                .toList();
        return ApiResponse.ok(list);
    }

    @GetMapping
    public ApiResponse<List<Quote>> list() {
        return ApiResponse.ok(quoteRepository.findAll());
    }

    @PostMapping
    public ApiResponse<Quote> create(@RequestBody Quote quote) {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        if (quote.getCreatedAt() == null) quote.setCreatedAt(now);
        quote.setUpdatedAt(now);
        if (quote.getEnabled() == null) quote.setEnabled(true);
        if (quote.getDeleted() == null) quote.setDeleted(false);
        if (quote.getSortOrder() == null) quote.setSortOrder(0);
        return ApiResponse.ok(quoteRepository.save(quote));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        quoteRepository.deleteById(id);
        return ApiResponse.ok();
    }

    /** 部分更新：只覆盖请求里出现的字段（文本 / 署名 / 启用状态）。 */
    @PutMapping("/{id}")
    public ApiResponse<Quote> update(@PathVariable Long id, @RequestBody java.util.Map<String, Object> body) {
        Quote q = quoteRepository.findById(id).orElse(null);
        if (q == null) return ApiResponse.ok();
        if (body.containsKey("text")) q.setText((String) body.get("text"));
        if (body.containsKey("attribution")) q.setAttribution((String) body.get("attribution"));
        if (body.containsKey("enabled")) q.setEnabled(Boolean.parseBoolean(String.valueOf(body.get("enabled"))));
        q.setUpdatedAt(java.time.LocalDateTime.now());
        return ApiResponse.ok(quoteRepository.save(q));
    }
}
