# V_16.24: khung Request / Response co giãn được và 5 nâng cấp của Theo nhánh

**Trạng thái: code xong cả 5 bước, có bản chạy thử, chưa phát hành.** Bạn đã chọn ngày 27/12/2026: **Khung 1**, **Tiến độ 2**, "đã test" là **gửi đủ mọi vai trò đang bật**,
đi theo nhánh đang bắt thì **bật sẵn**. Bản này nối tiếp V_16.23_beta. Nút nào đổi chỗ: [`V16_24_CHO_CU_CHO_MOI.md`](V16_24_CHO_CU_CHO_MOI.md).
Chưa kiểm được ngoài Burp thật: các bước 88 đến 97 trong [`BURP_CHECKLIST.md`](BURP_CHECKLIST.md).

Bản vẽ bấm thử được: thư mục `docs/mockups/v16_24/ve/` (mở file `.dc.html` bằng trình duyệt). Ảnh chụp: `docs/mockups/v16_24/anh/`. Mọi tên, đường dẫn và giá trị
trong bản vẽ là dữ liệu giả.

## 1. Yêu cầu (27/12/2026)

| # | Bạn nói | Làm ở mục |
|---|---|---|
| 1 | Khung request, response ở dưới không thu giãn được, phải thu giãn được | 2, 3 |
| 2 | Chọn hiển thị chỉ request, chỉ response, hoặc cả hai. Góp ý thêm | 3 |
| 3 | Lọc nhanh trong nhánh: Cần xem, Chưa gửi, Lỗi, giống Bảng API | 4 |
| 4 | Đi theo nhánh đang bắt: danh sách tự nhảy tới nhánh đó, làm sáng API vừa bắt | 5 |
| 5 | Tiến độ từng nhánh, ví dụ "8/12 đã test" | 6 |
| 6 | Ghim nhánh hay dùng lên đầu | 7 |
| 7 | Thu danh sách nhánh thành dải hẹp để bảng API rộng hơn | 8 |
| 8 | Chỉ plan tổng, khoan làm | cả tài liệu này |

Vẫn giữ những điều bạn đã dặn: đồng nhất giữa các trang, không che gì trong Burp, không thêm hàng làm tốn chiều dọc nếu tránh được, JCrawl không thêm gì vào request gửi tới site.

## 2. Vì sao khung không thu giãn được

Đo bằng chương trình thử kéo thanh giữa Request và Response tới sát hai mép, khung rộng 1.113 px:

| Bản, trang | Kéo hết sang trái, Request còn | Kéo hết sang phải, Response còn |
|---|---|---|
| V_16.22, Theo nhánh (bản trong ảnh bạn gửi) | 453 px | 331 đến 350 px |
| V_16.22, khi khung soạn của Burp đòi rộng tối thiểu 500 px | 500 px trở lên | 500 px trở lên, gần như không kéo được |
| V_16.23, Theo nhánh, Bảng API, Lỗi | 120 px | 120 px |
| V_16.23, Soạn request | 160 px | 160 px |
| V_16.23, **Đẩy lên server**, khung của Burp đòi 500 px | **500 px** | **500 px** |

Nguyên nhân: hai bên không được đặt độ rộng tối thiểu riêng, nên dòng tiêu đề dài ("Request của … API 141, GET …") và khung soạn của Burp quyết định thay. Đường dẫn càng dài thì càng kẹt.

V_16.23 đã sửa ở bốn trang. Còn lại hai việc cho V_16.24:

- Trang **Đẩy lên server** vẫn kẹt, vì trang này đặt thẳng khung của Burp vào thanh chia (`PushListPage.detail`).
- Chỗ kéo thanh giữa **không được nhớ**: đổi trang hay mở lại Burp là về chia đôi.

## 3. Khung Request / Response mới

### Ba kiểu để chọn

| | Khung 1. Nút ở góc khung | Khung 2. Gộp vào hàng tab | Khung 3. Thu thành dải dọc |
|---|---|---|---|
| Cách bấm | Ba nút **Request / Cả hai / Response** ở góc phải trên cùng của khung, cạnh nút đổi hướng và nút phóng to | Hàng tab thành **Cả hai / Request / Response 200 / Burp history / Bản cũ** | Mỗi bên có mũi tên, bấm thì bên đó co thành dải dọc rộng 34 px |
| Tốn chỗ | Không, dùng dòng tiêu đề có sẵn | Không, hàng tab dài thêm | Không, mất 34 px bề ngang khi thu |
| Được | Nhìn là hiểu. Cả 5 trang dùng y hệt một cụm nút | Ít nút nhất | Luôn thấy bên đang thu, bấm vào dải là mở |
| Mất | Thêm một cụm nút | Hai nghĩa trong một hàng: xem gì, và xem lần gọi nào. Trang Lỗi, Đẩy lên server không có hàng này nên phải làm kiểu khác | Muốn đổi thẳng từ Request sang Response phải bấm hai lần |
| Ảnh | `V24Khung1.png` | `V24Khung2.png` | `V24Khung3.png` |

