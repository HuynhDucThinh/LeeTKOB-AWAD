# LeeTKOB Backend (`backend/`)

Khối Backend & Worker của **LeeTKOB** được xây dựng trên **Java 21 LTS** và **Spring Boot 4.1.1** (quản lý bằng Gradle Wrapper `./gradlew` / `gradlew.bat`), bao gồm:

- **HTTP API & SSE (`LEETKOB_ROLE=api`):** Quản trị lớp học/tài khoản (`admin`), quản lý bài Lab (`ta`), nộp bài C++ kèm luồng trạng thái thời gian thực SSE (`student`), hàng đợi duyệt ràng buộc của trợ giảng (**TA Review Queue**), công bố điểm nguyên tử (`POST /v1/labs/{labId}/publish` chuẩn RFC 9457) và phúc khảo (**Appeals**).
- **Judge Worker & C++ Docker Sandbox (`LEETKOB_ROLE=worker`):** Hàng đợi bền vững PostgreSQL (`judge_jobs` với `SELECT … FOR UPDATE SKIP LOCKED`, đảm bảo `exact-once` `Q1`) và `DockerSandboxRunner` thực thi 9 lớp cô lập bảo mật (`M1–M9`).
- **Constraint Checker Core & CLI (`com.leetkob.checker.*`):** Bộ xóa comment & ẩn danh PII bảo toàn dòng 1-based, luật cứng C++ có nhận thức phạm vi (`BanListHardRuleChecker`), tích hợp **Groq `openai/gpt-oss-120b`** kèm 5 hàng rào bảo vệ (`G1–G5`), và công cụ dòng lệnh `CheckerCliMain` (`MODEL_OFF=1`).

## Tài liệu Hướng dẫn Khởi chạy & Kiểm tra

Để tránh trùng lặp tài liệu, toàn bộ hướng dẫn cài đặt môi trường, cấu hình `backend/.env`, khởi chạy PostgreSQL + Docker Sandbox + Backend + Frontend và chạy bộ kiểm tra chất lượng được tập trung tại:

- **Hướng dẫn khởi chạy chi tiết từ A–Z:** [`../docs/README_RUN.md`](../docs/README_RUN.md)
- **Tổng quan dự án, 5 lệnh kiểm tra chuẩn & Checker CLI:** [`../README.md`](../README.md)
- **Hợp đồng API công bố điểm (`POST /v1/labs/{labId}/publish`):** [`../docs/contract/publish-lab.md`](../docs/contract/publish-lab.md)
