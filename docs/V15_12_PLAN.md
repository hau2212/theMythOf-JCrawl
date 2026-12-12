# V_15.12_beta: Logger++ thấy request đã chặn, Danh sách đẩy, cây mới, thanh trên gọn

Nền: V_15.11_beta. Thêm tính năng và sửa lỗi, không đổi kiến trúc, nên theo `VERSIONING.md` tăng MINOR:
**V_15.12_beta**. Bản web vẫn là beta, nên bản phát hành giữ hậu tố `_beta`.

## Vấn đề người dùng báo

1. Chặn request ở JCrawl, bấm "Gửi lên Server", đã bật Logger++ mà Logger++ vẫn không có dòng nào.
2. Muốn chọn từng API đã xảy ra trong Burp history (chuột phải), gom thành một danh sách, sửa danh sách
   (xóa, đổi thứ tự, bỏ trùng, ghi chú, xem request / response). Khi ổn thì mới xuất file cho Logger++ (hoặc đẩy thẳng
   lên server).
3. Cây khó nhìn: màu nhánh chỉ là vạch 3 px bên trái, không chạy ngang qua các cột; mỗi dòng quá nhiều ô chữ.
4. Thanh trên và thanh công cụ của tab Thu thập rối, khó hiểu.

## A. Logger++ không thấy request đã chặn

Đọc mã Logger++ (`LogProcessor`). Logger++ ghi một request do extension khác gửi (tool `Extensions`) chỉ khi:

- Logger++ đang bật, và ô "Extender" trong Log From được tích (nhóm Proxy không liên quan);
- URL nằm trong Target Scope của Burp, nếu tích "In scope items only" (cấu hình của nhóm đang tích ô này).

JCrawl gửi "Gửi lên Server" qua `api.http().sendRequest` (tool Extensions), trừ khi bật "Gửi riêng" hoặc
"trả về Proxy". Tool Proxy không được ghi vì nhóm không tích Proxy. Vậy lý do hay gặp nhất là URL ngoài Scope.

Sửa:

- Trước khi gửi request đang chặn (Gửi lên Server, Gửi tất cả, Gửi từ cây), JCrawl kiểm tra Scope của Burp. Nếu URL
  ngoài Scope, hỏi một lần: **Thêm host vào Scope rồi gửi** / **Gửi luôn** / **Thôi**. "Thêm vào Scope" gọi
  `api.scope().includeInScope(gốc của host)`, chỉ khi người dùng bấm.
- Nhật ký ghi rõ đường đi của mỗi lần gửi và cảnh báo khi URL ngoài Scope ("Logger++ (In scope items only) sẽ KHÔNG
  ghi").
- Thông báo sau khi bấm gửi nói rõ: "qua Burp (tool Extensions): Logger++ thấy nếu tích Extender".
- Tùy chọn mới **"Gửi lên Server xong thì đẩy luôn bản đó lên server theo dõi"** (Cài đặt và hộp Hàng chờ Chặn, mặc
  định tắt): request + response thật được ghi thẳng vào index Elastic của round (như Đẩy ngay), không phụ thuộc
  Logger++. Mỗi bản chỉ đẩy một lần (dấu vân tay của AutoPush).
- Bỏ đoạn mã chết trong `ProxyGateHandler` có thể thêm header `X-JCrawl-Skip` (luật V_13.9: không bao giờ thêm gì
  vào request gửi tới web).

## B. Danh sách đẩy (từ Burp history)

- Chuột phải trong Burp (Proxy history, Logger, Repeater...): **JCrawl: Thêm vào Danh sách đẩy (N request)**.
  Chỉ lấy request đã có response, đúng bản gốc (không gửi lại). Bấm nhiều lần để gom dần.
- Trang mới **Hộp việc > Danh sách đẩy**: bảng có STT, Method, Host, Path, Status, Độ dài, Giờ gốc, Nguồn, Ghi chú.
  - Chọn một dòng: xem request / response gốc bên dưới (chỉ đọc).
  - Lên / Xuống (đổi thứ tự xuất), Xóa dòng đã chọn, Bỏ trùng (cùng method + host + path + body), Xóa hết (hỏi trước).
  - Sửa ghi chú (nhấp đúp ô Ghi chú).
  - **Xuất file cho Logger++**: file Import Json một dòng (định dạng V_14.11), các dòng đã chọn hoặc cả danh sách.
  - **Đẩy lên server ngay**: như menu Đẩy ngay (hỏi trước, không gửi lại).
- Danh sách lưu trong thư mục workspace (`push-list.json`), ghi ở luồng nền, tối đa 500 dòng. File có token / cookie
  của request gốc như mọi dữ liệu workspace; không đi ra web UI, không vào Google Sheet.

## C. Cây mới

- Màu nhánh chạy ngang cả hàng, qua mọi cột: hàng nhánh có nền màu rõ (khoảng 18 %), hàng API trong nhánh có nền nhạt
  cùng màu (khoảng 8 %), vạch bên trái dày 5 px, mỗi nhánh có đường kẻ trên cùng màu để tách khối. Vẫn đọc được trên
  giao diện sáng và tối (pha màu với nền).
- Cột mới **Excel** (STT dòng Excel, bấm để mở dòng đó) đứng riêng, thẳng hàng; ô "Excel N" không còn lẫn trong cột Đánh giá.
- Hàng nhánh gọn: "11 API · 6 chờ · 1 đã xóa" là chữ xám; chỉ việc cần xem ("4/11 cần xem") mới là ô màu. Nhánh đã ổn
  hết không có ô.

## D. Thanh trên và thanh công cụ gọn

- Thanh trên chia nhóm có nhãn: **Bắt request** [Tắt | Bắt] · **Gửi theo vai trò** [Không gửi | Tự gửi] ·
  **Nhánh đang crawl** (tên đầy đủ hơn, không còn "Ord...") · **Chặn**. Bên phải giữ Round, số API, Xử lý, Tìm, Tùy chọn.
- Thanh công cụ Thu thập: Mở hết / Thu hết thành nút icon; "Tập trung" và "Mở cửa sổ riêng" vào menu Thao tác.

## Kiểm thử (tên theo phiên bản)

- `V1512HeldLoggerTest`: gửi request đang chặn ngoài Scope ghi cảnh báo vào Nhật ký; trong Scope thì không; vòi
  `releasedTap` nhận đúng request + response; không có header nào được thêm.
- `V1512PushListTest`: thêm, bỏ trùng, đổi thứ tự, xóa, ghi chú, giới hạn 500, ghi / đọc JSON giữ nguyên byte.
- `V1512TreeLookTest`: cột Excel có trong `TreeColumns`, khóa lưu độ rộng mới; màu hàng nhánh đậm hơn hàng API và đủ
  tương phản chữ.
- Phiên bản 15.12-beta khớp ở `version.properties`, `Extension.VERSION`, `Diagnostics`.
