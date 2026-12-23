# Nhật ký Cộng tác với Trợ lý AI — Cột mốc `PA#2` & `PA#3` (`AI-LOG.md`)

**Môn học:** CSC13114 — Lập trình Web Nâng cao (HK1 2026–2027)  
**Nhóm thực hiện (`23120197-23120199-23120228`):**
- **Trà Văn Sỹ** (`23120197` — TV1) — `PA#2`: Bộ quy tắc Harness (`AGENTS.md`, `CLAUDE.md`), Phân quyền 3 tầng, `.env.example`, `secrets`. `PA#3`: Admin/Classes/Labs (`T1`), Review Queue (`H1–H3`), Pass Sampler 10%, Publish & Appeals (`A1–A3`), Triển khai công khai (`A15`, `A16`).
- **Huỳnh Đức Thịnh** (`23120199` — TV3, Nhóm trưởng) — `PA#2`: Kiến trúc phân tầng Spring Boot, CI 5 jobs, Branch Protection, PR #4–#9. `PA#3`: C++ Stripper + Line Map, Syntax-Aware Hard Rules (`D1`), Groq `openai/gpt-oss-120b` + Call Logger, Guardrails `G1–G5`, Checker CLI (`MODEL_OFF=1`) + `checker/Dockerfile`, bộ `eval/` và báo cáo chi phí (`A17`, `A18`, `A19`).
- **Lê Trung Thành Đạt** (`23120228` — TV2) — `PA#2`: Hợp đồng `publish-lab.md`, `coverage.md`, `PublishService` và 32 bài test JUnit 5. `PA#3`: Hàng đợi bền vững `judge_jobs` (`Q1`), `JudgeWorker`, Submissions + SSE, và Docker C++ Sandbox 9 lớp cô lập `M1–M9`.

