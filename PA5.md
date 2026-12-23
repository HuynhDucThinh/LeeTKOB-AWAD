# Bàn giao Cột mốc `PA#5` — Final Build, Running and Observed (`PA5.md`)

- **Môn học:** CSC13114 — Lập trình Web Nâng cao (Năm học 2026–2027)
- **Mã nhóm:** `23120197-23120199-23120228` (`Trà Văn Sỹ` · `Huỳnh Đức Thịnh` · `Lê Trung Thành Đạt`)
- **Repository công khai:** <https://github.com/HuynhDucThinh/LeeTKOB-AWAD>
- **Báo cáo Tự đánh giá:** [`SELF_ASSESSMENT_REPORT.md`](SELF_ASSESSMENT_REPORT.md)
- **Nhật ký AI:** [`AI-LOG.md`](AI-LOG.md)

---

## 1. Public Deployment & `/v1/version`

- **Public HTTPS URL:** <https://leetkob.duckdns.org>
- **Version Endpoint:** <https://leetkob.duckdns.org/v1/version> (trả về JSON gồm `commit`, `tag`, `deployedAt`; đồng thời mã commit ngắn gọn hiển thị ở footer trên mọi trang của giao diện web qua [`VersionFooter.tsx`](frontend/src/components/common/VersionFooter.tsx)).
- **Thông tin đăng nhập chấm bài:** Xem tệp `ACCESS.md` đi kèm trong gói `.zip` nộp bài (được `.gitignore` và tuyệt đối không commit lên Git).

---

## 2. Hướng dẫn Deploy 1 lệnh, Bản đồ Cấu hình Môi trường & Rollback

### 2.1. Deploy 1 lệnh

Trên máy chủ VPS tại thư mục chứa mã nguồn (`~/leetkob`, đã có `.env` production):

```sh
./scripts/deploy.sh <IMAGE_TAG> pa5
```

Script [`scripts/deploy.sh`](scripts/deploy.sh) tự động:
1. Lưu `IMAGE_TAG` hiện tại vào `.prev_image_tag` để phục vụ rollback nhanh.
2. Cập nhật `IMAGE_TAG`, `LEETKOB_VERSION_COMMIT`, `LEETKOB_VERSION_TAG`, `LEETKOB_VERSION_DEPLOYED_AT` trong `.env`.
3. Kéo image tương ứng từ GHCR (`leetkob-backend`, `leetkob-frontend`, `leetkob-sandbox`), khởi tạo lại stack bằng [`docker-compose.prod.yml`](docker-compose.prod.yml), kiểm tra & reload nóng Caddy, và probe `https://<domain>/v1/version`.

> Ngoài ra, pipeline CD tự động tại [`.github/workflows/deploy.yml`](.github/workflows/deploy.yml) cũng build, push 3 images lên GHCR và triển khai khi push lên `main` hoặc gắn tag `pa*`.

### 2.2. Vị trí tệp cấu hình các môi trường

| Thành phần / Môi trường | Tệp cấu hình | Ghi chú |
| :--- | :--- | :--- |
| **Local Development (DB + Sandbox)** | [`docker-compose.yml`](docker-compose.yml) | PostgreSQL 16 + build image `leetkob-sandbox:latest` |
| **Production Stack (5+1 services)** | [`docker-compose.prod.yml`](docker-compose.prod.yml) | `leetkob-gateway` (Caddy), `leetkob-frontend`, `leetkob-api`, `leetkob-worker`, `leetkob-postgres`, `leetkob-alloy` |
| **Backend Env Template** | [`backend/.env.example`](backend/.env.example) | Khai báo đầy đủ biến runtime (fail-closed nếu thiếu secret) |
| **Frontend Env Template** | [`frontend/.env.example`](frontend/.env.example) | `VITE_BACKEND_URL`, `VITE_API_BASE_URL`, `VITE_AUTH_API_BASE_URL`, `VITE_GIT_COMMIT` |
| **Edge Gateway & SSE** | [`deploy/caddy/Caddyfile`](deploy/caddy/Caddyfile) | Auto-HTTPS, reverse proxy `/v1/*`, `/api/*`, SPA, tắt buffering cho SSE (`flush_interval -1`) |
| **Observability Collector** | [`deploy/observability/config.alloy`](deploy/observability/config.alloy) | Grafana Alloy thu thập Metrics, Structured JSON Logs & OTLP Traces nội bộ trong `leetkob-net` |

### 2.3. Quy trình Rollback

