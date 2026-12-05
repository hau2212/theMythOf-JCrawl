# Plan V_14.10: giao diện mới + Tự đẩy lên server (ĐÃ DUYỆT, V_14.10 đã làm mục 4.1-4.3)

Gộp toàn bộ:
- giao diện mới (chi tiết ở `docs/V13_9_PLAN.md` mục 0-8, giữ nguyên thiết kế, ảnh mẫu `docs/images/v139-*.png`);
- các tính năng server đã có ở V_12.10 (đặt tên / ghi chú / người phụ trách, kiểu tên, trạng thái round, đưa bản gốc sang Logger++);
- **tính năng mới: Tự đẩy lên server** (mục 2).

Phiên bản: bạn chọn **14**; giữ số phụ: **V_14.10**.

---

## 1. Quy tắc bắt buộc (nhắc lại)
1. JCrawl **không thêm bất cứ thứ gì vào request** gửi tới web. Cấm 100%.
2. Đẩy lên server **không bao giờ gửi lại** request tới web: chỉ ghi bản đã xảy ra (request + response gốc).
3. Server tracking: chỉ `GET` + `PATCH` name / note / owner. Elastic: chỉ **thêm bản ghi** vào đúng Index của round (không sửa, không xóa).
4. Mật khẩu / token không ghi ra file, log, Excel, Sheet; gọi Elastic và tracking **không qua Burp**.

---

## 2. Tự đẩy lên server (mới)

### 2.1 Vì sao phải do JCrawl đẩy
Logger++ của bạn ghi tool **Repeater** và **Extender**, **không ghi Proxy**. Request bấm trên trình duyệt (đi qua Proxy) vì vậy không lên
server; phải gửi lại (Repeater) mới lên, và nhiều API gửi lại sẽ lỗi (400, đã xóa...).
JCrawl ghi **trực tiếp vào Elastic** đúng như Logger++ ghi (cùng tên trường `Request.*` / `Response.*` / `Entry.*`, cùng Index = round),
dùng **request + response vừa xảy ra** trên Proxy. Không gửi lại, không đổi request.

### 2.2 Bật / tắt và điều kiện (tab Server > "Tự đẩy lên server...", sau này Cài đặt > Server tracking)
| Ô | Mặc định | Ý nghĩa |
|---|---|---|
| **Tự đẩy lên server** | **Tắt** | Công tắc chính; tắt là JCrawl không đẩy gì |
| Chỉ host trong **Burp Scope** | Bật | |
| **Host / path** (mỗi dòng 1 mẫu, `*` `**`), **Trừ** | trống | Trống = mọi host / path |
| **Chỉ API có trong Excel** | Bật | Khớp dòng Excel (như cột STT); API không có trong Excel: Hỏi / Đẩy / Bỏ (mặc định **Bỏ**) |
| **Chỉ khi status** | 2xx | Chọn: 2xx / 2xx + 3xx / mọi status |
| **Method** | tất cả | Có thể chỉ chọn POST / PUT / PATCH / DELETE... |
| Bỏ file tĩnh, OPTIONS / HEAD | Bật | |
| **API đúp** | **Hỏi tôi** | Hỏi / Luôn đẩy / Không đẩy (định nghĩa ở 2.3) |
| **Nguồn** | Proxy | Tool nào JCrawl đẩy. Logger++ đang ghi Repeater + Extender thì JCrawl **không đẩy** các tool đó (tránh đếm 2 lần) |
| **Chỉ khi đang Bắt** | Tắt | Đẩy cả khi JCrawl không bắt API vào cây |

### 2.3 API đúp là gì (tự suy luận)
Request bị coi là **đúp** khi một trong các điều sau đúng (ghi rõ lý do trên dòng hỏi):
1. **Server đã có** item cùng method + host + path (theo round đã lấy).
2. **JCrawl đã đẩy** API này trong phiên / round này (cùng method + path, khác hoặc cùng tham số).
3. **Cùng API** theo JCrawl (bản trùng: cùng dòng Excel, cùng mẫu path `{id}`, `dupNo > 1`).
4. **Y hệt** request + response đã đẩy (vân tay nội dung): **không bao giờ đẩy lại**, không hỏi.

### 2.4 "Hỏi tôi" mà không chặn trình duyệt
Request **đã đi tới web bình thường** (JCrawl không giữ). Dòng đúp vào danh sách **"Chờ quyết định đẩy"** (tab Server, sau này
**Hộp việc** > "Chờ đẩy lên server"), chuông có số. Mỗi dòng: method + path, status, lý do đúp, item server đang có; nút
**Đẩy** / **Bỏ** / **Luôn đẩy API này** / **Không bao giờ đẩy API này**. Chọn nhiều rồi đẩy / bỏ một lần.
Danh sách giữ 2 giờ hoặc 500 dòng (cũ nhất bị bỏ, ghi Nhật ký).

### 2.5 Kết nối Elastic
- Địa chỉ / port / HTTPS / Index (= round đang cấu hình) / kiểu đăng nhập (Basic hoặc API key): **giống ô của Logger++**
  (vd `elastic.night-wolf.io`, 443, HTTPS, Basic, user `haunt60`).
