# Plan V_11.9 -> đã làm trong V_12.8

## Kết quả (V_12.8)

Chưa có câu trả lời cho 5 câu ở mục D nên đã chọn mặc định sau (đổi được trong Cài đặt):

| Câu | Đã chọn |
|---|---|
| 3. Màu nhánh | **Dải màu + nền nhạt**, màu **theo icon**; thêm lựa chọn "mỗi nhánh lớn 1 màu" và "chỉ nhánh tôi chọn màu" |
| 4. Làm C luôn? | Có: làm cả A + B + C, nên là **V_12.8** (đổi kiến trúc) |
| 5. Gradle Kotlin DSL | **Không đổi** (giữ `build.gradle` Groovy, chỉ thêm bước `verifyJar`) |

Đã làm:
- **A**: `ProxyGateHandler` riêng; gửi ở luồng `JCrawl-held-send`, luồng Proxy chờ tối đa 60 giây; hết giờ chờ duyệt thì giữ trên
  cây (thời gian chỉnh trong Cài đặt, 1-120 phút); bấm Gửi trên thẻ đã hết giờ thì gửi muộn 1 lần; Nhật ký ghi
  `ĐANG GỬI` / `ĐÃ GỬI LÊN SERVER ... -> HTTP` / `HẾT GIỜ CHỜ`; lỗi khi đang chặn thì giữ lại, không lọt lên server.
  Đã sửa thêm 1 lỗi tìm thấy khi đọc code: tab API báo "Đã gửi request lên Server" cả khi request đã hết giờ (không gửi gì).
- **B1, B3, một phần B2**: màu nhánh, hộp đổi tên mới, "Chỉ mở nhánh đang xem", rút gọn tên dài.
- **C**: xem `docs/STANDARDS.md`.

Để sau: thanh đường dẫn dính trên đầu Cây và ô lọc nhanh (B2); hiện dấu vết gửi ngay trên dòng của Cây và nút "Chép dấu vết" (A4,
hiện dấu vết nằm trong Nhật ký).

---


Bốn phần:

- **A.** Request bị chặn (API hành động), bấm "Gửi lên Server" mà Logger++ và server đều không thấy
- **B.** Cây dễ nhìn hơn: mỗi nhánh một màu, hộp đổi tên nhánh không còn kéo dài
- **C.** Viết lại theo chuẩn của 3 repo (PortSwigger template, Montoya examples, skill cộng đồng), giữ nguyên logic
- **D.** Thứ tự làm, phiên bản, câu cần bạn trả lời

Đã tải và đọc 3 repo (chỉ đọc, không chạy code trong đó):
- `PortSwigger/extension-template-project`: `CLAUDE.md`, `docs/bapp-store-requirements.md`, `docs/montoya-api-examples.md`, Gradle Kotlin DSL;
- `PortSwigger/burp-extensions-montoya-api-examples`: `proxyhandler`, `httphandler`, `customlogger`, `persistence`, `menubar`, `contextmenu`…;
- `helGayhub233/burp-expansion-skills`: `burp-ui-development.md`, `threading-and-edt.md`, `testing-montoya-extensions.md`, `design-standards.md`… Đây là repo cộng đồng, chỉ dùng làm tham khảo.

---

## A. "Gửi lên Server" với request bị chặn

### A1. Đã kiểm tra trong code V_11.8

| Đường bấm | Code đang làm | Đánh giá |
|---|---|---|
| Hàng chờ "Hỏi tôi trước" > Gửi lên Server (Cây, tab API, hộp Hàng chờ) | Proxy giữ request → JCrawl tự gửi bằng `api.http().sendRequest` (tool Extensions) **ngay trong callback của Proxy** → trả response thật về trình duyệt | Logic đúng, nhưng **trái chuẩn BApp số 5**: "không làm việc chậm trong ProxyRequestHandler / HttpHandler". Gọi gửi HTTP lồng trong callback Proxy có thể bị Burp xử lý khác với gửi từ luồng thường. Đây là điểm khác duy nhất so với "gửi lại API đã xong" (vốn chạy đúng) |
| Giữ quá **10 phút** | Tự **hủy (DROP) không báo**, request biến khỏi Cây | Nếu bạn để lâu rồi mới bấm Gửi thì **không có gì được gửi**: đúng triệu chứng "không thấy trong Logger++ lẫn server" |
| "Giữ lại, trả 200 giả" rồi bấm Gửi trên Cây | Gửi như API thường (tool Extensions) | Bình thường |
| "Gửi riêng" / công tắc Gửi riêng đang bật | Đi thẳng, không qua Burp | Logger++ **cố ý** không thấy (có chip cảnh báo) |
| "Bảo vệ round" (V_11.7) | GET trùng path khác tham số và gửi kiểm thử mang `X-JCrawl-Skip` | Logger++ **vẫn thấy**, chỉ server không nhận (đúng thiết kế) |

