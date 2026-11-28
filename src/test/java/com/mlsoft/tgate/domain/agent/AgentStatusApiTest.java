package com.mlsoft.tgate.domain.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mlsoft.tgate.domain.device.Device;
import com.mlsoft.tgate.domain.device.DeviceRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 에이전트 상태 수신 API 흐름 검증 (H2, 시드 단말 PC-000002 사용)
 */
@SpringBootTest
@AutoConfigureMockMvc
class AgentStatusApiTest {

    private static final String URL = "/api/v1/agent/status";
    private static final String DEVICE_ID = "PC-000002";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DeviceRepository deviceRepository;

    @Autowired
    AgentSignatureVerifier signatureVerifier;

    Device device;

    @BeforeEach
    void setUp() {
        device = deviceRepository.findByDeviceId(DEVICE_ID).orElseThrow();
    }

    @Test
    void 정상_서명_요청은_200이고_last_reported_at은_단말시각이_아닌_서버_수신시각으로_갱신된다() throws Exception {
        // 단말 로컬 시각을 과거(2020년)로 조작해서 보내도
        String body = body(DEVICE_ID, device.getMac(), "2020-01-01T00:00:00+09:00");
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);

        send(body, now(), device.getSecretKey())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.deviceId").value(DEVICE_ID))
                .andExpect(jsonPath("$.data.blocked").value(false));

        Device updated = deviceRepository.findByDeviceId(DEVICE_ID).orElseThrow();
        assertThat(updated.getLastReportedAt()).isAfter(before);
        // 오프셋(+09:00) 시각을 서버 시간대로 변환해 참고용 client_reported_at 에만 저장
        assertThat(updated.getClientReportedAt()).isEqualTo(OffsetDateTime.parse("2020-01-01T00:00:00+09:00")
                .atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime());
        assertThat(updated.getAgentVersion()).isEqualTo("6.1.0");
        assertThat(updated.getAvRunning()).isTrue();
    }

    @Test
    void MAC_표기가_소문자여도_등록_MAC과_같으면_허용한다() throws Exception {
        send(body(DEVICE_ID, device.getMac().toLowerCase(), "2026-11-26T10:15:30+09:00"), now(), device.getSecretKey())
                .andExpect(status().isOk());
    }

    @Test
    void 다른_키로_서명한_위조_요청은_403_G001() throws Exception {
        send(body(DEVICE_ID, device.getMac(), "2026-11-26T10:15:30+09:00"), now(), "attacker-guessed-key")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("G001"));
    }

    @Test
    void 서명_후_본문을_변조하면_403_G001() throws Exception {
        String timestamp = now();
        String original = body(DEVICE_ID, device.getMac(), "2026-11-26T10:15:30+09:00");
        String signature = signatureVerifier.sign(device.getSecretKey(), timestamp,
                original.getBytes(StandardCharsets.UTF_8));
        String tampered = original.replace("\"running\":true", "\"running\":false");

        mockMvc.perform(request(tampered).header("X-Timestamp", timestamp).header("X-Signature", signature))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("G001"));
    }

    @Test
    void 허용_오차_60초를_넘긴_타임스탬프는_403_G002() throws Exception {
        String expired = String.valueOf(Instant.now().minus(Duration.ofSeconds(120)).getEpochSecond());

        send(body(DEVICE_ID, device.getMac(), "2026-11-26T10:15:30+09:00"), expired, device.getSecretKey())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("G002"));
    }

    @Test
    void 등록_MAC과_다르면_서명이_맞아도_403_G003() throws Exception {
        send(body(DEVICE_ID, "AA:BB:CC:DD:EE:FF", "2026-11-26T10:15:30+09:00"), now(), device.getSecretKey())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("G003"));
    }

    @Test
    void 미등록_단말은_404_D001() throws Exception {
        send(body("PC-999999", device.getMac(), "2026-11-26T10:15:30+09:00"), now(), device.getSecretKey())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("D001"));
    }

    @Test
    void 서명_헤더가_없으면_400_C002() throws Exception {
        mockMvc.perform(request(body(DEVICE_ID, device.getMac(), "2026-11-26T10:15:30+09:00"))
                        .header("X-Timestamp", now()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
    }

    @Test
    void 필수_필드가_없거나_형식이_틀리면_400_C001() throws Exception {
        String invalid = """
                {"deviceId":"%s","ip":"10.1.0.2","mac":"not-a-mac","os":"Windows 11 23H2",
                 "agentVersion":"6.1.0","reportedAt":"2026-11-26T10:15:30+09:00"}
                """.formatted(DEVICE_ID);

        send(invalid, now(), device.getSecretKey())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.errors[0].field").value("antivirus"))
                .andExpect(jsonPath("$.errors[1].field").value("mac"));
    }

    private ResultActions send(String body, String timestamp, String secretKey) throws Exception {
        String signature = signatureVerifier.sign(secretKey, timestamp, body.getBytes(StandardCharsets.UTF_8));
        return mockMvc.perform(request(body).header("X-Timestamp", timestamp).header("X-Signature", signature));
    }

    private MockHttpServletRequestBuilder request(String body) {
        return post(URL).contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
    }

    private static String now() {
        return String.valueOf(Instant.now().getEpochSecond());
    }

    private static String body(String deviceId, String mac, String reportedAt) {
        return """
                {"deviceId":"%s","ip":"10.1.0.2","mac":"%s","os":"Windows 11 23H2","agentVersion":"6.1.0",\
                "antivirus":{"running":true,"updatedAt":"2026-11-25"},"reportedAt":"%s"}"""
                .formatted(deviceId, mac, reportedAt);
    }
}
