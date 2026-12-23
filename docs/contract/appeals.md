# Hợp đồng Giao tiếp API LeeTKOB — Phúc khảo Điểm (`Appeals`)

> **Trạng thái:** Hợp đồng chính thức Cột mốc `PA#5` (Ngày hiệu lực: 23/12/2026), mô tả hành vi đang chạy từ commit [`ded357b`](https://github.com/HuynhDucThinh/LeeTKOB-AWAD/commit/ded357b)
> **Nhóm tác giả:** Trà Văn Sỹ (`23120197`) · Huỳnh Đức Thịnh (`23120199`) · Lê Trung Thành Đạt (`23120228`)
> **Nguồn tham chiếu nghiệp vụ:** Đề bài dự án lớp và [FAQ chính thức của nhóm Product Owners (`FAQ-01`, `FAQ-09`, `FAQ-11`..`FAQ-14`)](https://github.com/tkob-team/LeeTKOB-FAQ/blob/main/FAQ.md).
> **Kiểm thử tương ứng:** [`ReviewQueueAndAppealsIntegrationTest.java`](../../backend/src/test/java/com/leetkob/controller/ReviewQueueAndAppealsIntegrationTest.java) và [`AppealHistoryAndEvidenceIntegrationTest.java`](../../backend/src/test/java/com/leetkob/controller/AppealHistoryAndEvidenceIntegrationTest.java).
> **Hợp đồng liên quan:** [`publish-lab.md`](publish-lab.md) (công bố điểm, điều kiện để được phúc khảo).

---

## 1. Quy ước chung (Conventions)

| Endpoint | Vai trò được gọi | Mục đích |
| :--- | :--- | :--- |
| `POST /v1/submissions/{submissionId}/appeals` | `student` (chủ bài nộp) | Gửi phúc khảo cho một khoản trừ điểm đã công bố |
| `PUT /v1/appeals/{appealId}/decision` | `ta` (phụ trách lớp của bài lab) | Chấp nhận hoặc bác phúc khảo |
| `GET /v1/labs/{labId}/appeals` | `ta` (phụ trách lớp) hoặc `student` (thành viên lớp) | Xem danh sách phúc khảo kèm toàn bộ lịch sử quyết định |

- **Định dạng:** JSON UTF-8, `Content-Type: application/json`. Mọi mốc thời gian là UTC ISO-8601 theo đồng hồ máy chủ. Mọi điểm số là số nguyên phần mười (`tenths`): `80` nghĩa là `8.0/10`.
- **Xác thực:** `Authorization: Bearer <accessToken>`, lấy token qua `POST /api/auth/login` (`data.accessToken`).
- **Không làm lộ dữ liệu của người khác (`FAQ-01`):** sinh viên gọi vào bài nộp của người khác, hoặc trợ giảng gọi vào lớp mình không phụ trách, nhận `404 not-found` giống như khi tài nguyên không tồn tại (chỉ khác trường `instance`, là đường dẫn của chính request).
- **Danh tính do máy chủ xác định:** người gửi, người quyết định và thời điểm lấy từ token và đồng hồ máy chủ. Client không thể truyền các giá trị này trong body.

---

## 2. Danh mục Lỗi chuẩn RFC 9457 (Errors)

Mọi phản hồi lỗi dưới đây có `Content-Type: application/problem+json`, `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, và 5 trường `type`, `title`, `status`, `detail`, `instance`. `type` có tiền tố `https://leetkob.example/problems/`. Trường `errors` (mảng `{pointer, detail}`) chỉ có ở lỗi `validation`.

| Slug (`type`) | HTTP | `title` | Endpoint | Điều kiện kích hoạt |
| :--- | :-: | :--- | :--- | :--- |
| `invalid-json` | `400` | `Malformed JSON` | `POST`, `PUT` | Body rỗng, là `null`, sai cú pháp JSON hoặc sai kiểu dữ liệu. |
| `validation` | `400` | `Invalid request` | `POST` | `/constraintId` hoặc `/reason` trống; hoặc `/constraintId` không phải khoản trừ đang áp dụng cho bài nộp này. |
| `validation` | `400` | `Invalid request` | `PUT` | `/status` khác `accepted`/`rejected`; hoặc `/decisionReason` trống. |
| `authentication-required` | `401` | `Authentication required` | Tất cả | Thiếu token hoặc token không hợp lệ. Kèm `WWW-Authenticate: Bearer realm="leetkob"`. |
| `forbidden` | `403` | `Forbidden` | Tất cả | Đã đăng nhập nhưng sai vai trò (ví dụ sinh viên gọi `PUT .../decision`). |
| `not-found` | `404` | `Not found` | Tất cả | Tài nguyên không tồn tại; **bài nộp của sinh viên khác**; lớp không thuộc quyền của người gọi; hoặc ID trên đường dẫn không phải số nguyên. |
| `appeal-before-publish` | `409` | `Appeal unavailable` | `POST` | Bài lab **chưa được công bố điểm**. |
| `appeal-already-exists` | `409` | `Appeal already exists` | `POST` | Khoản trừ này đã được phúc khảo, kể cả khi phúc khảo đó đã bị bác (`FAQ-14`). |
| `appeal-window-closed` | `409` | `Appeal window closed` | `POST` | Đã quá **7 ngày** kể từ lúc công bố điểm (`FAQ-13`). |
| `conflict` | `409` | `Conflict` | `PUT` | Không tìm thấy điểm đã công bố hoặc mục duyệt tương ứng với phúc khảo. |
| `internal` | `500` | `Internal error` | Tất cả | Lỗi nội bộ; giao dịch được rollback. |

**Lỗi liên quan ở hàng đợi duyệt:** sau khi công bố, `PUT /v1/labs/{labId}/review-queue/{submissionId}/{constraintId}` trả `409 lab-already-published`. Từ lúc đó điểm chỉ thay đổi được qua phúc khảo.

**Ví dụ phúc khảo sớm (`409`):**

```http
HTTP/1.1 409 Conflict
Content-Type: application/problem+json
Cache-Control: no-store
X-Content-Type-Options: nosniff

{
  "type": "https://leetkob.example/problems/appeal-before-publish",
  "title": "Appeal unavailable",
  "status": 409,
  "detail": "Appeals are available only after lab marks have been published.",
  "instance": "/v1/submissions/4/appeals"
}
```

**Ví dụ phúc khảo bài của sinh viên khác (`404`):**

```json
{
  "type": "https://leetkob.example/problems/not-found",
  "title": "Not found",
  "status": 404,
  "detail": "The requested resource was not found.",
  "instance": "/v1/submissions/278/appeals"
}
```

Mọi phản hồi `4xx` đều không tạo phúc khảo, không ghi thêm lịch sử và không đổi điểm.

---

## 3. Tài nguyên & Mô hình Lưu trữ (Resources)

### Phúc khảo (`Appeal`)

```json
{
  "id": 2,
  "labId": 102,
  "submissionId": 278,
  "studentId": "<uuid>",
  "constraintId": "C1",
  "constraintDescription": "Do not use `goto`",
  "deductionTenths": 20,
  "reason": "Lý do của sinh viên",
  "status": "accepted",
  "decisionReason": "Lý do của quyết định gần nhất",
  "decidedBy": "ta1@leetkob.edu",
  "decidedAt": "2026-12-22T15:55:00Z",
  "createdAt": "2026-12-22T15:52:00Z",
  "history": [
    {
      "status": "rejected",
      "reason": "Lý do bác",
      "decidedBy": "ta1@leetkob.edu",
      "decidedAt": "2026-12-22T15:53:00Z",
      "scoreBeforeTenths": 60,
      "scoreAfterTenths": 60
    },
    {
      "status": "accepted",
      "reason": "Lý do chấp nhận lại",
      "decidedBy": "ta1@leetkob.edu",
      "decidedAt": "2026-12-22T15:55:00Z",
      "scoreBeforeTenths": 60,
      "scoreAfterTenths": 80
    }
  ]
}
```

*(Giá trị trong ví dụ chỉ để minh hoạ cấu trúc.)*

| Trường | Quy tắc |
| :--- | :--- |
| `status` | `pending` → `accepted` hoặc `rejected`. Luôn bằng trạng thái của quyết định gần nhất. |
| `decisionReason`, `decidedBy`, `decidedAt` | Thuộc quyết định gần nhất; `null` khi còn `pending`. |
| `deductionTenths` | Mức trừ của ràng buộc bị phúc khảo. |
| `history` | Mọi quyết định theo thứ tự thời gian, `[]` khi còn `pending`. Lưu ở bảng `appeal_decisions`; ứng dụng chỉ thêm, không sửa hay xoá. |
| `scoreBeforeTenths`, `scoreAfterTenths` | Điểm công bố ngay trước và sau quyết định. Có thể là `null` với quyết định được tạo trước khi có migration `V5`. |

---

## 4. Hành vi Endpoint (Endpoint Behavior)

### 4.1. `POST /v1/submissions/{submissionId}/appeals`

```http
POST /v1/submissions/278/appeals HTTP/1.1
Authorization: Bearer <accessToken>
Content-Type: application/json

{ "constraintId": "C1", "reason": "Lý do của sinh viên" }
```

Thành công: `201 Created` với đối tượng `Appeal` ở trạng thái `pending`. Sau khi đường dẫn và JSON đọc được, máy chủ kiểm tra theo thứ tự:

1. Đăng nhập (`401`), rồi vai trò `student` (`403`).
2. Bài nộp tồn tại và thuộc về người gọi (`404 not-found`).
3. Bài lab đã công bố điểm (`409 appeal-before-publish`).
4. `constraintId` và `reason` không trống (`400 validation`, liệt kê mọi trường sai).
5. Khoản trừ chưa từng được phúc khảo (`409 appeal-already-exists`).
6. Còn trong 7 ngày kể từ lúc công bố (`409 appeal-window-closed`).
7. `constraintId` là khoản trừ thật của bài nộp (`400 validation` tại `/constraintId`).

Kiểm tra quyền sở hữu đứng trước kiểm tra công bố, nên sinh viên không dò được trạng thái bài nộp của người khác.

### 4.2. `PUT /v1/appeals/{appealId}/decision`

```http
PUT /v1/appeals/2/decision HTTP/1.1
Authorization: Bearer <accessToken>
Content-Type: application/json

{ "status": "accepted", "decisionReason": "Lý do của trợ giảng" }
```

Thành công: `200 OK` với đối tượng `Appeal` đã cập nhật.

- **Lý do là bắt buộc** với cả `accepted` lẫn `rejected`.
- **`accepted`** gỡ khoản trừ. **`rejected`** giữ nguyên khoản trừ, hoặc khôi phục khoản trừ nếu trước đó đã `accepted`.
- **Điểm được tính lại, không cộng dồn (`FAQ-11`):** `max(0, điểm chức năng − tổng các khoản trừ còn lại)`. Vì vậy đổi quyết định nhiều lần không thể cộng điểm hai lần.
- **Trợ giảng được đổi quyết định (`FAQ-12`):** có thể chấp nhận một phúc khảo đã bác. Mỗi lần đổi thêm một mục vào `history`; mục cũ được giữ nguyên.
- **Gửi lặp:** gửi lại đúng `status` và `decisionReason` hiện tại trả `200` mà không thêm lịch sử hay đổi điểm.
- **Nguyên tử:** điểm, trạng thái phúc khảo, mục duyệt và lịch sử được ghi trong cùng một giao dịch.

### 4.3. `GET /v1/labs/{labId}/appeals`

Thành công: `200 OK` với mảng `Appeal`, mới nhất trước (`[]` nếu chưa có). Trợ giảng thấy mọi phúc khảo của bài lab thuộc lớp mình; sinh viên chỉ thấy phúc khảo của chính mình. Endpoint này không phân trang.