**Đề xuất: Khung 1.** Lý do chính là đồng nhất: năm trang có khung này (Theo nhánh, Bảng API, Lỗi, Đẩy lên server, Soạn request) dùng chung được một cụm nút, đặt cùng một chỗ.

### Luật chung cho cả ba kiểu

1. **Kéo tự do.** Mỗi bên nhỏ nhất 120 px, dù khung của Burp đòi bao nhiêu. Khung dưới kéo cao thấp được từ 160 px tới 75% cửa sổ như hiện nay.
2. **Nhớ chỗ kéo** theo tỉ lệ, không theo số pixel, nên đổi cỡ cửa sổ vẫn đúng.
3. **Kéo sát mép thì thu hẳn bên đó**, giống bấm nút. Bấm nút Cả hai thì về đúng tỉ lệ trước khi thu.
4. **Bấm hai lần vào thanh giữa** thì chia đôi.
5. **Request đang gõ dở không mất** khi đổi kiểu xem, đổi hướng hay phóng to. Vị trí cuộn và tab Pretty / Raw của Burp cũng giữ nguyên.
6. Không tự đổi kiểu xem. Bạn chọn kiểu nào thì lần sau mở vẫn kiểu đó; lần đầu là Cả hai, nằm cạnh nhau.

### Góp ý thêm

| Thêm gì | Để làm gì |
|---|---|
| **Cạnh nhau / Trên dưới** | Đường dẫn và cookie dài thì để trên dưới, mỗi bên được hết bề ngang |
| **Phóng to** | Khung chiếm hết phần bảng API, đọc response dài. Bấm lại hoặc `Ctrl+Alt+4` thì thu về |
| **Mã trả về luôn thấy** | Đang xem chỉ Request thì tiêu đề vẫn ghi mã 200 / 403, không phải đổi qua lại để biết |
| **Phím tắt** | `Ctrl+Alt+R` đổi vòng Request, Cả hai, Response. `Ctrl+Alt+4` phóng to. Hai phím này trong JCrawl chưa dùng; Burp thật có dùng không thì phải thử |
| **Khung hẹp thì nút co thành icon** | Cửa sổ nhỏ không mất nút, không đè chữ |

Nhớ ở đâu: Theo nhánh và Bảng API dùng chung một lựa chọn. Lỗi, Đẩy lên server, Soạn request mỗi trang nhớ riêng, vì mỗi trang cần đọc bên khác nhau.

## 4. Lọc nhanh trong nhánh

Dùng lại hàng nút của Bảng API, nằm ngay dưới tên nhánh:
**Tất cả, Cần xem, Nghi sai phân quyền, Lỗi server, Chưa gửi, Chờ xác nhận, Trùng, Đúng hết.** Cùng tên, cùng màu, cùng cách đếm với Bảng API.

- Số trên nút đếm trong nhánh đang xem, và theo "Chỉ nhánh này / Cả nhánh con". Loại nào bằng 0 thì ẩn.
- Tiêu đề nhánh con không còn API nào khớp cũng ẩn theo.
- Đổi nhánh thì bộ lọc giữ nguyên. Sang Bảng API cũng giữ nguyên.
- API đang chọn không biến mất ngay sau khi gửi, dù nó không còn khớp bộ lọc. Bảng API đang làm như vậy.
- Nhánh không có API nào khớp: hiện một câu nói rõ đang lọc gì và nút **Bỏ lọc**.
- Hàng này cao 34 px. Tắt được trong **Hiển thị**.

## 5. Đi theo nhánh đang bắt

Nút hình tâm ngắm ở cuối danh sách nhánh, bật hoặc tắt, lần sau vẫn nhớ. Mặc định **bật**, bạn đã chọn.

**Khi bật:** bắt được API ở nhánh nào thì danh sách mở và nhảy tới nhánh đó, dòng API mới sáng lên và có nhãn **Vừa bắt** trong vài giây. Gọi lại một API đã có cũng sáng dòng đó.

**Danh sách không được giật khỏi tay bạn.** Nó đứng yên, chỉ hiện nút "2 API mới ở Giỏ hàng" để bạn tự bấm, khi:

- bạn vừa bấm hoặc cuộn trong 10 giây gần đây;
- bạn đang gõ, hoặc request có chỗ sửa chưa gửi;
- đang mở menu, hộp thoại, hoặc đang kéo thả;
- đang tìm kiếm trong danh sách nhánh.

