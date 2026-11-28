package com.mlsoft.tgate.global.common;

/**
 * 모든 성공 응답의 공통 포맷.
 * { "success": true, "data": { ... } }
 */
public record ApiResponse<T>(boolean success, T data) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data);
    }

    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(true, null);
    }
}
