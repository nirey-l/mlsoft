package com.mlsoft.tgate.domain.device;

import static com.mlsoft.tgate.support.AuthTestSupport.ADMIN_PASSWORD;
import static com.mlsoft.tgate.support.AuthTestSupport.VIEWER_PASSWORD;
import static com.mlsoft.tgate.support.AuthTestSupport.bearer;
import static com.mlsoft.tgate.support.AuthTestSupport.login;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mlsoft.tgate.domain.audit.AuditAction;
import com.mlsoft.tgate.domain.audit.AuditLog;
import com.mlsoft.tgate.domain.audit.AuditLogRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * 단말 차단·해제 + 감사 로그 + 역할 인가 흐름 검증.
 * 각 테스트는 @Transactional 로 롤백되어 단말 상태·감사 로그가 다른 테스트에 남지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeviceBlockApiTest {

    private static final String DEVICE_ID = "PC-005001";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DeviceRepository deviceRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    String viewerToken;
    String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        viewerToken = login(mockMvc, "viewer", VIEWER_PASSWORD);
        adminToken = login(mockMvc, "admin", ADMIN_PASSWORD);
    }

    @Test
    void VIEWER_토큰으로_차단하면_403_A002이고_상태와_감사로그는_변하지_않는다() throws Exception {
        block(viewerToken, DEVICE_ID, "악성코드 의심")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));

        assertThat(device().isBlocked()).isFalse();
        assertThat(auditLogRepository.countByDeviceId(DEVICE_ID)).isZero();
    }

    @Test
    void ADMIN_토큰으로_차단하면_200이고_blocked_true와_감사로그_1건이_생성된다() throws Exception {
        block(adminToken, DEVICE_ID, "악성코드 의심")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deviceId").value(DEVICE_ID))
                .andExpect(jsonPath("$.data.blocked").value(true))
                .andExpect(jsonPath("$.data.auditLogId").isNumber());

        assertThat(device().isBlocked()).isTrue();
        List<AuditLog> logs = auditLogRepository.findByDeviceId(DEVICE_ID, Pageable.unpaged()).getContent();
        assertThat(logs).hasSize(1);
        AuditLog log = logs.get(0);
        assertThat(log.getAction()).isEqualTo(AuditAction.BLOCK);
        assertThat(log.getReason()).isEqualTo("악성코드 의심");
        assertThat(log.getActorUsername()).isEqualTo("admin");
        assertThat(log.getActorRole()).isEqualTo("ADMIN");
        assertThat(log.getCreatedAt()).isNotNull();
    }

    @Test
    void 이미_차단된_단말을_다시_차단하면_409_D002이고_감사로그는_추가되지_않는다() throws Exception {
        block(adminToken, DEVICE_ID, "1차 차단").andExpect(status().isOk());

        block(adminToken, DEVICE_ID, "중복 차단")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("D002"));
        assertThat(auditLogRepository.countByDeviceId(DEVICE_ID)).isEqualTo(1);
    }

    @Test
    void 차단되지_않은_단말을_해제하면_409_D003() throws Exception {
        unblock(adminToken, DEVICE_ID, "해제 요청")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("D003"));
    }

    @Test
    void 차단_후_해제하면_blocked_false이고_감사로그가_BLOCK_UNBLOCK_순으로_2건_남는다() throws Exception {
        block(adminToken, DEVICE_ID, "악성코드 의심").andExpect(status().isOk());
        unblock(adminToken, DEVICE_ID, "치료 완료")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.blocked").value(false));

        assertThat(device().isBlocked()).isFalse();
        // VIEWER 도 감사 로그 조회 가능 (최신순)
        mockMvc.perform(get("/api/v1/audit-logs").param("deviceId", DEVICE_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].action").value("UNBLOCK"))
                .andExpect(jsonPath("$.data.content[0].reason").value("치료 완료"))
                .andExpect(jsonPath("$.data.content[1].action").value("BLOCK"));
    }

    @Test
    void 사유가_비어있거나_본문이_없으면_400_C001이고_상태는_변하지_않는다() throws Exception {
        block(adminToken, DEVICE_ID, "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.errors[0].field").value("reason"));
        mockMvc.perform(post("/api/v1/devices/{id}/block", DEVICE_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        assertThat(device().isBlocked()).isFalse();
        assertThat(auditLogRepository.countByDeviceId(DEVICE_ID)).isZero();
    }

    @Test
    void 존재하지_않는_단말을_차단하면_404_D001() throws Exception {
        block(adminToken, "PC-999999", "악성코드 의심")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("D001"));
    }

    @Test
    void 토큰_없이_차단하면_401_A001() throws Exception {
        mockMvc.perform(post("/api/v1/devices/{id}/block", DEVICE_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"test\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    void VIEWER는_단말_상세를_조회할_수_있고_없는_단말은_404() throws Exception {
        mockMvc.perform(get("/api/v1/devices/{id}", DEVICE_ID).header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deviceId").value(DEVICE_ID))
                .andExpect(jsonPath("$.data.blocked").value(false))
                .andExpect(jsonPath("$.data.secretKey").doesNotExist());
        mockMvc.perform(get("/api/v1/devices/{id}", "PC-999999").header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("D001"));
        mockMvc.perform(get("/api/v1/audit-logs").param("deviceId", "PC-999999")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isNotFound());
    }

    private ResultActions block(String token, String deviceId, String reason) throws Exception {
        return changeState("block", token, deviceId, reason);
    }

    private ResultActions unblock(String token, String deviceId, String reason) throws Exception {
        return changeState("unblock", token, deviceId, reason);
    }

    private ResultActions changeState(String action, String token, String deviceId, String reason) throws Exception {
        return mockMvc.perform(post("/api/v1/devices/{id}/" + action, deviceId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"%s\"}".formatted(reason)));
    }

    private Device device() {
        return deviceRepository.findByDeviceId(DEVICE_ID).orElseThrow();
    }
}
