package com.courseshare.backend.exception;

import com.courseshare.backend.dto.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 把业务异常统一包成 { code, message, data } 信封，方便前端按 code 判定：
 *   - 400 业务校验失败（如「账号已存在」「原密码错误」）
 *   - 403 权限不足
 * 这样前端 axios 层（无论 HTTP 状态）只要 code !== 0 就能拿到可读的 message。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ApiResponse<?> handleIllegalArgument(IllegalArgumentException ex) {
        return ApiResponse.fail(HttpStatus.BAD_REQUEST.value(), ex.getMessage());
    }

    /** 统一授权相关失败（state 校验、换 token、拉 userinfo 等），消息可直接展示。 */
    @ExceptionHandler(OAuthException.class)
    public ApiResponse<?> handleOAuth(OAuthException ex) {
        return ApiResponse.fail(HttpStatus.BAD_REQUEST.value(), ex.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ApiResponse<?> handleAccessDenied(AccessDeniedException ex) {
        return ApiResponse.fail(HttpStatus.FORBIDDEN.value(), "权限不足");
    }

    /**
     * 请求体解析失败（字段类型不匹配、枚举值不认识等）。
     * 不加这个会直接返回光秃秃的 HTTP 400，前端只能看到「请求失败：400」，无法定位。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResponse<?> handleInvalidBody(MethodArgumentNotValidException ex) {
        var error = ex.getBindingResult().getFieldError();
        String message = error == null ? "请求数据校验失败" : error.getField() + " " + error.getDefaultMessage();
        return ApiResponse.fail(HttpStatus.BAD_REQUEST.value(), message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResponse<?> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ApiResponse.fail(HttpStatus.BAD_REQUEST.value(), "请求数据格式不正确（字段类型或枚举取值不匹配）");
    }
}
