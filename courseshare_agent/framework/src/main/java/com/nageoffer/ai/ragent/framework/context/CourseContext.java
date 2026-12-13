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

package com.nageoffer.ai.ragent.framework.context;

import com.alibaba.ttl.TransmittableThreadLocal;

/**
 * 当前请求绑定的课程知识库
 * <p>
 * 业务系统（课享）每次对话/出题都带着 courseId，检索必须限定在这门课自己的 collection 里，
 * 否则问"第三章讲了什么"会把别的课的第三章也捞出来。
 * <p>
 * 为什么用 ThreadLocal 而不是层层传参：检索链路要穿过 服务层 → 检索门面 → 意图解析 → 通道，
 * 中间十几层签名都得改，且大多数中间层并不关心 courseId。跟在 {@link UserContext} 后面走同一条
 * TransmittableThreadLocal，跨线程（Agent 的工具调用跑在 boundedElastic 上）也能带过去。
 */
public final class CourseContext {

    /**
     * 放进 AgentScope {@code RuntimeContext} 的键。
     * <p>
     * 因为 Agent 的工具执行跑在 AgentScope 自己的线程池上（{@code eval_executor_*}），
     * 既不认 TransmittableThreadLocal 也没法用 TtlExecutors 包装，
     * 只能借框架自带的 RuntimeContext 把"这门课用哪个库"带过线程边界。
     */
    public static final String RUNTIME_KEY = "courseCollection";
    public static final String RUNTIME_COURSE_ID = "courseId";

    private static final TransmittableThreadLocal<Scope> SCOPE = new TransmittableThreadLocal<>();

    private CourseContext() {
    }

    /**
     * 设置本次请求限定的向量集合名；传 null 表示不限定（全库检索）
     */
    public static void setCollection(String collectionName) {
        setScope(null, collectionName);
    }

    public static void setScope(String courseId, String collectionName) {
        if (collectionName == null || collectionName.isBlank()) {
            clear();
            return;
        }
        SCOPE.set(new Scope(courseId, collectionName.trim()));
    }

    public static String getCollection() {
        Scope scope = SCOPE.get();
        return scope == null ? null : scope.collection();
    }

    public static String getCourseId() {
        Scope scope = SCOPE.get();
        return scope == null ? null : scope.courseId();
    }

    public static void clear() {
        SCOPE.remove();
    }

    private record Scope(String courseId, String collection) {
    }
}
