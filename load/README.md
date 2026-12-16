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
