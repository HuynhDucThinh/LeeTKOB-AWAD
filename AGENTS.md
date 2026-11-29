# Quy tắc làm việc cho AI Agent — Dự án LeeTKOB (`AGENTS.md`)

Tài liệu này là nguồn quy tắc duy nhất cho mọi trợ lý lập trình AI (Claude Code, Codex, Cursor, Antigravity) làm việc trên repository này. File `CLAUDE.md` nạp trực tiếp nội dung từ đây.

## 1. Stack

- **Backend & Worker (`backend/`):** Java 21 LTS, Spring Boot 4.1.1, Gradle Wrapper (`./gradlew` / `gradlew.bat`), Spring Data JPA + JDBC + H2 SQL (`MODE=PostgreSQL`) / PostgreSQL 16 + Flyway, chuẩn lỗi HTTP Problem Details (RFC 9457).
- **Frontend (`frontend/`):** React 18 + TypeScript + Vite + Zustand (token trong RAM) + Axios + Server-Sent Events (SSE).
- **C++ Sandbox, Checker & Hạ tầng (`sandbox/`, `checker/`, `deploy/`):** Docker C++ Sandbox cô lập 9 lớp (`M1–M9`), bộ phân tích cú pháp C++ Hard Rules + Groq `openai/gpt-oss-120b` + 5 Guardrails (`G1–G5`), `CheckerCliMain` (`MODEL_OFF=1`), Caddy 2 Auto-HTTPS.
- **Trình điều phối lệnh gốc:** Node.js ≥ 22 (`package.json` + `scripts/gradlew.mjs`) giúp đồng nhất lệnh kiểm tra trên Windows, macOS và Linux CI.

## 2. Commands

Chạy từ thư mục gốc của repository. Cả 5 lệnh kiểm tra dưới đây đều chỉ đọc (read-only), trả về mã thoát khác `0` khi có lỗi, và được gọi **giống hệt nhau** trên máy cá nhân lẫn trong GitHub Actions CI:

```sh
npm run lint          # Kiểm tra quy tắc mã nguồn Java bằng Checkstyle
npm run format:check  # Kiểm tra định dạng chuẩn Google Java Format bằng Spotless
npm run typecheck     # Kiểm tra kiểu dữ liệu và biên dịch toàn bộ main + test
npm test              # Chạy toàn bộ Unit Tests và HTTP Contract Tests (JUnit 5, 0 gọi mạng)
npm run sec:scan      # Quét lộ lọt secret trên toàn bộ lịch sử Git
```

- Lệnh gộp cả 5 cổng kiểm tra: `npm run check`.
- Lệnh tự động sửa định dạng (chỉ dùng dưới máy local): `npm run format`.
- Bắt buộc chạy xanh cả 5 lệnh kiểm tra trước khi mở hoặc cập nhật bất kỳ Pull Request nào.

## 3. Conventions

