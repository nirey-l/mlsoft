#!/usr/bin/env bash
# 미보고 단말 조회 쿼리 실행계획(EXPLAIN) 확인 스크립트 (Docker MySQL)
# 사용법: ./scripts/perf/explain-unreported.sh [--refresh]
#   --refresh : 미보고 대상 500대(20대 중 1대)를 제외한 9,500대의 last_reported_at 을 현재 시각으로 갱신해
#               "에이전트가 30초마다 정상 보고 중인 운영 상태"를 재현한 뒤 측정한다.
#               (시드 후 5분이 지나면 10,000대 모두 미보고가 되므로 측정 전 상태를 맞추기 위함)
# 쿼리는 애플리케이션(Hibernate)이 실제로 실행하는 SQL 과 동일한 형태다.
set -euo pipefail

CONTAINER="${MYSQL_CONTAINER:-mlsoft-tgate-mysql}"
MYSQL=(docker exec -i "$CONTAINER" mysql --default-character-set=utf8mb4 -utgate -ptgate1234 mlsoft_tgate -t)

if [ "${1:-}" = "--refresh" ]; then
  "${MYSQL[@]}" 2>/dev/null <<'SQL'
UPDATE devices
   SET last_reported_at = NOW(6) - INTERVAL (id % 30) SECOND
 WHERE CAST(SUBSTRING(device_id, 4) AS UNSIGNED) % 20 <> 0;
SQL
fi

"${MYSQL[@]}" 2>/dev/null <<'SQL'
ANALYZE TABLE devices;

SELECT @@version AS mysql_version,
       (SELECT COUNT(*) FROM devices) AS total_devices,
       (SELECT COUNT(*) FROM devices WHERE last_reported_at < NOW(6) - INTERVAL 5 MINUTE) AS unreported_total,
       (SELECT COUNT(*) FROM devices WHERE department_id = 'DEPT-03'
                                     AND last_reported_at < NOW(6) - INTERVAL 5 MINUTE) AS unreported_dept03;

SET @cutoff = NOW(6) - INTERVAL 5 MINUTE;

SELECT '[1] 전체 미보고 목록 (ORDER BY last_reported_at, id LIMIT 20)' AS query;
EXPLAIN SELECT * FROM devices d
 WHERE d.last_reported_at < @cutoff
 ORDER BY d.last_reported_at, d.id LIMIT 20;

SELECT '[2] 전체 미보고 count (페이지 totalElements)' AS query;
EXPLAIN SELECT COUNT(d.id) FROM devices d
 WHERE d.last_reported_at < @cutoff;

SELECT '[3] 부서 필터 미보고 목록 (DEPT-03)' AS query;
EXPLAIN SELECT * FROM devices d
 WHERE d.department_id = 'DEPT-03' AND d.last_reported_at < @cutoff
 ORDER BY d.last_reported_at, d.id LIMIT 20;

SELECT '[4] 부서 필터 미보고 count (DEPT-03)' AS query;
EXPLAIN SELECT COUNT(d.id) FROM devices d
 WHERE d.department_id = 'DEPT-03' AND d.last_reported_at < @cutoff;

SELECT '[5] EXPLAIN ANALYZE: 전체 목록 실제 실행 시간' AS query;
EXPLAIN ANALYZE SELECT * FROM devices d
 WHERE d.last_reported_at < @cutoff
 ORDER BY d.last_reported_at, d.id LIMIT 20;

SELECT '[6] EXPLAIN ANALYZE: 부서 목록 실제 실행 시간' AS query;
EXPLAIN ANALYZE SELECT * FROM devices d
 WHERE d.department_id = 'DEPT-03' AND d.last_reported_at < @cutoff
 ORDER BY d.last_reported_at, d.id LIMIT 20;

SELECT '[비교 A] 인덱스를 쓰지 않을 때 (IGNORE INDEX) 전체 목록' AS query;
EXPLAIN SELECT * FROM devices d IGNORE INDEX (idx_devices_last_reported, idx_devices_dept_last_reported)
 WHERE d.last_reported_at < @cutoff
 ORDER BY d.last_reported_at, d.id LIMIT 20;

SELECT '[비교 B] 인덱스를 쓰지 않을 때 (IGNORE INDEX) 실제 실행 시간' AS query;
EXPLAIN ANALYZE SELECT * FROM devices d IGNORE INDEX (idx_devices_last_reported, idx_devices_dept_last_reported)
 WHERE d.last_reported_at < @cutoff
 ORDER BY d.last_reported_at, d.id LIMIT 20;
SQL
