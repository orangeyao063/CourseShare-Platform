package com.courseshare.backend.repository;

import com.courseshare.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, String> {

    /** 账号密码登录：按唯一账号查用户（未设置 username 的用户不会被命中）。 */
    java.util.Optional<User> findByUsername(String username);

    /**
     * 统一授权登录：以 henau_openid 为稳定主键查用户（对应 HENAU_OAUTH.md 第 5 节）。
     * 注意：绝不能用 student_id / user_number 查，它可能变化。
     */
    java.util.Optional<User> findByHenauOpenid(String henauOpenid);
}
