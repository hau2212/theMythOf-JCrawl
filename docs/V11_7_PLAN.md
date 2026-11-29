# Plan V_11.7: Server tracking (Round) là nguồn sự thật: CHƯA LÀM, chờ duyệt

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


---

# PHẦN MỞ RỘNG: Server là nguồn sự thật

> Nguyên tắc: **trên server có bao nhiêu API thì tính bấy nhiêu**. Những gì chỉ có trong JCrawl hoặc nằm ngoài server đều **chưa được tính**.
> Mọi con số "đã crawl", độ phủ, thống kê theo người và báo cáo đều lấy server làm gốc. JCrawl chỉ là công cụ để **đưa đủ API lên server và kiểm tra lại**.

## 13. Tab riêng: **Server** (tab chính, đặt cạnh tab Excel)

| Tab con | Nội dung |
|---|---|
| **Tổng quan round** | Thẻ số liệu: **Tổng API trên server** (số chính), API của tôi, của từng người, theo host, theo status code (2xx/4xx/5xx), theo trạng thái (Todo / …), vulnerable, chưa đặt tên (`name` trống), **độ phủ Excel chuẩn tính theo server** (dòng Excel nào đã có trên server), biểu đồ số API theo ngày và theo người |
| **Danh sách server** | Đủ mọi dòng server **theo đúng `round_order`**, đủ cột (id, method, url, status, user, name, status, vulnerable, số lần gửi, time, updated); lọc / tìm / nhóm theo host, người, nhánh, trạng thái; nhấp đúp để xem chi tiết + lịch sử |
| **Theo nhánh** | Cây dựng từ `name` của server (tách theo ` > ` và ` -> `), mỗi nút có số API; nhánh nào trên Cây JCrawl chưa có trên server thì hiện đỏ |
| **Đối chiếu** | 4 nhóm ở mục 5.2: Chỉ server có · Chưa lên server · Lệch · Khớp |
| **Cần xử lý** | Việc phải làm để server đủ và đúng: chưa lên server, `name` trống (kèm chữ nhánh JCrawl để **chép dán** lên server), status lệch, vulnerable chưa có lỗi trong JCrawl, API trên Excel chuẩn chưa có trên server |
| **Thay đổi** | So với lần lấy trước: API mới (của ai), `name` mới, trạng thái đổi, System đặt vulnerable, API bị xóa |

## 14. File Excel riêng cho round: `Round_4902_<ngày>.xlsx`

Bấm **Xuất Excel round** (ở tab Server hoặc Báo cáo & Xuất). Các sheet:

1. **Tổng quan**: các số ở mục 13 (tính bằng công thức COUNTIFS trên sheet Danh sách, sửa tay vẫn tự tính lại) + biểu đồ theo người và theo ngày.
2. **Danh sách server**: mọi dòng, đúng thứ tự `round_order`, đủ trường, có bộ lọc, tô màu theo status code.
3. **Theo người**: mỗi người upload một khối (số API, 2xx/4xx, vulnerable, chưa đặt tên).
4. **Theo nhánh**: `name` → số API, danh sách API.
5. **Excel chuẩn × Server**: từng dòng Excel chuẩn có trên server chưa, ở dòng server nào, ai đẩy.
6. **Chưa lên server**: API JCrawl có mà server không có (để đẩy tiếp).
7. **Chỉ server có**: API server có mà JCrawl không có.
8. **Lệch**: status / name / vulnerable khác nhau.
9. **Vulnerable**: các API có cờ vulnerable kèm lịch sử ai đặt.
10. **Cần đặt tên**: API có `name` trống kèm gợi ý tên lấy từ nhánh JCrawl.
11. **Lịch sử**: `history` trải phẳng (ai, lúc nào, trường nào, cũ → mới).
12. **Thay đổi từ lần trước**: so 2 snapshot gần nhất.

File được lưu ở `bao-cao/server/` trong thư mục dự án. Có thể chọn sheet như báo cáo dự án hiện có.

## 15. Cây và mọi chỗ khác đều theo server

**Icon trên Cây** (mỗi API, cạnh chip Excel):

| Icon | Nghĩa |
|---|---|
| Mây xanh có dấu ✓ | **Đã lên server, khớp** (tooltip: ai đẩy, lúc nào, bao nhiêu lần, status trên server) |
| Mây vàng | Đã lên server nhưng **lệch**: status khác, `name` trống, hoặc server có nhiều bản do ID khác |
| Mây đỏ gạch chéo | **Chưa lên server**: chưa được tính |
| Dòng mờ có mây xám | **Chỉ server có**: API người khác đẩy, hiện ở đúng nhánh theo `name` (giống dòng "API còn thiếu") |
| Chấm đỏ trên mây | Server đặt **vulnerable** |

