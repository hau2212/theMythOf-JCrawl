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
