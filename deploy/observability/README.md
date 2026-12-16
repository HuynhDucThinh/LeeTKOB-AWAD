# LeeTKOB Observability Stack (Grafana Cloud + Grafana Alloy)

## 1. Architecture
- **VPS (`leetkob-alloy`, 128 MB RAM limit):** A single lightweight Grafana Alloy container runs inside `leetkob-net` and collects:
  - **Metrics:** Scrapes `/actuator/prometheus` on `leetkob-api` (port `8080`) and `leetkob-worker` (port `8081`) every `15s` → pushes to Grafana Cloud Prometheus (Mimir).
  - **Logs:** Reads structured JSON logs from Docker containers `leetkob-api` and `leetkob-worker`, parses `level`, `service`, `submissionId`, `traceId` → pushes to Grafana Cloud Loki.
  - **Traces:** Receives OTLP/HTTP spans on `http://leetkob-alloy:4318/v1/traces` from `leetkob-api` and `leetkob-worker` → pushes to Grafana Cloud Tempo.
- **Zero Public Exposure of `/actuator/prometheus`:** `deploy/caddy/Caddyfile` only proxies `/v1/*`, `/api/*`, and the SPA; metrics and OTLP ports stay strictly private inside `leetkob-net`.

## 2. Required Environment Variables (VPS `~/leetkob/.env`)
```env
OTEL_EXPORTER_OTLP_ENDPOINT=http://leetkob-alloy:4318
GRAFANA_CLOUD_PROM_URL=https://prometheus-prod-xx.grafana.net/api/prom/push
GRAFANA_CLOUD_PROM_USER=<prometheus-user-id>
GRAFANA_CLOUD_LOKI_URL=https://logs-prod-xxx.grafana.net/loki/api/v1/push
GRAFANA_CLOUD_LOKI_USER=<loki-user-id>
GRAFANA_CLOUD_OTLP_ENDPOINT=https://otlp-gateway-prod-xx.grafana.net/otlp
GRAFANA_CLOUD_INSTANCE_ID=<grafana-cloud-instance-id>
GRAFANA_CLOUD_API_KEY=<access-policy-token-with-metrics-logs-traces-write>
```

## 3. Importing Dashboard & SLO Alert
1. **Dashboard:** In Grafana Cloud → **Dashboards → New → Import** → upload `deploy/observability/dashboard-leetkob-pa5.json` and select your `grafanacloud-*-prom` datasource.
2. **SLO Alert Rule:** In Grafana Cloud → **Alerting → Alert rules → New alert rule**:
   - Name: `LeeTKOB Judge Latency SLO Breach (>60s)`
   - PromQL query: `(histogram_quantile(0.95, sum(rate(leetkob_judge_duration_seconds_bucket[5m])) by (le)) > 60) or (max(leetkob_queue_oldest_job_age_seconds) > 60)`
   - Condition: `IS ABOVE 60`, Evaluation: every `30s`, Pending period (`for`): `1m`.
3. **Read-Only Access for Grading (`ACCESS.md`):**
   - In Grafana Cloud → **Administration → Users and access → Users → Invite**, create a dedicated grading account with role **`Viewer`** (read-only) and record its credentials only in local `ACCESS.md` (gitignored, never committed).

## 4. Verifying by One `submissionId`
1. **Logs (Explore → Loki):**
   ```logql
   {service=~"leetkob-.*"} | submissionId="<SUBMISSION_ID>"
   ```
2. **Trace (Explore → Tempo):**
   - Copy `traceId` from any log line above and open it in Tempo to inspect the connected trace:
     `http_submit` → `queue_wait` → `worker_claim` → `sandbox_execute` → `hard_rules` → `llm_call` (`llm.model`, `llm.tokens.prompt`, `llm.tokens.completion`, `llm.cost_usd`) → `save_verdict`.
