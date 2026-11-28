package com.mlsoft.tgate.domain.device;

import java.time.LocalDateTime;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 단위 테스트용 Device 생성기. (운영 코드에 테스트 전용 생성자를 두지 않기 위해 리플렉션으로 필드 설정)
 */
public final class DeviceFixture {

    private DeviceFixture() {
    }

    public static Device device(String deviceId, String mac, String secretKey, LocalDateTime lastReportedAt,
                                boolean blocked) {
        Device device = new Device();
        ReflectionTestUtils.setField(device, "id", 1L);
        ReflectionTestUtils.setField(device, "deviceId", deviceId);
        ReflectionTestUtils.setField(device, "departmentId", "DEPT-01");
        ReflectionTestUtils.setField(device, "secretKey", secretKey);
        ReflectionTestUtils.setField(device, "ip", "10.1.0.1");
        ReflectionTestUtils.setField(device, "mac", mac);
        ReflectionTestUtils.setField(device, "lastReportedAt", lastReportedAt);
        ReflectionTestUtils.setField(device, "clientReportedAt", lastReportedAt);
        ReflectionTestUtils.setField(device, "blocked", blocked);
        ReflectionTestUtils.setField(device, "createdAt", lastReportedAt);
        ReflectionTestUtils.setField(device, "updatedAt", lastReportedAt);
        return device;
    }
}
