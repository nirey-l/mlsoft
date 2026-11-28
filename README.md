# mlsoft-tgate

엔드포인트 보안(NAC/DMS) 관리 서버 백엔드 API — 단말 상태 수집 · 미보고 단말 조회 · 단말 차단/해제.

> 빌드·실행 방법, API 명세, 설계 결정, 테스트·성능 측정 결과는 과제 마무리 단계에서 이 문서에 정리합니다.

## 설정과 운영 배포 시 주의사항

### 로컬 기본값(fallback)을 둔 이유
`src/main/resources/application.yml` 의 DB 접속 정보는 `${환경변수:기본값}` 형식입니다.

```yaml
spring:
  datasource:
    url: ${DB_URL:jdbc:mysql://localhost:3306/mlsoft_tgate?...}
    username: ${DB_USERNAME:tgate}
    password: ${DB_PASSWORD:tgate1234}
```

기본값은 **평가자가 `docker compose up -d` → `./gradlew bootRun` 만으로 즉시 실행·재현할 수 있도록** 넣은 로컬 개발용 값이며,
`docker-compose.yml` 의 개발용 계정과 일치합니다. 운영 환경에서 사용해서는 안 됩니다.

### 운영 배포 시: fallback 기본값 제거 → 환경변수 미설정 시 기동 차단
실제 운영 배포에서는 기본값을 제거해 **환경변수가 주입되지 않으면 애플리케이션이 기동되지 않도록(Fail-Fast)** 구성해야 합니다.
기본값이 남아 있으면 환경변수 누락 시 개발용 계정·비밀번호로 조용히 기동되어, 설정 실수가 운영 장애나 보안 사고로 이어질 수 있기 때문입니다.

```yaml
# 운영용 설정 예시 (기본값 없음)
spring:
  datasource:
    url: ${DB_URL}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
```

- 초기 관리자 비밀번호(`SEED_VIEWER_PASSWORD`, `SEED_ADMIN_PASSWORD`)도 같은 원칙으로 기본값을 제거하고, 운영에서는 샘플 단말 적재가 필요 없으므로 `SEED_ENABLED=false` 로 기동합니다.
- 기본값이 없는 `${DB_URL}` 이 해석되지 않으면 Spring 이 `Could not resolve placeholder 'DB_URL'` 오류로 기동을 중단합니다.
- 관리자 JWT 서명 키(`JWT_SECRET`, 32바이트 이상)도 기본값을 제거해야 합니다. 기본값이 남아 있으면 소스를 본 누구나 ADMIN 토큰을 위조할 수 있습니다.
- 운영 비밀값(DB 비밀번호, JWT 서명 키 등)은 소스·JAR 에 포함하지 않고 서버 환경변수나 접근 제한된 외부 설정 파일
  (`--spring.config.additional-location=/etc/tgate/`)로만 주입합니다.
- `docker-compose.yml` 의 MySQL 계정·비밀번호(`tgate` / `tgate1234`, root `root1234`)도 개발용이므로 운영에서는 반드시 변경합니다.

운영 실행 예시:
```bash
DB_URL='jdbc:mysql://db.internal:3306/mlsoft_tgate?serverTimezone=Asia/Seoul&characterEncoding=UTF-8&rewriteBatchedStatements=true' \
DB_USERNAME=tgate_app \
DB_PASSWORD='********' \
JWT_SECRET='<32바이트 이상 난수>' \
SEED_ENABLED=false \
java -jar app.jar
```
