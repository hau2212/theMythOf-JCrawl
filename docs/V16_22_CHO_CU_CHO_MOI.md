# V_16.22: chức năng cũ của phần Chặn và gửi lại nay ở đâu

Trước V_16.22 có ba hộp thoại lớn (Hàng chặn, Thiết lập chặn, Chặn và gửi lại) cùng một hộp hướng dẫn, và bốn danh sách luật trong lõi. Nay còn một danh sách luật,
hai phần trong trang Cài đặt và vài hộp nhỏ, mỗi hộp một việc. Cột trái là nút, tab hoặc phím của bản V_16.21, cột phải là chỗ của nó bây giờ.
Không chức năng nào bị bỏ mà không ghi lý do.

Mở nhanh từ đâu cũng được: Ctrl K rồi gõ "chặn", "luật", "hàng chờ", "gửi lại" hoặc "kho id".

## Cửa sổ Hàng chờ (`QueueWindow`, `QueuePane`, `QueueList` thay `ProxyInterceptDialog`)

| Trước | Bây giờ |
|---|---|
| Bảng 8 cột, lọc theo nhánh, host, method | Danh sách gom theo nhánh, ô Tìm một chỗ cho mọi thứ |
| Khung sửa request ở dưới | Khung bên phải, soạn bằng đúng ô soạn của Burp. Bản đang sửa đi theo request ở mọi nơi: cây, tab Đang chờ, trang web |
| Gửi, Chặn (200 giả), Bỏ | "Gửi" (Ctrl Enter), "Giữ trên cây", "Hủy request" |
| Lưu nháp | "Giữ trên cây": site không nhận gì, request nằm lại trên cây để gửi sau |
| Gửi tất cả | "Chọn hết" rồi "Gửi": gửi đúng bản đã sửa. Trước đây gửi bản gốc, mất phần sửa |
| Hỏi Scope từng host khi gửi nhiều | Hỏi một lần cho mọi host, trước khi gửi request đầu tiên |
| Tự mở khi có request | Công tắc ngay trong cửa sổ, và ở Cài đặt, Chặn |
| Tạo luật từ request đang chờ | Menu "Từ nay": hỏi trước, giữ lại hoặc cho đi thẳng với mọi request giống vậy, có hoàn tác |

## Hộp "Thiết lập chặn" (`ProxyGateDialog`, `ProxyFlowDiagram`)

Nay là phần Chặn của trang Cài đặt. Đổi là dùng ngay, có Hoàn tác, không còn nút "Áp dụng".

| Trước | Bây giờ |
|---|---|
| Công tắc bật, tắt cả cổng | Công tắc "Chặn" ở thanh trên, và dòng đầu của phần Chặn. Tắt thì luật nghỉ, bật lại thì còn nguyên. Trước đây tắt là mất hết |
| Bước 1: chặn request nào, host, đường dẫn | "Request nào" |
| Bước 1b: chỉ trong Scope, chỉ API có trong file chuẩn, chỉ path, chỉ host | Bốn dòng "Chỉ chặn ..." ngay dưới đó, kèm nút "Thêm các host đã bắt" |
| Loại trừ | "Trừ ra": host, đường dẫn hoặc đuôi file |
| Bước 2: method | "Method" |
| Bước 3: làm gì | "Khi chặn thì" |
| Sơ đồ đường đi của request | Mỗi lựa chọn của "Khi chặn thì" có một câu nói trình duyệt thấy gì và site nhận gì |
| Thử với 1 URL, thử với 1 request | Dòng "Thử một request", kể cả thử như đang crawl ở một nhánh khác |
| Danh sách luật riêng khác đang bật | Bảng "Luật riêng", là nơi duy nhất chứa luật |
| Tab Thử luật (chạy thử trên các API đã bắt) | "Thử với mọi API đã bắt...": chip số lượng, đặt luật ngay tại dòng |
| Tab Nhật ký, tạo luật từ dòng chọn, xóa nhật ký | Hộp "Nhật ký chặn" |

## Hộp "Chặn và gửi lại" (`ActionWorkbenchDialog` và các tab của nó)

