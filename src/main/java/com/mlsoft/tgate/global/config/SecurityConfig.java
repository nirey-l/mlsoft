package com.mlsoft.tgate.global.config;

import com.mlsoft.tgate.global.security.JwtTokenProvider;
import com.mlsoft.tgate.global.security.SecurityErrorResponder;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Stateless JWT 인증 + 역할 기반 인가.
 * <pre>
 * POST /api/v1/auth/login                 공개
 * POST /api/v1/agent/**                   공개 (Spring Security 대신 HMAC 서명으로 단말 인증)
 * GET  /api/v1/devices/**, /audit-logs/** ROLE_VIEWER, ROLE_ADMIN
 * POST /api/v1/devices/{id}/block|unblock ROLE_ADMIN
 * 그 외                                    인증 필요 (기본 차단)
 * </pre>
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final SecurityErrorResponder securityErrorResponder;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // 쿠키를 쓰지 않는 Bearer 토큰 API
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/agent/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/devices/*/block", "/api/v1/devices/*/unblock")
                        .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/devices/**", "/api/v1/audit-logs/**")
                        .hasAnyRole("VIEWER", "ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(securityErrorResponder)
                        .accessDeniedHandler(securityErrorResponder))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(securityErrorResponder)
                        .accessDeniedHandler(securityErrorResponder));
        return http.build();
    }

    /** JWT role 클레임(ADMIN) → 권한 ROLE_ADMIN */
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(JwtTokenProvider.ROLE_CLAIM);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    /** 관리자 비밀번호 해시 (BCrypt) */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
