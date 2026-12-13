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

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.user.dao.entity.UserModelConfigDO;
import com.nageoffer.ai.ragent.user.dao.mapper.UserMapper;
import com.nageoffer.ai.ragent.user.dao.mapper.UserModelConfigMapper;
import com.nageoffer.ai.ragent.user.service.UserModelConfigService.VerifyResult;
import com.nageoffer.ai.ragent.user.service.UserModelConfigService.SaveRequest;
import com.nageoffer.ai.ragent.user.service.impl.UserModelConfigServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseShareModelKeyTest {

    @Test
    void usesConfiguredWorkspaceEndpointForKeyValidation() {
        var service = spy(new UserModelConfigServiceImpl(mock(UserModelConfigMapper.class), mock(UserMapper.class)));
        ReflectionTestUtils.setField(service, "bailianBaseUrl",
                "https://llm-test.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/");
        doReturn(new VerifyResult(false, "test stops after verification", 1)).when(service).verify(any());

        assertThrows(ClientException.class, () -> service.saveCourseShareKey("sk-test_only_123456789"));
        var request = ArgumentCaptor.forClass(SaveRequest.class);
        verify(service).verify(request.capture());
        assertEquals("https://llm-test.cn-beijing.maas.aliyuncs.com/compatible-mode/v1", request.getValue().baseUrl());

        ReflectionTestUtils.setField(service, "bailianBaseUrl", "https://dashscope.aliyuncs.com.example.org");
        assertThrows(ClientException.class, service::baseUrl);
    }

    @Test
    void savesCiphertextAndNeverUsesAPlatformCredentialForCourseShare() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "byok-test"),
                UserModelConfigDO.class);
        var mapper = mock(UserModelConfigMapper.class);
        var service = spy(new UserModelConfigServiceImpl(mapper, mock(UserMapper.class)));
        ReflectionTestUtils.setField(service, "secret", "test-only-encryption-secret");
        doReturn(new VerifyResult(true, "ok", 1)).when(service).verify(any());

        var first = LoginUser.builder().userId("first").username("cs:first").build();
        var second = LoginUser.builder().userId("second").username("cs:second").build();
        String key = "sk-ws.example_secret_123456789";

        assertNull(service.currentKey());
        assertThrows(ClientException.class, () -> UserContext.runAs(second, service::currentKey));
        assertTrue(UserContext.runAs(first, () -> service.saveCourseShareKey(key)).configured());

        var row = ArgumentCaptor.forClass(UserModelConfigDO.class);
        verify(mapper).insert(row.capture());
        assertEquals("first", row.getValue().getUserId());
        assertNotEquals(key, row.getValue().getApiKeyCipher());

        when(mapper.selectOne(any())).thenAnswer(invocation -> {
            com.baomidou.mybatisplus.core.conditions.Wrapper<?> query = invocation.getArgument(0);
            query.getSqlSegment();
            var params = ((com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?>) query).getParamNameValuePairs();
            return params.containsValue("first") ? row.getValue() : null;
        });
        assertEquals(key, UserContext.runAs(first, service::currentKey));
        assertNotEquals(key, UserContext.runAs(first, service::getCourseShareConfig).apiKeyMasked());
        assertThrows(ClientException.class, () -> UserContext.runAs(second, service::currentKey));
        assertNull(UserContext.get());
    }
}
