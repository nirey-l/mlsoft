package com.mlsoft.tgate.domain.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.mlsoft.tgate.domain.agent.dto.AgentStatusRequest;
import com.mlsoft.tgate.domain.agent.dto.AgentStatusResponse;
import com.mlsoft.tgate.domain.device.Device;
import com.mlsoft.tgate.domain.device.DeviceFixture;
import com.mlsoft.tgate.domain.device.DeviceRepository;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 에이전트 상태 보고 검증 단위 테스트 (고정 Clock + Mock Repository)
 */
class AgentStatusServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-11-28T03:00:00Z"); // 12:00 KST
    private static final String DEVICE_ID = "PC-000001";
    private static final String MAC = "02:00:00:00:00:01";
    private static final String SECRET = "device-secret-key";
    private static final byte[] BODY = "{\"deviceId\":\"PC-000001\"}".getBytes(StandardCharsets.UTF_8);
    private static final LocalDateTime PREVIOUS_REPORT = LocalDateTime.of(2026, 11, 28, 11, 50, 0);

    private final DeviceRepository deviceRepository = mock(DeviceRepository.class);
    private final AgentSignatureVerifier signatureVerifier = new AgentSignatureVerifier();
    private final Clock clock = Clock.fixed(NOW, SEOUL);
    private final AgentStatusService service = new AgentStatusService(deviceRepository, signatureVerifier, clock, 60);

    private Device device;

    @BeforeEach
    void setUp() {
        device = DeviceFixture.device(DEVICE_ID, MAC, SECRET, PREVIOUS_REPORT, false);
        given(deviceRepository.findByDeviceId(DEVICE_ID)).willReturn(Optional.of(device));
    }

    @Test
    @DisplayName("정상 요청: last_reported_at 은 단말 시각이 아닌 서버 수신 시각(고정 Clock)으로 갱신")
    void valid_report_updates_with_server_time() {
        // 단말 시각을 2020년으로 조작해 보내도
        AgentStatusRequest request = request(MAC, OffsetDateTime.parse("2020-01-01T09:00:00+09:00"));
        String timestamp = epoch(0);

        AgentStatusResponse response = service.report(request, BODY, timestamp, sign(SECRET, timestamp));

        LocalDateTime serverNow = LocalDateTime.ofInstant(NOW, SEOUL);
        assertThat(response.serverReceivedAt()).isEqualTo(serverNow);
        assertThat(device.getLastReportedAt()).isEqualTo(serverNow);
        assertThat(device.getClientReportedAt()).isEqualTo(LocalDateTime.of(2020, 1, 1, 9, 0, 0));
        assertThat(device.getAgentVersion()).isEqualTo("6.1.0");
    }

    @Test
    @DisplayName("타임스탬프 ±60초 경계: 60초 전·후는 허용")
    void timestamp_within_60s_is_accepted() {
        for (long offset : new long[]{-60, 60}) {
            String timestamp = epoch(offset);
            service.report(request(MAC, OffsetDateTime.now(clock)), BODY, timestamp, sign(SECRET, timestamp));
        }
        assertThat(device.getLastReportedAt()).isEqualTo(LocalDateTime.ofInstant(NOW, SEOUL));
    }

    @Test
    @DisplayName("만료된 타임스탬프(61초 전/후)는 403 G002 이고 DB 조회 전에 차단된다")
    void expired_timestamp_is_rejected_before_db_lookup() {
        for (long offset : new long[]{-61, 61}) {
            String timestamp = epoch(offset);
            // 서명 자체는 올바르게 만들어도 (= 과거에 가로챈 정상 요청의 재전송 상황)
            assertThatThrownBy(() -> service.report(request(MAC, OffsetDateTime.now(clock)), BODY, timestamp,
                    sign(SECRET, timestamp)))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.TIMESTAMP_EXPIRED);
        }
        verify(deviceRepository, never()).findByDeviceId(anyString());
        assertThat(device.getLastReportedAt()).isEqualTo(PREVIOUS_REPORT);
    }

    @Test
    @DisplayName("위조 서명은 403 G001 이고 단말 상태가 갱신되지 않는다")
    void forged_signature_is_rejected_without_update() {
        String timestamp = epoch(0);

        assertThatThrownBy(() -> service.report(request(MAC, OffsetDateTime.now(clock)), BODY, timestamp,
                sign("attacker-guessed-key", timestamp)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_SIGNATURE);
        assertThat(device.getLastReportedAt()).isEqualTo(PREVIOUS_REPORT);
    }

    @Test
    @DisplayName("등록 MAC 과 다르면 서명이 맞아도 403 G003")
    void mac_mismatch_is_rejected() {
        String timestamp = epoch(0);

        assertThatThrownBy(() -> service.report(request("AA:BB:CC:DD:EE:FF", OffsetDateTime.now(clock)), BODY,
                timestamp, sign(SECRET, timestamp)))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.MAC_MISMATCH);
        assertThat(device.getLastReportedAt()).isEqualTo(PREVIOUS_REPORT);
    }

    @Test
    @DisplayName("미등록 단말은 404 D001")
    void unknown_device_is_rejected() {
        given(deviceRepository.findByDeviceId("PC-999999")).willReturn(Optional.empty());
        String timestamp = epoch(0);
        AgentStatusRequest request = new AgentStatusRequest("PC-999999", "10.1.0.1", MAC, "Windows 11 23H2",
                "6.1.0", new AgentStatusRequest.Antivirus(true, LocalDate.of(2026, 11, 25)), OffsetDateTime.now(clock));

        assertThatThrownBy(() -> service.report(request, BODY, timestamp, sign(SECRET, timestamp)))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.DEVICE_NOT_FOUND);
    }

    @Test
    @DisplayName("X-Timestamp 가 숫자가 아니면 400 C001")
    void malformed_timestamp_is_bad_request() {
        assertThatThrownBy(() -> service.report(request(MAC, OffsetDateTime.now(clock)), BODY, "2026-11-28", "x"))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("차단된 단말도 보고는 갱신하고 응답으로 blocked=true 를 알린다")
    void blocked_device_gets_blocked_flag() {
        Device blocked = DeviceFixture.device(DEVICE_ID, MAC, SECRET, PREVIOUS_REPORT, true);
        given(deviceRepository.findByDeviceId(DEVICE_ID)).willReturn(Optional.of(blocked));
        String timestamp = epoch(0);

        AgentStatusResponse response = service.report(request(MAC, OffsetDateTime.now(clock)), BODY, timestamp,
                sign(SECRET, timestamp));

        assertThat(response.blocked()).isTrue();
        assertThat(blocked.getLastReportedAt()).isEqualTo(LocalDateTime.ofInstant(NOW, SEOUL));
    }

    private AgentStatusRequest request(String mac, OffsetDateTime reportedAt) {
        return new AgentStatusRequest(DEVICE_ID, "10.1.0.1", mac, "Windows 11 23H2", "6.1.0",
                new AgentStatusRequest.Antivirus(true, LocalDate.of(2026, 11, 25)), reportedAt);
    }

    private String sign(String key, String timestamp) {
        return signatureVerifier.sign(key, timestamp, BODY);
    }

    private static String epoch(long offsetSeconds) {
        return String.valueOf(NOW.getEpochSecond() + offsetSeconds);
    }
}
