package com.mlsoft.tgate.domain.agent;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * 에이전트 요청 HMAC-SHA256 서명 생성·검증.
 * <p>
 * 서명 대상 문자열: {@code X-Timestamp + "." + 요청 본문(raw bytes)}
 * 서명 값: {@code hex(HMAC-SHA256(key = 단말 secretKey(UTF-8), message))}
 * <p>
 * 타임스탬프를 서명 대상에 포함하므로 공격자가 X-Timestamp 만 최신 값으로 바꿔 재전송하면 서명이 깨진다.
 */
@Component
public class AgentSignatureVerifier {

    private static final String ALGORITHM = "HmacSHA256";

    public String sign(String secretKey, String timestamp, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '.');
            mac.update(body);
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 서명 생성 실패", e);
        }
    }

    /**
     * 상수 시간 비교(MessageDigest.isEqual)로 타이밍 공격을 방지한다.
     * hex 형식이 아닌 서명은 위조로 간주한다.
     */
    public boolean verify(String secretKey, String timestamp, byte[] body, String signature) {
        byte[] expected;
        byte[] actual;
        try {
            expected = HexFormat.of().parseHex(sign(secretKey, timestamp, body));
            actual = HexFormat.of().parseHex(signature.trim().toLowerCase());
        } catch (IllegalArgumentException e) {
            return false;
        }
        return MessageDigest.isEqual(expected, actual);
    }
}