Các luật khác:

- **Không bao giờ đổi API đang mở ở khung dưới.** Chỉ danh sách và bảng di chuyển.
- Đi theo chỗ API **thật sự được xếp vào**, không phải nhánh đích. Hai chỗ này khác nhau khi luật xếp chỗ hoạt động.
- Bắt nhiều API liền nhau thì chỉ nhảy một lần, tới nhánh của API sau cùng.
- Request nạp từ Burp history hay từ file không làm danh sách nhảy.
- Đang lọc mà API mới không khớp: hiện "1 API mới đang bị lọc", không tự bỏ lọc.

Các chỗ chốt khi làm, plan ban đầu chưa nói rõ:

- API mới mang nhãn **Vừa bắt**, API đã có được gọi lại mang nhãn **Vừa gọi**. Cả hai sáng 6 giây, nền nhạt hơn dòng đang chọn để không nhầm.
- Danh sách nhảy sau khi trình duyệt im 0,6 giây, muộn nhất là 10 giây sau lần gọi đầu tiên.
- Có trang tự gọi lại cùng một API vài giây một lần (kiểm thông báo, giữ phiên). API gọi 3 lần trong một phút, hoặc 5 lần trong 10 phút, vẫn sáng nhưng không kéo danh sách nữa. API mới thì luôn kéo.
- Không tự nhảy muộn: đã hiện nút thì chỉ đi khi bạn bấm. Dòng mới đã nằm trong màn hình thì nút tự mất.
- Nhánh do danh sách tự mở không được tính là nhánh bạn chọn: phím `Delete`, `Ctrl+Enter`, `Ctrl+R` không làm gì với nó cho tới khi bạn bấm vào.
- Ở dải hẹp cũng có nút tâm ngắm, nằm dưới cùng.

Việc trong lõi: lần gọi lại một API đã có hiện không báo cho giao diện, nên cần thêm một tín hiệu "vừa gặp API này" từ `Engine` qua `Changes`. Tín hiệu này chỉ là một dòng ghi nhận trong bộ nhớ,
không thêm việc nặng vào đường đi của Proxy.

## 6. Tiến độ từng nhánh

**Đếm thế nào là "đã test".** Hai cách:

| | Cách 1 (đề xuất) | Cách 2 |
|---|---|---|
| Đã test khi | **Mọi vai trò đang bật** đều đã gửi và có kết quả | Có **ít nhất một** vai trò đã gửi |
| Hợp với | Kiểm phân quyền: thiếu một vai trò là chưa kết luận được | Xem đã đụng tới API nào chưa |
| Hệ quả | Bật thêm vai trò mới thì số tụt xuống, đúng với việc còn phải làm | Số lên nhanh, nhưng dễ tưởng là xong |

Chung cho cả hai: bị chặn (401, 403) là có kết quả. "Không gửi được" thì chưa tính. File tĩnh không tính. Không bật vai trò nào thì chỉ hiện số API như bây giờ.
Rê chuột vào số thì hiện đủ câu, ví dụ "3 trong 6 API đã gửi bằng mọi vai trò đang bật, 1 API mới gửi bằng vài vai trò".

**Hiện thế nào** (ảnh `V24TienDo.png`):

| Kiểu | Trông ra sao | Nhận xét |
|---|---|---|
| Tiến độ 1. Chỉ số | "3/6", đủ thì chuyển xanh | Gọn nhất, phải đọc từng số |
| Tiến độ 2. Số và vạch | "3/6" và một vạch mỏng bên dưới, phần vàng là đang dở | **Đề xuất.** Liếc là biết nhánh nào còn nhiều, vẫn có số |
| Tiến độ 3. Vòng tròn | Vòng nhỏ và tổng số API | Nhẹ mắt, muốn biết số đã test phải rê chuột |

Tên nhánh cũng ghi: "6 API, 3 đã test". Nhánh cha cộng cả nhánh con. Số được tính ở luồng nền rồi giữ lại, chỉ tính lại nhánh vừa đổi, nên 5.000 API vẫn không khựng.

## 7. Ghim nhánh

- Chuột phải vào nhánh > **Ghim lên đầu**. Nhánh ghim nằm ở nhóm **Đã ghim** trên cùng, ghi kèm nhánh cha màu nhạt để không nhầm hai nhánh trùng tên.
- Nhánh vẫn ở nguyên chỗ cũ trong cây. Phần ghim chỉ là lối tắt, không đổi cấu trúc.
- Kéo API thả vào nhánh ghim được như thả vào nhánh thật. Đổi thứ tự bằng kéo, hoặc menu **Lên / Xuống**. **Bỏ ghim** cũng ở menu.
- Lưu theo từng dự án. Đổi tên hay chuyển nhánh thì ghim đi theo. Xóa nhánh thì ghim mất, **Hoàn tác** thì ghim về.
- Chưa ghim gì thì nhóm này không hiện, không tốn chỗ. Theo nhánh và Bảng API dùng chung.

