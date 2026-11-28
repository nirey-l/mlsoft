package com.mlsoft.tgate.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 통합 테스트용: 실제 로그인 API 를 호출해 JWT 를 발급받는다. (테스트 계정 비밀번호는 src/test/resources/application.yml)
 */
public final class AuthTestSupport {

    public static final String VIEWER_PASSWORD = "test-viewer-pw";
    public static final String ADMIN_PASSWORD = "test-admin-pw";

    private AuthTestSupport() {
    }

    public static String login(MockMvc mockMvc, String username, String password) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andReturn().getResponse().getContentAsString();
        JsonNode json = new ObjectMapper().readTree(response);
        return json.path("data").path("accessToken").asText();
    }

    public static String bearer(String token) {
        return "Bearer " + token;
    }
}
