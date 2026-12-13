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

package com.nageoffer.ai.ragent.study.support;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 题目 JSON 的解析与规范化
 * <p>
 * 批量加工（{@code StudyTaskServiceImpl}）和对话内出题（{@code ExerciseGenerationService}）共用这一套：
 * 两处各写一份，改了一处忘了另一处，就会出现「后台出的题能判分、对话里出的题不能」这种鬼问题。
 * <p>
 * 核心职责是把模型那种不稳定输出拧成可判分的结构：剥掉选项里的「A. 」前缀，
 * 把 answer 从「A」「B选项」对齐成选项原文，对不齐的题直接丢掉而不是猜。
 */
@Slf4j
public final class ExerciseJson {

    /**
     * 答案里的选项字母：只认开头的 A-F，避免把「ArrayList 是…」这类正文误判成选项代号
     */
    private static final Pattern LETTER_PATTERN = Pattern.compile("^[A-Fa-f]");

    private ExerciseJson() {
    }

    /**
     * 容错解析：模型常把 JSON 包进 ```json 围栏，或在前后加解释文字
     */
    public static List<JSONObject> parseArray(String raw) {
        List<JSONObject> result = new ArrayList<>();
        if (StrUtil.isBlank(raw)) {
            return result;
        }
        String text = raw.replace("```json", "").replace("```", "");
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return result;
        }
        try {
            JSONArray array = JSONUtil.parseArray(text.substring(start, end + 1));
            for (Object item : array) {
                if (item instanceof JSONObject object
                        && StrUtil.isNotBlank(object.getStr("stem"))
                        && (StrUtil.isNotBlank(object.getStr("answer")) || object.containsKey("answers"))) {
                    result.add(object);
                }
            }
        } catch (Exception e) {
            log.warn("题目 JSON 解析失败，已丢弃该段, 片段={}", StrUtil.sub(raw, 0, 120), e);
        }
        return result;
    }

    /**
     * 规范化一道题：剥选项前缀 + 把 answer 对齐成选项原文，对不齐返回 null
     */
    public static JSONObject normalize(JSONObject raw) {
        String stem = StrUtil.trimToEmpty(raw.getStr("stem"));
        String answer = StrUtil.trimToEmpty(raw.getStr("answer"));
        JSONArray rawOptions = raw.getJSONArray("options");
        if (stem.isEmpty() || rawOptions == null || rawOptions.isEmpty()) {
            return null;
        }
        List<String> options = new ArrayList<>(rawOptions.size());
        for (Object option : rawOptions) {
            String text = stripOptionPrefix(String.valueOf(option));
            if (!text.isEmpty()) {
                options.add(text);
            }
        }

        if (options.size() < 2 || new HashSet<>(options).size() != options.size()) {
            return null;
        }
        String type = normalizeType(raw.getStr("type"));
        List<String> correct = new ArrayList<>();
        if ("multi".equals(type)) {
            JSONArray rawAnswers = raw.getJSONArray("answers");
            if (rawAnswers == null || rawAnswers.size() < 2) {
                return null;
            }
            for (Object rawAnswer : rawAnswers) {
                if (!(rawAnswer instanceof String text)) {
                    return null;
                }
                String option = stripOptionPrefix(text);
                if (!options.contains(option) || correct.contains(option)) {
                    return null;
                }
                correct.add(option);
            }
        } else {
            int index = matchOptionIndex(answer, options);
            if (index < 0) {
                return null;
            }
            correct.add(options.get(index));
        }

        if (!"judge".equals(type) && options.size() > 2) {
            Collections.shuffle(options, ThreadLocalRandom.current());
        }
        List<Integer> indexes = correct.stream().map(options::indexOf).sorted().toList();
        JSONObject item = new JSONObject();
        item.set("type", type);
        item.set("stem", stem);
        item.set("options", options);
        item.set("answer", String.join("；", indexes.stream().map(options::get).toList()));
        if ("multi".equals(type)) {
            item.set("answerIndexes", indexes);
        } else {
            item.set("answerIndex", indexes.get(0));
        }
        item.set("explanation", StrUtil.trimToEmpty(raw.getStr("explanation")));
        // 知识点：模型可能不返回，留空由上层归入「综合」
        item.set("kp", StrUtil.trimToEmpty(raw.getStr("kp")));
        return item;
    }

    public static String normalizeType(String type) {
        return switch (StrUtil.trimToEmpty(type).toLowerCase(Locale.ROOT)) {
            case "multi", "multiple", "multi_choice" -> "multi";
            case "judge", "judgment", "true_false", "boolean" -> "judge";
            case "single", "single_choice", "" -> "single";
            default -> StrUtil.trimToEmpty(type).toLowerCase(Locale.ROOT);
        };
    }

    public static List<Integer> parseIndexes(String json) {
        if (StrUtil.isBlank(json)) {
            return List.of();
        }
        try {
            List<Integer> indexes = new ArrayList<>();
            for (Object value : JSONUtil.parseArray(json)) {
                if (!(value instanceof Integer index) || index < 0 || indexes.contains(index)) {
                    return List.of();
                }
                indexes.add(index);
            }
            return indexes.stream().sorted().toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public static String stripOptionPrefix(String option) {
        return StrUtil.trimToEmpty(option).replaceFirst("^[A-Fa-f][\\s.、．)）:：]+", "").trim();
    }

    /**
     * 答案对齐顺序：原文精确匹配 → 剥前缀后匹配 → 按首字母 A/B/C/D 落到下标
     */
    public static int matchOptionIndex(String answer, List<String> options) {
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).equals(answer)) {
                return i;
            }
        }
        String stripped = stripOptionPrefix(answer);
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).equals(stripped)) {
                return i;
            }
        }
        Matcher matcher = LETTER_PATTERN.matcher(answer);
        if (matcher.find()) {
            int index = Character.toUpperCase(matcher.group().charAt(0)) - 'A';
            if (index >= 0 && index < options.size()) {
                return index;
            }
        }
        return -1;
    }

    /**
     * 题干去重用的归一化：去掉空白与中英文标点，只留实义字符
     */
    public static String normalizeStem(String stem) {
        if (stem == null) {
            return "";
        }
        return stem.replaceAll("[\\s\\p{Punct}，。！？；：、“”‘’（）【】《》]", "");
    }
}