- **Tuân thủ tuyệt đối Syllabus Rule (`AI-LOG A17`):** Mọi phán quyết của Hard Rules và LLM (`pass` / `violation` / `unsure`) chỉ được lưu vào hàng đợi duyệt của trợ giảng (`review_items`). Không bao giờ tự động trừ điểm sinh viên hoặc trả `constraint_verdicts` / `deduction` / `evidence` cho sinh viên trước khi trợ giảng duyệt xong toàn bộ hàng đợi và bấm **Publish**.
- Đọc kỹ hợp đồng đặc tả tại `docs/contract/publish-lab.md` trước khi sửa mã nguồn trong `backend/src/main/`. Mọi phản hồi lỗi trên `/v1/**` phải tuân thủ chuẩn **RFC 9457 (`application/problem+json`)** kèm `Cache-Control: no-store` và `X-Content-Type-Options: nosniff`.
- Kiểm tra quyền sở hữu lớp của trợ giảng (`ta_classes`) cả trước khi phân tích cú pháp body lẫn bên trong giao dịch ghi (`@Transactional`) để chống rò rỉ trạng thái bài lab của lớp khác (`404 not-found`, truy vết `AI-LOG A07`, PR #2).
- Lưu biên nhận công bố (`publications`), bản chụp điểm số (`published_marks`) và sự kiện kiểm toán (`publication_audit`) nguyên tử (atomic) trong cùng một giao dịch SQL. Tuần tự hóa bằng khóa dòng ở DB (`SELECT … FOR UPDATE` trên `labs`), không bằng khóa trong JVM (`AI-LOG A11`, PR #6).
- Hàng đợi chấm bài bền vững (`judge_jobs`) sử dụng `SELECT … FOR UPDATE SKIP LOCKED` trên tiến trình Worker tách biệt (`LEETKOB_ROLE=worker`), đảm bảo chấm và lưu đúng 1 bộ phán quyết (`exact-once` `Q1`).
- Luật cứng có nhận thức cú pháp C++ (`BanListHardRuleChecker`) luôn chạy trước cho mọi ràng buộc `"Do not use"` / `"Do not call"` có tên trong dấu backtick (`0` lời gọi LLM). Trước khi gọi LLM cho ràng buộc ngữ nghĩa, bắt buộc xóa sạch comment và ẩn danh PII sinh viên nhưng giữ nguyên số dòng 1-based (`AI-LOG A17`, `A18`).
- Xác thực luôn fail-closed: thiếu hoặc yếu `DEMO_AUTH_TOKEN` / `JWT_SECRET` (hoặc thiếu `MODEL_API_KEY` khi chạy worker với `MODEL_OFF=false`) thì máy chủ không khởi động; định danh giả lập của bộ test chỉ được nằm trong `src/test` (`AI-LOG A09`, `A18`).
- Mọi biến trong `backend/.env.example` và `frontend/.env.example` phải được code đọc thật, và mọi biến code đọc phải được khai báo trong `.env.example` tương ứng (`AI-LOG A09`).
- Khi kiểm thử trạng thái không có tác dụng phụ (no-side-effect) trên cơ sở dữ liệu, truy vấn trực tiếp giá trị vô hướng `COUNT(*)` trên từng bảng (`AI-LOG A03`).
- Mọi thay đổi sau khi bật bảo vệ nhánh `main` đều phải đi qua Pull Request (merge commit, không squash) và điền đầy đủ `.github/pull_request_template.md`. Tuân thủ nghiêm ngặt 3 tầng quyền hạn trong `docs/permissions.md` và `.claude/settings.json`.

## 4. Never

- **Không bao giờ** đưa secret (API key như `MODEL_API_KEY` / `gsk_...`, token, mật khẩu) vào mã nguồn, file test, log, lịch sử commit, trình duyệt, hay vào trong môi trường Docker Sandbox chạy code C++ của sinh viên.
- **Không bao giờ** gắn `-v /var/run/docker.sock`, `--privileged`, `--env-file`, host bind mounts, mạng (phải dùng `--network none`), quyền `root`, hoặc `-e MODEL_API_KEY` vào lệnh chạy container Sandbox (`M1–M9`).
- **Không bao giờ** viết bài kiểm thử giới hạn bộ nhớ Sandbox (1 GiB OOM `M4`) mà không ghi và đọc lại vùng nhớ đã cấp phát (`volatile` read-back chống trình biên dịch tối ưu hóa xóa bỏ cấp phát).
- **Không bao giờ** sửa đổi bất kỳ byte nào của bộ dữ liệu đánh giá gốc trong `eval/dev/` (`eval.mjs`, `labels.jsonl`, các file đề và `.cpp` gốc), hoặc nới lỏng/chỉnh sửa bài test hiện có hay nhãn trong `eval/custom-cases/labels.jsonl` trong commit nhằm ép bước kiểm tra đang đỏ thành xanh.
- **Không bao giờ** nhắc tên/ID bài toán hoặc lời giải của tập dev-set, hay trích dẫn mã nguồn dev-set vào bên trong prompt (`PromptBuilder`) hoặc bộ luật cứng (`checker/hard/`).
- **Không bao giờ** gọi mô hình LLM thật từ Unit Tests / Contract Tests (phải dùng fake model và 0 kết nối mạng), và **không bao giờ** commit kết quả chạy model thật (`eval/runs/`) mà nhật ký `call-log.jsonl` thiếu `provider_request_id` thật của nhà cung cấp.
- **Không bao giờ** để phán quyết của mô hình tự động thay đổi điểm số sinh viên hoặc hiển thị khoản trừ điểm cho sinh viên mà không có bước duyệt của trợ giảng và hành động **Publish** ở giữa, hoặc dùng đầu ra mô hình mà không qua kiểm tra JSON Schema (`G1`) và giới hạn thời gian Timeout (`G3`) (*Syllabus Rule*).
- **Không bao giờ** bỏ qua bước kiểm tra quyền sở hữu lớp (`ta_classes` — `AI-LOG A07`), dùng cờ trong RAM cho Idempotency (`AI-LOG A06`), thêm hook/cờ chỉ phục vụ test vào `src/main` (`AI-LOG A11`), thêm `|| true` / `continue-on-error: true` / `--passWithNoTests` / `catch {}` rỗng trong script kiểm tra (`AI-LOG A10`), hoặc push trực tiếp / force-push lên nhánh `main` (`AI-LOG A12`).

## 5. Ba tầng quyền hạn của agent (chi tiết: `docs/permissions.md`, thực thi: `.claude/settings.json`)

- **Được làm ngay (allowed):** đọc mã nguồn và tài liệu; chạy `npm run lint|format:check|typecheck|test|sec:scan|check`; `git status|diff|log`; sửa `backend/src/main/` và `frontend/src/`; sửa `backend/.env.example` và `frontend/.env.example` (không bao giờ `.env`).
- **Phải hỏi trước (ask first):** sửa bất kỳ file trong `backend/src/test/`, `.github/`, `docs/contract/`, `backend/build.gradle.kts`, `package.json`, `schema.sql`, `db/migration/`; thêm hoặc nâng cấp dependency; `git commit`, `git push` nhánh tính năng, mở hoặc merge PR.
- **Không bao giờ (never):** đọc hoặc ghi bất kỳ file `.env` nào; đưa secret vào repo; `git push origin main`, `--force`, tắt branch protection, xoá tag/nhánh; nới hoặc xoá assertion để làm xanh CI; sửa `eval/dev/` hoặc `labels.jsonl`.
