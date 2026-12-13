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

package com.nageoffer.ai.ragent.study.enums;

import java.util.Arrays;

/**
 * 资料加工动作
 * <p>
 * 三类动作共用同一条 map-reduce 管线：差异只在「分段提炼的提示词」和「多段结果的合并方式」上。
 * 新增动作（如生成思维导图、出考卷）只需在这里加一项并补一个提示词，不改执行器。
 */
public enum StudyAction {

    /**
     * 总结：分段提炼要点，再归并成结构化摘要
     */
    SUMMARIZE("summarize", "内容总结"),

    /**
     * 生成资料：把要点扩写成可直接学习的讲义
     */
    REWRITE("rewrite", "生成资料"),

    /**
     * 练习题：分段出题，汇总去重后输出题目列表
     */
    EXERCISE("exercise", "生成练习题");

    private final String code;
    private final String displayName;

    StudyAction(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * 按编码解析，非法值返回 null 由调用方决定报错文案
     */
    public static StudyAction of(String code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(action -> action.code.equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(null);
    }
}
