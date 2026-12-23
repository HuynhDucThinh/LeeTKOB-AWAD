# Báo cáo Sự cố (Incident Post-Mortem): Bão hòa Hàng đợi Judge Worker & Điều tiết TPM của LLM trong Đợt Chịu tải 80 Bài nộp

- **Ngày xảy ra sự cố:** `2026-12-16`
- **Mã sự cố:** `INC-2026-12-16-01`
- **Môi trường:** Production (`https://leetkob.duckdns.org`, commit `0a6e149`) trong đợt chạy Load Test 80 bài nộp đồng thời lần 1 (`Run ID: 01b5a2b5`)
- **Người thực hiện:** Trà Văn Sỹ (`23120197`)
- **Trạng thái:** Đã khắc phục tầng ứng dụng và nâng cấp phát hiện sự cố (bản sửa worker đa luồng [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) / PR #46 [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb); metric & cảnh báo sớm [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9); sửa histogram `p95` không bị kẹt trần `30s` [`ded357b`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ded357b); đã kiểm chứng lại qua Run 3 `53e1f7a0`)

---

## 1. Summary

Trong đợt chạy Load Test baseline 80 bài nộp đồng thời trên hệ thống công khai `https://leetkob.duckdns.org` lúc `2026-12-16T15:18:58Z` (`22:18:58 ICT`), tầng API tiếp nhận trọn vẹn cả 80 bài nộp chỉ trong `1.90s` với `0` lỗi, nhưng hàng đợi chấm bài mất **`579.23s` (~9 phút 39 giây)** mới rút hết, đẩy độ trễ `p95` lên **`548.01s`** và kích hoạt cảnh báo SLO `LeeTKOB Judge Latency SLO Breach (>60s)` trên Grafana Cloud lúc `15:21:20Z` (`22:21:20 ICT`). **Nguyên nhân gốc rễ chính** là hạn mức thông lượng token của gói **Groq Free Tier (~8.000 TPM)** cho `openai/gpt-oss-120b` (80 bài cần ~80.000 tokens ≈ 8–9 phút điều tiết qua ~10 cửa sổ TPM), bị khuếch đại thêm bởi thiết kế `JudgeWorker` chạy đơn luồng và gọi HTTP LLM ngay bên trong giao dịch SQL (cộng dồn thêm `~65–70s` thời gian chạy tuần tự C++ Docker Sandbox). Nhóm đã nâng cấp `JudgeWorker` lên mô hình đa luồng `FOR UPDATE SKIP LOCKED` tách lời gọi LLM ra ngoài DB transaction (`157f07a`), bổ sung metric `leetkob_worker_active_jobs` & luật cảnh báo sớm (`45715f9`), và mở rộng histogram bucket của `leetkob_judge_duration_seconds` (`ded357b`) để `p95` trên Grafana phản ánh trung thực độ trễ `> 30s`.

---

## 2. Impact

- **Đối tượng bị ảnh hưởng:** Toàn bộ **80 tài khoản sinh viên khác nhau** (`load-stu-01@leetkob.edu` đến `load-stu-80@leetkob.edu`) cùng nộp bài vào `Lab 99` (`1` luật cứng `C1` + `1` luật ngữ nghĩa `C2`, bật đầy đủ C++ Docker Sandbox `M1–M9`).
- **Thời lượng ảnh hưởng:** **`579.23 giây` (`9 phút 39 giây`)** tính từ thời điểm phát 80 yêu cầu (bài đầu tiên được server ghi nhận lúc `2026-12-16T15:18:58Z`; script khởi động lúc `15:18:45Z` và dùng ~13 giây để đăng nhập 80 tài khoản) cho tới khi bài nộp thứ 80 có kết quả (`2026-12-16T15:28:37Z`). Tổng thời gian vi phạm ngưỡng SLO `60s` là **`~519 giây` (~8 phút 39 giây)**.
- **Mức độ ảnh hưởng tới trải nghiệm:**
  - `80/80` bài nộp được tiếp nhận thành công (`0` bài thất bại, `0` lỗi HTTP `429`, `0` lỗi HTTP `5xx`, `0` bài bị tạo trùng lặp).
  - `80/80` bài nộp đều ra được kết quả chấm cuối cùng `AC` (`p50 = 258.26s`, `p95 = 548.01s`), tổng chi phí gọi mô hình Groq là `$0.016400` (còn xa dưới mức trần `$5.00` của bài lab).
  - Sinh viên theo dõi màn hình trạng thái real-time phải chờ tối đa ~9.5 phút ở trạng thái `queued` thay vì mục tiêu `<= 60s`.
- **Có sai lệch điểm số ở bất kỳ thời điểm nào không?** **Không (`0` bài bị sai điểm).** Không có bài nộp nào bị mất, bị nhân đôi hoặc bị tự động trừ điểm; toàn bộ phán quyết đều đi qua hàng đợi duyệt của trợ giảng (*Review Queue human gate*) bình thường.

---

## 3. Timeline

Mọi mốc thời gian đều ghi rõ múi giờ **UTC** kèm giờ Việt Nam (**ICT / UTC+7**) và trỏ trực tiếp tới bằng chứng thật trong repository, log chạy tải hoặc cấu hình cảnh báo.

| Thời gian (UTC / ICT) | Diễn biến sự kiện | Bằng chứng (Evidence) |
| :--- | :--- | :--- |
| `2026-12-16 13:48:47Z` (`20:48:47 ICT`) | Bản triển khai công khai trên `https://leetkob.duckdns.org` cập nhật lên commit `0a6e149` (`pa5`) với `JudgeWorker` đơn luồng và tầng giám sát Grafana Alloy đang hoạt động. | Commit [`0a6e149`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/0a6e149) · kết quả `/v1/version` lưu tại [`load/RESULT.md`](../../load/RESULT.md#L33) |
| `2026-12-16 15:18:58Z` (`22:18:58 ICT`) | Phát 80 bài nộp của Load Test baseline (`Run 01b5a2b5`) vào `Lab 99` (script khởi động lúc `15:18:45Z`, đăng nhập xong 80 tài khoản rồi mới gửi); API nhận đủ `80/80` bài trong `1.90s` (`1904ms`, `0` lỗi, `0` 5xx). Metric `leetkob_queue_depth` tăng vọt lên `80`. | [`load/RESULT.md`](../../load/RESULT.md#L25-L37) (`Burst complete in 1.90s — accepted=80/80`) |
| `2026-12-16 15:19:22Z` – `15:20:04Z` (`22:19:22` – `22:20:04 ICT`) | **Dấu hiệu nghẽn đầu tiên:** Số bài hoàn tất đứng yên ở mức `9/80` suốt `42.3s` (từ `[23.6s]` đến `[65.9s]`) khi gói Groq Free Tier `openai/gpt-oss-120b` (~8.000 TPM) chạm trần cửa sổ 1 phút và `GroqLlmClient` chủ động ngủ chờ điều tiết TPM. | [`load/RESULT.md`](../../load/RESULT.md#L40-L44) (`[23.6s] Finalized: 9/80` ... `[65.9s] Finalized: 9/80`) |
| `2026-12-16 15:20:20Z` (`22:20:20 ICT`) | Metric `leetkob_queue_oldest_job_age_seconds` vượt ngưỡng **SLO `60s`** (`A = 76.90s`); luật cảnh báo SLO trên Grafana Cloud chuyển từ `Normal` sang **`Pending`** (`for: 1m`). | Ảnh chụp State History Grafana Cloud [`alert-history-firing-2026-12-17-and-16.png`](../../load/screenshots/alert-history-firing-2026-12-17-and-16.png) · [`deploy/observability/slo-alert-rules.yaml`](../../deploy/observability/slo-alert-rules.yaml#L17-L50) |
| `2026-12-16 15:21:20Z` (`22:21:20 ICT`) | **SLO Alert kích hoạt (`Pending → Alerting / Firing`):** Sau đúng `1m` pending, cảnh báo `LeeTKOB Judge Latency SLO Breach (>60s)` nổ thật trên Grafana Cloud với giá trị đo `A = 136.78s`. | Ảnh chụp State History Grafana Cloud [`alert-history-firing-2026-12-17-and-16.png`](../../load/screenshots/alert-history-firing-2026-12-17-and-16.png) (`2026-12-16 22:21:20 Pending -> Alerting A=136,783`) |
| `2026-12-16 15:28:37Z` (`22:28:37 ICT`) | Hàng đợi rút sạch `80/80` bài nộp (`Queue drain time: 579.23s`, `p50=258.26s`, `p95=548.01s`, `chi phí LLM=$0.016400`). Các metric `leetkob_queue_depth` và `leetkob_queue_oldest_job_age_seconds` trở về `0`. | [`load/RESULT.md`](../../load/RESULT.md#L97-L109) (`LOAD TEST SUMMARY`) |
| `2026-12-16 15:30:20Z` (`22:30:20 ICT`) | Cảnh báo `LeeTKOB Judge Latency SLO Breach (>60s)` trên Grafana Cloud chuyển từ `Alerting` về **`Normal`** sau khi chuỗi dữ liệu vượt ngưỡng kết thúc (`A = 555.62s` ở cửa sổ cuối). | Ảnh chụp State History Grafana Cloud [`alert-history-firing-2026-12-17-and-16.png`](../../load/screenshots/alert-history-firing-2026-12-17-and-16.png) (`2026-12-16 22:30:20 Alerting -> Normal`) |
| `2026-12-16 15:33:24Z` (`22:33:24 ICT`) | Ghi nhận toàn bộ log chạy tải lần 1 và phân tích điểm nghẽn vào kho mã nguồn. | Commit [`e3d1a17`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/e3d1a17) (`docs(load): record baseline 80-submission load test run and bottleneck analysis`) |
| `2026-12-16 15:44:00Z` (`22:44:00 ICT`) | Đẩy commit khắc phục: bật worker pool đa luồng `FOR UPDATE SKIP LOCKED` (`LEETKOB_WORKER_CONCURRENCY=4`) và tách lời gọi LLM ra ngoài DB transaction. | Commit [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) (`perf(worker): enable multi-threaded SKIP LOCKED worker pool and move LLM check outside DB transaction`) |
| `2026-12-17 09:25:54Z` (`16:25:54 ICT`) | PR #46 chứa báo cáo baseline và bản tối ưu worker vượt qua toàn bộ cổng CI và được merge vào nhánh `main`; đợt chạy thử tải ngày `17/12` kích hoạt lại alert lúc `16:37:20 ICT`. | Merge commit [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb) (PR #46) · [`alert-history-firing-2026-12-17-and-16.png`](../../load/screenshots/alert-history-firing-2026-12-17-and-16.png) |
| `2026-12-19 07:21Z` (`14:21 ICT`) | Hoàn tất hành động Follow-up cải thiện phát hiện sự cố: thêm gauge `leetkob_worker_active_jobs`, bài kiểm thử tích hợp, cập nhật panel Dashboard và thêm luật cảnh báo sớm `30s`. | Commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9) (`feat(observability): add worker active-jobs metric and early queue-saturation alert rule`) |
| `2026-12-22 15:28Z` (`22:28 ICT`) → `16:07Z` (`23:07 ICT`) | Mở rộng histogram bucket của `leetkob_judge_duration_seconds` tới `20 phút` (`1200s`, gỡ trần `30s` mặc định của Micrometer) và kiểm chứng bằng Run 3 (`53e1f7a0`): `80/80 AC` trong `509.36s` (`-69.87s` so với Run 1), `p95` phía server là `477.10s`, Grafana vẽ `p95 ≈ 8.7 phút` ở cuối đợt (nội suy từ bucket, cửa sổ 5 phút), Alert Firing lúc `23:01:20 ICT`. | Commit [`ded357b`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ded357b) · [`load/RESULT.md`](../../load/RESULT.md) · [`run3-dashboard-postdrain-upper-p95.png`](../../load/screenshots/run3-dashboard-postdrain-upper-p95.png) |

---

## 4. Detection

- **Phát hiện bằng cách nào:** Nhóm phát hiện sự cố đồng thời qua hai nguồn:
  1. Log tiến độ trực tiếp từ `load/load-test.mjs` cho thấy số bài chấm xong bị khựng liên tiếp ở các mốc `9/80` (`23.6s` → `65.9s`), `17/80` (`87.0s` → `128.8s`), và `25/80` (`149.7s` → `181.0s`).
  2. Dashboard Grafana Cloud của Tiêu chí 3 (`LeeTKOB — Production Observability (PA#5)`) hiển thị `leetkob_queue_depth` neo ở mức ~`80` và `leetkob_queue_oldest_job_age_seconds` tăng vượt `60s`, kéo theo cảnh báo SLO `LeeTKOB Judge Latency SLO Breach (>60s)` chuyển `Pending` lúc `22:20:20 ICT` (`A = 76.90s`) và **`Alerting (Firing)`** lúc `22:21:20 ICT` (`A = 136.78s`).
- **Thời gian phát hiện sau khi sự cố bắt đầu:** Cảnh báo SLO kích hoạt sau **`~142 giây` (~2 phút 22 giây)** kể từ lúc phát tải (`22:18:58 ICT` → `22:21:20 ICT`, gồm ~82s cho tới lần đánh giá đầu tiên của Grafana thấy `oldest_job_age` vượt `60s` + `60s` chờ xác nhận `for: 1m`).
- **Cảnh báo ở Tiêu chí 3 có bắt được sự cố này ở hiện tại không?** **Có.** Luật SLO gốc (`LeeTKOB Judge Latency SLO Breach (>60s)`) đã bắt và nổ thật ở cả 4 đợt chạy tải (`16/12 22:21:20`, `17/12 16:37:20`, `20/12 19:43:20`, `22/12 23:01:20 ICT`). Ngoài ra, bản sửa histogram bucket (`ded357b`) đã gỡ trần `30s` của nhánh `histogram_quantile(0.95, ...)` nên vế này đo được độ trễ trên `60s`. Luật cảnh báo sớm (`LeeTKOB Queue Saturation Early Warning (>20 queued)`, `for: 30s`, tại `45715f9`) được thêm để báo trước luật SLO khi hàng đợi dồn; nhóm **chưa ghi nhận lần Firing nào của luật này**, nên chưa đưa ra số đo thời gian phát hiện của nó.

---

## 5. Root Cause

Sự cố rút hàng đợi mất `579.23s` xuất phát từ **một giới hạn thượng nguồn làm nguyên nhân chính**, cộng hưởng với **điểm nghẽn ở tầng ứng dụng**:

1. **Nguyên nhân chính (không thể triệt tiêu chỉ bằng tối ưu code) — Hạn mức Token/phút (TPM) của gói Groq Free Tier (~8.000 TPM):**
   - Mỗi lần kiểm tra ràng buộc ngữ nghĩa trên `Lab 99` (`openai/gpt-oss-120b`) tiêu thụ `~1.000` tokens. Đợt 80 bài nộp cần khoảng `~80.000` tokens, tương đương ~8–10 cửa sổ TPM 1 phút (~`500s` tối thiểu ở tầng nhà cung cấp mô hình).
   - Cơ chế điều tiết chủ động (*adaptive TPM pacing*, `AI-LOG A26`) trong `GroqLlmClient` đã ngủ đúng thời gian `x-ratelimit-reset-tokens` nên tránh được hoàn toàn lỗi `429` và giữ `0` bài thất bại, nhưng không thể vượt qua trần ~8.000 TPM của gói miễn phí. Điều này được chứng minh thực nghiệm ở Run 2 (`515.16s`) và Run 3 (`509.36s`) sau khi đã bật 4 luồng worker song song.
2. **Nguyên nhân khuếch đại ở tầng ứng dụng — Kiến trúc `JudgeWorker` đơn luồng & gọi LLM ngay trong giao dịch DB:**
   - Trước commit `157f07a`, [`JudgeWorker.java`](../../backend/src/main/java/com/leetkob/worker/JudgeWorker.java) chỉ khởi chạy duy nhất `1` luồng nền (`judge-worker-loop`) để bốc và xử lý **từng bài một**.
   - Hàm `completeJob()` gọi `evaluateAndPersistConstraints()` — nơi thực hiện yêu cầu HTTP đồng bộ tới Groq (`GroqLlmClient`) — **nằm bên trong Transaction 2 (`transactionTemplate.execute`)**. Mỗi khi `GroqLlmClient` tạm dừng `31–42s` để chờ hồi cửa sổ TPM, luồng worker duy nhất bị chặn đứng đồng thời giữ chặt kết nối HikariCP tới PostgreSQL, khiến các bài nộp còn lại không thể biên dịch/chạy C++ Docker Sandbox (`M1–M9`) song song — cộng dồn thêm `~65–70s` độ trễ tuần tự lên trên khoảng chờ TPM.

---

## 6. Fix

- **Commit / Pull Request:**
  1. [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) (`perf(worker): enable multi-threaded SKIP LOCKED worker pool and move LLM check outside DB transaction`, PR #46 [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb)): nâng cấp `JudgeWorker` sang pool đa luồng (`LEETKOB_WORKER_CONCURRENCY=4`) dùng `SELECT ... FOR UPDATE SKIP LOCKED`, giữ nguyên 9 cờ Sandbox `M1–M9` và tách `ConstraintCheckPipeline.check(...)` ra ngoài giao dịch SQL để giải phóng kết nối DB khi chờ Groq.
  2. [`ded357b`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ded357b): mở rộng SLO histogram buckets cho `leetkob_judge_duration_seconds` lên tới `20 phút` (`1200s`, gỡ trần `30s` mặc định của Micrometer) kèm [`JudgeDurationHistogramIntegrationTest.java`](../../backend/src/test/java/com/leetkob/observability/metrics/JudgeDurationHistogramIntegrationTest.java).
- **Cách kiểm chứng đã khắc phục:**
  - Kiểm chứng tự động: 5 cổng chất lượng (`npm run check`) và bộ kiểm thử bảo mật Sandbox `M1–M9` chạy xanh trên CI của PR #46; 5 cổng chất lượng cũng chạy xanh trên máy phát triển với commit `ded357b`.
  - Kiểm chứng trên production: Đã chạy lại Load Test 80 bài ở Run 2 (`54704e7c`, `515.16s`) và **Run 3 (`53e1f7a0`, `2026-12-22T15:58:48Z`, commit `ded357b`)** đạt **`80/80 AC`** trong **`509.36s`** (nhanh hơn Run 1 **`69.87s` / `-12.1%`**), `p95` client giảm từ `548.01s` xuống `481.45s`, `0` lỗi `5xx`, `0` duplicate (`new rows: 80`), `0` bài bị cost cap đẩy sang `unsure`, và panel Grafana `Judge Duration p95` không còn dừng ở `30s` (vẽ tới `≈ 8.7 phút` ở cuối đợt; `p95` phía server của cả đợt là `477.10s`) kèm ảnh chụp tại [`load/RESULT.md`](../../load/RESULT.md).

---

## 7. Follow-up

| # | Hành động | Nhóm | Người phụ trách | Trạng thái | Bằng chứng / Liên kết |
| :-: | :--- | :--- | :--- | :-: | :--- |
| 1 | Bổ sung Prometheus gauge `leetkob_worker_active_jobs` + bài test tích hợp + cập nhật Panel 4 Dashboard JSON + thêm luật cảnh báo sớm `LeeTKOB Queue Saturation Early Warning (>20 queued for 30s)`. | **Cải thiện Detection** | Trà Văn Sỹ (`23120197`) | **Done** (mã nguồn `19/12`, áp dụng lên Grafana Cloud `23/12`) | Commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9) · [`LeetKobMetrics.java`](../../backend/src/main/java/com/leetkob/observability/metrics/LeetKobMetrics.java) · [`slo-alert-rules.yaml`](../../deploy/observability/slo-alert-rules.yaml) |
| 2 | Mở rộng SLO histogram buckets cho `leetkob_judge_duration_seconds` (gỡ trần `30s` mặc định của Micrometer) để `p95` trên Dashboard & PromQL SLO phản ánh độ trễ thật (`> 60s`) khi xả hàng đợi. | **Cải thiện Detection** | Huỳnh Đức Thịnh (`23120199`) | **Done** | Commit [`ded357b`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ded357b) · [`JudgeDurationHistogramIntegrationTest.java`](../../backend/src/test/java/com/leetkob/observability/metrics/JudgeDurationHistogramIntegrationTest.java) · [`run3-dashboard-postdrain-upper-p95.png`](../../load/screenshots/run3-dashboard-postdrain-upper-p95.png) |
| 3 | Chạy Load Test 80 bài sau tối ưu (Run 2 & Run 3 `53e1f7a0`), chụp đủ ảnh Dashboard (lúc hàng đợi đầy, sau xả có `p95 > 30s`) & State History Alert trên Grafana Cloud và cập nhật bảng so sánh trong `load/RESULT.md`. | **Kiểm chứng (Verification)** | Huỳnh Đức Thịnh (`23120199`) | **Done** | Commit [`ea122b0`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ea122b0) · [`load/RESULT.md`](../../load/RESULT.md) · [`alert-history-firing-2026-12-22-and-20.png`](../../load/screenshots/alert-history-firing-2026-12-22-and-20.png) |
| 4 | Xác nhận tài khoản `Viewer` read-only (`antihcmus@gmail.com`) cho `ACCESS.md` và mở quyền chỉ đọc `/explore` để đọc đủ Loki Logs + Tempo Traces + Dashboard + Alert History (kiểm chứng `5/5 PASS`). | **Vận hành (Operations)** | Trà Văn Sỹ (`23120197`) | **Done** | PR #50 ([`86ee08a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/86ee08a)) · `AI-LOG.md` (`A35`–`A36`) · `ACCESS.md` (gitignored) |
| 5 | Nâng cấp từ Groq Free Tier (~8.000 TPM) lên gói TPM trả phí hoặc cấu hình pool đa nhà cung cấp tương thích OpenAI để kéo `p95` dưới `60s` ngay cả trong đợt burst 80 sinh viên cùng lúc. | **Năng lực tải (Capacity)** | Trà Văn Sỹ (`23120197`) | **Planned** | Ghi nhận trong `SELF_ASSESSMENT_REPORT.md` (*What we did not manage*) |
