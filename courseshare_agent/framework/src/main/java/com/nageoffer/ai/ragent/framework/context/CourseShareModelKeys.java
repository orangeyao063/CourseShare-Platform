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

public interface CourseShareModelKeys {
    String BASE_URL = "https://dashscope.aliyuncs.com";
    String MODEL = "qwen-plus";
    String KEY_REQUIRED = "请先在 AI 助教设置中填写自己的百炼 API Key";

    default String baseUrl() {
        return BASE_URL;
    }

    /** Returns null outside CourseShare. For a CourseShare account a missing key is an error. */
    String currentKey();
}