| Trước | Bây giờ |
|---|---|
| Tab Tổng quan: Giữ lại, Chờ duyệt của API đang chọn | Chuột phải vào API, "Vai trò, chặn, đổi ID": ba ô đánh dấu, có hoàn tác |
| Giữ lại mọi API thao tác khi crawl | "Thao tác, Chặn và gửi lại", và mẫu có sẵn trong bảng "Luật riêng" |
| Chế độ mặc định cho mọi API thao tác | Cài đặt, Gửi request, "Cách gửi lại" |
| Chế độ riêng của API đang chọn | "Cách gửi lại..." của API, danh sách đủ ở Cài đặt, Gửi request, "Cách gửi lại riêng" |
| Tab Luật: thêm, sửa, nhân bản, lên, xuống, lên đầu, bật, tắt, xóa | Bảng "Luật riêng": nút "Thêm luật...", F2 hoặc Enter để sửa, phím cách bật tắt, Delete xóa, kéo thả hoặc Alt với mũi tên để đổi thứ tự |
| Bộ mẫu nhanh | "Thêm mẫu có sẵn". Thêm hai lần không còn thành hai luật giống nhau |
| Thùng rác, khôi phục một mục, khôi phục tất cả | Hoàn tác ngay, hoặc "Lấy lại luật đã xóa" |
| Nhập, xuất JSON | "Nhập luật từ file...", "Xuất luật ra file..." |
| Nhập và thay thế luật đang có | Khi nhập, chọn "Thêm vào" hoặc "Thay hết". Cả hai đều hoàn tác được |
| Giai đoạn của luật (cổng, gửi lại) | Bỏ khỏi form: luật chặn ở phần Chặn, cách gửi lại ở phần Gửi request. Luật cũ có cả hai được tách tự động |
| Tab Kho ID: thêm, xóa, đánh dấu đã dùng, còn dùng | Hộp "Kho ID", có lọc theo loại, hoàn tác |
| Nhập CSV, xuất CSV | Trong hộp "Kho ID" |
| Dùng ID này và Gửi | "Đổi ID rồi gửi..." của API, chọn ID trong bảng |
| Tab Tạo trước: API tạo, chỗ lấy ID, thử | Hộp "Cách gửi lại" của API: chọn API tạo, "ID mới nằm ở", có gợi ý từ response đã lưu |
| Chạy thử 1 lượt | "Gọi API tạo trước rồi gửi". Mỗi tài khoản có bản ghi riêng, request của API giữ nguyên |
| Tab Bằng chứng 200: so bản 200 với kết quả hiện tại | Tab "Bản cũ" của API: chọn một bản, hai bên hiện cạnh nhau với bản đang dùng, "Dùng lại" để đổi |
| Lấy lại bản 200 đầu tiên | "Đường dẫn và bản cũ, Lấy lại bản 200" |
| Ba nút: giữ bản 200, đổi ID rồi gửi, gửi nguyên bản | "Cách gửi lại", "Dùng bản 200 cũ"; "Đổi ID rồi gửi..."; "Gửi y nguyên, không đổi ID" |
| Đổi trường không được trùng và gửi | Cùng tên. Không còn sửa hẳn request của API, mỗi tài khoản một giá trị khác |
| Tắt mọi chế độ và luật chặn | "Thao tác, Chặn và gửi lại, Tắt mọi chặn, đặt lại từ đầu", có hoàn tác |
| Tab Hướng dẫn | "Hướng dẫn chặn và gửi lại..." |

## Luật của một nhánh

| Trước | Bây giờ |
|---|---|
| Chờ duyệt cả nhánh (chỉ nhớ tới khi đóng Burp, và làm mọi API thao tác bị giữ) | Chuột phải vào nhánh, "Vai trò và luật": đúng nhánh đó, được lưu, có hoàn tác |
| Mở hộp Chặn và gửi lại rồi tự chọn nhánh | "Luật cho nhánh này..." mở thẳng luật của nhánh |

## Chưa bỏ

Công tắc "Trả request về Proxy (cách cũ)" vẫn còn trong Cài đặt, Chặn. Chỉ bỏ sau khi đã thử trong Burp thật rằng đường gửi mới chạy đúng với Logger++.
