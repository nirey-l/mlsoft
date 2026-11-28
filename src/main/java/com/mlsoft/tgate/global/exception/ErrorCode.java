package com.mlsoft.tgate.global.exception;

import org.springframework.http.HttpStatus;

/**
 * API 에러 코드 정의.
 * <p>
 * 코드 형식: {도메인 접두어}{3자리 일련번호}. HTTP 상태는 응답의 status 필드가 이미 표현하므로
 * 코드에 상태 번호를 중복하지 않고, 같은 HTTP 상태 안의 원인을 구분하는 용도로만 쓴다.
 * 접두어: C=공통, A=인증/인가, G=에이전트, D=단말, P=부서
 */
public enum ErrorCode {

    // 400
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "C001", "요청 값이 올바르지 않습니다."),
    MISSING_HEADER(HttpStatus.BAD_REQUEST, "C002", "필수 헤더가 누락되었습니다."),

    // 401
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "A001", "인증이 필요합니다."),
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "A003", "아이디 또는 비밀번호가 올바르지 않습니다."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "A004", "유효하지 않거나 만료된 토큰입니다."),

    // 403
    FORBIDDEN(HttpStatus.FORBIDDEN, "A002", "접근 권한이 없습니다."),
    INVALID_SIGNATURE(HttpStatus.FORBIDDEN, "G001", "에이전트 요청 서명이 올바르지 않습니다."),
    TIMESTAMP_EXPIRED(HttpStatus.FORBIDDEN, "G002", "요청 타임스탬프가 허용 범위를 벗어났습니다."),
    MAC_MISMATCH(HttpStatus.FORBIDDEN, "G003", "등록된 MAC 주소와 일치하지 않습니다."),

    // 404
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "C003", "요청한 리소스를 찾을 수 없습니다."),
    DEVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "D001", "등록되지 않은 단말입니다."),
    DEPARTMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "P001", "존재하지 않는 부서입니다."),

    // 405
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "C004", "지원하지 않는 HTTP 메서드입니다."),

    // 409
    ALREADY_BLOCKED(HttpStatus.CONFLICT, "D002", "이미 차단된 단말입니다."),
    NOT_BLOCKED(HttpStatus.CONFLICT, "D003", "차단 상태가 아닌 단말입니다."),

    // 500
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "C005", "서버 내부 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    ErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
