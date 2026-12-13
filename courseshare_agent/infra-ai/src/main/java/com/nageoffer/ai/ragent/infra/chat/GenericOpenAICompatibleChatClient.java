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

package com.nageoffer.ai.ragent.infra.chat;

import com.nageoffer.ai.ragent.framework.convention.ChatRequest;
import com.nageoffer.ai.ragent.infra.model.ModelTarget;
import org.springframework.stereotype.Service;

/**
 * 通用 OpenAI 兼容协议聊天客户端
 * <p>
 * 兜底用途：当 {@code ai.providers.<id>} 里出现了没有专属子类的提供商（vLLM、LM Studio、one-api、
 * 各类兼容网关）时，由本客户端承接，从而做到「接入新的兼容端点只改配置、不加代码」。
 * <p>
 * 与其他子类的两点差异：
 * <ol>
 *   <li>不强制要求 API Key —— 本地推理服务通常裸跑，云端网关则需要，按「有则带」处理；</li>
 *   <li>{@link #provider()} 返回固定的协议标识而非提供商名，实际提供商名由
 *       {@link ModelTarget#candidate()} 携带，路由侧据此回退到本客户端。</li>
 * </ol>
 * 不发送任何厂商私有字段（如 enable_thinking），只使用 OpenAI 协议标准字段，保证最大兼容性。
 */
@Service
public class GenericOpenAICompatibleChatClient extends AbstractOpenAIStyleChatClient {

    /**
     * 协议级标识，不是真实提供商名；仅用于在 ChatClient 注册表中登记兜底实现
     */
    public static final String CLIENT_ID = "openai-compatible";

    @Override
    public String provider() {
        return CLIENT_ID;
    }

    @Override
    protected boolean requiresApiKey() {
        return false;
    }

    @Override
    protected boolean optionalApiKey() {
        return true;
    }

    @Override
    public String chat(ChatRequest request, ModelTarget target) {
        return doChat(request, target);
    }

    @Override
    public StreamCancellationHandle streamChat(ChatRequest request, StreamCallback callback, ModelTarget target) {
        return doStreamChat(request, callback, target);
    }
}
