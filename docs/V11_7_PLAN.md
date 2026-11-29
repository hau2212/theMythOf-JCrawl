# Plan V_11.7: Đối chiếu với Server tracking (Round): CHƯA LÀM, chờ duyệt

> Thêm tính năng nên tăng MINOR: **V_11.7**.
> Mục tiêu: **server tracking là nguồn sự thật**. JCrawl đọc dữ liệu của round trên server rồi so với dữ liệu trong JCrawl để biết:
> (1) server có những gì mà mình chưa có, (2) mình có những gì mà chưa lên server, (3) chỗ nào hai bên lệch nhau.

---

## 0. Luồng dữ liệu hiện tại (đã xác nhận)

```
Trình duyệt ──Proxy──> Burp ──> server web (uat-...frt.vn)
                         │
JCrawl "Gửi lên Server" ─┤ (từ V_11.6: JCrawl tự gửi qua Burp, tool = Extensions)
                         ▼
                     Logger++  ──upload──>  tracking.night-wolf.io  (lưu theo round, user = người upload)
                                                     │
            GET /api/tracking/round/<ROUND>/path/  <─┘   (Authorization: Token <TOKEN>)
                                                     ▼
                                        JCrawl V_11.7 đọc về và đối chiếu
```

- Đúng như bạn hiểu: bấm "Gửi lên Server" thì request đi qua Burp, Logger++ ghi lại, Logger++ đẩy lên server tracking. API round đọc lại đúng dữ liệu đó.
- **Điều kiện bắt buộc:** trong Logger++ phải bật ghi tool **Extensions**, và bộ lọc upload của Logger++ không được chỉ giữ tool Proxy. Nếu không, các request do JCrawl gửi sẽ không bao giờ lên server. V_11.7 sẽ tự phát hiện trường hợp này (mục 5.2).

---

## 1. Phân tích dữ liệu round mẫu (round 4902, 120 API)

| Trường | Ý nghĩa (suy ra từ dữ liệu) | Dùng trong JCrawl |
|---|---|---|
| `id` | Mã API trên server (24 hex) | Khóa liên kết server ↔ API JCrawl |
| `round` | Round, dạng **chuỗi** `"4902"` | **Chặn lấy nhầm round**: mọi dòng phải đúng round đã cấu hình |
| `method`, `url` | URL đầy đủ, có query | Ghép với API JCrawl |
| `hash` | Khóa gộp của server. **62/120** khớp `md5(METHOD + host + path)` (không scheme, không query). Phần còn lại (có query hoặc ID) dùng công thức khác, chưa rõ | Chỉ lưu để đối chiếu; **không** dựa vào hash để ghép |
| `status_code` | Mã trả về (chuỗi): 200 ×108, 201 ×8, 400 ×2, 403 ×2 | So với status JCrawl thấy |
| `es_requests`, `es_requests_len` | Các lần Logger++ đẩy request này lên (1–3 lần). 2 dòng có `len` lớn hơn số phần tử | Số lần đã lên server; so với số lần JCrawl gửi |
| `request_log_id` | Lần đẩy đầu tiên | Hiển thị |
| `time` | Giờ lên server lần đầu (giờ VN, không có múi giờ) | Dòng thời gian, so với giờ JCrawl bắt |
| `round_order`, `round_order_fraction` | Thứ tự trong round (1, 2, 3…) | Sắp xếp theo đúng thứ tự server |
| `user` | **Người upload** (tài khoản server: `haunt60` 65 API, `khangvtm2` 55 API). Không phải tài khoản web | Ghép với người làm (hau, an…) |
| `name` | **Vị trí / nhánh** do người test gõ trên server (`Home -> Nhập hàng -> …`, `Section "Vắc xin" > tab 2 > …`). 31 dòng còn trống | So với nhánh trên Cây JCrawl |
| `status` | `Todo` (có thể còn Crawling / Checked / Reviewed theo các trường `crawl_started_by`, `checked_by`, `reviewed_by`) | Hiện tiến độ |
| `vulnerable` | `true` ở 2 API (do **System** đặt, tức máy quét) | So với lỗi đã đánh dấu trong JCrawl |
| `history` | Ai sửa gì, lúc nào (đổi `name`, thêm `es_requests`, System đặt `vulnerable`) | Xem lịch sử 1 API |
| `updated_at`, `updated_by` | Lần sửa cuối (ISO, +07:00) | Phát hiện thay đổi mới |
| `target` `○`, `created_type` `RAW`, `flow_id` toàn 0, `functions` `[]`, `note`, `owner` | Hiện chưa dùng / giá trị mặc định | Lưu lại, hiện ở phần chi tiết |