Để quay lại phiên bản (`IMAGE_TAG`) trước đó trong trường hợp bản phát hành mới gặp sự cố:

```sh
./scripts/rollback.sh <PREVIOUS_IMAGE_TAG>
```

*(Nếu bỏ trống `<PREVIOUS_IMAGE_TAG>`, [`scripts/rollback.sh`](scripts/rollback.sh) tự động đọc tag trước đó từ `.prev_image_tag`, kéo lại image cũ, chạy `docker compose -f docker-compose.prod.yml up -d --remove-orphans`, và kiểm tra `/v1/version` khớp hash phiên bản cũ).*

---

## 3. Các mục FAQ của Product Owner cho Tiêu chí 2 (Publishing, Appeals, Real-time)

Nhóm triển khai và kiểm thử tự động luồng **Human Gate → Publish → Appeals** tuân thủ chặt chẽ [FAQ chính thức của nhóm Product Owners (`tkob-team/LeeTKOB-FAQ`)](https://github.com/tkob-team/LeeTKOB-FAQ/blob/main/FAQ.md):

1. **Phân quyền lớp & Cô lập dữ liệu (`FAQ-01`):** Mỗi TA chỉ quản lý và công bố điểm cho lớp được phân công (`ta_classes`); sinh viên chỉ xem và khiếu nại bài nộp của chính mình. Khi Student 1 thử khiếu nại bài nộp của Student 2 (*Cross-Student Appeal Guard*), API trả về `404 not-found` theo RFC 9457 (không làm rò rỉ sự tồn tại bài nộp của sinh viên khác).
2. **Ẩn kết quả soát ràng buộc trước khi Publish & Chặn phúc khảo sớm (`FAQ-02`, `FAQ-08`, `FAQ-13`):** Trước khi TA bấm **Publish**, sinh viên chỉ thấy trạng thái chấm chức năng (`queued → running → AC/WA/TLE/MLE/RE/CE`) và hoàn toàn không thấy `constraint_verdicts`, `deduction` hay `evidence`. Gửi Appeal trước khi Publish bị chặn ở tầng API với `409 Conflict` (`appeal-before-publish` theo RFC 9457).
3. **Điều kiện Publish, Xác nhận Dòng Bằng chứng & Tính Idempotent (`FAQ-08`, `FAQ-09`, `FAQ-10`, `FAQ-11`, `FAQ-12`):** Mọi `violation`, mọi `unsure` và mẫu ngẫu nhiên `ceil(10%)` bài `pass` phải có quyết định duyệt của TA trước khi Publish (`409 reviews-pending` nếu còn mục chờ). Khi xác nhận vi phạm trong Review Queue ([`TaReviewQueuePage.tsx`](frontend/src/pages/ta/TaReviewQueuePage.tsx), [`CppCodeViewer.tsx`](frontend/src/components/code/CppCodeViewer.tsx)), TA bấm trực tiếp vào số dòng mã nguồn để xác nhận các dòng bằng chứng kèm ghi chú gửi cho sinh viên sau khi công bố. Nhấn Publish nhiều lần là idempotent; không có thao tác huỷ công bố.
4. **Quy tắc Khiếu nại, Bắt buộc Lý do & Lưu Đủ Lịch sử Quyết định (`FAQ-12`, `FAQ-13`, `FAQ-14`):**
   - Sinh viên khiếu nại từng khoản trừ sau khi công bố (`FAQ-13`), bắt buộc có giải thích.
   - Khi TA **Reject** hoặc **Accept**, hệ thống bắt buộc nhập `decisionReason` (cả trên UI [`TaAppealsPage.tsx`](frontend/src/pages/ta/TaAppealsPage.tsx) lẫn API [`AppealServiceImpl.java`](backend/src/main/java/com/leetkob/service/impl/AppealServiceImpl.java)), ghi thêm một bản ghi mới vào bảng chỉ-thêm `appeal_decisions` (`V5__appeal_history_and_decision_evidence.sql`) gồm đủ `status`, `decidedBy`, `decidedAt`, `reason`, `scoreBeforeTenths`, `scoreAfterTenths` và hiển thị toàn bộ lịch sử quyết định qua [`AppealHistory.tsx`](frontend/src/components/common/AppealHistory.tsx) tại cả trang TA lẫn trang sinh viên ([`StudentLabDetailPage.tsx`](frontend/src/pages/student/StudentLabDetailPage.tsx)).
   - Tuân thủ `FAQ-14` + `FAQ-12`: **sinh viên không thể tự mở lại** khiếu nại đã bị bác (mỗi khoản trừ chỉ khiếu nại một lần), nhưng **TA có quyền Reopen & Accept** để tự sửa sai nếu nhận ra mình bác nhầm; thao tác giữ nguyên cả 2 quyết định (`rejected` và `accepted`) trong lịch sử, cập nhật trạng thái `review_items` sang `pass` và hoàn lại phần điểm trừ vào `published_marks` đúng một lần (chống cộng đúp).
5. **Trạng thái chấm Real-time qua SSE:** Luồng SSE (`/v1/submissions/{id}/events`) đi qua Caddy Edge Gateway ([`deploy/caddy/Caddyfile`](deploy/caddy/Caddyfile), cấu hình `flush_interval -1`, `read_timeout 0`, `write_timeout 0`, không nén gzip/zstd) đẩy tức thời sự kiện chuyển đổi `queued → running → final` về trình duyệt sinh viên **không cần reload trang**.

**Hợp đồng API phúc khảo (endpoint, tên lỗi, thứ tự kiểm tra):** [`docs/contract/appeals.md`](docs/contract/appeals.md).

**Tự kiểm tra hai trường hợp bị từ chối** (chạy trong `bash`; mật khẩu Student 1 nằm trong `ACCESS.md`; cả hai yêu cầu đều không ghi dữ liệu):

```sh
BASE=https://leetkob.duckdns.org
read -rsp "Student 1 password: " PASSWORD; echo
TOKEN=$(curl -s "$BASE/api/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"student1@leetkob.edu\",\"password\":\"$PASSWORD\"}" \
  | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')

# 1. Phúc khảo sớm: bài #4 của Student 1 thuộc Lab 5 chưa công bố → 409 appeal-before-publish
curl -i -X POST "$BASE/v1/submissions/4/appeals" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"constraintId":"C1","reason":"Early appeal"}'

# 2. Phúc khảo chéo: bài #278 là của Student 2 → 404 not-found
curl -i -X POST "$BASE/v1/submissions/278/appeals" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"constraintId":"C1","reason":"Cross-student appeal"}'
```

---

## 4. Công cụ Observability (Logs, Metrics, Traces, Alerts)

Hệ thống sử dụng **Grafana Alloy** (`leetkob-alloy`, giới hạn `128M` RAM trong `leetkob-net`) thu thập dữ liệu từ `leetkob-api` và `leetkob-worker` đẩy lên **Grafana Cloud** (Prometheus/Mimir, Loki, Tempo). Endpoint `/actuator/prometheus` không mở công khai qua Caddy mà chỉ truy cập trong mạng nội bộ Docker.

- **Grafana Cloud Portal:** <https://earnestalbacore3314.grafana.net/>
- **Dashboard chính (PA#5 — đủ 9 panels, bao gồm `LLM Spend vs Configured Cost Cap`):** <https://earnestalbacore3314.grafana.net/d/leetkob-pa5-overview/leetkob-e28094-production-observability-pa23-5?from=now-1h&to=now&timezone=browser&refresh=15s>
- **Alerting & State History (SLO Alert đã từng kích hoạt):** <https://earnestalbacore3314.grafana.net/alerting/grafana/ag7flz9x2o3y8b/view>
- **Hướng dẫn thiết lập & truy vấn:** [`deploy/observability/README.md`](deploy/observability/README.md)
- **Dashboard JSON nguồn:** [`deploy/observability/dashboard-leetkob-pa5.json`](deploy/observability/dashboard-leetkob-pa5.json)
- **Truy vết theo 1 `submission_id`:**
  - **Logs (Grafana Cloud → Explore → Loki):** `{service=~"leetkob-.*"} | submissionId="<SUBMISSION_ID>"` (JSON chuẩn gồm `level`, `time`, `service`, `traceId`, `submissionId`, đã lọc sạch `MODEL_API_KEY`, `JWT_SECRET`, prompt thô và PII sinh viên).
  - **Traces (Grafana Cloud → Explore → Tempo):** Dùng `traceId` từ dòng log để xem trace W3C liền mạch xuyên qua `judge_jobs`: `http_submit` → `queue_wait` → `worker_claim` → `sandbox_execute` → `hard_rules` → `llm_call` (`llm.model`, `llm.tokens.prompt`, `llm.tokens.completion`, `llm.cost_usd`) → `save_verdict`.
- **Tài khoản chấm bài (Read-only `Viewer`):** Ghi trong `ACCESS.md` (đi kèm trong file `.zip` nộp bài, không commit vào Git).

---

## 5. Định nghĩa SLO & Tên Alert Giám sát

Cấu hình chi tiết tại [`deploy/observability/slo-alert-rules.yaml`](deploy/observability/slo-alert-rules.yaml):

- **Service Level Objective (SLO):**
  > **95% bài nộp nhận được kết quả chấm cuối cùng trong vòng `60 giây` (`p95 <= 60s`), và không có bài nộp nào phải chờ quá `60 giây` trong hàng đợi `judge_jobs`.**
- **SLO Alert Rule chính:** `LeeTKOB Judge Latency SLO Breach (>60s)`
  - PromQL: `(histogram_quantile(0.95, sum(rate(leetkob_judge_duration_seconds_bucket[5m])) by (le)) > 60) or (max(leetkob_queue_oldest_job_age_seconds) > 60)` (`for: 1m`)
  - Đã kích hoạt thực tế (**Firing**) trên Grafana Cloud ở cả 4 đợt chạy tải (theo giờ Grafana State History, UTC+7 / ICT):
    - `2026-12-16 22:21:20 ICT` (`15:21:20Z`, `A = 136.78s`) · [`alert-history-firing-2026-12-17-and-16.png`](load/screenshots/alert-history-firing-2026-12-17-and-16.png)
    - `2026-12-17 16:37:20 ICT` (`09:37:20Z`, `A = 177.63s`) · [`alert-history-firing-2026-12-17-and-16.png`](load/screenshots/alert-history-firing-2026-12-17-and-16.png)
    - `2026-12-20 19:43:20 ICT` (`12:43:20Z`, `A = 146.85s`) · [`alert-history-firing-2026-12-22-and-20.png`](load/screenshots/alert-history-firing-2026-12-22-and-20.png)
    - `2026-12-22 23:01:20 ICT` (`16:01:20Z`, `A = 113.0s`) · [`alert-history-firing-2026-12-22-and-20.png`](load/screenshots/alert-history-firing-2026-12-22-and-20.png)
- **Alert cảnh báo sớm (Follow-up Detection từ Post-mortem):** `LeeTKOB Queue Saturation Early Warning (>20 queued)`
  - PromQL: `max(leetkob_queue_depth) > 20` (`for: 30s`), đặt ngưỡng thấp hơn để báo trước alert SLO chính khi hàng đợi dồn. Luật này được thêm sau sự cố và chưa có lần Firing nào được ghi nhận.

---

## 6. Load Test 80 Bài nộp Đồng thời & Kết quả

- **Script seed idempotent (80 tài khoản `load-stu-01..80` + `Lab 99`):** `node load/seed.mjs` (chi tiết tại [`load/README.md`](load/README.md)).
- **Lệnh build & chạy container Load Test (không mount volume, chỉ truyền biến môi trường):**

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

- **Báo cáo kết quả chi tiết & ảnh chụp Dashboard (đợt mới nhất `Run 53e1f7a0` — `80/80 AC`, `509.36s`, `0` duplicates, `0` `5xx`, `p95 = 477.10s` phía server):** [`load/RESULT.md`](load/RESULT.md) · [`run3-dashboard-midrun-queue-full.png`](load/screenshots/run3-dashboard-midrun-queue-full.png) · [`run3-dashboard-postdrain-upper-p95.png`](load/screenshots/run3-dashboard-postdrain-upper-p95.png)

---

## 7. Incident Post-mortem & Video Walkthrough

- **Incident Post-mortem (đủ 7 mục kèm bằng chứng thật):** [`docs/postmortem/2026-12-16-worker-queue-saturation-and-llm-tpm-throttling.md`](docs/postmortem/2026-12-16-worker-queue-saturation-and-llm-tpm-throttling.md)
- **Video Walkthrough Tiêu chí 2 (`≤ 10 phút`, quay liên tục trọn vẹn 6 bước trên `https://leetkob.duckdns.org`):** <https://drive.google.com/file/d/1FWehdJNi1lsp_XDU3yZTPtH46jPpVsTB/view?usp=sharing> *(trình diễn tạo Lab có 1 Hard Rule + 1 Semantic Rule, sinh viên nộp bài với trạng thái chấm SSE cập nhật không cần reload, chặn phúc khảo sớm trước Publish, TA chọn dòng code bằng chứng và Publish, sinh viên xem điểm công bố kèm dòng vi phạm & lý do, luồng Appeal Reject → Reopen & Accept lưu đủ lịch sử 2 quyết định, chặn phúc khảo chéo và hiển thị mã commit `pa5` ở footer)*
