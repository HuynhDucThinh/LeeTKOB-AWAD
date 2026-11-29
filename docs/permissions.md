# Phân quyền cho Trợ lý AI và Quản lý Bí mật (`docs/permissions.md`)

Tài liệu này quy định cụ thể **3 tầng quyền hạn (Three Tiers of Action)** của trợ lý AI khi làm việc trên dự án **LeeTKOB**, cách thức quản lý biến môi trường và hạn mức chi tiêu cho mô hình LLM qua các cột mốc `PA#2` và `PA#3`. Các quy tắc này được thực thi tự động thông qua [`.claude/settings.json`](../.claude/settings.json) và quy trình kiểm tra trên GitHub Actions.

---

## 1. Ba tầng quyền hạn của Trợ lý AI (Three Permission Tiers)

### Tầng 1 — Được phép thực hiện ngay (Allowed / No Prompt)
- Đọc toàn bộ mã nguồn, tài liệu hợp đồng (`docs/contract/`), báo cáo và các tài liệu đặc tả của môn học trong repository.
- Chạy các lệnh kiểm tra tất định, không làm thay đổi trạng thái hệ thống ngoài vùng làm việc:
  - `npm run lint`
  - `npm run format:check`
  - `npm run typecheck`
  - `npm test`
  - `npm run sec:scan`
  - `npm run check`
  - `git status`, `git diff`, `git log`
- Viết hoặc chỉnh sửa mã nguồn trong `backend/src/main/` và `frontend/src/`, cập nhật tài liệu báo cáo theo đúng yêu cầu của hợp đồng.
- Đọc và chỉnh sửa [`backend/.env.example`](../backend/.env.example) và [`frontend/.env.example`](../frontend/.env.example) (chỉ tên biến, không giá trị). Không bao giờ chạm tới `.env`.

### Tầng 2 — Phải hỏi và được con người phê duyệt trước (Ask First)
- Thêm mới, sửa hoặc xoá bất kỳ bài kiểm thử nào trong `backend/src/test/` (thực thi bằng `ask: Edit(backend/src/test/**)` trong `.claude/settings.json`). Theo quy trình của nhóm, chỉ cập nhật phần dựng tình huống test (test setup) khi gỡ bỏ test hooks hoặc khi bổ sung điều khoản hợp đồng mới, tuyệt đối giữ nguyên mọi câu lệnh kiểm tra kết quả (`AI-LOG A13`).
- Thêm mới, nâng cấp hoặc gỡ bỏ bất kỳ thư viện phụ thuộc nào trong `backend/build.gradle.kts` hoặc `package.json`.
- Chỉnh sửa cấu hình đường ống CI/CD (`.github/workflows/`), quy tắc Checkstyle/Spotless, cấu trúc lược đồ cơ sở dữ liệu (`schema.sql`, `db/migration/`), hoặc nội dung hợp đồng đã chốt (`docs/contract/publish-lab.md`).
- Thực hiện các thao tác Git làm thay đổi lịch sử hoặc trạng thái từ xa: `git commit`, `git push` lên nhánh tính năng, mở hoặc hợp nhất (merge) Pull Request trên GitHub.
- Bất kỳ thao tác nào liên quan đến việc kết nối dịch vụ trả phí bên ngoài hoặc thay đổi cài đặt của repository.

### Tầng 3 — Cấm tuyệt đối (Never / Blocked)
- Đọc, in ra màn hình, ghi vào log, hoặc chỉnh sửa file `.env` (`backend/.env`, `frontend/.env`, `.env`) và bất kỳ file nào chứa khóa bí mật thật.
- Đưa token xác thực, mật khẩu cơ sở dữ liệu, hoặc khóa API của mô hình LLM (`MODEL_API_KEY`) vào mã nguồn, lịch sử Git, test fixtures, trình duyệt, hoặc vào bên trong môi trường Docker Sandbox chấm code C++ của sinh viên (`M8–M9`).
- Sửa đổi dữ liệu đánh giá gốc (`eval/dev/`), nhãn đáp án (`labels.jsonl`), hoặc nới lỏng/xóa bỏ các câu lệnh `assert` trong `backend/src/test/` nhằm làm cho một bản build đang lỗi vượt qua cổng kiểm tra CI.
- Chạy các lệnh phá hủy hoặc vượt rào bảo vệ: `git push --force`, `git push origin main`, xóa nhánh bảo vệ, tắt Branch Protection, hoặc dùng `rm -rf`.