- **Mỗi nhánh** có thêm số `12/15 lên server` (đỏ nếu chưa đủ).
- Bảng API có cột **Server**; bộ lọc **Chưa lên server**, **Lệch**, **Chỉ server có**.
- Tab dự án (bảng tài khoản web): cột **Server**. Tùy chọn **"Chỉ tính đã crawl khi có trên server"** (**mặc định bật**, theo đúng nguyên tắc ở trên): ô `Done (an)` chưa lên server sẽ hiện `Done (an) · chưa lên server` và **không được tính** vào số Done.
- Excel chuẩn: tỷ lệ phủ hiện **2 số**: "JCrawl đã bắt" và "**Server đã có**" (số chính).
- Tổng quan dự án và báo cáo: số chính là **số trên server**.

## 16. Bảo vệ con số trên server (quan trọng)

Vì server tính mọi thứ được đẩy lên, JCrawl phải **không làm sai lệch** con số:

1. **Gửi lại theo vai trò / đổi ID / gửi thử** (kiểm BAC, IDOR) cũng đi qua Logger++. Nếu URL khác (ID khác, path khác) thì server **tạo dòng mới**, làm phình số API và trộn API kiểm thử vào. Đề xuất chế độ **"Bảo vệ round"** (bật khi đã cấu hình round):
   - **Gửi API gốc** (lần crawl chính): qua Burp, lên server như bình thường.
   - **Gửi kiểm thử** (vai trò khác, ID khác, gửi lại hàng loạt): mặc định **Gửi riêng** (không qua Logger++), hoặc hỏi trước nếu URL chưa có trên server.
   - Mỗi lần gửi ghi rõ có tính lên server hay không.
2. **Kiểm tra đường lên server** không được tạo dòng rác: thay vì gửi `?jcrawl-check` (thành 1 API mới trên server), JCrawl **gửi lại một API đã có trên server**, rồi chờ `es_requests_len` của API đó tăng lên.
3. Trước khi gửi hàng loạt, JCrawl báo trước: "Sẽ tạo thêm N dòng mới trên server".

## 17. Logger++: những gì cần đúng để API lên server

Trường `es_requests` cho thấy server lấy dữ liệu từ **Elasticsearch**, và Logger++ có bộ xuất (exporter) lên Elasticsearch. (Mình chưa tìm được tài liệu chính thức về từng ô cài đặt của bộ xuất Logger++ trên mạng. Phần dưới đây theo hiểu biết chung về Logger++, cần bạn đối chiếu với cài đặt thật.)

- Logger++ phải **ghi tool Extensions** (JCrawl gửi bằng tool này), và nếu có tùy chọn "chỉ ghi trong scope" thì URL phải nằm trong Scope của Burp.
- **Bộ lọc của bộ xuất** (nếu có) không được loại request của Extensions.
- Bộ xuất **đẩy theo đợt** (có khoảng thời gian giữa các lần đẩy). Vì vậy JCrawl sẽ để bạn nhập **"Logger++ đẩy mỗi N giây"** và chờ N + 15 giây trước khi kết luận "chưa lên server" (thay vì cố định 30 giây).
- Tắt Burp khi Logger++ chưa đẩy hết thì có thể **mất đợt cuối**. JCrawl sẽ cảnh báo nếu còn API "vừa gửi, chưa thấy trên server" lúc bạn đóng.
- JCrawl có **danh sách kiểm tra Logger++** (bật Extensions, bộ xuất đang chạy, tần suất đẩy) kèm nút kiểm tra thật như mục 16.2.

## 18. Đồng bộ hai chiều (nếu server có thêm API)

Hiện chỉ có API **đọc danh sách**. Nếu server có thêm các API dưới đây thì JCrawl làm được nhiều hơn:

| API server (nếu có) | JCrawl làm được |
|---|---|
| Lấy **request / response** theo `es_requests` id | "Chỉ server có" thành **API thật trên Cây** (nhập đủ request/response của người khác, gửi lại theo vai trò được) |
| **Danh sách round / thông tin round** | Chọn round từ danh sách, kiểm đúng dự án chắc chắn hơn |
| **Sửa `name` / `status` / `note`** | Đẩy nhánh JCrawl lên `name` trống bằng 1 nút; đặt Checked khi xong |
| Phân trang / lọc theo `updated_at` | Lấy phần thay đổi nhanh cho round lớn |

