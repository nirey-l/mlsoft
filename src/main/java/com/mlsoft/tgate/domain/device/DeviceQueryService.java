package com.mlsoft.tgate.domain.device;

import com.mlsoft.tgate.domain.department.DepartmentRepository;
import com.mlsoft.tgate.domain.device.dto.DeviceDetailResponse;
import com.mlsoft.tgate.domain.device.dto.UnreportedDeviceResponse;
import com.mlsoft.tgate.global.common.PageResponse;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceQueryService {

    /**
     * 정렬은 서버에서 고정: 가장 오래 보고가 없는 단말부터.
     * (last_reported_at, id) 순서는 두 인덱스의 키 순서(+ InnoDB 보조 인덱스에 포함된 PK)와 같아 filesort 가 발생하지 않는다.
     */
    private static final Sort UNREPORTED_SORT = Sort.by("lastReportedAt").ascending().and(Sort.by("id").ascending());

    private final DeviceRepository deviceRepository;
    private final DepartmentRepository departmentRepository;
    private final Clock clock;

    public PageResponse<UnreportedDeviceResponse> findUnreported(String departmentId, int page, int size) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime cutoff = UnreportedPolicy.cutoff(now);
        PageRequest pageable = PageRequest.of(page, size, UNREPORTED_SORT);

        Page<Device> devices;
        if (departmentId == null || departmentId.isBlank()) {
            devices = deviceRepository.findByLastReportedAtBefore(cutoff, pageable);
        } else {
            if (!departmentRepository.existsById(departmentId)) {
                throw new BusinessException(ErrorCode.DEPARTMENT_NOT_FOUND);
            }
            devices = deviceRepository.findByDepartmentIdAndLastReportedAtBefore(departmentId, cutoff, pageable);
        }
        return PageResponse.from(devices.map(device -> UnreportedDeviceResponse.of(device, now)));
    }

    public DeviceDetailResponse findDetail(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DEVICE_NOT_FOUND));
        return DeviceDetailResponse.of(device, LocalDateTime.now(clock));
    }
}
