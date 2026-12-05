# Plan V_12.10: Server tracking - đặt tên, trạng thái round, đẩy bản gốc từ quá khứ (ĐÃ GỘP vào docs/V13_9_PLAN.md mục 9-12)

Ba phần:

- **A.** Đặt tên item trên server ngay từ JCrawl: chọn tên là đẩy lên luôn; sửa tên mọi kiểu; lấy tên từ nhánh trên cây; nhiều chuẩn tên (chuẩn JCrawl hoặc chuẩn bạn tự đặt).
- **B.** Trạng thái round (Todo / Doing / Reviewed...) hiện trong JCrawl.
- **C.** Đẩy **đúng request + response đã xảy ra** (vd bản 200 trong Burp history) sang Logger++ rồi lên server, **không gửi lại** tới web.

Phiên bản: tính năng mới trên kiến trúc 12 -> **V_12.10**. Khi làm giao diện mới V_13 thì các phần này chuyển vào **Dự án > Server round** và **Hộp việc**.

---

## 0. Quy tắc bắt buộc (áp cho plan này và mọi plan sau)

| # | Quy tắc |
|---|---|
| 1 | **JCrawl không thêm bất cứ thứ gì vào request** gửi tới web đang test (không header, không tham số, không sửa body). Cấm 100%. |
| 2 | Đẩy bản gốc **không bao giờ gửi lại** request tới web. |
| 3 | Với server tracking chỉ dùng **`GET`** (đọc) và **`PATCH` chỉ trường `name`**. **Không bao giờ `PUT` hay `DELETE`**, dù server cho phép. |
| 4 | Token tracking không ghi ra file / log / Excel / Google Sheet; gọi server **không qua Burp** (Logger++ không ghi token). |
| 5 | Chỉ làm trên **đúng round đang cấu hình**. |

Hệ quả của quy tắc 1: **"Bảo vệ round" hiện tại vi phạm** (nó thêm header `X-JCrawl-Skip`). Plan này **tắt nó mặc định**,
không gắn header nữa. Cách chống trùng mới, không chạm vào request, sẽ có plan riêng để bạn duyệt.

---

## 1. Những gì đã biết về server (từ ảnh DevTools của bạn)

| Lệnh | Việc | Ghi chú |
|---|---|---|
| `GET /api/tracking/round/{round}/path/` | Đọc danh sách item của round | JCrawl đang dùng (V_11.7) |
| `PATCH /api/tracking/round/{round}/path/{id}/` body `{"name": "..."}` | **Đổi tên 1 item** | Body chỉ có `name`; server trả 200. `Allow` có cả PUT, DELETE: JCrawl không dùng |
| `GET /api/tracking/round/{round}/status/` | Đếm item theo trạng thái | Chỉ đọc (`Allow: GET, HEAD, OPTIONS`): `NotFound, NotTarget, Todo, Doing, Done, Pending, Recheck, Reviewed` |

- Item = 1 path (gom mọi lần gọi), có `id`, NAME, NOTE, OWNER, USER, số REQS, trạng thái. Từng lần gọi (do Logger++ đẩy) nằm bên trong item.
- Trình duyệt vào tracking **qua proxy công ty `10.16.32.14:8080`**: đây là nguyên nhân lỗi chứng chỉ PKIX trong tab Server.

### Việc cần làm trước (không cần code)
1. JCrawl > Server > Cài đặt server...: ô proxy = `10.16.32.14:8080`, bấm **Lấy round ngay**.
2. Còn báo PKIX: thêm `-Djavax.net.ssl.trustStoreType=Windows-ROOT` vào file `.vmoptions` của Burp, khởi động lại.

---

## A. Đặt tên item trên server

### A1. Ba chỗ đặt tên

| Chỗ | Thao tác |
|---|---|
| **Cây** (chuột phải nhánh hoặc API) | **"Đặt tên trên server..."**: mở hộp đặt tên cho các item thuộc nhánh / API đó |
| **Tab Server > bảng item** | **Nhấp đúp ô Tên** -> sửa -> Enter là **đẩy lên luôn**. Chọn nhiều dòng -> **"Đặt tên theo nhánh JCrawl"** |
| **Hộp đặt tên** (dùng chung) | Chọn nguồn tên + chuẩn tên -> xem trước -> **Lưu** (đẩy ngay) |

### A2. Hộp "Đặt tên trên server"

```
┌ Đặt tên trên server · Round 4903 ──────────────────────────────────────────┐
│ Item: GET /api/epu-service/epu/knowledge-base/.../editable-folders           │
│ Tên trên server bây giờ:  (trống)                                             │
│                                                                               │
│ Lấy tên từ:  (•) Nhánh JCrawl   ( ) Giữ tên hiện tại   ( ) Tự gõ             │
│ Chuẩn tên:   [ Chuẩn JCrawl                               ▾ ]  [Quản lý...]  │
│                                                                               │
│ Tên sẽ đẩy:  Home Page > Knowledge Base > Fsoft Overview > Click vào "..."   │
│              [ sửa được trực tiếp ở đây ]                                     │
│                                                                               │
│                                   [ Hủy ]  [ Lưu lên server ]                 │
└───────────────────────────────────────────────────────────────────────────────┘
```

