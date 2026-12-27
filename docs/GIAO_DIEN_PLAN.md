# Kế hoạch thiết kế lại toàn bộ giao diện

**Trạng thái: đã làm xong, còn thử trong Burp thật.** V_16.13 đến V_16.22 đã xong (thanh trên, cây, menu, Đối chiếu, khu vực Dự án, khung hộp thoại, mọi file xuất, bảng Excel trên web, các trang và hộp thoại còn lại, bản web, phần Chặn). V_16.23 làm lại Theo nhánh, thanh trên và khung đối chiếu: xem [V16_23_PLAN.md](V16_23_PLAN.md). Đi cùng [V16_13_PLAN.md](V16_13_PLAN.md) (mục N trỏ về đây)
và [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md) (bản web, phần Server).
Danh mục từng file, hộp thoại, menu và từng chỗ sai chữ: [GIAO_DIEN_DANH_MUC.md](GIAO_DIEN_DANH_MUC.md).
Hình mẫu: `docs/mockups/giao_dien/`, mọi dữ liệu trong hình đều là dữ liệu giả.

## 1. Yêu cầu (23/12/2026)

- Giao diện phải giống các hình đã đề xuất: rõ ràng, dễ nhìn.
- Xem lại toàn bộ, từng phần, từng dấu chấm dấu phẩy, thiết kế lại hết, không sót.
- Kiểm lỗi trước khi sửa và sau khi sửa, tới khi không còn.
- Phần Excel quan trọng nhất: dễ hiểu, dễ thao tác, dễ quản lý, mà vẫn chi tiết.

## 2. Kết quả soi V_16.12

Tôi chạy extension ngoài Burp với dữ liệu giả, chụp 115 hình (33 trang, 56 hộp thoại kể cả từng tab, 26 menu), xem bằng mắt và cho máy
đo. Bản web WCrawl soi riêng, kết quả ở [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md). Chưa soi: các chỗ chỉ có trong Burp thật (khung request / response của
Burp, giữ request thật).

### 2.1. Số đo làm mốc

| Loại lỗi máy đo được | Sáng, 1440 x 860 | Tối | Hẹp 1100 x 700 (chỉ trang) | Chưa có dữ liệu (chỉ trang) |
|---|---|---|---|---|
| Chữ quá mờ (dưới 4,5:1) | 595 | 616 | 332 | 352 |
| Chữ bị cắt | 95 | 95 | 10 | 69 |
| Nút cùng hàng cao thấp khác nhau | 29 | 29 | 13 | 11 |
| Phải cuộn ngang | 20 | 20 | 15 | 5 |
| Tiêu đề cột bị cắt | 17 | 21 | 41 | 16 |
| Tràn ra ngoài khung | 8 | 8 | 2 | 5 |
| Khung bị bẹp | 5 | 5 | 0 | 2 |
| Ô trong bảng bị cắt | 4 | 4 | 6 | 0 |
| Đè lên nhau | 2 | 2 | 4 | 0 |
| Ô nhập quá hẹp | 2 | 2 | 1 | 0 |

Số lớn nhưng ít nguyên nhân:

- Chữ mờ gần như do **một dòng**: `Theme.java:297` đặt chữ phụ chỉ cần 3,3:1.
- 33 trong 95 chỗ cắt chữ là **một chỗ**: tên nhánh đích ở thanh trên, cần 99 px mà chỉ có 75 px, lặp ở mọi trang.
- Nút cao thấp lệch nhau vì nút chính cao 24 px còn nút thường 26 px.
- Trang Cài đặt góp hơn 40 chỗ cắt chữ vì cột tên quá hẹp.

### 2.2. Lỗi thật, làm khó thao tác

