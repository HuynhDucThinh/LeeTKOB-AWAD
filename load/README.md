# Load Test Seed & Runner (`load/`)

## 1. Seed 80 tài khoản sinh viên & Lab mẫu (Idempotent)

Chạy lệnh sau từ thư mục gốc repository (yêu cầu container PostgreSQL `leetkob-postgres` đang chạy và đã migrate):

```sh
node load/seed.mjs
```

> Có thể tùy chỉnh tên container/DB qua biến môi trường: `POSTGRES_CONTAINER`, `DB_USERNAME`, `POSTGRES_DB`.

### Dữ liệu được tạo (an toàn khi chạy lại nhiều lần)

- **Lớp học:** `id = 99` (`LOAD-TEST`)
- **TA:** `load-ta@leetkob.edu` / `LoadTa@123`
- **80 tài khoản sinh viên:** `load-stu-01@leetkob.edu` → `load-stu-80@leetkob.edu` (mật khẩu mặc định: `LoadTest@123`)
- **Bài Lab:** `id = 99` (*Load Test Lab: Sum of Two Integers*) gồm `1` test case (`Sample 1`), `1` Hard Rule (`C1`: cấm `goto`), và `1` Semantic Rule (`C2`: dùng hàm helper tính tổng).

---

## 2. Chạy Load Test 80 bài nộp đồng thời bằng Docker (Không mount volume)

Script `load/load-test.mjs` không dùng thư viện ngoài (chạy trực tiếp trên `node:22-alpine` với `fetch` tích hợp), chỉ cần `BASE_URL` và thông tin đăng nhập qua biến môi trường:

### Build image

```sh
docker build -t leetkob-load ./load
```

### Chạy kiểm thử tải (đúng chế độ giảng viên chấm: không mount, chỉ dùng mạng)

```sh
docker run --rm \
  -e BASE_URL="https://<your-public-domain>" \
  -e LAB_ID="99" \
  -e STUDENT_PASSWORD="<student-password>" \
  -e TA_EMAIL="load-ta@leetkob.edu" \
  -e TA_PASSWORD="<ta-password>" \
  leetkob-load
```

### Biến môi trường tùy chọn

| Biến | Mặc định | Mô tả |
| :--- | :--- | :--- |
| `BASE_URL` *(bắt buộc)* | — | URL gốc của hệ thống (ví dụ `https://leetkob.example.com`) |
| `LAB_ID` | `99` | ID bài Lab nhận 80 bài nộp |
| `STUDENT_COUNT` | `80` | Số tài khoản sinh viên khác nhau cùng nộp bài |
| `STUDENT_EMAIL_PREFIX` | `load-stu-` | Tiền tố email (`load-stu-01` .. `load-stu-80`) |
| `STUDENT_EMAIL_DOMAIN` | `leetkob.edu` | Tên miền email sinh viên |
| `STUDENT_PASSWORD` | `LoadTest@123` | Mật khẩu của 80 tài khoản sinh viên |
| `TA_EMAIL` / `TA_PASSWORD` | `load-ta@leetkob.edu` / `LoadTa@123` | Tài khoản TA lớp 99 để đọc tổng chi phí LLM & số dòng DB kiểm tra trùng lặp |
| `TIMEOUT_MS` | `900000` (15 phút) | Thời gian chờ tối đa cho 80/80 bài ra kết quả cuối |

### Các chỉ số script tự động báo cáo

1. Số bài được gửi & thời gian phát hết 80 request (mục tiêu `<= 10s`).
2. Số bài được chấp nhận (`HTTP 201`), số bài đạt kết quả chấm cuối cùng (kèm phân bố `AC`/`WA`/`CE`/`RE`/`TLE`).
3. Số bài thất bại kèm phân bố mã HTTP, số lần retry `429`, và tổng số phản hồi `5xx`.
4. Số bài bị tạo trùng lặp (*duplicates*, đối chiếu cả ID trả về lẫn số dòng mới trong DB; dùng `Idempotency-Key` riêng cho từng tài khoản/đợt chạy).
5. Độ trễ từ lúc nộp đến khi có kết quả cuối (`p50`, `p95` — cả phía client lẫn phía server).
6. Thời gian xả rỗng hàng đợi (*queue drain time*).
7. Số bài nộp đi tới mô hình LLM (tách riêng số bài bị bỏ qua do chạm `cost cap` hoặc `MODEL_OFF`).
8. Chi phí gọi mô hình của đợt chạy (`delta USD`, `before`, `after`, `cap`).
