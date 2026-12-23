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

## Intermediate Run (`2026-12-17`) — Post-PR #46 Verification Note

- After merging PR #46 (`fe025fb`, containing `157f07a`), an intermediate 80-submission load test was executed on **`2026-12-17`** (`~16:35–16:44 ICT` / `09:35–09:44Z`) against `Lab 99`.
- That run triggered `LeeTKOB Judge Latency SLO Breach (>60s)` on Grafana Cloud (`2026-12-17 16:36:20 ICT Pending → 16:37:20 ICT Alerting/Firing → 16:44:20 ICT Normal`, visible in [`alert-history-firing-2026-12-17-and-16.png`](screenshots/alert-history-firing-2026-12-17-and-16.png)) and accounted for the `~$0.0164` cumulative LLM spend jump between Run 1 (`after = $0.016602`) and Run 2 (`before = $0.033005`). Because its full console transcript was not archived, Run 2 (`2026-12-20`) and Run 3 (`2026-12-22`) below serve as the fully logged post-optimization verification runs.

---

## Run 2 — Post-Optimization Verification (Multi-Threaded `SKIP LOCKED` Worker Pool)

- **Date & Time (Local Runner Clock):** `2026-12-20T12:47:47.390Z` → `2026-12-20T12:56:44.172Z` (`19:47:47` – `19:56:44 ICT`)
  > **Clock & Metric Notes (Observed & Fixed in Run 3 / `ded357b`):**
  > 1. **~7-minute local clock offset:** The client machine running Docker during Run 2 was ahead of the VPS/Grafana server clock by **~7 minutes** (VPS/Loki recorded the burst starting at `2026-12-20T12:40:40Z` / `19:40:40 ICT`, and Grafana Cloud fired the SLO alert at `19:43:20 ICT` and cleared it at `19:50:20 ICT`). In `ded357b`, `load/load-test.mjs` was updated to log the server `Date` header offset explicitly.
  > 2. **30s Micrometer histogram cap:** Prior to `ded357b`, Micrometer's default timer distribution truncated `leetkob_judge_duration_seconds` buckets at `30s`, causing the Run 2 Grafana panel `Judge Duration p50 / p95` to plateau artificially at `30s`. This was fixed in `ded357b` (`LeetKobMetrics.java`) and verified in Run 3 below (the panel now rises well above `30s`).
