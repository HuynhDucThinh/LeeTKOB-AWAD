# Hướng Dẫn Khởi Chạy Toàn Diện Hệ Thống LeeTKOB (`docs/README_RUN.md`)

Tài liệu này hướng dẫn chi tiết cách thiết lập cơ sở dữ liệu, Docker C++ Sandbox, cấu hình biến môi trường và khởi chạy đầy đủ **Backend (Spring Boot 4.1.1 / Java 21)** cùng **Frontend (React 18 + Vite)** theo kiến trúc hiện tại của cột mốc `PA#3`.

---

## 1. Yêu Cầu Môi Trường (Prerequisites)

Đảm bảo máy tính đã cài đặt đầy đủ:

- **Java JDK 21 LTS** (Eclipse Temurin hoặc OpenJDK 21): `java -version`
- **Node.js ≥ 22** và **npm**: `node -v && npm -v`
- **Docker Desktop** (trên Windows/macOS) hoặc **Docker Engine + Compose** (trên Linux): `docker --version && docker compose version`

---

## 2. Bước 1: Khởi Chạy PostgreSQL & Build C++ Sandbox Image

Mở terminal tại **thư mục gốc repository**:

```sh
# Tạo & chạy PostgreSQL 16 (cổng 5432) đồng thời build image C++ Sandbox (leetkob-sandbox:latest)
docker compose up -d
```

- Nếu container `leetkob-postgres` đã được tạo từ lần chạy trước, chỉ cần bật lại và kiểm tra image sandbox:

```sh
docker start leetkob-postgres
docker build -t leetkob-sandbox:latest ./sandbox
```

- Kiểm tra trạng thái:
  - `docker ps` thấy `leetkob-postgres` đang `Up` ở cổng `5432`.
  - `docker images leetkob-sandbox` thấy tag `latest`.

> **Lưu ý về Schema & Seed tự động:** Khi Backend khởi động, **Flyway** tự động thực thi các migration `V1`–`V4` để tạo đủ 18 bảng, và **`DemoAccountSeeder`** tự động khởi tạo idempotent **2 lớp học** (`Class 10`, `Class 20`) cùng **5 tài khoản mẫu** (không tạo sẵn bài Lab để TA tạo trực tiếp trên giao diện theo đúng Rubric `PA#3`). Không cần chạy `npm run db:seed` khi thử nghiệm luồng `PA#3`.

---

## 3. Bước 2: Cấu Hình `backend/.env` & Khởi Chạy Backend

### 3.1. Tạo file `backend/.env`

Copy mẫu từ [`backend/.env.example`](../backend/.env.example):

```powershell
# Windows PowerShell (tại thư mục gốc)
Copy-Item backend\.env.example backend\.env
```

```sh
# macOS / Linux (tại thư mục gốc)
cp backend/.env.example backend/.env
```

Điền nội dung cấu hình phát triển cục bộ vào `backend/.env` *(tuyệt đối không commit file `.env` lên Git)*:

```properties
# Server
SERVER_HOST=127.0.0.1
SERVER_PORT=8080

# Database (PostgreSQL)
DATABASE_URL=jdbc:postgresql://localhost:5432/leetkob
DB_USERNAME=postgres
DB_PASSWORD=postgres

# Auth & Security (Fail-Closed: tối thiểu 32 ký tự)
DEMO_AUTH_TOKEN=<replace-with-local-demo-token-at-least-32-chars>
JWT_SECRET=<replace-with-local-jwt-secret-at-least-32-chars>
JWT_EXPIRATION_MS=86400000
JWT_COOKIE_SECURE=false

# CORS
CORS_ALLOWED_ORIGINS=http://localhost:5173,http://127.0.0.1:5173

# Worker & C++ Docker Sandbox
# Đặt LEETKOB_SANDBOX_ENABLED=true để chấm C++ thật qua Docker; false để dùng MockSandboxRunner
LEETKOB_ROLE=all
LEETKOB_SANDBOX_ENABLED=true
SANDBOX_IMAGE=leetkob-sandbox:latest

# Version Metadata
LEETKOB_VERSION_COMMIT=dev
LEETKOB_VERSION_TAG=pa3
LEETKOB_VERSION_DEPLOYED_AT=

# LLM Constraint Checker
# Đặt MODEL_OFF=true nếu muốn chạy offline không cần MODEL_API_KEY (semantic trả về unsure)
MODEL_PROVIDER=groq
MODEL_NAME=openai/gpt-oss-120b
MODEL_API_KEY=<your-groq-api-key>
MODEL_OFF=false
```

### 3.2. Khởi chạy Backend

Spring Boot tự động nạp `backend/.env` qua cấu hình `optional:file:.env[.properties]` trong `application.yml`. Mở **Terminal 1**:

```powershell
# Windows (PowerShell)
cd backend
.\gradlew.bat bootRun
```

```sh
# macOS / Linux (hoặc chạy `npm start` từ thư mục gốc)
cd backend
./gradlew bootRun
```

Khi khởi động thành công, log sẽ hiển thị:
- `JudgeWorker background loop enabled for role=all, sandboxRunner=DockerSandboxRunner` *(nếu `LEETKOB_SANDBOX_ENABLED=true`)*
- `Started LeetKobApplication in ... seconds` → Backend sẵn sàng tại `http://127.0.0.1:8080`.

