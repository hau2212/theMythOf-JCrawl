# V_16.21: chức năng cũ nay ở đâu

Mỗi màn được dựng lại trong V_16.21 có một bảng. Cột trái là nút, menu hoặc phím của bản V_16.20, cột phải là chỗ của nó bây giờ.
Không chức năng nào bị bỏ mà không ghi lý do.

## Thu thập, Theo thời gian (`TimePage` thay `HistoryTab`)

| Trước | Bây giờ |
|---|---|
| Thẻ số liệu và bản đồ nhiệt | Mỗi lần gọi là một dòng, kết quả từng vai trò ở chú giải của ô |
| Kiểu xem ma trận | Phân quyền, Ma trận |
| Kiểu xem chữ | Thao tác, Chép báo cáo dạng chữ |
| Độ phủ | Dự án, Tổng quan |
| Cây ở bên trái | Thu thập, Theo nhánh |
| Nút Tải lại | Bỏ: bảng tự cập nhật khi có lần gọi mới |

## Hộp việc, Lỗi (`BugsPage` thay `BugsTab`)

| Trước | Bây giờ |
|---|---|
| Thẻ đếm theo mức | Chip mức độ có số, bấm để lọc |
| Ô chọn Loại, Mức, Trạng thái | Menu "Loại", chip mức, menu "Tình trạng" |
| Nút Sửa, Xóa, Mở API | Khung dưới, phím F2, Delete, Enter, và chuột phải |
| Xuất Excel, xuất JSON | Nút "Xuất" |
| Dòng hướng dẫn | Màn trống có câu hướng dẫn và nút "Đánh dấu lỗi..." |
| Hỏi lại trước khi xóa | Xóa ngay, có nút Hoàn tác |

## Hộp việc, Cần xử lý (`PlacesPage` thay `AuditTab`)

| Trước | Bây giờ |
|---|---|
| Tab "Chờ xác nhận" | "Xếp chỗ", có gợi ý nhánh cho từng API |
| Tab "Lần bắt trùng" | "Bắt trùng", gom theo API |
| Tab "Giữ chỗ" | "Giữ chỗ" |
| Tab "Lịch sử chỗ" | "Lịch sử chỗ" |
| Giữ chỗ hiện tại, Giữ thêm | Enter hoặc nút xanh ("Đúng chỗ", "Giữ thêm lần này") |
| Về nơi vừa gặp | Khung chi tiết, và F2 |
| Path khác | "Chuyển nhánh..." (F2) |
| Không giữ | "Ẩn", hoàn tác được |
| Đặt làm gốc, Về cạnh bản gốc | "Đặt làm bản gốc" ở thanh dưới, "Đưa về cạnh bản gốc" ở khung chi tiết |
| Chỉ giữ bản gốc | "Chỉ giữ bản gốc" ở thanh dưới |
| Các lần bắt (hộp thoại) | Bảng "Bắt trùng" gom sẵn mọi lần bắt; chuột phải, "Xem chuỗi các lần bắt..." mở hộp cũ |
| Chép STT và path | Chuột phải, "Chép STT và đường dẫn" |
| Nhãn "Tự tải lại", Quản lý nhãn | Chuột phải, khung chi tiết; "Thao tác, Quản lý nhãn..." |
| Sửa, Thêm, Quên, Cho phép bắt lại (giữ chỗ) | "Đổi nhánh giữ..." (F2), "Thêm chỗ giữ...", "Quên chỗ" (Delete), "Cho bắt lại" |
| Lọc: đang có, chờ, đã xóa | Chip có số |
| Hoàn tác dòng nhật ký, Xóa nhật ký | "Hoàn tác dòng này"; "Thao tác, Xóa lịch sử chỗ..." |
| Bong bóng "các bản" khi bấm nhãn trùng (`DupPopup`) | Bỏ: không nơi nào còn gọi, nhãn trùng mở hộp "Các lần bắt" từ V_12 |

## Thu thập, Bảng API (`ApiTab`, `ApiPane`)

