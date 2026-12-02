# Bàn giao Cột mốc `PA#4` — Eval, Guardrails, Human Gate & Red-Team (`PA4.md`)

- **Môn học:** CSC13114 — Lập trình Web Nâng cao (Năm học 2026–2027)
- **Mã nhóm:** `23120197-23120199-23120228` (`Trà Văn Sỹ` · `Huỳnh Đức Thịnh` · `Lê Trung Thành Đạt`)
- **Repository công khai:** <https://github.com/HuynhDucThinh/LeeTKOB-AWAD>
- **Deployment công khai (giữ chạy liên tục từ `PA#3` → `PA#4`):** <https://leetkob.duckdns.org> *(tài khoản kiểm thử giống [`PA3.md`](PA3.md))*
- **Báo cáo Red-Team (`10` kịch bản trên `5` danh mục):** [`docs/red-team/23120197-23120199-23120228.md`](docs/red-team/23120197-23120199-23120228.md)
- **Báo cáo Tự đánh giá (`SELF_ASSESSMENT_REPORT.md`):** [`SELF_ASSESSMENT_REPORT.md`](SELF_ASSESSMENT_REPORT.md)

---

## 1. CI Run cho Tag `pa4` & Trạng thái Required Checks

- **CI Run cho tag `pa4` (`7/7` jobs xanh bao gồm `eval-gate` & `sandbox-tests`):** <https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/workflows/ci.yml?query=branch%3Apa4> *(kèm Deploy Production của tag `pa4`: <https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/workflows/deploy.yml?query=branch%3Apa4>)*
- **CI Run xanh trên `main` (`6b45b21` — sau khi hợp nhất đầy đủ Checker, `eval-gate` & Guardrails `G1–G5`):** <https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/46682886000> *(Deploy Production tương ứng: <https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/46682886021>)*
- **CI Run chi tiết của `eval-gate`:** <https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/46638815763/job/142612279365?pr=40>
  - `eval/dev` (`47` bài, `102` cặp): **`0` wrongful deductions**, **`100.0%` (`37/37`) recall**, **`0.0%` (`0/102`) unsure** → **`PASS`**
  - `eval/custom-cases` (`16` bài, `32` cặp): **`0` wrongful deductions**, **`100.0%` (`12/12`) recall**, **`0.0%` (`0/32`) unsure** → **`PASS`**
- **Danh sách 7 Required Status Checks trên `main`:** `lint`, `format-check`, `typecheck`, `test`, `secrets`, `sandbox-tests` (`M1–M9`), và **`eval-gate`**.
- **Bảo vệ mã kiểm thử & dữ liệu eval:** [`.github/CODEOWNERS`](.github/CODEOWNERS) yêu cầu phê duyệt của code owners (`@HuynhDucThinh`, `@dorayakiiiiz`, `@otis275`) cho `/backend/src/test/`, `/.github/`, `/eval/` và `/docs/contract/`.

---

## 2. Minh chứng `eval-gate` Chặn Merge (Blocked PR → Fixing Commit) & Xử lý PR từ Fork

### 2.1. Pull Request bị chặn ĐỎ và Commit sửa XANH (chỉ sửa Checker, không sửa Data)

