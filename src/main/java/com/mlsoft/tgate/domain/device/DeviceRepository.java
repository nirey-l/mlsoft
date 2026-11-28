package com.mlsoft.tgate.domain.device;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceRepository extends JpaRepository<Device, Long> {

    Optional<Device> findByDeviceId(String deviceId);

    /**
     * 차단·해제용 조회: SELECT ... FOR UPDATE 로 행 잠금.
     * 동시에 두 관리자가 같은 단말을 차단해도 한 건만 성공(나머지 409)하고 감사 로그가 중복되지 않는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Device d WHERE d.deviceId = :deviceId")
    Optional<Device> findForUpdateByDeviceId(@Param("deviceId") String deviceId);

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
