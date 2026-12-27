# V_16.23: làm lại trang Theo nhánh

**Trạng thái: đã làm xong, chờ thử trong Burp thật.** Bạn đã chọn ngày 27/12/2026: cây **C. Hai khung**, **Icon 2. Nét**, **Thanh 1**, **Gửi 1**. Phần đối chiếu bạn chưa nhắc nên làm theo đề xuất **So 1**.
Bản này nối tiếp V_16.22_beta.

| Bước | Trạng thái |
|---|---|
| 1. Sửa gốc lỗi vẽ cây và bảng | Xong, có bộ thử `V1623ForeignThemeTest` |
| 2. Kiểu C, icon Nét, bảng Hiển thị, một cách vẽ cho mọi trang | Xong, có bộ thử `V1623OneLookTest` |
| 3. Thanh 1 và Gửi 1 | Xong, có bộ thử `V1623BarsTest` |
| 4. So 1 và bỏ che | Xong, có bộ thử `V1623CallDiffTest`, `V1623CompareTest`, `V1623CallListTest` |
| 5. Giấy tờ, ảnh, build đầy đủ | Xong. Nút nào chuyển đi đâu: [`V16_23_CHO_CU_CHO_MOI.md`](V16_23_CHO_CU_CHO_MOI.md) |

Bản vẽ bấm thử được: thư mục `docs/mockups/v16_23/ve/` (mở file `.dc.html` bằng trình duyệt). Ảnh chụp: `docs/mockups/v16_23/anh/`. Mọi tên, đường dẫn và
giá trị trong bản vẽ là dữ liệu giả.

## 1. Yêu cầu (27/12/2026)

| # | Bạn nói | Làm ở mục |
|---|---|---|
| 1 | Nhìn cây không hiểu nổi, làm lại icon | 3, 4 |
| 2 | Các path name cách xa nhau thêm, tự chỉnh xa gần được | 5 |
| 3 | Request và response trong Burp history khó nhìn, cần dễ đối chiếu | 7 |
| 4 | Không che cookie, không che gì cả, cho toàn extension | 8 |
| 5 | Hàng có nút Gửi ngay chiếm chỗ dọc, thu gọn lại, cần thì bấm mở | 6 |
| 6 | Hàng có nút Bật / Tắt phía trên cũng thu gọn, cần thì bấm mở xuống | 6 |
| 7 | Thiết kế lại cả phần Theo nhánh: dễ nhìn, dễ hiểu, đồng nhất, không lỗi, tiện thao tác | 2, 3 |
| 8 | Tạm thời chỉ plan và nhiều bản vẽ để chọn | cả tài liệu này |
| 9 | Chọn C, icon 2, thanh 1, gửi 1; phải đồng nhất với các trang bên cạnh, thử liên tục, không lỗi | 9, 10 |

Câu gốc của mục 4 là "ko cho cookie ko cho bất cứ thứ gì cả". Tôi hiểu là **không che**, vì hiện giờ hai khung so sánh đang ghi `Cookie: (đang ẩn)`. Nếu bạn
muốn ngược lại, là bỏ hẳn cookie khỏi phần so sánh, thì nói để đổi mục 8.

## 2. Vì sao cây vỡ trong Burp thật

Lỗi này do thiết kế V_16.15 của tôi, không phải do dữ liệu của bạn.

- Mỗi dòng cây có hai nơi cùng quyết định kích thước. `ThemedTree` giữ độ cao dòng và độ thụt, còn `BranchColorPainter` tự tính làn màu và khoảng hở.
- Khi Burp áp giao diện của nó lên extension, cây bị ép về một độ cao cố định khoảng 20 px và mất độ thụt. Làn màu vẫn vẽ theo số cũ, nên vạch màu cắt ngang chữ và dòng bị
  xén.
- `ThemedTree.setRowHeight` nhớ lại **lần gọi cuối cùng, bất kể ai gọi**. Nếu Burp là bên gọi, từ đó về sau cây tự khôi phục số của Burp chứ không phải số của mình.

Kiểm chứng: ép cây về 20 px và thụt 0 ở ngoài Burp cho ra hình giống hệt ảnh bạn gửi. Tôi chưa nhìn thấy được Burp gọi đúng hàm nào, vì ở đây không có Burp thật.
Cách sửa bên dưới không phụ thuộc vào chuyện đó.

**Cách sửa, áp dụng cho mọi kiểu A, B, C, D:**

