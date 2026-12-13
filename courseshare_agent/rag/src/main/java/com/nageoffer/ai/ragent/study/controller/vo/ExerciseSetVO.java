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

package com.nageoffer.ai.ragent.study.controller.vo;

import lombok.Builder;
import lombok.Data;

import java.util.Date;

/**
 * 套卷列表项
 */
@Data
@Builder
public class ExerciseSetVO {

    private String id;

    private String title;

    private Integer questionCount;

    /**
     * 题型概览，如「单选 6 / 多选 2 / 判断 2」，列表页不点开也能看出这套题的构成
     */
    private String typeSummary;

    private String model;

    private Date createTime;
}