---

## 2. Quản lý Biến môi trường (`backend/.env.example` & `frontend/.env.example`)

Tất cả các biến cấu hình của ứng dụng được liệt kê (chỉ gồm tên biến, **không chứa giá trị**) trong [`backend/.env.example`](../backend/.env.example) và [`frontend/.env.example`](../frontend/.env.example):

- File `.env` và mọi biến thể `.env.*` (trừ `.env.example`) đều bị chặn bởi [`.gitignore`](../.gitignore) và [`.dockerignore`](../.dockerignore).
- Ứng dụng áp dụng cơ chế xác thực **fail-closed** ngay lúc khởi động:
  - Nếu `DEMO_AUTH_TOKEN` hoặc `JWT_SECRET` bị bỏ trống hoặc ngắn hơn 32 ký tự, máy chủ từ chối khởi tạo (`AI-LOG A09`).
  - Chỉ tiến trình `LEETKOB_ROLE=worker` (hoặc `all` khi `MODEL_OFF=false`) mới nhận `MODEL_API_KEY`; tiến trình `api` và container C++ Sandbox hoàn toàn không giữ khóa này (`AI-LOG A18`, `A21`).

---

## 3. Nhà cung cấp Mô hình LLM và Hạn mức Chi tiêu (Spending Cap)

- **Tại cột mốc `PA#2`:** Không kích hoạt mô hình (`none`), ngân sách khóa cứng ở mức **USD 0**.
- **Từ cột mốc `PA#3`:**
  - **Nhà cung cấp & Mô hình:** **Groq — `openai/gpt-oss-120b`** (`\$0.15 / 1M` prompt tokens, `\$0.60 / 1M` completion tokens).
  - **Chi phí thực tế cho 1 bài Lab 80 bài nộp `Accepted`:** Khoảng **\$0.0255** (với 1 ràng buộc semantic) đến **\$0.0510** (với 2 ràng buộc semantic); mọi ràng buộc ban-list do Hard Rules xử lý tốn **\$0** (chi tiết số học tại [`README.md`](../README.md) §3.2).
  - **Hạn mức bảo vệ 2 lớp:** (1) Giới hạn chi tiêu cứng trên tài khoản Groq của nhóm, và (2) Trần ngân sách cứng theo từng bài lab trong ứng dụng (`labs.cost_cap_usd`, Guardrail `G4` — tự động ngừng gọi LLM và hạ các ràng buộc còn lại về `unsure (cost_cap_exceeded)` ngay khi chạm trần).
  - **Trong Unit Tests, Contract Tests & Chế độ `MODEL_OFF=1`:** Chi phí luôn bằng **USD 0** (`0` lời gọi mạng).

---

## 4. Quét Bí mật Lịch sử Git và Quy trình Ứng phó Sự cố

- Toàn bộ lịch sử Git (`git log --all -p`) và cây thư mục làm việc được quét tự động ở mỗi lần chạy kiểm tra bằng cả hai lớp:
  1. Script kiểm tra nhanh cục bộ `npm run sec:scan` ([`scripts/secret-scan.mjs`](../scripts/secret-scan.mjs), bao gồm cả mẫu khóa OpenAI `sk-...`, Groq `gsk_...`, GitHub `ghp_...`, Google `AIza...` và Private Key).
  2. Job **`secrets`** bắt buộc trên GitHub Actions sử dụng công cụ **Gitleaks 8.30.1** (được xác thực mã băm SHA-256 chính thức trước khi thực thi).
- **Quy trình ứng phó nếu phát hiện lộ secret:** Ngay lập tức thu hồi và xoay vòng (revoke & rotate) khóa bị lộ trên hệ thống cấp phát, bởi một khi khóa đã xuất hiện trong lịch sử Git hoặc log của phiên chat AI thì phải coi như đã bị lộ công khai (xóa file ở commit kế tiếp không làm biến mất khóa trong `git log -p`). Sau khi xoay vòng khóa mới, ghi nhận trung thực sự cố vào [`AI-LOG.md`](../AI-LOG.md).
