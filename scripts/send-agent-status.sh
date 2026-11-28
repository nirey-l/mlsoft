#!/usr/bin/env bash
# 로컬 수동 검증용: 시드 단말의 secretKey 로 HMAC 서명한 상태 보고를 전송한다.
# 사용법: ./scripts/send-agent-status.sh [deviceId] [mode]
#   mode: ok(기본) | forged(위조 키) | tampered(서명 후 본문 변조) | expired(120초 전 타임스탬프) | mac(MAC 불일치)
# 필요 도구: docker, openssl, curl  (docker-compose 의 MySQL 컨테이너에서 단말 키를 읽는다)
set -euo pipefail

DEVICE_ID="${1:-PC-000001}"
MODE="${2:-ok}"
BASE_URL="${BASE_URL:-http://localhost:8080}"
CONTAINER="${MYSQL_CONTAINER:-mlsoft-tgate-mysql}"

# 서버 기동 여부 확인 (미기동 시 curl 이 HTTP 000 을 출력하므로 미리 안내)
if ! curl -s -o /dev/null --max-time 3 "${BASE_URL}/"; then
  echo "서버(${BASE_URL})에 연결할 수 없습니다. 먼저 ./gradlew bootRun 또는 java -jar build/libs/app.jar 로 기동하세요." >&2
  exit 1
fi

ROW=$(docker exec "$CONTAINER" mysql -utgate -ptgate1234 mlsoft_tgate -N -B \
  -e "SELECT secret_key, mac FROM devices WHERE device_id='${DEVICE_ID}'" 2>/dev/null || true)
SECRET=$(echo "$ROW" | awk '{print $1}')
MAC=$(echo "$ROW" | awk '{print $2}')
if [ -z "$SECRET" ]; then
  echo "단말을 찾을 수 없습니다(미등록 단말 테스트로 진행): ${DEVICE_ID}" >&2
  SECRET="unknown-device-key"; MAC="02:00:00:00:00:01"
fi

TS=$(date +%s)
[ "$MODE" = "expired" ] && TS=$((TS - 120))
[ "$MODE" = "mac" ] && MAC="AA:BB:CC:DD:EE:FF"
REPORTED_AT=$(date +%Y-%m-%dT%H:%M:%S%z | sed -E 's/([0-9]{2})([0-9]{2})$/\1:\2/')

BODY=$(printf '{"deviceId":"%s","ip":"10.1.0.1","mac":"%s","os":"Windows 11 23H2","agentVersion":"6.0.3","antivirus":{"running":true,"updatedAt":"%s"},"reportedAt":"%s"}' \
  "$DEVICE_ID" "$MAC" "$(date +%Y-%m-%d)" "$REPORTED_AT")

SIGN_KEY="$SECRET"
[ "$MODE" = "forged" ] && SIGN_KEY="attacker-guessed-key"
SIGNATURE=$(printf '%s.%s' "$TS" "$BODY" | openssl dgst -sha256 -hmac "$SIGN_KEY" | awk '{print $NF}')
[ "$MODE" = "tampered" ] && BODY="${BODY/\"running\":true/\"running\":false}"

echo "> POST ${BASE_URL}/api/v1/agent/status (mode=${MODE}, deviceId=${DEVICE_ID})"
curl -s -w '\n< HTTP %{http_code}\n' -X POST "${BASE_URL}/api/v1/agent/status" \
  -H 'Content-Type: application/json' \
  -H "X-Timestamp: ${TS}" \
  -H "X-Signature: ${SIGNATURE}" \
  --data-binary "$BODY"