## 19. Công thức `hash` của server

62/120 dòng khớp `md5(METHOD + host + path)`. Dòng có query hoặc có ID dùng công thức khác. Nếu hỏi được người làm server công thức đầy đủ, JCrawl có thể **dự đoán trước** "gửi request này sẽ tạo dòng mới hay gộp vào dòng cũ" (rất có ích cho mục 16). Chưa có thì JCrawl ghép theo URL/path như mục 5.1.

## 20. Câu hỏi thêm

7. Có API lấy **request / response** theo `es_requests` id không (mục 18)?
8. Có API **sửa** `name` / `status` không, hay chỉ sửa trên web?
9. Bật **"Bảo vệ round"** mặc định (gửi kiểm thử không lên server) có đúng ý bạn không, hay gửi kiểm thử cũng phải lên server?
10. Tab **Server** để thành tab chính (cạnh Excel) hay tab con trong Excel?
11. Logger++ của bạn đang đẩy lên server mỗi bao nhiêu giây?

---

## 21. Kết quả đọc file jar Logger++ của bạn (`LoggerPlusPlus_12_Dec_2023.jar`)

Đọc bằng `javap` (có sẵn trong JDK), không chạy file jar.

| Điều tìm được | Ý nghĩa cho JCrawl |
|---|---|
| Đây là **bản gốc của NCC Group (12/2023)**, không phải bản công ty tự sửa. Trong code không có `round`, `user`, `tracking` | `round` và `user` không do Logger++ tạo ra. Nhiều khả năng **round = tên index** bạn nhập ở ô *Index* của bộ xuất Elastic, còn **user = tài khoản Elasticsearch** (ô Username). Bạn mở Logger++ > Export > Elastic xem giúp |
| Logger++ bắt request qua HttpHandler của Burp (mọi tool) và Proxy. Tool **Extensions bật sẵn** (`logextender` mặc định = true) | Request JCrawl gửi qua Burp **được** ghi. Nếu ai đó tắt "Log Extensions" thì sẽ không lên server |
| Chỉ đẩy request **đã có response**. Có 2 bộ lọc: "Do not log if matches" (toàn cục) và **bộ lọc riêng của bộ xuất Elastic** (`esFilter`) | Request không có response (timeout, bị drop) **không bao giờ lên server** |
| Đẩy theo chu kỳ `esDelay` (mặc định **5**, theo đơn vị của ô Delay), mỗi gói tối đa `elasticMaxBulkSize` (mặc định 5) | JCrawl chờ theo đúng giá trị này + 15 giây trước khi kết luận "chưa lên server" |
| Mỗi lần đẩy là **một document mới** trên Elasticsearch (không có id cố định). Ghi lại cùng request, hoặc sửa Comment trong bảng Logger++, đều tạo thêm document | Khớp với `es_requests` có 2–3 phần tử. **Việc gộp thành 1 dòng là do server** (theo `hash`), không phải Logger++ |
| Document là object phẳng, khóa có dạng `Nhóm.Tên` (`Request.URL`, `Request.Method`, `Response.Status`, `Request.Headers`…), chỉ gồm các trường bạn chọn ở *Exported Fields* | Biết được server nhận gì |
| **Comment** chỉ có khi bạn **tự gõ trong bảng Logger++** (hoặc khi Logger++ ghi lỗi). Logger++ **không đọc ghi chú (annotation) của Burp** | JCrawl **không thể** tự gắn `name` thông qua Logger++ bản gốc |

### 21.1 Đẩy `name` lên server: các cách còn khả thi

| Cách | Cần gì | Đánh giá |
|---|---|---|
| **A. Gọi API sửa của web tracking** (khuyên dùng) | Bạn bắt request lúc sửa `name` trên web tracking (che token) | Chắc chắn nhất; JCrawl chỉ điền `name` khi đang trống, giữ tên đặt ban đầu |
| **B. Header đánh dấu** | JCrawl thêm header `X-JCrawl-Name: <tên nhánh mã hóa>` vào request lần đầu; bạn bật `Request.Headers` trong *Exported Fields*; **người làm server** đọc header này làm `name` khi còn trống | Phải sửa phía server. Header cũng tới web đang test (vô hại nhưng lộ tên nhánh) |
| **C. JCrawl tự đẩy lên Elasticsearch** đúng định dạng của Logger++ (cùng index, cùng tài khoản) | Thông tin Elastic (địa chỉ, index, tài khoản) và **1 document mẫu** để khớp 100% định dạng | JCrawl kiểm soát được mọi thứ (không trùng, không rác, thêm trường). Nhưng nếu lệch định dạng sẽ làm bẩn dữ liệu gốc, và server vẫn phải đọc trường name. Để sau |
| Sửa và build lại Logger++ | — | Không làm (cả nhóm phải cài bản riêng) |