- Mật khẩu: lưu trên máy (như token) hoặc chỉ phiên này; không ghi ra file / log.
- Đi qua **proxy công ty** (dùng chung ô proxy của server tracking, vd `10.16.32.14:8080`); lỗi PKIX như mục hướng dẫn.
- **Học định dạng**: nút **Kiểm tra** đọc 1 bản ghi mới nhất trong Index (chỉ đọc) để lấy đúng tên trường và kiểu giá trị (thời gian dạng số
  hay chữ) mà Logger++ đang dùng; JCrawl ghi đúng y như vậy. Chưa học được thì dùng định dạng mặc định của Logger++.
- **Thử 1 request**: chọn 1 request GET vô hại trong Burp history > "Đẩy thử lên server" > lấy round xem có lên không.

### 2.6 Hiện ở đâu
- Thanh trạng thái: `Tự đẩy: bật · đã đẩy 12 · chờ quyết định 3 · lỗi 0`.
- Mỗi API trên cây / chi tiết: "Đã đẩy lên server lúc 14:05 (tự đẩy)".
- Nhật ký: từng lần đẩy / bỏ / lỗi, lý do.
- Menu chuột phải Burp: **Đẩy lên server ngay (không gửi lại)** (khi đã cấu hình Elastic), cạnh "Đưa bản gốc sang Logger++".

### 2.7 An toàn
- Đẩy trên luồng riêng của JCrawl (không làm chậm Proxy), hàng đợi có giới hạn, thử lại 2 lần khi mạng lỗi.
- Tắt công tắc: dừng ngay, hàng đợi bị bỏ (ghi Nhật ký).
- Không bao giờ đẩy request JCrawl tự gửi (Logger++ đã ghi tool Extender) để tránh đếm 2 lần.

---

## 3. Giao diện mới V_14 (theo `docs/V13_9_PLAN.md`)
Không đổi thiết kế; thêm chỗ cho tính năng mới:
| Khu vực | Thêm |
|---|---|
| Thu thập | Khung Server trong chi tiết API: tên / ghi chú / phụ trách / trạng thái / đã tự đẩy chưa |
| Hộp việc | "Chờ đẩy lên server" (2.4), "Server: chưa đặt tên" |
| Dự án > Server round | Bảng item (sửa tên / ghi chú / phụ trách, đặt tên theo nhánh, kiểu tên, hoàn tác) + trạng thái round |
| Cài đặt > Server tracking | Kết nối tracking, Elastic, Tự đẩy lên server (2.2) |
| Thanh trạng thái | Round + trạng thái + Tự đẩy |

## 4. Thứ tự làm
1. Tự đẩy lên server: lõi (luật, đúp, định dạng Elastic, kết nối, hàng đợi) + test.
2. Giao diện tạm trong tab Server (cài đặt, danh sách chờ quyết định) + menu Burp "Đẩy lên server ngay".
3. Khung giao diện mới (P1 của V13_9_PLAN): thanh dọc 5 khu vực, đầu trang 1 dòng, thanh trạng thái, Ctrl+K; các tab cũ đặt vào khu vực mới.
4. Thu thập, Hộp việc, Phân quyền, Dự án, Cài đặt theo V13_9_PLAN (P2-P5), chuyển các chức năng server vào đúng chỗ.
5. Test, ảnh, tài liệu, phát hành V_14.10.

## 5. Đã làm ở V_14.10 và còn lại
| Mục | Trạng thái |
|---|---|
| Tự đẩy lên server: luật, đúp, Elastic (định dạng Logger++, học từ index), hàng đợi, thử lại | Xong (`server/AutoPush`, `server/ElasticPush`, `ui/AutoPushService`; test `V1410AutoPushTest`, `V1410ShellAutoPushTest`) |
| Cài đặt tự đẩy, Hộp việc > Chờ đẩy lên server, menu Burp "Đẩy lên server ngay" | Xong |
| Khung mới P1: thanh dọc 5 khu vực, thanh trạng thái, Hộp việc > Tổng hợp, Ctrl+K có lệnh | Xong (`ui/Shell`, `ui/Inbox`, `ui/Commands`) |
| Phím khu vực | **Ctrl+1..5** (không dùng Alt+1..5 vì Alt+1..9 vẫn mở tab cũ, tránh làm quen tay sai) |
| Đầu trang | Giữ đầu trang hiện có (màn rộng đã là 1 dòng; hẹp thì thu gọn như cũ) |
| P2 Thu thập (gộp Cây + API, chi tiết bên phải), P3 Hộp việc đầy đủ (sửa request ngay trong chi tiết, J/K), P4 Phân quyền / Dự án / Cài đặt, P5 gom hộp thoại | Còn lại: bản V_14.11 trở đi, mỗi giai đoạn 1 bản |
| "Đã đẩy lên server lúc ..." trên từng API của cây | Còn lại (làm cùng P2, khung chi tiết API) |
