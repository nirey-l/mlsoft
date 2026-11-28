package com.mlsoft.tgate.domain.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * HMAC-SHA256 서명 생성·검증 단위 테스트
 */
class AgentSignatureVerifierTest {

    private static final String KEY = "test-secret-key";
    private static final String TIMESTAMP = "1764295200";
    private static final byte[] BODY = "{\"deviceId\":\"PC-000001\"}".getBytes(StandardCharsets.UTF_8);

    /**
     * 표준 구현과의 호환성 확인용 기대값. 아래 두 명령의 결과와 같다.
     * python: hmac.new(b'test-secret-key', b'1764295200.{"deviceId":"PC-000001"}', hashlib.sha256).hexdigest()
     * shell : printf '%s.%s' 1764295200 '{"deviceId":"PC-000001"}' | openssl dgst -sha256 -hmac test-secret-key
     */
    private static final String EXPECTED = "faf8f9a828882d37330760f6e751217c38fc706df97650281809bf815a745a9e";

    private final AgentSignatureVerifier verifier = new AgentSignatureVerifier();

    @Test
    @DisplayName("서명은 hex(HMAC-SHA256(key, timestamp + '.' + body)) 이며 openssl/python 결과와 같다")
    void sign_matches_standard_hmac() {
        assertThat(verifier.sign(KEY, TIMESTAMP, BODY)).isEqualTo(EXPECTED);
    }

    @Test
    @DisplayName("올바른 서명은 통과 (대문자 hex 도 허용)")
    void valid_signature_passes() {
        assertThat(verifier.verify(KEY, TIMESTAMP, BODY, EXPECTED)).isTrue();
        assertThat(verifier.verify(KEY, TIMESTAMP, BODY, EXPECTED.toUpperCase())).isTrue();
    }

    @Test
    @DisplayName("다른 키로 만든 위조 서명은 거부")
    void forged_with_other_key_fails() {
        String forged = verifier.sign("attacker-guessed-key", TIMESTAMP, BODY);
        assertThat(verifier.verify(KEY, TIMESTAMP, BODY, forged)).isFalse();
    }

    @Test
    @DisplayName("서명 후 본문을 1바이트라도 바꾸면 거부")
    void tampered_body_fails() {
        byte[] tampered = "{\"deviceId\":\"PC-000002\"}".getBytes(StandardCharsets.UTF_8);
        assertThat(verifier.verify(KEY, TIMESTAMP, tampered, EXPECTED)).isFalse();
    }

    @Test
    @DisplayName("타임스탬프만 최신으로 바꿔 재전송하면 거부 (타임스탬프도 서명 대상)")
    void replay_with_new_timestamp_fails() {
        assertThat(verifier.verify(KEY, "1764295260", BODY, EXPECTED)).isFalse();
    }

    @Test
    @DisplayName("hex 가 아니거나 길이가 다른 서명은 예외 없이 거부")
    void malformed_signature_fails() {
        assertThat(verifier.verify(KEY, TIMESTAMP, BODY, "not-hex!!")).isFalse();
        assertThat(verifier.verify(KEY, TIMESTAMP, BODY, "abcd")).isFalse();
        assertThat(verifier.verify(KEY, TIMESTAMP, BODY, "")).isFalse();
    }
}