### 21.2 Chặn GET khác giá trị tham số tạo dòng mới: làm được ngay với Logger++ bản gốc

Bộ lọc riêng của bộ xuất Elastic (`esFilter`) được chạy trên từng request trước khi đẩy. Cách làm:

1. Với request **sẽ tạo dòng thừa** (cùng path đã có trên server, chỉ khác giá trị tham số; và các request kiểm thử như gửi theo vai trò, đổi ID), JCrawl gắn thêm header **`X-JCrawl-Skip: 1`**.
   - Áp dụng cho cả request JCrawl tự gửi lẫn request bạn bấm trên trình duyệt (đi qua Proxy).
2. Bạn đặt bộ lọc Elastic trong Logger++ (một lần): `!(Request.Headers CONTAINS "X-JCrawl-Skip")`.
3. Kết quả: request vẫn tới web và JCrawl vẫn bắt như thường, Logger++ vẫn hiện trong bảng, **nhưng không đẩy lên server**, nên không có dòng thừa.

Kèm theo:
- **Bật/tắt theo từng loại** trong JCrawl: trùng tham số / gửi theo vai trò / đổi ID / gửi thử.
- Cột "Server: sẽ tính / không tính" trên mỗi lần gửi.
- JCrawl **tự kiểm tra** bộ lọc đã đặt đúng: gửi 1 request có header rồi xác nhận nó **không** xuất hiện trên server.
- Dòng thừa đã có sẵn trên server: tab Server hiện "N dòng server = 1 API thật". Muốn xóa hoặc gộp thì cần API sửa của web tracking (giống cách A).

### 21.3 Round ID = ô *Index* của Logger++ (bạn đã xác nhận)

- Trong Logger++, ô *Index* (`esIndex`) được lưu **theo từng project Burp**, giống ô Filter và Delay. Nên **mỗi project Burp có round riêng**: mở project Burp khác thì Logger++ tự dùng round của project đó.
- JCrawl làm giống vậy: round của JCrawl **gắn với project Burp đang mở** (JCrawl đã gắn project Burp với dự án JCrawl từ V_11.6), đồng thời lưu ở dự án để nhóm dùng chung.
- JCrawl **không đọc được cài đặt của Logger++** (Burp tách riêng dữ liệu của từng extension). Vì vậy:
  - Khi bạn nhập round trong JCrawl, JCrawl nhắc: "Logger++ > Export > Elastic > Index phải đúng là `4902`".
  - **Tự phát hiện lệch:** sau khi gửi, nếu request có response mà sau thời gian chờ vẫn không thấy trên round của JCrawl, trong khi các request khác vẫn lên bình thường, JCrawl báo: *"Có thể Logger++ đang đẩy vào round khác (ô Index khác `4902`), hoặc bộ lọc Elastic đã loại request này"*.
  - Lần đầu lấy một round, phần tóm tắt có dòng "API của bạn trong round này: N". Nếu N = 0 dù bạn đã crawl nhiều, JCrawl cảnh báo nhầm round.
- Lưu ý: tên index trên Elasticsearch chỉ được viết thường. Round là số nên không ảnh hưởng.

---

## Đã làm (V_11.7)

Đã làm: mục 2–8, 13 (tab Server), 14 (Excel round), 15 (chip Server trên Cây, dòng "chỉ có trên server", chip Round), 16 (Bảo vệ round
bằng `X-JCrawl-Skip` cho gửi kiểm thử và GET trùng tham số, kèm nút kiểm tra bộ lọc), 17 (chờ theo Delay của Logger++), 5.3 (xác nhận
đã lên server), 10 (sửa đồng bộ workspace trống), 21.2, 21.3.

Chưa làm / để sau:
- Đẩy `name` lên server (21.1): cần request sửa `name` của web tracking.
- Cột "Server" trong bảng dự án và tùy chọn "chỉ tính Done khi có trên server" (bảng dự án dùng chung hệ thống cột với file Excel dự án).
- Bảng ghép tên server ↔ người làm dùng chung cho nhóm (hiện mỗi người tự nhập "tên server của tôi").
- Chia sẻ ảnh chụp round cho nhóm qua hub.
- Chế độ "Trả về Proxy" (cũ) chưa gắn `X-JCrawl-Skip`.
