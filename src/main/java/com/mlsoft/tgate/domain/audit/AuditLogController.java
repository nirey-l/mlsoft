package com.mlsoft.tgate.domain.audit;

import com.mlsoft.tgate.domain.audit.dto.AuditLogResponse;
import com.mlsoft.tgate.global.common.ApiResponse;
import com.mlsoft.tgate.global.common.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 감사 로그 조회 (VIEWER, ADMIN). Append-Only 이므로 조회 API 만 제공한다.
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditLogQueryService auditLogQueryService;

    @GetMapping
    public ApiResponse<PageResponse<AuditLogResponse>> find(
            @RequestParam(required = false) String deviceId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(auditLogQueryService.find(deviceId, page, size));
    }
}
