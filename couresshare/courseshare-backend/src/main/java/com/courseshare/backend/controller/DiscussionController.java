package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.Discussion;
import com.courseshare.backend.entity.DiscussionReply;
import com.courseshare.backend.entity.User;
import com.courseshare.backend.repository.DiscussionReplyRepository;
import com.courseshare.backend.repository.DiscussionRepository;
import com.courseshare.backend.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/discussions")
public class DiscussionController {

    private final DiscussionRepository discussionRepository;
    private final DiscussionReplyRepository replyRepository;
    private final UserRepository userRepository;

    public DiscussionController(DiscussionRepository discussionRepository,
                               DiscussionReplyRepository replyRepository,
                               UserRepository userRepository) {
        this.discussionRepository = discussionRepository;
        this.replyRepository = replyRepository;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ApiResponse<List<Discussion>> listByCourse(@RequestParam String courseId) {
        return ApiResponse.ok(discussionRepository.findByCourseId(courseId));
    }

    @GetMapping("/{id}")
    public ApiResponse<Discussion> get(@PathVariable String id) {
        return ApiResponse.ok(discussionRepository.findById(id).orElse(null));
    }


    @PostMapping
    public ApiResponse<Discussion> create(@RequestBody CreateDiscussionRequest request, Authentication authentication) {
        if (isBlank(request.courseId()) || isBlank(request.title()) || isBlank(request.body())) {
            throw new IllegalArgumentException("课程、标题、内容均不能为空");
        }
        if (request.title().length() > 50 || request.body().length() > 2000) {
            throw new IllegalArgumentException("标题最多 50 字，内容最多 2000 字");
        }
        User author = requireAuthor(authentication);
        Discussion discussion = new Discussion();
        discussion.setId("d-" + UUID.randomUUID());
        discussion.setCourseId(request.courseId());
        discussion.setTitle(request.title());
        discussion.setBody(request.body());
        discussion.setAuthorId(authentication.getName());
        discussion.setAuthorName(author.getName());
        discussion.setCreatedAt(LocalDateTime.now());
        if (request.tag() != null) {
            discussion.setTag(request.tag());
        }
        return ApiResponse.ok(discussionRepository.save(discussion));
    }

    @GetMapping("/{postId}/replies")
    public ApiResponse<List<DiscussionReply>> replies(@PathVariable String postId) {
        return ApiResponse.ok(replyRepository.findByPostIdOrderByCreatedAtAscIdAsc(postId));
    }

    @PostMapping("/replies")
    @Transactional
    public ApiResponse<DiscussionReply> createReply(@RequestBody CreateReplyRequest request, Authentication authentication) {
        if (isBlank(request.postId()) || isBlank(request.body()) || request.body().length() > 500) {
            throw new IllegalArgumentException("帖子和回复内容不能为空，回复最多 500 字");
        }
        User author = requireAuthor(authentication);
        Discussion post = discussionRepository.findForReplyUpdate(request.postId())
                .orElseThrow(() -> new IllegalArgumentException("帖子不存在"));
        DiscussionReply reply = new DiscussionReply();
        reply.setId("r-" + UUID.randomUUID());
        reply.setPostId(post.getId());
        reply.setCourseId(post.getCourseId());
        reply.setBody(request.body());
        reply.setAuthorId(authentication.getName());
        reply.setAuthorName(author.getName());
        reply.setCreatedAt(LocalDateTime.now());
        if (!isBlank(request.parentReplyId())) {
            DiscussionReply parent = replyRepository.findById(request.parentReplyId())
                    .filter(item -> post.getId().equals(item.getPostId()))
                    .orElseThrow(() -> new IllegalArgumentException("回复对象不存在于当前帖子"));
            reply.setParentReplyId(parent.getId());
            reply.setParentAuthorName(parent.getAuthorName());
        }
        post.setReplyCount((post.getReplyCount() == null ? 0 : post.getReplyCount()) + 1);
        return ApiResponse.ok(replyRepository.save(reply));
    }

    private User requireAuthor(Authentication authentication) {
        if (authentication == null) {
            throw new IllegalArgumentException("请先登录后再参与讨论");
        }
        return userRepository.findById(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("讨论账号不存在"));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public record CreateDiscussionRequest(String courseId, String title, String body, Discussion.Tag tag) {
    }

    public record CreateReplyRequest(String postId, String body, String parentReplyId) {
    }
}
