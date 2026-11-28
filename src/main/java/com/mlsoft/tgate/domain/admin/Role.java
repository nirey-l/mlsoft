package com.mlsoft.tgate.domain.admin;

/**
 * 관리 콘솔 사용자 역할.
 * VIEWER: 조회 전용 / ADMIN: 조회 + 단말 차단·해제
 */
public enum Role {
    VIEWER,
    ADMIN;

    /** Spring Security 권한 문자열 (ROLE_VIEWER, ROLE_ADMIN) */
    public String authority() {
        return "ROLE_" + name();
    }
}
