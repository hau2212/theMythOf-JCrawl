# V_16.23: nút cũ của trang Thu thập nay ở đâu

Trang Theo nhánh trước V_16.23 là một cây chứa cả nhánh lẫn API, phía trên có ba hàng nút, phía dưới có thêm hai hàng nữa. Nay nhánh nằm bên trái, API của nhánh đang chọn
nằm bên phải, và hai hàng nút đóng lại, cần thì bấm mở. Cột trái là nút, hàng hoặc phím của bản V_16.22, cột phải là chỗ của nó bây giờ.
Không chức năng nào bị bỏ mà không ghi lý do.

Mở nhanh từ đâu cũng được: Ctrl K rồi gõ tên việc cần làm.

## Thanh trên cùng (`TopBar`, `PageTools` thay `PageRow`)

Hàng luôn thấy: đang bắt hay không, nhánh đích, kiểu xem, Hiển thị, số API, số việc cần xử lý, tìm nhanh, nút Gửi. Mũi tên ở cuối (hoặc Ctrl Alt B) mở hàng thứ hai; JCrawl nhớ
bạn để mở hay đóng, chung cho cả ba kiểu xem.

| Trước | Bây giờ |
|---|---|
| Bắt: Tắt / Đang bắt | Nút đầu tiên ở hàng luôn thấy, bấm là đổi. Công tắc đủ chữ ở hàng mở ra |
| Gửi vai trò: Không gửi / Tự gửi | Hàng mở ra. Đang bật Tự gửi thì hàng luôn thấy có nút "Tự gửi vai trò" |
| Chặn: bật, tắt, thiết lập | Hàng mở ra. Có request đang đợi thì hàng luôn thấy có nút báo số lượng |
| Nhánh đích, dấu + thêm mục con | Hàng luôn thấy. Bấm tên nhánh để đổi; "Thêm mục con..." nằm trong menu hiện ra |
| Theo nhánh / Theo thời gian / Bảng API (hàng riêng) | Cùng hàng với nhánh đích. Cửa sổ hẹp thì gom thành một nút |
| Gửi mục chọn (hàng riêng) | Cuối hàng luôn thấy, ghi rõ số mục: "Gửi 3 mục" |
| Thao tác | Hàng mở ra; bấm chuột phải vào dòng thì có đúng menu đó |
| Crawl bằng | Hàng mở ra |
| Mở hết, Thu hết | Hàng mở ra, và dưới danh sách nhánh |
| Mở cửa sổ riêng, Xuất, Bố cục và các nút riêng của từng kiểu xem | Hàng mở ra |
| Tên dự án, Menu | Hàng mở ra |
| Thu gọn thanh trên | Mũi tên ở cuối hàng, Ctrl Alt B. Ẩn cả thanh vẫn là Ctrl Alt H |
| Điều hàng mở ra đang nói (chặn, tự gửi, gửi qua đâu) | Thanh trạng thái ở cuối cửa sổ, luôn thấy kể cả khi hàng đó đóng |

## Hàng "Đang làm" (`BranchHead`, `BranchSide` thay `WorkBar`)

| Trước | Bây giờ |
|---|---|
| Đang làm: tên nhánh | Dòng đầu của khung API: tên nhánh, số API. Bấm vào tên nhánh cha để lên một cấp |
| Ẩn phần còn lại | Không cần nữa: bấm một nhánh bên trái là bên phải chỉ có API của nhánh đó |
| Làm xám phần còn lại | Hiển thị > Nhánh không chọn |
| Kèm nhánh con | "Chỉ nhánh này / Cả nhánh con" ở đầu khung API |
| Ghim | Không cần nữa: chọn API bên phải không làm đổi nhánh bên trái |
| Hiện màu tất cả, Esc | "Xem tất cả" ở đầu khung API, dòng "Tất cả nhánh", hoặc Esc ở danh sách nhánh |
| n request chờ duyệt ở nhánh khác | Cùng chỗ, bấm để tới nhánh của request đầu tiên |
| Gửi cả nhánh (chuột phải) | Thêm nút "Gửi cả nhánh" ở đầu khung API. Chuột phải vẫn có |