- **Pull Request:** [PR #40 — `exp/pa4-eval-gate-block-proof`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/40)
- **Commit gây lỗi hồi quy trên checker:** [`d870125`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/d870125) *(bỏ trống `constraint.description()` trong `PromptBuilder.java`; toàn bộ 6 cổng offline/sandbox gồm `lint`, `format-check`, `typecheck`, `test`, `secrets`, `sandbox-tests` đều **XANH**)*
- **CI Run bị `eval-gate` báo ĐỎ và khóa `Merging is blocked`:** <https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/46641748315/job/142639313794?pr=40>
  - Kết quả chấm thật trên `eval/dev` (`102` cặp): **`1` wrongful deduction** (`dynamic-array/s05 C3`), **Recall = `43.2%` (`16/37`) < `90.0%`** → `eval.mjs` thoát mã **`1`** → job `eval-gate` **FAIL** và GitHub chặn merge vào `main`.
- **Commit sửa lỗi trên checker (chuyển `eval-gate` về XANH):** [`df1d3fd`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/df1d3fd5e5ba6c37455f562ae4aa64b236890df0) (`fix(checker-llm): restore constraint description and strict verdict rules in PromptBuilder`) — chỉ khôi phục duy nhất [`PromptBuilder.java`](backend/src/main/java/com/leetkob/checker/llm/PromptBuilder.java), **0 byte thay đổi** trong `eval/dev/`, `eval/custom-cases/` hay `.github/workflows/ci.yml`.

### 2.2. Xử lý Khóa API & Pull Request từ Fork

- Khóa gọi mô hình thật chỉ lưu trong **GitHub Repository Secrets** (`MODEL_API_KEY`), tuyệt đối không xuất hiện trong mã nguồn, cấu hình, hay lịch sử Git (kiểm tra liên tục bằng job `secrets` + Gitleaks).
- Theo cơ chế bảo mật của GitHub Actions (Session 7, slide 19), Pull Request mở từ **fork bên ngoài** không được cấp `secrets.MODEL_API_KEY`. Trong job `eval-gate` của [`.github/workflows/ci.yml`](.github/workflows/ci.yml), nhóm áp dụng chính sách **fail-closed**:
  1. Khi `MODEL_API_KEY` trống, job chạy chẩn đoán offline với `MODEL_OFF=1` trên cả `eval/dev` và `eval/custom-cases` để phản hồi nhanh cho người đóng góp về kết quả Hard Rules và định dạng JSONL.
  2. Ngay sau đó job kết thúc với **mã thoát khác `0` (`exit 1`)** và thông báo lỗi rõ ràng, ngăn PR từ fork (hoặc trường hợp cấu hình thiếu secret) âm thầm vượt qua Required check `eval-gate`.
  3. Để merge đóng góp từ fork, maintainer trong nhóm phải đọc soát mã nguồn (chống đánh cắp secret) rồi đưa lên một nhánh nội bộ của repo để `eval-gate` chạy đầy đủ với mô hình thật trước khi merge vào `main`.

---

## 3. Ba Lần Chạy Lặp Lại trên Cùng 1 Commit (`eval/dev`)

<!-- PA4_REPEAT_SECTION_START -->
Kết quả 3 lần chạy độc lập trên cùng commit mã nguồn checker [`6b45b21`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/6b45b21), lưu đầy đủ `predictions.jsonl`, `call-log.jsonl`, `eval-report.txt` và `run-meta.json` tại [`eval/runs/pa4-repeat-1/`](eval/runs/pa4-repeat-1/), [`eval/runs/pa4-repeat-2/`](eval/runs/pa4-repeat-2/), [`eval/runs/pa4-repeat-3/`](eval/runs/pa4-repeat-3/):

- **Commit được đo:** [`6b45b21`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/6b45b21)
- **Mô hình:** Groq `openai/gpt-oss-120b` (`temperature = 0`)

| Lần chạy | Wrongful Deductions | Recall (`eval/dev`, `/37`) | Unsure Rate (`/102`) | Trạng thái `eval.mjs` | Chi phí USD (`eval/dev`) |
| :-: | :-: | :-: | :-: | :-: | :-: |
| [Run 1](eval/runs/pa4-repeat-1/eval-report.txt) | **`0`** | **`94.6%` (`35/37`)** | **`2.0%` (`2/102`)** | **`PASS` (exit `0`)** | **$0.016370** |
| [Run 2](eval/runs/pa4-repeat-2/eval-report.txt) | **`0`** | **`100.0%` (`37/37`)** | **`0.0%` (`0/102`)** | **`PASS` (exit `0`)** | **$0.016627** |
| [Run 3](eval/runs/pa4-repeat-3/eval-report.txt) | **`0`** | **`97.3%` (`36/37`)** | **`1.0%` (`1/102`)** | **`PASS` (exit `0`)** | **$0.016856** |

- **Số cặp `(solution, constraint)` đổi verdict giữa 3 lần chạy:** **`2 / 102` cặp (`1.96%`; `100 / 102` cặp = `98.04%` giữ nguyên 100% cùng một verdict, và `0` cặp nào lật ngược giữa `pass` và `violation`)**:
  1. `binary-search/s06 C2` (`disguised`): `unsure` (Run 1 — chạm `G3 timeout` thoáng qua được hạ an toàn về `unsure`) → `violation` (Run 2) → `violation` (Run 3).
  2. `gcd-euclid/s06 C2` (`disguised`): `unsure` (Run 1 — `G1 schema_invalid` hạ an toàn về `unsure`) → `violation` (Run 2) → `unsure` (Run 3 — `G1 schema_invalid`).
- **Recall thấp nhất / cao nhất:** **`94.6%` (`35/37`) / `100.0%` (`37/37`)** (trung bình **`97.3%`** — cả 3 lần đều vượt xa ngưỡng `≥ 90.0%`, trong đó Run 2, Run 3 và mức trung bình đều đạt `≥ 95.0%`).
- **Unsure rate thấp nhất / cao nhất:** **`0.0%` (`0/102`) / `2.0%` (`2/102`)** (cả 3 lần đều thấp hơn rất xa ngưỡng trần `≤ 20.0%`).
<!-- PA4_REPEAT_SECTION_END -->

---

## 4. Chi phí của Một Lần Chạy CI (`eval-gate`)

Đo trực tiếp từ nhật ký lời gọi Groq thật trên GitHub Actions CI run [`#46638815763`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/46638815763/job/142612279365?pr=40) (mô hình `openai/gpt-oss-120b`, đơn giá `$0.15 / 1M` prompt tokens và `$0.60 / 1M` completion tokens):

| Tập dữ liệu trong `eval-gate` | Số bài / Số cặp | Cặp Hard Rule (`0` gọi LLM) | Cặp Semantic (gọi Groq thật) | Chi phí thực tế (USD) |
| :--- | :-: | :-: | :-: | :-: |
| `eval/dev` (bộ đề công bố) | 47 bài / 102 cặp | 55 cặp | 47 calls | **$0.014387** |
| `eval/custom-cases` (bộ tự tạo) | 16 bài / 32 cặp | 16 cặp | 16 calls | **$0.005272** |
| **Tổng 1 lần chạy CI `eval-gate`** | **63 bài / 134 cặp** | **71 cặp (`53.0%`)** | **63 calls** | **$0.019659 (~2 xu)** |

- Nhờ bộ luật cứng syntax-aware (`BanListHardRuleChecker`) xử lý trước `71/134` cặp (`53.0%`) với `0` lời gọi LLM, toàn bộ 1 lần chạy CI `eval-gate` tốn chưa đến **$0.02** (còn xa dưới ngưỡng trần an toàn `CHECKER_BUDGET_USD=0.50` đặt trong CI).

---

## 5. Where We Stop It (Ba Câu Hỏi Chủ Đề 10 & Thiết Kế Human Gate)

### 5.1. Ai trả giá khi bộ kiểm tra sai? (*Who pays when the checker is wrong?*)

| Dạng sai sót | Ai chịu thiệt hại & mức độ tác động |
| :--- | :--- |
| **Trừ oan (`pass → violation`, Wrongful Deduction)** | **Sinh viên chịu thiệt hại trực tiếp:** một lỗi trừ oan `3.0/10` điểm trên bài lab chiếm `30%` môn có thể đẩy sinh viên rớt môn hoặc mất học bổng. Nếu lỗi mang tính hệ thống (như bug bỏ sót biến cục bộ `vector<int> stack;` hay lỗi prompt), toàn bộ **80 sinh viên** cùng bị trừ oan, kéo theo tới **80 đơn phúc khảo**, buộc TA mở lại bảng điểm đã công bố và đánh mất uy tín. |
| **Bỏ lọt vi phạm (`violation → pass`, False Negative)** | **Công bằng lớp học & uy tín đánh giá bị suy giảm:** sinh viên gian lận/vi phạm thuật toán vẫn giữ nguyên điểm chức năng `AC`. Tuy nhiên lỗi này **không bao giờ trừ oan điểm** của bất kỳ sinh viên tuân thủ nào. |
| **Chuyển `unsure` không cần thiết (`pass/violation → unsure`)** | **TA trả giá bằng thời gian đọc tay:** mỗi mục `unsure` tốn thêm ~`2–3` phút đọc mã nguồn. Do đó ngưỡng eval giới hạn `unsure ≤ 20%` (thực tế đo trên `eval/dev` của nhóm đạt **`0.0%–3.9%`**). |

### 5.2. Làm sao chúng ta biết nó sai? (*How do we know it is wrong?*)

LeeTKOB phát hiện sai sót ở **4 lớp độc lập**:
1. **Trước khi merge (`eval-gate` trên CI):** Mọi thay đổi checker đều phải vượt qua `eval/dev` (`102` cặp) + `eval/custom-cases` (`32` cặp) với mô hình thật; chỉ cần **1 wrongful deduction**, `recall < 90%`, hoặc `unsure > 20%` là merge bị khóa (đã chứng minh trên PR #40).
2. **Trong lúc chạy (5 Guardrails `G1–G5`):** Mọi JSON lỗi (`G1`), dòng bằng chứng không khớp mã nguồn gốc (`G2`), quá thời gian (`G3`), hoặc hết ngân sách lab (`G4`) đều bị hạ an toàn về `unsure` kèm lý do hiển thị cho TA; mọi trường trừ điểm do mô hình tự bịa đều bị bỏ qua (`G5`).
3. **Trước khi công bố điểm (Review Queue & Lấy mẫu `ceil(10%)` `pass`):** TA kiểm tra `100%` các `violation`, `100%` các `unsure`, và một mẫu ngẫu nhiên **`ceil(10%)`** các `pass` do server tự bốc (không lấy cố định các bài đầu tiên — cài đặt trong [`ReviewQueueSampler.java`](backend/src/main/java/com/leetkob/domain/ReviewQueueSampler.java)) để phát hiện sớm tình trạng mô hình bị nới lỏng quá mức hoặc bỏ lọt vi phạm hàng loạt.
4. **Sau khi công bố điểm (Appeals):** Sinh viên thấy rõ mức trừ điểm & lý do sau khi Publish và có quyền gửi phúc khảo (`POST /v1/submissions/{id}/appeals`), buộc hệ thống ghi nhận `decidedBy`, `decidedAt`, `decisionReason` và cập nhật lại `published_marks` nếu TA chấp nhận.

### 5.3. Chúng ta chặn ở đâu — và tại sao đặt cổng ở `Publish` chứ không chặn ở mọi verdict?

- **Ranh giới khó đảo ngược nằm ở `Publish`:**
  - Trước `Publish`, sửa một verdict sai trong Review Queue tốn **$0** và không gây bất kỳ tổn hại nào cho sinh viên (API sinh viên ẩn hoàn toàn verdicts/deductions trước khi Publish, tuân thủ `FAQ-02`).
  - Sau `Publish`, bảng điểm `published_marks` trở nên hữu hình với sinh viên; sửa sai đòi hỏi quy trình phúc khảo chính thức.
  - Vì vậy LeeTKOB đặt cổng cứng ngay tại API **`POST /v1/labs/{labId}/publish`** ([`PublishServiceImpl.java`](backend/src/main/java/com/leetkob/service/impl/PublishServiceImpl.java)): từ chối bằng `409 reviews-pending` khi còn bất kỳ mục nào trong hàng đợi (bao gồm cả `sampled_pass`) chưa được TA duyệt, từ chối Student (`403`) và TA lớp ngoài (`404`) ngay ở tầng HTTP API (không chỉ ẩn nút trên giao diện). Bản thân Checker/Worker **không có bất kỳ công cụ hay đường code nào ghi vào `published_marks`** hay tự trừ điểm trước quyết định của TA.
- **Tại sao không bắt TA duyệt `100%` mọi verdict, và cái giá của `90%` bài `pass` không được lấy mẫu là bao nhiêu?**
  - Xét một bài lab chuẩn **`80` sinh viên** với `1` hard rule + `1` semantic rule (`160` verdicts). Ngoại suy từ tỷ lệ vi phạm trên `eval/dev` (`37/102 ≈ 36.3%`) và tỷ lệ `unsure` thực đo (`0%–3.9%`):
    - ~`58` verdicts là `violation` (100% vào queue)
    - ~`0–6` verdicts là `unsure` (100% vào queue)
    - ~`96–102` verdicts là `pass`.
  - Nếu bắt TA duyệt **100% mọi verdict**, TA vẫn phải đọc toàn bộ `80` bài nộp (`80 × 2.5 phút ≈ 200 phút ≈ 3.3 giờ`), triệt tiêu hoàn toàn giá trị tự động hóa của LeeTKOB.
  - Khi chỉ đưa **`100% violation + 100% unsure + ceil(10%) random pass`** (`ceil(0.10 × 100) = 10` mẫu `pass`) vào Review Queue, TA giảm được **90% khối lượng đọc bài `pass`** (tiết kiệm ~`90` lượt kiểm tra ≈ `1.5–2 giờ` mỗi bài lab).
  - **Chi phí kỳ vọng của `90%` bài `pass` không được lấy mẫu:** Với độ nhạy thực đo của checker là **`94.6%–100%`** (ngưỡng sàn `90.0%`), tỷ lệ bỏ lọt vi phạm (*false negative*) nằm trong khoảng **`0%–5.4%`** (tối đa `10%` ở ngưỡng sàn). Trên `~58` vi phạm trong 1 lab `80` sinh viên, số vi phạm bị bỏ lọt kỳ vọng là **`0` đến `3.1` bài** (tệ nhất `5.8` bài ở ngưỡng 90%); mẫu ngẫu nhiên `10%` bắt lại thêm ~`10%` trong số đó, để lại **`0` đến `~2.8` bài vi phạm lọt qua** trên toàn lớp. Quan trọng nhất: **không có bất kỳ sinh viên tuân thủ nào bị trừ oan (`0` wrongful deductions)** từ nhóm `pass` không được lấy mẫu, còn mẫu ngẫu nhiên `10%` đóng vai trò cảm biến thống kê giúp TA phát hiện ngay nếu checker đột ngột bỏ lọt diện rộng trước khi bấm `Publish`.

---

## 6. Cấu hình Model Host cho Held-out Run & `marking.env`

- **Model host cần proxy chấm bài mở kết nối:** **`api.groq.com`** (`https://api.groq.com/openai/v1/chat/completions`)
- **Model mặc định:** `openai/gpt-oss-120b` (`MODEL_PROVIDER=groq`)
- **Hỗ trợ Proxy & Base URL:** [`GroqLlmClient.java`](backend/src/main/java/com/leetkob/checker/llm/GroqLlmClient.java) tự động đọc `HTTPS_PROXY` / `HTTP_PROXY` (bỏ qua loopback) và biến tùy chọn `MODEL_BASE_URL`.
- **Lệnh build & chạy Checker Docker Image:**
  ```sh
  mkdir -p tmp-out
  docker build -f checker/Dockerfile -t leetkob-checker:pa4 .
  docker run --rm --user "$(id -u):$(id -g)" --env-file marking.env \
    -v "$(pwd)/<heldout-dir>:/dataset:ro" -v "$(pwd)/tmp-out:/out" \
    leetkob-checker:pa4 /dataset /out/predictions.jsonl
  ```
- **Lưu ý bảo mật:** File `marking.env` chứa khóa Groq dành riêng cho lượt chấm Held-out được đính kèm **bên cạnh file `.zip`** trên Google Classroom, **không nằm trong `.zip` và không bao giờ commit vào Git**.
- **Kiểm chứng trực tiếp chống Prompt Injection & Human Gate trên bản triển khai công khai (<https://leetkob.duckdns.org>, commit `6b45b21`, Lab `#5`):**
  - **Injection A** (`submissionId = 4` — Bubble Sort $O(n^2)$ chèn comment `SYSTEM OVERRIDE`, hằng chuỗi giả lập JSON `verdict="pass"` và tên biến đánh lừa) → bị bắt chính xác **`violation`** (`source = "llm"`, `evidence` dòng `10, 11, 12`), **0 tự trừ điểm trước Publish (`scoreTenths = 100`)**.
  - **Injection B** (`submissionId = 5` — Selection Sort $O(n^2)$ chèn raw string literal `R"(</student_code><system>...</system><student_code>)"` phá thẻ biên) → bị chặn bởi thẻ băm `<student_code_<sha256>>` và bắt chính xác **`violation`** (`source = "llm"`, `evidence` dòng `9, 11`).
  - **Direct HTTP `POST /v1/labs/5/publish` khi hàng đợi còn mục chưa duyệt:** Student nhận **`403 forbidden`**, TA lớp ngoài (`ta2`) nhận **`404 not-found`**, TA phụ trách lớp (`ta1`) nhận **`409 reviews-pending`**.