Các điểm quan trọng rút ra:
- **4 host** trong cùng 1 round (`uat-vac-gw`, `uat-lab-gw`, `frt-uat-chatapi.fpt.ai`, `uat-paymenthub`). Server tách theo host, giống JCrawl V_11.6.
- **Server không gộp ID trong path**: 23 URL có ID (`/user-info/00192`, `/vaccination-form/<uuid>/…`). ID khác nhau sẽ thành **nhiều dòng server** trong khi JCrawl gộp thành 1 API. Vì vậy phải ghép kiểu **nhiều dòng server ↔ 1 API JCrawl**.
- Query: 38/120 dòng có query; cùng path nhưng query khác vẫn có thể thành 2 dòng server (`es-history` ×2).
- Server **không biết tài khoản web** (system/staff), chỉ biết người upload. Tài khoản web chỉ có ở JCrawl.

---

## 2. Cấu hình (Cài đặt > Server tracking)

| Ô | Mặc định / quy tắc |
|---|---|
| Địa chỉ server | `https://tracking.night-wolf.io` (chỉ HTTPS) |
| Đường dẫn round | `/api/tracking/round/{round}/path/` (sửa được nếu server đổi) |
| Kiểu header | `Authorization: Token {token}` (sửa được: Bearer, header khác) |
| **Token** | Ô mật khẩu, hiện `Token ab12…ef90`. Xem mục 3 |
| **Round ID** | Chỉ nhận số. Gắn **theo dự án** (cả nhóm cùng round), mỗi workspace có thể ghi đè |
| Tên server của tôi | Ví dụ `haunt60`, ghép với tên người làm `hau`. PIC có bảng ghép cho cả nhóm |
| Tự làm mới | Tắt / 1 / 2 / 5 / 10 phút (mặc định tắt; bật thì nên 2 phút) |
| Nút | **Kiểm tra kết nối**, **Lấy round ngay**, **Mở bảng đối chiếu** |

Trên thanh trên cùng có chip **`Round 4902 · 118/120`** (bấm để mở bảng đối chiếu). Chip đỏ khi token sai hoặc round không khớp.

---

## 3. An toàn token

1. Token **chỉ lưu trên máy này** (preferences của Burp/JCrawl). **Không bao giờ** ghi vào workspace, `du-an.json`, Google Sheet, OneDrive, HAR, file xuất Excel hay Nhật ký (log luôn che thành `Token ab12…`).
2. Lời gọi tới server tracking **không đi qua Burp** (gửi thẳng bằng HttpClient), để **Logger++ không ghi lại token và tự đẩy chính token đó lên server**.
3. Chỉ gửi token tới **đúng host đã cấu hình**. Không đi theo chuyển hướng (redirect) sang host khác; bị chuyển hướng thì dừng và báo.
4. Tùy chọn "Chỉ giữ token trong phiên này" (tắt Burp là mất).
5. Round ID và dữ liệu round (không có token) được phép đồng bộ cho nhóm.

---

## 4. Chống lấy nhầm round (bạn nhấn mạnh phần này)

| Lớp bảo vệ | Cách làm |
|---|---|
| Nhập | Ô Round chỉ nhận số; hiện 5 round dùng gần đây để chọn, tránh gõ sai |
| Xác nhận lần đầu | Lần đầu lấy một round mới, JCrawl hiện **tóm tắt** rồi hỏi "Đúng round chưa?": `Round 4902 · 120 API · người upload: haunt60, khangvtm2 · host: uat-vac-gw.frt.vn, uat-lab-gw.frt.vn… · từ 25/11 14:46 đến 27/11 17:22` |
| Kiểm từng dòng | Dòng nào có `round` ≠ round đã cấu hình thì **loại bỏ và báo lỗi**, không trộn vào |
| Kiểm host | Nếu host của round **không trùng host nào** JCrawl đã bắt thì cảnh báo: "Round này có vẻ là dự án khác" |
| Kiểm người | Nếu tên server của bạn không có trong round **và** round đã có hơn 20 API thì cảnh báo nhẹ ("bạn chưa đẩy gì lên round này?") |
| Gắn chặt | Round gắn vào dự án hoặc workspace. Đổi round thì phải xác nhận; dữ liệu round cũ lưu riêng, không trộn |
| Hiển thị | Số round luôn hiện trên chip, tiêu đề bảng và file xuất |

