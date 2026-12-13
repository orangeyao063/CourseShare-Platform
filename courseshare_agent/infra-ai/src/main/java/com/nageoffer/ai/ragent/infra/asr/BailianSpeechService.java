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

package com.nageoffer.ai.ragent.infra.asr;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.framework.context.CourseShareModelKeys;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.infra.config.AIModelProperties;
import com.nageoffer.ai.ragent.infra.enums.ModelProvider;
import com.nageoffer.ai.ragent.infra.http.HttpMediaTypes;
import com.nageoffer.ai.ragent.infra.http.HttpResponseHelper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
public class BailianSpeechService {

    public static final int MAX_AUDIO_BYTES = 5 * 1024 * 1024;
    private static final String ENDPOINT = "/api/v1/services/aigc/multimodal-generation/generation";
    private static final Gson GSON = new Gson();

    private final AIModelProperties properties;
    private final OkHttpClient httpClient;
    private final String model;
    private final CourseShareModelKeys modelKeys;

    public BailianSpeechService(AIModelProperties properties,
                                @Qualifier("syncHttpClient") OkHttpClient httpClient,
                                @Value("${ai.speech.model:qwen-audio-3.1-asr-flash}") String model,
                                CourseShareModelKeys modelKeys) {
        this.properties = properties;
        this.httpClient = httpClient;
        this.model = model;
        this.modelKeys = modelKeys;
    }

    public String transcribe(byte[] audio, String contentType) {
        if (audio.length == 0 || audio.length > MAX_AUDIO_BYTES) {
            throw new ClientException("录音为空或超过 5 MB");
        }
        String format = audioFormat(contentType);
        var provider = properties.getProviders().get(ModelProvider.BAI_LIAN.getId());
        String personalKey = modelKeys.currentKey();
        String apiKey = personalKey != null ? personalKey : provider == null ? null : provider.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new ServiceException("百炼语音识别尚未配置");
        }

        String mime = format.equals("mp3") ? "audio/mpeg" : "audio/" + format;
        String dataUri = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(audio);
        var content = Map.of("type", "input_audio", "input_audio", Map.of("data", dataUri));
        var message = Map.of("role", "user", "content", List.of(content));
        var payload = Map.of("model", model, "input", Map.of("messages", List.of(message)),
                "parameters", Map.of("format", format));
        Request request = new Request.Builder()
                .url(HttpUrl.get(personalKey == null ? provider.getUrl() : modelKeys.baseUrl())
                        .newBuilder().encodedPath(ENDPOINT).build())
                .header("Authorization", "Bearer " + apiKey)
                .header("X-DashScope-SSE", "disable")
                .post(RequestBody.create(GSON.toJson(payload), HttpMediaTypes.JSON))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                log.warn("百炼语音识别请求失败: status={}", response.code());
                throw new ServiceException("百炼语音识别调用失败，请稍后重试");
            }
            JsonObject result = HttpResponseHelper.parseJson(response.body(), "百炼语音识别");
            JsonElement output = result == null ? null : result.get("output");
            JsonElement text = output != null && output.isJsonObject() ? output.getAsJsonObject().get("text") : null;
            if (text == null || !text.isJsonPrimitive() || !text.getAsJsonPrimitive().isString()) {
                throw new ServiceException("百炼语音识别没有返回转写结果");
            }
            String transcript = text.getAsString().strip();
            if (transcript.isEmpty()) {
                throw new ClientException("没有听清，请再说一次");
            }
            return transcript;
        } catch (IOException | JsonParseException e) {
            log.warn("百炼语音识别通信异常: {}", e.getClass().getSimpleName());
            throw new ServiceException("百炼语音识别暂时不可用，请稍后重试");
        }
    }

    private String audioFormat(String contentType) {
        String mime = contentType == null ? "" : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return switch (mime) {
            case "audio/webm", "video/webm" -> "webm";
            case "audio/mp4", "video/mp4" -> "mp4";
            case "audio/ogg" -> "ogg";
            case "audio/wav", "audio/x-wav" -> "wav";
            case "audio/mpeg" -> "mp3";
            default -> throw new ClientException("暂不支持这种录音格式");
        };
    }
}
