package com.courseshare.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 调用 AI 能力层（Agent 平台）的客户端。
 *
 * <p>只做一件事：把 SSE 流原样转发给前端。不解析、不改写——回复内容怎么写由 AI 侧决定，
 * 这一层如果动手脚，两边逻辑迟早不一致。
 *
 * <p>鉴权走服务间共享密钥（X-App-Key），用户身份用 X-External-User 传 openid，
 * 这样课享用户不需要在 AI 平台再注册一套账号。
 */
@Service
public class RagentClient {

    private static final Logger log = LoggerFactory.getLogger(RagentClient.class);

    /** 连接超时要短：AI 侧没起就立刻失败，不要让用户干等 */
    private static final int CONNECT_TIMEOUT_MS = 5_000;

    /** 读超时要长：一次回答可能包含检索 + 多轮工具调用，短了会把正常请求掐断 */
    private static final int READ_TIMEOUT_MS = 180_000;

    private final RestTemplate restTemplate;

    private final boolean enabled;

    private final String baseUrl;

    private final String appKey;

    public RagentClient(@Value("${courseshare.ai.enabled:false}") boolean enabled,
                        @Value("${courseshare.ai.ragent-base-url:}") String baseUrl,
                        @Value("${courseshare.ai.app-key:}") String appKey) {
        String key = appKey.trim();
        if (enabled && (key.length() < 32 || key.startsWith("dev-"))) {
            throw new IllegalStateException("Set RAGENT_OPEN_API_KEY to a random secret of at least 32 characters");
        }
        this.enabled = enabled;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.appKey = key;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(READ_TIMEOUT_MS);
        this.restTemplate = new RestTemplate(factory);
    }

    /** AI 能力是否已启用，未启用时接口直接返回友好提示而不是报错 */
    public boolean isEnabled() {
        return enabled;
    }

    public record ModelKeyRequest(String apiKey) {
        @Override
        public String toString() {
            return "ModelKeyRequest[redacted]";
        }
    }

    public Map<String, Object> modelConfig(String openid, HttpMethod method, ModelKeyRequest body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        if (body != null) headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(URI.create(baseUrl + "/open/v1/model-config"), method,
                new HttpEntity<>(body, headers), new ParameterizedTypeReference<Map<String, Object>>() {}).getBody();
    }

    public Map<String, Object> transcribe(String openid, MultipartFile audio) {
        HttpHeaders partHeaders = new HttpHeaders();
        String contentType = audio.getContentType();
        partHeaders.setContentType(contentType == null ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(contentType));
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("audio", new HttpEntity<>(audio.getResource(), partHeaders));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        return restTemplate.exchange(URI.create(baseUrl + "/open/v1/transcribe"), HttpMethod.POST,
                new HttpEntity<>(body, headers), new ParameterizedTypeReference<Map<String, Object>>() {}).getBody();
    }