| # | Chỗ | Lỗi |
|---|---|---|
| B1 | Hàng chờ (`ProxyInterceptDialog.java:447, 464`) | Ở cỡ mở sẵn 1060 x 640, ô "Gửi xong đẩy luôn..." **đè lên** nút "Gửi tất cả" và "Gửi riêng tất cả" |
| B2 | `{...}` Placeholder (`ExcelPlaceholderDialog.java:444-459`) | Ô "Tên" và "Regex" chỉ rộng 25 px, gõ không thấy chữ |
| B3 | Tự đẩy lên server (`AutoPushDialog.java:36-71`) | Ô "Path" và "Trừ" bẹp thành một vạch |
| B4 | Loại node (`NodeTypeManagerDialog`) | Chữ đè lên nút chọn, phần xem trước bị cắt |
| B5 | Cài đặt | Hàng bị cắt nửa, nút cuối bị cụt, tên tùy chọn thành "Kiểu n...", "Cỡ c..." |
| B6 | Excel (`ExcelTab.java:664`) | Cùng 20/26 mà chỗ ghi 76%, chỗ ghi 77% (một chỗ cắt số lẻ, chỗ khác làm tròn) |
| B7 | "Ngoài danh sách" | Hai màn ra hai số khác nhau (2 và 3) |
| B8 | Số việc chờ | Thanh trái đếm mọi loại việc (9 rồi 18), thanh trên chỉ đếm việc xếp chỗ và trùng (7); hai số cạnh nhau, không nói đếm gì |
| B9 | Hỏi đáp | Hạn trả lời gợi ý `yyyy-mm-dd` nhưng gõ gì cũng nhận |
| B10 | Tìm nhanh (Ctrl+K) | Gõ "xuất" ra 0 kết quả: không có lệnh xuất nào; không tìm thấy thì hiện khung trắng |
| B11 | Chọn một API trên cây | Cây tự cuộn ngang, cắt tên nhánh |
| B12 | Mọi hộp hỏi và chọn file | Nút còn tiếng Anh: OK, Cancel, Open, Look In |
| B13 | Từ "server" | Có chỗ là site đang test ("Gửi lên server" ở Hàng chờ), có chỗ là server theo dõi. Bấm nhầm là gửi thật |

Các lỗi đã ghi ở mục O1 của kế hoạch chính (chỉ sai chỗ mở, chữ "Bảo vệ round: BẬT", header lạ, địa chỉ mẫu trông như thật) không
lặp lại ở đây. Thêm cho O1.7: `ProjectOverview.java:135, 188` lấy tên người thật làm ví dụ.

### 2.3. Chữ và dấu câu

Quét 6.616 chuỗi tiếng Việt trong 166 file. Danh sách từng dòng nằm trong danh mục.

| Loại | Số chỗ | Sửa thành |
|---|---|---|
| Lặp từ ("nhánh nhánh") | 2 | Bỏ một từ |
| Cách trước dấu câu ("Thành viên : ") | 11 | "Thành viên: " |
| Dấu cộng gõ tay trong nút đã có icon cộng | 13 | Bỏ dấu gõ tay |
| Hai dấu cách để căn | 35 | Căn bằng bố cục, không bằng dấu cách |
| Dấu chấm than | 8 | Dấu chấm |
| Gạch dài | 86 | Dấu phẩy, dấu hai chấm hoặc tách câu |
| Mũi tên gõ `->` | 68 | `>` cho đường dẫn, "thành" cho thay đổi |
| Viết hoa cả chữ để nhấn | 56 | Chữ thường, in đậm nếu cần |
| "Vd", "VD", "vd" | 35 | "Ví dụ" |

## 3. Luật giao diện

Bổ sung cho 8 luật ở mục N1, áp dụng cho mọi màn.

### 3.1. Kích thước và chữ

| Thứ | Quy định |
|---|---|
| Nút, ô nhập, ô chọn | Cao 30 px, cùng một hàng thì bằng nhau |
| Thanh trên / hàng trang / hàng lọc | 44 / 46 / 44 px, mỗi loại đúng một hàng |
| Dòng bảng | 30 px; dòng có hai hàng chữ 44 px hoặc 58 px |
| Khoảng cách | 4, 8, 12, 16 px |
| Cỡ chữ | Thường 13, phụ 12, tiêu đề trang 14,5; không nhỏ hơn 12. Đi theo cỡ chữ của Burp |
| Đậm | Chỉ cho tiêu đề, số chính và tên đang chọn |
| Font | Be Vietnam Pro; path, request, response dùng JetBrains Mono |

### 3.2. Màu nói lên điều gì

| Màu | Nghĩa duy nhất |
|---|---|
| Cam đậm | Gửi thật tới site |
| Xanh dương | Việc chính không đụng site, và mục đang chọn |
| Đỏ | Lỗi, cần xem, xóa hẳn |
| Xanh lá | Đã xong, gọi được |
| Vàng nâu | Đang chờ, cần chú ý |
| Tím | Trùng, ngoài file |
| Xám | Chưa làm, bị chặn đúng |

- Mọi chữ đạt ít nhất **4,5:1** trên nền thật của nó, cả sáng và tối.
- Nút cam ở các hình trước (`#ea580c`, chữ trắng) chỉ đạt 3,6:1, nên từ đây dùng cam đậm hơn (`#c2410c`). Đó là khác biệt duy nhất về màu
  so với bộ hình đã duyệt.