1. Một nguồn kích thước duy nhất: `ThemedTree.nodeX` cho độ thụt, bộ vẽ dòng cho độ cao. Cả nơi đặt dòng lẫn nơi vẽ đều đọc từ đây.
2. Số của extension đặt qua hàm riêng. Lời gọi từ bên ngoài (giao diện Burp, Look & Feel) bị bỏ qua.
3. Cây dùng bộ vẽ riêng, Burp không thay được. Đổi giao diện sáng / tối chỉ đổi màu.
4. Làm y như vậy cho cây nhỏ ở Bảng API và cho mọi bảng (`ThemedTable` đang có cùng kiểu nhớ lần gọi cuối).

## 3. Chọn kiểu cây

Cả bốn kiểu dùng chung một bộ quy tắc: một độ cao dòng, đường dẫn mờ phần đầu và đậm phần cuối, `{id}` màu cam, cột thẳng hàng, API đang chọn nền xanh, việc cần làm
nằm một cột riêng.

### A. Mục lục

Mỗi nhánh là một tiêu đề ghi đủ đường đi, API nằm phẳng bên dưới. Cuộn tới đâu tiêu đề dính ở đầu bảng tới đó.

![A](mockups/v16_23/anh/Main.png)

### B. Cây mảnh

Vẫn là cây như bạn quen, bỏ hết mảng màu. Chỉ còn đường kẻ mảnh chỉ cấp và màu nằm trong icon.

![B](mockups/v16_23/anh/KieuB.png)

### C. Hai khung

Cây nhánh đứng yên bên trái, bấm nhánh nào thì API của nhánh đó hiện bên phải. Nút **Chỉ nhánh này / Cả nhánh con** quyết định có kèm nhánh bên trong hay không.

![C](mockups/v16_23/anh/KieuC.png)

### D. Khối màu

Mỗi cụm chức năng là một khối có màu riêng, nhánh con nằm trong khối.

![D](mockups/v16_23/anh/KieuD.png)

### So bốn kiểu

| | A. Mục lục | B. Cây mảnh | C. Hai khung | D. Khối màu |
|---|---|---|---|---|
| Biết API thuộc nhánh nào | Đọc tiêu đề | Lần theo đường kẻ | Nhìn nhánh đang chọn | Nhìn khối màu |
| Nhánh sâu 5 cấp trở lên | Không thụt thêm, tiêu đề dài ra | Thụt dần sang phải | Chỉ khung trái thụt | Thụt trong khối |
| Nhìn nhiều nhánh cùng lúc | Tốt | Tốt | Phải bấm nhánh cha | Tốt |
| Vài trăm API | Cuộn dài | Cuộn dài | Cuộn ngắn, nhánh luôn thấy | Cuộn dài nhất |
| Bề ngang | Dùng hết | Dùng hết | Mất khoảng 300 px, thu khung trái được | Dùng hết |
| Quen tay so với hiện tại | Đổi vừa | Gần nhất | Đổi nhiều nhất | Đổi vừa |

**Đề xuất: C.** Khi nhánh lồng nhiều cấp, kiểu này luôn cho thấy bạn đang ở nhánh nào, tên nhánh không tranh chỗ với đường dẫn API, và cây đứng yên khi cuộn danh
sách API. Nếu bạn quen nhìn mọi nhánh trong một danh sách dài thì chọn **B**.

### Thao tác, giống nhau ở cả bốn kiểu

| Việc | Cách làm |
|---|---|
| Đặt nhánh đang bắt | Bấm tên nhánh trên thanh trên, hoặc chuột phải vào nhánh |
| Mở / gập nhánh | Mũi tên, hoặc phím trái / phải |
| Gửi, chuyển nhánh, thêm việc khác cho một API | Ba nút ở cuối dòng khi rê chuột hoặc chọn; chuột phải vẫn đủ menu như cũ |
| Kéo thả API sang nhánh khác, chọn nhiều, Ctrl+F, đổi độ rộng cột | Giữ nguyên như hiện tại |
| Gom file tĩnh | Ảnh, font, css, js trong một nhánh gộp thành một dòng "12 file tĩnh", bấm thì mở. Mới, tắt được trong Hiển thị |

Không chức năng nào của V_16.22 bị bỏ. Bảng "nút cũ, chỗ mới": [`V16_23_CHO_CU_CHO_MOI.md`](V16_23_CHO_CU_CHO_MOI.md).

## 4. Chọn icon

![Icon](mockups/v16_23/anh/BangIcon.png)

- **Icon 1. Ô màu:** nền màu, hình trắng. Dễ nhận từ xa nhất.
- **Icon 2. Nét:** chỉ có nét, không nền. Nhẹ mắt nhất.
- **Icon 3. Chữ:** ghi thẳng loại nhánh. Không cần nhớ hình, đổi lại tốn bề ngang.

