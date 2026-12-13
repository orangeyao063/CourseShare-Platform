package com.courseshare.backend.oauth;

import com.courseshare.backend.config.HenauOAuthProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * HENAU 统一授权的协议层：服务地址、接口路径、scope、UA 分流规则集中在这里。
 * 对应 HENAU_OAUTH.md 第 1 节（模式）与第 3 节（第三方接口规范）。
 *
 * 注意：该系统不是标准 OAuth 2.0 / OIDC，不要用标准 OAuth 客户端库替换本类。
 */
@Component
public class HenauOAuthProvider {

    public static final String MODE_APP_INTERNAL = "APP_INTERNAL";
    public static final String MODE_WEB_QR = "WEB_QR";
    public static final String MODE_AUTO = "auto";

    public static final String SCOPE_APP_INTERNAL = "henauapi_userinfo";
    public static final String SCOPE_WEB_QR = "henauapi_login";

    /** 获取授权码：微信 / 应用内。 */
    private static final String PATH_AUTHORIZE_APP = "/oauth2_connect/authorize";
    /** 获取授权码：普通网页（可 iframe）。 */
    private static final String PATH_AUTHORIZE_WEB = "/oauth2_qr_connect/login";
    /** 用 code 换 access_token。 */
    private static final String PATH_ACCESS_TOKEN = "/oauth2_server/access_token";
    /** 拉取用户信息。 */
    private static final String PATH_USERINFO = "/oauth2_server/userinfo";
    /** 校验 access_token（可选）。 */
    private static final String PATH_AUTH_CHECK = "/oauth2_server/auth";

    private final HenauOAuthProperties props;

    public HenauOAuthProvider(HenauOAuthProperties props) {
        this.props = props;
    }

    /**
     * 按 UA 分流：含 MicroMessenger 走 APP_INTERNAL，其余走 WEB_QR。
     * requested 为具体模式时以其为准（便于联调），否则按 UA 判定。
     */
    public String resolveMode(String requested, String userAgent) {
        if (MODE_APP_INTERNAL.equalsIgnoreCase(requested)) {
            return MODE_APP_INTERNAL;
        }
        if (MODE_WEB_QR.equalsIgnoreCase(requested)) {
            return MODE_WEB_QR;
        }
        String ua = userAgent == null ? "" : userAgent;
        return ua.toLowerCase().contains("micromessenger") ? MODE_APP_INTERNAL : MODE_WEB_QR;
    }

    public String scopeOf(String mode) {
        return MODE_APP_INTERNAL.equals(mode) ? SCOPE_APP_INTERNAL : SCOPE_WEB_QR;
    }

    /** 授权码入口 URL（含 appid / redirect_uri / response_type / scope / state）。 */
    public String authorizeUrl(String mode, String state) {
        String path = MODE_APP_INTERNAL.equals(mode) ? PATH_AUTHORIZE_APP : PATH_AUTHORIZE_WEB;
        String url = UriComponentsBuilder.fromHttpUrl(props.getBaseUrl() + path)
                .queryParam("appid", props.getAppId())
                .queryParam("redirect_uri", props.getRedirectUri())
                .queryParam("response_type", "code")
                .queryParam("scope", scopeOf(mode))
                .queryParam("state", state)
                .encode()
                .toUriString();
        // 文档 3.1 备注：可携带 #henau_redirect 片段
        if (props.isAppendHenauFragment()) {
            url = url + "#henau_redirect";
        }
        return url;
    }

    public String accessTokenUrl(String code) {
        return UriComponentsBuilder.fromHttpUrl(props.getBaseUrl() + PATH_ACCESS_TOKEN)
                .queryParam("appid", props.getAppId())
                .queryParam("secret", props.getAppSecret())
                .queryParam("code", code)
                .queryParam("grant_type", "authorization_code")
                .encode()
                .toUriString();
    }

    public String userinfoUrl(String accessToken, String henauOpenid) {
        return UriComponentsBuilder.fromHttpUrl(props.getBaseUrl() + PATH_USERINFO)
                .queryParam("access_token", accessToken)
                .queryParam("henau_openid", henauOpenid)
                .encode()
                .toUriString();
    }

    public String authCheckUrl(String accessToken, String henauOpenid) {
        return UriComponentsBuilder.fromHttpUrl(props.getBaseUrl() + PATH_AUTH_CHECK)
                .queryParam("access_token", accessToken)
                .queryParam("henau_openid", henauOpenid)
                .encode()
                .toUriString();
    }
}