- **Lưu lên server** = gửi `PATCH {"name": ...}` ngay, đọc lại item để chắc tên đã đổi, báo "Đã đổi tên".
- Lỗi (401, 403, mất mạng) thì báo rõ lý do, không đổi gì trong JCrawl.

### A3. Chuẩn tên (nhiều kiểu, bạn chọn hoặc tự đặt)

Chuẩn tên = cách biến **đường dẫn nhánh** thành **tên trên server**. Có sẵn:

| Chuẩn | Ví dụ kết quả |
|---|---|
| **Chuẩn JCrawl** | `Toppage > menu > button "Search"` |
| **Giống server** (đổi gốc + giữ nguyên dấu) | `Home Page > Knowledge Base >Fsoft Overview > ...` |
| **Chỉ cấp cuối** | `button "Search"` |
| **N cấp cuối** | `menu > button "Search"` (N chọn được) |

Tự tạo chuẩn mới bằng các ô:
- **Dấu nối giữa các cấp**: ` > ` · `>` · ` / ` · ` - ` · tự gõ.
- **Đổi tên gốc**: `Toppage` -> `Home Page` (hoặc bỏ gốc).
- **Đổi chữ**: danh sách thay thế, vd `button` -> `Click button`, `menu` -> `Click vào menu`.
- **Thêm trước / sau**: vd trước `[A] `, sau ` (staff)`; có biến `{method}`, `{stt}` (STT Excel), `{account}` (tài khoản web).
- **Độ dài tối đa**: rút gọn ở giữa nếu quá dài.

Chuẩn tên lưu theo **dự án** (cả nhóm dùng chung khi bật làm chung). Đặt 1 chuẩn làm **mặc định**.

### A4. Đổi tên hàng loạt
1. Tab Server, chọn nhiều item (hoặc lọc **Chưa đặt tên**, **Do tôi đẩy**, **Theo nhánh**).
2. Bấm **"Đặt tên theo nhánh JCrawl"** -> bảng xem trước: Item · Tên hiện tại · **Tên mới** (sửa được từng ô) · Tích chọn.
3. Mặc định tích sẵn: **item trống tên** và **item do bạn đẩy**. Item **của người khác đã có tên**: không tích sẵn, có cảnh báo.
4. **Lưu lên server**: gửi lần lượt từng item (có nghỉ ngắn), thanh tiến độ; xong hiện "Đổi được 37 / 38, lỗi 1 (403)".
5. Item không ghép được với nhánh nào thì để trống, ghi lý do.

### A5. An toàn khi đổi tên
- **Kiểm tra trước khi ghi**: đọc lại item ngay trước `PATCH`. Nếu tên vừa bị người khác đổi khác lúc bạn xem, hỏi lại, không ghi đè.
- **Hoàn tác**: mỗi lần đổi lưu tên cũ (trong dự án); nút **Hoàn tác** đẩy lại tên cũ (lại là `PATCH name`).
- **Nhật ký**: ghi "ai, lúc nào, item nào, tên cũ -> tên mới" vào Nhật ký JCrawl và nhật ký nhóm.
- Chỉ `PATCH` trường `name`. NOTE / OWNER / trạng thái **không đụng tới** trong plan này. Muốn sửa các trường đó, bạn chụp request của web khi sửa như lần trước rồi thêm sau.

---

## B. Trạng thái round

- Đọc `GET .../status/` mỗi lần lấy round, và sau mỗi lần đổi tên.
- Hiện ở:
  - **tab Server**, đầu bảng: `Todo 718 · Doing 98 · Reviewed 274 · Done 0 · Pending 0 · Recheck 0 · NotFound 0 · NotTarget 0`, bấm 1 ô để lọc bảng theo trạng thái đó (nếu dữ liệu item có trạng thái);
  - **chip trên đầu trang**: `Round 4903 · 274/1090 Reviewed`;
  - **Excel round**: thêm dòng trạng thái vào sheet Tổng quan.
- Chỉ đọc, không đổi trạng thái nào.

---

## C. Đẩy bản gốc từ quá khứ (Burp history -> Logger++ -> server)

### C1. Nghiên cứu Logger++ của bạn (bản có nút "Re Push", đọc trực tiếp trong file jar)

| Nút trong Logger++ (Options) | Làm gì | Có đẩy lên server không |
|---|---|---|
| **Import Burp Proxy History** | Nhập **toàn bộ** Proxy history | Hỏi có gửi lên auto-exporter không; **Yes** thì đẩy những dòng **khớp Log Filter của Elastic** |
| **Import Json** | Nhập các dòng trong 1 file JSON (định dạng Logger++) | **Không đẩy ngay**, nhưng **giữ cờ "Exported"** ghi trong file |
| **Re Push** (khung Elastic Exporter) | Đẩy **mọi dòng chưa xuất** (cột Exported chưa tích) | Có. Trong code không thấy đi qua Log Filter |
| Cột **Exported** trong bảng | Dòng đã được đẩy hay chưa | |