---

## 4. Bước 3: Cài Đặt & Khởi Chạy Frontend (React + Vite)

Mở **Terminal 2**:

```sh
cd frontend
npm install   # chỉ cần chạy ở lần đầu tiên hoặc khi có dependency mới
npm run dev
```

Mở trình duyệt tại **`http://localhost:5173`**.

---

## 5. Bước 4: Tài Khoản Kiểm Thử & Luồng Chạy End-to-End

Tất cả 5 tài khoản do `DemoAccountSeeder` tạo sẵn (trùng khớp với [`PA3.md`](../PA3.md)):

| Vai trò | Email | Mật khẩu | Lớp được phân công |
| :--- | :--- | :--- | :--- |
| **Admin** | `admin@leetkob.edu` | `Admin@123` | Quản trị hệ thống & phân quyền lớp |
| **TA 1** | `ta1@leetkob.edu` | `Ta1@1234` | `CSC13114-A` (`Class 10`) |
| **TA 2** *(kiểm tra cô lập `T1`)* | `ta2@leetkob.edu` | `Ta2@1234` | `CSC13114-B` (`Class 20`) |
| **Student 1** | `student1@leetkob.edu` | `Student1@123` | `CSC13114-A` (`Class 10`) |
| **Student 2** | `student2@leetkob.edu` | `Student2@123` | `CSC13114-A` (`Class 10`) |

**Tóm tắt luồng kiểm thử chuẩn `PA#3`:**
1. **`ta1@leetkob.edu`** tạo bài Lab ở `Class 10` kèm test cases (sample + hidden) và ràng buộc (`Hard rule` + `Semantic` kèm mức trừ điểm).
2. **`student1@leetkob.edu`** / **`student2@leetkob.edu`** nộp bài C++ → SSE tự động cập nhật `queued` → `running` → `AC` (hoặc `WA`/`CE`/`TLE`/`MLE` khi chạy Sandbox thật). Trước khi công bố, điểm trừ & bằng chứng ràng buộc hoàn toàn ẩn với sinh viên.
3. **`ta2@leetkob.edu`** truy cập `/ta/labs/<id>` của `Class 10` bị chặn `404 Not Found`.
4. **`ta1@leetkob.edu`** mở **Review Queue** để xem phán quyết từ Hard Rule (`$0`, không gọi LLM) và Groq `openai/gpt-oss-120b` (kèm code gốc / code đã `Stripped` comment & PII), duyệt hết hàng đợi, đảm bảo đã qua `Deadline`, rồi bấm **Publish Marks**.
5. **`student1`** / **`student2`** xem điểm chính thức sau Publish và có thể gửi **Appeal** để TA xét duyệt (`Accept` / `Reject`).

---

## 6. Kiểm Tra Nhật Ký Gọi AI & Dữ Liệu Trong PostgreSQL

Để kiểm tra trực tiếp lịch sử gọi Groq LLM (`llm_call_logs`), kết quả ràng buộc (`review_items`) và điểm đã công bố (`published_marks`) trong container `leetkob-postgres`:

```sh
docker exec -it leetkob-postgres psql -P pager=off -U postgres -d leetkob
```

Một số câu SQL hữu ích bên trong `leetkob=#`:

```sql
-- Lịch sử gọi Groq LLM (model, request_id thật, token, thời gian, chi phí USD, verdict)
SELECT id, lab_id, submission_id, constraint_id, model, provider_request_id,
       prompt_tokens, completion_tokens, latency_ms, cost_usd, verdict, guardrail_reason
FROM llm_call_logs
ORDER BY id DESC
LIMIT 10;

-- Xem JSON đầu ra từ LLM được định dạng đẹp
\x on
SELECT id, submission_id, constraint_id, verdict, jsonb_pretty(raw_response::jsonb) AS llm_json
FROM llm_call_logs
WHERE raw_response IS NOT NULL AND raw_response <> ''
ORDER BY id DESC
LIMIT 5;
\x off
```

*(Gõ `\q` để thoát khỏi `psql`).*

---

## 7. Các Lệnh Kiểm Tra & Đóng Gói Thường Dùng

Chạy từ **thư mục gốc repository**:

```sh
npm run check         # Chạy tuần tự: sec:scan + lint + format:check + typecheck + test (không cần Docker)
npm run format        # Tự động format mã nguồn Java bằng Spotless
npm run sec:scan      # Quét lộ lọt secret trên toàn bộ lịch sử Git
```

Chạy riêng bộ **10 bài test bảo mật Docker Sandbox (`M1–M9`)** *(yêu cầu Docker đang chạy và đã build `leetkob-sandbox:latest`)*:

```powershell
# Windows PowerShell
cd backend
.\gradlew.bat --no-daemon test -DincludeTags=sandbox
```

```sh
# macOS / Linux
./backend/gradlew -p backend --no-daemon test -DincludeTags=sandbox
```

Chạy kiểm tra **Frontend build** & **Checker CLI (`MODEL_OFF=1`)**:

```sh
cd frontend && npm run build
node scripts/test-pr3c-e2e.mjs
```