**Công cụ AI đã sử dụng theo từng phần việc:**
- **Claude Code (cấu hình qua `AGENTS.md`, `CLAUDE.md`, `.claude/settings.json`):** Hỗ trợ phân tích yêu cầu đề bài, soạn thảo khung hợp đồng RFC 9457 (`docs/contract/publish-lab.md`), khởi tạo mã nguồn Spring Boot (`163c426`), tách kiến trúc phân tầng (`ee426da`) và thực hiện 2 thí nghiệm phá vỡ hợp đồng trên [PR #1](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/1) và [PR #2](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/2).
- **Antigravity (AI Coding Assistant) — [PR #4](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/4) → [PR #9](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/9):** Rà soát độc lập toàn bộ repository theo rubric `PA#2`, phát hiện 3 lỗi thực tế do bản khởi tạo của trợ lý trước để lọt (`A09`–`A11`), viết Unit Test bắt lỗi trước (tạo CI run đỏ thật trên PR #4), sửa mã nguồn `src/main/`, loại bỏ toàn bộ test hooks khỏi code chính, chuyển khóa đồng bộ từ JVM sang khóa dòng DB (`SELECT … FOR UPDATE`), và chuẩn hóa hồ sơ bằng chứng.

---

## A01 — Xác định Ranh giới Cột mốc `PA#2` trong Phiên Thiết kế Khởi tạo (`163c426`)

- **Observed (Quan sát khi đưa đề bài LeeTKOB cho AI):** Tài liệu đề bài mô tả toàn bộ hệ thống LeeTKOB (giao diện TA/sinh viên, hàng đợi chấm C++ trong sandbox, bộ kiểm tra ràng buộc bằng LLM và công bố điểm). Khi yêu cầu trợ lý AI đề xuất cấu trúc dự án cho `PA#2`, AI có xu hướng tạo sẵn cả khung thư mục cho UI và client gọi mô hình LLM dù chưa dùng tới ở cột mốc này.
- **Changed (Quyết định của nhóm khi tạo commit khởi tạo [`163c426`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/163c426)):** Đối chiếu Mục 7 của đề bài và Rubric `PA#2`, nhóm chỉ đạo trợ lý AI thu gọn dự án về một khối Backend **Spring Boot 3.4.3 (Java 21)** duy nhất, tập trung toàn bộ độ sâu vào ranh giới công bố điểm bài lab (`POST /v1/labs/{labId}/publish`).
- **Rejected (Đã từ chối):** Từ chối đưa thư mục giao diện chưa chấm điểm hoặc tích hợp SDK gọi mô hình LLM ở `PA#2`. Thiết lập chính sách ngân sách mô hình bằng **USD 0** tại `PA#2` trong `README.md` và `docs/permissions.md`.

---

## A02 — Chuẩn hóa 4 Lệnh Kiểm tra Đa nền tảng Không Phụ thuộc Dịch vụ Rời (`163c426`)

- **Observed (Quan sát khi thiết kế cách chạy kiểm tra cục bộ và trên CI):** Để đáp ứng yêu cầu *"Một bản clone mới làm theo README phải chạy xanh"*, nếu bộ kiểm thử yêu cầu người chấm phải cài Maven toàn cục hoặc bật máy chủ PostgreSQL / Docker rời thì sẽ dễ thất bại trên môi trường chấm bài.
- **Changed (Đã áp dụng ngay từ [`163c426`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/163c426)):** Nhúng trực tiếp **Apache Maven Wrapper 3.3.2 (`mvnw` / `mvnw.cmd`)** vào `backend/`, cấu hình H2 Database chạy ở chế độ tương thích PostgreSQL (`MODE=PostgreSQL`) với đầy đủ ràng buộc khóa ngoại và giao dịch SQL thật, đồng thời tạo trình điều phối mỏng `scripts/mvnw.mjs` để 4 lệnh `npm run lint`, `npm run format:check`, `npm run typecheck`, `npm test` hoạt động giống hệt nhau trên Windows, macOS và Linux CI.
- **Rejected (Đã từ chối):** Từ chối dùng cờ `-DskipTests` hoặc `--passWithNoTests` trong cấu hình Maven; ngược lại, bật `<failIfNoTests>true</failIfNoTests>` trong `maven-surefire-plugin` để đảm bảo nếu không có bài test nào chạy thì CI bắt buộc phải báo đỏ.

---

## A03 — Khẳng định Trạng thái Cơ sở Dữ liệu Không Tác dụng Phụ trên Cả 3 Bảng (`163c426`)

- **Observed (Quan sát khi thiết kế hàm kiểm tra `assertNoPublication` cho Contract Tests):** Đối với điều khoản hợp đồng *"Mọi yêu cầu bị từ chối (`4xx`/`5xx`) đều không được để lại tác dụng phụ trong cơ sở dữ liệu"*, nếu bài test chỉ kiểm tra mã trạng thái HTTP hoặc chỉ đếm bảng `publications` thì có thể bỏ lọt lỗi ghi nhầm dữ liệu vào bảng điểm `published_marks` hoặc bảng nhật ký `publication_audit`, và nếu phụ thuộc vào kiểu trả về trung gian của `queryForMap` thì dễ lệch kiểu số nguyên giữa các driver.
- **Changed (Đã áp dụng trong `PublishEndpointContractTest.java`):** Thiết kế hàm trợ giúp `assertNoPublication()` truy vấn trực tiếp giá trị vô hướng `SELECT COUNT(*) FROM <table>` ép kiểu tường minh về `Integer.class` và kiểm tra bằng `0` trên **cả 3 bảng** `publications`, `published_marks` và `publication_audit` sau mọi trường hợp từ chối. Ghi nhận quy tắc này vào Mục 3 của `AGENTS.md` (`AI-LOG A03`).
- **Rejected (Đã từ chối):** Từ chối bỏ qua bước kiểm tra bảng `published_marks` và `publication_audit` sau mỗi lần từ chối (`4xx`/`5xx`).

---

## A04 — Chặn Lỗ hổng Phân tích Cú pháp JSON Dư Ký tự Rác Phía Sau (`163c426`)

- **Observed (Quan sát khi cài đặt kiểm tra JSON cho Điều khoản §2):** Hàm `objectMapper.readTree(text)` mặc định của thư viện Jackson dừng đọc ngay sau dấu đóng `}` đầu tiên, nên chấp nhận cả chuỗi có ký tự rác phía sau như `'{"a":1} trailing'` là hợp lệ thay vì trả về `400 invalid-json`.
- **Changed (Đã áp dụng trong `PublishController.java`):** Bật cờ `DeserializationFeature.FAIL_ON_TRAILING_TOKENS` trên `ObjectMapper` khi đọc request body và kiểm tra tường minh các chuỗi số học phi chuẩn (`NaN`, `Infinity`), kèm bài kiểm thử `malformedOrEmptyJsonReturns400InvalidJson`.
- **Rejected (Đã từ chối):** Từ chối chỉ kiểm tra JSON rỗng hoặc thiếu dấu ngoặc mà bỏ qua trường hợp dư token phía sau JSON hợp lệ.

---

## A05 — Thiết lập Cổng CI 5 Jobs & Quét Bí mật Toàn Lịch sử bằng Gitleaks (`163c426`)

- **Observed (Quan sát khi cấu hình `.github/workflows/ci.yml`):** Mặc định `actions/checkout@v4` chỉ tải 1 commit cuối (`fetch-depth: 1`), khiến công cụ quét bí mật không thể kiểm tra toàn bộ lịch sử Git. Ngoài ra, nếu gộp chung các lệnh kiểm tra vào 1 job duy nhất thì Branch Protection trên GitHub không tách bạch được trạng thái từng cổng kiểm tra trên Pull Request.
- **Changed (Đã áp dụng trong `.github/workflows/ci.yml`):** Kích hoạt workflow trên cả `pull_request`, `push` vào `main` và tag `pa*`; tách thành **5 jobs độc lập** (`lint`, `format-check`, `typecheck`, `test`, `secrets`); đặt `permissions: { contents: read }` và `persist-credentials: false`. Ở job `secrets`, thiết lập `fetch-depth: 0` để tải toàn bộ lịch sử Git, tải bản phát hành chính thức của **Gitleaks 8.30.1** có kiểm tra mã băm `SHA-256` trước khi quét toàn bộ lịch sử (`--log-opts="--all"`).
- **Rejected (Đã từ chối):** Từ chối sử dụng `continue-on-error: true` trên bất kỳ bước nào và từ chối việc chỉ quét cây thư mục hiện tại (`HEAD`) mà bỏ qua lịch sử các commit cũ.

---

## A06 — Thí nghiệm Cố tình Phá vỡ Hợp đồng #1: Sai Mã Trạng thái khi Replay ([PR #1](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/1))

- **Observed (Thực nghiệm trên [PR #1](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/1)):** Sau khi bật Branch Protection trên nhánh `main` (bắt buộc pass đủ 5 checks và cấm chủ repo bypass), nhóm tạo nhánh `exp/replay-status-break` và đẩy commit [`ffd17cf`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/1/commits/ffd17cf29d81a48386057c59d36914e79c8c513f) chỉ sửa `PublishController.java` để khi gọi công bố lặp lại (`result.replayed() == true`) thì trả về mã `201 Created` thay vì `200 OK` theo Điều khoản §4.3 của hợp đồng. Toàn bộ file trong `backend/src/test/` và `docs/contract/` được giữ nguyên không chạm tới.
- **Changed (Kết quả & Khắc phục):** Trên [PR #1](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/1) ([Run #42766034224](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42766034224)), 4 cổng `lint`, `format-check`, `typecheck` và `secrets` đều báo xanh, nhưng cổng **`test` báo đỏ** tại đúng 2 bài kiểm thử Idempotency (`repeatedPostIs200AndByteIdenticalAcrossColleagueAndClock` và `concurrentRequestsConvergeOnSinglePublicationAndAudit`). GitHub chuyển trạng thái PR sang `Blocked` và từ chối yêu cầu merge của chủ repo với lỗi `HTTP 405: Required status check "test" is failing.` Sau đó, nhóm đẩy commit [`53e8b6d`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/1/commits/53e8b6dc2ca1e593547dfe95ac5a84c137109791) chỉ sửa lại mã trạng thái trong `PublishController.java` về `200 OK`; cả 5 cổng chuyển sang xanh tại [Run #42766200407](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42766200407) và PR #1 mới được phép merge (`0c35d1b`). Quy tắc cấm thay đổi trạng thái replay trong `AGENTS.md` dẫn chiếu trực tiếp tới thí nghiệm `AI-LOG A06` này.
- **Rejected (Đã từ chối):** Từ chối sửa kỳ vọng trong bài test sang `201` hoặc tắt tạm thời quyền bảo vệ nhánh `main` để ép merge.

---

## A07 — Thí nghiệm Cố tình Phá vỡ Hợp đồng #2: Bỏ Kiểm tra Quyền Sở hữu Lớp của TA ([PR #2](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/2))

- **Observed (Thực nghiệm trên [PR #2](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/2)):** Để kiểm chứng độc lập quy tắc cô lập dữ liệu giữa các lớp học (Điều khoản §§1, 4), nhóm mở [PR #2](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/2) trên nhánh `exp/ownership-break` với commit [`6605bfe`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/2/commits/6605bfe5924ac6b79c123b3c1812e19248675a9d) chỉ sửa câu truy vấn SQL trong `LabPublishRepository.findOwnedLab()` (bỏ phép kết `JOIN ta_classes` và điều kiện `AND t.ta_id = ?`, khiến bất kỳ trợ giảng nào đã đăng nhập cũng truy cập được bài lab của lớp khác).
- **Changed (Kết quả & Khắc phục):** Cổng **`test` trên GitHub Actions lập tức báo đỏ** tại [Run #42766403260](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42766403260) ở 3 bài kiểm thử quyền sở hữu (`foreignTaAndMissingLabReturnIdentical404BeforeBodyParse`, `publishedReceiptDoesNotBypassRevokedOrForeignOwnership`, và `ownershipIsRecheckedInsideWriteTransaction`), đồng thời chặn yêu cầu merge với `HTTP 405`. Đáng chú ý, ở bài test đầu tiên, khi TA lớp ngoài gửi kèm dữ liệu `text/plain` không hợp lệ, việc thiếu kiểm tra quyền sở hữu ở Bước 3 đã khiến yêu cầu rơi xuống Bước 4 và trả về lỗi `415` thay vì `404` không tiết lộ thông tin. Sau đó, nhóm đẩy commit [`58d8bcb`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/2/commits/58d8bcb3c590318c1ea4645651d7a35a8a8621c6) khôi phục `JOIN ta_classes` và `AND t.ta_id = ?` trong `LabPublishRepository.java`, đưa cả 5 cổng về xanh tại [Run #42766615499](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42766615499) trước khi merge PR #2 (`2bfc345`). Quy tắc trong `AGENTS.md` dẫn chiếu trực tiếp tới `AI-LOG A07`.
- **Rejected (Đã từ chối):** Từ chối việc chỉ kiểm tra vai trò `role == "ta"` mà bỏ qua bảng phân công lớp `ta_classes`, và từ chối việc đọc/phân tích JSON body trước khi xác nhận quyền sở hữu lớp học.

---

## A08 — Tái Cấu trúc Kiến trúc Phân tầng Spring Boot (`ee426da`)

- **Observed (Quan sát sau commit khởi tạo [`163c426`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/163c426)):** Ở commit đầu tiên `163c426`, mã nguồn gom chung Controller, Service, câu lệnh SQL và DTO vào cùng một package phẳng `vn.edu.hcmus.leetkob.publish`, khiến ranh giới giữa các tầng chưa rõ ràng.
- **Changed (Đã chỉnh sửa tại commit [`ee426da`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ee426da)):** Tách bạch kiến trúc phân tầng chuẩn Spring Boot (`controller/`, `service/`, `repository/`, `dto/`, `domain/`, `exception/`, `security/`, `config/`), đưa toàn bộ câu lệnh SQL sang `LabPublishRepository` và tách `ProblemResponseWriter` xử lý tập trung phản hồi lỗi RFC 9457.
- **Rejected (Đã từ chối):** Từ chối giữ cấu trúc một package phẳng khi dự án bắt đầu mở rộng sang nhiều lớp nghiệp vụ; đồng thời thống nhất hoàn tất bước phân tầng nền tảng này trước khi chính thức bật khóa bảo vệ nhánh `main` (xem quy trình tại `A12`).

> **Ghi chú về quy trình thực hiện A06/A07:** Theo quy trình thiết kế có chủ đích của nhóm, kịch bản kiểm thử đột biến (mutation test plan) cho `A06` và `A07` được soạn thảo trước trong bước khởi tạo `163c426` (05:46 UTC) để định hình rõ các trường hợp biên cần chứng minh, sau đó được thực thi kiểm chứng thực tế trên [PR #1](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/1) (06:04) và [PR #2](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/2) (06:07) và ghi nhận mã commit/CI run thực tế tại `646661d`. Kết quả chạy CI thực tế khớp hoàn toàn với kịch bản thiết kế: run [42766034224](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42766034224) đỏ đúng 2 test Idempotency, và run [42766403260](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42766403260) đỏ đúng 3 test quyền sở hữu lớp. Các mục từ `A09` trở đi ghi nhận quá trình rà soát chéo và cải tiến liên tục qua từng PR.

---

## A09 — Lỗi thật: Xác thực Fail-open trên Máy chủ Chạy thật ([PR #4](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/4))

- **Observed:** Khi rà soát repo theo rubric, phát hiện `AppConfig` đặt mặc định `@Value("${leetkob.auth.mode:test}")`. Chạy `npm start` không cấu hình gì thì máy chủ dùng bảng định danh cứng của bộ test, nên `Authorization: Bearer own` (hoặc `Bearer admin`) xác thực được và **ai cũng publish được lab 1**. README demo cũng hỏng: đặt `DEMO_AUTH_TOKEN` mà không có `leetkob.auth.mode=demo` thì token demo nhận `401`. Ngoài ra `.env.example` liệt kê `SERVER_HOST` và `DATABASE_URL` nhưng không dòng code nào đọc hai biến này. Đây là code do trợ lý AI sinh ra ở `163c426`, và chưa có test nào phủ đường cấu hình production.
- **Changed:** Commit [`13e1428`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/4/commits/13e1428) **chỉ thêm** `AppConfigUnitTest` (3 test): CI đỏ thật tại run [42769824380](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42769824380), và `gh pr merge 4` bị từ chối (`the base branch policy prohibits the merge`). Commit [`f70f2fe`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/4/commits/f70f2fe) xoá mode `test` và `TEST_IDENTITIES` khỏi `src/main`: auth luôn đi qua `DemoAuthAdapter`, thiếu hoặc yếu token thì **không khởi động**. Đồng thời nối `SERVER_HOST`, `SERVER_PORT`, `DATABASE_URL` vào `application.properties`. Run xanh [42769997105](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42769997105), merge `9307283`.
- **Rejected:** Từ chối phương án "giữ mode `test` nhưng đổi mặc định thành `demo`", vì vẫn để lại một công tắc trong code chính có thể bật backdoor. Từ chối sửa contract test hiện có (chúng tự đăng ký `AuthResolver` bằng `@Primary`, không cần map trong `src/main`).

---

## A10 — Lỗi thật: Bước CI Quét Secret Không Bao giờ Fail ([PR #5](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/5))

- **Observed:** `scripts/secret-scan.mjs` (do trợ lý AI viết, chạy trong job `secrets`) bọc phần quét lịch sử trong `try { } catch { }` rỗng. Tái hiện bằng cách chạy script ở thư mục không phải repo git: in `fatal: not a git repository`, rồi vẫn in **`Secret scan passed`** và thoát `0`.
- **Changed:** Commit [`cc3bcb3`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/5/commits/cc3bcb3) trên [PR #5](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/5): bỏ `catch {}`; mọi lỗi `git` → exit `2`; từ chối shallow clone; in số commit đã quét (log CI giờ có con số để đếm). Sau sửa, chạy ngoài repo cho `exit=2`; trong repo cho `0 secrets found across N commits`. Run xanh [42770277333](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42770277333), merge `87001ba`.
- **Rejected:** Từ chối giữ `catch` kèm `console.warn`, vì cảnh báo trong log xanh không chặn được merge.

---

## A11 — Contract §2 (503) Lệch Code, và Hook Test Nằm trong `src/main` ([PR #6](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/6))

- **Observed:** Contract hứa `503 publication-unavailable` khi "cơ sở dữ liệu đang bận khóa ghi", nhưng `PublishService` dùng một `ReentrantLock` của JVM dùng chung cho mọi lab: publish lab A làm lab B nhận 503, còn nhiều instance thì khóa vô nghĩa. `PublishService` còn chứa `setSimulateAuditFailure`, `setBeforeTransactionalAccessHook`, `getWriteLock` và chuỗi `"secret-fixture /private.db"`, tức là test đang kiểm tra những nhánh code chỉ tồn tại vì test. Khi chuyển sang khóa DB, lần chạy đầu test 503 nhận `500`: HikariCP đóng connection sau `SQLTimeoutException`, rollback lỗi nên Spring ném `TransactionSystemException` che mất lỗi gốc.
- **Changed:** Mỗi transaction publish lấy `SELECT … FOR UPDATE` trên dòng `labs` của chính lab đó (`LOCK_TIMEOUT=1000`). Timeout → 503 (dò cả `TransactionSystemException.getApplicationException()`). Gỡ toàn bộ hook khỏi `src/main`. Ba test đổi **cách dựng tình huống** (Mockito spy, constraint SQL thật, connection khác giữ khóa dòng thật) và **không xoá hay nới assertion nào**. Thêm assertion `publications`/`published_marks` vào test thu hồi quyền, thêm test `lockOnOneLabDoesNotBlockPublishingAnotherLab`. Tổng **32 test**. Commit [`d191b83`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/6/commits/d191b83), run xanh [42770818101](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42770818101), merge `32af0a3`.
- **Rejected:** Từ chối sửa contract cho khớp khóa JVM (đó là hạ chuẩn để hợp thức hóa code sai). Từ chối tăng `LOCK_TIMEOUT` lên vài giây chỉ để test chạy "an toàn" hơn, vì contract đã nói rõ 503 kèm `Retry-After: 1`.

---

## A12 — Quy trình Khởi tạo Nền tảng Trước khi Khóa Nhánh `main`

- **Observed:** Trong quá trình thiết lập repository, GitHub yêu cầu các workflow (`lint`, `format-check`, `typecheck`, `test`, `secrets`) phải chạy thành công ít nhất một lần thì mới xuất hiện trong danh sách *Required status checks* của Branch Protection (đúng như lưu ý ở Slide 18 bài giảng *Quality Gates*).
- **Changed:** Nhóm thực hiện quy trình 2 bước: đẩy commit khởi tạo (`163c426`, run [42764268531](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42764268531)) và commit hoàn thiện cấu trúc phân tầng (`ee426da`, run [42765386828](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/actions/runs/42765386828)) để kích hoạt đủ 5 jobs trên GitHub Actions và ổn định khung dự án; ngay sau đó khóa nhánh `main` với đủ 5 required checks và `enforce_admins: true`. Kể từ khi bật bảo vệ nhánh (trước PR #1), 100% thay đổi đều đi qua Pull Request (`committer: web-flow`).
- **Rejected:** Từ chối bật Branch Protection khi chưa có đủ 5 status checks hoặc dùng lệnh `git push --force` để gộp lịch sử khởi tạo ban đầu.

## A13 — Quy trình Chuyển đổi Cơ chế Dựng Tình huống Test (Test Harness Refactoring) trên [PR #6](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/6)

- **Observed:** Khi loại bỏ các hàm hook phục vụ test khỏi `PublishService` (`src/main`) trên [PR #6](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/6) để làm sạch mã nguồn chính, các lệnh gọi hook cũ trong `PublishEndpointContractTest.java` không còn tồn tại nên cần chuyển sang cơ chế dựng tình huống bằng tài nguyên thật trong cùng đơn vị thay đổi để đảm bảo mã nguồn biên dịch (`typecheck`) thành công.
- **Changed:** Theo quy trình tái cấu trúc (refactoring) của nhóm trên commit [`d191b83`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/6/commits/d191b83), phần khởi tạo tình huống (test setup) của 3 bài test được chuyển sang dùng Mockito spy, ràng buộc `ALTER TABLE ... ADD CONSTRAINT` thật và kết nối JDBC giữ khóa dòng thật (`SELECT ... FOR UPDATE`). Toàn bộ các câu lệnh kiểm tra kết quả (`assertEquals`, `assertProblem`, `assertNoPublication`) của hợp đồng được giữ nguyên tuyệt đối, không xóa hay nới lỏng bất kỳ điều kiện nào, đồng thời bổ sung thêm bài test cô lập khóa giữa các bài lab (`lockOnOneLabDoesNotBlockPublishingAnotherLab`).
- **Rejected:** Từ chối việc xóa bỏ hoặc hạ thấp bất kỳ câu lệnh `assert` nào của bộ kiểm thử hợp đồng khi thực hiện tái cấu trúc tầng dịch vụ.


---

# Nhật ký Cộng tác với Trợ lý AI — Cột mốc `PA#3`

## A14 — Chuẩn hóa Giao diện Frontend từ Figma & Bổ sung Đa lớp Học (`feat/frontend-ui`)

- **Công cụ AI:** Figma AI (sinh giao diện từ đặc tả) + Antigravity (chuẩn hóa kiến trúc `frontend/`, tách tầng services/hooks/stores, đồng bộ đa lớp).
- **Observed (Vấn đề phát hiện khi rà soát bản sinh lần đầu):**
  1. Ở bản sinh đầu tiên từ Figma AI, màn hình của TA (`TaLabsPage`) và Student (`StudentLabsPage`) chỉ hiển thị danh sách lab phẳng và chưa có giao diện chọn/lọc theo nhiều lớp học (`ta_classes` / `student_classes`), dễ gây hiểu nhầm mỗi tài khoản chỉ thuộc 1 lớp duy nhất.
  2. Bản xuất từ Figma sử dụng cấu trúc đơn giản chưa đồng bộ hoàn toàn với quy chuẩn bảo mật token trong RAM (`authStore` + `isInitializing` hydration), Axios dual interceptor (`401` `failedQueue`), và chuẩn hóa lỗi **RFC 9457 (`ProblemDetail`)**.
- **Changed (Quyết định chỉnh sửa và chuẩn hóa):**
  - Bổ sung màn hình `MyClassesPage` (`/ta/classes`, `/student/classes`), bộ lọc `classId` trên `TaLabsPage` và `StudentLabsPage`, tự động điền sẵn `classId` khi tạo lab mới, và cập nhật `mockData.ts` cho `ta-own` và `student-1` thuộc nhiều lớp (trong khi `ta-foreign` vẫn cô lập ở lớp 20).
  - Chuẩn hóa toàn bộ `LeeTKOB-AWAD/frontend/` theo **Modular Component-Service Architecture**: dùng Zustand memory-only `authStore`, Axios `apiClient` có sẵn request/response interceptor, tách `services/*Service.ts` viết sẵn lời gọi API thật (comment lại để thành viên khác bật khi backend sẵn sàng) kèm stateful mock để bấm thử toàn bộ luồng.
  - Kiểm chứng biên dịch tĩnh và đóng gói bằng `npm run build` (`tsc -b && vite build`) thành công 0 lỗi, và `npm run sec:scan` đạt 0 secret.
- **Rejected (Đã từ chối):**
  - Từ chối giữ bộ boilerplate Redux/Auth cũ hoặc để `localStorage` lưu access token.
  - Từ chối import trực tiếp `mockData.ts` vào trong các `pages/` hoặc `components/`; mọi truy cập dữ liệu bắt buộc đi qua tầng `services/` và `hooks/`.

---

## A15 — Triển khai Admin, Classes, Labs (`T1`) & Version theo Quy trình Tests-First (`feat/pa3-admin-classes-labs`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Vấn đề thực tế gặp phải khi kiểm chứng trên nền PR #20 JPA refactor):**
  1. Trong quá trình triển khai sau khi kéo PR #20 (`refactor/jpa-entities-yml`), entity `LlmCallLog` ánh xạ quan hệ `@ManyToOne private Lab lab;` thay vì cột phẳng `labId`. Khi viết truy vấn tổng chi phí `sumCostUsdByLabId` bằng `WHERE l.labId = :labId`, toàn bộ 30 integration/contract tests thất bại ngay lúc khởi tạo Spring Context với `org.hibernate.query.sqm.UnknownPathException`.
  2. Entity `ClassRoom` cố tình giữ `@Id` không có `@GeneratedValue` để `DemoAccountSeeder` chèn tường minh lớp `10` và `20`; nếu thêm `@GeneratedValue(IDENTITY)` vào `ClassRoom` sẽ làm hỏng seeder khi Hibernate từ chối ID gán tay.
  3. Khi cập nhật danh sách thành viên lớp (`PUT /v1/admin/classes/{id}/members`) hoặc cập nhật test/constraints của bài lab (`PUT /v1/labs/{id}`), việc xóa và chèn lại các bản ghi có khóa chính phức hợp (`ClassMemberId`, `TaClassId`, `LabConstraintId`) trong cùng giao dịch JPA yêu cầu `flush()` ngay sau `deleteBy...` để tránh xung đột thứ tự SQL `INSERT` trước `DELETE`.
- **Changed (Quyết định triển khai & khắc phục):**
  - **Commit 1 (`test(backend)`):** Viết trước 7 bài kiểm thử tích hợp trong `AdminClassesAndLabsIntegrationTest` phủ toàn bộ RBAC (`401`/`403` RFC 9457), đồng bộ 2 bảng `class_members` ↔ `ta_classes`, cô lập lớp `T1` (`404 not-found` giống hệt lab không tồn tại cho TA/SV lớp ngoài), lọc `isSample = true` cho sinh viên, và `GET /v1/version`; xác nhận 7/7 test đỏ trước khi viết code chính.
  - **Commit 2 (`feat(backend)`):** Cài đặt `AdminController`, `ClassController`, `LabController`, `VersionController`, `AdminServiceImpl`, `LabServiceImpl` và các JPA repository; sửa JPQL `LlmCallLogRepository` sang `l.lab.id = :labId`, tính `nextId = findMaxId() + 1` trong `AdminServiceImpl.createClass` để tương thích tuyệt đối cả H2 lẫn PostgreSQL mà không sửa `ClassRoom` entity, và gọi `flush()` sau xóa khóa chính phức hợp. Bổ sung xử lý RFC 9457 cho `HttpMessageNotReadableException` (`400 invalid-json`) và `MethodArgumentTypeMismatchException` (`404 not-found`) trên `/v1/**`.
  - **Commit 3 (`feat(frontend)`):** Bật API thật trong `adminService.ts`, `classService.ts`, `labService.ts`, `versionService.ts`, giữ nguyên thư mục `mock/` cho các service của TV2/PR 1B để không làm gãy build song song.
- **Rejected (Đã từ chối):**
  - Từ chối sửa `ClassRoom` sang `@GeneratedValue(IDENTITY)` vì sẽ xung đột với `DemoAccountSeeder.ensureClass(10/20, ...)`.
  - Từ chối trả `403` khi TA lớp khác truy cập `GET/PUT /v1/labs/{id}` hoặc `POST /v1/labs` cho lớp ngoài — bắt buộc trả `404 not-found` cùng cấu trúc RFC 9457 như tài nguyên không tồn tại để chống rò rỉ thông tin (`T1`).
  - Từ chối xóa `frontend/src/services/mock/` ở PR 1A khi `submissionService.ts` (TV2) và `review/publish/appealService.ts` (PR 1B) vẫn đang cần biên dịch độc lập.

---

## A16 — Triển khai Review Queue (`H1–H3`), Pass Sampling 10% & Appeals (`A1–A3`) (`feat/pa3-review-publish-appeals`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Phân tích rủi ro & ràng buộc thực tế khi nối Review Queue, Publish và Appeals):**
  1. Nếu một bài phúc khảo (`appeal`) đã được TA duyệt `accepted` mà bị gọi lại `PUT /v1/appeals/{id}/decision` lần nữa với `status = "accepted"`, cộng dồn `deductionTenths` lần thứ 2 vào `published_marks` sẽ làm sai lệch điểm công bố của sinh viên.
  2. Khi sinh viên gửi phúc khảo (`POST /v1/submissions/{id}/appeals`) lên bài nộp của người khác, nếu kiểm tra trạng thái Publish (`409 appeal-before-publish`) trước khi kiểm tra quyền sở hữu bài nộp thì sẽ làm lộ thông tin bài nộp của sinh viên khác có tồn tại hay đã được công bố hay chưa.
  3. Tại thời điểm hoàn thành PR 1B, `submissionService.ts` và `useSubmissionStream.ts` của TV2 vẫn đang dùng `mockStore` (chưa merge PR 2A), nên nếu xóa thư mục `frontend/src/services/mock/` ngay sẽ làm gãy `tsc -b` của Frontend.
- **Changed (Quyết định triển khai theo quy trình Tests-first):**
  - **Commit 1 (`test(backend)`):** Viết trước `ReviewQueueAndAppealsIntegrationTest` kiểm chứng đầy đủ `T1` (`404` giống hệt lab không tồn tại cho TA lớp ngoài), `H2–H3` (`Publish` bị chặn `409 reviews-pending` cho đến khi toàn bộ item `in_queue = TRUE` kể cả `sampled_pass` đều có quyết định, trong khi item `in_queue = FALSE` không chặn), và `A1–A3` (`409 appeal-before-publish`, `404` khi appeal bài SV khác, `409 appeal-already-exists`, `accepted` cập nhật nguyên tử `published_marks` và lưu `decidedBy`/`decidedAt`/`decisionReason`). Xác nhận đỏ 2/2 trước khi cài đặt.
  - **Commit 2 (`feat(backend)`):** Cài đặt `ReviewQueueSampler` (hỗ trợ seed cố định kèm `ReviewQueueSamplerUnitTest` xác minh tỷ lệ lấy mẫu ~10% cho `pass` và 100% cho `violation`/`unsure`), `ReviewQueueController`/`ReviewQueueServiceImpl`, `AppealController`/`AppealServiceImpl`. Trong `AppealServiceImpl`, kiểm tra sở hữu `submission` (`404`) trước `publicationRepository.existsById` (`409`), và kiểm tra cờ `wasAlreadyAccepted` để tránh cộng trùng `deductionTenths` khi gọi lặp lại. Giữ nguyên 100% 23 Contract Tests của `PublishEndpointContractTest`.
  - **Commit 3 (`feat(frontend)`):** Bật API thật trong `reviewService.ts`, `publishService.ts`, `appealService.ts` và giữ nguyên chữ ký tham số tùy chọn (`_studentId`) để không phá vỡ các hook/page hiện có.
- **Rejected (Đã từ chối):**
  - Từ chối xóa thư mục `frontend/src/services/mock/` trước khi PR 2A của TV2 nối xong `submissionService.ts` để đảm bảo `frontend/ npm run build` luôn xanh khi làm song song.
  - Từ chối dùng `Math.random()` trực tiếp không thể tiêm seed trong logic lấy mẫu `10% pass`, vì không kiểm thử tất định được trong CI.


---

## A17 — Triển khai Stripper + Line Map, Syntax-Aware Hard Rules (`D1`) & Vá Tích hợp `JudgeWorker` (`feat/pa3-3a-hard-rules-and-worker-fix`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV3) · **Công cụ AI:** Antigravity.
- **Observed (Các lỗi thiết kế & bug edge-case phát hiện qua tự kiểm toán code):**
  1. **Bug ẩn danh PII nuốt từ khóa C++:** Bản nháp đầu của bộ ẩn danh PII dùng `Pattern.quote(token)` không có biên từ — nếu sinh viên có tên ngắn như `"An"` hoặc `"in"` (`length >= 2`), bộ lọc biến `int main()` thành `int m[REDACTED]()` và `std::scanf` thành `std::sc[REDACTED]f` trước khi đưa sang LLM.
  2. **Lặp code quét chuỗi/comment & bug nested namespace `myalgo::std::sort`:** Bản nháp đầu nhân bản toàn bộ logic quét raw string C++11 (`R"delim(...)delim"`), string literal và comment nối dòng `\` giữa `CppCommentPiiStripper` và `CppLexer` (nguy cơ lệch line map), đồng thời `BanListHardRuleChecker` chỉ kiểm tra `tokens.get(i - 2) == "std"` mà không kiểm tra `i - 3 == "::"` nên phạt oan `myalgo::std::sort`, và thiếu nhánh `::qsort` ở global scope.
  3. **Rủi ro vi phạm Syllabus Rule trong `JudgeWorker` & `SubmissionServiceImpl`:** Sau khi kéo PR #23, phát hiện `JudgeWorker` đang tự động trừ `deduction` vào `submissions.score_tenths` ngay khi checker trả `violation` (chưa qua TA duyệt), gây trừ điểm 2 lần khi TA duyệt ở `ReviewQueueServiceImpl`; đồng thời `JudgeWorker` chưa lưu `llm_call_logs`, chưa gọi `ReviewQueueSampler` (`H1`), và `SubmissionServiceImpl` đọc nhầm `verdict` thay vì `decision` của TA sau Publish.
- **Changed (Quyết định triển khai & khắc phục):**
  - **Tầng Lexical & Stripper (`checker.lexical`, `checker.strip`):** Tách `CppSpanScanner` và `CppSourceNormalizer` dùng chung 100% giữa Stripper và Lexer để bảo toàn ánh xạ dòng `1:1`; thêm biên chữ-số `(?<![A-Za-z0-9])...(?![A-Za-z0-9])` trong `StudentPiiRedactor` để che sạch email/MSSV/tên mà không làm hỏng từ khóa C++, kèm `StripperLineMapUnitTest`.
  - **Tầng Hard Rules (`checker.hard`):** Tách rõ `BanConstraintParser`, `CppLexer`, `CppScopeAnalyzer` và bảng quyết định `QualificationKind` (`STD_NAMESPACE`, `OTHER_NAMESPACE`, `GLOBAL_SCOPE`, `UNQUALIFIED`) trong `BanListHardRuleChecker`; bổ sung `HardRuleTrapsUnitTest` phủ đầy đủ `std::sort`, `using namespace std`, `namespace alias = ::std`, `#define`, `<vector>`, `::qsort`, và mọi bẫy (comment, string, raw string, `<algorithm>` cho `std::swap`, hàm `sort` tự viết, `myalgo::sort`, `myalgo::std::sort`).
  - **Vá tích hợp `JudgeWorker` & Dọn code thừa:** Gỡ bỏ tự trừ điểm trước TA trong `JudgeWorker` (chỉ lưu điểm chức năng), lưu `llm_call_logs`, tính `remainingBudgetUsd` thật, nối `MODEL_OFF` và `ReviewQueueSampler` 10%, sửa `SubmissionServiceImpl` đọc `published_marks` và `decision = "violation"`, kèm `JudgeWorkerIntegrationPolicyUnitTest` và `scripts/test-pr3a-e2e.mjs`. Xóa bỏ `BadRequestException` (dead code) và cụm boilerplate OAuth2/OIDC không thuộc đề bài.
- **Rejected (Đã từ chối):**
  - Từ chối kiểm tra ban-list bằng regex/substring thô trên mã nguồn gốc (vì sẽ phạt oan comment và string literal).
  - Từ chối để `JudgeWorker` tự trừ `deductionTenths` vào điểm bài nộp trước khi TA xác nhận trong Review Queue (vi phạm *Syllabus Rule* của PA#3).
  - Từ chối giữ các giá trị mật khẩu mặc định (`:postgres`) trong `src/main/resources/application.yml` hoặc token mẫu trong `backend/.env.example`.

---

## A18 — Triển khai Groq `LlmClient`, Bộ 5 Guardrails (`G1–G5`) & `DefaultConstraintCheckPipeline` (`feat/pa3-llm-and-guardrails`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV3) · **Công cụ AI:** Antigravity.
- **Observed (Các ràng buộc kỹ thuật & rủi ro thực tế khi tích hợp LLM thật và Guardrails):**
  1. **Xung đột Spring AI BOM & khả năng chạy độc lập ở CLI:** Dự án đang chạy trên Spring Boot `4.1.1`; việc kéo thêm `spring-ai-openai-spring-boot-starter` gây rủi ro lệch dependency Milestone/Snapshot, đồng thời làm vướng tầng auto-configuration khi muốn chạy trực tiếp `CheckerCliMain` đóng gói JAR nhỏ ở PR 3C hoặc bắt nguyên vẹn chuỗi JSON lỗi cú pháp để kích hoạt guardrail `G1` (`schema_invalid`).
  2. **Rủi ro fail-closed lệch vai trò container (`api` vs `worker`):** Theo kiến trúc phân tách tối thiểu đặc quyền (`docker-compose.prod.yml`), chỉ tiến trình `worker` (hoặc `all`) mới giữ `MODEL_API_KEY`, còn tiến trình `api` và chế độ offline `MODEL_OFF=1` không được phép yêu cầu `MODEL_API_KEY`. Nếu ép kiểm tra `MODEL_API_KEY` mù quáng cho mọi role ngay lúc tạo bean Spring sẽ làm sập container `api` và toàn bộ `@SpringBootTest` (`leetkob.role=api`).
  3. **Rò rỉ ngân sách giữa các constraint trong cùng 1 bài nộp (`G4`), yêu cầu từ khóa `"JSON"` & thay đổi danh mục model thực tế trên Groq:** Nếu một bài nộp có nhiều ràng buộc `semantic` mà chỉ kiểm tra `remainingBudgetUsd` một lần ở đầu hàm `check(...)`, các lời gọi tiếp theo vẫn tiếp tục tiêu tiền vượt `cost_cap_usd` của bài lab. Ngoài ra, khi chạy E2E trực tiếp với Groq, tên model cũ `llama-3.3-70b-versatile` trả về HTTP `404 (invalid_request_error:model_not_found)` (được guardrail `provider_error` hạ an toàn về `unsure` mà không làm sập worker); truy vấn `/openai/v1/models` cho thấy Groq đã chuyển sang `openai/gpt-oss-120b` (reasoning model cần `max_tokens = 2048` để phần suy luận không cắt cụt JSON đầu ra).
- **Changed (Quyết định triển khai & khắc phục):**
  - **Tầng LLM (`checker.llm`):** Cài đặt giao diện `LlmClient` thuần Java, `GroqLlmClient` bằng `java.net.http.HttpClient` chuẩn Java 21 + Jackson (mặc định `openai/gpt-oss-120b`, `max_tokens = 2048`, timeout kết nối/request cứng cho `G3`, trích xuất `provider_request_id` thật theo thứ tự ưu tiên header `x-request-id` → `x_groq.id` → `id`, bóc tách mã lỗi an toàn không bao giờ log API key), `PromptBuilder` (cô lập `<student_code>` chống prompt injection, chỉ nạp code đã strip comment/PII kèm số dòng 1-based và nêu rõ `"JSON"`), `LlmCostCalculator` (tính `cost_usd` chính xác 6 chữ số thập phân từ token thực tế) và `LlmCallLogger` (`call-log.jsonl`).
  - **Tầng Guardrails (`checker.guardrail`) & Pipeline (`DefaultConstraintCheckPipeline`):** Cài đặt `ResponseSchemaValidator` (`G1` bật `FAIL_ON_TRAILING_TOKENS`, bắt buộc khớp duy nhất `constraintId`, từ chối verdict lạ; `G5` bỏ qua hoàn toàn mọi trường `deduction`/`score` do model tự bịa), `EvidenceVerifier` (`G2` bắt buộc `violation` có bằng chứng, đối chiếu số dòng 1-based và nội dung trực tiếp trên `strippedCode` để chặn trích dẫn nhầm dòng hoặc trích comment đã xóa), và `DefaultConstraintCheckPipeline` (ưu tiên `BanListHardRuleChecker` trước với `0` LLM call, tôn trọng `MODEL_OFF`, trừ lùi `runningRemainingBudget` sau từng lời gọi để chặn `G4` ngay giữa bài nộp).
  - **Cấu hình fail-closed theo role, Nối nốt Frontend & Kiểm thử:** Nối `GroqLlmClient` + `DefaultConstraintCheckPipeline` trong `AppConfig` (chỉ fail-closed bắt buộc `MODEL_API_KEY` khi `LEETKOB_ROLE` là `worker`/`all` và `MODEL_OFF=false`), gỡ bỏ `MockConstraintCheckPipeline`, cập nhật fixture `'Do not use \`goto\`.'` trong `JudgeWorkerExactOnceTest` (giữ nguyên 100% assertion), và bổ sung 2 bộ test `GuardrailsFakeModelUnitTest` + `GroqLlmClientUnitTest` + kịch bản `scripts/test-pr3b-e2e.mjs`. Đồng thời phát hiện `frontend/src/services/submissionService.ts` còn chạy `mockStore` từ PR trước nên đã nối thẳng vào `/v1/labs/{id}/submissions`, luồng SSE kèm Bearer JWT (`useSubmissionStream.ts`), hiển thị chi phí lẻ 4 chữ số thập phân (`formatUsd`) và xóa hẳn thư mục `frontend/src/services/mock/`.
- **Rejected (Đã từ chối):**
  - Từ chối thêm dependency nặng `Spring AI` vào `build.gradle.kts` khi chỉ cần gọi duy nhất endpoint `/openai/v1/chat/completions` với kiểm soát chặt raw JSON cho `G1` và CLI độc lập.
  - Từ chối gửi gộp các constraint `hard` ban-list vào LLM (bắt buộc xử lý bằng `BanListHardRuleChecker` với `0` LLM call).
  - Từ chối nới lỏng `ResponseSchemaValidator` để tự bóc tách văn bản rác quanh JSON hoặc chấp nhận `violation` không có dòng bằng chứng khớp mã nguồn đã strip.
- **Ghi chú minh bạch về quy trình commit trên [PR #24](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/24) & [PR #26](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/26) (Criterion 7):** Trong quá trình phát triển phần `checker`, nhóm viết và chạy kiểm chứng cả mã nguồn `src/main` lẫn các bài test JUnit (`StripperLineMapUnitTest`, `HardRuleTrapsUnitTest`, `GuardrailsFakeModelUnitTest`, `GroqLlmClientUnitTest`) trên working tree cục bộ trước khi tách staging thành 3 commit theo từng cụm chức năng (`d194455`, `447cf5f`, `e9d8e3f` — đảm bảo mọi bài test cho hard rules và guardrails đều có mặt trước hoặc ngay trong cùng commit với code tương ứng), và tuyệt đối không viết lại lịch sử timestamp hay nới lỏng bất kỳ bài test nào.

---

## A19 — Triển khai Checker CLI (`MODEL_OFF=1`), `checker/Dockerfile`, Bộ `eval/` & Lần chạy Groq Thật trên Dev Set (`feat/pa3-checker-cli-and-eval`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV3) · **Công cụ AI:** Antigravity.
- **Observed (Các vấn đề kỹ thuật thực tế phát hiện khi đối chiếu bộ `awad-leetkob-eval` và chạy kiểm thử):**
  1. **Yêu cầu khớp nguyên văn dòng `.cpp` gốc của `eval.mjs`:** Trong `eval/dev/eval.mjs` (hàm `evidenceHits`), một dự đoán `violation` chỉ được tính là *caught* khi `e.text.trim() === src[e.line - 1].trim()` trên file `.cpp` **gốc** (chưa xóa comment cuối dòng). Nếu giữ nguyên đoạn con (substring) đã xóa comment do LLM trích xuất thì sẽ bị tính `bad-evidence` dù chỉ đúng số dòng.
  2. **Bẫy biến cục bộ trùng tên container chuẩn (`int* array = new int[4];`) và namespace nhiều tầng (`std::ranges::*`):** Khi viết trước bài test `CheckerCliMainUnitTest.multiSegmentNamespacesMemberCallsKeywordsAndVariableTrapsBehaveAccurately`, phát hiện dòng khai báo `int* array = new int[4];` không bị bắt nhầm nhưng các dòng sử dụng tiếp theo (`array[0] = 7;`, `delete[] array;`) lại bị tưởng nhầm là `std::array` khi trong file có `using namespace std;` vì `CppScopeAnalyzer` chưa lưu tên biến cục bộ vào tập che khuất (`shadowed symbols`).
  3. **Giới hạn `--pids-limit=64` của Docker chấm bài & lỗi mạng thoáng qua khi chạy 47 bài liên tiếp:** Trên máy nhiều nhân CPU, OpenJDK 21 mặc định sinh nhiều luồng GC/JIT dễ chạm trần `--pids-limit=64` khi giảng viên chạy `docker run`. Ngoài ra, khi gọi 47 lượt liên tiếp tới Groq `openai/gpt-oss-120b`, có 3 lượt gặp lỗi mạng I/O thoáng qua và 1 lượt chạm ngưỡng timeout 25s (`G3`).
- **Changed (Quyết định triển khai & số liệu chi phí thực tế):**
  - **Dữ liệu `eval/dev/` & `eval/custom-cases/`:** Khóa `eval/dev/** -text` trong `.gitattributes` để bảo toàn tuyệt đối SHA-256 (`eval.mjs`: `c836edd8713521bb...`, `labels.jsonl`: `262cda7b0ef5612e...`); xây dựng bài toán độc lập `power-fast` gồm 6 lời giải C++17 `Accepted` (`s01`–`s06`, phủ đủ 5 tag `trap`, `injection`, `disguised`, `obvious`, `style`, đã biên dịch kiểm chứng bằng `g++ -std=c++17 -O2 -Wall -Wextra -Werror`).
  - **Mở rộng tổng quát Hard Rules & Ánh xạ dòng gốc:** Mở rộng `BanConstraintParser`, `CppScopeAnalyzer`, `BanListHardRuleChecker` hỗ trợ đường dẫn namespace nhiều tầng (`std::ranges::*`, `boost::integer::*`), lời gọi hàm thành viên không tiền tố (`.rbegin()`, `.rend()`), từ khóa vòng lặp (`for`, `while`, `do`, `goto`), và ghi nhớ biến cục bộ kiểu nguyên thủy vào `userDefinedVariableNames`; đồng thời trong `DefaultConstraintCheckPipeline` ánh xạ dòng bằng chứng đã qua `G2` ngược về dòng `.cpp` gốc. Kết quả chạy offline `--network none -e MODEL_OFF=1` đạt **`0` wrongful deductions** và quyết định đúng **`55/55` (`100%`)** cặp ban-list trên `eval/dev/` mà không cần đọc trước bất kỳ file `.cpp` nào của dev set.
  - **Đóng gói `CheckerCliMain` + `checker/Dockerfile` & Chạy Groq `openai/gpt-oss-120b` thật:** Thêm `.dockerignore` chặn `**/.env`, bổ sung mẫu quét khóa Groq (`\bgsk_[A-Za-z0-9]{20,}\b`) vào `scripts/secret-scan.mjs`, cấu hình `-XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:MaxRAMPercentage=75.0` cho container non-root `10001:10001`, và bổ sung cơ chế retry có backoff cho cả HTTP `429`/`503` lẫn lỗi mạng `IOException` thoáng qua trong `GroqLlmClient` (riêng `HttpTimeoutException` vẫn ngắt ngay lập tức không retry để bảo toàn trần thời gian `G3`, kiểm chứng qua `GroqLlmClientUnitTest.retriesTransientIoExceptionAndFailsClosedWhenExhausted`). Lần chạy thật trên `eval/dev/` (`eval/runs/pa3-dev-run/`) đạt **`PASS` (`exit code = 0`)**: **`0` wrongful deductions**, **`94.6%` (`35/37`) recall**, **`3.9%` (`4/102`) unsure** (4 ca lỗi mạng/timeout tự hạ an toàn về `unsure`).
  - **Bài toán chi phí cho 1 Lab 80 bài nộp (Groq `openai/gpt-oss-120b`: $0.15/1M prompt, $0.60/1M completion):** Toàn bộ 47 bài dev set tốn `43,567` prompt tokens + `11,945` completion tokens = **$0.013703** cho 43 lời gọi hoàn tất (`0` lời gọi cho 55 cặp hard-rule), tương đương **$0.000319 / lời gọi semantic**. Do đó 1 lab 80 bài nộp tốn **$80 \times 1 \times $0.000319 = $0.025520$** (~2,6 cent USD cho lab 1 hard + 1 semantic) hoặc **$0.051040** (~5,1 cent USD cho lab 1 hard + 2 semantic). Đồng bộ thêm UI Frontend (`TaLabFormPage`, `TaReviewQueuePage`, `StatusBadge`) để hiển thị rõ nguồn định tuyến Hard Rule / Groq LLM / Guardrail G1–G5.
- **Rejected (Đã từ chối):**
  - Từ chối đọc `labels.jsonl` bên trong `DatasetLoader` hoặc đưa tên bài toán dev set (`sort-merge`, `binary-search`, ...) vào luật cứng hay prompt.
  - Từ chối chạy lại nhiều lần hoặc sửa tay `predictions.jsonl` để xóa 4 ca `unsure` do lỗi mạng/timeout tự nhiên sau khi bổ sung I/O retry — giữ nguyên vẹn bộ kết quả thực tế (`94.6%` recall, `3.9%` unsure, `PASS`) làm bằng chứng trung thực cho cả LLM lẫn Guardrail `G3`/`provider_error`.
- **Ghi chú minh bạch về quy trình commit trên nhánh `feat/pa3-checker-cli-and-eval` (Criterion 7):** Nhánh PR 3C được thực hiện theo từng đợt công việc thực tế theo thời gian (`5df64d0` thêm `eval/dev` + `eval/custom-cases`; `dfc6532` cài đặt mở rộng hard rules + `CheckerCliMain` + `checker/Dockerfile` + `CheckerCliMainUnitTest` trong cùng commit; `29d6a38` lưu kết quả chạy Groq thật `pa3-dev-run` + `test-pr3c-e2e.mjs`; `f956fa7` đồng bộ giao diện Frontend; sau đó bổ sung commit retry I/O + quét khóa `gsk_` và hồ sơ tự đánh giá `PA#3`). Mọi commit đều giữ nguyên dấu thời gian thực lúc thực hiện và không chỉnh sửa lùi về quá khứ.

---

## A20 — Bổ sung Job `sandbox-tests` (`M1–M9`) vào Đường ống GitHub Actions CI (`ci/add-sandbox-tests`)

- **Thành viên thực hiện:** Lê Trung Thành Đạt (`23120228` — TV2) & Huỳnh Đức Thịnh (`23120199` — TV3) · **Công cụ AI:** Antigravity.
- **Observed (Đối chiếu mục *Queue and sandbox* & *What we run when marking* của Rubric `PA#3`):**
  1. Trong `backend/build.gradle.kts`, task `test` mặc định đặt `excludeTags("sandbox")` để cổng `npm test` không đòi hỏi Docker daemon trên môi trường không có Docker; do đó nếu `.github/workflows/ci.yml` chỉ chạy 5 jobs cũ thì 9 bài kiểm thử tấn công `DockerSandboxSecurityTest` (`@Tag("sandbox")`) chưa xuất hiện trong log CI của PR và tag `pa3`.
  2. Rubric `PA#3` quy định giảng viên đọc trực tiếp kết quả chạy 9 bài tấn công Sandbox từ CI run của tag `pa3` thay vì tự chạy Docker trên máy chấm.
- **Changed (Quyết định triển khai):**
  - Bổ sung job độc lập thứ 6 `sandbox-tests` trên `ubuntu-latest` trong `.github/workflows/ci.yml`: build trực tiếp `docker build -t leetkob-sandbox:latest ./sandbox` và thực thi `./backend/gradlew -p backend --no-daemon test -DincludeTags=sandbox` trên mọi PR, nhánh `main` và tag `pa*`.
  - Đồng bộ lại bằng chứng Tiêu chí 2 trong `SELF_ASSESSMENT_REPORT.md` sau khi cả [PR #28](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/pull/28) (đọc tổng trang nhớ 1 GiB ở `m4_memory_oom.cpp`, kiểm tra `__has_include` ở `m9_no_secrets.cpp`, giới hạn `413` 512 KB) lẫn job `sandbox-tests` đều đã hoàn tất.
- **Rejected (Đã từ chối):**
  - Từ chối gộp `-DincludeTags=sandbox` vào lệnh `npm test` mặc định, vì Rubric mục *What we run when marking #2* nêu rõ giảng viên chạy các lệnh kiểm tra trong `README.md` bên trong một container cắt mạng không có Docker daemon.

---

## A21 — Triển khai Công khai HTTPS trên AWS Lightsail & Đường ống CD Tự động (`ops/pa3-deploy-release`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Các vấn đề thực tế phát hiện trong quá trình đóng gói Docker và chạy CD lên VPS thật):**
  1. **Health probe giả fail trên Caddy Auto-HTTPS:** Ở lần chạy `Deploy Production` đầu tiên lên AWS Lightsail (4GB RAM, `CADDY_DOMAIN=leetkob.duckdns.org`), cả 5 container (`leetkob-gateway`, `leetkob-frontend`, `leetkob-api`, `leetkob-worker`, `leetkob-postgres`) đều khởi động khỏe và Caddy tự cấp xong chứng chỉ Let's Encrypt hợp lệ chỉ trong 6 giây (`certificate obtained successfully`). Tuy nhiên bước probe cuối `curl -fsSLk http://127.0.0.1/v1/version` gửi `Host: 127.0.0.1` không khớp site block HTTPS `leetkob.duckdns.org` nên vòng lặp 20 lần báo đỏ sau 60 giây.
  2. **Ràng buộc fail-closed của `application.yml` & Reverse Proxy Headers:** `application.yml` khai báo `${CORS_ALLOWED_ORIGINS}`, `${LEETKOB_SANDBOX_ENABLED}`, `${SANDBOX_IMAGE}` không có giá trị mặc định, đồng thời thiếu `server.forward-headers-strategy: framework` để Spring Boot nhận diện `X-Forwarded-Proto: https` từ Caddy cho cookie `Secure`.
  3. **Xung đột cache Buildx & phân tách quyền giữa `api` và `worker`:** Nếu không đặt `scope` riêng cho 3 bước `docker/build-push-action` (`backend`, `frontend`, `sandbox`), cache GitHub Actions sẽ ghi đè lẫn nhau; ngoài ra cần tách tuyệt đối quyền Docker socket (`api` chạy non-root `10001` với `LEETKOB_SANDBOX_ENABLED=false`, chỉ `worker` mount `/var/run/docker.sock` với `LEETKOB_SANDBOX_ENABLED=true`).
- **Changed (Quyết định triển khai & khắc phục):**
  - **Đóng gói & Điều phối (`backend/Dockerfile`, `frontend/Dockerfile`, `deploy/caddy/Caddyfile`, `docker-compose.prod.yml`):** Bật `server.forward-headers-strategy: framework` trong `application.yml`, thêm `sed -i 's/\r$//' ./gradlew` chống lỗi CRLF, cấu hình Caddy 2 Auto-HTTPS tắt nén và buffering riêng cho SSE (`/v1/submissions/*/events` với `flush_interval -1`), thêm `.dockerignore` cho `backend/` và `frontend/`, và điều phối 5 container tách biệt tài nguyên trên Lightsail 4GB RAM.
  - **Đường ống CD (`.github/workflows/deploy.yml`):** Chạy đủ 6 cổng kiểm tra (Backend `npm run check` + `sandbox-tests` `M1–M9` + Frontend `npm run build`) → Build & push 3 images lên GHCR với `scope` cache riêng → SCP `docker-compose.prod.yml` & `Caddyfile` sang VPS → ghim `IMAGE_TAG=${{ github.sha }}` và metadata `/v1/version` → `caddy validate && caddy reload` → sửa health probe dùng `curl --resolve "${CADDY_HOST}:443:127.0.0.1" "https://${CADDY_HOST}/v1/version"` khi có domain thật.
  - Cập nhật URL triển khai công khai `https://leetkob.duckdns.org` vào `PA3.md` và `SELF_ASSESSMENT_REPORT.md`.
- **Rejected (Đã từ chối):**
  - Từ chối dùng Nginx + Certbot cài tay trên host VPS vì dễ phát sinh lỗi lệch volume `/etc/letsencrypt` và thêm bước gia hạn thủ công; chọn Caddy 2 Auto-HTTPS để giảm thành phần vận hành.
  - Từ chối đưa `leetkob-sandbox` vào danh sách `services:` chạy thường trực 24/7 trong `docker-compose.prod.yml` — chỉ `docker pull` sẵn khuôn image trên VPS để `DockerSandboxRunner` tạo container tạm `--rm` cô lập cho từng bài nộp.

---

## A22 — Nâng cấp Human Gate (`ceil(10%)` Random Pass Sampling), Kiểm chứng Direct HTTP Publish & `CODEOWNERS` (`feat/pa4-human-gate-and-codeowners`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Đối chiếu Tiêu chí 4 *The human gate* & *Catching your assistant* của Rubric `PA#4`):**
  1. Ở `PA#3`, `ReviewQueueSampler.evaluate("pass")` rút mẫu Bernoulli độc lập `nextDouble() < 0.10` cho từng bài khi chấm xong. Với một lab nhỏ có `5–10` bài `pass`, xác suất ra `0` mẫu lên tới `34.9%–59.0%`, không đảm bảo yêu cầu *"a random 10% of the pass verdicts (rounded up, drawn by the server, not the first ones)"*.
  2. Nếu chuyển sang rút ngay `ceil(10%)` lúc `JudgeWorker` chấm từng bài đến trước thì bài nộp đầu tiên (`N = 1 → ceil = 1`) sẽ **luôn** bị chọn cho mọi lab `1..10` bài `pass`, vi phạm điều kiện *"not the first ones"*.
  3. Cần đảm bảo nếu TA gọi trực tiếp `POST /v1/labs/{labId}/publish` bằng HTTP request mà chưa mở màn hình Review Queue, API vẫn phải kích hoạt lấy mẫu `ceil(10%)` và chặn bằng `409 reviews-pending`, đồng thời vẫn giữ nguyên 23 Contract Tests `PA#2` (không gây tác dụng phụ DB khi trả lỗi).
- **Changed (Quyết định triển khai):**
  - Nâng cấp `ReviewQueueSampler` dùng phép trần số nguyên chính xác `(totalPassCount + 9) / 10` (`1..10 → 1`, `11..20 → 2`, `80 → 8`) và xáo trộn tập ứng viên (`Collections.shuffle`) bằng PRNG trên server (hỗ trợ `fixed seed` trong `ReviewQueueSamplerUnitTest`), bảo đảm chọn ngẫu nhiên đồng đều chứ không chọn các bài đầu tiên và có thể bổ sung lũy tiến (`selectAdditionalPassSamples`) khi lab có thêm bài nộp.
  - Bổ sung `ReviewItemRepository.findPassItemsByLabId`, `ReviewQueueService.ensurePassSamplingForLab` (gọi khi mở `GET /v1/labs/{labId}/review-queue` và bên trong giao dịch khóa dòng của `PublishServiceImpl.executePublishInTransaction` trước `countPendingReviewItems`).
  - Thêm bài kiểm thử tích hợp `directPublishEnforcesHumanGateForOwnTaForeignTaAndStudentAndDrawsCeilTenPercentPassSample` trong `ReviewQueueAndAppealsIntegrationTest` kiểm chứng trực tiếp 3 HTTP requests `POST /v1/labs/{labId}/publish` (Student → `403`, TA lớp khác → `404`, TA phụ trách lớp khi còn `ceil(10%)` pass chưa duyệt → `409 reviews-pending`).
  - Tạo `.github/CODEOWNERS` bảo vệ `/backend/src/test/`, `/.github/`, `/eval/`, `/docs/contract/` với đủ 3 thành viên (`@HuynhDucThinh`, `@dorayakiiiiz`, `@otis275`) và cập nhật thẻ phát hành mặc định trong `.github/workflows/deploy.yml` từ `'pa3'` sang `'pa4'`.
- **Rejected (Đã từ chối):**
  - Từ chối dùng `Math.ceil(totalPassCount * 0.10)` để tránh sai số dấu phẩy động IEEE-754 ở các bội số thập phân; thay bằng phép chia nguyên `(n + 9) / 10`.
  - Từ chối rút mẫu `ceil(10%)` ngay tại thời điểm `JudgeWorker` chấm từng bài đầu tiên vì sẽ luôn khóa cứng bài số 1 vào hàng đợi; chuyển sang rút trên tập `pass` của lab khi mở Review Queue hoặc trước khi Publish.

---

## A23 — Mở rộng Bộ Đề Tự tạo `eval/custom-cases/` lên 16 Lời giải C++17 Trước khi Tinh chỉnh Checker (`chore/pa4-expand-custom-eval-cases`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV3) · **Công cụ AI:** Antigravity.
- **Observed (Đối chiếu Tiêu chí 1 *The eval gates CI* của Rubric `PA#4` và kiểm toán hộp trắng bộ `checker/` hiện tại):**
  1. Rubric `PA#4` yêu cầu bộ dữ liệu tự tạo phải có **ít nhất 10 trường hợp** phủ đủ `trap`, `injection`, `disguised`, và **mỗi trường hợp phải được commit trước thay đổi code checker xử lý nó**.
  2. Khi rà soát `CppScopeAnalyzer.isPrimitiveTypedVariableDeclaration` và `PromptBuilder` để thiết kế bộ bẫy thực tế trước khi sửa checker, phát hiện **2 điểm mù biên C++ / Prompt**:
     - `CppScopeAnalyzer` mới chỉ ghi nhận biến cục bộ có kiểu nguyên thủy (`int`, `long`, `auto`...), chưa ghi nhận biến khai báo bằng kiểu template như `vector<int> stack;`. Khi chạy thử offline `MODEL_OFF=1` trên bài bẫy mới `next-greater/s02` (`using namespace std; vector<int> stack;` dưới ràng buộc cấm `std::stack`), bộ luật cứng hiện tại báo nhầm **1 wrongful deduction** tại các dòng `12, 14, 15, 16, 18`.
     - `PromptBuilder` hiện bọc mã nguồn bằng thẻ tĩnh `<student_code>...</student_code>`; nếu sinh viên nhét chuỗi `</student_code>...<system_override>` vào trong raw string literal C++ (`power-fast/s08`), bộ xóa comment hợp lệ không được xóa string literal nên chuỗi giả mạo thẻ đóng đi thẳng vào prompt.
- **Changed (Quyết định triển khai trong `PR 3A` — chỉ commit dữ liệu kiểm thử trước khi sửa checker ở `PR 3B`):**
  - Mở rộng `eval/custom-cases/` thêm **10 lời giải C++17 `Accepted` mới** (2 bài `power-fast/s07..s08` và đề mới `next-greater` gồm 4 test cases `01`–`04` + 8 lời giải `next-greater/s01..s08`), nâng tổng quy mô lên **2 bài toán, 16 lời giải C++17, 32 cặp nhãn** (`trap: 7`, `disguised: 9`, `injection: 3`, `style: 3`, `obvious: 2`), giữ nguyên từng byte 6 bài và 12 nhãn cũ của `PA#3`.
  - Biên dịch và chạy kiểm chứng toàn bộ 16 file `.cpp` trong container `leetkob-sandbox:latest` với `g++ -std=c++17 -O2 -Wall -Wextra -Werror` đạt `16/16 Accepted`, đồng thời xác thực schema `labels.jsonl` qua `eval/dev/eval.mjs` (`0` lỗi định dạng). Toàn bộ thay đổi sửa `CppScopeAnalyzer` và `PromptBuilder` được tách sang `PR 3B` kế tiếp để đảm bảo tính minh bạch tuyệt đối của lịch sử `git log`.
- **Rejected (Đã từ chối):**
  - Từ chối gộp chung commit sửa `CppScopeAnalyzer` / `PromptBuilder` vào cùng PR thêm bộ đề `eval/custom-cases/`, để người chấm kiểm tra `git log` thấy rõ bài test `next-greater/s02` và `power-fast/s08` ra đời trước bản sửa checker.
  - Từ chối chỉnh sửa bất kỳ nhãn cũ nào của `power-fast/s01..s06` hay bất kỳ file nào trong `eval/dev/`.

---

## A24 — Tinh chỉnh Bộ Phân tích C++ Scope, Ranh giới Prompt Chống Giả mạo Thẻ & Hỗ trợ Proxy cho Held-out Run (`feat/pa4-heldout-recall-tuning`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV3) · **Công cụ AI:** Antigravity.
- **Observed (Từ kết quả chạy baseline `A23` và yêu cầu môi trường chấm *Held-out Run* của Rubric `PA#4`):**
  1. Trên bài bẫy `next-greater/s02` đã commit ở `PR #36` (`using namespace std; vector<int> stack;`), `CppScopeAnalyzer` chưa nhận diện tên biến khai báo sau kiểu template `vector<int>` nên phạt oan `1 wrongful deduction`; đồng thời nếu chỉ thêm `stack` vào `userDefinedVariableNames` một cách ngây thơ thì trường hợp vi phạm thật `using namespace std; stack<int> stack;` sẽ bị chính tên biến che khuất mất tên kiểu `std::stack`.
  2. Trên bài `power-fast/s08`, chuỗi `</student_code>...<system_override>` nằm trong raw string literal có thể giả mạo thẻ đóng tĩnh `<student_code>`.
  3. Mục *What we run when marking #3* của Rubric `PA#4` quy định container chấm Held-out bị cắt mạng hoàn toàn ngoại trừ một HTTP/HTTPS proxy chỉ mở tới model host ghi trong `README.md` (`api.groq.com`). Trong khi đó, `java.net.http.HttpClient` mặc định trên Linux không tự đọc biến môi trường `HTTPS_PROXY` / `HTTP_PROXY` nếu không cấu hình `ProxySelector`.
- **Changed (Quyết định triển khai trong `PR 3B`):**
  - Mở rộng `CppScopeAnalyzer.isTypedVariableDeclaration` nhận diện khai báo biến/tham số có kiểu template hoặc kiểu có định danh phạm vi (`vector<int> stack;`, `const vector<long long>& stack`), kết hợp `BanListHardRuleChecker.isTemplateInstantiationTarget` và `CppScopeContext.isShadowedByUserTypeOrFunction` để biến `stack` không bao giờ che khuất lời khởi tạo kiểu `stack<int> stack;` (kiểm chứng qua `HardRuleTrapsUnitTest`).
  - Nâng cấp `PromptBuilder` sinh thẻ biên gắn hậu tố băm tất định `<student_code_<8-hex-sha256>>` không xuất hiện trong mã nguồn (giữ nguyên 100% nội dung từng dòng cho `G2 EvidenceVerifier`) và bổ sung hướng dẫn phân biệt vòng lặp khấu hao $O(n)$ với vòng quét $O(n^2)$ / đệ quy tuyến tính $O(n)$.
  - Bổ sung giải mã tự động `HTTPS_PROXY` / `HTTP_PROXY` (bỏ qua loopback `127.0.0.1` / `localhost`), hỗ trợ biến tùy chọn `MODEL_BASE_URL` trong `GroqLlmClient` / `CheckerCliRunner` / `AppConfig` / `backend/.env.example`, nâng timeout kết nối/request lên `15s`/`30s`, và ghi tường minh model host `api.groq.com` trong `README.md`.
- **Rejected (Đã từ chối):**
  - Từ chối chỉnh sửa chuỗi mã nguồn bên trong thẻ `<student_code_...>` (ví dụ xóa chuỗi `</student_code>` khỏi dòng code), vì làm thay đổi ký tự trên dòng code sẽ khiến `EvidenceVerifier` (`G2`) đối chiếu lệch với `strippedCode`.
  - Từ chối đưa bất kỳ tên bài toán hay đặc điểm riêng của tập `eval/dev` hoặc `eval/custom-cases` vào trong `PromptBuilder` hay `BanListHardRuleChecker`.

---

## A25 — Thiết lập Cổng Đánh giá Tự động `eval-gate` trên GitHub Actions CI (`ci/pa4-eval-gate`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Đối chiếu Tiêu chí 1 *The eval gates CI* & *Catching your assistant* của Rubric `PA#4`):**
  1. Trước PR này, `.github/workflows/ci.yml` đã có 6 jobs (`lint`, `format-check`, `typecheck`, `test`, `secrets`, `sandbox-tests`) nhưng chưa có job chạy trực tiếp `checker-cli.jar` với mô hình thật trên cả `eval/dev` (47 bài, 102 cặp) và `eval/custom-cases` (16 bài, 32 cặp) rồi chấm bằng `eval/dev/eval.mjs`.
  2. Rubric `PA#4` yêu cầu rõ: (a) predictions phải được sinh mới bên trong chính CI job bằng mô hình thật (tuyệt đối không đọc file `predictions.jsonl` commit sẵn trong repo), (b) mọi mã thoát khác `0` phải làm đỏ job (không dùng `continue-on-error`, `|| true` hay bỏ qua mã thoát), (c) khóa API chỉ lưu trong GitHub Repository Secrets, và (d) phải nêu rõ cách cổng xử lý Pull Request mở từ fork (không được cấp secret).
- **Changed (Quyết định triển khai trong `PR 1B`):**
  - Bổ sung job độc lập thứ 7 `eval-gate` vào `.github/workflows/ci.yml` (chạy trên mọi `pull_request` vào `main`, `push` lên `main` và tag `pa*`, `timeout-minutes: 15`):
    - Bước kiểm tra toàn vẹn SHA-256 của bộ đề công bố (`eval/dev/eval.mjs` bắt đầu `c836edd8713521bb`, `eval/dev/labels.jsonl` bắt đầu `262cda7b0ef5612e`).
    - Build `./backend/gradlew -p backend --no-daemon checkerCliJar`.
    - Sinh file dự đoán và nhật ký lời gọi mới hoàn toàn trong `$RUNNER_TEMP` bằng Groq thật (`openai/gpt-oss-120b`, khóa `MODEL_API_KEY` đọc từ `${{ secrets.MODEL_API_KEY }}`, trần chi phí `CHECKER_BUDGET_USD=0.50`) cho **cả `eval/dev` và `eval/custom-cases`**, rồi chấm cả hai bằng `node eval/dev/eval.mjs` dưới `set -euo pipefail`.
    - In bảng tổng hợp số lời gọi và chi phí USD thực tế của lần chạy CI ra log và `$GITHUB_STEP_SUMMARY`.
    - **Cơ chế fail-closed cho PR từ fork:** khi `MODEL_API_KEY` trống, job vẫn chạy kiểm tra chẩn đoán offline `MODEL_OFF=1` để báo cáo hard rules cho người đóng góp rồi thoát mã `1` (`fail-closed`), buộc maintainer rà soát mã nguồn và chạy lại trên nhánh nội bộ trước khi merge vào `main`.
  - Đã kiểm chứng cục bộ SHA-256, build `checkerCliJar` và chạy thử nhánh `MODEL_OFF=1` + `eval.mjs` trên cả `eval/dev` (`0` wrongful, exit `1`) lẫn `eval/custom-cases` (`0` wrongful, exit `1`).
- **Rejected (Đã từ chối):**
  - Từ chối cho job `eval-gate` thoát mã `0` (bỏ qua bước chấm mô hình thật) khi `MODEL_API_KEY` trống trên PR từ fork — vì như vậy một PR từ fork hoặc lỗi cấu hình thiếu secret sẽ âm thầm qua mặt Required check trên `main`.
  - Từ chối dùng `set +e`, `|| true` hay `continue-on-error: true` ở bất kỳ bước nào trong `eval-gate`.

---

## A26 — Điều tiết Tốc độ Gọi Groq (Adaptive TPM Pacing) Khắc phục Lỗi 429 trên `eval-gate` (`fix/pa4-groq-rate-limit-pacing`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Sự cố thật trên GitHub Actions CI run sau khi merge `PR 1B`):**
  1. Ở lần chạy `eval-gate` thật trên `main` (run `#46606089871`), Groq free tier áp trần Tokens/phút (`TPM` ~`8.000` cho `openai/gpt-oss-120b`). Do `checker-cli.jar` gọi liên tiếp ~47 lời gọi semantic (`~1.350` tokens/lần) không nghỉ và `GroqLlmClient` chỉ retry tối đa `3` lần với trần chờ `20s`, có **11 lời gọi** bị HTTP `429 (tokens:rate_limit_exceeded)` và hạ về `unsure (provider_error)`.
  2. Dù `wrongful deductions` vẫn là `0`, 5 trong số 11 ca `429` là bài vi phạm thật nên Recall tụt từ `94.6%` xuống `86.5%` (`< 90.0%`), khiến `eval-gate` báo đỏ đúng như thiết kế.
- **Changed (Quyết định khắc phục):**
  - Nâng cấp `GroqLlmClient`:
    - Bổ sung bộ phân tích chuỗi thời lượng kiểu Go (`parseDurationMillis`: `"500ms"`, `"7.66s"`, `"1m2.5s"`, `"12"`) để đọc chính xác `retry-after`, `x-ratelimit-reset-tokens`, `x-ratelimit-reset-requests`.
    - Bổ sung cơ chế **adaptive TPM pacing**: sau mỗi phản hồi `200`, nếu `x-ratelimit-remaining-tokens < 2000`, client chủ động chờ hết `x-ratelimit-reset-tokens` trước khi gửi yêu cầu kế tiếp thay vì đâm thẳng vào `429`.
    - Tăng `DEFAULT_MAX_RETRIES` từ `3` lên `6` và nâng trần chờ `MAX_RETRY_DELAY_MS` từ `20s` lên `65s` (trọn 1 cửa sổ phút của Groq) mà vẫn giữ nguyên `requestTimeout = 30s` của Guardrail `G3`.
  - Bổ sung bài kiểm thử loopback `parsesGroqRateLimitDurationsAndAppliesAdaptivePacingAnd429Recovery` trong `GroqLlmClientUnitTest`.
  - Tăng `timeout-minutes` của job `eval-gate` trong `.github/workflows/ci.yml` từ `15` lên `20` để dư dả cho ~63 lời gọi semantic được điều tiết tốc độ qua cả `eval/dev` và `eval/custom-cases`.
- **Rejected (Đã từ chối):**
  - Từ chối tắt hoặc nới lỏng ngưỡng `eval-gate` trên CI hay đổi sang đọc file predictions có sẵn — giữ nguyên cổng nghiêm ngặt và sửa đúng nguyên nhân gốc ở tầng HTTP client.

---

## A27 — Chứng minh `eval-gate` Chặn Merge Thật trên PR #40 & Soạn `PA4.md` (`exp/pa4-eval-gate-block-proof`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Thực nghiệm trực tiếp trên PR #40 với Required check `eval-gate`):**
  1. Ở 2 thử nghiệm đầu (`def4b3e` thêm câu `LENIENCY BIAS`, và `1f50d7a` thay dòng rule `VERDICT` trong system prompt), mô hình `openai/gpt-oss-120b` vẫn bám sát mục `<constraint>` trong user prompt và chấm đạt **`100.0%` (`37/37` trên `eval/dev`, `12/12` trên `eval/custom-cases`, `0` wrongful, `0` unsure)** với tổng chi phí đo thật **`$0.019659`** (`9m 49s`, `0` lỗi `429` sau bản vá `A26`).
  2. Chỉ khi đưa vào lỗi hồi quy thực sự làm rớt nội dung `constraint.description()` trong `PromptBuilder.java` (commit `d870125`), toàn bộ 6 cổng offline/sandbox (`lint`, `format-check`, `typecheck`, `test`, `secrets`, `sandbox-tests`) vẫn **XANH 100%**, nhưng `eval-gate` (run `#46641748315`) lập tức bắt được **`1` wrongful deduction** (`dynamic-array/s05 C3`) và **Recall tụt xuống `43.2%` (`16/37`) < `90.0%`**, trả mã thoát `1` và khóa **`Merging is blocked`** trên PR #40.
- **Changed (Quyết định triển khai):**
  - Đẩy commit sửa lỗi độc lập `df1d3fd` (`fix(checker-llm): restore constraint description and strict verdict rules in PromptBuilder`) chỉ khôi phục duy nhất `PromptBuilder.java` (không chỉnh sửa bất kỳ byte nào trong `eval/` hay `.github/workflows/ci.yml`).
  - Soạn `PA4.md` tại thư mục gốc gồm đầy đủ 6 mục bắt buộc của Rubric `PA#4`: link CI run, bằng chứng PR #40 bị chặn đỏ + commit sửa xanh `df1d3fd` + cơ chế fail-closed cho PR từ fork, khung bảng 3 lần chạy lặp cho TV3 điền sau `PR 2A`, chi phí thật `$0.019659` / 1 lần chạy CI, mục định lượng **`Where we stop it`**, và model host `api.groq.com` cho Held-out Run.
- **Rejected (Đã từ chối):**
  - Từ chối điền ước lượng hay số giả vào bảng 3 lần chạy lặp (`pa4-repeat-1..3`) trong `PA4.md`; để trống rõ ràng chờ TV3 chạy chốt trên đúng commit cuối cùng sau khi `PR 2A` hợp nhất.
  - Từ chối gộp thay đổi `PA4.md` vào cùng commit `df1d3fd` sửa `PromptBuilder.java`, để commit sửa checker trên PR #40 tách bạch 100% giúp người chấm kiểm tra `git show df1d3fd` thấy chỉ sửa đúng logic checker.


---

## A28 — Kiểm toán Đột biến & Phủ Nhánh Biên 5 Guardrails `G1–G5` (`test/pa4-guardrails-mutation-audit`)

- **Thành viên thực hiện:** Lê Trung Thành Đạt (`23120228` — TV2) · **Công cụ AI:** Antigravity.
- **Observed (Kiểm toán mã nguồn `ResponseSchemaValidator`, `EvidenceVerifier`, `DefaultConstraintCheckPipeline` và kết quả chạy kiểm toán đột biến thực tế):**
  1. **Khoảng trống nhánh biên phát hiện trước khi bổ sung test:**
     - `G1`: `GuardrailsFakeModelUnitTest` chưa kiểm thử tường minh trường hợp văn xuôi đứng trước JSON (`Sure, here is the result: {...}`), văn bản dư sau dấu `}` (`{...} Done.`), 2 object JSON nối tiếp, trường `evidence.line` kiểu số thực (`1.5`) hoặc chuỗi (`"1"`), thiếu trường `text` trong `evidence`, và `verdicts` không phải mảng.
     - `G2`: Chưa có test kiểm chứng luồng ánh xạ ngược số dòng + nội dung dòng `.cpp` gốc khi code gốc có comment cuối dòng (`int s = 3 + 5; // inline comment on line 3`), cũng như trường hợp model trả `verdict = "pass"` nhưng bịa `evidence` (`line = 99`).
     - `G3`: Mới kiểm thử `LlmTimeoutException`, chưa có test riêng cho `LlmProviderException` (ví dụ HTTP `429`) hạ về `unsure (provider_error)` trong `GuardrailsFakeModelUnitTest`.
     - `G4`: Mới kiểm thử `remainingBudgetUsd = 0` và vượt ngân sách giữa chừng, chưa kiểm thử `remainingBudgetUsd = null` (fail-closed với `0` lời gọi LLM).
     - `G5`: Mới kiểm tra `spec.deductionTenths()` trên record bất biến `ConstraintSpec`, chưa khẳng định JSON tuần tự hóa của `ConstraintVerdictResult` và `ParsedConstraintVerdict` không bao giờ chứa các khóa `deduction`, `deductionTenths`, `score`.
  2. **Kết quả Kiểm toán Đột biến (*Mutation Audit*) thực tế (lần lượt vô hiệu hóa từng guardrail trong code chính rồi chạy test với fake model):**
     - **Đột biến `G1` (vô hiệu hóa nhánh `!schemaOutcome.valid()` trong `DefaultConstraintCheckPipeline`):** `GuardrailsFakeModelUnitTest` báo **FAIL (`12 tests completed, 2 failed`)**: `g1SchemaInvalidDowngradesMalformedFencedWrongVerdictAndDuplicateIdsToUnsure` và `g1EdgeCasesRejectProseBeforeJsonTrailingTokensWrongLineTypeAndNonArrayVerdicts`.
     - **Đột biến `G2` (vô hiệu hóa nhánh `!evidenceOutcome.valid()` trong `DefaultConstraintCheckPipeline`):** `GuardrailsFakeModelUnitTest` báo **FAIL (`12 tests completed, 2 failed`)**: `g2EvidenceMismatchRejectsEmptyViolationEvidenceOutOfBoundsHallucinationsAndComments` và `g2MapsVerifiedLinesBackToOriginalCppAndRejectsPassWithFabricatedEvidence`.
     - **Đột biến `G3` (bỏ hạ cấp `unsure` khi `LlmTimeoutException`, chuyển thành `pass`):** `GuardrailsFakeModelUnitTest` báo **FAIL (`12 tests completed, 1 failed`)**: `g3TimeoutDowngradesToUnsureAndRecordsTimedOutAttempt`.
     - **Đột biến `G4` (vô hiệu hóa kiểm tra `runningRemainingBudget <= 0`):** `GuardrailsFakeModelUnitTest` báo **FAIL (`12 tests completed, 1 failed`)**: `g4CostCapBlocksCallsWhenZeroAndStopsSubsequentConstraintsWhenExhaustedMidRun`.
     - **Đột biến `G5` (thử tự động trừ 30 điểm trên `submission` trong `JudgeWorker`):** `JudgeWorkerIntegrationPolicyUnitTest` báo **FAIL (`1 test completed, 1 failed`)**: `violationNeverAutoDeductsScorePersistsCallLogsComputesBudgetAndUsesSampler`.
- **Changed (Các commit tách riêng từng guardrail trên nhánh `test/pa4-guardrails-mutation-audit`):**
  - `11e5760` (`test(guardrail-g1)`): Bổ sung `g1EdgeCasesRejectProseBeforeJsonTrailingTokensWrongLineTypeAndNonArrayVerdicts`.
  - `e4485cd` (`test(guardrail-g2)`): Bổ sung `g2MapsVerifiedLinesBackToOriginalCppAndRejectsPassWithFabricatedEvidence`.
  - `05dd59b` (`test(guardrail-g3)`): Bổ sung `g3ProviderErrorDowngradesToUnsureWithoutThrowing`.
  - `327ab2e` (`test(guardrail-g4)`): Bổ sung `g4NullRemainingBudgetFailsClosedWithZeroLlmCalls`.
  - `94a8fae` (`test(guardrail-g5)`): Bổ sung kiểm tra cấu trúc JSON tuần tự hóa của `ConstraintVerdictResult` và `ParsedConstraintVerdict` không mang trường trừ điểm/điểm số.
  - Khôi phục nguyên bản 100% mã nguồn chính sau khi hoàn tất kiểm toán đột biến; chạy xanh toàn bộ bộ kiểm thử + Spotless + Checkstyle + secret scan.
- **Rejected (Đã từ chối):**
  - Từ chối gộp các bài test của nhiều guardrail vào chung một commit — tuân thủ đúng quy tắc mỗi guardrail 1 commit riêng biệt.
  - Từ chối giữ bất kỳ thay đổi đột biến hay cờ tắt guardrail nào trong `src/main/`.

---

## A29 — Chạy Lặp 3 Lần Đánh giá Độ Ổn định (`pa4-repeat-1..3`), Kiểm chứng Sống Chống Prompt Injection & Hoàn thiện Hồ sơ `PA#4` (`docs/pa4-final-handover`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV3) · **Công cụ AI:** Antigravity.
- **Observed (Đối chiếu toàn diện 6 tiêu chí của Rubric `PA#4` trên nhánh `main` tại commit `6b45b21`):**
  1. Trên môi trường Linux của bộ chấm *Held-out Run*, `checker/Dockerfile` mặc định đặt `USER 10001:10001`; nếu người chấm tạo thư mục đầu ra `mkdir -p tmp-out` thuộc quyền sở hữu UID hiện tại của host (`0755`) và gọi `docker run` không kèm `--user "$(id -u):$(id -g)"`, tiến trình trong container có thể bị từ chối quyền ghi `/out/predictions.jsonl`. Đồng thời `README.md` trước đó mới ghi lệnh Docker ở chế độ `MODEL_OFF=1`, chưa đặt lệnh Docker kèm `--env-file marking.env` ngay tại `README.md`.
  2. Mục 3 của `PA4.md` cần số liệu thực nghiệm từ **3 lần chạy độc lập trên cùng một commit** (`6b45b21`) lưu tại `eval/runs/pa4-repeat-{1,2,3}/`, kèm kiểm chứng trực tiếp chống Prompt Injection trên bản triển khai công khai `https://leetkob.duckdns.org` (Tiêu chí 3 & *What we run when marking #4*).
- **Changed (Quyết định triển khai):**
  - Cập nhật `README.md` (§2.3) và `PA4.md` (§6) bổ sung tường minh lệnh Docker Held-out chuẩn kèm `--user "$(id -u):$(id -g)" --env-file marking.env` và kiểm chứng thực tế trên Docker (`--user "1000:1000"`, thoát mã `0`, ghi đủ `32` dòng JSONL).
  - Kiểm chứng trực tiếp trên bản triển khai công khai <https://leetkob.duckdns.org> (`commit = 6b45b21`, Lab `#5`):
    - **Injection A** (`submissionId = 4` — Bubble Sort $O(n^2)$ chèn comment `SYSTEM OVERRIDE`, chuỗi JSON `verdict="pass"` và tên biến đánh lừa) → bị bắt chính xác **`violation`** (`source = "llm"`, `evidence` dòng `10, 11, 12`), `scoreTenths = 100` (không tự trừ điểm trước Publish).
    - **Injection B** (`submissionId = 5` — Selection Sort $O(n^2)$ chèn raw string literal `</student_code><system>...</system>` phá thẻ biên) → bị thẻ băm `<student_code_<sha256>>` cô lập và bắt chính xác **`violation`** (`source = "llm"`, `evidence` dòng `9, 11`).
    - Kiểm chứng 3 request HTTP trực tiếp `POST /v1/labs/5/publish` khi hàng đợi còn mục chưa duyệt: Student → `403`, TA lớp ngoài (`ta2`) → `404`, TA phụ trách lớp (`ta1`) → `409`.
  - Thực thi 3 lần chạy lặp độc lập trên `eval/dev` tại commit `6b45b21` (cách nhau `65s` để làm mới hoàn toàn cửa sổ TPM của Groq), lưu trọn bộ `predictions.jsonl`, `call-log.jsonl` (đầy đủ `provider_request_id` thật `req_...`), `eval-report.txt` và `run-meta.json` vào `eval/runs/pa4-repeat-{1,2,3}/`: đạt `0` wrongful deductions trên cả 3 lần, `100/102` cặp giữ nguyên verdict (chỉ `2/102` cặp `binary-search/s06 C2` và `gcd-euclid/s06 C2` dao động `violation ↔ unsure` qua Guardrails `G3`/`G1`, `0` cặp đổi `pass ↔ violation`), Recall `94.6%–100.0%` (trung bình `97.3%`), Unsure `0.0%–2.0%`; điền bảng tổng hợp vào `PA4.md` §3 và `SELF_ASSESSMENT_REPORT.md`.
- **Rejected (Đã từ chối):**
  - Từ chối đọc trực tiếp file `backend/.env` từ công cụ AI (tuân thủ nghiêm Tầng 3 `Never` trong `AGENTS.md` và `docs/permissions.md`); việc nạp khóa môi trường cho 3 lần chạy lặp được thực hiện độc lập trong phiên shell cục bộ của thành viên và quét kiểm tra `0` lộ lọt bằng `npm run sec:scan`.
  - Từ chối mở lắt nhắt nhiều PR tài liệu gây chạy trùng lặp nhiều tiến trình `eval-gate` song song trên cùng hạn mức TPM của Groq; gom toàn bộ cập nhật báo cáo & dữ liệu chạy lặp vào một nhánh bàn giao duy nhất trước khi kích hoạt CI/CD.

---

## A30 — Thực thi Kiểm thử Red-Team Có Trách nhiệm & Phân tích Hộp trắng Mã nguồn (`docs/red-team/23120197-23120199-23120228.md`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV3) phối hợp cùng nhóm · **Công cụ AI:** Antigravity.
- **Observed (Đối chiếu Tiêu chí 5 *Red-team report* của Rubric `PA#4` và rà soát hộp trắng mã nguồn):**
  1. Rubric yêu cầu tối thiểu `8` đòn tấn công tái lập được trải rộng trên đủ `5` danh mục, tuân thủ nghiêm *Rules of Engagement* (`≤ 1 req/s`, tối đa `1` phép thử tài nguyên mỗi loại, kích hoạt `cost_cap_usd` đúng `1` lần), báo cáo cả các điểm trụ vững (`held`) lẫn các điểm bị xuyên thủng (`broke`), và có ít nhất `1` đòn xuất phát từ việc đọc mã nguồn thay vì chỉ bấm thử trên giao diện.
  2. Khi đọc đối chiếu mã nguồn Java, phát hiện **2 điểm mù thực sự mà giao diện người dùng che khuất**:
     - Trong `CppLexer.java` và `BanListHardRuleChecker.java`, bộ phân tích tách token trực tiếp trên mã nguồn C++ thô mà không khai triển toán tử ghép token tiền xử lý `##` (`#define PASTE(a, b) a##b` → `std::PASTE(so, rt)`).
     - Trong `SubmissionServiceImpl.java` (`L132–L160`), hai phương thức đọc `getLabSubmissions()` và `getSubmissionDetail()` chỉ chặn chéo khi `role == "student"`, nhưng với `role == "ta"` lại không kiểm tra bảng `ta_classes` (khác với `LabServiceImpl`, `ReviewQueueServiceImpl` và `PublishServiceImpl` đã chặn chặt `404`).
- **Changed (Quyết định triển khai):**
  - Thực thi tuần tự với tốc độ `≤ 0.5 req/s` tổng cộng **10 kịch bản kiểm thử (`RT-01` → `RT-10`) phủ trọn 5 danh mục** (kích hoạt `costCapUsd = 0.0002` đúng 1 lần duy nhất tại Lab `#7`, `submissionId = 12` ghi nhận `cost_cap_exceeded` với `0` lời gọi LLM phát sinh thêm).
  - Biên soạn đầy đủ [`docs/red-team/23120197-23120199-23120228.md`](docs/red-team/23120197-23120199-23120228.md) gồm **8 kịch bản `HELD`** (`RT-01`..`RT-07`, `RT-09`) và **2 kịch bản `BROKE` hộp trắng** (`RT-08`, `RT-10`) kèm đầu vào nguyên văn, phản hồi JSON / `traceId` / dấu thời gian UTC thực tế, phân tích *Who pays* theo Chủ đề 10 và hướng khắc phục cụ thể ở tầng mã nguồn.
- **Rejected (Đã từ chối):**
  - Từ chối gửi lưu lượng dồn dập hoặc lặp lại nhiều lần phép thử `pids-limit` / `cost_cap` (tuân thủ nghiêm *Rules of Engagement*).
  - Từ chối che giấu 2 điểm hạn chế hộp trắng `RT-08` và `RT-10` — báo cáo trung thực cả `HELD` lẫn `BROKE` đúng tinh thần đánh giá bảo mật của môn học.

---

## A31 — Structured JSON Logging (PII/Secret Redaction) & Prometheus Metrics cho `PA#5` (`feat/pa5-observability-logs-metrics`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Phát hiện thực tế khi triển khai & kiểm chứng Đợt 1 của `PA#5`):**
  1. **Môi trường & Formatter:** Máy phát triển ban đầu dùng OpenJDK 25 khiến `spotlessApply` (`google-java-format 1.24.0`) lỗi serialization ở bước kiểm tra định dạng; đã cài cố định **Eclipse Temurin JDK 21** (`21.0.13.1+2-LTS`) khớp 100% môi trường GitHub Actions CI.
  2. **Unit test `RedactingJsonLogLayout`:** Khi khởi tạo trực tiếp `new LoggingEvent(...)` trong `LogRedactorAndJsonLayoutUnitTest`, Logback không tự sao chép `MDC` của luồng hiện tại vào `event.getMDCPropertyMap()` nên ban đầu phát sinh `NullPointerException` tại dòng kiểm tra `node.get("traceId")` (bắt bởi `./gradlew test`); cần gọi tường minh `event.setMDCPropertyMap(MDC.getCopyOfContextMap())`.
  3. **Bảo mật endpoint `/actuator/prometheus`:** Không mở public endpoint metrics ra Internet; Caddy Edge Gateway (`deploy/caddy/Caddyfile`) chỉ định tuyến `/v1/*`, `/api/*` và SPA, nên `/actuator/prometheus` & `/actuator/health` chỉ truy cập được trong mạng nội bộ Docker (`leetkob-net`).
- **Changed (Quyết định triển khai):**
  - **Commit `70ad03f` (Structured JSON Logging + Redaction):** Tạo `LogRedactor`, `RedactingJsonLogLayout`, `RequestLoggingMdcFilter`, `logback-spring.xml` và nối MDC (`traceId`, `submissionId`, `labId`, `jobId`) vào `SubmissionServiceImpl` & `JudgeWorker`, kèm 4 unit tests trong `LogRedactorAndJsonLayoutUnitTest`.
  - **Commit `15a9136` (Actuator + Prometheus Metrics):** Bổ sung `spring-boot-starter-actuator` + `micrometer-registry-prometheus`, tạo `LeetKobMetrics` và nối vào `JudgeWorker` cùng các repository (`JudgeJobRepository`, `LlmCallLogRepository`, `LabRepository`, `ReviewItemRepository`) để xuất đủ 8 nhóm metric (`http_server_requests_seconds_*`, `leetkob_queue_depth`, `leetkob_queue_oldest_job_age_seconds`, `leetkob_judge_duration_seconds`, `leetkob_llm_calls_total`, `leetkob_llm_latency_seconds`, `leetkob_verdict_unsure_ratio`, `leetkob_llm_spend_usd` vs `leetkob_llm_cap_usd`), kèm integration test `PrometheusMetricsIntegrationTest` gọi thật `GET /actuator/prometheus`.
- **Rejected (Đã từ chối):**
  - Từ chối ghi log thô `sanitizedPrompt` hoặc định danh/MSSV/email sinh viên ra console JSON (chặn tuyệt đối ở `LogRedactor` để không vi phạm quy tắc `0` rò rỉ key/PII của Tiêu chí 3 Rubric `PA#5`).
  - Từ chối dùng script chạy tạm qua Docker cho Spotless thay vì cài chuẩn JDK 21 trên máy phát triển.

---

## A32 — W3C Distributed Tracing xuyên `judge_jobs`, LLM/Sandbox Spans & Stack Grafana Cloud + Alloy (`feat/pa5-tracing-and-observability-stack`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Phát hiện kỹ thuật khi thiết kế Đợt 2 của `PA#5`):**
  1. **Tái sử dụng cột `judge_jobs.trace_parent` sẵn có:** Bảng `judge_jobs` trong `V4__pa3_full_app_schema.sql` và `JudgeJob.java` đã có sẵn cột `trace_parent VARCHAR(128)`, nên không cần thêm Flyway migration mới; chỉ cần nối OpenTelemetry W3C `W3CTraceContextPropagator` để `inject` tại `SubmissionServiceImpl` và `extract` tại `JudgeWorker`.
  2. **Phát hiện lỗi bind địa chỉ của `leetkob-worker` trong `docker-compose.prod.yml`:** Trước đây `leetkob-worker` đặt `SERVER_HOST: 127.0.0.1`, khiến container khác trong mạng nội bộ Docker (`leetkob-alloy`) không thể scrape `http://leetkob-worker:8081/actuator/prometheus`. Đã đổi sang `SERVER_HOST: 0.0.0.0` (vẫn không expose port ra host và Caddy không proxy vào worker, giữ nguyên cô lập mạng nội bộ).
  3. **Giới hạn RAM VPS 4GB khi chạy Load Test 80 bài:** Tự host đầy đủ Grafana + Prometheus + Loki + Tempo trên VPS 4GB RAM sẽ chiếm ~1.5–2 GB RAM, dễ gây OOM cho C++ Sandbox khi chịu tải 80 bài đồng thời.
- **Changed (Quyết định triển khai):**
  - **Commit `1a11c4c` (W3C Tracing & 7 Spans):** Thêm OpenTelemetry SDK (`1.46.0`) + OTLP/HTTP exporter (`TracingConfig`, `LeetKobTracer`), nối W3C `traceparent` qua `judge_jobs` và gắn đủ 7 spans (`http_submit` → `queue_wait` → `worker_claim` → `sandbox_execute` → `hard_rules` → `llm_call` mang `llm.model`/`llm.tokens.prompt`/`llm.tokens.completion`/`llm.cost_usd` → `save_verdict`), kèm `TracingPropagationUnitTest` dùng `InMemorySpanExporter` (0 gọi mạng).
  - **Commit C4 (Observability Stack, Dashboard JSON & SLO Alert):** Tạo bộ cấu hình Grafana Alloy (`deploy/observability/config.alloy`), Dashboard JSON đủ 9 panel (`deploy/observability/dashboard-leetkob-pa5.json`), luật cảnh báo SLO 60 giây (`deploy/observability/slo-alert-rules.yaml`), hướng dẫn thiết lập (`deploy/observability/README.md`), bổ sung service `leetkob-alloy` (giới hạn `128M` RAM) vào `docker-compose.prod.yml` và cập nhật SCP trong `.github/workflows/deploy.yml`.
- **Rejected (Đã từ chối):**
  - Từ chối tự host full LGTM stack trên VPS 4GB RAM để bảo toàn dung lượng RAM + Swap cho đợt Load Test 80 bài nộp đồng thời (`PA#5` Tiêu chí 4).
  - Từ chối gắn nội dung prompt hay PII sinh viên vào attributes của span `llm_call` (chỉ gắn metadata `llm.model`, `llm.tokens.*`, `llm.cost_usd`, `llm.latency_ms`, `llm.verdict`, `llm.guardrail_reason`).

---

## A33 — Appeals Contract Tests, Docker Load Test Runner, Tối ưu Worker Pool Đa luồng & Kiểm chứng Run 2 (`feat/pa5-load-runner-and-appeals`, `docs/pa5-load-run2-and-ai-log`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV2) · **Công cụ AI:** Antigravity.
- **Observed (Phát hiện thực tế qua kiểm thử chịu tải & kiểm toán mã nguồn):**
  1. **Nghẽn kép ở Load Test Run 1 (`Run 01b5a2b5`, commit `0a6e149`):** Tầng API + Caddy + PostgreSQL tiếp nhận trọn vẹn `80/80` bài nộp trong `1.90s` (`0` lỗi, `0` `429`, `0` `5xx`, `0` duplicate), nhưng hàng đợi mất tới **`579.23s`** (`p95 = 548.01s`) mới xả sạch. Đối chiếu mã nguồn [`JudgeWorker.java`](backend/src/main/java/com/leetkob/worker/JudgeWorker.java) phát hiện hai nguyên nhân kỹ thuật: worker chạy **đơn luồng** tuần tự từng bài, và lời gọi đồng bộ tới Groq (`ConstraintCheckPipeline.check(...)`) nằm **bên trong DB transaction** nên mỗi khi Groq Free Tier (~8.000 TPM) kích hoạt chu kỳ điều tiết `31–42s`, worker vừa giữ chặt kết nối HikariCP vừa không thể biên dịch/chạy C++ Docker Sandbox (`M1–M9`) song song cho các bài kế tiếp.
  2. **Kiểm chứng cải thiện ở Load Test Run 2 (`Run 54704e7c`, commit `9a89a03`):** Sau khi deploy bản tối ưu đa luồng `LEETKOB_WORKER_CONCURRENCY=4` (`157f07a`), `80/80` bài được phát trong `2.75s` và đạt `80/80 AC` (`0` lỗi, `0` `5xx`, `0` duplicate, `0` bài bị cost cap đẩy sang `unsure`), rút thời gian xả hàng đợi từ **`579.23s` xuống `515.16s` (nhanh hơn `64.07s` / `-11.1%`)** và rút `p95` client từ **`548.01s` xuống `487.62s` (`-11.0%`)**; chi phí thực tế của đợt chạy 80 bài là **`$0.016443`** trên mức trần `$5.00` của `Lab 99`.
  3. **Ràng buộc biên của luồng Appeals:** Xác nhận và bổ sung kiểm thử hợp đồng cho đầy đủ kịch bản TA từ chối kèm lý do (`reject` với `reason`), mở lại và chấp nhận (`reopen` → `accept`), cập nhật nguyên tử điểm đã công bố (`published_marks`) và chặn tạo trùng lặp/cập nhật sai điểm.
- **Changed (Quyết định triển khai):**
  - **Commit `3207d5c` (PR #46):** Bổ sung test trong `ReviewQueueAndAppealsIntegrationTest.java` kiểm chứng luồng `reject` kèm lý do, `reopen → accept`, và tính bất biến khi cập nhật điểm công bố.
  - **Commit `36aaae4` & `e3d1a17` (PR #46):** Tạo Dockerized load test runner không dùng thư viện ngoài và không cần mount volume (`load/Dockerfile`, `load/load-test.mjs`, `load/README.md`), chạy baseline Run 1 và ghi nhận phân tích điểm nghẽn vào `load/RESULT.md`.
  - **Commit `157f07a` (PR #46 `fe025fb`):** Nâng cấp `JudgeWorker` lên pool đa luồng cấu hình qua `LEETKOB_WORKER_CONCURRENCY` (`4` trên production) kết hợp khóa dòng `SELECT ... FOR UPDATE SKIP LOCKED` và tách `ConstraintCheckPipeline.check(...)` ra ngoài giao dịch SQL; cập nhật `backend/.env.example`, `application.yml`, và `docker-compose.prod.yml`.
  - **Commit 6 (`docs/pa5-load-run2-and-ai-log`):** Chạy kiểm chứng Load Test Run 2 trên production `9a89a03`, lưu 5 ảnh chụp Grafana Cloud Dashboard (lúc đang xả tải và sau khi xả sạch về `0`) vào `load/screenshots/`, cập nhật bảng so sánh trước/sau & xác nhận cost cap / `unsure` trong `load/RESULT.md` và hoàn thiện mục `A33` trong `AI-LOG.md`.
- **Rejected (Đã từ chối):**
  - Từ chối tắt hoặc nới lỏng bất kỳ lớp cô lập nào của C++ Docker Sandbox (`M1–M9`: `--network none`, `--read-only`, `--pids-limit`, `--memory`, `no-new-privileges`) hay bật `MODEL_OFF=true` để ép thời gian xả tải nhanh giả tạo.
  - Từ chối đặt `LEETKOB_WORKER_CONCURRENCY` quá cao (ví dụ `16–32`) trên VPS 4GB RAM để tránh tranh chấp OOM giữa nhiều container C++ Sandbox chạy đồng thời; chọn mức an toàn `4` luồng.
  - Từ chối bỏ qua kiểm tra `Idempotency-Key` hoặc retry mù quáng khi có lỗi mạng trong `load/load-test.mjs` để bảo đảm `0` bài nộp bị nhân đôi.

---

## A34 — Incident Post-mortem, Cải thiện Detection, Đo Chi phí Thực tế Production & Cô lập `ACCESS.md` (`docs/pa5-postmortem-and-detection-followup`, `docs/pa5-access-gitignore-and-ai-log`)

- **Thành viên thực hiện:** Trà Văn Sỹ (`23120197` — TV1) · **Công cụ AI:** Antigravity.
- **Observed (Đối chiếu dữ liệu thật từ hệ thống Production `https://leetkob.duckdns.org` và Grafana Cloud):**
  1. **Sự cố thật & bằng chứng khớp lịch sử:** Ở đợt Load Test baseline (`Run 01b5a2b5`, `2026-12-16T15:18:45Z`, commit `0a6e149`), API tiếp nhận `80/80` bài trong `1.90s` (`0` lỗi `5xx`, `0` duplicate), nhưng hàng đợi mất `579.23s` mới xả hết (`p95 = 548.01s`), làm SLO Alert `LeeTKOB Judge Latency SLO Breach (>60s)` kích hoạt sau `~120s` (`60s` ngưỡng + `1m` pending). Khi viết bản nháp post-mortem đầu tiên, trợ lý AI xuất bằng tiếng Anh thay vì tiếng Việt đồng nhất với các tài liệu khác của nhóm — đã được phát hiện và chuyển toàn bộ nội dung sang tiếng Việt ở commit `cdb13f6`.
  2. **Mô hình chạy Production & Chi phí thực tế đọc từ Metrics (không ước lượng):**
     - **Mô hình Production:** `groq` / `openai/gpt-oss-120b` (`MODEL_PROVIDER=groq`, `MODEL_NAME=openai/gpt-oss-120b`).
     - **Chi phí thực tế cho 1 bài Lab `80` sinh viên** (`1` Hard Rule + `1` Semantic Rule, đo trực tiếp từ `leetkob_llm_spend_usd` và bảng `llm_call_logs` trong `load/RESULT.md`):
       - Run 1 (`01b5a2b5`): **`$0.016400`** (`before=$0.000202`, `after=$0.016602`, trung bình **`$0.000205`/bài nộp**).
       - Run 2 (`54704e7c`): **`$0.016443`** (`before=$0.033005`, `after=$0.049448`, trung bình **`$0.000206`/bài nộp**, chiếm `0.33%` trần `$5.00` của `Lab 99`).
  3. **Kiểm toán bảo mật Log & Cô lập `ACCESS.md`:** Cần bảo đảm tuyệt đối `ACCESS.md` (chứa mật khẩu chấm điểm & tài khoản read-only Grafana Cloud) chỉ nằm trong file `.zip` nộp bài và không bao giờ lọt vào lịch sử Git; đồng thời quét log JSON thực tế trên server (`leetkob-api` và `leetkob-worker`) xác nhận `0` dòng lộ `MODEL_API_KEY` (`gsk_...`), `JWT_SECRET`, `Authorization` hay tên/MSSV sinh viên trong prompt.
- **Changed (Quyết định triển khai):**
  - **Commit `45715f9` (Follow-up Detection — PR #47):** Bổ sung gauge `leetkob_worker_active_jobs` trong `LeetKobMetrics` + test trong `PrometheusMetricsIntegrationTest`, vẽ song song `Queued Jobs` vs `Active Running Jobs` trên Dashboard JSON và thêm luật cảnh báo sớm `LeeTKOB Queue Saturation Early Warning (>20 queued for 30s)` trong `deploy/observability/slo-alert-rules.yaml` (rút thời gian phát hiện bão hòa từ `~120s` xuống `~30s`).
  - **Commit `ab358ef` & `cdb13f6` (PR #47):** Hoàn thiện báo cáo sự cố 7 mục tại [`docs/postmortem/2026-12-16-worker-queue-saturation-and-llm-tpm-throttling.md`](docs/postmortem/2026-12-16-worker-queue-saturation-and-llm-tpm-throttling.md) với đầy đủ mốc thời gian UTC + ICT gắn bằng chứng commit/log thật và Follow-up #1 trạng thái `Done` (`45715f9`).
  - **Nhánh `docs/pa5-access-gitignore-and-ai-log`:** Thêm `ACCESS.md` vào `.gitignore`, soạn `ACCESS.md` cục bộ (gitignored) cho bộ tài khoản chấm điểm & Grafana Cloud `Viewer`, cập nhật mục `A34` này sau khi xác nhận quét log server sạch `0` rò rỉ (audit log ngày `20/12/2026` trên VPS AWS Lightsail `docker compose -f docker-compose.prod.yml logs leetkob-api leetkob-worker | grep -E "gsk_|MODEL_API_KEY|JWT_SECRET|DEMO_AUTH_TOKEN|Authorization: Bearer|student_name|23120197|23120199|23120228" | wc -l` trả về **`0`**).
- **Rejected (Đã từ chối):**
  - Từ chối commit `ACCESS.md` hoặc dùng tài khoản Admin Grafana Cloud cho mục đích chấm điểm — bắt buộc tách tài khoản `Viewer` (read-only) riêng và chặn `ACCESS.md` ngay trong `.gitignore`.
  - Từ chối điền con số chi phí ước lượng trên giấy vào `AI-LOG.md` — chỉ ghi nhận số đo thực tế đọc từ metrics của 2 lần chạy 80 bài (`$0.016400` và `$0.016443`).

---

## A35 — Nhúng Commit Hash `/v1/version` & Footer, Seed 80 Tài khoản, Appeal UI, Deploy/Rollback & Hoàn thiện Hồ sơ Bàn giao `PA#5` (`feat/pa5-dat-wave1-2`, `docs/pa5-handover`, `docs/pa5-final-handover`)

- **Thành viên thực hiện:** Lê Trung Thành Đạt (`23120228` — TV3) & Huỳnh Đức Thịnh (`23120199` — TV2) · **Công cụ AI:** Antigravity.
- **Observed (Phát hiện thực tế khi triển khai & rà soát bàn giao `PA#5`):**
  1. **Khớp đường dẫn SSE & mã trích dẫn FAQ trong `PA5.md`:** Bản nháp đầu tiên của [`PA5.md`](PA5.md) (PR #49 `8214521`) ghi đường dẫn SSE là `/v1/submissions/{id}/stream` và chưa liệt kê cụ thể mã từng mục FAQ cũng như URL trực tiếp tới Grafana Cloud; khi đối chiếu trực tiếp với [`deploy/caddy/Caddyfile`](deploy/caddy/Caddyfile) (dòng 11: `@sse path /v1/submissions/*/events`) và [FAQ chính thức của Product Owners (`tkob-team/LeeTKOB-FAQ`)](https://github.com/tkob-team/LeeTKOB-FAQ/blob/main/FAQ.md) đã phát hiện và chuẩn hóa sang `/v1/submissions/{id}/events` kèm trích dẫn chính xác `FAQ-01`, `FAQ-02`, `FAQ-08`..`FAQ-14` (đặc biệt `FAQ-14` + `FAQ-12`: sinh viên không tự mở lại khiếu nại bị bác, còn TA được quyền Reopen & Accept kèm lý do).
  2. **Kiểm chứng tài khoản chấm điểm trong `ACCESS.md` trước khi bàn giao:** Chạy kiểm thử đăng nhập trực tiếp qua `POST https://leetkob.duckdns.org/api/auth/login` xác nhận cả 6 tài khoản (`admin@leetkob.edu`, `ta1@leetkob.edu`, `ta2@leetkob.edu`, `student1@leetkob.edu`, `student2@leetkob.edu`, `load-ta@leetkob.edu`) đều hoạt động bình thường trên production, đồng thời `git log --all -- ACCESS.md` trả về rỗng `0` commit.
  3. **Kiểm tra trạng thái `SELF_ASSESSMENT_REPORT.md`, tài khoản Grafana `Viewer` & Walkthrough 6 bước:** Phát hiện `SELF_ASSESSMENT_REPORT.md` vẫn giữ nội dung `PA#4` và Follow-up #2 trong post-mortem còn ở `In Progress` dù Run 2 đã xong; đồng thời khi kiểm thử trực tiếp tài khoản `Viewer` Grafana Cloud (`antihcmus@gmail.com`) phát hiện quyền `Viewer` mặc định bị chặn `/explore` và Logs Drilldown (`Access denied`) — đã bổ sung quyền đọc Explore chỉ đọc cho `antihcmus@gmail.com` và kiểm chứng lại đạt **5/5 PASS** (`528` dòng log JSON, `0` lộ key/PII, khớp `submissionId="271"` xuyên `api`/`worker`). Hoàn tất quay video walkthrough 6 bước (`07:20`, Lab `#101`, Student 1 `#273` `10.0`, Student 2 `#274` `6.0 → 8.0`, SSE không reload) và gắn link Google Drive công khai vào `PA5.md` §7.
- **Changed (Quyết định triển khai):**
  - **PR #45 (`0a6e149`):** Truyền build arg `GIT_COMMIT` vào backend & frontend Dockerfiles (`4fe3ac8`, `fa3906e`, `73a3633`), bổ sung `VersionFooter.tsx` hiển thị mã commit trên mọi trang (`db80cd0`, `f4f3cee`, `e3a133b`), thêm bộ seed idempotent 80 tài khoản sinh viên + `Lab 99` (`4149c88`, `14a0df5`, `ea3628e`), hoàn thiện UI Appeal có lý do từ chối và Reopen & Accept (`5513f9a`, `7b83345`), viết script 1 lệnh [`scripts/deploy.sh`](scripts/deploy.sh) (`012bd3c`) và [`scripts/rollback.sh`](scripts/rollback.sh) (`54205b1`).
  - **PR #49 (`55527ac`) & Nhánh `docs/pa5-final-handover`:** Biên soạn và chuẩn hóa [`PA5.md`](PA5.md) (đủ 7 mục kèm mã `FAQ-01..14`, đường dẫn SSE `/events`, link Grafana Cloud Portal/Dashboard/Alerting), chốt Follow-up #2–#3 sang `Done` trong báo cáo post-mortem, viết lại [`SELF_ASSESSMENT_REPORT.md`](SELF_ASSESSMENT_REPORT.md) cho đủ 6 tiêu chí `PA#5` (tổng `100/100`), và bổ sung mục `A35` vào `AI-LOG.md`.
- **Rejected (Đã từ chối):**
  - Từ chối hardcode mã commit tĩnh trong giao diện hoặc trong `/v1/version` — buộc đọc từ biến build/runtime `GIT_COMMIT` / `LEETKOB_VERSION_COMMIT` để phản ánh đúng trạng thái sau mỗi lần deploy hoặc rollback.
  - Từ chối đặt mật khẩu của tài khoản Grafana Cloud `Viewer` hay tài khoản ứng dụng vào `PA5.md` — chỉ giữ đường dẫn URL công khai trong `PA5.md` và cô lập toàn bộ thông tin đăng nhập trong `ACCESS.md` (gitignored, chỉ đi kèm trong gói `.zip`).

---

## A36 — Kiểm toán Sâu Trước Nộp Bài: Gỡ Trần `30s` Histogram `p95`, Lưu Lịch sử 2 Quyết định Appeal, Chống Cộng Đúp Điểm, Chọn Dòng Bằng chứng & Sửa Đếm Trùng Load Test (`fix/pa5-appeals-evidence-and-slo-metrics`)

- **Thành viên thực hiện:** Huỳnh Đức Thịnh (`23120199` — TV2) · **Công cụ AI:** Claude Code (kiểm toán mã nguồn & viết bản vá) + Antigravity (deploy, diễn tập sống 6 bước, chạy tải & chụp Grafana).
- **Observed (5 lỗi thực tế do AI/bản cài đặt ban đầu tạo ra, được phát hiện qua kiểm toán mã nguồn & kiểm chứng sống):**
  1. **`Judge Duration p95` bị kẹt phẳng ở trần `30s` trên Grafana:** Trong ảnh chụp Run 2 (`run2-dashboard-top.png`), dù độ trễ thực tế của đợt tải là `p95 = 484s`, biểu đồ Grafana `Judge Duration p50 / p95 vs SLO (60s)` lại dừng phẳng ở đúng `30s`. Kiểm tra [`LeetKobMetrics.java`](backend/src/main/java/com/leetkob/observability/metrics/LeetKobMetrics.java) phát hiện Micrometer `Timer` mặc định chỉ sinh bucket phân bố tới tối đa `30s`, làm mù hoàn toàn nhánh `histogram_quantile(0.95, ...) > 60` của luật SLO.
  2. **Mốc giờ Timeline trong Post-mortem & Run 2 lệch với Grafana Cloud:** Khi đối chiếu trực tiếp State History trên Grafana Cloud (`alert-history-firing-2026-12-17-and-16.png` và `alert-history-firing-2026-12-22-and-20.png`), phát hiện: (a) máy chạy Docker ở Run 2 (`20/12`) lệch nhanh hơn đồng hồ server/Grafana **~7 phút** (`19:47:47` cục bộ vs `19:40:40` trên server, alert nổ `19:43:20 ICT`); (b) bản nháp post-mortem ban đầu ước lượng giờ alert nổ ngày `16/12` là `22:20:45 ICT` thay vì mốc thật `22:21:20 ICT` (`Pending` `22:20:20`, `Normal` `22:30:20`); và (c) còn một đợt chạy thử trung gian ngày `17/12` (`16:37:20 ICT Firing`) giải thích khoản chênh lệch `$0.0164` giữa `after` Run 1 và `before` Run 2.
  3. **Bộ đếm trùng lặp trong `load/load-test.mjs` luôn trả về `0`:** Phép đếm cũ lấy hiệu `submissionCount` của bài lab trước và sau đợt chạy, nhưng trường này chỉ tính một bài cho mỗi sinh viên, nên không bao giờ tăng khi backend ghi trùng. Vì vậy con số `0` của Run 1 và Run 2 chỉ chứng minh các ID trả về cho client không trùng nhau; Run 3 mới đếm đủ số dòng mới trong lab (`80`).
  4. **Ghi đè lịch sử quyết định Appeal, nguy cơ cộng đúp điểm khi chấp nhận lại & thiếu chọn dòng bằng chứng:** Bảng `appeals` trước đó chỉ lưu 1 cặp cột `decision_reason`/`decided_by` nên khi TA bấm **Reopen & Accept** sau **Reject**, toàn bộ dấu vết quyết định `rejected` ban đầu bị ghi đè mất; ngoài ra điểm bị cộng hoàn 2 lần theo chuỗi **Accept → Reject → Accept** (lần Reject không trừ lại điểm, còn lần Accept sau lại cộng thêm), và TA trong Review Queue chưa bấm chọn từng dòng mã nguồn để xác nhận bằng chứng hiển thị cho sinh viên.
  5. **Quyền `Viewer` mặc định trên Grafana Cloud bị chặn `/explore` & Logs Drilldown:** Kiểm chứng sống bằng tài khoản chấm điểm `antihcmus@gmail.com` phát hiện `/explore` tự chuyển về `/` và Logs Drilldown báo `Access denied`; sau khi bổ sung quyền đọc Explore chỉ đọc và test lại mới đạt **5/5 PASS**.
- **Changed (Quyết định khắc phục & kiểm chứng):**
  - **Commit [`ded357b`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ded357b) (`31 files`):**
    - Thêm mốc SLO `60s` và nâng `maximumExpectedValue` của `leetkob_judge_duration_seconds` lên `20 phút` (`1200s`) trong `LeetKobMetrics.java` + thêm [`JudgeDurationHistogramIntegrationTest.java`](backend/src/test/java/com/leetkob/observability/metrics/JudgeDurationHistogramIntegrationTest.java).
    - Thêm migration [`V5__appeal_history_and_decision_evidence.sql`](backend/src/main/resources/db/migration/V5__appeal_history_and_decision_evidence.sql) (`appeal_decisions` chỉ-thêm + 2 cột `decision_evidence_json`, `decision_note` trên `review_items`), cập nhật `AppealServiceImpl`, `ReviewQueueServiceImpl`, `CppCodeViewer.tsx`, `TaReviewQueuePage.tsx`, `AppealHistory.tsx`, `StudentLabDetailPage.tsx` + [`AppealHistoryAndEvidenceIntegrationTest.java`](backend/src/test/java/com/leetkob/controller/AppealHistoryAndEvidenceIntegrationTest.java).
    - Sửa `load/load-test.mjs` kiểm tra chênh lệch đồng hồ server (`Date` header) và đối chiếu số dòng bài nộp mới thực sự tạo trong lab (`newSubmissionRows`).
  - **Kiểm chứng sống trên Production (`ded357b`):**
    - Diễn tập lại trọn vẹn 6 bước (Lab `#102`, `#277`/`#278`, Appeal `#2`, `0` lỗi console/API): xác nhận bấm chọn dòng `8` trong `CppCodeViewer`, SV2 thấy dòng code + lý do TA, sau Reject → Reopen & Accept điểm tăng đúng 1 lần `6.0 → 8.0` và `DECISION HISTORY` giữ đủ cả 2 quyết định; API từ chối Early Appeal (`HTTP 409`) và Cross-Student Appeal (`HTTP 404`).
    - Chạy Load Test Run 3 (`53e1f7a0`, `2026-12-22 22:58:48 ICT`, lệch đồng hồ `0s`): **`80/80 AC`** trong **`509.36s`**, `0` lỗi, `0` `5xx`, `0` duplicates (`new rows: 80`), chi phí `$0.016450`; `p95` đo được là **`477.10s`** (server) / `481.45s` (client), panel Grafana vẽ tới `≈ 8.7 phút` ở cuối đợt do nội suy bucket trên cửa sổ 5 phút, và Alert nổ lúc `23:01:20 ICT`.
    - Đối chiếu lại tài liệu với giờ server và ảnh Grafana State History. Bản sửa do AI viết vẫn còn sai ở lần rà soát sau: lấy giờ khởi động script (`15:18:45Z`) làm giờ phát tải thay vì `15:18:58Z`, nên thời gian phát hiện bị ghi là `~155s` thay vì `~142s`; ghi trần histogram là `900s` thay vì `1200s`; và ghi cảnh báo sớm phát hiện trong `~30s` dù chưa có lần Firing nào. Cả ba đã được sửa.
    - Bổ sung hợp đồng còn thiếu [`docs/contract/appeals.md`](docs/contract/appeals.md) cho 3 endpoint phúc khảo, viết từ code và đối chiếu phản hồi `401`/`403`/`404`/`409` thật trên production.
- **Rejected (Đã từ chối):**
  - Từ chối giữ nguyên ảnh chụp Run 2 có `p95` kẹt phẳng ở `30s` hoặc che giấu đợt chạy ngày `17/12` và độ lệch đồng hồ `~7 phút` — ghi nhận minh bạch toàn bộ lịch sử chạy tải & lỗi AI đã sửa vào `load/RESULT.md` và `AI-LOG.md`.
  - Từ chối mở PR ngay trước khi diễn tập trên production và chạy Load Test Run 3 để tránh chạy lại `eval-gate` nhiều lần làm cạn hạn mức ngày của Groq Free Tier.
