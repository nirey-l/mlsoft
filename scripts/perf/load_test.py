#!/usr/bin/env python3
"""
간단 부하 측정 스크립트 (Python 3 표준 라이브러리만 사용 → 폐쇄망에서도 추가 설치 없이 실행 가능)

시나리오
  unreported       : GET /api/v1/devices/unreported?page=0&size=20            (VIEWER 토큰)
  unreported-dept  : GET /api/v1/devices/unreported?departmentId=DEPT-xx&...  (부서 무작위)
  agent            : POST /api/v1/agent/status  (단말 무작위, 요청마다 HMAC-SHA256 서명 생성)

측정값: 동시 요청 수, 총 요청 수, 성공/실패, 평균·p50·p95·p99·최대 응답 시간(ms), TPS(성공 요청/총 소요 시간)

사용 예
  python3 scripts/perf/load_test.py --scenario unreported --concurrency 50 --requests 5000
  python3 scripts/perf/load_test.py --scenario agent --concurrency 50 --requests 10000

주의
  - agent 시나리오는 Docker MySQL 컨테이너에서 단말의 secretKey/MAC 을 읽어 서명한다 (로컬 검증 전용).
    미보고 대상 500대(20대 중 1대)는 제외하고 보고하므로 미보고 데이터 상태는 유지된다.
  - 부하 생성기와 서버가 같은 PC 에서 실행되므로 절대 수치보다 "목표 333 TPS 대비 여유"를 보는 용도다.
"""
import argparse
import hashlib
import hmac
import http.client
import json
import random
import statistics
import subprocess
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone, timedelta
from urllib.parse import urlparse

KST = timezone(timedelta(hours=9))


def percentile(sorted_values, p):
    if not sorted_values:
        return 0.0
    k = max(0, min(len(sorted_values) - 1, int(round(p / 100.0 * len(sorted_values) + 0.5)) - 1))
    return sorted_values[k]


def login(base, username, password):
    conn = http.client.HTTPConnection(base.hostname, base.port or 80, timeout=10)
    conn.request("POST", "/api/v1/auth/login", json.dumps({"username": username, "password": password}),
                 {"Content-Type": "application/json"})
    resp = conn.getresponse()
    body = json.loads(resp.read())
    conn.close()
    if resp.status != 200:
        sys.exit(f"로그인 실패: {resp.status} {body}")
    return body["data"]["accessToken"]


def load_devices(container):
    """미보고 시드 대상(일련번호 % 20 == 0)을 제외한 단말의 (deviceId, mac, secretKey)"""
    sql = ("SELECT device_id, mac, secret_key FROM devices "
           "WHERE CAST(SUBSTRING(device_id, 4) AS UNSIGNED) % 20 <> 0")
    out = subprocess.run(["docker", "exec", container, "mysql", "-utgate", "-ptgate1234", "mlsoft_tgate",
                          "-N", "-B", "-e", sql], capture_output=True, text=True, check=True).stdout
    devices = [tuple(line.split("\t")) for line in out.strip().splitlines()]
    if not devices:
        sys.exit("단말 목록을 읽지 못했습니다. docker compose up -d 와 서버 기동(초기 데이터 적재)을 확인하세요.")
    return devices


def build_request(scenario, token, devices):
    if scenario == "unreported":
        return "GET", "/api/v1/devices/unreported?page=0&size=20", None, {"Authorization": f"Bearer {token}"}
    if scenario == "unreported-dept":
        dept = f"DEPT-{random.randint(1, 10):02d}"
        return ("GET", f"/api/v1/devices/unreported?departmentId={dept}&page=0&size=20", None,
                {"Authorization": f"Bearer {token}"})
    device_id, mac, secret = random.choice(devices)
    body = json.dumps({
        "deviceId": device_id, "ip": "10.1.0.1", "mac": mac, "os": "Windows 11 23H2", "agentVersion": "6.0.3",
        "antivirus": {"running": True, "updatedAt": datetime.now(KST).date().isoformat()},
        "reportedAt": datetime.now(KST).isoformat(timespec="seconds"),
    }, separators=(",", ":")).encode()
    ts = str(int(time.time()))
    sig = hmac.new(secret.encode(), ts.encode() + b"." + body, hashlib.sha256).hexdigest()
    return "POST", "/api/v1/agent/status", body, {"Content-Type": "application/json",
                                                   "X-Timestamp": ts, "X-Signature": sig}


def worker(base, scenario, token, devices, count, results, lock):
    conn = http.client.HTTPConnection(base.hostname, base.port or 80, timeout=30)  # keep-alive 재사용
    latencies, statuses = [], {}
    for _ in range(count):
        method, path, body, headers = build_request(scenario, token, devices)
        start = time.perf_counter()
        try:
            conn.request(method, path, body, headers)
            resp = conn.getresponse()
            resp.read()
            status = resp.status
        except Exception:  # 연결 오류도 실패로 집계
            status = "ERR"
            conn.close()
            conn = http.client.HTTPConnection(base.hostname, base.port or 80, timeout=30)
        latencies.append((time.perf_counter() - start) * 1000)
        statuses[status] = statuses.get(status, 0) + 1
    conn.close()
    with lock:
        results["latencies"].extend(latencies)
        for k, v in statuses.items():
            results["statuses"][k] = results["statuses"].get(k, 0) + v


def run(base, scenario, token, devices, concurrency, total):
    results, lock = {"latencies": [], "statuses": {}}, threading.Lock()
    per_worker = [total // concurrency + (1 if i < total % concurrency else 0) for i in range(concurrency)]
    start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=concurrency) as pool:
        for n in per_worker:
            pool.submit(worker, base, scenario, token, devices, n, results, lock)
    elapsed = time.perf_counter() - start
    return results, elapsed


def main():
    parser = argparse.ArgumentParser(description="tgate 간단 부하 측정")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--scenario", choices=["unreported", "unreported-dept", "agent"], default="unreported")
    parser.add_argument("--concurrency", type=int, default=50)
    parser.add_argument("--requests", type=int, default=5000)
    parser.add_argument("--warmup", type=int, default=500, help="측정 전 JIT·커넥션 풀 예열 요청 수 (집계 제외)")
    parser.add_argument("--viewer-password", default="viewer1234")
    parser.add_argument("--container", default="mlsoft-tgate-mysql")
    args = parser.parse_args()

    base = urlparse(args.base_url)
    token = login(base, "viewer", args.viewer_password) if args.scenario.startswith("unreported") else None
    devices = load_devices(args.container) if args.scenario == "agent" else []

    run(base, args.scenario, token, devices, min(args.concurrency, 10), args.warmup)
    results, elapsed = run(base, args.scenario, token, devices, args.concurrency, args.requests)

    lat = sorted(results["latencies"])
    ok = results["statuses"].get(200, 0)
    summary = {
        "scenario": args.scenario,
        "concurrency": args.concurrency,
        "totalRequests": args.requests,
        "success": ok,
        "failure": args.requests - ok,
        "statusCounts": {str(k): v for k, v in sorted(results["statuses"].items(), key=lambda x: str(x[0]))},
        "avgMs": round(statistics.fmean(lat), 2),
        "p50Ms": round(percentile(lat, 50), 2),
        "p95Ms": round(percentile(lat, 95), 2),
        "p99Ms": round(percentile(lat, 99), 2),
        "maxMs": round(lat[-1], 2),
        "elapsedSec": round(elapsed, 2),
        "tps": round(ok / elapsed, 1),
    }
    print(json.dumps(summary, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
