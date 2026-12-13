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

package com.nageoffer.ai.ragent.agent.config;

import com.alibaba.ttl.TtlRunnable;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import reactor.core.scheduler.Schedulers;

/**
 * 让 Reactor 线程也能带上 TTL 上下文
 * <p>
 * 背景：Agent 的对话跑在 {@code Schedulers.boundedElastic()} 上，而自建线程池都用了
 * {@code TtlExecutors} 包装、唯独 Reactor 没有。结果是请求线程上设置的
 * {@code UserContext} / {@code CourseContext} 一到 Agent 内部就全成了 null——
 * 表现为「传了 courseId 却仍然全库检索」这种"参数明明给了却不生效"的怪现象。
 * <p>
 * 这是 TTL 官方推荐的做法：给 Reactor 挂一个全局调度钩子，每个任务提交时把当前线程的
 * TTL 值快照进包装后的 Runnable。只影响 TTL 的传递，不改变调度策略。
 */
@Slf4j
@Configuration
@ConditionalOnAgentEngine
public class TtlReactorConfig {

    private static final String HOOK_KEY = "ragent-ttl-context";

    @PostConstruct
    void installTtlHook() {
        Schedulers.onScheduleHook(HOOK_KEY, TtlRunnable::get);
        log.info("已为 Reactor 安装 TTL 上下文传递钩子");
    }
}
