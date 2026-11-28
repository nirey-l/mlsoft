package com.mlsoft.tgate.domain.device;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 미보고 단말 조회 API 검증 (H2, 시드: 부서당 미보고 50대 / 전체 500대)
 * 데이터 조작이 있는 테스트는 @Transactional 로 롤백해 다른 테스트에 영향을 주지 않는다.
 * (인증·인가 자체는 AuthApiTest / DeviceBlockApiTest 에서 검증하고, 여기서는 VIEWER 로 조회 로직만 검증)
 */
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "VIEWER")
class UnreportedDeviceApiTest {

    private static final String URL = "/api/v1/devices/unreported";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 부서_필터_없이_조회하면_전체_미보고_단말을_오래된_순으로_페이지_반환한다() throws Exception {
        mockMvc.perform(get(URL).param("page", "0").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalElements").value(500))
                .andExpect(jsonPath("$.data.totalPages").value(25))
                .andExpect(jsonPath("$.data.content.length()").value(20))
                .andExpect(jsonPath("$.data.content[0].elapsedSeconds").value(greaterThan(300)))
                .andExpect(jsonPath("$.data.content[*].secretKey").doesNotExist());
    }

    @Test
    void 부서_필터를_주면_해당_부서의_미보고_단말만_반환한다() throws Exception {
        mockMvc.perform(get(URL).param("departmentId", "DEPT-03").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(50))
                .andExpect(jsonPath("$.data.content[*].departmentId", everyItem(is("DEPT-03"))));
    }

    @Test
    @Transactional
    void 경계값_4분59초_전은_정상_5분1초_전은_미보고_그리고_1일_전도_미보고로_조회된다() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        setLastReportedAt("PC-002001", now.minusMinutes(4).minusSeconds(59)); // DEPT-03, 정상
        setLastReportedAt("PC-002002", now.minusMinutes(5).minusSeconds(1));  // DEPT-03, 미보고
        setLastReportedAt("PC-002003", now.minusDays(1));                     // DEPT-03, 미보고 (15분 상한 없음)

        mockMvc.perform(get(URL).param("departmentId", "DEPT-03").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(52))
                .andExpect(jsonPath("$.data.content[0].deviceId").value("PC-002003")) // 가장 오래된 단말이 맨 앞
                .andExpect(jsonPath("$.data.content[*].deviceId", hasItem("PC-002002")))
                .andExpect(jsonPath("$.data.content[*].deviceId", not(hasItem("PC-002001"))));
    }

    @Test
    void 존재하지_않는_부서는_404_P001() throws Exception {
        mockMvc.perform(get(URL).param("departmentId", "DEPT-99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("P001"));
    }

    @Test
    void 페이지_파라미터_범위를_벗어나면_400_C001() throws Exception {
        mockMvc.perform(get(URL).param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
        mockMvc.perform(get(URL).param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(URL).param("page", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 페이지_파라미터_형식이_틀리면_400_C001() throws Exception {
        mockMvc.perform(get(URL).param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    private void setLastReportedAt(String deviceId, LocalDateTime at) {
        jdbcTemplate.update("UPDATE devices SET last_reported_at = ? WHERE device_id = ?", at, deviceId);
    }
}
