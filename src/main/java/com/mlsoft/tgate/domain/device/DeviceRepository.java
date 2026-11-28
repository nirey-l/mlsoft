package com.mlsoft.tgate.domain.device;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceRepository extends JpaRepository<Device, Long> {

    Optional<Device> findByDeviceId(String deviceId);

    /**
     * 전체 미보고 단말: WHERE last_reported_at &lt; :cutoff → idx_devices_last_reported range 스캔
     */
    Page<Device> findByLastReportedAtBefore(LocalDateTime cutoff, Pageable pageable);

    /**
     * 부서별 미보고 단말: WHERE department_id = :departmentId AND last_reported_at &lt; :cutoff
     * → idx_devices_dept_last_reported (department_id, last_reported_at) range 스캔
     */
    Page<Device> findByDepartmentIdAndLastReportedAtBefore(String departmentId, LocalDateTime cutoff,
                                                           Pageable pageable);
}