- Không chỉ dùng màu: luôn kèm chữ hoặc hình (chấm đặc, chấm rỗng).

### 3.3. Mỗi màn có đủ 5 trạng thái

![Các trạng thái](images/gd_excel_trang_thai.png)

1. **Chưa có gì**: một câu nói phải làm gì, một nút chính.
2. **Đang chạy**: có tiến độ thật và nút Dừng; việc dưới nửa giây thì không hiện gì.
3. **Có dữ liệu**.
4. **Lọc ra rỗng**: nói rõ đang lọc gì, nút Bỏ lọc.
5. **Lỗi**: chuyện gì, vì sao, làm gì tiếp. Không mất phần đang làm dở.

### 3.4. Bàn phím

Ctrl+F vào ô tìm của màn, mũi tên lên xuống đổi dòng, Enter mở, F2 sửa ô, Delete bỏ, Ctrl+Z hoàn tác, Ctrl+C chép ô hoặc dòng, Esc đóng,
Enter bấm nút chính (trong ô nhiều dòng thì Ctrl+Enter). Nút gửi thật và xóa hẳn không bấm được bằng Enter khi vừa mở hộp. Ô đang đứng luôn có viền thấy được. Phím nào Burp đang dùng thì không lấy.

### 3.5. Một thứ một tên

| Dùng | Bỏ |
|---|---|
| **site** (web đang test) | server, host khi ý là site |
| **server theo dõi** (nói ngắn: server, chỉ trong khu Server và Đẩy) | tracking, server tracking |
| **Gửi** tới site, **Đẩy** lên server, **Mở trong** Repeater / Logger++ | Forward, Push, Bắn, Gửi lên server |
| Chép | Copy |
| Luật | Rule |
| Phiên đăng nhập | Session |
| Nhãn | Tag |
| Trùng | Đúp, lặp, duplicate |
| Tải lại | Refresh, REFRESH, Làm mới |
| Hủy request | Drop |
| Tài khoản web, người làm | Account, đồng đội (khi ý là người làm) |
| Đã gọi, Chưa gọi, Bị chặn, Lỗi, Đang làm, Không test | Done, Missing, Denied, Error, Doing, OOS |
| Nội dung ghi trong nút: động từ + vật ("Đẩy 5 request") | OK, Xác nhận, Đồng ý |

Giữ tiếng Anh cho từ của nghề: API, request, response, header, cookie, token, Method, Path, Status, workspace, round. Chữ trong **file
xuất** đi theo ngôn ngữ chọn cho file, không theo bảng này.

## 4. Phần Excel

### 4.1. Đang vướng gì

![Hiện tại](images/gd_truoc_excel.png)

1. Bốn lớp điều hướng: thanh trái, rồi Excel / Server / Đẩy, rồi 4 tab, rồi 2 nút chọn. Mỗi lớp một kiểu.
2. Cùng một danh sách API mà có **hai bảng ở hai chỗ**, mỗi bảng thiếu một nửa thông tin và cho số khác nhau.
3. Công cụ chiếm tới 4 hàng trước khi thấy dữ liệu. Nút xanh to nhất lại là "Làm chung", không phải việc làm hằng ngày.
4. Chữ trong ô là "Done", "Missing", "Denied"; phải đọc dòng ghi chú dưới cùng mới hiểu.
5. Hỏi đáp phải mở hộp thoại từng câu; bảng có mã "QA-DE..." bị cắt và không giúp gì.
6. "Báo cáo & Xuất" chỉ là một cột nút dài ngắn khác nhau, bấm rồi mới biết ra file gì.

### 4.2. Đường đi mới

Thanh trái giữ 5 mục như cũ. Trong **Dự án** chỉ còn **một hàng trang**:

`Tổng quan` · `Danh sách API` · `Hỏi đáp` · `Khách hàng` · `Xuất file` · `Server` · `Đẩy lên server`

Từ bất cứ đâu tới một câu hỏi, một dòng Excel hay một nút xuất: tối đa **2 lần bấm** (hiện là 3 đến 5). Mỗi trang nhớ bộ lọc, cột, dòng đang
chọn; chuyển qua lại không mất chỗ.

### 4.3. E2. Danh sách API

![Danh sách API](images/gd_excel_danh_sach.png)

**Một bảng, ba góc nhìn.** Bấm góc nhìn chỉ đổi cột và bộ lọc, không đổi dữ liệu, không mất dòng đang chọn:

