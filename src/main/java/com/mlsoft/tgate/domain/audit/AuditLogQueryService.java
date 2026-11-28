package com.mlsoft.tgate.domain.audit;

import com.mlsoft.tgate.domain.audit.dto.AuditLogResponse;
import com.mlsoft.tgate.domain.device.DeviceRepository;
import com.mlsoft.tgate.global.common.PageResponse;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditLogQueryService {

    /** 최신 기록부터 */
    private static final Sort LATEST_FIRST = Sort.by("createdAt").descending().and(Sort.by("id").descending());

    private final AuditLogRepository auditLogRepository;
    private final DeviceRepository deviceRepository;

    public PageResponse<AuditLogResponse> find(String deviceId, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, LATEST_FIRST);
        Page<AuditLog> logs;
        if (deviceId == null || deviceId.isBlank()) {
            logs = auditLogRepository.findAll(pageable);
        } else {
            if (deviceRepository.findByDeviceId(deviceId).isEmpty()) {
                throw new BusinessException(ErrorCode.DEVICE_NOT_FOUND);
            }
            logs = auditLogRepository.findByDeviceId(deviceId, pageable);
        }
        return PageResponse.from(logs.map(AuditLogResponse::from));
    }
}