## Cây (`BranchTree`)

| Trước | Bây giờ |
|---|---|
| Nhánh và API chung một cây | Nhánh bên trái, API bên phải dưới tên nhánh của nó. Danh sách nhánh dùng chung cho Theo nhánh và Bảng API, đổi kiểu xem vẫn giữ nhánh đang chọn |
| Mức khoảng cách Gọn / Vừa / Thoáng trong Cài đặt | Hiển thị: Khít / Vừa / Thoáng, hoặc kéo từng số. Mức cũ tự chuyển sang. Ctrl + lăn chuột đổi độ cao dòng |
| Độ cao dòng riêng của từng bảng | Một số cho danh sách nhánh và mọi bảng |
| Icon của nhánh | Vẽ lại toàn bộ. Hiển thị > Icon của nhánh có 3 kiểu; icon riêng bạn đã đặt vẫn giữ |
| File tĩnh, mỗi file một dòng | Gộp thành "12 file tĩnh", bấm để mở. Tắt ở Hiển thị > File tĩnh |
| Cài đặt > Gom API của nhánh vào một dòng | Bỏ: API không còn nằm lẫn với nhánh con |
| Cài đặt > Gộp nhánh chỉ có một con | Chỉ còn tác dụng ở hộp chọn nhánh, vì danh sách bên trái luôn hiện đủ từng cấp |
| Kéo thả, chọn nhiều, tìm, đổi tên tại chỗ, Ctrl Z, dòng của từng vai trò | Như cũ. Kéo API từ bên phải thả vào nhánh bên trái cũng được |

## Khung request và response (`CallBar`, `HeldBar`, `MessagePair`)

Theo nhánh và Bảng API dùng chung một khung. Hàng nút mở bằng "Thao tác", mở ở kiểu xem này thì kiểu xem kia cũng mở.

| Trước | Bây giờ |
|---|---|
| Gửi ngay, Lưu request, Định dạng JSON, Khôi phục | "Thao tác" ở đầu khung |
| Đánh dấu {id}, Chặn & gửi lại, Soạn request | "Thao tác", bên phải hàng nút. Cửa sổ hẹp thì nằm trong "Khác" |
| Tab Request, Response / Trong Burp history / Bản cũ | Cùng hàng với tên API. Cửa sổ hẹp thì gom vào nút "Xem" |
| Hàng của request đang chờ duyệt | Vẫn luôn thấy, không phải bấm mở: trình duyệt đang đợi |
| Đóng khung chi tiết | Dấu x ở cuối hàng. Bấm hai lần vào một API để mở lại |

## Đối chiếu hai bản (`ComparePane`, `CallPane`, `DiffView`)

| Trước | Bây giờ |
|---|---|
| Bảng Trong Burp history 7 cột, Bản cũ 6 cột | Danh sách hẹp bên trái: giờ, mã, độ dài, tài khoản, đường dẫn. Mỗi dòng nói sẵn **khác bản đang dùng ở đâu**. Rê chuột để đọc đủ |
| Hai khung chữ cuộn riêng | Một khung, dòng giống nhau nằm ngang hàng, cuộn một lần |
| Tìm chỗ khác bằng mắt | Nút lên / xuống, hoặc F7 và Shift F7 |
| Thấy cả phần giống | "Chỉ chỗ khác" gập các dòng giống nhau, bấm để mở. "Tất cả" hiện hết. JCrawl nhớ lựa chọn |
| JSON xếp theo tên trường | Theo đúng thứ tự của bản đang dùng, bản kia xếp theo cho dễ nhìn. Khác mỗi thứ tự thì không tính là khác |
| Ô "Hiện cookie, token" | Bỏ, vì không còn che gì |
| Vai trò: phải bấm con mắt mới thấy giá trị | Thấy ngay. Con mắt nay để che khi cần chụp màn hình |

**Vẫn che như trước:** token server theo dõi và mật khẩu Elastic, trang web WCrawl trên trình duyệt, nhật ký và báo lỗi, file gửi khách, dữ liệu đồng bộ với nhóm.