- *Tiến độ*: mỗi tài khoản web một cột, thanh tiến độ nằm ngay trên đầu cột.
- *So với file*: từng dòng của file chuẩn, đã gặp ở đâu, mấy lần.
- *Phân quyền*: tài khoản nào gọi được cái không nên gọi.

![So với file](images/gd_excel_so_voi_file.png)

| Phần | Cách hoạt động |
|---|---|
| Chip lọc | Bấm để lọc, bấm lại để bỏ. Số trên chip luôn khớp số dòng hiện ra. Chip bằng 0 thì ẩn, trừ chip đang chọn |
| Nhóm | Theo nhánh (mặc định, cùng màu với cây), theo thứ tự trong file, theo người làm, không nhóm |
| Ô tài khoản | Chấm màu + chữ + tên người làm. Bấm đúp hoặc F2 để đặt tay: Đã gọi, Đang làm, Không test, Về tự động. Ô đặt tay có dấu riêng |
| Chọn nhiều dòng | Đặt trạng thái, giao người làm, ghi chú, gắn nhãn, tạo câu hỏi, xuất phần đang chọn |
| Sửa nhanh | STT (khi không có file), ghi chú, tên chức năng: sửa thẳng trong ô, tự lưu, Ctrl+Z về như trước |
| Khung bên phải | Mọi thứ của dòng đang chọn: từng tài khoản, các lần gặp, hỏi đáp, lỗi, ghi chú. Đóng được, nhớ độ rộng |
| Dòng sai trong file | Nằm trên cùng, có sẵn cách sửa ("Sửa thành GET", "Đổi thành 25"). Chỉ sửa trong JCrawl, **không ghi vào file gốc** |
| Chưa có file | Vẫn dùng bình thường, STT là thứ tự tìm thấy (mục D). Nạp file sau thì tự ghép, số cũ giữ ở cột riêng |
| Cuộn | STT, Method, Path đứng yên khi cuộn ngang |
| Chép | Ctrl+C chép dạng bảng, dán thẳng vào Excel được |

Con số chỉ tính ở **một hàm** (`CoverageStats`), mọi màn lấy từ đó, nên không còn 76% chỗ này, 77% chỗ kia.

![Nạp file và chọn cột](images/gd_excel_hop_thoai.png)

**Nạp file chuẩn**: chọn file là thấy ngay JCrawl hiểu cột nào là gì, bao nhiêu dòng khớp, dòng nào sai, rồi mới bấm Nạp. Nạp lại cùng
file thì hiện phần khác: thêm mấy dòng, bớt mấy dòng, đổi mấy dòng.

### 4.4. E3. Hỏi đáp

![Hỏi đáp](images/gd_excel_hoi_dap.png)

- Trái là danh sách, phải là nội dung. Mũi tên để sang câu khác. Không còn hộp thoại dài.
- Đánh số "Câu 1, Câu 2" cho người đọc; mã `QA-...` vẫn giữ bên trong để ghép câu trả lời, xem được trong chi tiết.
- Hạn trả lời: gõ `30/12/2026` hoặc chọn trên lịch, sai thì báo ngay dưới ô. Quá hạn thì chip đỏ.
- Ảnh: dán Ctrl+V, kéo thả file, kéo đổi thứ tự, sửa chú thích ngay dưới ảnh.
- "Trao đổi" tách rõ *Nội bộ* và *Khách thấy*. Mặc định luôn là Nội bộ.
- "Xem như khách sẽ thấy": hiện đúng phần khách nhận, để không lỡ gửi thông tin nội bộ.
- Mở từ cây, Bảng API, Danh sách API đều về đúng trang này, đúng câu đó.

### 4.5. E4. Khách hàng

![Khách hàng](images/gd_excel_khach_hang.png)

| Bước | Trên màn | Nút chính |
|---|---|---|
| 1. Soạn và duyệt | Các câu chưa gửi, bỏ bớt được, xem trước như khách thấy | Duyệt và tạo file |
| 2. Đã gửi | File đã tạo, ngày gửi, gửi cách nào (mail, link) | Đánh dấu đã gửi |
| 3. Khách trả lời | Tự thấy file mới trong thư mục, hoặc chọn file khách gửi mail | Đọc file khách |
| 4. Nhận câu trả lời | Từng câu: hỏi, trả lời, sau khi nhận sẽ thành gì. Câu khách hỏi lại hoặc bỏ trống không chọn sẵn | Nhận N câu đã chọn |

