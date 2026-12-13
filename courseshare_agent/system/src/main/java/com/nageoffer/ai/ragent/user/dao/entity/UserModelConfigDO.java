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

package com.nageoffer.ai.ragent.user.dao.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 用户自带模型凭证
 * <p>
 * 一个用户一条：用自己的 Key 调自己的模型，平台不承担 token 成本。
 * {@code apiKeyCipher} 只存 AES-GCM 密文，任何对外结构都不得携带明文。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_user_model_config")
public class UserModelConfigDO {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    private String userId;

    /**
     * bailian / deepseek / ollama / custom
     */
    private String provider;

    /**
     * OpenAI 兼容端点根地址，如 https://dashscope.aliyuncs.com/compatible-mode/v1
     */
    private String baseUrl;

    private String model;

    private String apiKeyCipher;

    private Integer enabled;

    private Date verifyTime;

    /**
     * 最近一次连通测试摘要，只存结果描述，不含 Key
     */
    private String verifyMsg;

    private Date createTime;

    private Date updateTime;

    @TableLogic
    private Integer deleted;
}