- **Run ID:** `54704e7c`
- **Target URL:** `https://leetkob.duckdns.org`
- **Target Commit / Tag:** [`9a89a03`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/9a89a03) (`pa5`, deployed `2026-12-19T08:27:07.000Z`) — includes worker concurrency & transaction optimization commit [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) (merged in PR #46 [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb)) and active-worker observability metric commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9) (merged in PR #47 [`9a89a03`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/9a89a03)).
- **Lab & Accounts:** `Lab 99` (`1` Hard Rule `C1`, `1` Semantic Rule `C2`, `cost_cap_usd = 5.00`), `80` distinct student accounts (`load-stu-01@leetkob.edu` .. `load-stu-80@leetkob.edu`), full C++ Docker Sandbox (`M1–M9`) enabled, `LEETKOB_WORKER_CONCURRENCY=4`.
- **Exact Command Executed (no mounts, network-only container):**
  ```sh
  docker build -t leetkob-load ./load
  docker run --rm \
    -e BASE_URL="https://leetkob.duckdns.org" \
    -e LAB_ID="99" \
    -e STUDENT_PASSWORD="LoadTest@123" \
    -e TA_EMAIL="load-ta@leetkob.edu" \
    -e TA_PASSWORD="LoadTa@123" \
    leetkob-load
  ```

### Script Output (Run 2)

```text
============================================================
LeeTKOB PA#5 — 80-Submission Concurrent Load Test
============================================================
Run ID       : 54704e7c
Started At   : 2026-12-20T12:47:47.390Z
Base URL     : https://leetkob.duckdns.org
Lab ID       : 99
Students     : 80 (load-stu-01..80@leetkob.edu)
Timeout      : 900s

Target Version: {"commit":"9a89a03","tag":"pa5","deployedAt":"2026-12-19T08:27:07.000Z"}
[1/4] Authenticating TA (load-ta@leetkob.edu) and 80 student accounts...
Authenticated 80/80 distinct student accounts.
[2/4] Firing 80 concurrent submissions (target <= 10s)...
Burst complete in 2.75s (2745ms) — accepted=80/80, failed=0, 429_retries=0, 5xx=0.
[3/4] Waiting for 80 submissions to reach final judge result...
  [3.4s] Finalized: 0/80
  [15.1s] Finalized: 7/80
  [25.9s] Finalized: 8/80
  [36.6s] Finalized: 8/80
  [47.2s] Finalized: 8/80
  [57.9s] Finalized: 8/80
  [68.6s] Finalized: 10/80
  [79.3s] Finalized: 18/80
  [90.2s] Finalized: 18/80
  [100.8s] Finalized: 18/80
  [111.5s] Finalized: 18/80
  [122.1s] Finalized: 18/80
  [132.7s] Finalized: 18/80
  [143.4s] Finalized: 27/80
  [154.1s] Finalized: 28/80
  [164.8s] Finalized: 28/80
  [175.7s] Finalized: 28/80
  [186.3s] Finalized: 28/80
  [197.0s] Finalized: 34/80
  [207.5s] Finalized: 36/80
  [218.2s] Finalized: 37/80
  [228.8s] Finalized: 39/80
  [239.4s] Finalized: 40/80
  [249.9s] Finalized: 42/80
  [260.5s] Finalized: 43/80
  [271.3s] Finalized: 45/80
  [281.9s] Finalized: 46/80
  [292.5s] Finalized: 48/80
  [303.1s] Finalized: 49/80
  [313.7s] Finalized: 51/80
  [324.3s] Finalized: 53/80
  [334.9s] Finalized: 54/80
  [345.5s] Finalized: 56/80
  [356.1s] Finalized: 57/80
  [366.7s] Finalized: 59/80
  [377.3s] Finalized: 60/80
  [388.1s] Finalized: 62/80
  [398.7s] Finalized: 63/80
  [409.2s] Finalized: 65/80
  [419.8s] Finalized: 66/80
  [430.4s] Finalized: 68/80
  [441.0s] Finalized: 69/80
  [451.7s] Finalized: 71/80
  [462.2s] Finalized: 72/80
  [472.9s] Finalized: 74/80
  [483.5s] Finalized: 75/80
  [494.1s] Finalized: 77/80
  [504.7s] Finalized: 78/80
[4/4] Collecting post-run metrics (duplicates, LLM calls, cost)...

==================== LOAD TEST SUMMARY ====================
Submissions sent          : 80 in 2.75s (2745ms)
Submissions accepted      : 80/80
Reached final result      : 80/80 {"AC":80}
Failed submissions        : 0 {}
429 retries / 5xx count   : 0 retries / 0 5xx
Created twice (duplicates): 0
Latency (client) p50/p95  : p50=235.00s (235004ms) | p95=487.62s (487619ms)
Latency (server) p50/p95  : p50=231.06s (231065ms) | p95=484.10s (484101ms)
Queue drain time          : 515.16s (515157ms)
Reached model             : 80 (cost-cap skipped: 0, model-off skipped: 0)
Model calls cost (USD)    : delta=$0.016443 (before=$0.033005, after=$0.049448, cap=$5)
===========================================================

LOAD TEST RESULT: PASSED (80/80 finalized within limits, 0 duplicates, 0 5xx).
```

### Before vs After Optimization Comparison

| Metric | Run 1 (`0a6e149` — Single-Threaded) | Run 2 (`9a89a03` — 4-Thread Pool `157f07a`) | Improvement / Status |
| :--- | :---: | :---: | :--- |
| Burst send duration (`<= 10s`) | `1.90s` (`80/80` accepted) | `2.75s` (`80/80` accepted) | **PASS** (`<= 10s`) |
| Finalized submissions (`<= 15m`) | `80/80` (`AC: 80`) | `80/80` (`AC: 80`) | **PASS** (`100%`) |
| Failed / `429` retries / `5xx` / Duplicates | `0` / `0` / `0` / `0` | `0` / `0` / `0` / `0` | **PASS** (0 errors, 0 duplicates) |
| Client latency `p50` / `p95` | `258.26s` / `548.01s` | **`235.00s` / `487.62s`** | **-9.0% p50 / -11.0% p95 (`-60.39s`)** |
| Server latency `p50` / `p95` | `256.93s` / `545.15s` | **`231.06s` / `484.10s`** | **-10.1% p50 / -11.2% p95 (`-61.05s`)** |
| Queue drain time | `579.23s` (`9m 39s`) | **`515.16s` (`8m 35s`)** | **-11.1% (`-64.07s` faster)** |
| Reached LLM model / Cost-cap `unsure` | `80` / `0` | **`80` / `0`** | **0 submissions skipped or forced to `unsure`** |
| Model call cost (`delta USD`) | `$0.016400` | **`$0.016443`** | Far below `$5.00` lab cost cap (`0.33%` of cap) |

### Optimization Summary & Cost-Cap / `unsure` Verification

1. **Optimization Applied ([`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a)):**
   - Replaced the single-threaded `JudgeWorker` loop with a configurable multi-threaded `FOR UPDATE SKIP LOCKED` pool (`LEETKOB_WORKER_CONCURRENCY=4` in `docker-compose.prod.yml`), keeping all 9 Docker C++ Sandbox isolation flags (`M1–M9`) and `exact-once` (`Q1`) guarantees intact.
   - Moved `ConstraintCheckPipeline.check(...)` (hard rules + synchronous Groq LLM HTTP call) outside the SQL transaction so HikariCP database connections are never held while waiting on upstream Groq TPM pacing.
   - Result: Eliminated `~64.07s` of sequential sandbox compilation/execution overhead across the 80-submission burst (`579.23s → 515.16s`, `p95` improved by `60.39s`). The remaining ~8.5 minutes is the irreducible upstream Groq Free Tier (~8,000 TPM) token budget floor for ~80,000 total tokens across 80 submissions.
2. **Cost Cap & `unsure` Behavior:**
   - Configured lab cost cap for `Lab 99` is `$5.00`. Total run delta was **`$0.016443`** (`before=$0.033005`, `after=$0.049448`), leaving >99% headroom.
   - **`0` submissions** were skipped by the cost cap (`costCapTriggeredSubmissions = 0`, `modelOffSubmissions = 0`) and **`0` review items** from this run were forced to `unsure` due to cost cap (`reviewQueueUnsureCount = 0`).

### Grafana Cloud Dashboard Screenshots (Captured Live During & After Run 2)

#### 1. Live Mid-Run Snapshot (Queue Actively Draining, `HTTP Errors = 0`, `Judge Duration p50/p95` shown at `30s` because of the histogram cap described above, not the real latency)
![Grafana Dashboard Mid-Run Snapshot](screenshots/run2-dashboard-midrun.png)

#### 2. Post-Run Full Curve — HTTP Request Rate, HTTP Errors (`0 req/s`), Judge Duration vs 60s SLO
![Grafana Dashboard Post-Run Top Panels](screenshots/run2-dashboard-top.png)

#### 3. Post-Run Full Curve — Judge Queue Depth (Spike to ~76 & Clean Drain to `0`) & Age of Oldest Queued Job
![Grafana Dashboard Post-Run Queue Panels](screenshots/run2-dashboard-queue.png)

#### 4. Post-Run Full Curve — LLM Calls (`0` Error / `0` Timeout), LLM Latency & Share of Unsure Verdicts
![Grafana Dashboard Post-Run LLM Panels](screenshots/run2-dashboard-llm.png)

#### 5. Post-Run Full Curve — LLM Spend vs Configured Cost Cap (`$5.00` Lab Cap / Cumulative Cap)
![Grafana Dashboard Post-Run Spend Panel](screenshots/run2-dashboard-spend.png)

---

## Run 3 — Final Verification on `ded357b` (Server-Clock Sync, True DB Duplicate Check & Uncapped `p95 > 30s` Histogram)

- **Date & Time (Server Clock, `0s` drift):** `2026-12-22T15:58:48.577Z` → `2026-12-22T16:07:31.120Z` (`22:58:48` – `23:07:31 ICT`)
- **Run ID:** `53e1f7a0`
- **Target URL:** `https://leetkob.duckdns.org`
- **Target Commit / Tag:** [`ded357b`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ded357b) (`pa5`, deployed `2026-12-22T15:36:05.000Z`) — includes `157f07a` (4-thread `SKIP LOCKED` worker pool + LLM outside DB transaction), `45715f9` (early queue-saturation detection), and `ded357b` (uncapped `leetkob_judge_duration_seconds` SLO histogram buckets up to `20 min` / `1200s`, true DB row-delta duplicate check & server clock check in `load/load-test.mjs`).
- **Lab & Accounts:** `Lab 99` (`1` Hard Rule `C1`, `1` Semantic Rule `C2`, `cost_cap_usd = 5.00`), `80` distinct student accounts (`load-stu-01@leetkob.edu` .. `load-stu-80@leetkob.edu`), full C++ Docker Sandbox (`M1–M9`) enabled, `LEETKOB_WORKER_CONCURRENCY=4`.
- **Exact Command Executed (no mounts, network-only container):**
  ```sh
  docker build -t leetkob-load ./load
  docker run --rm \
    -e BASE_URL="https://leetkob.duckdns.org" \
    -e LAB_ID="99" \
    -e STUDENT_PASSWORD="LoadTest@123" \
    -e TA_EMAIL="load-ta@leetkob.edu" \
    -e TA_PASSWORD="LoadTa@123" \
    leetkob-load
  ```

### Script Output (Run 3)

```text
============================================================
LeeTKOB PA#5 — 80-Submission Concurrent Load Test
============================================================
Run ID       : 53e1f7a0
Started At   : 2026-12-22T15:58:48.404Z
Base URL     : https://leetkob.duckdns.org
Lab ID       : 99
Students     : 80 (load-stu-01..80@leetkob.edu)
Timeout      : 900s

Server clock : 2026-12-22T15:58:49.000Z (this machine is off by -0s)
Target Version: {"commit":"ded357b","tag":"pa5","deployedAt":"2026-12-22T15:36:05.000Z"}
[1/4] Authenticating TA (load-ta@leetkob.edu) and 80 student accounts...
Authenticated 80/80 distinct student accounts.
[2/4] Firing 80 concurrent submissions (target <= 10s)...
Burst complete in 3.58s (3583ms) — accepted=80/80, failed=0, 429_retries=0, 5xx=0.
[3/4] Waiting for 80 submissions to reach final judge result...
  [3.9s] Finalized: 0/80
  [16.0s] Finalized: 7/80
  [26.8s] Finalized: 7/80
  [37.6s] Finalized: 7/80
  [48.5s] Finalized: 7/80
  [59.4s] Finalized: 9/80
  [71.3s] Finalized: 17/80
  [82.1s] Finalized: 18/80
  [92.9s] Finalized: 20/80
  [103.7s] Finalized: 21/80
  [114.4s] Finalized: 23/80
  [125.5s] Finalized: 24/80
  [137.3s] Finalized: 26/80
  [148.1s] Finalized: 27/80
  [158.8s] Finalized: 29/80
  [169.6s] Finalized: 30/80
  [180.3s] Finalized: 32/80
  [191.1s] Finalized: 34/80
  [201.8s] Finalized: 35/80
  [212.6s] Finalized: 37/80
  [223.4s] Finalized: 38/80
  [234.1s] Finalized: 40/80
  [244.9s] Finalized: 41/80
  [255.7s] Finalized: 43/80
  [266.4s] Finalized: 44/80
  [277.2s] Finalized: 46/80
  [287.9s] Finalized: 47/80
  [298.6s] Finalized: 49/80
  [309.5s] Finalized: 50/80
  [320.2s] Finalized: 52/80
  [330.9s] Finalized: 53/80
  [341.7s] Finalized: 55/80
  [352.5s] Finalized: 57/80
  [363.3s] Finalized: 58/80
  [374.0s] Finalized: 59/80
  [384.7s] Finalized: 61/80
  [395.4s] Finalized: 63/80
  [406.1s] Finalized: 65/80
  [416.9s] Finalized: 67/80
  [427.9s] Finalized: 68/80
  [438.6s] Finalized: 69/80
  [449.3s] Finalized: 71/80
  [460.1s] Finalized: 73/80
  [470.8s] Finalized: 74/80
  [481.6s] Finalized: 76/80
  [492.4s] Finalized: 77/80
  [503.1s] Finalized: 79/80
[4/4] Collecting post-run metrics (duplicates, LLM calls, cost)...

==================== LOAD TEST SUMMARY ====================
Submissions sent          : 80 in 3.58s (3583ms)
Submissions accepted      : 80/80
Reached final result      : 80/80 {"AC":80}
Failed submissions        : 0 {}
429 retries / 5xx count   : 0 retries / 0 5xx
Created twice (duplicates): 0 (new rows in lab: 80)
Started (server clock)    : 2026-12-22T15:58:48.577Z
Latency (client) p50/p95  : p50=233.94s (233945ms) | p95=481.45s (481448ms)
Latency (server) p50/p95  : p50=230.19s (230195ms) | p95=477.10s (477098ms)
Queue drain time          : 509.36s (509360ms)
Reached model             : 80 (cost-cap skipped: 0, model-off skipped: 0)
Model calls cost (USD)    : delta=$0.016450 (before=$0.049448, after=$0.065898, cap=$5)
===========================================================

LOAD TEST RESULT: PASSED (80/80 finalized within limits, 0 duplicates, 0 5xx).
```

### Summary Comparison Across All Logged Runs

| Metric | Run 1 (`0a6e149` — 1 Worker) | Run 2 (`9a89a03` — 4 Workers `157f07a`) | Run 3 (`ded357b` — 4 Workers + Fixed `p95` & Dup Check) |
| :--- | :---: | :---: | :---: |
| Date (ICT / UTC+7) | `2026-12-16 22:18` | `2026-12-20 19:40` *(server)* | **`2026-12-22 22:58` (`0s` drift)** |
| Burst send duration (`<= 10s`) | `1.90s` (`80/80`) | `2.75s` (`80/80`) | **`3.58s` (`80/80`)** |
| Finalized (`<= 15m`) | `80/80` (`AC: 80`) | `80/80` (`AC: 80`) | **`80/80` (`AC: 80`)** |
| Failed / `429` / `5xx` / Duplicates | `0 / 0 / 0 / 0` | `0 / 0 / 0 / 0` | **`0 / 0 / 0 / 0` (`new rows: 80`)** |
| Client latency `p50` / `p95` | `258.26s` / `548.01s` | `235.00s` / `487.62s` | **`233.94s` / `481.45s` (-12.1% p95)** |
| Server latency `p50` / `p95` | `256.93s` / `545.15s` | `231.06s` / `484.10s` | **`230.19s` / `477.10s` (-12.5% p95)** |
| Queue drain time | `579.23s` (`9m 39s`) | `515.16s` (`8m 35s`) | **`509.36s` (`8m 29s`, `-69.87s` vs Run 1)** |
| Grafana `Judge Duration p95` | Capped at `30s` *(bug)* | Capped at `30s` *(bug)* | **Peaks at `≈ 8.7 mins`, no longer capped** *(see note)* |
| Grafana SLO Alert `Firing` (ICT) | `22:21:20` | `19:43:20` | **`23:01:20`** |
| Model calls / Cost-cap `unsure` | `80` / `0` | `80` / `0` | **`80` / `0`** |
| Model cost (`delta USD`) | `$0.016400` | `$0.016443` | **`$0.016450` (`0.33%` of `$5.00` cap)** |

> **Two different p95 values in Run 3:** the measured p95 over all 80 submissions is **`477.10s` (server)** / **`481.45s` (client)**. The Grafana panel peaks at **`≈ 8.7 mins`** because `histogram_quantile` interpolates inside histogram buckets and uses only the last 5 minutes of finished jobs, which were the slowest ones. Use the measured values when comparing runs.

### Grafana Cloud Screenshots (Run 3 — `ded357b`, Uncapped `p95 > 30s` & Alert History)

#### 1. Mid-Run Dashboard — Queue Full & Draining (`~71 → 56` jobs, `p95 = 1.70 mins > 60s SLO`, `HTTP Errors = 0`)
![Run 3 Mid-Run Dashboard Queue Full](screenshots/run3-dashboard-midrun-queue-full.png)

#### 2. Post-Drain Dashboard (Upper 5 Panels) — Linear Queue Drain to `0` & Uncapped `Judge Duration p95 ≈ 8.7 mins`
![Run 3 Post-Drain Upper Panels p95 > 30s](screenshots/run3-dashboard-postdrain-upper-p95.png)

#### 3. Post-Drain Dashboard (Lower 4 Panels) — LLM Calls (`0` Error / `0` Timeout), Latency, Unsure Share (`5.08%`), Spend vs Cap
![Run 3 Post-Drain Lower Panels LLM](screenshots/run3-dashboard-postdrain-lower-llm.png)

#### 4. SLO Alert State History (`2026-12-22 23:01:20` & `2026-12-20 19:43:20` ICT Firing)
![Grafana SLO Alert Firing History 2026-12-22 and 2026-12-20](screenshots/alert-history-firing-2026-12-22-and-20.png)

#### 5. SLO Alert State History (`2026-12-17 16:37:20` & `2026-12-16 22:21:20` ICT Firing)
![Grafana SLO Alert Firing History 2026-12-17 and 2026-12-16](screenshots/alert-history-firing-2026-12-17-and-16.png)
