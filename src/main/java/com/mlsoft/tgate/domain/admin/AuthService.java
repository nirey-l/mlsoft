package com.mlsoft.tgate.domain.admin;

import com.mlsoft.tgate.domain.admin.dto.LoginRequest;
import com.mlsoft.tgate.domain.admin.dto.TokenResponse;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import com.mlsoft.tgate.global.security.JwtTokenProvider;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class AuthService {

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    /** 존재하지 않는 계정도 BCrypt 비교를 한 번 수행해 응답 시간으로 계정 존재 여부가 드러나지 않게 한다. */
    private final String dummyHash;

    public AuthService(AdminUserRepository adminUserRepository, PasswordEncoder passwordEncoder,
                       JwtTokenProvider jwtTokenProvider) {
        this.adminUserRepository = adminUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        AdminUser user = adminUserRepository.findByUsername(request.username()).orElse(null);
        String hash = user != null ? user.getPassword() : dummyHash;
        boolean matched = passwordEncoder.matches(request.password(), hash);

        if (user == null || !matched) {
            // 아이디/비밀번호 중 무엇이 틀렸는지 구분하지 않는다 (계정 열거 방지)
            log.warn("[Auth] 로그인 실패: username={}", request.username());
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        String token = jwtTokenProvider.issue(user.getUsername(), user.getRole());
        return new TokenResponse(token, "Bearer", jwtTokenProvider.getExpirationSeconds(), user.getRole().name());
    }
}