Toàn bộ loại nhánh trong danh mục được vẽ lại theo cùng một cỡ khung và cùng độ dày nét, không chỉ 14 loại trong hình. Icon riêng bạn đã đặt vẫn giữ. Ba kiểu nằm trong
nút **Hiển thị**, nên kiểu bạn chọn là mặc định và đổi được lúc nào cũng được.

**Đề xuất: Icon 1. Bạn chọn: Icon 2.**

## 5. Tự chỉnh khoảng cách

Nút **Hiển thị** mở bảng này:

![Hiển thị](mockups/v16_23/anh/KieuB_mo.png)

| Mục | Khít | Vừa (mặc định) | Thoáng | Kéo tay |
|---|---|---|---|---|
| Cao mỗi dòng | 26 px | 32 px | 40 px | 24 đến 46 px |
| Thụt mỗi cấp | 18 px | 24 px | 32 px | 12 đến 44 px |
| Cách giữa các tên | 5 px | 8 px | 12 px | 2 đến 20 px |

- Kéo tới đâu cây đổi tới đó, lưu lại cho lần sau. Ctrl + lăn chuột trên cây đổi độ cao dòng.
- Đang dùng mức Gọn / Vừa / Thoáng cũ thì tự chuyển sang Khít / Vừa / Thoáng mới.
- Độ cao không bao giờ thấp hơn chữ, nên không có cách kéo nào làm chữ bị xén.
- **Phần còn lại: Hiện đủ / Làm xám / Ẩn** chuyển từ thanh "Đang làm" vào đây, thanh đó bỏ để lấy chỗ.

## 6. Thu gọn hai hàng nút

![Thu gọn](mockups/v16_23/anh/ThanhThuGon.png)

Mở ra thì như sau:

![Mở ra](mockups/v16_23/anh/ThanhThuGon_mo.png)

| Hàng | Phương án | Chiều cao | Đổi lại |
|---|---|---|---|
| Trên | **Thanh 1**: một dòng, mũi tên mở phần đầy đủ | 128 px còn 40 px | Đang bắt, nhánh đích, kiểu xem, nút gửi vẫn luôn thấy |
| Trên | **Thanh 2**: dải mỏng, bấm vào mới mở | 128 px còn 26 px | Muốn làm gì cũng thêm một lần bấm |
| Gửi ngay | **Gửi 1**: nút Thao tác mở hàng nút | Bớt 41 px | Mở ra vẫn đủ chữ |
| Gửi ngay | **Gửi 2**: nút icon cùng dòng chữ Request | Bớt khoảng 9 px | Không phải bấm mở, nhưng chỉ có icon |

- Extension nhớ bạn để mở hay đóng, riêng cho từng hàng.
- Phím tắt hiện có, như Ctrl+Enter, vẫn chạy khi hàng nút đang đóng.
- Đang đóng mà có việc cần thấy (đang giữ request, mất kết nối server) thì chỉ hiện màu và chữ ngắn trên thanh, không tự bung ra.
- Áp dụng cho cả ba kiểu xem: Theo nhánh, Theo thời gian, Bảng API.

**Đề xuất: Thanh 1 và Gửi 1.**

## 7. Chọn kiểu đối chiếu trong Burp history

Ba kiểu dùng chung: danh sách lần gọi bên trái ghi sẵn khác ở đâu, nút lên / xuống nhảy tới từng chỗ khác, nút **Chỉ chỗ khác / Tất cả**, JSON tự xuống dòng, bên đang dùng màu
vàng, bên chọn màu xanh, chỉ đúng phần khác được tô đậm.

**So 1. Hai cột, dòng giống nhau nằm ngang hàng**

![So 1](mockups/v16_23/anh/So1.png)

**So 2. Bảng theo tên**: mỗi cookie, header, trường JSON một dòng

![So 2](mockups/v16_23/anh/So2.png)

**So 3. Một cột, hai bản nằm trên dưới**

![So 3](mockups/v16_23/anh/So3.png)

| | So 1 | So 2 | So 3 |
|---|---|---|---|
| Hợp nhất với | Đọc như trong Burp, thấy cả ngữ cảnh | Tìm nhanh trường nào khác | Màn hẹp, giá trị dài |
| Response là HTML hoặc file | So từng dòng | Không tách được trường, tự về So 1 | So từng dòng |

