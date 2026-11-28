package com.mlsoft.tgate.domain.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mlsoft.tgate.domain.agent.dto.AgentStatusRequest;
import com.mlsoft.tgate.domain.agent.dto.AgentStatusResponse;
import com.mlsoft.tgate.global.common.ApiResponse;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.io.IOException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 에이전트 상태 수신 API.
 * <p>
 * HMAC 서명은 "에이전트가 보낸 바이트 그대로"에 대해 검증해야 하므로 본문을 byte[] 로 받은 뒤
 * 직접 JSON 파싱·Bean Validation 을 수행한다. (DTO 로 바로 받으면 재직렬화 결과가 원문과 달라질 수 있음)
 */
@RestController
@RequestMapping("/api/v1/agent")
@RequiredArgsConstructor
public class AgentStatusController {

    public static final String X_TIMESTAMP = "X-Timestamp";
    public static final String X_SIGNATURE = "X-Signature";

    private final AgentStatusService agentStatusService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    @PostMapping(value = "/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<AgentStatusResponse> reportStatus(@RequestHeader(X_TIMESTAMP) String timestamp,
                                                         @RequestHeader(X_SIGNATURE) String signature,
                                                         @RequestBody byte[] rawBody) {
        AgentStatusRequest request = parseAndValidate(rawBody);
        return ApiResponse.ok(agentStatusService.report(request, rawBody, timestamp, signature));
    }

    private AgentStatusRequest parseAndValidate(byte[] rawBody) {
        AgentStatusRequest request;
        try {
            request = objectMapper.readValue(rawBody, AgentStatusRequest.class);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "요청 본문(JSON)을 읽을 수 없습니다.");
        }
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "요청 본문이 비어 있습니다.");
        }
        Set<ConstraintViolation<AgentStatusRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return request;
    }
}
