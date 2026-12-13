package com.courseshare.backend.exception;

/**
 * 统一授权业务异常：消息可直接展示给用户。
 * 注意：构造消息时不得拼接 appSecret / access_token / code 原文。
 */
public class OAuthException extends RuntimeException {
    public OAuthException(String message) {
        super(message);
    }
}