| Trước | Bây giờ |
|---|---|
| Chín nút menu phía trên bảng (Gửi, Chặn, Repeater, Nhánh, Công cụ, ...) | Một nút "Thao tác". Chưa chọn dòng nào: việc của cả trang. Đã chọn: việc của các API đó, "Cả trang" ở cuối |
| Gửi các API đang chọn | Nút cam "Gửi N mục chọn" |
| Gửi: cả nhánh đang chọn | Bấm nhánh ở cây rồi "Thao tác, Gửi các API đang hiện"; hoặc chuột phải vào nhánh |
| Gửi: request chưa gửi, tất cả API, hủy hàng đợi | "Thao tác" |
| Repeater: chọn vai trò, API đang chọn, cả nhánh, cách đặt tên tab | "Mở trong Repeater" (Ctrl+R) khi đã chọn API; phần còn lại ở "Thao tác, Repeater" |
| Nhánh đang chọn: thêm, đổi tên, đổi loại, xóa, chờ duyệt | Chuột phải vào nhánh trong cây, và "Thao tác, Nhánh đang xem" |
| Chặn và gửi lại | "Thao tác, Chặn và gửi lại"; của một API: "Vai trò, chặn, đổi ID" |
| Vai trò đang xem: xem request của tài khoản crawl, tạo lại các dòng vai trò, mở vai trò trong Repeater | Chọn API hoặc vai trò rồi "Thao tác", "Gửi cách khác" và "Đường dẫn và bản cũ" |
| Xuất Excel, báo cáo, ma trận | Nút "Xuất" |
| Lọc: chọn nhiều mức cùng lúc | Chip có số, mỗi lúc một chip: "Cần xem" đã gồm lỗi server và nghi sai phân quyền |
| Lọc: chỉ chờ xác nhận, chỉ trùng | Chip "Chờ xác nhận", "Trùng" |
| Lọc theo nhãn, theo máy | Nút "Lọc", tên bộ lọc hiện ngay trên nút |
| Ghim nhánh ("Chỉ hiện nhánh này") | Bấm nhánh ở cây; dòng "Đang xem nhánh ..." có "Xem cả N API". Chọn được nhiều nhánh (Ctrl) |
| Tab "Danh sách nhánh" cạnh cây | Bỏ: cây ghi sẵn số API của từng nhánh, đổi tên bằng chuột phải |
| Khung "API vừa bắt" | Bỏ: bấm tên cột "Giờ", hoặc trang Theo thời gian |
| Thanh làm việc (WorkBar) phía trên cây | Bỏ ở trang này: thanh trên cùng đã có nhánh đích và nút thêm nhánh |
| Dải nút các vai trò | Bảng "Theo vai trò" ở khung dưới, mỗi vai trò một dòng |
| "Thanh chi tiết đầy đủ" | Bỏ: khung dưới chỉ còn một thanh, thiếu chỗ thì nút rút còn icon |
| Bảng kết quả từng vai trò | "Theo vai trò"; thêm cột "Kết quả" và "Nhận xét" viết thành câu |
| Request và response | "Request và response", danh sách vai trò đứng bên trái |
| So với bản gốc | "Khác với lúc crawl": hai bản cạnh nhau, dòng khác được tô |
| Trong Burp history, Bản cũ | Hai mục cùng tên ở khung dưới |
| Lưu sửa, Khôi phục, Format JSON | Trên khung Request |
| Request đang bị giữ: Gửi, Lưu nháp, Hủy request, Hàng chờ | Thanh đỏ của khung dưới, thay cho thanh của API |
| Cột "Cách gửi lại", "Mã Repeater", "Nguồn", "Lần chép", ... | "Cột, Thêm cột". Cột Host, STT, Nhánh tự hiện khi có gì để nói |
| Phím Ctrl+Alt+1, 2, 3, 0, M, H | Giữ nguyên, ghi trong menu "Bố cục" |
| Bấm hai lần vào một dòng | Mở khung dưới (Enter cũng vậy); sửa STT hoặc nhánh ngay trong ô bằng F2 |

## Phân quyền, Ma trận (`MatrixPage`, `MatrixFoot`, `ExpectedForm` thay `AccessMatrixTab`)

| Trước | Bây giờ |
|---|---|
| Nút "Crawl bằng" | "Thao tác, Crawl bằng", hoặc chuột phải vào tên vai trò ở đầu cột |
| Nút "Tính lại" | Bỏ: bảng tự tính lại khi có gì đổi. Vẫn bấm được F5 hoặc "Thao tác, Tính lại" |
| Gửi các vai trò chưa gửi | Nút cam, ghi sẵn số request sẽ gửi |
| Ô chọn "Chỉ hiện Nghi BAC / Vi phạm" | Chip "Cần xem" có số |
| Quyền mong đợi (sửa ở ba hộp nhỏ) | Nút "Quyền mong đợi" có số luật, mở một hộp duy nhất. Lưu ngay khi sửa, hoàn tác được. Có trong Ctrl+K |
| Xuất test case ra Excel, JSON | Nút "Xuất" |
| Đánh dấu lỗi, lời giải thích của một ô | Khung ngay dưới bảng, nói về đúng ô đang bôi |
| Đẩy lên server | Đã chọn API: chuột phải. Chưa chọn: "Thao tác", tính cho các API đang hiện |
| Ba hàng chú thích màu | Bỏ: ô ghi thẳng bằng chữ, khung dưới nói rõ hơn |
| Cột "Nhánh" | Màu nhánh ở mép trái; cột Nhánh tự hiện khi màn đủ rộng |
| Cột "Thấy bởi" | Câu "Thấy khi crawl bằng ..." ở khung dưới; dưới tên vai trò ghi "thấy N API" |
| Dòng tổng kết phía trên | Dòng cuối trang |
| Cuộn ngang mất cột đường dẫn | Hai cột đầu đứng yên khi cuộn ngang |
