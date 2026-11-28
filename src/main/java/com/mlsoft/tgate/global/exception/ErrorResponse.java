package com.mlsoft.tgate.global.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 모든 에러 응답의 공통 포맷.
 * { "success": false, "status": 400, "code": "C001", "message": "...", "path": "...", "timestamp": "...", "errors": [...] }
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ErrorResponse(
        boolean success,
        int status,
        String code,
        String message,
        String path,
        LocalDateTime timestamp,
        List<FieldError> errors
) {

    public record FieldError(String field, String reason) {
    }

    public static ErrorResponse of(ErrorCode errorCode, String message, String path) {
        return of(errorCode, message, path, List.of());
    }

    public static ErrorResponse of(ErrorCode errorCode, String message, String path, List<FieldError> errors) {
        return new ErrorResponse(
                false,
                errorCode.getStatus().value(),
                errorCode.getCode(),
                message,
                path,
                LocalDateTime.now(),
                errors
        );
    }
}