- Nhận nhầm thì Hoàn tác được. File khách thiếu cột hoặc sửa mã: báo đúng dòng nào không ghép được, cho ghép tay.
- Câu chưa trả lời tự vào danh sách gợi ý của vòng sau.

### 4.6. E5. Xuất file

![Xuất file](images/gd_excel_xuat_file.png)

- Trái: chọn loại file, chia theo người nhận (khách, nội bộ, công cụ khác). Phải: lựa chọn và **xem trước bằng dữ liệu thật**.
- "Duyệt và xuất file" mở màn duyệt ở mục A6: chọn cột, sửa ô, bỏ dòng, rồi mới ra file. File gửi khách bắt buộc qua bước này.
- "Xuất nhanh như lần trước" chỉ có với file nội bộ.
- Xem trước luôn báo số dòng, cột, ảnh, cỡ file ước lượng và có thấy token, cookie, email không.
- "Đã xuất gần đây": mở lại file, mở thư mục, xuất lại y như vậy.
- Nút xuất ở các màn khác vẫn còn, bấm vào là tới đúng loại file, đúng phần đang chọn.

### 4.7. E1. Tổng quan

![Tổng quan](images/gd_excel_tong_quan.png)

Bốn thẻ: Tài khoản web, File chuẩn, Người và nhóm, Máy khác và bản lưu (mục P). "Việc cần làm" 5 bước chỉ hiện với dự án mới. Đường dẫn thư mục
dài không hiện nữa, thay bằng nút Mở thư mục.

### 4.8. Chức năng cũ nằm ở đâu

Không bỏ chức năng nào của phần Excel, trừ các dòng có ghi.

| Đang ở | Chuyển tới |
|---|---|
| Sổ dự án: lọc, tìm, Làm mới, Cột | Danh sách API (lọc theo người làm nằm trong chip và nhóm) |
| Sổ dự án... (chọn sheet) | Xuất file > Sửa sheet và cột |
| Làm chung | Tổng quan > Người và nhóm |
| Tài khoản web: danh sách, tài khoản tiếp theo, mở, xem của đồng đội, gộp, tách | Tổng quan > Tài khoản web |
| Sao lưu, khôi phục | Tổng quan > Máy khác và bản lưu |
| Chuyển dự án sang thư mục khác, Mở thư mục dự án | Tổng quan > Mở thư mục dự án, menu Workspace |
| Nạp Excel, Chỉ bắt API có trong file, Bỏ danh sách | Danh sách API > Nạp file chuẩn |
| 5 nút lọc và 4 thẻ số của Excel chuẩn | Chip lọc và góc nhìn "So với file" |
| Bảng "các lần đã gặp" ở dưới | Khung bên phải > Đã gặp mấy lần |
| `{...}` Placeholder và Kiểm thử khớp, Gợi ý gộp API | Danh sách API > Thao tác > Cách ghép path (làm lại, vì đang hỏng: B2) |
| Đặt lại bộ đếm lượt gặp, Gửi các API đã bắt trong danh sách | Danh sách API > Thao tác |
| Lấy danh sách hiện tại làm Excel chuẩn | Danh sách API, dải xanh khi chưa có file |
| Xuất báo cáo, Xuất độ phủ, Xuất Q&A, Mở Excel của tôi, Mở thư mục báo cáo | Xuất file |
| Gửi khách hàng, Nhập phản hồi | Khách hàng |
| Đồng đội (cũ), Phòng LAN | Bỏ nếu nhóm không dùng (câu hỏi 14) |
| Hướng dẫn đối chiếu | Dấu hỏi nhỏ cạnh tên trang |

### 4.9. Khi dữ liệu lớn

- Đích: 3.000 dòng, 5 tài khoản. Lọc và đổi góc nhìn dưới 200 ms, nạp file dưới 3 giây, không đứng giao diện.
- Đọc file, tính số, dựng xem trước chạy ở luồng nền có tên `JCrawl-...`, dừng được. Xem trước chỉ dựng 50 dòng đầu.
- Đây là đích, **chưa đo**. Đo ở bước đầu của V_16.17 trước khi chốt cách làm.

## 5. Các màn còn lại