    /**
     * 发起一次流式提问，把上游 SSE 原样写进输出流。
     *
     * <p>这里刻意边读边 flush：如果攒满再写，前端就会一直白屏，流式也就失去意义了。
     *
     * @param openid        课享用户标识，作为 AI 侧的账号依据
     * @param question      用户问题
     * @param conversationId 会话ID，为空表示新会话
     * @param courseId      课程ID，后续用于限定检索范围
     * @param out           响应输出流
     */
    public void streamChat(String openid, String question, String conversationId,
                           String courseId, OutputStream out) throws IOException {
        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/open/v1/chat")
                .queryParam("question", "{question}")
                .queryParamIfPresent("conversationId", java.util.Optional.ofNullable(blankToNull(conversationId)))
                .queryParamIfPresent("courseId", java.util.Optional.ofNullable(blankToNull(courseId)))
                .encode(StandardCharsets.UTF_8)
                .buildAndExpand(Map.of("question", question))
                .toUri();

        restTemplate.execute(uri, HttpMethod.GET, request -> {
            request.getHeaders().set("X-App-Key", appKey);
            request.getHeaders().set("X-External-User", openid);
            request.getHeaders().set("Accept", "text/event-stream");
        }, response -> {
            try (InputStream in = response.getBody()) {
                byte[] buffer = new byte[2048];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    out.flush();
                }
            }
            return null;
        });
    }

    /**
     * 拍照问课件：把用户选的图片 + 问题转给 AI 侧的 vision-chat，SSE 原样透传。
     *
     * <p>图片用 multipart 发送（image + question 两个字段），回复与 /open/v1/chat 同格式
     * （message 帧的 delta 是整段回答），透传逻辑与 streamChat 完全一致。
     */
    public void streamVisionChat(String openid, byte[] imageBytes, String imageContentType, String imageFilename,
                                 String question, String courseId, OutputStream out) throws IOException {
        URI uri = URI.create(baseUrl + "/open/v1/vision-chat");

        org.springframework.http.HttpHeaders partHeaders = new org.springframework.http.HttpHeaders();
        partHeaders.setContentType(org.springframework.http.MediaType.parseMediaType(
                imageContentType == null || imageContentType.isBlank() ? "image/png" : imageContentType));
        org.springframework.core.io.Resource imagePart = new org.springframework.core.io.ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return imageFilename == null || imageFilename.isBlank() ? "image.png" : imageFilename;
            }
        };
        org.springframework.util.MultiValueMap<String, Object> body = new org.springframework.util.LinkedMultiValueMap<>();
        body.add("image", new org.springframework.http.HttpEntity<>(imagePart, partHeaders));
        body.add("question", question);
        String scopedCourse = blankToNull(courseId);
        if (scopedCourse != null) {
            body.add("courseId", scopedCourse);
        }

        org.springframework.http.HttpHeaders requestHeaders = new org.springframework.http.HttpHeaders();
        requestHeaders.setContentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA);
        requestHeaders.set("X-App-Key", appKey);
        requestHeaders.set("X-External-User", openid);
        requestHeaders.set("Accept", "text/event-stream");

        org.springframework.http.converter.FormHttpMessageConverter formWriter =
                new org.springframework.http.converter.FormHttpMessageConverter();

        restTemplate.execute(uri, HttpMethod.POST, request -> {
            request.getHeaders().putAll(requestHeaders);
            formWriter.write(body, org.springframework.http.MediaType.MULTIPART_FORM_DATA, request);
        }, response -> {
            try (InputStream in = response.getBody()) {
                byte[] buffer = new byte[2048];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    out.flush();
                }
            }
            return null;
        });
    }

    /**
     * 「我的」页 AI 个性化卡片：长期记忆 + 学习足迹（一次性 JSON，非流式）。
     */
    public java.util.Map<String, Object> fetchProfile(String openid) {
        URI uri = java.net.URI.create(baseUrl + "/open/v1/profile");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        org.springframework.http.ResponseEntity<java.util.Map<String, Object>> response =
                restTemplate.exchange(uri, HttpMethod.GET,
                        new org.springframework.http.HttpEntity<>(headers),
                        new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                        });
        return response.getBody();
    }

    /** 忘掉单条记忆 */
    public void forgetMemory(String openid, String memoryId) {
        URI uri = java.net.URI.create(baseUrl + "/open/v1/profile/memory/" + memoryId);
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        restTemplate.exchange(uri, HttpMethod.DELETE,
                new org.springframework.http.HttpEntity<>(headers),
                new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                });
    }

    /** 清空全部记忆 */
    public void forgetAllMemory(String openid) {
        URI uri = java.net.URI.create(baseUrl + "/open/v1/profile/memory");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        restTemplate.exchange(uri, HttpMethod.DELETE,
                new org.springframework.http.HttpEntity<>(headers),
                new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                });
    }

    /**
     * 生成练习题。非流式：出题是"一次性拿到整卷"，流式反而让前端没法渲染答题卡。
     *
     * @return AI 侧原始响应 {code, message, data}
     */
    public java.util.Map<String, Object> generateExercises(String openid, java.util.Map<String, Object> payload) {
        URI uri = java.net.URI.create(baseUrl + "/open/v1/exercises");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        org.springframework.http.HttpEntity<java.util.Map<String, Object>> entity =
                new org.springframework.http.HttpEntity<>(payload, headers);
        org.springframework.http.ResponseEntity<java.util.Map<String, Object>> response =
                restTemplate.exchange(uri, org.springframework.http.HttpMethod.POST, entity,
                        new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                        });
        return response.getBody();
    }

    /**
     * 导出题目文档。
     *
     * <p>AI 侧回的是文件流 + Content-Disposition，这里把文件名也读出来，
     * 免得业务侧自己猜一个名字（套卷标题里可能带空格和中文）。
     */
    public ExportedFile exportExercises(String openid, String setId) {
        URI uri = java.net.URI.create(baseUrl + "/open/v1/exercises/" + setId + "/export");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        org.springframework.http.ResponseEntity<byte[]> response = restTemplate.exchange(
                uri, org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(headers), byte[].class);

        String filename = "练习题.md";
        String disposition = response.getHeaders().getFirst(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION);
        if (disposition != null) {
            int idx = disposition.indexOf("UTF-8''");
            if (idx >= 0) {
                try {
                    String encoded = disposition.substring(idx + 7).replace("\"", "").trim();
                    filename = java.net.URLDecoder.decode(encoded, java.nio.charset.StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    // 文件名解析失败就用默认名，不影响下载内容
                }
            }
        }
        return new ExportedFile(filename, response.getBody());
    }

    /**
     * 拉取练习套卷详情（含题目与答案），供答题卡渲染与判分后回显。
     */
    public java.util.Map<String, Object> fetchExerciseSet(String openid, String setId) {
        URI uri = java.net.URI.create(baseUrl + "/open/v1/exercises/" + setId);
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        org.springframework.http.ResponseEntity<java.util.Map<String, Object>> response =
                restTemplate.exchange(uri, org.springframework.http.HttpMethod.GET,
                        new org.springframework.http.HttpEntity<>(headers),
                        new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                        });
        return response.getBody();
    }

    /**
     * 提交作答：把逐题选项下标交给 AI 侧重判分并刷新薄弱点。
     *
     * @param payload {courseId, items:[{exerciseId, pickedIndex}]}
     */
    public java.util.Map<String, Object> submitAttempts(String openid, java.util.Map<String, Object> payload) {
        URI uri = java.net.URI.create(baseUrl + "/open/v1/exercises/attempt");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        org.springframework.http.HttpEntity<java.util.Map<String, Object>> entity =
                new org.springframework.http.HttpEntity<>(payload, headers);
        org.springframework.http.ResponseEntity<java.util.Map<String, Object>> response =
                restTemplate.exchange(uri, org.springframework.http.HttpMethod.POST, entity,
                        new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                        });
        return response.getBody();
    }

    /**
     * 错题本：拉取作答记录（默认只看答错的）。
     */
    public java.util.Map<String, Object> listAttempts(String openid, String courseId, boolean wrongOnly, int limit) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseUrl + "/open/v1/exercises/attempts")
                .queryParam("wrongOnly", wrongOnly)
                .queryParam("limit", limit);
        if (courseId != null && !courseId.isBlank()) {
            builder.queryParam("courseId", courseId);
        }
        URI uri = builder.encode(StandardCharsets.UTF_8).build().toUri();
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        org.springframework.http.ResponseEntity<java.util.Map<String, Object>> response =
                restTemplate.exchange(uri, org.springframework.http.HttpMethod.GET,
                        new org.springframework.http.HttpEntity<>(headers),
                        new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                        });
        return response.getBody();
    }

    /**
     * 导出的文档
     */
    public record ExportedFile(String filename, byte[] content) {
    }

    /**
     * 确保课程有对应知识库（没有就建），返回 kbId。
     *
     * <p>在资料上传成功后调用——课程导入时不建库，否则课表里十几门课会产生一堆空集合。
     */
    @SuppressWarnings("unchecked")
    public String syncCourseKb(String openid, String courseId, String courseName) {
        URI uri = URI.create(baseUrl + "/open/v1/kb/sync");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("courseId", courseId);
        payload.put("courseName", courseName == null ? "" : courseName);

        org.springframework.http.ResponseEntity<java.util.Map<String, Object>> response = restTemplate.exchange(
                uri, org.springframework.http.HttpMethod.POST,
                new org.springframework.http.HttpEntity<>(payload, headers),
                new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                });
        java.util.Map<String, Object> body = response.getBody();
        if (body == null || body.get("data") == null) {
            return null;
        }
        return java.util.Objects.toString(((java.util.Map<?, ?>) body.get("data")).get("kbId"), null);
    }

    /**
     * 把资料文件交给 AI 侧解析入库。
     *
     * <p>用 multipart 直传而不是给 URL：两个服务同机部署时本地文件最省事，
     * 也避免 AI 侧为了拉文件再去访问业务系统的静态资源（那等于把 /uploads 暴露出去）。
     *
     * @return 文档 ID，失败返回 null
     */
    @SuppressWarnings("unchecked")
    public String uploadDocument(String openid, String kbId, java.io.File file, String displayName, String documentId) {
        URI uri = URI.create(baseUrl + "/open/v1/kb/docs");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA);
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);

        org.springframework.core.io.ByteArrayResource resource;
        try {
            byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
            resource = new org.springframework.core.io.ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return displayName == null ? file.getName() : displayName;
                }
            };
        } catch (java.io.IOException e) {
            log.warn("读取资料文件失败, path={}", file.getAbsolutePath(), e);
            return null;
        }

        org.springframework.util.MultiValueMap<String, Object> body = new org.springframework.util.LinkedMultiValueMap<>();
        body.add("kbId", kbId);
        body.add("chunk", "false");
        body.add("documentId", documentId);
        body.add("file", resource);

        org.springframework.http.ResponseEntity<java.util.Map<String, Object>> response = restTemplate.exchange(
                uri, org.springframework.http.HttpMethod.POST,
                new org.springframework.http.HttpEntity<>(body, headers),
                new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {
                });
        java.util.Map<String, Object> result = response.getBody();
        if (result == null || result.get("data") == null) {
            return null;
        }
        return java.util.Objects.toString(((java.util.Map<?, ?>) result.get("data")).get("docId"), null);
    }

    public String documentStatus(String openid, String docId) {
        Object data = kbDocumentRequest(openid, docId, "/status", null, HttpMethod.GET);
        return data instanceof java.util.Map<?, ?> doc
                ? java.util.Objects.toString(doc.get("status"), null) : null;
    }

    public void startDocumentIndex(String openid, String courseId, String docId) {
        kbDocumentRequest(openid, docId, "/chunk", courseId, HttpMethod.POST);
    }

    public void deleteDocument(String openid, String courseId, String docId) {
        kbDocumentRequest(openid, docId, "", courseId, HttpMethod.DELETE);
    }

    private Object kbDocumentRequest(String openid, String docId, String suffix, String courseId, HttpMethod method) {
        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/open/v1/kb/docs/{docId}" + suffix)
                .queryParamIfPresent("courseId", java.util.Optional.ofNullable(courseId))
                .encode().buildAndExpand(docId).toUri();
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-App-Key", appKey);
        headers.set("X-External-User", openid);
        java.util.Map<String, Object> response = restTemplate.exchange(uri, method,
                new org.springframework.http.HttpEntity<>(headers),
                new org.springframework.core.ParameterizedTypeReference<java.util.Map<String, Object>>() {}).getBody();
        if (response == null || !"0".equals(String.valueOf(response.get("code")))) {
            throw new IllegalStateException("Agent 未完成文档操作");
        }
        return response.get("data");
    }

    private String trimTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
