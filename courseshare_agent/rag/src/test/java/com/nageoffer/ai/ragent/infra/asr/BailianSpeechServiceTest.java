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

import com.google.gson.JsonParser;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.infra.config.AIModelProperties;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import okhttp3.OkHttpClient;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BailianSpeechServiceTest {

    @Test
    void sendsBrowserAudioToDashScopeAndReadsTranscript() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse.Builder().body("{\"output\":{\"text\":\"  什么是队列？  \"}}").build());

            assertEquals("什么是队列？", service(server).transcribe(new byte[]{1, 2, 3}, "audio/webm;codecs=opus"));

            var request = server.takeRequest(2, TimeUnit.SECONDS);
            assertNotNull(request);
            assertEquals("/api/v1/services/aigc/multimodal-generation/generation", request.getTarget());
            assertEquals("Bearer test-key", request.getHeaders().get("Authorization"));
            assertEquals("disable", request.getHeaders().get("X-DashScope-SSE"));
            var body = JsonParser.parseString(request.getBody().utf8()).getAsJsonObject();
            assertEquals("qwen-audio-3.1-asr-flash", body.get("model").getAsString());
            assertEquals("webm", body.getAsJsonObject("parameters").get("format").getAsString());
            var user = body.getAsJsonObject("input").getAsJsonArray("messages").get(0).getAsJsonObject();
            var audio = user.getAsJsonArray("content").get(0).getAsJsonObject();
            assertEquals("data:audio/webm;base64,AQID", audio.getAsJsonObject("input_audio").get("data").getAsString());
        }
    }

    @Test
    void rejectsUnsupportedMediaBeforeCallingProvider() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            assertThrows(ClientException.class, () -> service(server).transcribe(new byte[]{1}, "image/png"));
            assertEquals(0, server.getRequestCount());
        }
    }

    @Test
    void providerFailureReturnsServiceError() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse.Builder().code(429).body("rate limited").build());
            assertThrows(ServiceException.class, () -> service(server).transcribe(new byte[]{1}, "audio/mp4"));
        }
    }

    private BailianSpeechService service(MockWebServer server) {
        AIModelProperties properties = new AIModelProperties();
        var provider = new AIModelProperties.ProviderConfig();
        provider.setUrl(server.url("/").toString());
        provider.setApiKey("test-key");
        properties.getProviders().put("bailian", provider);
        return new BailianSpeechService(properties, new OkHttpClient(), "qwen-audio-3.1-asr-flash", () -> null);
    }
}
