# Báo cáo Sự cố (Incident Post-Mortem): Bão hòa Hàng đợi Judge Worker & Điều tiết TPM của LLM trong Đợt Chịu tải 80 Bài nộp

- **Ngày xảy ra sự cố:** `2026-12-16`
- **Mã sự cố:** `INC-2026-12-16-01`
- **Môi trường:** Production (`https://leetkob.duckdns.org`, commit `0a6e149`) trong đợt chạy Load Test 80 bài nộp đồng thời lần 1 (`Run ID: 01b5a2b5`)
- **Người thực hiện:** Trà Văn Sỹ (`23120197`)
- **Trạng thái:** Đã khắc phục (bản sửa worker đã merge tại [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) / PR #46 [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb); hành động cải thiện phát hiện sự cố đã hoàn thành tại [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9))

---

## 1. Summary

Trong đợt chạy Load Test baseline 80 bài nộp đồng thời trên hệ thống công khai `https://leetkob.duckdns.org` lúc `2026-12-16T15:18:45Z`, tầng API tiếp nhận trọn vẹn cả 80 bài nộp chỉ trong `1.90s` với `0` lỗi, nhưng hàng đợi chấm bài bị bão hòa và mất **`579.23s` (~9 phút 39 giây)** mới rút hết, đẩy độ trễ `p95` từ lúc nộp đến lúc có kết quả lên **`548.01s`** và vi phạm mục tiêu SLO `60s`. Nguyên nhân kỹ thuật là `JudgeWorker` chạy đơn luồng (`1` luồng xử lý tuần tự từng bài) đồng thời gọi API LLM ngay bên trong giao dịch cơ sở dữ liệu trong lúc gói Groq Free Tier (~8.000 TPM) kích hoạt chu kỳ điều tiết sau mỗi 8–9 bài nộp. Nhóm đã khắc phục điểm nghẽn bằng cách nâng cấp `JudgeWorker` lên mô hình đa luồng `FOR UPDATE SKIP LOCKED` và tách lời gọi kiểm tra ràng buộc LLM ra ngoài DB transaction (`157f07a`), đồng thời bổ sung metric `leetkob_worker_active_jobs` và luật cảnh báo sớm bão hòa hàng đợi (`45715f9`).

---

## 2. Impact

- **Đối tượng bị ảnh hưởng:** Toàn bộ **80 tài khoản sinh viên khác nhau** (`load-stu-01@leetkob.edu` đến `load-stu-80@leetkob.edu`) cùng nộp bài vào `Lab 99` (`1` luật cứng `C1` + `1` luật ngữ nghĩa `C2`, bật đầy đủ C++ Docker Sandbox `M1–M9`).
- **Thời lượng ảnh hưởng:** **`579.23 giây` (`9 phút 39 giây`)** tính từ thời điểm phát 80 yêu cầu (`2026-12-16T15:18:45.380Z`) cho tới khi bài nộp thứ 80 hoàn tất (`2026-12-16T15:28:24Z`, tổng hợp kết quả xong lúc `15:28:37.776Z`). Tổng thời gian vi phạm ngưỡng SLO `60s` là **`~519 giây` (~8 phút 39 giây)**.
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
| `2026-12-16 15:18:45Z` (`22:18:45 ICT`) | Bắt đầu chạy Load Test baseline 80 bài (`Run 01b5a2b5`) vào `Lab 99`; API nhận đủ `80/80` bài trong `1.90s` (`1904ms`, `0` lỗi, `0` 5xx). Metric `leetkob_queue_depth` tăng vọt lên `80`. | [`load/RESULT.md`](../../load/RESULT.md#L25-L37) (`Burst complete in 1.90s — accepted=80/80`) |
| `2026-12-16 15:19:09Z` – `15:19:51Z` (`22:19:09` – `22:19:51 ICT`) | **Dấu hiệu nghẽn đầu tiên:** Số bài hoàn tất đứng yên ở mức `9/80` suốt `42.3s` (từ `[23.6s]` đến `[65.9s]`) khi gói Groq Free Tier `openai/gpt-oss-120b` (~8.000 TPM) chạm trần cửa sổ 1 phút và `GroqLlmClient` chủ động ngủ chờ điều tiết TPM. | [`load/RESULT.md`](../../load/RESULT.md#L40-L44) (`[23.6s] Finalized: 9/80` ... `[65.9s] Finalized: 9/80`) |
| `2026-12-16 15:19:45Z` (`22:19:45 ICT`) | Metric `leetkob_queue_oldest_job_age_seconds` vượt ngưỡng **SLO `60s`** (còn `71` job đang nằm trong `judge_jobs`); luật cảnh báo SLO trên Grafana Cloud chuyển sang trạng thái `Pending` (`for: 1m`). | Luật cảnh báo `LeeTKOB Judge Latency SLO Breach (>60s)` tại [`deploy/observability/slo-alert-rules.yaml`](../../deploy/observability/slo-alert-rules.yaml#L17-L50) |
| `2026-12-16 15:20:45Z` (`22:20:45 ICT`) | **SLO Alert kích hoạt (`Firing`):** Sau 60 giây liên tục vượt ngưỡng, cảnh báo `LeeTKOB Judge Latency SLO Breach (>60s)` trên Grafana Cloud nổ thật (`Finalized: 17/80`, tuổi job cũ nhất `~120s`). | [`load/RESULT.md`](../../load/RESULT.md#L47-L50) & [`load/RESULT.md`](../../load/RESULT.md#L118) (`breaching the 60s SLO and firing the Grafana Cloud SLO alert`) |
| `2026-12-16 15:28:24Z` (`22:28:24 ICT`) | Hàng đợi rút sạch `80/80` bài nộp (`Queue drain time: 579.23s`, `p50=258.26s`, `p95=548.01s`, `chi phí LLM=$0.016400`). Các metric `leetkob_queue_depth` và `leetkob_queue_oldest_job_age_seconds` về `0`, cảnh báo tự động chuyển sang `Resolved`. | [`load/RESULT.md`](../../load/RESULT.md#L97-L109) (`LOAD TEST SUMMARY`) |
| `2026-12-16 15:33:24Z` (`22:33:24 ICT`) | Ghi nhận toàn bộ log chạy tải lần 1 và phân tích điểm nghẽn vào kho mã nguồn. | Commit [`e3d1a17`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/e3d1a17) (`docs(load): record baseline 80-submission load test run and bottleneck analysis`) |
| `2026-12-16 15:44:00Z` (`22:44:00 ICT`) | Đẩy commit khắc phục: bật worker pool đa luồng `FOR UPDATE SKIP LOCKED` (`LEETKOB_WORKER_CONCURRENCY=4`) và tách lời gọi LLM ra ngoài DB transaction. | Commit [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) (`perf(worker): enable multi-threaded SKIP LOCKED worker pool and move LLM check outside DB transaction`) |
| `2026-12-17 09:25:54Z` (`16:25:54 ICT`) | PR #46 chứa báo cáo baseline và bản tối ưu worker vượt qua toàn bộ cổng CI và được merge vào nhánh `main`. | Merge commit [`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb) (PR #46) |
| `2026-12-19 07:21Z` (`14:21 ICT`) | Hoàn tất hành động Follow-up cải thiện phát hiện sự cố: thêm gauge `leetkob_worker_active_jobs`, bài kiểm thử tích hợp, cập nhật panel Dashboard và thêm luật cảnh báo sớm `30s`. | Commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9) (`feat(observability): add worker active-jobs metric and early queue-saturation alert rule`) |

---

## 4. Detection

- **Phát hiện bằng cách nào:** Nhóm phát hiện sự cố đồng thời qua hai nguồn:
  1. Log tiến độ trực tiếp từ `load/load-test.mjs` cho thấy số bài chấm xong bị khựng liên tiếp ở các mốc `9/80` (`23.6s` → `65.9s`), `17/80` (`87.0s` → `128.8s`), và `25/80` (`149.7s` → `181.0s`).
  2. Dashboard Grafana Cloud của Tiêu chí 3 (`LeeTKOB — Production Observability (PA#5)`) hiển thị `leetkob_queue_depth` neo ở mức ~`80` và `leetkob_queue_oldest_job_age_seconds` tăng vượt `60s`, kéo theo cảnh báo SLO `LeeTKOB Judge Latency SLO Breach (>60s)` kích hoạt.
- **Thời gian phát hiện sau khi sự cố bắt đầu:** Cảnh báo SLO kích hoạt sau **`~120 giây`** kể từ lúc phát tải (`60s` để `oldest_job_age` vượt ngưỡng `60s` + `60s` thời gian chờ xác nhận `for: 1m`).
- **Cảnh báo ở Tiêu chí 3 có bắt được sự cố này ở hiện tại không?** **Có.** Cả luật SLO gốc (`LeeTKOB Judge Latency SLO Breach (>60s)`) lẫn luật cảnh báo sớm mới bổ sung (`LeeTKOB Queue Saturation Early Warning (>20 queued)` tại commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9)) đều tự động phát hiện sự cố này — trong đó luật mới rút ngắn thời gian phát hiện từ `~120s` xuống còn **`~30s`**, còn gauge `leetkob_worker_active_jobs` giúp phân biệt ngay lỗi thiếu luồng worker với lỗi nghẽn rate limit từ phía LLM.

---

## 5. Root Cause

Sự cố rút hàng đợi mất `579.23s` xuất phát từ sự cộng hưởng của hai cơ chế kỹ thuật cụ thể:

1. **Kiến trúc `JudgeWorker` đơn luồng & gọi LLM ngay trong giao dịch DB (điểm nghẽn chính ở tầng ứng dụng):**
   - Trước commit `157f07a`, [`JudgeWorker.java`](../../backend/src/main/java/com/leetkob/worker/JudgeWorker.java) chỉ khởi chạy duy nhất `1` luồng nền (`judge-worker-loop`) để bốc và xử lý **từng bài một**.
   - Nghiêm trọng hơn, hàm `completeJob()` gọi `evaluateAndPersistConstraints()` — nơi thực hiện các yêu cầu HTTP đồng bộ tới Groq (`GroqLlmClient`) — **nằm bên trong Transaction 2 (`transactionTemplate.execute`)**. Mỗi khi `GroqLlmClient` tạm dừng `31–42s` để chờ hồi cửa sổ TPM, luồng worker duy nhất bị chặn đứng đồng thời giữ chặt kết nối HikariCP tới PostgreSQL, khiến hơn 70 bài nộp còn lại trong hàng đợi không thể biên dịch và chạy C++ Docker Sandbox (`M1–M9`) song song.
2. **Hạn mức Token/phút (TPM) của gói Groq Free Tier (~8.000 TPM):**
   - Mỗi lần kiểm tra ràng buộc ngữ nghĩa trên `Lab 99` (`openai/gpt-oss-120b`) tiêu thụ `~1.000` tokens. Đợt 80 bài nộp cần khoảng `~80.000` tokens, tương đương ~10 cửa sổ TPM 1 phút.
   - Cơ chế điều tiết chủ động (*adaptive TPM pacing*, `AI-LOG A26`) trong `GroqLlmClient` đã ngủ đúng thời gian `x-ratelimit-reset-tokens` nên tránh được hoàn toàn lỗi `429` và giữ `0` bài thất bại, nhưng do thiếu xử lý song song ở tầng Sandbox, toàn bộ thời gian biên dịch/chạy C++ bị cộng dồn nối tiếp lên trên mỗi khoảng chờ TPM.

---

## 6. Fix

- **Commit / Pull Request:** [`157f07a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/157f07a) (`perf(worker): enable multi-threaded SKIP LOCKED worker pool and move LLM check outside DB transaction`), đã merge vào `main` qua PR #46 ([`fe025fb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/fe025fb)).
- **Nội dung thay đổi kỹ thuật:**
  1. Nâng cấp `JudgeWorker` sang mô hình worker pool đa luồng cấu hình được (`leetkob.worker.concurrency`, đặt `LEETKOB_WORKER_CONCURRENCY=4` trong `docker-compose.prod.yml`), các luồng cùng bốc job an toàn qua câu lệnh PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` (bảo toàn nguyên vẹn cam kết exact-once `Q1` và toàn bộ 9 cờ cô lập Docker Sandbox `M1–M9`).
  2. Tách `ConstraintCheckPipeline.check(...)` (luật cứng + gọi HTTP LLM Groq) ra **ngoài** giao dịch SQL để giải phóng kết nối DB ngay sau khi đọc danh sách ràng buộc/ngân sách, chỉ mở lại giao dịch ngắn lúc ghi kết quả phán quyết nguyên tử.
- **Cách kiểm chứng đã khắc phục:**
  - Kiểm chứng tự động: Toàn bộ 5 cổng chất lượng (`npm run check`: `sec:scan`, `lint`, `format:check`, `typecheck`, toàn bộ bộ JUnit gồm `JudgeWorkerExactOnceTest` và `TracingPropagationUnitTest`) cùng bộ kiểm thử bảo mật Sandbox `M1–M9` đều chạy xanh 100% trên PR #46 (`fe025fb`).
  - Kiểm chứng trên production: Đã triển khai lên `https://leetkob.duckdns.org` (`9a89a03`) và chạy đợt Load Test lần 2 (`Run ID: 54704e7c`, ngày `2026-12-20T12:47:47Z`) đạt **`80/80 AC`** trong **`515.16s`** (nhanh hơn Run 1 **`64.07s` / `-11.1%`**), `p95` giảm từ `548.01s` xuống `487.62s`, `0` lỗi `5xx`, `0` duplicate, `0` bài bị cost cap đẩy sang `unsure`, ghi đầy đủ kèm 5 ảnh chụp Grafana Dashboard tại [`load/RESULT.md`](../../load/RESULT.md) (commit [`ea122b0`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ea122b0) / PR #48 [`0613dfb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/0613dfb)).

---

## 7. Follow-up

| # | Hành động | Nhóm | Người phụ trách | Trạng thái | Bằng chứng / Liên kết |
| :-: | :--- | :--- | :--- | :-: | :--- |
| 1 | Bổ sung Prometheus gauge `leetkob_worker_active_jobs` + bài test tích hợp + cập nhật Panel 4 Dashboard + thêm luật cảnh báo sớm `LeeTKOB Queue Saturation Early Warning (>20 queued for 30s)` để rút thời gian phát hiện sự cố từ `~120s` xuống `~30s`. | **Cải thiện Detection** | Trà Văn Sỹ (`23120197`) | **Done** | Commit [`45715f9`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/45715f9) · [`LeetKobMetrics.java`](../../backend/src/main/java/com/leetkob/observability/metrics/LeetKobMetrics.java) · [`slo-alert-rules.yaml`](../../deploy/observability/slo-alert-rules.yaml) |
| 2 | Chạy Load Test 80 bài lần 2 (sau bản sửa `157f07a`), chụp ảnh Dashboard Grafana Cloud trong lúc chạy và cập nhật bảng so sánh trước/sau vào `load/RESULT.md`. | **Kiểm chứng (Verification)** | Huỳnh Đức Thịnh (`23120199`) | **Done** | Commit [`ea122b0`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ea122b0) · PR #48 ([`0613dfb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/0613dfb)) · [`load/RESULT.md`](../../load/RESULT.md) |
| 3 | Xác nhận tài khoản `Viewer` read-only cho `ACCESS.md` và đồng bộ bản `dashboard-leetkob-pa5.json` mới cùng luật cảnh báo sớm lên Grafana Cloud production. | **Vận hành (Operations)** | Trà Văn Sỹ (`23120197`) | **Done** | PR #50 ([`86ee08a`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/86ee08a)) · [`deploy/observability/README.md`](../../deploy/observability/README.md) · `ACCESS.md` (gitignored) |
| 4 | Đánh giá phương án nâng cấp từ Groq Free Tier (~8.000 TPM) lên gói TPM cao hơn hoặc bổ sung endpoint dự phòng tương thích OpenAI nếu quy mô lớp vượt quá 80 sinh viên nộp cùng lúc. | **Năng lực tải (Capacity)** | Trà Văn Sỹ (`23120197`) | **Planned** | Theo dõi mở rộng cho giai đoạn sau (`PA#6`) |
