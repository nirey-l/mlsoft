package com.mlsoft.tgate.domain.device;

import com.mlsoft.tgate.domain.device.dto.UnreportedDeviceResponse;
import com.mlsoft.tgate.global.common.ApiResponse;
import com.mlsoft.tgate.global.common.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceQueryService deviceQueryService;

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
}