| Mã | Màn | Đang vướng | Thiết kế mới |
|---|---|---|---|
| S1 | Thanh trên, thanh trái, Tìm nhanh, menu | Tên nhánh đích bị cắt ở mọi trang; hai số "cần xử lý"; Tìm nhanh thiếu lệnh | Mục I của kế hoạch chính. Một số "cần xử lý". Mọi nút của extension đều tìm được bằng Ctrl+K, gõ không dấu |
| S2 | Theo nhánh (cây) | Cây tự cuộn ngang; menu API và menu nhánh giống hệt nhau | Mục G, H, K, L. Menu theo đúng thứ đang bấm |
| S3 | Theo thời gian | 8 thẻ số, nhánh trống vẫn chiếm chỗ, chữ "Refresh", "Bypass" | Đọc như nhật ký, mới nhất ở trên |
| S4 | Bảng API | Hai tab nhánh giống nhau; 14 menu; chữ API lặp ("API API 18") | Cây để lọc, bảng để tìm, một khung dưới |
| S5 | Ma trận | 5 nút, chú thích 3 hàng, 6 tiêu đề cột bị cắt | Hình ở mục N. Tiêu đề cột đủ chữ, cột đầu đứng yên khi cuộn |
| S6 | Vai trò | Nút "Lưu" dễ quên, nhãn 3 chữ (ADM, STF), phiên hết hạn phải bấm mới biết | Tự lưu, chữ đủ nghĩa, cột Phiên |
| S7 | Đang chờ | Hiện cả mục bằng 0 | Hình ở mục N |
| S8 | Cần xử lý | Hai cụm nút giống nhau, ngày bị cắt | Làm lần lượt, xong một việc tự sang việc kế |
| S9 | Lỗi | 7 thẻ mức độ đều bằng 0 | Chỉ hiện mức đang có |
| S10 | Server | Bảng tự làm, 6 cột bị cắt, đoạn chữ viết hoa; Burp đứng khi round lớn | Bảng chung, 4 tab; xem mục 5 của [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md) |
| S11 | Đẩy lên server | Hai nút cho hai đường đi, không rõ khác gì | Chọn đường đi trước, rồi một nút |
| S12 | Cài đặt | Hơn 40 chỗ cắt chữ | Danh mục bên trái, hình ở mục N |
| S13 | Nhật ký, tự kiểm tra, báo lỗi | Câu hướng dẫn bị cắt, thuật ngữ kỹ thuật | Trong Cài đặt > Hỗ trợ |
| S14 | Chặn | 3 hộp, 6 tab cho một việc; nút đè nhau | Hàng chờ và một trang Cài đặt > Chặn |
| S15 | Hộp thoại về nhánh | 7 hộp, mỗi hộp một kiểu | Mục M và khung chung |
| S16 | Gửi, soạn request | "Thứ tự ưu tiên: cờ Enabled..." | Một hộp Gửi: gửi cái gì, bằng ai, bao nhiêu request |
| S17 | Chuột phải trong Burp | 7 dòng dài, viết hoa | Mục J |
| S18 | Bản web (beta) | Từ khác extension; cột vai trò bị khuất; nhiều chữ dưới 12 px | [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md): chỉnh lại và thêm bảng Excel, so vai trò, đặt tên, sửa ảnh |
| S19 | Đối chiếu (mới) | Chưa có; nút cũ ở trang Server gửi lại tới site và báo nhầm số | [DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md): chọn host, nhóm theo việc, khung bằng chứng |

### Hàng chờ (S14)

![Hàng chờ](images/gd_hang_cho.png)

Nút ghi rõ số request sẽ bị tác động, nên không cần cặp nút "tất cả". Gửi là màu cam. Mỗi dòng có đồng hồ đếm ngược. Hết giờ thì vẫn xử lý đúng như hiện nay.

### Chặn (S14)

![Chặn](images/gd_chan.png)

"Chặn & gửi lại" còn phần gửi lại (cách thay ID, kho ID, kiểm tra trước): chuyển sang Cài đặt > Gửi request, vì đó là chuyện lúc gửi, không
phải lúc chặn. Phần này làm **sau cùng**, vì sai là lọt request chưa duyệt.

### Bảng API (S4)

![Bảng API](images/gd_bang_api.png)

### Vai trò (S6)

![Vai trò](images/gd_vai_tro.png)

### Đẩy lên server (S11)

![Đẩy lên server](images/gd_day_len_server.png)

### Theo thời gian, Cần xử lý, Lỗi, Server (S3, S8, S9, S10)

![Các màn còn lại](images/gd_man_con_lai.png)

## 6. Hộp thoại, menu, thông báo

![Khung hộp thoại](images/gd_khung_hop_thoai.png)