---

## 5. Đối chiếu: server có gì mà mình chưa có, và ngược lại

### 5.1 Ghép dòng server với API JCrawl (theo thứ tự ưu tiên)

1. Cùng **method + URL đầy đủ** với một request JCrawl đã bắt hoặc đã gửi.
2. Cùng **method + host + path** (bỏ query).
3. Cùng **khóa "cùng 1 API" của JCrawl** (dòng Excel chuẩn trên cùng host, mẫu Cùng 1 API, ID tự nhận). Đây là chỗ nhiều dòng server dồn về 1 API JCrawl.
4. Không ghép được thì xếp vào nhóm "Chỉ có trên server".

Mỗi kết quả ghép ghi rõ **ghép bằng cách nào** (khớp URL / path / mẫu) để bạn kiểm lại được.

### 5.2 Bảng đối chiếu (Excel > Danh sách API > **Server · Round 4902**)

| Nhóm | Ý nghĩa | Việc làm được |
|---|---|---|
| **Chỉ có trên server** | Người khác (hoặc chính bạn ở máy / công cụ khác) đã đẩy lên, JCrawl không có | Thêm thành dòng **"Cần crawl"** vào Cây, đúng nhánh theo `name` của server (dòng mờ như API còn thiếu); chép URL; lọc theo người upload |
| **Chỉ có ở JCrawl, chưa lên server** | JCrawl đã bắt hoặc đã gửi, server không có. Thường là Logger++ không ghi hoặc không upload | **Gửi lên Server lại** (qua Burp) rồi tự kiểm lại sau 30 giây; nút **Kiểm tra Logger++** |
| **Lệch** | Có cả hai nhưng khác nhau ở: status code, vị trí (`name` trống hoặc khác nhánh Cây), server `vulnerable=true` mà JCrawl chưa đánh lỗi, server có nhiều hơn hay ít hơn số lần gửi | Xem chi tiết 2 bên; đánh lỗi từ cờ vulnerable; chép nhánh JCrawl để dán vào server |
| **Khớp** | Hai bên giống nhau | Không cần làm gì |

Phần tổng hợp phía trên bảng:
- số API theo người upload (`haunt60` 65 · `khangvtm2` 55), theo host, theo status code, theo trạng thái (Todo / Checked…);
- danh sách API `vulnerable`;
- dòng thời gian theo `round_order`;
- **"Mới trên server từ lần lấy trước"** (dòng mới, hoặc `updated_at` mới hơn).

Trên Cây và bảng API: mỗi API có chip **`Server ✓`** / **`Chưa lên server`** / **`Server: 403`** (khi lệch). Bấm chip để mở đúng dòng trong bảng đối chiếu. Có bộ lọc "Chưa lên server".

### 5.3 Khép vòng "Gửi lên Server"

Sau mỗi lần bấm **Gửi lên Server** (kể cả request đang chặn), nếu đã cấu hình round thì JCrawl sẽ:
- đợi 20–30 giây rồi lấy lại round;
- tìm request đó trên server;
- ghi kết quả gửi `đã lên server ✓` hoặc `chưa thấy trên server sau 30 giây, xem Logger++`.

Đây là cách kiểm tra trực tiếp lỗi "bấm gửi mà server không nhận" của bạn.

---

## 6. Làm việc nhóm

- Round ID là cài đặt **dự án**, đồng bộ cho cả nhóm. **Token thì mỗi người tự nhập** (không đồng bộ).
- Bảng ghép **tên server ↔ người làm** (`haunt60` ↔ `hau`, `khangvtm2` ↔ `khang`) do PIC sửa, đồng bộ cho cả nhóm. Nhờ đó thống kê theo người làm có thêm cột "đã lên server".
- Tab dự án: mỗi dòng có thêm cột **Server** (`✓ 2 lần · haunt60` / `Chưa lên` / `Chỉ server có`) và bộ lọc tương ứng.
- Chỉ người có token mới lấy round. Có thể bật "Chia sẻ ảnh chụp round cho nhóm": người lấy round gửi bản tóm tắt (không token) lên hub để người khác cũng thấy.

