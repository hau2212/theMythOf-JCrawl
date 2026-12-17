# V_16.12_beta: bản ổn định (gọn giao diện, tự kiểm tra trong Burp, tách Engine)

Nền: V_15.12_beta. Bản này **không thêm tính năng**. Mục tiêu: dễ hiểu hơn, ít chỗ sai hơn, và kiểm được trong Burp thật
trước khi phát hành.

Bản này tách `Engine` (kiến trúc lõi), nên theo `VERSIONING.md` tăng MAJOR và giữ MINOR: **V_16.12_beta**. Bản web vẫn
là beta, nên tên giữ hậu tố `_beta`.

## Vì sao làm bản ổn định

Đánh giá dự án (12/2026):

- CI xanh nhưng lỗi vẫn lọt: test dùng bridge giả, không bắt được lỗi chỉ có trong Burp (Scope, tool Extensions,
  Logger++). Chưa có bước thử trong Burp thật trước khi phát hành.
- Giao diện quá tải: 12 trang, có trang lồng 2 lớp chuyển (Cây: "Cây | API" ở thanh trang và "Theo nhánh | Theo thời
  gian" trong trang). Việc "đẩy lên server" nằm rải ở 3 khu (Hộp việc, Dự án, menu). Trang Cài đặt có khoảng 60 dòng
  tùy chọn hiện cùng lúc.
- `Engine` 5.400 dòng ôm hết mọi việc, sửa một chỗ dễ ảnh hưởng chỗ khác.
- Bản beta bị ẩn dưới "Latest" trên GitHub.

## A. Điều hướng: mỗi việc một chỗ, chỉ một lớp chuyển

| Khu (thanh trái) | Trước | Sau |
|---|---|---|
| Thu thập | Cây (trong đó: Theo nhánh / Theo thời gian), API | **1 trang**, nút xem: **Theo nhánh / Theo thời gian / Bảng API** |
| Phân quyền | Phân quyền, Lỗi, Vai trò | **Ma trận**, **Vai trò** |
| Hộp việc | Tổng hợp, Cần xử lý, Chờ đẩy lên server, Danh sách đẩy | **Tổng hợp**, **Cần xử lý**, **Lỗi** |
| Dự án | Excel, Server | **Excel**, **Server**, **Đẩy lên server** |
| Cài đặt | Cấu hình, Hoạt động | như cũ, thêm **Cơ bản / Nâng cao** |

- Thu thập: Cây, Theo thời gian và bảng API là 3 cách xem cùng một danh sách API, nên gộp vào một trang với một nút
  chuyển. Thanh trang của khu Thu thập không còn hiện (khu chỉ có một trang). Mọi chức năng của bảng API giữ nguyên.
- Trang "Phân quyền" trong khu "Phân quyền" đổi tên thành **Ma trận** (trùng tên khu gây khó hiểu).
- **Lỗi** chuyển sang Hộp việc (đã có dòng "Lỗi đang mở" ở Tổng hợp; lỗi là việc cần xử lý).
- Trang mới **Dự án > Đẩy lên server** gom: Danh sách đẩy (gom từ Burp history) và phần "Tự đẩy đang hỏi" (trước là
  trang Chờ đẩy lên server). Phần "Tự đẩy đang hỏi" chỉ hiện khi Tự đẩy đang bật hoặc có request đang hỏi.
- Kết quả: 12 trang còn 10 (kế hoạch ban đầu ghi 9; Cài đặt vẫn là một trang có 2 thẻ Cấu hình / Hoạt động), không trang
  nào có 2 lớp chuyển chồng nhau ở phần đầu.
- Mọi lối tắt cũ vẫn chạy: Ctrl+1..5 (khu), Ctrl+K (lệnh), chip trên thanh trên, nút ở Tổng hợp, menu chuột phải.
  Alt+1..9 trỏ tới các trang theo thứ tự mới; bảng lệnh Ctrl+K ghi phím mới.
- `selectTab` tìm trang ở mọi lớp (thẻ lồng, trang gộp), nên các lệnh "mở trang X" cũ vẫn đúng.

## B. Cài đặt: Cơ bản / Nâng cao

- Mặc định chỉ hiện tùy chọn hay dùng (bắt trong Scope, bỏ file tĩnh, Regex, chống trùng, hỏi xác nhận API mới, chế
  độ gửi, Gửi riêng, đẩy luôn bản đã gửi, thời gian chờ duyệt, Kiểm tra Logger++, nạp Excel, mẫu copy, workspace, kiểu
  nút, cỡ chữ, màu nhánh).
- Ô **"Hiện tùy chọn nâng cao"** hiện phần còn lại (tốc độ gửi chi tiết, chế độ thao tác, Repeater, font...). Nhớ theo
  máy.
- Gõ vào ô tìm thì tìm cả tùy chọn nâng cao, tự hiện dòng khớp.
- Chỉ ẩn / hiện, không đổi giá trị hay ý nghĩa tùy chọn nào.

## C. Tự kiểm tra trong Burp

1. **Cài đặt > Tự kiểm tra** (nút mới, và lệnh Ctrl+K "Tự kiểm tra"): JCrawl tự kiểm những gì nó biết được, mỗi
   dòng Đạt / Cần xem / Lỗi kèm cách sửa:
   - Đang chạy trong Burp (có Burp API), phiên bản JCrawl.
   - Workspace ghi được.
   - Logger++ sẽ thấy request gửi lên Server không: Gửi riêng tắt, không trả về Proxy, và host đang bắt nằm trong
     Target Scope (đếm host ngoài Scope).
   - Cổng chặn: đang bật hay tắt, số request đang chờ, thời gian chờ tối đa.
   - Vai trò: số vai trò bật, vai trò hết hạn token.
   - Server theo dõi: đã cấu hình chưa (không hiện token).
   - Bản web: đang bật hay tắt.
   Logic nằm ở `core/SelfCheck` (không gọi Burp trực tiếp), có test.
2. **`docs/BURP_CHECKLIST.md`**: khoảng 15 bước thử tay trong Burp thật trước mỗi bản phát hành (nạp jar, bắt,
   chặn, gửi lên Server, thấy trong Logger++, Danh sách đẩy, xuất file, gửi theo vai trò, gỡ extension không còn
   luồng chạy). Ghi kết quả vào phần mô tả PR.

## D. Tách `Engine` (không đổi hành vi)

Tách khối ra lớp riêng trong `app/`; `Engine` giữ nguyên mọi phương thức public (gọi sang lớp mới), nên UI, Burp
và test không phải đổi:

- `HeldGate`: Cổng chặn Proxy và gửi request đang chặn (Scope, đường đi, cảnh báo Logger++), kèm hai "tap" đọc
  request Proxy / request đã gửi cho phần Tự đẩy (kế hoạch ban đầu tách riêng `PushTap`; nhỏ nên gộp vào đây).
- `RequestComposer`: Live Request Composer (gửi tay, cập nhật / khôi phục / nhân bản API, đẩy sang Repeater).

Kết quả: `Engine.java` 5.444 dòng còn 5.125.

Khóa dùng chung vẫn là chính `Engine` (giữ nguyên thứ tự khóa). Toàn bộ test cũ phải qua mà không sửa.

## E. Phát hành và tài liệu

- Bản `_beta` không còn đánh dấu pre-release, nên hiện ở "Latest" trên GitHub. `alpha` / `rc` vẫn là pre-release.
  Bản cũ giữ nguyên (luật bất biến).
- README rút lại thành hướng dẫn ngắn: cài, 5 phút đầu, từng khu làm gì, xử lý lỗi hay gặp (Logger++ không thấy).
  Lịch sử từng phiên bản chuyển sang `docs/CHANGELOG.md`.

## Test

- `V1612NavTest`: 10 trang đúng khu, khu Thu thập một trang, 3 cách xem chuyển đúng, `selectTab` mở được mọi trang
  cũ (API, Theo thời gian, Lỗi, Danh sách đẩy, Chờ đẩy), Alt+1..9 khớp bảng lệnh.
- Cài đặt (nằm trong `V1612NavTest`): mặc định ẩn tùy chọn nâng cao, bật ô thì hiện, tìm kiếm thấy tùy chọn nâng cao, lưu / nạp
  không đổi giá trị.
- `V1612SelfCheckTest`: từng mục Đạt / Cần xem / Lỗi với cấu hình giả, không có token trong kết quả.
- `V1612EngineSplitTest`: `Engine` gọi đúng lớp mới; toàn bộ test cũ qua.
- `V1612ReleaseTest`: `beta` không pre-release, `alpha` / `rc` có; README ngắn và trỏ tới CHANGELOG / BURP_CHECKLIST.
