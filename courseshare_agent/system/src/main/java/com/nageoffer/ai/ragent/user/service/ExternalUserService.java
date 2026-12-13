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

package com.nageoffer.ai.ragent.user.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.user.dao.entity.UserDO;
import com.nageoffer.ai.ragent.user.dao.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import com.nageoffer.ai.ragent.framework.context.UserContext;

import java.util.Date;

/**
 * 外部用户映射：把业务系统的用户标识（课享的 openid）按需映射成本系统账号
 * <p>
 * 为什么不打通登录：两个系统各有一套认证（JWT / Sa-Token），强行统一要么改课享的登录，
 * 要么让用户注册两次。这里只在**首次调用时就地建号**，账号名带 {@code cs:} 前缀区分来源，
 * 并把密码写成不可用值——这类账号只能由业务系统代理调用，不许直接登录。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalUserService {


    private static final String DEFAULT_ROLE = "user";

    /**
     * 占位密码：任何密码校验都不会通过，保证外部账号无法走账号密码登录
     */
    private static final String UNUSABLE_PASSWORD = "$external-sso$no-password$";

    private final UserMapper userMapper;

    /**
     * 按外部标识取一个可用账号，不存在就建
     *
     * @param externalId  业务系统用户标识（openid）
     * @param displayName 展示名，可为空
     */
    public LoginUser ensureUser(String externalId, String displayName) {
        if (StrUtil.isBlank(externalId)) {
            throw new ClientException("缺少外部用户标识");
        }
        String username = UserContext.COURSE_SHARE_PREFIX + externalId.trim();
        UserDO existing = findByUsername(username);
        if (existing == null) {
            existing = create(username, displayName);
        }
        return LoginUser.builder()
                .userId(existing.getId())
                .username(existing.getUsername())
                .role(existing.getRole())
                .avatar(existing.getAvatar())
                .build();
    }

    private UserDO findByUsername(String username) {
        return userMapper.selectOne(Wrappers.lambdaQuery(UserDO.class)
                .eq(UserDO::getUsername, username)
                .last("limit 1"));
    }

    private UserDO create(String username, String displayName) {
        UserDO user = UserDO.builder()
                .username(username)
                .password(UNUSABLE_PASSWORD)
                .role(DEFAULT_ROLE)
                .avatar("")
                .createTime(new Date())
                .updateTime(new Date())
                .deleted(0)
                .build();
        try {
            userMapper.insert(user);
            log.info("外部用户首次接入，已建号: username={}", username);
            return user;
        } catch (DuplicateKeyException e) {
            // 同一用户并发首问会撞唯一索引，回查即可，不必报错
            UserDO concurrent = findByUsername(username);
            if (concurrent == null) {
                throw new ClientException("外部用户建号失败，请重试");
            }
            return concurrent;
        }
    }
}