## 8. Dải hẹp

- Nút ở góc danh sách nhánh thu cả danh sách thành dải rộng 48 px, bảng API rộng thêm khoảng 250 px.
- Trên dải có: nút mở lại, Tất cả nhánh, các nhánh ghim, nhánh đang bắt (chấm đỏ), và các nhánh cùng nhóm với nhánh đang xem. Số cần xử lý vẫn hiện ở góc icon.
- Rê chuột thì hiện tên đầy đủ và tiến độ. Bấm là xem nhánh đó. Kéo API thả vào icon cũng được.
- **Hiển thị** có ba lựa chọn: **Đầy đủ / Dải hẹp / Ẩn**. Theo nhánh và Bảng API dùng chung.

**Một chỗ đổi so với bây giờ:** `Ctrl+Alt+1` đang là hiện / ẩn danh sách nhánh. Đề xuất đổi thành đầy đủ / dải hẹp, còn ẩn hẳn thì vào **Hiển thị**.

## 9. Thứ tự làm, sau khi bạn chọn

1. **Khung Request / Response**: một lớp dùng chung cho 5 trang, sửa Đẩy lên server. Làm trước vì bạn đang vướng nhất.
2. Lọc nhanh và tiến độ. Hai phần này cùng đọc kết quả từng vai trò.
3. Ghim và dải hẹp. Dải hẹp cần có nhánh ghim.
4. Đi theo nhánh đang bắt. Làm sau cùng vì đụng tới lõi và phụ thuộc cả ba bước trên.
5. Giấy tờ: changelog, bảng nút cũ và chỗ mới, `BURP_CHECKLIST.md`, ảnh sáng và tối, build đầy đủ.

Lúc lập plan định gửi bản chạy thử sau bước 1. Bạn bảo làm hết một lượt nên bản chạy thử có đủ cả 5 bước.

## 10. Kiểm thử

| Thử gì | Cách |
|---|---|
| Kéo được ở mọi trang | Kéo tới hai mép trên cả 5 trang, với khung của Burp đòi tối thiểu 0, 60, 500 và 900 px; cửa sổ 1.000 đến 2.560 px; đường dẫn dài 2.000 ký tự |
| Nhớ đúng | Đổi kiểu xem, đổi hướng, kéo, đổi cỡ cửa sổ, đóng mở lại: tỉ lệ và lựa chọn như cũ |
| Không mất chữ đang gõ | Gõ dở vào Request rồi đổi đủ mọi kiểu xem, phóng to, đổi trang rồi quay lại |
| Lọc | Số trên từng nút bằng số dòng đếm được khi bấm, cho mọi nhánh, và bằng Bảng API khi lọc cùng nhánh |
| Tiến độ | So với đếm tay trên dữ liệu ngẫu nhiên: vai trò bật tắt, gửi dở, gửi lỗi, file tĩnh, API trùng, nhánh lồng 12 cấp |
| Đi theo | Từng điều kiện đứng yên ở mục 5; 500 request trong 5 giây chỉ nhảy một lần; API vào nhánh khác nhánh đích; nạp từ history không nhảy |
| Ghim | Đổi tên, chuyển, xóa, hoàn tác, trùng tên, đổi dự án, hai cửa sổ cùng mở |
| Dải hẹp | 0, 1, 40 nhánh ghim; kéo thả; bàn phím; cỡ chữ 10 đến 24 |
| Giao diện lạ của Burp | Bộ thử `V1623ForeignThemeTest` chạy lại trên mọi phần mới |
| Không khựng | Đo thời gian trả lời với 5.000 API, 300 nhánh, trong lúc đang bắt |
| Không thêm gì vào request | Request tới site trước và sau bản này giống nhau từng byte |

**Chỉ Burp thật mới chứng minh được:** khung soạn của Burp chịu co tới 120 px, giữ chữ đang gõ khi đổi hướng, và hai phím tắt mới không đụng phím của Burp. Ba bước này vào `BURP_CHECKLIST.md`.

## 11. Đã chọn

| Phần | Chọn |
|---|---|
| Khung Request / Response | **Khung 1**, ba nút ở góc khung |
| Kiểu hiện tiến độ | **Tiến độ 2**, số và vạch |
| Thế nào là "đã test" | **Gửi đủ mọi vai trò đang bật** |
| Đi theo nhánh đang bắt | **Bật sẵn** |
| `Ctrl+Alt+1` | Bạn chưa nhắc, nên theo đề xuất: đầy đủ / dải hẹp |
