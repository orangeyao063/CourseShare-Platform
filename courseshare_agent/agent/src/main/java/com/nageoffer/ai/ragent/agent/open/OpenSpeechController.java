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

package com.nageoffer.ai.ragent.agent.open;

import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.infra.asr.BailianSpeechService;
import com.nageoffer.ai.ragent.user.service.ExternalUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/open/v1")
@RequiredArgsConstructor
public class OpenSpeechController {

    private final BailianSpeechService speechService;
    private final ExternalUserService externalUserService;

    @PostMapping(value = "/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, String>> transcribe(@RequestHeader("X-External-User") String externalUser,
                                                  @RequestParam("audio") MultipartFile audio) throws IOException {
        if (externalUser.isBlank()) {
            throw new ClientException("用户标识为空");
        }
        if (audio.isEmpty() || audio.getSize() > BailianSpeechService.MAX_AUDIO_BYTES) {
            throw new ClientException("录音为空或超过 5 MB");
        }
        UserContext.set(externalUserService.ensureUser(externalUser, null));
        try {
            return Results.success(Map.of("text", speechService.transcribe(audio.getBytes(), audio.getContentType())));
        } finally {
            UserContext.clear();
        }
    }
}
