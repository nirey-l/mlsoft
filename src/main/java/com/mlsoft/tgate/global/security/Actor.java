package com.mlsoft.tgate.global.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/**
 * 감사 로그에 남길 행위자(누가). JWT 의 sub(username) 와 role 권한에서 추출한다.
 */
public record Actor(String username, String role) {

    private static final String ROLE_PREFIX = "ROLE_";

    public static Actor from(Authentication authentication) {
        String role = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("역할 정보가 없는 인증 주체입니다."));
        return new Actor(authentication.getName(), role);
    }
}
