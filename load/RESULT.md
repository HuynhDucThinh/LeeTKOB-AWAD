# Load Test Results — 80 Concurrent Submissions (`PA#5` Criterion 4)

## Run 1 — Baseline (Before Worker Concurrency Optimization)

- **Date & Time (UTC):** `2026-12-16T15:18:45.380Z` → `2026-12-16T15:28:37.776Z` (`22:18:45` – `22:28:37 ICT`)
- **Run ID:** `01b5a2b5`
- **Target URL:** `https://leetkob.duckdns.org`
- **Target Commit / Tag:** `0a6e149` (`pa5`, deployed `2026-12-16T13:48:47.000Z`)
- **Lab & Accounts:** `Lab 99` (`1` Hard Rule `C1`, `1` Semantic Rule `C2`, `cost_cap_usd = 5.00`), `80` distinct student accounts (`load-stu-01@leetkob.edu` .. `load-stu-80@leetkob.edu`), full C++ Docker Sandbox (`M1–M9`) enabled.
- **Exact Command Executed (no mounts, network-only container):**
  ```sh
  docker run --rm \
    -e BASE_URL="https://leetkob.duckdns.org" \
    -e LAB_ID="99" \
    -e STUDENT_PASSWORD="LoadTest@123" \
    -e TA_EMAIL="load-ta@leetkob.edu" \
    -e TA_PASSWORD="LoadTa@123" \
    leetkob-load
  ```

### Script Output (Run 1)

```text
============================================================
LeeTKOB PA#5 — 80-Submission Concurrent Load Test
============================================================
Run ID       : 01b5a2b5
Started At   : 2026-12-16T15:18:45.380Z
Base URL     : https://leetkob.duckdns.org
Lab ID       : 99
Students     : 80 (load-stu-01..80@leetkob.edu)
Timeout      : 900s

Target Version: {"commit":"0a6e149","tag":"pa5","deployedAt":"2026-12-16T13:48:47.000Z"}
[1/4] Authenticating TA (load-ta@leetkob.edu) and 80 student accounts...
Authenticated 80/80 distinct student accounts.
[2/4] Firing 80 concurrent submissions (target <= 10s)...
Burst complete in 1.90s (1904ms) — accepted=80/80, failed=0, 429_retries=0, 5xx=0.
[3/4] Waiting for 80 submissions to reach final judge result...
  [2.2s] Finalized: 0/80
  [13.1s] Finalized: 6/80
  [23.6s] Finalized: 9/80
  [34.0s] Finalized: 9/80
  [44.6s] Finalized: 9/80
  [55.0s] Finalized: 9/80
  [65.9s] Finalized: 9/80
  [76.5s] Finalized: 15/80
  [87.0s] Finalized: 17/80
  [97.5s] Finalized: 17/80
  [107.9s] Finalized: 17/80
  [118.4s] Finalized: 17/80
  [128.8s] Finalized: 17/80
  [139.3s] Finalized: 23/80
  [149.7s] Finalized: 25/80
  [160.2s] Finalized: 25/80
  [170.6s] Finalized: 25/80
  [181.0s] Finalized: 25/80
  [191.5s] Finalized: 27/80
  [201.9s] Finalized: 33/80
  [212.3s] Finalized: 34/80
  [222.7s] Finalized: 35/80
  [233.2s] Finalized: 37/80
  [243.7s] Finalized: 38/80
  [254.2s] Finalized: 39/80
  [264.6s] Finalized: 40/80
  [275.0s] Finalized: 42/80
  [285.6s] Finalized: 43/80
  [296.0s] Finalized: 44/80
  [306.5s] Finalized: 46/80
  [317.0s] Finalized: 47/80
  [327.4s] Finalized: 48/80
  [337.8s] Finalized: 49/80
  [348.2s] Finalized: 51/80
  [358.6s] Finalized: 52/80
  [369.1s] Finalized: 53/80
  [379.5s] Finalized: 55/80
  [390.0s] Finalized: 56/80
  [400.4s] Finalized: 57/80
  [412.4s] Finalized: 59/80
  [422.9s] Finalized: 60/80
  [433.3s] Finalized: 61/80
  [443.7s] Finalized: 62/80
  [454.1s] Finalized: 64/80
  [464.7s] Finalized: 65/80
  [475.1s] Finalized: 66/80
  [485.5s] Finalized: 68/80
  [495.9s] Finalized: 69/80
  [506.4s] Finalized: 70/80
  [516.8s] Finalized: 72/80
  [527.2s] Finalized: 73/80
  [537.6s] Finalized: 74/80
  [548.1s] Finalized: 76/80
  [558.5s] Finalized: 77/80
  [568.9s] Finalized: 78/80
[4/4] Collecting post-run metrics (duplicates, LLM calls, cost)...

==================== LOAD TEST SUMMARY ====================
Submissions sent          : 80 in 1.90s (1904ms)
Submissions accepted      : 80/80
Reached final result      : 80/80 {"AC":80}
Failed submissions        : 0 {}
429 retries / 5xx count   : 0 retries / 0 5xx
Created twice (duplicates): 0
Latency (client) p50/p95  : p50=258.26s (258256ms) | p95=548.01s (548006ms)
Latency (server) p50/p95  : p50=256.93s (256932ms) | p95=545.15s (545152ms)
Queue drain time          : 579.23s (579229ms)
Reached model             : 80 (cost-cap skipped: 0, model-off skipped: 0)
Model calls cost (USD)    : delta=$0.016400 (before=$0.000202, after=$0.016602, cap=$5)
===========================================================

LOAD TEST RESULT: PASSED (80/80 finalized within limits, 0 duplicates, 0 5xx).
```

### What Saturated First (Baseline Bottleneck Analysis)

1. **API, Caddy Gateway & PostgreSQL did NOT saturate:** All 80 concurrent submissions were accepted in **`1.90s`** with **`0` failed**, **`0` HTTP 429**, **`0` HTTP 5xx**, and **`0` duplicates**.
2. **Primary Bottleneck #1 — Upstream LLM TPM Rate Limit (Groq `openai/gpt-oss-120b` Free Tier ~8,000 TPM):** Every ~8–9 submissions (~1,000 tokens each) exhausted the 60-second TPM window, triggering `GroqLlmClient`'s proactive pacing/retry-after pauses of ~31–42s (`23.6s→65.9s`, `87.0s→128.8s`, `149.7s→181.0s`).
3. **Primary Bottleneck #2 — Single-Threaded `JudgeWorker` Execution:** Because `JudgeWorker` processed jobs strictly sequentially (`1` job at a time), while a job was blocked on Groq network I/O or TPM pacing, subsequent queued jobs could not compile/execute in the C++ Docker Sandbox in parallel. This caused `Queue Depth` to peak at `80`, `Oldest Queued Job Age` to reach `579.23s` (breaching the `60s` SLO and firing the Grafana Cloud SLO alert), and `p95` latency to hit `548.01s`.

---

## Run 2 — Post-Optimization Verification *(Pending Step 4 Worker Concurrency Commit & Redeploy)*

- *To be populated after deploying the worker concurrency optimization commit, attaching the live Grafana Dashboard screenshot captured during the run, and linking the optimization commit.*
