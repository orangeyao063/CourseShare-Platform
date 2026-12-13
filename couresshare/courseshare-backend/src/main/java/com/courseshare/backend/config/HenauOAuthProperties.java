package com.courseshare.backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 河南农业大学统一授权配置（对应 HENAU_OAUTH.md 第 7 节）。
 *
 * 设计约定：
 * - 协议细节（服务地址、接口路径、scope、响应字段）由 HenauOAuthProvider 集中定义，
 *   部署环境只配置凭据与回调地址，不散落协议细节。
 * - appId / appSecret 允许用环境变量覆盖：
 *     COURSESHARE_HENAU_APP_ID / COURSESHARE_HENAU_APP_SECRET
 */
@Data
@Component
@ConfigurationProperties(prefix = "courseshare.oauth")
public class HenauOAuthProperties {

    /** 总开关：置 false 时登录入口直接拒绝（前端可读 /api/auth/henau/status 判断）。 */
    private boolean enabled = true;

    /** 授权服务根地址，与 HENAU_OAUTH.md 第 0 节一致。 */
    private String baseUrl = "https://oauth.henau.edu.cn";

    /** 测试应用 AppID（生产改用环境变量覆盖）。 */
    private String appId = "";

    /** 测试应用 AppSecret（只允许服务端持有）。 */
    private String appSecret = "";

    /** 回调地址，必须与授权方登记的 redirect_uri 完全一致。 */
    private String redirectUri = "";

    /** state 有效期（秒），与 code 有效期一致，默认 300。 */
    private int codeMaxAgeSeconds = 300;

    /** 一次性登录票据（ticket）有效期（秒）。 */
    private int ticketMaxAgeSeconds = 120;

    /** 前端站点基础地址，例如 /h5/ 或 https://example.com/h5/ 。 */
    private String frontendBase = "/h5/";

    /** 前端登录落地页（uni-app hash 路由）。 */
    private String frontendLanding = "/pages/welcome/welcome";

    /** APP_INTERNAL 模式是否追加 #henau_redirect 片段（按文档为「可携带」，默认关闭）。 */
    private boolean appendHenauFragment = false;

    /** 是否调用可选的 3.4 校验接口（errcode == 0 判定，与其他接口规则不同）。 */
    private boolean verifyAccessToken = false;

    private int connectTimeoutMs = 5000;

    private int readTimeoutMs = 8000;

    /** 凭据是否齐全（缺失时登录入口给出明确提示，而不是拼出错误 URL）。 */
    public boolean configured() {
        return appId != null && !appId.isBlank()
                && appSecret != null && !appSecret.isBlank()
                && redirectUri != null && !redirectUri.isBlank();
    }
}
