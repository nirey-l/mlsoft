package com.mlsoft.tgate.flow;

import static com.mlsoft.tgate.support.AuthTestSupport.ADMIN_PASSWORD;
import static com.mlsoft.tgate.support.AuthTestSupport.VIEWER_PASSWORD;
import static com.mlsoft.tgate.support.AuthTestSupport.bearer;
import static com.mlsoft.tgate.support.AuthTestSupport.login;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mlsoft.tgate.domain.agent.AgentSignatureVerifier;
import com.mlsoft.tgate.domain.device.Device;
import com.mlsoft.tgate.domain.device.DeviceRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * 3개 핵심 API 를 잇는 시나리오 통합 테스트:
 * 미보고 단말 발견(VIEWER) → 에이전트 정상 보고로 미보고 해제 → ADMIN 차단 → 다음 보고 응답으로 차단 전달 → 감사 로그 확인
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeviceLifecycleFlowTest {

    private static final String DEVICE_ID = "PC-008001"; // DEPT-09
    private static final String DEPARTMENT_ID = "DEPT-09";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DeviceRepository deviceRepository;

    @Autowired
    AgentSignatureVerifier signatureVerifier;

    @Test
    @DisplayName("미보고 → 보고 → 차단 → 보고 응답 blocked=true → 감사 로그")
    void unreported_report_block_flow() throws Exception {
        String viewer = login(mockMvc, "viewer", VIEWER_PASSWORD);
        String admin = login(mockMvc, "admin", ADMIN_PASSWORD);
        jdbcTemplate.update("UPDATE devices SET last_reported_at = ? WHERE device_id = ?",
                LocalDateTime.now().minusMinutes(10), DEVICE_ID);

        // 1. VIEWER: 10분째 보고 없는 단말이 미보고 목록에 보인다
        unreported(viewer)
                .andExpect(jsonPath("$.data.content[*].deviceId", hasItem(DEVICE_ID)));

        // 2. 에이전트: 정상 서명 보고 → 미보고 목록에서 빠진다
        report().andExpect(status().isOk()).andExpect(jsonPath("$.data.blocked").value(false));
        unreported(viewer)
                .andExpect(jsonPath("$.data.content[*].deviceId", not(hasItem(DEVICE_ID))));

        // 3. VIEWER 는 차단 불가, ADMIN 은 차단 가능
        block(viewer).andExpect(status().isForbidden());
        block(admin).andExpect(status().isOk()).andExpect(jsonPath("$.data.blocked").value(true));

        // 4. 에이전트의 다음 보고 응답으로 차단 상태가 전달된다 (단말 측 격리 트리거)
        report().andExpect(status().isOk()).andExpect(jsonPath("$.data.blocked").value(true));

        // 5. 단말 상세·감사 로그 확인 (VIEWER)
        mockMvc.perform(get("/api/v1/devices/{id}", DEVICE_ID).header(HttpHeaders.AUTHORIZATION, bearer(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.blocked").value(true))
                .andExpect(jsonPath("$.data.unreported").value(false));
        mockMvc.perform(get("/api/v1/audit-logs").param("deviceId", DEVICE_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].action").value("BLOCK"))
                .andExpect(jsonPath("$.data.content[0].actorUsername").value("admin"))
                .andExpect(jsonPath("$.data.content[0].actorRole").value("ADMIN"));
    }

    private ResultActions unreported(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/devices/unreported")
                        .param("departmentId", DEPARTMENT_ID).param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());
    }

    private ResultActions block(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/devices/{id}/block", DEVICE_ID)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"백신 미실행 단말 격리\"}"));
    }

    private ResultActions report() throws Exception {
        Device device = deviceRepository.findByDeviceId(DEVICE_ID).orElseThrow();
        String body = """
                {"deviceId":"%s","ip":"10.9.0.1","mac":"%s","os":"Windows 11 24H2","agentVersion":"6.0.3",\
                "antivirus":{"running":false,"updatedAt":"2026-11-20"},"reportedAt":"2026-11-28T12:00:00+09:00"}"""
                .formatted(DEVICE_ID, device.getMac());
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = signatureVerifier.sign(device.getSecretKey(), timestamp,
                body.getBytes(StandardCharsets.UTF_8));
        return mockMvc.perform(post("/api/v1/agent/status")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Timestamp", timestamp)
                .header("X-Signature", signature)
                .content(body.getBytes(StandardCharsets.UTF_8)));
    }
}