- 28 hộp tự dựng và 89 chỗ `JOptionPane` chuyển hết về một khung `ui/kit/Dlg`. Chọn file (23 chỗ) đi qua một hàm chung, nút tiếng Việt, nhớ thư mục gần nhất.
- Tiêu đề cửa sổ trùng với việc đang làm, không ghi số bản hay tên kỹ thuật.
- Hoàn tác được thì làm luôn rồi hiện nút Hoàn tác. Chỉ hỏi trước khi gửi thật, xóa hẳn, hoặc ghi lên server.
- Hộp nào cũng: Esc để đóng, Enter cho nút chính (theo 3.4), có ô đang đứng sẵn, mở vừa trong màn hình 1366 x 768, nhớ cỡ.
- Đang nhập dở mà đóng: giữ nháp, mở lại còn nguyên.
- Menu: tối đa 12 dòng, một lớp menu con, không ghép tên API hay nhánh vào dòng, mờ thì có lý do khi rê chuột.

## 7. Kiểm trước và sau

Mục tiêu: các loại lỗi ở bảng 2.1 về **0** trong phạm vi soi, và không quay lại. Không ai hứa được phần mềm hết sạch lỗi, nên phần này nói rõ máy kiểm gì,
người kiểm gì.

### 7.1. Trước khi sửa một màn

1. Chạy `docs/mockups/giao_dien/soi/soi.sh <thư mục>`: chụp lại và đếm lỗi, khoảng một phút.
2. Ghi lại mọi chức năng của màn (nút, menu, phím) vào bảng "chỗ cũ, chỗ mới". Thiếu dòng nào là chưa được sửa.
3. Viết test cho hành vi đang đúng, chạy thấy xanh rồi mới đổi giao diện.

### 7.2. Sau khi sửa

| Lớp | Kiểm gì | Cách |
|---|---|---|
| 1. Luật chữ | 9 loại ở bảng 2.3 và từ đã bỏ ở 3.5 | Test đọc code, chạy ở mọi lần build |
| 2. Không sót | File giao diện nào cũng thuộc một màn; chức năng cũ nào cũng còn đường tới | `danh_muc.py` và bảng chỗ cũ, chỗ mới viết thành test |
| 3. Bố cục | 10 loại ở bảng 2.1 | `soi.sh`: sáng, tối, hẹp, rộng, cỡ chữ 100% và 120%, trống, 3.000 dòng, tên rất dài |
| 4. Thao tác | Lọc, sửa ô, hoàn tác, chọn nhiều, Esc, Ctrl+Enter | Test Swing với cầu nối giả |
| 5. Số liệu | Cùng một con số ở mọi màn bằng nhau | Test so các màn trên cùng dữ liệu |
| 6. Mắt người | Hình trước và sau đặt cạnh nhau cho từng màn | Tôi xem hết, gửi bạn hình trước khi phát hành |
| 7. Burp thật | Hàng chờ, khung request của Burp, đổi sáng tối, gỡ extension | Bạn chạy `BURP_CHECKLIST.md`; test không thay được |

- **Chỉ được giảm**: số lỗi mỗi màn lưu thành mốc. Bản sau có màn nào tăng thì build đỏ. Màn làm xong thì mốc là 0.
- Lớp 3 cần màn hình ảo nên là một bước riêng trong CI, chạy song song, đích dưới 2 phút.
- Ngoại lệ (ví dụ path rất dài phải rút gọn) phải khai báo từng chỗ kèm lý do và có chú thích đầy đủ khi rê chuột.

## 8. Thứ tự làm

Khớp với 9 bản của kế hoạch chính.

| Bản | Phần giao diện | Xong khi |
|---|---|---|
| V_16.13 | Phần rẻ mà lợi nhiều, đi kèm bản sửa lỗi mất dữ liệu: chữ mờ, B1 đến B4, B6, B12, B13; đưa công cụ soi vào CI | Chữ mờ = 0, đè nhau = 0, ô nhập hẹp = 0 |
| V_16.14 | Hộp bôi đen `{id}`, tab "Trong Burp history", cột "Số lần" ([NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md)) | Bấm thử đủ 40 bước; không chữ cắt, chữ mờ |
| V_16.15 | S1, S2, S15 (thanh trên, cây, hộp nhánh), S17; toàn bộ bảng 2.3 | Tên nhánh đích hết bị cắt; B8, B10, B11 xong; luật chữ = 0 |
| V_16.16 | STT (mục D), trang Đối chiếu ([DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md)), dùng khung mới | Không chữ cắt, chữ mờ; tổng các nhóm bằng tổng API |
| V_16.17 | **Excel**: bảng chung, khung hộp thoại, E1, E2, E3, E4; trang Server mới (S10) | Các màn Excel và Server về 0 ở mọi loại lỗi; B7, B9 xong |
| V_16.18 | **Excel**: E5 Xuất file, màn duyệt (A), file Hỏi đáp (B) | File ra giống bản cũ khi chưa chỉnh gì |
| V_16.19 | Bảng Excel trên web (W1), sửa ảnh (W4) | Bấm thử đủ thao tác, file ra giống hệt bảng |
| V_16.20 | Mọi nút xuất còn lại, file tổng (C) | |
| V_16.21 | S3 đến S9, S11 đến S13, S16, S18, dọn code thừa (O2, O3 trừ O3.3 và O3.4); W2, W3 trên web | Mọi trang về 0; B5 xong |
| V_16.22 | S14 Chặn (O3.3, O3.4) | Test giữ request xanh và bạn đã thử trong Burp thật |

