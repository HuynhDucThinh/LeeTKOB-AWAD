# Incident Post-Mortem: Judge Worker Queue Saturation & LLM TPM Throttling During 80-Submission Burst

- **Date:** 2026-12-16
- **Incident ID:** `INC-2026-12-16-01`
- **Environment:** Production (`https://leetkob.duckdns.org`, commit `0a6e149`) during baseline 80-submission load test (Run ID `01b5a2b5`)
- **Author:** Trà Văn Sỹ (`23120197`)
- **Status:** Mitigated (worker fix merged in [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) / PR #46 [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb); detection follow-up completed in [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9))

---

## 1. Summary

During the baseline 80-submission concurrent load test on `https://leetkob.duckdns.org` (`2026-12-16T15:18:45Z`), the API accepted all 80 submissions in `1.90s` with zero errors, but the judge queue saturated and took **`579.23s` (~9m 39s)** to drain, pushing p95 submission-to-verdict latency to **`548.01s`** and breaching our `60s` SLO. The incident was caused by a single-threaded `JudgeWorker` running external LLM calls inside a database transaction while Groq's Free Tier (~8,000 TPM) throttled every 8–9 submissions. We mitigated the worker bottleneck by enabling a multi-threaded `FOR UPDATE SKIP LOCKED` worker pool and moving LLM constraint checks outside DB transactions (`157f07a`), and added an earlier queue-saturation detection metric and alert (`45715f9`).

---

## 2. Impact

- **Who was affected:** All **80 distinct student accounts** (`load-stu-01@leetkob.edu` through `load-stu-80@leetkob.edu`) submitting concurrently to `Lab 99` (`1` Hard Rule `C1` + `1` Semantic Rule `C2`, full C++ Docker Sandbox `M1–M9` enabled).
- **Duration:** **`579.23 seconds` (`9m 39s`)** from burst start (`2026-12-16T15:18:45.380Z`) until the 80th job finished (`2026-12-16T15:28:24Z`, summary completed `15:28:37.776Z`). The `60s` SLO was breached for **`~519 seconds` (~8m 39s)**.
- **Severity & User Experience:**
  - `80/80` submissions were accepted (`0` failed, `0` HTTP `429`, `0` HTTP `5xx`, `0` duplicates).
  - `80/80` submissions reached a final `AC` judge result (`p50 = 258.26s`, `p95 = 548.01s`), with `$0.016400` total Groq LLM spend (well under the `$5.00` lab cost cap).
  - Students waiting on the real-time status page experienced up to ~9.5 minutes of `queued` delay instead of the target `<= 60s`.
- **Were any marks wrong at any point?** **No (`0` wrong marks).** No submission was lost, duplicated, or auto-deducted; every verdict passed through the Review Queue human gate unchanged.

---

## 3. Timeline

All timestamps are listed in **UTC** (with **ICT / UTC+7** in parentheses) and linked to verifiable repository commits, load-test logs, or alert definitions.

| Time (UTC / ICT) | Event | Evidence |
| :--- | :--- | :--- |
| `2026-12-16 13:48:47Z` (`20:48:47 ICT`) | Production deployment updated to commit `0a6e149` (`pa5`) on `https://leetkob.duckdns.org` with single-threaded `JudgeWorker` (`1` loop thread) and Grafana Alloy observability enabled. | Commit [`0a6e149`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/0a6e149) · `/v1/version` output recorded in [`load/RESULT.md`](../../load/RESULT.md#L33) |
| `2026-12-16 15:18:45Z` (`22:18:45 ICT`) | Baseline 80-submission load test (Run `01b5a2b5`) starts against `Lab 99`; all `80/80` submissions are accepted in `1.90s` (`1904ms`, `0` failed, `0` 5xx). `leetkob_queue_depth` spikes to `80`. | [`load/RESULT.md`](../../load/RESULT.md#L25-L37) (`Burst complete in 1.90s — accepted=80/80`) |
| `2026-12-16 15:19:09Z` – `15:19:51Z` (`22:19:09` – `22:19:51 ICT`) | **First visible stall:** Finalized count freezes at `9/80` for `42.3s` (`[23.6s]` to `[65.9s]`) as Groq `openai/gpt-oss-120b` Free Tier (~8,000 TPM) exhausts its 1-minute token window and `GroqLlmClient` enters proactive TPM pacing. | [`load/RESULT.md`](../../load/RESULT.md#L40-L44) (`[23.6s] Finalized: 9/80` ... `[65.9s] Finalized: 9/80`) |
| `2026-12-16 15:19:45Z` (`22:19:45 ICT`) | `leetkob_queue_oldest_job_age_seconds` crosses the **`60s` SLO threshold** (`71` jobs still waiting in `judge_jobs`); Grafana Cloud SLO alert enters `Pending` state (`for: 1m`). | Alert rule `LeeTKOB Judge Latency SLO Breach (>60s)` in [`deploy/observability/slo-alert-rules.yaml`](../../deploy/observability/slo-alert-rules.yaml#L17-L50) |
| `2026-12-16 15:20:45Z` (`22:20:45 ICT`) | **SLO Alert Fires:** After 60 seconds above threshold, Grafana Cloud alert `LeeTKOB Judge Latency SLO Breach (>60s)` transitions to `Firing` (`Finalized: 17/80`, oldest queued job age `~120s`). | [`load/RESULT.md`](../../load/RESULT.md#L47-L50) & [`load/RESULT.md`](../../load/RESULT.md#L118) (`breaching the 60s SLO and firing the Grafana Cloud SLO alert`) |
| `2026-12-16 15:28:24Z` (`22:28:24 ICT`) | Queue finishes draining `80/80` submissions (`Queue drain time: 579.23s`, `p50=258.26s`, `p95=548.01s`, `LLM cost=$0.016400`). `leetkob_queue_depth` and `leetkob_queue_oldest_job_age_seconds` return to `0`, resolving the SLO alert. | [`load/RESULT.md`](../../load/RESULT.md#L97-L109) (`LOAD TEST SUMMARY`) |
| `2026-12-16 15:33:24Z` (`22:33:24 ICT`) | Baseline run output and bottleneck analysis committed to repository. | Commit [`e3d1a17`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/e3d1a17) (`docs(load): record baseline 80-submission load test run and bottleneck analysis`) |
| `2026-12-16 15:44:00Z` (`22:44:00 ICT`) | Engineering fix committed: multi-threaded `FOR UPDATE SKIP LOCKED` worker pool (`LEETKOB_WORKER_CONCURRENCY=4`) and decoupling LLM calls from DB transactions. | Commit [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) (`perf(worker): enable multi-threaded SKIP LOCKED worker pool and move LLM check outside DB transaction`) |
| `2026-12-17 09:25:54Z` (`16:25:54 ICT`) | PR #46 containing the baseline report and worker optimization fix passes all CI quality gates and is merged to `main`. | Merge commit [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb) (PR #46) |
| `2026-12-19 07:21Z` (`14:21 ICT`) | Detection follow-up implemented: added `leetkob_worker_active_jobs` Prometheus gauge, integration test, dashboard panel update, and 30s early queue-saturation alert rule. | Commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9) (`feat(observability): add worker active-jobs metric and early queue-saturation alert rule`) |

---

## 4. Detection

- **How we found out:** We observed the stall in two places simultaneously:
  1. Live progress output from `load/load-test.mjs` showing finalized count stuck at `9/80` (`23.6s` → `65.9s`), `17/80` (`87.0s` → `128.8s`), and `25/80` (`149.7s` → `181.0s`).
  2. Our Criterion 3 Grafana Cloud Dashboard (`LeeTKOB — Production Observability (PA#5)`) showing `leetkob_queue_depth` pinned near `80` and `leetkob_queue_oldest_job_age_seconds` climbing past `60s`, followed by the SLO alert `LeeTKOB Judge Latency SLO Breach (>60s)` firing.
- **Time to detect:** The SLO alert fired **`~120 seconds`** after burst start (`60s` for `oldest_job_age` to exceed `60s` + `60s` pending period `for: 1m`).
- **Would our Criterion 3 alert catch it today?** **Yes.** Both the original SLO alert (`LeeTKOB Judge Latency SLO Breach (>60s)`) and our newly added early-warning rule (`LeeTKOB Queue Saturation Early Warning (>20 queued)` in [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9)) catch this automatically—with the new rule cutting detection latency from `~120s` down to **`~30s`** while `leetkob_worker_active_jobs` immediately distinguishes worker starvation from upstream LLM throttling.

---

## 5. Root Cause

Two interacting mechanisms caused the `579.23s` drain time:

1. **Single-threaded `JudgeWorker` + LLM I/O inside DB Transaction (Primary architectural bottleneck):**
   - Prior to commit `157f07a`, [`JudgeWorker.java`](../../backend/src/main/java/com/leetkob/worker/JudgeWorker.java) spawned a single background thread (`judge-worker-loop`) that claimed and processed **only 1 job at a time**.
   - Worse, `completeJob()` invoked `evaluateAndPersistConstraints()`—which executes synchronous HTTP calls to Groq (`GroqLlmClient`)—**inside Transaction 2 (`transactionTemplate.execute`)**. Whenever `GroqLlmClient` paused `31–42s` for rate-limit pacing, the single worker thread was completely blocked AND held a HikariCP database connection open, preventing any of the remaining 70+ queued submissions from even compiling or running in the C++ Docker Sandbox (`M1–M9`).
2. **Upstream Groq Free Tier TPM Quota (~8,000 Tokens/Minute):**
   - Each semantic constraint check on `Lab 99` (`openai/gpt-oss-120b`) consumed `~1,000` tokens. An 80-submission burst required `~80,000` tokens across ~10 one-minute TPM windows.
   - Because `GroqLlmClient`'s adaptive TPM pacing (`A26`) correctly avoided HTTP `429` failures by sleeping until `x-ratelimit-reset-tokens`, `0` submissions failed—but without parallel sandbox execution, C++ compile/run time stacked serially on top of every TPM wait window.

---

## 6. Fix

- **Commit / Pull Request:** [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) (`perf(worker): enable multi-threaded SKIP LOCKED worker pool and move LLM check outside DB transaction`), merged via PR #46 ([`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb)).
- **What changed:**
  1. Replaced the single worker thread in `JudgeWorker` with a configurable fixed worker pool (`leetkob.worker.concurrency`, set to `LEETKOB_WORKER_CONCURRENCY=4` in `docker-compose.prod.yml`) where each worker thread safely claims distinct rows via PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` (preserving `Q1` exact-once guarantees and all `M1–M9` Docker Sandbox flags unchanged).
  2. Moved `ConstraintCheckPipeline.check(...)` (hard rules + Groq LLM HTTP calls) **outside** the SQL transaction so DB connections are released immediately after reading constraints/budget and re-acquired only for the fast atomic verdict write.
- **How we verified it worked:**
  - Automated verification: All 5 quality gates (`npm run check`: `sec:scan`, `lint`, `format:check`, `typecheck`, and full JUnit suite including `JudgeWorkerExactOnceTest` and `TracingPropagationUnitTest`) + Sandbox `M1–M9` tests passed on PR #46 (`fe025fb`).
  - Production verification: Redeployed to `https://leetkob.duckdns.org` for Run 2 (`80/80` post-optimization load test in [`load/RESULT.md`](../../load/RESULT.md)) to measure end-to-end improvement in `p50`/`p95` and confirm parallel sandbox execution while keeping `0` duplicates and `0` 5xx.

---

## 7. Follow-up

| # | Action | Category | Owner | Status | Evidence / Link |
| :-: | :--- | :--- | :--- | :-: | :--- |
| 1 | Add `leetkob_worker_active_jobs` Prometheus gauge + integration test assertion + Dashboard panel + `LeeTKOB Queue Saturation Early Warning (>20 queued for 30s)` alert rule to cut detection time from `~120s` to `~30s`. | **Detection** | Trà Văn Sỹ (`23120197`) | **Done** | Commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9) · [`LeetKobMetrics.java`](../../backend/src/main/java/com/leetkob/observability/metrics/LeetKobMetrics.java) · [`slo-alert-rules.yaml`](../../deploy/observability/slo-alert-rules.yaml) |
| 2 | Run post-optimization 80-submission load test (Run 2) against deployed `157f07a`, attach live Grafana Dashboard screenshot, and record before/after metrics in `load/RESULT.md`. | **Verification** | Huỳnh Đức Thịnh (`23120199`) | **In Progress** | [`load/RESULT.md`](../../load/RESULT.md#L121-L124) |
| 3 | Import updated `dashboard-leetkob-pa5.json` and `LeeTKOB Queue Saturation Early Warning` rule into Grafana Cloud production workspace and verify read-only `Viewer` access for `ACCESS.md`. | **Operations** | Trà Văn Sỹ (`23120197`) | **In Progress** | [`deploy/observability/README.md`](../../deploy/observability/README.md) |
| 4 | Evaluate upgrading from Groq Free Tier (~8,000 TPM) to a higher-TPM tier or adding a secondary OpenAI-compatible fallback endpoint if class cohorts grow beyond 80 concurrent students. | **Capacity** | Trà Văn Sỹ (`23120197`) | **Planned** | Tracked for post-course scaling (`PA#6`) |
