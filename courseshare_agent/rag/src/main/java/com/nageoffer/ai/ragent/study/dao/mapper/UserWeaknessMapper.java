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

package com.nageoffer.ai.ragent.study.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nageoffer.ai.ragent.study.dao.entity.UserWeaknessDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

public interface UserWeaknessMapper extends BaseMapper<UserWeaknessDO> {

    @Insert("""
            INSERT INTO t_user_weakness (user_id, course_id, kp, attempts, corrects, mastery, last_time)
            VALUES (#{userId}, #{courseId}, #{kp}, 1, #{correct}, #{correct}, CURRENT_TIMESTAMP)
            ON CONFLICT (user_id, course_id, kp) DO UPDATE SET
                attempts = t_user_weakness.attempts + 1,
                corrects = t_user_weakness.corrects + EXCLUDED.corrects,
                mastery = (t_user_weakness.corrects + EXCLUDED.corrects)::double precision
                          / (t_user_weakness.attempts + 1),
                last_time = GREATEST(t_user_weakness.last_time, EXCLUDED.last_time)
            """)
    void recordAnswer(@Param("userId") String userId, @Param("courseId") String courseId,
                      @Param("kp") String kp, @Param("correct") int correct);
}