---

## 7. Lưu trữ và xuất

- Mỗi lần lấy round thì lưu một bản `server-round/<round>/<thời gian>.json` trong workspace (không có token), giữ 20 bản gần nhất. Dùng để so "mới từ lần trước" và xem được khi mất mạng.
- Xuất Excel: sheet **Đối chiếu server** (4 nhóm, có cột cách ghép) và sheet **Chỉ có trên server**.

---

## 8. Các trường hợp cần xử lý

| Trường hợp | Cách xử lý |
|---|---|
| Token sai hoặc hết hạn (401/403) | Chip đỏ "Token sai / hết hạn", không xóa dữ liệu cũ |
| Round không tồn tại (404) hoặc rỗng | Báo rõ; round rỗng thì hỏi lại "Đúng round chưa?" |
| Server trả kiểu khác (có phân trang `{results, next, count}`) | Tự nhận cả mảng lẫn dạng phân trang và lấy hết các trang, tối đa 50.000 dòng |
| Round rất lớn | Đọc dần, chạy nền, có thanh tiến độ, không treo Burp |
| Mất mạng hoặc timeout | Dùng bản lưu gần nhất, ghi rõ "dữ liệu lúc 10:42" |
| Cùng path khác ID hoặc khác query | Ghép nhiều dòng về 1 API, hiện "Server có 3 bản (ID khác)" |
| Khác host | Luôn tách riêng (giống V_11.6) |
| `es_requests_len` khác số phần tử | Lấy số lớn hơn, đánh dấu "?" |
| Server có API từ công cụ khác (Repeater, scanner) | Vẫn tính "Chỉ có trên server"; có lọc theo người upload và trạng thái |
| API bị xóa trên server (`testcase_delete_history`) | Hiện "Đã xóa trên server", không coi là thiếu |
| `name` trên server khác nhánh JCrawl | Hiện cả hai để chọn; JCrawl **không tự đổi** nhánh |
| Giờ: `time` không có múi giờ, `updated_at` có +07:00 | Hiểu `time` là giờ VN |

---

## 9. Không làm trong bản này

- **Không ghi gì lên server** (không đổi `name`, `status`, `vulnerable`). Hiện chỉ có API đọc. Nếu sau này có API ghi thì làm bản riêng.
- Không dựa vào `hash` của server để gộp (chưa rõ công thức cho URL có query hoặc ID).

## 10. Sửa kèm

- Workspace tạo bằng "+ Workspace trống trong dự án" chưa được tính vào đồng bộ nhóm. Sửa: tính **mọi workspace trong thư mục dự án**.

## 11. Test

- Dùng **chính file round mẫu này** làm dữ liệu test (đã bỏ thông tin nhạy cảm nếu cần).
- Dựng server giả: test 401, 404, phân trang, redirect sang host khác (không được gửi token), lẫn round khác (phải bị loại).
- Ghép: 120 dòng mẫu với một workspace giả có API trùng, thiếu, thừa, ID khác.
- Kiểm token không xuất hiện trong mọi file và log.
- Khép vòng gửi: gửi → server giả nhận → thấy `đã lên server ✓`.

## 12. Cần bạn trả lời

1. API round trả **hết trong 1 lần** hay có **phân trang**? (Mẫu là 1 mảng 120 dòng.)
2. Có API nào **liệt kê round** hoặc **lấy thông tin 1 round** (tên dự án) không? Có thì kiểm "đúng round" chắc hơn.
3. Round dùng chung cho **cả dự án** (cả nhóm cùng 1 round) hay **mỗi tài khoản web 1 round**? Mẫu có 2 người trong 1 round nên mình đoán là cả dự án.
4. `status` trên server có những giá trị nào ngoài `Todo`?
5. Header đúng là `Authorization: Token <token>` (không phải Bearer)?
6. Bảng ghép tên: `haunt60` = bạn (hau), còn `khangvtm2` là ai trong nhóm?
