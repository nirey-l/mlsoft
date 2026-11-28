# mlsoft-tgate

엔드포인트 보안(NAC/DMS) 관리 서버 백엔드 API입니다.
사내망 단말 10,000대의 에이전트가 30초마다 보내는 상태를 수집하고, 5분 넘게 보고가 없는 단말을 조회하며,
관리자 권한이 있는 사용자만 단말을 차단·해제하고 그 이력을 감사 로그로 남깁니다. (화면 없음, API 전용)

| 구분 | 내용 |
|---|---|
| 언어 / 프레임워크 | Java 17+ (17 바이트코드로 컴파일), Spring Boot 3.5.16 (Web, Security, Data JPA, JDBC, Validation) |
| 인증 | JWT(HS256) — Spring Security 공식 `oauth2-resource-server` 모듈, 외부 인증 서버 없음 |
| DB | MySQL 8.0 (Docker), 테스트는 H2 인메모리(MySQL 모드) |
| 빌드 | Gradle Wrapper 8.14.4 → 단일 실행 JAR `build/libs/app.jar` |

## 목차
1. [빌드 및 실행 방법 (오프라인 설치 포함)](#1-빌드-및-실행-방법-오프라인-설치-포함)
2. [API 명세](#2-api-명세)
3. [핵심 설계 결정과 이유](#3-핵심-설계-결정과-이유)
4. [알려진 한계와 못 한 부분의 계획](#4-알려진-한계와-못-한-부분의-계획)
5. [테스트 결과와 성능 근거 (측정 조건 포함)](#5-테스트-결과와-성능-근거-측정-조건-포함)
6. [추가되면 좋을 기능](#6-추가되면-좋을-기능)
7. [프로젝트 구조](#7-프로젝트-구조)

AI 도구 사용 내역은 [AI_USAGE.md](AI_USAGE.md)에 정리했습니다.

---

## 1. 빌드 및 실행 방법 (오프라인 설치 포함)

### 1.1 요구 사항
- JDK 17 이상 (개발·측정은 Temurin 21에서 수행, 산출물은 17 바이트코드)
- Docker (Docker Compose v2) — 또는 사내망에 이미 있는 MySQL 8.x
- 빌드 시에만 인터넷 필요 (Gradle 의존성 다운로드). **실행 시에는 인터넷이 전혀 필요 없습니다.**

### 1.2 로컬 개발 환경 실행
```bash
docker compose up -d          # mlsoft_tgate DB(utf8mb4) 기동, 헬스체크가 healthy 가 될 때까지 수 초
./gradlew bootRun             # 또는 ./gradlew bootJar && java -jar build/libs/app.jar
```
- 첫 기동 시 테이블(`schema.sql`)을 만들고 초기 데이터를 자동 적재합니다. (약 0.4초, 아래 1.6 참고)
- 테스트: `./gradlew clean test` (Docker 없이 H2로 독립 실행, 리포트 `build/reports/tests/test/index.html`)

### 1.3 폐쇄망(오프라인) 서버 배포·실행
**① 인터넷 연결 환경에서 준비**
```bash
./gradlew bootJar                                      # build/libs/app.jar (의존성 포함 단일 JAR, 약 60MB)
docker pull --platform linux/amd64 mysql:8.0           # 폐쇄망 서버 CPU 아키텍처에 맞춰 받기 (Apple Silicon 에서 준비할 때 특히 주의)
docker save -o mysql-8.0.tar mysql:8.0                 # MySQL 이미지 추출
```
**② 폐쇄망 서버로 반입:** `app.jar`, `docker-compose.yml`, `mysql-8.0.tar` (+ 서버에 JDK가 없으면 JDK 17+ 설치 파일)

**③ 폐쇄망 서버에서 실행**
```bash
docker load -i mysql-8.0.tar
docker compose up -d                                   # DB 기동 (healthy 확인: docker compose ps)
java -jar app.jar
```

**사내망의 기존 MySQL을 사용하는 경우** (Docker 불필요) — 환경변수로 접속 정보를 주입합니다.
```bash
DB_URL='jdbc:mysql://db.internal:3306/mlsoft_tgate?serverTimezone=Asia/Seoul&characterEncoding=UTF-8&rewriteBatchedStatements=true' \
DB_USERNAME=tgate_app \
DB_PASSWORD='********' \
JWT_SECRET='<32바이트 이상 난수>' \
java -jar app.jar
```
- DB(`mlsoft_tgate`, `utf8mb4`)와 계정만 미리 만들어 두면 테이블·인덱스는 애플리케이션이 `CREATE TABLE IF NOT EXISTS`로 생성합니다.

> **검증한 내용:** `app.jar`와 `docker-compose.yml`만 별도 폴더에 복사해 `java -jar app.jar`로 기동했고,
> 환경변수(`DB_URL`/`DB_USERNAME`/`DB_PASSWORD`/`SERVER_PORT`/`JWT_SECRET`/`SEED_ENABLED`) 오버라이드가 적용되는 것을 확인했습니다.
> `docker save` → `docker load` 도 수행해 이미지 반입 절차를 확인했습니다. (arm64 기준 tar 233MB)
> 코드에 외부 URL 호출은 없으며, JWT 검증도 대칭키로 처리해 JWK 조회 같은 네트워크 의존이 없습니다.

### 1.4 설정값 (환경변수)
| 환경변수 | 기본값 (로컬 재현용) | 설명 |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/mlsoft_tgate?...` | JDBC URL (`rewriteBatchedStatements=true`로 초기 적재 batch 최적화) |
| `DB_USERNAME` / `DB_PASSWORD` | `tgate` / `tgate1234` | docker-compose 개발 계정 |
| `JWT_SECRET` | 로컬 전용 문자열 | HS256 서명 키, **32바이트 미만이면 기동 실패** |
| `JWT_EXPIRATION_SECONDS` | `1800` | 토큰 유효 시간(초) |
| `SEED_ENABLED` | `true` | 빈 DB일 때 샘플 데이터 적재 여부 |
| `SEED_VIEWER_PASSWORD` / `SEED_ADMIN_PASSWORD` | `viewer1234` / `admin1234` | 초기 관리자 계정 비밀번호 |
| `SERVER_PORT` | `8080` | HTTP 포트 |
| `MYSQL_PORT` (compose) | `3306` | 호스트에 노출할 MySQL 포트 |

### 1.5 운영 배포 시 주의사항: fallback 기본값 제거 → 환경변수 미설정 시 기동 차단
`application.yml`의 `${환경변수:기본값}` 기본값은 **평가자가 `docker compose up -d` → `./gradlew bootRun` 만으로 즉시 실행·재현할 수 있도록**
넣은 로컬 개발용 값이며, `docker-compose.yml`의 개발용 계정과 일치합니다. 운영 환경에서 사용해서는 안 됩니다.

실제 운영 배포에서는 기본값을 제거해 **환경변수가 주입되지 않으면 애플리케이션이 기동되지 않도록(Fail-Fast)** 구성해야 합니다.
기본값이 남아 있으면 환경변수 누락 시 개발용 계정·비밀번호로 조용히 기동되어, 설정 실수가 운영 장애나 보안 사고로 이어질 수 있기 때문입니다.

```yaml
# 운영용 설정 예시 (기본값 없음)
spring:
  datasource:
    url: ${DB_URL}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
app:
  jwt:
    secret: ${JWT_SECRET}
```

- 기본값이 없는 `${DB_URL}` 이 해석되지 않으면 Spring 이 `Could not resolve placeholder 'DB_URL'` 오류로 기동을 중단합니다.
- 초기 관리자 비밀번호(`SEED_VIEWER_PASSWORD`, `SEED_ADMIN_PASSWORD`)도 같은 원칙으로 기본값을 제거하고, 운영에서는 샘플 단말 적재가 필요 없으므로 `SEED_ENABLED=false` 로 기동합니다.
- 관리자 JWT 서명 키(`JWT_SECRET`, 32바이트 이상)도 기본값을 제거해야 합니다. 기본값이 남아 있으면 소스를 본 누구나 ADMIN 토큰을 위조할 수 있습니다.
- 운영 비밀값(DB 비밀번호, JWT 서명 키 등)은 소스·JAR 에 포함하지 않고 서버 환경변수나 접근 제한된 외부 설정 파일
  (`--spring.config.additional-location=/etc/tgate/`)로만 주입합니다.
- `docker-compose.yml` 의 MySQL 계정·비밀번호(`tgate` / `tgate1234`, root `root1234`)도 개발용이므로 운영에서는 반드시 변경합니다.
- 잘못된 값이면 기동 단계에서 바로 실패하는 것을 확인했습니다: `JWT_SECRET=short` → `app.jwt.secret(JWT_SECRET) 은 최소 32바이트 이상이어야 합니다`, 잘못된 `DB_PASSWORD` → `Access denied` 후 종료(exit 1).

### 1.6 초기 데이터 (테이블이 비어 있을 때만 자동 적재)
| 데이터 | 내용 |
|---|---|
| 부서 | 10개 `DEPT-01` ~ `DEPT-10` |
| 단말 | 10,000대 `PC-000001` ~ `PC-010000` (부서당 1,000대), JDBC `batchUpdate`(1,000건 단위) |
| 미보고 단말 | 20대 중 1대 = **500대**(부서당 50대)의 `last_reported_at` 을 6~15분 전으로 설정 → 기동 즉시 미보고 조회 검증 가능 |
| 관리자 | `viewer` (ROLE_VIEWER) / `admin` (ROLE_ADMIN), BCrypt 저장 |
| 단말 비밀키 | 단말별 256bit 난수(SecureRandom) — DB에만 저장, 소스·로그에 남기지 않음 |

- 6~15분은 **시드 값일 뿐 조회 범위가 아닙니다.** 조회 조건은 `last_reported_at < now - 5분` 한 가지라 15분·1일 이상 보고가 없는 단말도 모두 조회됩니다.
- 실제 에이전트가 없으므로 기동 후 5분이 지나면 나머지 9,500대도 미보고가 됩니다. 운영 상태(9,500대 정상 보고 중)를 다시 만들려면
  `./scripts/perf/explain-unreported.sh --refresh` 를 실행하세요.

### 1.7 수동 검증용 스크립트
| 스크립트 | 용도 |
|---|---|
| `scripts/send-agent-status.sh [deviceId] [ok\|forged\|tampered\|expired\|mac]` | DB의 단말 키로 서명한 상태 보고 전송 (정상/위조 키/본문 변조/만료/MAC 불일치) |
| `scripts/perf/explain-unreported.sh [--refresh]` | 미보고 조회 쿼리 EXPLAIN / EXPLAIN ANALYZE |
| `scripts/perf/load_test.py --scenario agent\|unreported\|unreported-dept` | 부하 측정 (Python 3 표준 라이브러리만 사용) |

---

## 2. API 명세

### 2.1 공통 응답 형식
성공 — `ApiResponse<T>`
```json
{ "success": true, "data": { } }
```
실패 — `ErrorResponse` (컨트롤러 예외, Security 필터 401/403 모두 동일 포맷)
```json
{
  "success": false,
  "status": 400,
  "code": "C001",
  "message": "요청 값이 올바르지 않습니다.",
  "path": "/api/v1/devices/PC-000003/unblock",
  "timestamp": "2026-11-28T20:25:09.69006",
  "errors": [ { "field": "reason", "reason": "차단·해제 사유(reason)는 필수입니다." } ]
}
```
페이지 응답 — `PageResponse<T>`: `{ "content": [...], "page": 0, "size": 20, "totalElements": 500, "totalPages": 25, "last": false }`

### 2.2 API 목록과 권한
| Method | URL | 인증 | 권한 | 설명 |
|---|---|---|---|---|
| POST | `/api/v1/auth/login` | 없음 | 공개 | 관리자 로그인, JWT 발급 |
| POST | `/api/v1/agent/status` | HMAC 서명 | 등록 단말 | 에이전트 상태 보고 |
| GET | `/api/v1/devices/unreported` | Bearer JWT | VIEWER, ADMIN | 5분 초과 미보고 단말 목록 (페이징·부서 필터) |
| GET | `/api/v1/devices/{deviceId}` | Bearer JWT | VIEWER, ADMIN | 단말 상세 |
| POST | `/api/v1/devices/{deviceId}/block` | Bearer JWT | **ADMIN** | 단말 차단 (+ 감사 로그) |
| POST | `/api/v1/devices/{deviceId}/unblock` | Bearer JWT | **ADMIN** | 단말 차단 해제 (+ 감사 로그) |
| GET | `/api/v1/audit-logs` | Bearer JWT | VIEWER, ADMIN | 감사 로그 조회 (수정·삭제 API 없음) |

- 에이전트 API는 Spring Security 단에서는 열려 있지만, 애플리케이션에서 HMAC 서명·타임스탬프·등록 단말·MAC을 검증합니다. (에이전트에는 사용자 로그인 개념이 없어 단말별 비밀키로 인증)
- 그 외 모든 경로는 토큰이 없으면 401입니다. (기본 차단)

### 2.3 로그인 — `POST /api/v1/auth/login`
```json
// Request
{ "username": "admin", "password": "admin1234" }

// 200 OK
{ "success": true, "data": { "accessToken": "eyJhbGciOiJIUzI1NiJ9...", "tokenType": "Bearer", "expiresIn": 1800, "role": "ADMIN" } }
```
- 이후 요청 헤더: `Authorization: Bearer {accessToken}`
- 계정이 없거나 비밀번호가 틀리면 같은 `401 A003` (계정 존재 여부를 알려주지 않음)

### 2.4 에이전트 상태 수신 — `POST /api/v1/agent/status`
| 헤더 | 필수 | 설명 |
|---|---|---|
| `Content-Type` | O | `application/json` |
| `X-Timestamp` | O | 요청 시각, Unix epoch **초**. 서버 시각 기준 ±60초만 허용 |
| `X-Signature` | O | `hex( HMAC-SHA256( key = 단말 secretKey, message = X-Timestamp + "." + 요청 본문 원문 바이트 ) )` |

```json
// Request body
{
  "deviceId": "PC-000123",
  "ip": "10.1.2.33",
  "mac": "00:1A:2B:3C:4D:5E",
  "os": "Windows 11 23H2",
  "agentVersion": "6.0.3",
  "antivirus": { "running": true, "updatedAt": "2026-11-25" },
  "reportedAt": "2026-11-26T10:15:30+09:00"
}

// 200 OK — blocked 로 현재 차단 상태를 에이전트에 전달 (단말 측 네트워크 격리에 사용)
{ "success": true, "data": { "deviceId": "PC-000123", "blocked": false, "serverReceivedAt": "2026-11-28T19:53:37.914912" } }
```
서명 생성 예시 (shell):
```bash
TS=$(date +%s)
BODY='{"deviceId":"PC-000001","ip":"10.1.0.1","mac":"02:00:00:00:00:01","os":"Windows 11 23H2","agentVersion":"6.0.3","antivirus":{"running":true,"updatedAt":"2026-11-25"},"reportedAt":"2026-11-28T12:00:00+09:00"}'
SIG=$(printf '%s.%s' "$TS" "$BODY" | openssl dgst -sha256 -hmac "$SECRET_KEY" | awk '{print $NF}')
curl -X POST http://localhost:8080/api/v1/agent/status -H 'Content-Type: application/json' \
  -H "X-Timestamp: $TS" -H "X-Signature: $SIG" --data-binary "$BODY"
```
검증 순서 (앞 단계에서 실패하면 즉시 거부):

| 순서 | 검증 | 실패 응답 |
|---|---|---|
| 1 | 필수 헤더, JSON 형식, 필드 검증(MAC 형식 등), `X-Timestamp` 숫자 여부 | 400 `C002` / `C001` |
| 2 | `X-Timestamp` 가 서버 시각 ±60초 이내 — **DB 조회 전에** 차단 | 403 `G002` |
| 3 | 사전 등록된 `deviceId` | 404 `D001` |
| 4 | HMAC 서명 일치 (상수 시간 비교) | 403 `G001` |
| 5 | 등록된 MAC 과 일치 (대소문자·`-` 구분자 차이는 허용) | 403 `G003` |

- 통과하면 `last_reported_at` = **서버 수신 시각**, `reportedAt`(+09:00)은 서버 시간대로 변환해 참고용 `client_reported_at` 에만 저장합니다.
- 차단된 단말도 보고는 받아 상태를 갱신하고 응답 `blocked: true` 로 격리 상태를 알립니다.

### 2.5 미보고 단말 조회 — `GET /api/v1/devices/unreported`
| 파라미터 | 필수 | 기본값 | 설명 |
|---|---|---|---|
| `departmentId` | X | — | 부서 필터 (예: `DEPT-03`), 없는 부서면 404 `P001` |
| `page` | X | 0 | 0 이상 |
| `size` | X | 20 | 1 ~ 100 |

- 조건: `last_reported_at < 현재 서버 시각 - 5분` (5분 **초과**, 하한 없음)
- 정렬: 서버에서 `last_reported_at ASC, id ASC` 고정 (가장 오래 보고가 없는 단말부터)
```json
// GET /api/v1/devices/unreported?departmentId=DEPT-01&page=0&size=2 → 200 OK
{
  "success": true,
  "data": {
    "content": [
      {
        "deviceId": "PC-000180", "departmentId": "DEPT-01", "ip": "10.1.0.180", "mac": "02:00:00:00:00:B4",
        "os": "Windows 11 23H2", "agentVersion": "5.9.8", "avRunning": true, "avUpdatedAt": "2026-11-23",
        "lastReportedAt": "2026-11-28T19:57:04.4281", "clientReportedAt": "2026-11-28T19:57:04.4281",
        "elapsedSeconds": 901, "blocked": false
      }
    ],
    "page": 0, "size": 2, "totalElements": 50, "totalPages": 25, "last": false
  }
}
```

### 2.6 단말 상세 — `GET /api/v1/devices/{deviceId}`
```json
// 200 OK (secretKey 는 어떤 응답에도 포함하지 않음)
{ "success": true, "data": {
    "deviceId": "PC-000003", "departmentId": "DEPT-01", "ip": "10.1.0.1", "mac": "02:00:00:00:00:03",
    "os": "Windows 11 23H2", "agentVersion": "6.0.3", "avRunning": true, "avUpdatedAt": "2026-11-28",
    "lastReportedAt": "2026-11-28T20:25:09.828503", "clientReportedAt": "2026-11-28T20:25:09",
    "elapsedSeconds": 12, "unreported": false, "blocked": false, "updatedAt": "2026-11-28T20:25:09.842377" } }
```

### 2.7 단말 차단·해제 — `POST /api/v1/devices/{deviceId}/block`, `/unblock` (ADMIN)
```json
// Request (reason 필수, 최대 500자)
{ "reason": "악성코드 의심" }

// 200 OK
{ "success": true, "data": { "deviceId": "PC-000003", "blocked": true, "auditLogId": 1, "changedAt": "2026-11-28T20:25:09.651181" } }
```
| 상황 | 응답 |
|---|---|
| VIEWER 토큰으로 호출 | 403 `A002` (상태·감사 로그 변화 없음) |
| `reason` 누락·공백 / 본문 없음 | 400 `C001` |
| 이미 차단된 단말을 차단 | 409 `D002` |
| 차단되지 않은 단말을 해제 | 409 `D003` |
| 없는 단말 | 404 `D001` |

### 2.8 감사 로그 조회 — `GET /api/v1/audit-logs?deviceId=&page=&size=`
- `deviceId` 선택(없는 단말이면 404 `D001`), 최신순(`created_at DESC, id DESC`)
```json
{ "success": true, "data": { "content": [
    { "id": 2, "deviceId": "PC-000003", "action": "UNBLOCK", "reason": "치료 완료",   "actorUsername": "admin", "actorRole": "ADMIN", "createdAt": "2026-11-28T20:25:09.842377" },
    { "id": 1, "deviceId": "PC-000003", "action": "BLOCK",   "reason": "악성코드 의심", "actorUsername": "admin", "actorRole": "ADMIN", "createdAt": "2026-11-28T20:25:09.651181" }
  ], "page": 0, "size": 20, "totalElements": 2, "totalPages": 1, "last": true } }
```

### 2.9 에러 코드
코드 형식은 `{도메인 접두어}{3자리 일련번호}` 입니다 (C=공통, A=인증/인가, G=에이전트, D=단말, P=부서).
HTTP 상태는 `status` 필드가 표현하므로 코드에 상태 번호를 넣지 않고, 같은 상태 안의 원인만 구분합니다.

| HTTP | 코드 | 이름 | 상황 |
|---|---|---|---|
| 400 | C001 | INVALID_INPUT | 필수 값 누락(차단·해제 사유 등), 필드 형식 오류, 잘못된 파라미터(`size=0`, `page=abc`) |
| 400 | C002 | MISSING_HEADER | 필수 헤더 누락 (`X-Timestamp`, `X-Signature`) |
| 401 | A001 | UNAUTHORIZED | 토큰 없음 (`WWW-Authenticate: Bearer`) |
| 401 | A003 | LOGIN_FAILED | 관리자 로그인 실패 |
| 401 | A004 | INVALID_TOKEN | 토큰 위조·만료·형식 오류 |
| 403 | A002 | FORBIDDEN | 권한 부족 (VIEWER 의 차단·해제 호출) |
| 403 | G001 | INVALID_SIGNATURE | 에이전트 HMAC 서명 불일치 (위조·본문 변조) |
| 403 | G002 | TIMESTAMP_EXPIRED | 에이전트 타임스탬프 ±60초 초과 |
| 403 | G003 | MAC_MISMATCH | 등록 MAC 과 불일치 |
| 404 | D001 | DEVICE_NOT_FOUND | 존재하지 않는(미등록) 단말 |
| 404 | P001 | DEPARTMENT_NOT_FOUND | 존재하지 않는 부서 |
| 404 | C003 | RESOURCE_NOT_FOUND | 존재하지 않는 경로 |
| 405 | C004 | METHOD_NOT_ALLOWED | 지원하지 않는 HTTP 메서드 |
| 409 | D002 | ALREADY_BLOCKED | 이미 차단된 단말 차단 |
| 409 | D003 | NOT_BLOCKED | 차단 상태가 아닌 단말 해제 |
| 500 | C005 | INTERNAL_ERROR | 서버 내부 오류 |

---

## 3. 핵심 설계 결정과 이유

### ① 상태 이력 누적 대신 "단말당 1행 최신 상태 갱신(UPDATE)" 구조
- 10,000대 × 30초 주기 = **초당 약 333건, 하루 약 2,880만 건**입니다. 보고마다 이력 테이블에 INSERT 하면 테이블과 인덱스가 계속 커져
  미보고 조회(시간 범위 조건)와 디스크·백업 비용이 함께 늘어납니다.
- 이 서비스의 핵심 질문은 "지금 각 단말이 어떤 상태인가 / 언제 마지막으로 보고했는가" 이므로 `devices` 마스터 1행을 갱신하면 충분하고,
  테이블 크기가 단말 수(10,000행)로 고정되어 조회 성능이 시간이 지나도 일정합니다.
- 트레이드오프: 과거 상태(예: 어제 백신이 꺼져 있었는지)는 남지 않습니다 → 4장의 "변경 이력 아카이빙" 계획으로 보완합니다.
- 동시성: 에이전트 갱신과 관리자 차단이 같은 행을 바꿀 수 있어 `@DynamicUpdate`로 **변경된 컬럼만 UPDATE** 합니다.
  상태 갱신 UPDATE 에 `blocked` 컬럼이 포함되지 않으므로, 보고가 차단 결과를 덮어쓰는 Lost Update 가 생기지 않습니다.

### ② 미등록 단말·위조 요청 방어: 등록 단말 + MAC + HMAC-SHA256 서명 + 타임스탬프 + 서버 수신 시각
- **서명의 목적:** 서명 값은 요청 본문을 암호화해 숨기려는 목적이 아니라, 정상 에이전트가 보낸 요청임(인증)과 전송 도중 데이터가 조작되지 않았음(무결성)을
  검증하기 위해 HMAC-SHA256을 사용했습니다. 일반 해시와 달리 서버와 단말만 아는 `secretKey`가 없으면 서명을 생성할 수 없고,
  `X-Timestamp`까지 서명 대상에 포함해 헤더 시간만 조작하는 재전송 공격도 함께 차단했습니다.
- **원문 바이트 서명:** 본문을 `byte[]`로 받아 받은 그대로 검증한 뒤 JSON 파싱합니다. DTO로 바로 받아 재직렬화하면 공백·필드 순서가 달라져 서명이 어긋날 수 있기 때문입니다.
- **타임스탬프 ±60초:** 가로챈 요청을 나중에 재전송하는 공격의 유효 시간을 60초로 제한합니다. 비용이 가장 적은 검사라 DB 조회보다 먼저 수행해 오래된 요청은 DB에 닿지 않습니다.
- **등록 단말 + 등록 MAC:** 키가 없는 미등록 단말은 서명을 만들 수 없고(404), 키가 유출되더라도 등록 MAC 과 다른 장비에서 보낸 요청은 거부합니다(403).
- **서버 수신 시각 기준 판정:** 단말 로컬 시계는 사용자가 바꿀 수 있으므로 `reportedAt`은 참고용(`client_reported_at`)으로만 저장하고,
  미보고 판정 기준 `last_reported_at`은 반드시 서버 시각으로 기록합니다. (단말 시각을 2020년으로 보내도 서버 시각으로 기록되는 것을 테스트로 검증)
- 서명 비교는 `MessageDigest.isEqual`(상수 시간)로 타이밍 공격을 막고, 거부 시에는 deviceId·사유만 로그로 남기며 서명·키 값은 남기지 않습니다.

### ③ `(department_id, last_reported_at)` 복합 인덱스 + 차단·감사 로그 트랜잭션 원자성
- **인덱스:** 부서 필터 조회는 "등호(`department_id = ?`) + 범위(`last_reported_at < ?`)" 이므로 등호 컬럼을 앞에 둔 복합 인덱스가 맞고,
  필터 없는 전체 조회는 선두 컬럼이 `last_reported_at`인 단일 인덱스가 필요합니다. 두 인덱스를 `schema.sql`에 명시적으로 생성했습니다.
- **정렬까지 인덱스로:** 정렬을 서버에서 `(last_reported_at, id)`로 고정했습니다. InnoDB 보조 인덱스에는 PK(id)가 포함되므로 인덱스 순서와 정렬 순서가 같아
  **filesort 없이** 앞에서부터 20건만 읽고 멈춥니다. 페이지 `count` 쿼리는 인덱스만으로 끝나는 커버링 스캔(`Using index`)입니다.
- **측정 근거:** 두 쿼리 모두 `type: range`, rows 500 / 50, 실제 실행 0.05ms / 0.03ms. 인덱스를 무시하면 `type: ALL`, 10,000행 스캔 + filesort, 3.1ms (5장).
- **원자성:** 차단·해제는 `@Transactional` 하나 안에서 ① 단말 상태 변경 ② 감사 로그 INSERT 를 수행합니다. 감사 로그 저장이 실패하면 차단도 롤백되어
  "기록 없는 차단"이 생기지 않습니다 (실제 DB 제약 위반으로 실패시키는 통합 테스트로 검증).
- **동시 차단:** `SELECT ... FOR UPDATE`(비관적 락)로 단말 행을 잠그므로, 두 관리자가 동시에 차단해도 한 건만 성공하고 나머지는 409, 감사 로그가 중복되지 않습니다.
- **Append-Only 감사 로그:** 수정·삭제 API를 두지 않고 엔티티를 `@Immutable`로 선언해 UPDATE 가 발행되지 않습니다. 누가(`actorUsername`, `actorRole`)·언제(`createdAt`)·
  어떤 단말을(`deviceId`)·무엇을(`BLOCK`/`UNBLOCK`)·왜(`reason`)를 기록하며, 행위자는 위조 불가능한 JWT의 `sub`/`role`에서 가져옵니다.

### ④ 기술 선택: Docker MySQL, H2 테스트, 대칭키 JWT
- **Docker MySQL:** 짧은 시간 안에 명령어 한 줄로 즉시 실행할 수 있고, 로컬에 설치된 다른 DB와 충돌 없이 원하는 버전(8.0)을 실행할 수 있습니다.
  저장소에 `docker-compose.yml`을 함께 넣어 두면 누구든지 동일한 DB 환경(utf8mb4, 타임존, 헬스체크)을 명령어 한 줄로 재현할 수 있고,
  폐쇄망에서는 `docker save/load`로 같은 이미지를 반입할 수 있습니다.
- **테스트는 H2(MySQL 모드):** `./gradlew test`가 Docker 데몬 유무와 관계없이 항상 성공하도록 분리했습니다. 운영과 같은 `schema.sql`을 H2에서도 실행해 스키마를 함께 검증합니다.
- **JWT(HS256) + Spring 공식 모듈:** 세션 저장소 없이 수평 확장 가능한 Stateless 인증이며, 대칭키라 외부 인증 서버·JWK 조회가 없어 폐쇄망에서 동작합니다.
  JWT 라이브러리를 별도로 추가하지 않고 Spring Security 공식 `oauth2-resource-server`를 사용해 서명·만료·발급자 검증을 맡겼습니다.

---

## 4. 알려진 한계와 못 한 부분의 계획

| 한계 | 영향 | 계획 |
|---|---|---|
| **보고 1건 = DB 트랜잭션 1건** (SELECT + UPDATE, 보조 인덱스 2개 갱신) | 333 TPS는 여유(측정 2,393 TPS)지만 단말 10배(3,333 TPS↑) 확장 시 DB 쓰기가 병목 | Redis 에 최신 상태·`last_reported_at`을 먼저 기록하고 수 초 단위 비동기 배치 UPDATE 로 DB 반영, 필요 시 메시지 큐 도입 |
| 상태 변경 이력 없음 (최신 상태만 보관) | 사고 조사 시 과거 상태 추적 불가 | 값이 바뀐 경우(IP·OS·백신 상태 등)만 이력 테이블에 기록, 날짜 파티셔닝 + 보관 기간 후 아카이빙 |
| 60초 이내 동일 요청 재전송은 막지 못함 | 타임스탬프 창 안의 Replay 가능 (다만 같은 내용 재반영이라 피해는 제한적) | `X-Nonce` 헤더 + Redis TTL 60초 저장으로 1회성 보장, 또는 단말별 증가 시퀀스 |
| 앱에 TLS 없음 | HMAC 은 무결성만 보장, 본문은 평문 노출 | 운영은 HTTPS 필수, 단말 인증서 기반 **mTLS** 도입 (키 유출 위험 감소) |
| 단말 `secret_key` DB 평문 저장 | HMAC 검증에 원문 키가 필요, DB 유출 시 키 유출 | 키 암호화 저장(AES-GCM, 마스터키는 HSM/KMS·환경변수), 키 회전·재발급 API |
| 미등록 단말 404 vs 서명 오류 403 구분 | 응답 코드로 단말 ID 등록 여부를 추측 가능 (과제의 404 규칙을 따름) | 외부 노출 환경에서는 둘 다 403 으로 통일하는 옵션 |
| JWT 즉시 폐기 불가 | 로그아웃·권한 회수가 만료(30분)까지 반영 안 됨 | 짧은 Access Token + Refresh Token, 토큰 버전 컬럼 또는 Redis 블랙리스트 |
| 로그인 무차별 대입 방어 없음 | 비밀번호 추측 공격 | 계정 잠금, IP 단위 요청 제한, 로그인 실패 보안 이벤트 기록 |
| 감사 로그 Append-Only 는 애플리케이션 수준 보장 | DB 계정 권한으로는 수정 가능 | 앱 DB 계정에 `audit_logs` INSERT/SELECT 권한만 부여, 해시 체인으로 위변조 탐지, 별도 저장소 이중화 |
| 권한 거부(403)·서명 실패는 로그로만 남음 | 보안 이벤트 감사 추적이 약함 | 보안 이벤트 테이블(로그인 실패, 권한 거부, 서명 실패) 추가 |
| OFFSET 페이징 + 매 페이지 count | 데이터가 매우 많을 때 깊은 페이지·count 비용 증가 (전 단말 미보고 같은 장애 상황) | `(last_reported_at, id)` 커서 기반 페이징, count 캐시 |
| `LocalDateTime`(타임존 없음) 저장 | 서버 시간대(Asia/Seoul)에 의존 | UTC(`Instant`/`TIMESTAMP`) 저장 후 표시 시 변환 |
| 테스트는 H2 | MySQL 전용 동작(락, 실행계획)은 테스트로 보장 안 됨 | CI 에서 Docker 사용 가능 시 Testcontainers(MySQL) 프로파일 추가 |
| 단일 인스턴스 | 서버 장애 시 수집 중단 | Stateless 구조라 로드밸런서 뒤 다중 인스턴스로 확장 가능 (세션 공유 불필요) |

---

## 5. 테스트 결과와 성능 근거 (측정 조건 포함)

### 5.1 테스트 결과 — 총 71건, 실패 0 (`./gradlew clean test`, Docker 중지 상태에서도 통과)
| 구분 | 테스트 클래스 | 건수 | 검증 내용 |
|---|---|---|---|
| 단위 | `UnreportedPolicyTest` | 6 | **4분 59초 전 = 정상, 5분 1초 전 = 미보고**, 정확히 5분 = 정상(초과 아님), 1일 전 = 미보고 |
| 단위 | `AgentSignatureVerifierTest` | 6 | 서명값이 openssl/python 표준 HMAC 결과와 일치, **다른 키 위조·본문 변조·타임스탬프 교체 재전송** 거부, hex 아닌 서명 거부 |
| 단위 | `AgentStatusServiceTest` | 8 | 고정 Clock: ±60초 허용 / **±61초 만료 거부(DB 조회 전)**, 위조 서명·MAC 불일치 시 상태 미갱신, 서버 수신 시각 기록 |
| 단위 | `DeviceBlockServiceTest` | 12 | **차단 사유 null/빈값/공백 검증 실패**, 감사 로그(누가·언제·무엇을·왜) 기록, 409 상태 충돌 |
| 통합 | `DeviceBlockApiTest` | 9 | **VIEWER 토큰 차단 → 403**, **ADMIN 토큰 차단 → 200 + `blocked=true` + `audit_logs` 1건**, 409·400·404·401 |
| 통합 | `DeviceBlockAtomicityTest` | 1 | 감사 로그 INSERT 를 실제 DB 제약 위반으로 실패시키면 **차단도 롤백** (롤백을 끈 코드로는 실패함을 확인) |
| 통합 | `DeviceLifecycleFlowTest` | 1 | 미보고 발견 → 에이전트 보고로 해제 → VIEWER 차단 403 / ADMIN 차단 → 다음 보고 응답 `blocked=true` → 감사 로그 |
| 통합 | `AgentStatusApiTest` | 9 | 정상 200, 위조 키·본문 변조 403, 만료 403, MAC 불일치 403, 미등록 404, 헤더 누락·필드 오류 400 |
| 통합 | `UnreportedDeviceApiTest` | 6 | 전체 500건·부서 50건, 경계값·1일 전 포함, 오래된 순 정렬, 404·400 |
| 통합 | `AuthApiTest` | 7 | 로그인 성공/실패(같은 401), 토큰 없음 401 A001, 위조·만료 토큰 401 A004 |
| 통합 | `DataInitializerTest` | 4 | 부서 10·단말 10,000·관리자 2 적재, 미보고 500대, 재실행 시 중복 없음 |
| 통합 | `GlobalExceptionHandlerTest`, `TgateApplicationTests` | 2 | 공통 에러 포맷, 컨텍스트 기동 |

- 통합 테스트는 `@SpringBootTest + MockMvc`, H2(MySQL 모드)로 외부 Docker 없이 실행되며 데이터 변경 테스트는 트랜잭션 롤백으로 서로 격리했습니다.

### 5.2 실행계획 (Docker MySQL `EXPLAIN`) — `scripts/perf/explain-unreported.sh --refresh`
- 데이터: 단말 10,000건, 미보고 500건(부서당 50건), `ANALYZE TABLE` 후 측정. 쿼리는 Hibernate 가 실제로 실행하는 SQL 과 같은 형태입니다.
- 원본 출력: [`docs/perf/explain-result.txt`](docs/perf/explain-result.txt)

| # | 쿼리 | type | key | key_len | rows | Extra |
|---|---|---|---|---|---|---|
| 1 | 전체 미보고 목록 `WHERE last_reported_at < ? ORDER BY last_reported_at, id LIMIT 20` | **range** | `idx_devices_last_reported` | 8 | 500 | Using index condition |
| 2 | 전체 미보고 count | **range** | `idx_devices_last_reported` | 8 | 500 | Using where; **Using index** (커버링) |
| 3 | 부서 필터 목록 `WHERE department_id = 'DEPT-03' AND last_reported_at < ? ORDER BY ... LIMIT 20` | **range** | `idx_devices_dept_last_reported` | 90 | 50 | Using index condition |
| 4 | 부서 필터 count | **range** | `idx_devices_dept_last_reported` | 90 | 50 | Using where; **Using index** (커버링) |
| 비교 | 1번을 `IGNORE INDEX` 로 실행 | ALL | — | — | 9,939 | Using where; **Using filesort** |

`EXPLAIN ANALYZE` 실제 실행 시간:

| 쿼리 | 실행 방식 | 실제 시간 |
|---|---|---|
| 전체 미보고 목록 | Index range scan, 20건 읽고 종료 | **0.053 ms** |
| 부서 필터 목록 | Index range scan (등호 + 범위), 20건 읽고 종료 | **0.027 ms** |
| 인덱스 무시 (비교) | Table scan 10,000행 → Filter 500행 → Sort | 3.11 ms (약 60배) |

→ 두 조회 모두 Full Table Scan 없이 인덱스 범위 스캔을 사용하고, 정렬도 인덱스 순서로 처리되어 filesort 가 없습니다. 부서 필터는 key_len 90(= department_id 82 + last_reported_at 8)으로 복합 인덱스의 두 컬럼을 모두 사용합니다.

### 5.3 부하 측정 1회 — `scripts/perf/load_test.py`
| 시나리오 | 동시 요청 | 총 요청 | 성공 / 실패 | 평균 | p50 | p95 | p99 | 최대 | TPS |
|---|---|---|---|---|---|---|---|---|---|
| 에이전트 상태 보고 `POST /agent/status` (요청마다 HMAC 서명) | 50 | 10,000 | 10,000 / 0 | 20.54 ms | 20.30 ms | **30.09 ms** | 39.45 ms | 63.88 ms | **2,393.4** |
| 미보고 조회 전체 `GET /devices/unreported?size=20` | 50 | 5,000 | 5,000 / 0 | 31.20 ms | 25.66 ms | **70.39 ms** | 108.15 ms | 177.68 ms | **1,563.8** |
| 미보고 조회 부서 필터 (부서 무작위) | 50 | 5,000 | 5,000 / 0 | 23.53 ms | 23.07 ms | **39.12 ms** | 50.04 ms | 78.88 ms | **2,073.7** |

- 원본 결과: [`docs/perf/load-agent.json`](docs/perf/load-agent.json), [`load-unreported.json`](docs/perf/load-unreported.json), [`load-unreported-dept.json`](docs/perf/load-unreported-dept.json)
- 에이전트 보고는 목표 333 TPS 대비 약 **7배** 처리량을 보였고, 부하 중 오류는 0건입니다.
- 에이전트 시나리오는 미보고 대상 500대를 제외한 9,500대 중 무작위 단말로 보내 측정 후에도 미보고 500건 상태가 유지됨을 확인했습니다.
- 전체 미보고 조회는 매 요청 count(500행 커버링 스캔) + 20건 조회 + JWT 검증 + JSON 직렬화를 수행해 부서 필터보다 p95 가 높습니다.

### 5.4 측정 조건과 한계
| 항목 | 값 |
|---|---|
| OS / 하드웨어 | macOS 26.3.1, Apple M4 (10코어: 성능 4 + 효율 6), RAM 16GB |
| JDK | Eclipse Temurin 21.0.12 (서버 실행), 산출물은 Java 17 바이트코드 |
| DB | Docker Desktop 29.2.1 (VM: 10 CPU / 8GB, aarch64), **MySQL 8.0.46** 컨테이너, 기본 설정(버퍼 풀 128MB) |
| 애플리케이션 | `java -jar app.jar` 기본 JVM 옵션, Tomcat 기본 스레드(200), HikariCP 최대 20 커넥션 |
| 데이터 | 부서 10, 단말 **10,000건**, 미보고 500건, 감사 로그 소량 |
| 부하 생성 | Python 3.15 표준 라이브러리, 스레드 50개(= **동시 요청 50**), 스레드별 keep-alive 연결 1개, 측정 전 예열 500건 제외 |

측정의 한계:
- 부하 생성기·애플리케이션·DB가 **같은 PC**에서 CPU를 나눠 써서 서로 간섭하고, 네트워크 지연이 거의 0인 환경입니다. 절대 수치보다 "목표 333 TPS 대비 여유"와 인덱스 효과를 보는 근거로 봐야 합니다.
- 측정 시간이 시나리오당 2~4초로 짧아 GC·장시간 안정성은 확인하지 못했고, 각 1회 측정이라 편차가 있습니다.
- 10,000행 전체가 MySQL 버퍼 풀에 올라가는 크기라 디스크 I/O 영향이 거의 없습니다. 단말 수가 수십만 이상이면 결과가 달라질 수 있습니다.
- 에이전트 보고와 관리자 조회를 동시에 섞은 혼합 부하, 같은 단말에 대한 동시 쓰기(행 락 경합)는 측정하지 않았습니다.
- Python 클라이언트는 GIL 영향이 있어 더 높은 동시성에서는 클라이언트가 먼저 한계에 도달할 수 있습니다. (macOS 기본 `ab`로 GET 시나리오 교차 확인 가능)

---

## 6. 추가되면 좋을 기능
- **대시보드 통계 API:** 부서별 미보고·차단·백신 미실행 단말 수, 에이전트 버전 분포, 시간대별 미보고 추이를 제공합니다.
- **장시간 미보고·차단 알림:** 사내망 메일·메신저 연동으로 일정 시간 이상 미보고 단말이나 차단 이벤트를 담당자에게 알립니다.
- **단말 등록·키 발급/회전 API:** 에이전트 설치 시 단말을 등록하고 비밀키를 발급·재발급하며, 분실·교체 단말을 폐기합니다.
- **IP/MAC 변경 탐지:** 같은 단말의 MAC 변경이나 같은 MAC 의 다른 단말 사용을 탐지해 MAC 스푸핑과 무단 이동을 경고합니다.
- **일괄·예약 차단:** 부서 단위·다건 차단(단말별 감사 로그 유지), 기간 한정 차단 후 자동 해제를 지원합니다.
- **감사 로그 검색·내보내기:** 기간·행위자·행위별 검색과 CSV 내보내기를 제공하고, 로그인 실패·권한 거부·서명 실패 같은 보안 이벤트도 함께 기록합니다.
- **역할 세분화:** 부서 관리자(자기 부서 단말만 차단 가능), 감사 담당자(감사 로그 조회 전용) 같은 역할과 관리자 계정 관리 API를 추가합니다.
- **운영 편의:** Actuator 헬스체크·메트릭으로 모니터링하고, 폐쇄망에서도 볼 수 있는 OpenAPI 문서를 JAR 에 포함합니다.

---

## 7. 프로젝트 구조
```
src/main/java/com/mlsoft/tgate
├── TgateApplication.java
├── domain
│   ├── agent        # 상태 수신 API, HMAC 서명 검증(AgentSignatureVerifier), 검증 순서(AgentStatusService)
│   ├── device       # 단말 엔티티, 미보고 판정(UnreportedPolicy), 조회·차단 서비스, DeviceController
│   ├── department   # 부서 엔티티
│   ├── admin        # 관리자 계정·역할, 로그인(AuthService)
│   └── audit        # 감사 로그 엔티티(@Immutable), 조회 API
└── global
    ├── common       # ApiResponse, PageResponse
    ├── exception    # ErrorCode, BusinessException, ErrorResponse, GlobalExceptionHandler
    ├── security     # JWT 발급·검증 설정, 401/403 응답(SecurityErrorResponder), Actor
    ├── config       # SecurityConfig(URL 별 역할 인가), ClockConfig
    └── init         # DataInitializer (JDBC batchUpdate 초기 적재)
src/main/resources   # application.yml, schema.sql (테이블·인덱스 DDL)
src/test             # 단위·통합 테스트, H2 테스트 설정
scripts              # 수동 검증(send-agent-status.sh), 성능 측정(perf/)
docs/perf            # EXPLAIN·부하 측정 원본 결과
docker-compose.yml   # MySQL 8.0 (utf8mb4, 헬스체크)
```