=> Ghép **Import Json** (file chỉ chứa đúng dòng bạn chọn, đánh dấu *chưa xuất*) với **Re Push** là đẩy được **đúng bản gốc đó**,
với **thời gian gốc**, không nhập cả lịch sử, không gửi gì tới web.

### C2. Cách làm ngay hôm nay (không cần code)
Import Burp Proxy History + tạm đổi Log Filter của Elastic chỉ khớp đúng request (đã hướng dẫn: method + path + `Response.Status == 200`),
bấm Yes, rồi **trả Log Filter về như cũ**. Nhược: nhập cả history vào bảng Logger++; Filter viết sai thì đẩy nhầm hoặc không đẩy.

### C3. Tính năng JCrawl đề xuất: "Đưa bản gốc sang Logger++"

**Chọn ở đâu:**
- **Burp > Proxy > HTTP history** (hoặc Logger, Target, Repeater): chọn 1 hay nhiều dòng -> chuột phải -> **JCrawl: Đưa bản gốc sang Logger++**.
- **Cây JCrawl**: chuột phải API -> **Đưa bản gốc sang Logger++** (dùng bản request + response lúc bắt, ưu tiên **bản 200 đầu tiên**).

**JCrawl làm:**
1. Kiểm tra từng dòng: có response chưa, status bao nhiêu. Không phải 2xx thì **cảnh báo** (vẫn cho chọn).
2. Đối chiếu round: API đã có trên server chưa (nếu đã có, hỏi có muốn thêm lần gọi này không).
3. Ghi **1 file JSON đúng định dạng Logger++**: request + response gốc, thời gian gốc, tool `PROXY`, **Exported = chưa**.
4. Hiện hướng dẫn 3 bước + nút **Mở thư mục / Chép đường dẫn**:
   **Logger++ > Options > Import Json** (chọn file) -> kiểm tra cột Exported chỉ có các dòng vừa nhập là chưa tích -> **Re Push**.
5. Sau đó tự **lấy lại round**, báo: "API ... đã có trên server với status 200".

**Bảo đảm:** không gửi gì tới web, không thêm gì vào request, file chỉ chứa đúng dòng bạn chọn
(file có token / cookie của request gốc: JCrawl lưu trong thư mục dự án, nhắc xoá sau khi nhập).

### C4. Phải kiểm chứng trước khi làm
1. Trong Logger++ bấm **Export Json** 1 dòng bất kỳ, gửi mình file (che token): JCrawl ghi **đúng y định dạng** đó.
2. Thử với **1 request GET vô hại**: Import Json -> Re Push -> xem trên server có lên, thời gian có đúng thời gian gốc không.
3. Xác nhận **Re Push có bỏ qua Log Filter không**, và trước khi Re Push có dòng nào khác đang "chưa xuất" không (nếu có, chúng cũng bị đẩy).

### C5. Phương án dự phòng và loại bỏ

| Phương án | Kết luận |
|---|---|
| JCrawl **đẩy thẳng Elastic** theo định dạng Logger++ (cần user/pass Elastic như trong Logger++) | **Dự phòng**, chỉ làm nếu C3 không chạy được |
| **"Phát lại giả"** qua Burp (gửi rồi chặn lại, trả response gốc) | **Loại**: lỗi một bước là request lọt ra web lần nữa |
| Gửi lại / Repeater | **Loại**: ra 400, server nhận bản lỗi |

---

## D. Thứ tự làm, kiểm thử

| Bước | Nội dung |
|---|---|
| 1 | Tắt "Bảo vệ round" mặc định (quy tắc 1), thông báo trong Cài đặt |
| 2 | Client server: `PATCH name`, `GET status`; chặn cứng mọi method khác ngoài GET / PATCH |
| 3 | Chuẩn tên (mẫu có sẵn + tự tạo), hộp đặt tên, sửa trực tiếp trong bảng, đổi hàng loạt, hoàn tác, nhật ký |
| 4 | Trạng thái round (tab Server, chip, Excel) |
| 5 | Đưa bản gốc sang Logger++ (sau khi có file mẫu ở C4) |
| 6 | Test, tài liệu, phát hành V_12.10 |

Test: server giả (không dùng round thật); kiểm tra **không có lệnh nào ngoài GET và PATCH name**, không có header nào thêm vào request
gửi web, chuẩn tên ra đúng chuỗi, hoàn tác đẩy đúng tên cũ, file JSON đọc lại được.

---

## E. Cần bạn trả lời

1. Đổi tên **item của người khác** (OWNER / USER không phải bạn): cho phép (có cảnh báo) hay **chặn hẳn**?
2. Ngoài NAME, có muốn sửa **NOTE / OWNER** từ JCrawl không? Nếu có, chụp request của web khi sửa 2 ô đó (che token).
3. Gửi file mẫu **Logger++ > Export Json** (1 dòng, che token) để làm phần C.
4. Chuẩn tên mặc định: **Chuẩn JCrawl** hay **Giống server** (`Home Page > ...`)?
5. Làm V_12.10 ngay (trước giao diện mới V_13), hay gộp vào V_13?