Ở đây không có Burp thật nên chưa tái hiện được. Vì vậy cách sửa gồm 2 phần: **sửa các nguyên nhân khả dĩ** và **thêm dấu vết** để lần sau biết chắc lỗi ở bước nào.

### A2. Sửa

1. **Tách bộ xử lý Proxy ra class riêng** (`ProxyGateHandler`) theo hướng dẫn test của repo cộng đồng: tiêm các hàm `doNotIntercept` / `drop` / `continueWith` và bộ gửi HTTP vào, để **test chạy được toàn bộ** các nhánh (Gửi lên Server, Gửi riêng, Lưu nháp, Hủy, hết giờ, Bảo vệ round) mà không cần Burp và không đụng phần nội bộ của Montoya.
2. **Không gửi HTTP lồng trong callback Proxy nữa**: việc gửi chạy trên một luồng riêng (có giới hạn số luồng), callback chỉ chờ kết quả (tối đa 60 giây) rồi trả response về trình duyệt. Loại bỏ khả năng Burp chặn lời gọi lồng.
3. **Hết giờ giữ không còn hủy âm thầm**:
   - thời gian giữ chỉnh được (5 / 10 / 30 / 60 phút);
   - hết giờ thì request **vẫn ở trên Cây** với nhãn "Hết giờ: trình duyệt đã bỏ, bấm Gửi để JCrawl gửi qua Burp";
   - bấm Gửi vẫn tới server và Logger++;
   - có thông báo khi một request hết giờ.
4. **Dấu vết gửi** cho từng request bị chặn, hiện trên dòng của Cây và trong Nhật ký:
   `12:01:03 chặn · 12:03:40 bấm "Gửi lên Server" (Cây) · gửi qua Burp (tool Extensions) · HTTP 200 sau 182 ms · đã trả về trình duyệt · round 4902: đã lên server`
   Bấm "Chép dấu vết" để gửi mình khi có lỗi: nhìn là biết JCrawl đã gửi chưa, hay Logger++ không ghi.
5. Nếu JCrawl gửi được (có HTTP status) mà Logger++ vẫn trống, **Kiểm tra Logger++** (đã có) sẽ chỉ ra cài đặt cần bật: Log Extensions, bộ lọc "Do not log", "chỉ trong Scope".

---

## B. Cây dễ nhìn hơn

### B1. Mỗi nhánh một màu (theo icon, hoặc tự chọn)

- Mỗi nhánh có một **màu nhánh**:
  - **Theo icon** (mặc định): lấy màu của icon loại mục (Section, tab, button…);
  - **Tự chọn**: chuột phải nhánh > **Màu nhánh...**, bảng 12 màu dễ phân biệt, hoặc "Không màu";
  - nhánh con không có màu riêng thì **dùng màu của nhánh cha**.
- Màu được tô **đồng nhất cho cả nhánh**:
  - **dải màu 4px** ở mép trái của dòng nhánh và **mọi dòng con** (API, kết quả vai trò);
  - **nền rất nhạt** cùng màu cho cả dòng (có thể tắt);
  - **đường kẻ dọc** nối các cấp cũng cùng màu.
- Cài đặt **Cây > Màu nhánh**:
  - Tắt / Chỉ dải trái / Dải + nền nhạt;
  - tô theo: nhánh cấp 1 / mọi cấp.
- Đảm bảo đủ tương phản ở cả giao diện sáng và tối (có test tương phản sẵn).
- Màu lưu theo workspace và đi theo dự án.

### B2. Gọn hơn khi có rất nhiều path

- **Chỉ mở nhánh đang xem**: mở một nhánh thì các nhánh cùng cấp tự thu lại (bật/tắt được).
- **Thanh đường dẫn dính trên đầu** khi cuộn: luôn biết đang ở nhánh nào.
- **Rút gọn tên nhánh quá dài** (`Section "Vắc xin" > tab 2 > … > button "Lưu"`), rê chuột để xem đầy đủ.
- **Lọc nhanh** trên Cây theo tên nhánh hoặc path; các nhánh không khớp mờ đi.

### B3. Hộp đổi tên nhánh mới

Hiện dùng hộp nhập chuẩn của Java, chứa **cả đường dẫn dài** nên kéo rất rộng. Hộp mới:

- Chỉ sửa **tên mục cuối** (ví dụ `button "Lưu"`) trong một ô vừa phải.
- Đường dẫn cha hiện dạng **breadcrumb rút gọn**, xuống dòng nếu dài.
- Dòng "Ảnh hưởng: 14 nhánh con, 37 API sẽ đổi theo" và xem trước 3 đường dẫn mới.
- Mục **Nâng cao: sửa cả đường dẫn** (chuyển nhánh sang chỗ khác), mặc định ẩn.
- Chiều rộng tối đa cố định, không bao giờ kéo dài.

---

## C. Chuẩn theo 3 repo (giữ nguyên logic và thuật toán)

Không viết lại từ đầu 77.000 dòng (rủi ro sai logic rất lớn). Thay vào đó **tái cấu trúc từng lớp**: mỗi bước đều có test chạy trước và sau, bảo đảm hành vi không đổi.