Muốn thấy Excel sớm hơn thì đổi chỗ V_16.16 với V_16.17 được; STT khi đó hiện như bây giờ thêm một bản.

## 9. Test

- `V1613ContrastTest`: chữ phụ, chữ trên nút, chữ trên dòng đang chọn đạt 4,5:1 ở mọi giao diện sáng, tối.
- `V1615WordingTest`: 9 luật chữ, từ đã bỏ; chạy trên mọi chuỗi giao diện.
- `V1613HeldQueueLayoutTest`: hàng chờ ở 1060 x 640 và 900 x 560 không nút nào đè nhau.
- `V1613VietnameseButtonsTest`: hộp hỏi và chọn file không còn nút tiếng Anh.
- `V1617ScreenMapTest`: file giao diện nào cũng thuộc một màn; mỗi chức năng cũ của Excel còn đường tới.
- `V1617ApiListViewsTest`: đổi góc nhìn giữ dòng chọn; chip khớp số dòng; nhóm, sửa ô, hoàn tác, nhiều dòng.
- `V1617SameNumbersTest`: tiến độ, ngoài file, cần xử lý bằng nhau ở mọi màn.
- `V1617BaselineImportTest`: đoán cột, dòng sai, nạp lại thấy phần khác, không ghi vào file gốc.
- `V1617QaPageTest`: hạn sai thì báo; Nội bộ không bao giờ vào phần khách thấy; chuyển câu không mất chữ đang gõ.
- `V1617ClientStepsTest`: 4 bước, nút chính đúng bước, nhận rồi hoàn tác, file khách hỏng thì chỉ đúng dòng.
- `V1617DialogTest`: Esc, Enter, vừa 1366 x 768 cho mọi hộp thoại; nút gửi thật và xóa hẳn không đứng sẵn.
- `V1622GateUiTest`: sau khi gộp, mọi luật chặn cũ cho cùng kết quả với cùng request.

## 10. Rủi ro và chỗ chưa chắc

- Hình mẫu vẽ bằng HTML. Bản Swing sẽ giống về bố cục, màu, chữ, nhưng bo góc và cách làm mịn chữ có thể khác chút trong Burp.
- Đổi chỗ nhiều nút cùng lúc dễ lạc. Có "Chỗ mới của nút cũ" trong Ctrl+K: gõ tên cũ vẫn ra.
- Bảng nhóm và cột đứng yên không có sẵn trong Swing, phải tự làm; đo tốc độ với 3.000 dòng trước.
- Gộp hai bảng Excel đụng nhiều chỗ dùng chung với Làm chung (Google Sheet). Dữ liệu và cách đồng bộ **giữ nguyên**, chỉ đổi phần hiển thị.
- Phần Chặn liên quan an toàn: để cuối, có test so kết quả cũ mới.
- Công cụ soi đo lỗi bố cục, không đo được "dễ hiểu". Cái đó cần bạn dùng thử và nói lại.

## 11. Câu hỏi cần chốt

Nối tiếp câu 1 đến 18 của kế hoạch chính.

19. Danh sách API gộp thành một bảng ba góc nhìn như hình: đồng ý không?
20. Ô tài khoản trên màn hiện tiếng Việt ("Đã gọi", "Chưa gọi"), file xuất theo ngôn ngữ của file. Hay vẫn muốn thấy "Done / Missing" trên màn?
21. Có cho Excel làm sớm hơn (đổi V_16.17 lên trước V_16.16) không?
22. ~~Bản web WCrawl có còn dùng không~~: **giữ và mở rộng** (23/12/2026), xem [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md).
