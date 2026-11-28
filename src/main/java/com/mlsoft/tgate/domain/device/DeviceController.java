package com.mlsoft.tgate.domain.device;

import com.mlsoft.tgate.domain.device.dto.DeviceBlockRequest;
import com.mlsoft.tgate.domain.device.dto.DeviceBlockResponse;
import com.mlsoft.tgate.domain.device.dto.DeviceDetailResponse;
import com.mlsoft.tgate.domain.device.dto.UnreportedDeviceResponse;
import com.mlsoft.tgate.global.common.ApiResponse;
import com.mlsoft.tgate.global.common.PageResponse;
import com.mlsoft.tgate.global.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 단말 조회(VIEWER, ADMIN) 및 차단·해제(ADMIN) API. 역할 검사는 SecurityConfig 에서 URL 단위로 수행한다.
 */
@RestController
@RequestMapping("/api/v1/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceQueryService deviceQueryService;
    private final DeviceBlockService deviceBlockService;

    /**
     * 5분 초과 미보고 단말 목록.
     *
     * @param departmentId 부서 필터 (선택, 예: DEPT-03)
     * @param page         0부터 시작
     * @param size         1~100
     */
    @GetMapping("/unreported")
    public ApiResponse<PageResponse<UnreportedDeviceResponse>> findUnreported(
            @RequestParam(required = false) String departmentId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(deviceQueryService.findUnreported(departmentId, page, size));
    }

    @GetMapping("/{deviceId}")
    public ApiResponse<DeviceDetailResponse> findDetail(@PathVariable String deviceId) {
        return ApiResponse.ok(deviceQueryService.findDetail(deviceId));
    }

    @PostMapping("/{deviceId}/block")
    public ApiResponse<DeviceBlockResponse> block(@PathVariable String deviceId,
                                                  @Valid @RequestBody DeviceBlockRequest request,
                                                  Authentication authentication) {
        return ApiResponse.ok(deviceBlockService.block(deviceId, request.reason(), Actor.from(authentication)));
    }

    @PostMapping("/{deviceId}/unblock")
    public ApiResponse<DeviceBlockResponse> unblock(@PathVariable String deviceId,
                                                    @Valid @RequestBody DeviceBlockRequest request,
                                                    Authentication authentication) {
        return ApiResponse.ok(deviceBlockService.unblock(deviceId, request.reason(), Actor.from(authentication)));
    }
}