| Chuẩn (nguồn) | JCrawl hiện tại | Làm |
|---|---|---|
| `initialize()` chỉ là nơi lắp ráp, logic nằm ở class thường (template + testing guide) | `Extension.java` 570 dòng, các handler là class ẩn danh viết lồng trong `initialize()` | Tách `ProxyGateHandler`, `SpoofHttpHandler`, `CaptureResponseHandler`, `JCrawlContextMenu`, `UnloadHandler`; `initialize()` chỉ đặt tên, tạo service, đăng ký, một đường gỡ |
| Không làm việc chậm trong Proxy / HTTP handler (BApp số 5) | Gửi HTTP trong callback Proxy; ghi đĩa khi bắt API | Gửi trên luồng riêng (A2.2); kiểm tra lại đường bắt API (đã có luồng capture riêng) |
| Không làm HTTP hay IO trên luồng giao diện (EDT) (threading guide) | Một số nút làm trực tiếp: xuất Excel round, mở file Excel tại dòng, lưu file | Chuyển sang luồng nền, có trạng thái "đang làm..." |
| Gỡ sạch: dừng mọi luồng, timer khi unload (BApp số 6) | 36 chỗ tạo luồng hoặc timer; phần lớn đã dừng khi gỡ | Một chỗ sở hữu duy nhất đóng hết; **test: sau khi gỡ không còn luồng JCrawl nào chạy** |
| Cửa sổ con có cha là cửa sổ Burp (BApp số 10: `suiteFrame()`) | Tự tìm cửa sổ từ component | Dùng `api.userInterface().swingUtils().suiteFrame()` |
| Dùng mạng của Burp (BApp số 7) | "Gửi riêng" và đọc server tracking **cố ý** không qua Burp | Giữ nguyên (lý do: Logger++ sẽ ghi lại token / request riêng), ghi rõ ngoại lệ trong tài liệu; đọc server vẫn hỗ trợ proxy công ty |
| Không dùng `burp.api.montoya.internal` (skill) | Không dùng | Giữ; thêm test quét để không bao giờ dùng |
| Jar không kèm thư viện Montoya (skill: JAR verifier) | Đúng (`compileOnly`) | Thêm bước kiểm tra tự động khi build |
| 4 lớp test: thuần, hợp đồng adapter, lắp ráp, chạy thử trong Burp (testing guide) | Có lớp thuần và lắp ráp | Thêm test hợp đồng cho các handler (A2.1) và **danh sách chạy thử trong Burp** trước mỗi lần phát hành |
| `CLAUDE.md` + `docs/` (template) | Chưa có `CLAUDE.md` | Thêm `CLAUDE.md` (kiến trúc, lệnh build/test, quy ước phiên bản, cách phát hành) để các phiên sau làm đúng ngay |
| Gradle Kotlin DSL (template) | Gradle Groovy | Tùy bạn: chuyển `build.gradle` sang `build.gradle.kts` (không đổi kết quả build) |
| Bảng cài đặt trong Burp (`registerSettingsPanel`, montoya examples) | Cài đặt nằm trong tab JCrawl | Tùy chọn: đưa vài công tắc chính (Bảo vệ round, Gửi riêng) vào Settings của Burp |
| Gom chữ hiển thị về một chỗ (skill: message management) | Đã có bảng thuật ngữ (Terms) và test cấm tên cũ | Giữ; không đổi lớn |

---

## D. Thứ tự, phiên bản, câu hỏi

Thứ tự:
1. **A** (lỗi gửi, gấp nhất);
2. **B3** (hộp đổi tên);
3. **B1, B2** (màu nhánh, gọn Cây);
4. **C** (tái cấu trúc từng lớp, chạy toàn bộ test sau mỗi lớp);
5. Tài liệu, ảnh xem trước, phát hành.

**Phiên bản:** theo `VERSIONING.md`, tái cấu trúc kiến trúc (phần C) là thay đổi kiến trúc, nên tăng MAJOR thành **V_12.8**. Nếu chỉ làm A + B thì là **V_11.9**.

**Cần bạn trả lời:**
1. Lúc bấm "Gửi lên Server" mà không thấy gì, bạn dùng chế độ chặn nào: **"Hỏi tôi trước"** hay **"Giữ lại, trả 200 giả"**? Request có bị giữ **quá 10 phút** không?
2. Tab **Cài đặt > Hoạt động** (Nhật ký) có dòng `ĐÃ GỬI LÊN SERVER [...] -> HTTP ...` ngay sau lúc bấm không?
3. Màu nhánh: mặc định **dải trái + nền nhạt** hay **chỉ dải trái**? Tô theo **nhánh cấp 1** hay **mọi cấp**?
4. Làm cả **C** (V_12.8) luôn, hay làm **A + B** trước (V_11.9) rồi mới làm C?
5. Chuyển Gradle sang Kotlin DSL và đưa công tắc vào Settings của Burp: có hay không?