- **Đề xuất: So 1** làm mặc định. Thêm được nút đổi sang So 2 nếu bạn muốn cả hai.
- Dùng chung cho mọi chỗ đang so sánh: Trong Burp history, Bản cũ, so vai trò, Soạn request.
- So sánh chạy nền, response lớn không làm đứng Burp. Giới hạn 2 bản và độ dài giữ như hiện tại, bị cắt thì ghi rõ.
- Chọn một lần gọi chỉ để xem. **Dùng bản** không gửi gì tới site.

## 8. Không che nữa

| Chỗ | Hiện tại | V_16.23 |
|---|---|---|
| Mọi khung so sánh trong Burp (history, bản cũ, vai trò, Soạn request) | `(đang ẩn)`, phải đánh dấu "Hiện cookie, token" | Hiện hết, bỏ ô đánh dấu |
| Cookie, token, mật khẩu nằm trong nội dung và trong URL ở các khung trên | `[đã che]` | Hiện hết |
| Token server theo dõi, mật khẩu Elastic | Không bao giờ hiện | **Giữ nguyên**, đây là khóa của bạn chứ không phải dữ liệu test |
| Trang web WCrawl trên trình duyệt | Che | **Giữ che**, quy định của dự án là trang web không đưa bí mật ra ngoài Burp |
| File log, báo lỗi, file gửi khách, đồng bộ nhóm | Che hoặc hỏi trước khi xuất | **Giữ nguyên**, vì các file này rời khỏi máy bạn |

Ba dòng "giữ" là mặc định tôi đề nghị. Muốn mở luôn trang web WCrawl thì nói, tôi sửa cả quy định trong `CLAUDE.md`.

Lưu ý khi chụp màn hình gửi người khác: cookie sẽ nằm trong hình.

## 9. Thứ tự làm, sau khi bạn chọn

1. **Sửa gốc lỗi vẽ** (mục 2) cho cây và bảng, kèm bộ thử áp giao diện lạ. Làm trước vì mọi kiểu đều đứng trên phần này.
2. Kiểu cây bạn chọn, icon mới, bảng Hiển thị, gom file tĩnh.
3. Thu gọn hai hàng nút.
4. Khung đối chiếu mới và bỏ che.
5. Giấy tờ: changelog, bảng nút cũ và chỗ mới, `BURP_CHECKLIST.md`, ảnh sáng và tối, build đầy đủ.

Sau bước 1 tôi gửi bạn một bản chạy thử để xem trong Burp thật rồi mới làm tiếp. Lần trước lỗi lọt vì tới cuối mới có bản để thử.

## 10. Kiểm thử

| Thử gì | Cách |
|---|---|
| Giao diện lạ | Trên cây và mọi bảng: ép độ cao 1 / 16 / 20 / 60 px, thụt 0, thay bộ vẽ, đổi font, gọi lặp lại và đảo thứ tự. Sau mỗi lần, vị trí từng dòng phải y như trước |
| Chữ và màu không chồng nhau | Đo vùng chữ, icon, đường kẻ, nút của từng dòng; không vùng nào giao nhau |
| Khoảng cách | Mọi giá trị trên ba thanh kéo, cỡ chữ 10 đến 24, màn hình 100% đến 200% |
| Dữ liệu khó | Nhánh sâu 12 cấp, tên 200 ký tự, 1 nhánh và 5.000 API, nhánh rỗng, tên trùng nhau |
| Thao tác | Mọi menu, phím, kéo thả của V_16.22 chạy lại trên kiểu mới |
| Đối chiếu | JSON lệch thứ tự trường, HTML, nén gzip, file nhị phân, response 20 MB, hai bản giống hệt, một bên trống |
| Bỏ che | Cookie, Authorization, JWT hiện đủ ở mọi khung so sánh; token server và mật khẩu Elastic không xuất hiện ở đâu |
| Cửa sổ không đứng | Đo thời gian trả lời khi mở, cuộn, kéo thanh với 5.000 API |

**Chỉ Burp thật mới chứng minh được:** cây giữ đúng hình sau khi Burp áp giao diện, đổi sáng / tối khi đang mở, và khung Request / Response của Burp vừa với chỗ mới. Ba bước này vào
`BURP_CHECKLIST.md`.

## 11. Cần bạn chọn

| Phần | Lựa chọn | Đề xuất |
|---|---|---|
| Kiểu cây | A, B, C, D | C |
| Icon | 1, 2, 3 | 1 |
| Hàng trên | Thanh 1, Thanh 2 | Thanh 1 |
| Hàng Gửi ngay | Gửi 1, Gửi 2 | Gửi 1 |
| Đối chiếu | So 1, So 2, So 3 | So 1 |

Trộn được, ví dụ "B, icon 3, thanh 2, gửi 1, so 2".
