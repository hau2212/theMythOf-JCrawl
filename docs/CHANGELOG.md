# Lịch sử phiên bản theMythOf-JCrawl

Mỗi bản có tag và GitHub Release riêng, không sửa bản cũ (xem [`VERSIONING.md`](../VERSIONING.md)). Kế hoạch từng bản ở
`docs/V<major>_<minor>_PLAN.md`. Từ V_16.12 README chỉ còn hướng dẫn ngắn; phần "Điểm mới" của các bản trước chép nguyên
về đây.

## Điểm mới V_16.25_beta

Trang **Dự án > Khách hàng** làm lại: hỏi khách trong **một file dùng mãi**, ảnh to và nét, khách nhìn là biết ghi vào đâu
([`V16_25_PLAN.md`](V16_25_PLAN.md)). Bản này gồm cả V_16.13 đến V_16.24, xem các mục bên dưới. Nút nào đổi chỗ: [`V16_25_CHO_CU_CHO_MOI.md`](V16_25_CHO_CU_CHO_MOI.md).

![Khách hàng](images/v16_25_khach_hang.png)

**Một file dùng mãi**

- Có câu mới thì bấm **Cập nhật file**: câu mới vào đầu file, câu đang hỏi đứng yên kèm chữ khách đang ghi, câu xong chuyển sang sheet **Đã xong**. Khách chỉ có một file để mở.
- Khách làm **qua đường dẫn** (file nằm trong thư mục OneDrive của bạn) hay **nhận file qua mail, chat** đều được, đổi lúc nào cũng được. File khách gửi lại thì kéo thả vào trang.
- Trước mỗi lần ghi JCrawl đọc file và giữ lại mọi chữ, ảnh khách đã để trong đó. Có người vừa ghi thì JCrawl hỏi **Đợi rồi tự ghi** hay **Vẫn ghi ngay**.
- Nút đồng hồ > **Các lần đã cập nhật file...** để xem lại hoặc quay về một bản trước.
- Các vòng đã gửi trước đây vẫn còn nguyên ở nút đồng hồ > **Các vòng gửi file riêng**. Câu đang chờ ở đó đưa được vào file chung bằng một ô tích.

**Trong file Excel**

- Ba cách sắp xếp: **Mỗi câu một trang** (đặt sẵn), **Một trang**, **Bảng**. Đổi cách sắp xếp không mất câu trả lời nào.
- Ảnh rộng hết trang và giữ nguyên bản gốc, không phải kéo giãn. Ảnh quá rộng làm chữ nhỏ thì hộp cập nhật báo trước và cắt giúp phần chính.
- Ô vàng là chỗ trả lời, ghi xong thì tự chuyển xanh. File đếm sẵn còn bao nhiêu câu chưa trả lời.
- File tiếng Việt hoặc tiếng Anh. **Xem thử file** mở một bản riêng, file của khách chưa đổi gì.

![Cập nhật file](images/v16_25_cap_nhat.png)

**Nhận câu trả lời**

- JCrawl tự đọc file mỗi phút khi Burp đang mở. Câu có trả lời mới đứng đầu bảng, bấm **Nhận câu trả lời** là vào dự án, **Hoàn tác** được.
- Khách ghi ngoài ô vàng, dán ảnh, sửa câu trả lời cũ hay hỏi ngược lại đều hiện riêng, kèm chỗ khách đã ghi để bạn chọn.

**Sửa**

- **Hoàn tác** sau khi nhận câu trả lời của khách nay xóa cả bản ghi trong dự án. Trước đây câu trả lời vẫn quay lại ở máy khác trong nhóm.
- Câu được hỏi lại mà khách trả lời đúng y chữ cũ nay được tính là đã trả lời.
- Trạng thái câu hỏi (Mới, Đã gửi khách hàng) đổi ngay sau khi ghi file. Trước đây có lúc chậm tới một phút, nếu dự án vừa đồng bộ đúng lúc đó.
- Đóng khung **Request / Response** thì ở đáy trang còn một thanh mỏng **Mở khung Request / Response**, bấm là mở lại. Có ở Theo nhánh, Bảng API, Lỗi, Đẩy lên server; `Ctrl+Alt+2` nay dùng được ở cả bốn trang.
- Ở **Theo nhánh**, bấm hai lần (hoặc `Enter`) vào một API nay mở lại khung đó, đúng như lời nhắc ở nút đóng. Trước đây chỉ Bảng API làm được.

## Điểm mới V_16.24_beta

Khung **Request / Response** kéo giãn được và chọn xem một bên hay cả hai, cùng năm nâng cấp cho trang **Theo nhánh**
([`V16_24_PLAN.md`](V16_24_PLAN.md)). Bản này gồm cả V_16.13 đến V_16.23, xem các mục bên dưới. Nút nào đổi chỗ: [`V16_24_CHO_CU_CHO_MOI.md`](V16_24_CHO_CU_CHO_MOI.md).

![Theo nhánh](images/v16_24_theo_nhanh.png)

**Khung Request / Response**

- Kéo thanh giữa tới đâu cũng được, mỗi bên nhỏ nhất 120 px; kéo sát mép thì thu hẳn bên đó. JCrawl nhớ chỗ kéo theo tỉ lệ. Bấm hai lần vào thanh giữa thì chia đôi.
- Ba nút **Request / Cả hai / Response** ở góc khung, hoặc `Ctrl+Alt+R`. Xem một bên vẫn thấy mã trả về của bên kia.
- **Cạnh nhau** hoặc **Trên dưới**. **Phóng to** (`Ctrl+Alt+4`) cho khung chiếm hết phần bảng API.
- Cả năm trang có khung này dùng chung một cụm nút: Theo nhánh, Bảng API, Lỗi, Đẩy lên server, Soạn request. Đổi kiểu xem không mất chữ đang gõ dở.

![Request và Response](images/v16_24_request_response.png)

**Theo nhánh**

- **Lọc nhanh trong nhánh**: Cần xem, Nghi sai phân quyền, Lỗi server, Chưa gửi, Chờ xác nhận, Trùng, Đúng hết, kèm số lượng. Cùng tên và cùng cách đếm với Bảng API.
- **Tiến độ từng nhánh**: số và vạch mỏng, ví dụ 3/6. Một API là "đã test" khi đã gửi đủ mọi vai trò đang bật; phần đang dở màu vàng.
- **Ghim nhánh**: chuột phải vào nhánh > **Ghim lên đầu**. Nhánh vẫn ở chỗ cũ trong cây, phần ghim là lối tắt; thả API vào nhánh ghim cũng được.
- **Dải hẹp**: nút ở góc danh sách nhánh hoặc `Ctrl+Alt+1` thu danh sách còn 48 px, vẫn thấy nhánh ghim, nhánh đang bắt và số cần xử lý.
- **Đi theo nhánh đang bắt** (nút tâm ngắm, bật sẵn): bấm gì trên trình duyệt thì danh sách mở đúng nhánh đó và dòng API sáng lên với nhãn "Vừa bắt" hoặc "Vừa gọi".
  Bạn đang bấm, cuộn, gõ hay mở menu thì danh sách đứng yên và chỉ hiện nút như "2 API mới ở Giỏ hàng". API đang mở ở khung dưới không bao giờ bị đổi.

![Dải hẹp](images/v16_24_dai_hep.png)

**Sửa**

- Danh sách trong hộp thoại và ô chọn không còn hiện chữ thô như `Section[id=...]` khi Burp áp lại giao diện.
- Khung ở trang **Đẩy lên server** không kéo hẹp hơn 500 px được khi ô soạn của Burp đòi rộng.
- `Delete`, `Ctrl+Enter`, `Ctrl+R` không còn tác dụng lên một nhánh mà danh sách tự mở, chỉ với nhánh bạn đã bấm.

## Điểm mới V_16.23_beta

Trang **Theo nhánh** làm lại: nhánh bên trái, API bên phải, hai hàng nút đóng gọn, và một khung mới để đối chiếu request, response
([`V16_23_PLAN.md`](V16_23_PLAN.md)). Bản này gồm cả V_16.13 đến V_16.22, xem các mục bên dưới. Nút nào chuyển đi đâu: [`V16_23_CHO_CU_CHO_MOI.md`](V16_23_CHO_CU_CHO_MOI.md).

![Theo nhánh](images/v16_23_theo_nhanh.png)

**Theo nhánh**

- Bấm một nhánh bên trái, bên phải chỉ có API của nhánh đó, xếp dưới tên nhánh, cột thẳng hàng. "Tất cả nhánh" để xem hết. Theo nhánh và Bảng API dùng chung danh sách nhánh, đổi
  kiểu xem vẫn giữ nhánh đang chọn.
- Ô tìm nhánh không cần gõ dấu. Kéo API từ bên phải thả vào một nhánh bên trái để chuyển.
- Đường dẫn: phần đầu mờ, tên API đậm, `{id}` màu cam. Icon của mọi loại nhánh vẽ lại theo nét; icon riêng bạn đã đặt vẫn giữ.
- File tĩnh trong một nhánh gộp thành một dòng, ví dụ "12 file tĩnh".

**Hiển thị**

![Hiển thị](images/v16_23_hien_thi.png)

- Kéo độ cao dòng, độ thụt, khoảng cách giữa các tên, hoặc chọn Khít / Vừa / Thoáng. Giữ Ctrl rồi lăn chuột cũng đổi độ cao dòng. Áp dụng cho danh sách nhánh và mọi bảng.
- Ba kiểu icon, làm xám nhánh không chọn, gộp file tĩnh.

**Hai hàng nút đóng gọn**

- Thanh trên còn một hàng: đang bắt hay không, nhánh đích, kiểu xem, việc cần xử lý, nút Gửi. Mũi tên hoặc `Ctrl+Alt+B` mở hàng đủ nút.
- Các nút Gửi ngay, Lưu request, Đánh dấu {id}, Soạn request... nằm trong **Thao tác**, bấm mới mở. JCrawl nhớ bạn để mở hay đóng. Phím tắt vẫn chạy khi hàng nút đang đóng.
- Request đang chờ duyệt thì nút Gửi tới site, Giữ trên cây, Hủy luôn thấy, vì trình duyệt đang đợi.

**Đối chiếu request, response**

![Đối chiếu](images/v16_23_doi_chieu.png)

- Hai bản nằm cạnh nhau, dòng giống nhau ngang hàng, đúng chữ khác được tô: bên đang dùng màu vàng, bên chọn màu xanh. Nút lên, xuống hoặc F7 tới từng chỗ khác.
- **Chỉ chỗ khác** gập phần giống nhau. JSON tự xuống dòng, giữ thứ tự của bản đang dùng; chỉ khác thứ tự thì không tính là khác.
- Danh sách lần gọi nói sẵn mỗi lần khác bản đang dùng ở đâu, ví dụ "Khác mã 200, cookie".
- Dùng ở mọi chỗ so sánh trong Burp: Burp history, Bản cũ, Khác với lúc crawl, Soạn request.

**Không che nữa**

- Cookie, token trong các khung so sánh và trang Vai trò hiện đủ. Khi chụp màn hình gửi người khác thì bấm con mắt ở trang Vai trò để che.
- Vẫn che như trước: token server theo dõi, mật khẩu Elastic, trang web WCrawl, nhật ký, file gửi khách, dữ liệu đồng bộ với nhóm.

**Sửa**

- Cây và bảng không còn vỡ khi Burp áp giao diện của nó: dòng bị ép thấp, vạch màu cắt ngang chữ, mất độ thụt.
- Mục đang chọn ở trang khác không còn bị gửi hay xóa nhầm khi bấm Gửi, Delete ở trang đang xem.
- **Xuất 3 file** khi round của khách đang được đọc lại: trước đây thiếu file Hỏi đáp mà không báo. Nay đợi đọc xong rồi xuất đủ.
- Dòng đang chọn không còn trôi khỏi tầm nhìn khi mở khung chi tiết.

## Điểm mới V_16.22_beta

Phần **Chặn** và **gửi lại** làm lại từ lõi tới giao diện: một danh sách luật duy nhất, cửa sổ Hàng chờ mới, và mọi thiết lập nằm trong trang Cài đặt
([`GIAO_DIEN_PLAN.md`](GIAO_DIEN_PLAN.md) mục S14, [`V16_13_PLAN.md`](V16_13_PLAN.md) mục O3.3, O3.4).

Bản này gồm cả V_16.13 đến V_16.21, xem các mục bên dưới. Nút nào chuyển đi đâu: [`V16_22_CHO_CU_CHO_MOI.md`](V16_22_CHO_CU_CHO_MOI.md).

![Hàng chờ](images/v16_22_hang_cho.png)

**Hàng chờ**

- Danh sách gom theo nhánh, khung sửa request là ô soạn của Burp. Bản đang sửa đi theo request ở mọi nơi: trên cây, trong Hàng chờ, trên trang web.
- Ba nút: **Gửi**, **Giữ trên cây**, **Hủy**. Mỗi nút nói rõ mấy request. Chọn nhiều thì gửi đúng bản đã sửa của từng cái; trước đây "Gửi tất cả" gửi bản gốc và mất phần sửa.
- **Từ nay**: hỏi trước, giữ lại hoặc cho đi thẳng với mọi request giống vậy, ghi rõ áp dụng cho đường dẫn nào, hoàn tác được.
- Nhiều host ngoài Scope thì hỏi một lần, trước khi gửi request đầu tiên. Hết giờ chờ không còn mất phần đang sửa.

**Cài đặt > Chặn**

![Cài đặt Chặn](images/v16_22_chan.png)

- Một câu ở đầu trang nói chặn đang làm gì. Đổi là dùng ngay, thay đổi nào cũng hoàn tác được.
- **Luật riêng**: một bảng cho mọi luật, kể cả chặn theo nhánh và theo API. Kéo thả để đổi thứ tự, có mẫu sẵn, nhập và xuất ra file, lấy lại luật đã xóa.
- **Thử một request** và **Thử với mọi API đã bắt**: xem trước request nào bị chặn, vì luật nào, kể cả khi đang crawl ở nhánh khác. Không gửi gì tới site.
- **Nhật ký chặn**: tạo luật ngay từ một dòng.
- **Trừ ra** nhận cả đường dẫn và đuôi file.

**Cài đặt > Gửi request > Gửi lại API thao tác**

![Kho ID](images/v16_22_kho_id.png)

- Năm cách: Gửi y nguyên, Tự động, Đổi ID, Tạo trước, Dùng bản 200 cũ. Đặt chung, theo nhánh hoặc theo từng API; mỗi cách nói trước sẽ gửi gì với API đang chọn.
- **Kho ID**: lọc theo loại, đánh dấu đã dùng, thêm tay, nhập và xuất CSV, hoàn tác. Lưu theo workspace.
- **Tạo trước**: chọn API tạo và chỗ lấy ID mới (JSON, header, Regex), thử ngay trên response đã lưu.

**Không để lọt request chưa duyệt**

- Hết giờ chờ, request được giữ trên cây: trước đây công tắc **Tự gửi** vẫn đem nó đi gửi với mọi vai trò. Nay chỉ gửi khi bạn bấm Gửi.
- JCrawl gặp lỗi đúng lúc xét một request có thể đổi dữ liệu: trước đây request đi tiếp tới site. Nay bị dừng, giữ lại trên cây, Nhật ký nói rõ.
- Hai request giống hệt nhau bị giữ cùng lúc (bấm Xóa hai lần): trước đây cái thứ hai có thể tới site. Nay cả hai đều được trả 200 giả.
- Cho một API đi thẳng không còn cho qua một số đã biết là API khác, ví dụ `/orders/9000` là báo cáo chứ không phải đơn hàng.
- Request từng bị giữ mà sau đó tới site thật (bấm Gửi muộn, hoặc lần sau cho qua) thì dòng cũ hiện câu trả lời thật, không sinh dòng trùng.

**Sửa**

- **Tắt Chặn** ở thanh trên trước đây xóa hết luật và thiết lập. Nay luật chỉ nghỉ, bật lại thì còn nguyên.
- **Chờ duyệt một nhánh hoặc một API** trước đây làm mọi API thao tác bị giữ, không được lưu, và áp dụng cho mọi host. Nay đúng nhánh, đúng API, đúng host đó và được lưu.
- **Luật của một API** không còn áp nhầm sang API khác có cùng số sau khi đổi workspace; cho một API đi thẳng không còn xóa luật của method khác cùng đường dẫn, không kéo theo tên miền con.
- **Trừ ra** có cả host và đường dẫn trước đây cho cả host đi thẳng; nay chỉ đúng đường dẫn đó.
- **Dùng bản 200 cũ** không còn chép bản 200 của tài khoản crawl vào dòng của vai trò khác. Vai trò khác bị 404 không còn làm một ID bị coi là đã dùng.
- **Đổi trường không được trùng rồi gửi** không còn sửa hẳn request của API; mỗi tài khoản một giá trị khác nhau, không lặp lại giá trị cũ sau khi mở lại Burp.
- **Gọi API tạo trước rồi gửi**: mỗi tài khoản có bản ghi riêng. Gọi tạo lỗi thì Nhật ký nói rõ, không gọi hai lần cho một request.
- **ID mới nằm ở** nay được dùng thật. API tạo khác tên (ví dụ `POST /checkout` trả về `orderId`) dùng được.
- "Thôi" ở câu hỏi Scope cũng rút lại "từ nay cho đi thẳng" vừa chọn.
- Gửi từ Hàng chờ xong, trình duyệt nhận đúng từng byte site trả về, kể cả chữ tiếng Việt và file ảnh.
- Số "cần xử lý" ở thanh trên đổi ngay khi có request bắt đầu chờ hoặc vừa được duyệt, luôn bằng số ở menu trái.
- Đổi qua lại giữa nhiều dự án lớn trong một lần mở Burp không còn giữ mãi trong bộ nhớ những API của dự án đã đóng.
- Đưa vài nghìn request từ Burp history vào JCrawl: thông báo "thêm N API mới" đếm khi đã xử lý hết, trước đây chỉ chờ 30 giây nên máy chậm
  báo thiếu (API vẫn được thêm đủ).
- Dự án vài nghìn API đỡ khựng hơn khi máy đang bận: danh sách nhánh không còn được dò lại theo từng API sau mỗi lần có thay đổi.

**Cần biết**

- Luật và thiết lập cũ tự chuyển sang danh sách mới khi mở workspace; luật cũ gồm cả chặn và gửi lại được tách làm hai.
- Công tắc "Trả request về Proxy (cách cũ)" còn giữ tới khi cách gửi mới chạy đúng trong Burp thật với Logger++.
- Bản này chưa chạy thử trong Burp thật, Google Sheet thật và server thật; việc nên thử tay nằm ở [`BURP_CHECKLIST.md`](BURP_CHECKLIST.md), bước 6 đến 10 và 71 đến 82 là của phần Chặn.

## Điểm mới V_16.21_beta

Mọi trang và hộp thoại còn lại theo cùng một kiểu với phần đã làm; gần như việc gì cũng hoàn tác được; bản web có thêm trang so hai vai trò và trang đặt tên trên server
([`GIAO_DIEN_PLAN.md`](GIAO_DIEN_PLAN.md), [`WEB_SERVER_PLAN.md`](WEB_SERVER_PLAN.md) mục W2, W3, S18).

Bản này gồm cả V_16.13 đến V_16.20 (giữ bản 200, làm trên hai máy, nhận diện API, thanh trên và cây mới, Đối chiếu, trang Dự án, trang Server, duyệt trước khi
xuất, bảng Excel trên trình duyệt, mẫu xuất dùng chung), xem các mục bên dưới. Nút nào chuyển đi đâu: [`V16_21_CHO_CU_CHO_MOI.md`](V16_21_CHO_CU_CHO_MOI.md).

![Bảng API](images/v16_21_bang_api.png)

**Các trang làm lại**

- **Cây**: các cột tự chia chiều rộng, không còn cuộn ngang. Chỗ cần xem đứng trước, chip thừa gom vào "+n", đường dẫn dài xem khi rê chuột.
- **Bảng API**, **Ma trận**, **Theo thời gian**, **Lỗi**, **Cần xử lý**, **Vai trò**, **Đang chờ**, **Đẩy lên server**, **Nhật ký**, **Cài đặt**, **Hỗ trợ**: một kiểu bảng, một kiểu nút, tên cột như nhau, số ở trang này khớp số ở trang kia.
- Trang trống nói vì sao trống và bấm gì tiếp. Lọc không ra gì thì có nút Bỏ lọc.
- **Đang chờ** chỉ còn việc thật sự chờ. Trang đẩy chọn cách đẩy trước rồi một nút, mỗi dòng nói round đã có gì. Sửa được danh sách "Luôn đẩy" và "Không bao giờ đẩy".
- **Nhật ký** ghi bằng lời thường. "Request đã bỏ qua" nói rõ vì sao bỏ qua.
- Mọi hộp thoại dùng chung một khung: nút chính ở góc phải, Esc đóng, lỗi hiện ngay dưới ô sai.

**Gửi và soạn request**

- Một cửa sổ **Gửi** thay cho nhiều hộp hỏi. Request đã sửa chỉ được lưu sau khi bạn đồng ý gửi.
- **Soạn request**: chữ đang gõ không bị ghi đè, có danh sách các lần gửi, gửi bằng nhiều vai trò, bản nháp còn nguyên khi đóng. Tiếng Việt và form có file đi nguyên từng byte.
- **Định dạng JSON** không còn đổi chữ hay số; ID dài đọc đúng từng chữ số.
- **Đổi ID rồi gửi**: đổi đúng ID mà API tác động lên, không phải ID đầu tiên của đường dẫn. Kho ID chỉ giữ ID của đúng loại đối tượng.

**Hoàn tác**

- Đổi tên, chuyển, đổi loại, xóa nhánh, xóa API, nhãn, cài đặt, quyền mong đợi: Ctrl Z lùi từng bước. API đã xóa lấy lại được trong hai phút.
- Đổi tên nhánh kéo theo quyền mong đợi và luật chặn của nhánh đó; trùng tên nhánh có sẵn thì nhập vào, không thành hai nhánh cùng tên.

**Bản web**

![So hai vai trò](images/v16_21_so_vai_tro.png)

- **So hai vai trò**: hai kết quả cạnh nhau, tô chỗ khác từng dòng, F3 tới chỗ khác tiếp theo. Số điện thoại, địa chỉ được che tới khi bạn bỏ che. Đánh dấu lỗi, đưa vào Hỏi đáp ngay tại chỗ.
- **Đặt tên trên server**: sửa nhiều tên một lúc, dán cả cột từ Excel, hoàn tác từng bước. Bấm Ghi thì Burp hỏi, đồng ý rồi mới ghi. Tên người khác vừa sửa không bị ghi đè.
- Số liệu và cách gọi giống hệt trong Burp. Đủ mọi dòng, trước đây quá 1.500 hoặc 3.000 dòng thì thiếu mà không báo. 3.000 dòng vẽ lại trong 0,03 giây.
- Không có gì mới thì không gửi lại dữ liệu; trước đây 1,4 MB mỗi hai giây. Để lâu không còn mất kết nối.

![Đặt tên trên server](images/v16_21_dat_ten.png)

**Nhanh hơn**

- Bắt request khi có file chuẩn dài nhanh hơn hơn hai lần, xuất Excel nhanh hơn hai đến ba lần. 5.000 API, 10 vai trò: bắt 2 ms mỗi API, vẽ lại bảng dưới 0,2 giây.

**Sửa**

- **Vai trò**: token mới được dùng cho cả API đã bắt trước đó. Đổi tên vai trò giữ kết quả; kết quả của vai trò đã xóa không lẫn sang vai trò mới cùng tên. Mất mạng không còn bị tính là hết phiên đăng nhập.
- **Kết quả**: mỗi kết quả giữ đúng request đã sinh ra nó. Kết quả cũ vào "Bản cũ" trước khi bị thay.
- **Nhận diện API**: `/1.0/` và `/2.0/`, `/2023-10/` và `/2024-01/` không còn bị gộp làm một; workspace cũ tự tách khi mở. Đường dẫn dài hơn 2.048 ký tự không còn bị cắt.
- **Cách ghép path**: dòng trong file chuẩn có `https://host` vẫn giữ host khi sửa một phần. Regex sai hoặc chạy quá chậm bị từ chối kèm lý do.
- **Workspace**: hai workspace trùng tên thì mở và xóa đúng cái đã chọn. Workspace đang mở ở Burp khác không xóa được. Xóa thì xóa hết, không còn nửa chừng.
- **Chuyển workspace sang dự án**: không còn chép mãi không dừng khi chuyển vào chính nó; request bắt trong lúc chép không mất; hỏng giữa chừng thì không để lại bản dở.
- **Dự án nhóm**: lưu bằng tài khoản thành viên không còn biến người đó thành PIC. Lưu thành viên không đè lên phần người khác vừa sửa. Bấm "Tham gia" hai lần không tạo hai workspace.
- **Cách làm nhóm cũ** (thư mục chung, một máy chủ trong mạng nội bộ) gom vào một cửa sổ, có hoàn tác. Lấy từ Sheet về không còn đẻ ra nhánh "X (+1 nhánh)", và không còn lấy người đẩy cuối làm người tìm ra mọi API.
- **Xuất HAR** có lại trong menu, đủ địa chỉ, nội dung đã giải nén và ảnh.
- **So hai bản**: không coi khác thứ tự field là khác; so được tới 2 MB; token, mật khẩu, phiên đăng nhập được che ở mọi chỗ, kể cả JSON nằm trong chuỗi.
- File loại nhánh hỏng không còn làm mất các loại nhánh. Xuất ngay sau khi bắt không còn trống cột STT.

**Cần biết**

- Phần "Chặn" (Hàng chờ, luật chặn) vẫn như bản trước, sẽ làm ở V_16.22.
- Bản này chưa chạy thử trong Burp thật, Google Sheet thật và server thật; việc nên thử tay nằm ở [`BURP_CHECKLIST.md`](BURP_CHECKLIST.md).

## Điểm mới V_16.20_beta

Mọi file Excel đều chọn được sheet, cột và ngôn ngữ; một nút ra nhiều file; tô phần mới so với lần xuất trước; báo cáo cuối ngày; mẫu dùng chung cho cả nhóm
([`V16_13_PLAN.md`](V16_13_PLAN.md) mục A4, C, Q2, Q3).

Bản này gồm cả V_16.13 đến V_16.19 (giữ bản 200, làm trên hai máy, nhận diện API, thanh trên và cây mới, Đối chiếu, trang Dự án, trang Server, duyệt trước khi
xuất, bảng Excel trên trình duyệt), xem các mục bên dưới.

![Nhiều file một lần](images/v16_20_nhieu_file.png)

**Mọi file đều có mẫu**

- Phân quyền, lỗi, API và file chuẩn, round trên server, Đối chiếu, Danh sách đẩy, bảng đang xem ở Danh sách API: đều duyệt, chọn cột, sửa ô, tiếng Việt hoặc tiếng Anh, mở trên web.
- **Tất cả báo cáo**: một file, mỗi báo cáo một sheet, sheet đầu là **Mục lục** có liên kết tới từng sheet.
- **Nhiều file một lần**: tích các file cần, bấm một nút, ra một thư mục. Lưu thành bộ để dùng lại, ví dụ "Gửi khách hằng tuần". File gửi khách vẫn được duyệt từng file.
- Trang **Đối chiếu** có nút Xuất Excel. Ảnh có thể để cạnh file thay vì nằm trong file, file nhẹ hơn nhiều.
- File không ai chỉnh thì giống bản trước từng ô.

**Có gì mới**

![Tô phần mới so với lần xuất trước](images/v16_20_phan_moi.png)

- Bật **Phần mới**: dòng mới và ô đổi so với lần xuất trước được tô màu, có thêm sheet "Có gì mới" ghi ô nào đổi từ gì sang gì. Cả trên trang, màn duyệt, web và trong Excel.
- **Báo cáo cuối ngày**: API mới, kết quả đổi, câu hỏi trong ngày, việc còn chờ. Chọn được hôm nay hoặc ngày trước.

**Mẫu dùng chung và đi theo máy**

- PIC và PIC phụ: Xuất file > **Mẫu** > **Cho cả nhóm dùng mẫu này**, kèm hoặc không kèm ô đã sửa. Giữ 5 bản trước để lấy lại, kể cả sheet và cột của báo cáo dự án.
- Ai chưa sửa mẫu thì tự theo bản của nhóm. Ai đã sửa thì giữ bản của mình và được báo khi nhóm có bản mới. Ô giống token hoặc mật khẩu không bao giờ được chia sẻ.
- Mẫu, bộ và cách điền file của khách đi theo file `.jcrawl` khi mang việc sang máy khác. Hai máy cùng sửa một mẫu thì giữ cả hai, bản kia có tên "(máy kia)".

**Sửa**

- **Nạp file chuẩn khác**: trạng thái và ghi chú của một dòng không còn dính sang API khác nằm ở đúng dòng đó trong file mới.
- **Google Sheet của nhóm**: chữ bắt đầu bằng `=` (trong câu trả lời, ghi chú, đường dẫn) hiện đúng như đã viết, không chạy thành công thức. Chữ như `1/2` hay `007` không bị đổi thành ngày hay số.
- Sheet "Nhật ký thay đổi" ghi bằng lời ai làm gì với API nào, thay cho dữ liệu thô. Các dòng cũ cũng đọc được.
- Đang xuất mà dự án vừa đổi thì không còn báo lỗi.
- Màn duyệt và bảng trên web: round, danh sách đẩy, Đối chiếu hay bảng Danh sách API vừa đổi thì được báo và lấy số mới; mẫu chưa có số liệu thì nói phải mở trang nào trước.
- Màn duyệt: bảng đang đọc thì vẫn gõ được ngay vào ô tìm khi đọc xong.

**Cần biết**

- File `.jcrawl` có kèm mẫu thì JCrawl trước V_16.20 không mở được: cập nhật cả hai máy.
- Mốc "lần xuất trước" và số liệu từng ngày nằm ở từng máy, không đi theo file `.jcrawl`.

## Điểm mới V_16.19_beta

File Excel sắp xuất mở được ngay trên trình duyệt, nhìn và sửa như Excel; ảnh gửi khách cắt, khoanh, che được tại chỗ ([`WEB_SERVER_PLAN.md`](WEB_SERVER_PLAN.md) mục W1, W4).

Bản này gồm cả V_16.13 đến V_16.18 (giữ bản 200, làm trên hai máy, nhận diện API, thanh trên và cây mới, Đối chiếu, trang Dự án, trang Server, chọn cột khi
xuất), xem các mục bên dưới.

![Bảng Excel trên trình duyệt](images/v16_19_bang_excel.png)

**Bảng Excel trên trình duyệt**

- Ở trang Xuất file hoặc màn duyệt, bấm **Mở trên web**. Trang này và màn duyệt trong Burp là một bản nháp: sửa bên nào bên kia thấy ngay, tắt trình duyệt không mất gì.
- Cột: kéo đổi chỗ, kéo giãn, bấm đúp mép cho vừa chữ, ẩn, hiện, chèn, đổi tên, cố định. Dòng: kéo đổi chỗ, chèn, bỏ khỏi file.
- Ô: gõ thẳng, in đậm, bốn màu, xuống dòng, về chữ gốc. Chép và dán nhiều ô qua lại với Excel thật.
- Xếp A đến Z, lọc theo giá trị, tìm trong sheet, thu phóng, nền tối. Lọc chỉ để xem, dòng bị lọc vẫn có trong file.
- Mọi bước hoàn tác và làm lại được. Phím tắt như Excel. Dữ liệu của dự án không đổi.
- Thấy gì trên trang thì file ra đúng như vậy, kể cả màu, chữ đậm và cột cố định. Xuất xong có nút mở file và tải về.
- Đo với 3.000 dòng, 6 tài khoản: mở trang 1 giây, tìm và xếp dưới 0,02 giây, cuộn mượt.

**Sửa ảnh trước khi gửi khách**

![Sửa ảnh](images/v16_19_sua_anh.png)

- Bấm vào ảnh trong bảng, chọn **Sửa ảnh**: cắt, khoanh, mũi tên, ghi chữ, **che**. Làm được bằng chuột, bút, cảm ứng hoặc chỉ bàn phím.
- Phần che là màu đặc vẽ hẳn vào ảnh mới, không gỡ ra được. Ảnh gửi khách không còn thông tin ẩn (nơi chụp, máy chụp, ghi chú trong file ảnh).
- Sửa một lần, mọi file gửi khách có câu đó đều dùng ảnh đã sửa. File nội bộ và dự án vẫn giữ ảnh gốc. Phần sửa đi theo khi chép sang máy khác.
- Ảnh không mở được hoặc đã đổi từ lúc sửa thì không vào file gửi khách, và JCrawl nói rõ ảnh nào.

**An toàn**

- Trang chỉ mở được từ máy này, có mã riêng, không tải gì từ mạng. Token của server, mật khẩu và header của vai trò không bao giờ lên trang.
- File gửi khách còn token, cookie, email thì trang cũng chưa cho xuất, có nút tới từng ô và che hết.

**Sửa**

- File gửi khách không còn liên kết tới thư mục ảnh trên máy bạn: khách không mở được, mà lại lộ đường dẫn.
- Khi mọi câu hỏi đã gửi, màn duyệt nói "Không còn câu nào chưa gửi" thay vì "Sheet này chưa có dòng nào".
- Cột "Ngày test" rộng thêm để thấy đủ giờ, phút, giây.

## Điểm mới V_16.18_beta

Mọi file Excel xuất ra đều được chọn cột, sửa nhanh và xem đúng như trong file **trước khi xuất** ([`V16_13_PLAN.md`](V16_13_PLAN.md) mục A, B, Q).

Bản này gồm cả V_16.13 (giữ bản 200, không mất workspace, làm trên hai máy), V_16.14 (nhận diện API, history của từng API), V_16.15 (thanh trên, cây,
menu mới), V_16.16 (Đối chiếu, STT cố định) và V_16.17 (trang Dự án, trang Server), xem các mục bên dưới.

![Duyệt trước khi xuất](images/v16_18_duyet.png)

**Trang Xuất file**

- Mọi loại file ở một trang: Hỏi đáp và báo cáo cho khách, báo cáo dự án, file tổng, phân quyền, lỗi, round trên server, file cho Logger++.
- Chọn tài khoản, sheet, **tiếng Việt hay tiếng Anh**, cách đặt ảnh, chỗ lưu. Bảng xem trước ngay bên dưới. Mỗi loại file nhớ lựa chọn của nó.
- Không ghi đè file cũ: trùng tên thì thêm số phía sau. File vừa xuất nằm ở "Đã xuất gần đây".

**Duyệt trước khi xuất**

- Bật tắt, đổi tên, đổi thứ tự cột và sheet; thêm cột của bạn; mỗi tài khoản một file nếu cần. Lưu thành **mẫu** để lần sau dùng lại.
- Sửa ô, bỏ dòng, thêm dòng, dán từ Excel. Những chỗ sửa ở đây chỉ nằm trong file, không đổi dữ liệu dự án, và hoàn tác được (`Ctrl+Z`).
- Cột nội bộ không bao giờ tự lọt vào file gửi khách: cột mới của bản sau luôn tắt cho tới khi bạn bật.
- JCrawl **dò token, cookie, mật khẩu, email, địa chỉ nội bộ** trong file. File gửi khách còn chỗ như vậy thì chưa xuất được: che lại, hoặc xem rồi để nguyên.

**File Hỏi đáp gửi khách**

- Khách chỉ sửa được ô trả lời và chọn trạng thái từ danh sách có sẵn. Ảnh nằm đúng dòng của câu hỏi.
- Nhận lại được dù khách đổi tên file, đổi thứ tự cột, sắp xếp lại dòng, dùng LibreOffice, hay file đang ở tiếng Anh.
- Khách ghi "trao đổi thêm" thì câu đó vào nhóm cần trao đổi, không bị tính là đã trả lời.

**Điền kết quả vào file của khách**

![Điền vào file của khách](images/v16_18_dien_file_khach.png)

- Khách đưa file Excel riêng: chọn cột nào nhận kết quả, ghi chú, câu trả lời, ngày test. JCrawl ghi ra **một bản sao**, giữ nguyên màu, công thức, sheet khác và macro.
- Ô đã có chữ của khách thì giữ, trừ khi bạn chọn ghi đè. Dòng không chắc là API nào thì để trống và nói rõ lý do.

**File tổng nhận sửa tay**

- Gõ thẳng vào file tổng (`excel/BangLamViec.xlsx`) thì lần sau JCrawl **hỏi trước khi ghi đè**. Trước đây những gì bạn gõ bị mất.
- Hộp **Chỗ bạn sửa tay** liệt kê từng ô: trước đó là gì, bạn gõ gì, dự án có đổi từ lúc đó không. Trạng thái, ghi chú, tên, người làm, câu trả lời lấy được
  vào dự án và hoàn tác được. Sắp xếp, đổi tên, chuyển cột đều không làm nhầm dòng.
- Bản bạn sửa luôn được giữ trong `excel/ban-sua-tay`. Chữ trong sheet trống bạn tự thêm vẫn còn sau mỗi lần ghi; màu và độ rộng cột tự chỉnh thì không giữ.

**Chạy nền**

- Xuất và nạp Excel không còn làm Burp đứng. Đo với 3.000 API: cửa sổ chậm nhất 0,1 giây trong lúc xuất.
- Đang ghi mà hỏng giữa chừng (hết chỗ, file đang mở) thì file cũ còn nguyên, không có file cụt.

**Sửa**

- File gửi khách không còn tên người test.
- Tổng quan khi xuất vài tài khoản: hai số từng tính trên mọi tài khoản, giờ tính đúng những tài khoản có trong file.
- Hai câu hỏi trùng mã ngắn có thể nhận nhầm câu trả lời của nhau.
- Câu trả lời gõ tay không còn bị ghi một ngày trả lời tự nghĩ ra.
- Báo cáo gửi khách giờ được đánh dấu đã gửi ở trang Khách hàng, giống file Hỏi đáp.
- Đọc được file Excel có tên phần khác thường hoặc nhiều ô trống. Nạp lại file chuẩn không còn trộn các dòng dạng `/#...`.
- Gộp Excel nhóm kiểu cũ không cho thấy kết quả gộp. Giờ hiện đủ số dòng và số chỗ khác nhau.

## Điểm mới V_16.17_beta

Khu vực **Dự án** làm lại: tab Excel cũ thành các trang riêng, trang Server mới, và mọi hộp thoại dùng chung một khung
([`GIAO_DIEN_PLAN.md`](GIAO_DIEN_PLAN.md), [`WEB_SERVER_PLAN.md`](WEB_SERVER_PLAN.md)).

Bản này gồm cả V_16.13 (giữ bản 200, không mất workspace, làm trên hai máy), V_16.14 (nhận diện API, history của từng API), V_16.15 (thanh trên, cây,
menu mới) và V_16.16 (Đối chiếu, STT cố định), xem các mục bên dưới.

![Danh sách API](images/v16_17_danh_sach_api.png)

**Dự án là một hàng trang**

- Tổng quan, Danh sách API, Hỏi đáp, Khách hàng, Xuất file, Server, Đối chiếu, Đẩy lên server. Cửa sổ hẹp thì hàng trang tự gọn lại.
- Số ở các trang, Hộp việc, thanh trên, bản web và file xuất cùng lấy từ một nơi nên luôn khớp nhau.

**Danh sách API (`Alt+7`)**

- Ba góc nhìn trên cùng một bảng: **Tiến độ** từng tài khoản web, **So với file** chuẩn, và **Phân quyền** (ai gọi được, ai bị chặn, chỗ hai bên khác nhau).
- Lọc, gom nhóm, tìm không dấu. Bôi nhiều dòng để đặt trạng thái, giao người, ghi chú một lần; sai thì hoàn tác. Chi tiết của dòng nằm ngay bên cạnh bảng.
- Nạp file chuẩn có xem trước: cột nào là gì, dòng nào mới, dòng nào mất so với lần nạp trước. Dòng có trong file chuẩn không còn bị đề nghị gộp với nhau.

**Hỏi đáp và Khách hàng**

- Tin nhắn và ghi chú nội bộ của nhóm **không còn đi vào file gửi khách**. Khung bên cạnh cho thấy khách sẽ đọc được những gì.
- Mỗi câu hỏi có số, có cột **Câu** trong file để nhận lại đúng câu trả lời.

**Trang Server (`Alt+8`)**

![Trang Server](images/v16_17_server.png)

- Bốn mục: **Cần làm** (chưa đẩy, chưa có tên, khác mã trả về, server báo lỗ hổng, người khác vừa sửa), **Danh sách**, **Thay đổi**, **Lịch sử ghi**.
- Sửa tên, ghi chú, người làm ngay bên cạnh bảng, hoặc đặt tên theo nhánh cho nhiều dòng một lần. Chữ chưa ghi vẫn còn khi đổi trang hay lấy lại round.
- Trước khi ghi luôn hiện từng dòng để chọn. Trước mỗi dòng JCrawl đọc lại dòng đó; người khác vừa sửa thì bỏ qua và gom lại để bạn chọn giữ bản nào.
- Ghi nhiều dòng dừng được, làm tiếp được và **hoàn tác được cả lần**, kể cả sau khi mở lại Burp. Lịch sử ghi không chứa token hay địa chỉ server.
- Đọc round mất kết nối thì tự thử lại tối đa 3 lần. Lệnh ghi thì không bao giờ tự gửi lại: JCrawl đọc lại dòng đó để biết đã tới server chưa.
- Đổi của người khác xảy ra đúng lúc bạn đang ghi giờ có trong mục Thay đổi (trước đây bị sót). Không rõ ai đổi thì để trống, không ghi nhầm tên người đẩy.

**Hộp thoại**

- `Esc` đóng, `Enter` bấm nút chính. Nút gửi thật, đẩy lên server hoặc xóa hẳn không bao giờ nằm ở phím `Enter`.
- Hộp vừa màn hình 1366 x 768, nhớ kích thước, giữ chữ đang gõ dở. Chọn file nhớ thư mục cuối và hỏi trước khi ghi đè.
- **Bản lưu** của dự án cho thấy từng chỗ khác với bây giờ, lấy lại đúng chỗ đã chọn và hoàn tác được. Cài đặt dự án lấy lại từ bản lưu giờ được áp dụng thật.

**Sửa**

- Lấy round lúc server vừa bớt dòng thì có thể thiếu một dòng mà không báo. Giờ JCrawl nhận ra và đọc lại.
- Bảng đổi cột thì mất các dòng đang bôi.
- Bản con trả về đúng lúc dự án đang được đọc thì API mới của nó có thể nhận STT khác với máy kia.
- Hộp thoại đang đọc file lớn thì không đóng được. Giờ lúc chỉ đọc thì đóng lúc nào cũng được, lúc đang ghi mới phải chờ.
- Giao diện tối của Burp: chữ trên các thanh của trang hơi mờ (4,3:1). Giờ mọi chữ đạt ít nhất 4,5:1 trên mọi nền.
- Danh sách câu hỏi hẹp thì chip lọc chỉ còn chấm màu và số. Giờ chip xuống dòng và giữ đủ chữ.
- Gỡ extension đúng lúc đang gửi request thì Burp có thể ghi một lỗi. Giờ phần còn chờ được bỏ đi yên lặng, không gửi thêm gì.

## Điểm mới V_16.16_beta

Trang mới **Dự án > Đối chiếu**: biết ngay API nào còn thiếu ở Burp history, ở extension hay trên server, và xử lý tại chỗ
([`DOI_CHIEU_PLAN.md`](DOI_CHIEU_PLAN.md)). STT của API không đổi nữa.

Bản này gồm cả V_16.13 (giữ bản 200, không mất workspace, làm trên hai máy), V_16.14 (nhận diện API, history của từng API) và V_16.15 (thanh trên, cây,
menu mới), xem các mục bên dưới.

![Đối chiếu](images/v16_16_doi_chieu.png)

**Trang Đối chiếu (`Alt+0`)**

- Chọn host trước (gõ `*.example.test`, hoặc lấy theo scope của Burp), rồi mọi API của các host đó được xếp vào bốn nhóm việc: có trong history mà chưa có
  trong extension, có trong extension mà chưa lên server, có trên server mà chưa có trong extension, và **Chưa chắc** (là một hay nhiều API).
- Mỗi API nằm trong đúng một nhóm. `/api/orders/1041` và `/api/orders/1042` là một dòng, ghi số lần gọi; chỗ chưa có bằng chứng thì hỏi, không tự gộp.
- Bấm một dòng là thấy bằng chứng: có ở đâu, bản nào sẽ được lấy, vì sao chọn nhánh đó. Bản 200 được chọn trước bản lỗi; đổi bản khác bằng một lần bấm.
- **Thêm vào extension** lấy request và response đã có trong history, không gọi lại site. API chỉ có trên server thì tạo dòng "Chưa gọi".
- **Đẩy lên server** cho xem từng dòng trước, đọc lại round ngay trước khi ghi và bỏ ra những gì người khác vừa đẩy. Bản bị từ chối (403) không tích sẵn.
- **Để sau** và **Bỏ qua** (một API hoặc cả thư mục, có lý do) được nhớ trong workspace, mang theo sang máy khác. Thao tác nào cũng hoàn tác được, trừ đẩy
  lên server.
- Trang này không gửi gì tới site đang test.

![Chọn host để đối chiếu](images/v16_16_chon_host.png)

**STT cố định**

- STT là thứ tự tìm thấy API, đi theo API: đóng mở lại, chuyển nhánh, gộp hai máy đều giữ nguyên. Trên cây, bảng, bản web và mọi file xuất cùng một số.
- **Dự án > Đánh STT** để đánh lại, lấp chỗ trống hoặc dán danh sách số của khách, có xem trước. **Khóa STT** sau khi đã gửi file cho khách.
- Số đang thấy ở bản trước có thể khác sau khi cập nhật, vì trước đây số tính theo chỗ đứng trên cây.

**Mang một phần sang máy khác**

- Tạo bản con chọn được nhánh, và có gói nhẹ không kèm request, response. Dòng nhẹ không bao giờ thay dòng đầy đủ.
- Hai máy cùng sửa một API thì bản kia nằm ở "Bản cũ", không bị thay lặng lẽ.

**Đẩy lên server**

- Mất kết nối giữa chừng thì JCrawl đọc lại round trước khi thử lại, không ghi trùng dòng. Dừng được giữa chừng.
- Nhớ những gì đã đẩy của từng round, nên số "chưa lên server" ở mọi nơi khớp nhau. Số này có thể nhỏ hơn bản trước vì hết đếm trùng.

**Sửa**

- Tách các giá trị vừa gộp rồi, đồng bộ với nhóm lại đưa giá trị cũ trở về.
- Hoàn tác báo xong dù chỗ đó vừa được người khác đổi. Giờ nói rõ là chưa hoàn tác được.
- Phím `Delete`, `Ctrl+Enter`, `Ctrl+R`, `Ctrl+Shift+C` ở trang khác tác động lên API đang chọn ngầm ở Thu thập. Giờ chỉ có tác dụng ở trang Thu thập.
- Thông báo nhỏ che các nút ở cuối trang; hộp thoại thừa khoảng trống hoặc hiện thanh cuộn khi thêm một dòng.
- Hộp việc: dòng "chưa lên server" mở trang Đối chiếu, không còn gửi lại request tới site.

## Điểm mới V_16.15_beta

Giao diện chính làm lại: thanh trên, cây, menu và hộp chuyển nhánh. Danh sách đẩy chọn được từng dòng ([`GIAO_DIEN_PLAN.md`](GIAO_DIEN_PLAN.md)).

Bản này gồm cả V_16.13 (giữ bản 200, không mất workspace, làm trên hai máy) và V_16.14 (nhận diện API, history của từng API), xem hai mục bên dưới.

![Thu thập](images/v16_15_thu_thap.png)

**Cây API**

- Mỗi nhánh cấp 1 một màu. Vạch dọc theo từng cấp cha con, viền trên và trái bao quanh nhánh, khoảng cách rộng hơn giữa hai nhánh, hẹp hơn giữa các API
  cùng nhánh.
- Đang làm ở nhánh nào thì phần còn lại của cây xám đi. Chuyển sang nhánh khác thì màu chuyển theo. Tắt được ở menu của cây.

**Thanh trên**

- Bốn cụm có màu riêng: Bắt, Gửi vai trò, Chặn, Nhánh đích. Nhánh đích hiện đủ đường dẫn, không còn bị cắt; bấm từng phần để đổi, bấm dấu cộng để thêm
  nhánh con.
- Cửa sổ hẹp thì chữ rút gọn trước, nút không biến mất; phần không đủ chỗ nằm trong menu cuối thanh.
- Menu bên trái thu gọn thành icon (`Ctrl+Alt+M`).

**Menu chuột phải**

- Chia theo cụm: xem, gửi, sắp xếp, đẩy, vai trò, thay thế, nguy hiểm. Cùng một việc nằm cùng một chỗ ở cây, bảng API, thanh công cụ và trong Burp.
- Trong Burp: 6 dòng ngắn, gồm **Thêm vào Danh sách đẩy**, **Thay cho API đang lỗi** (xem trước khác nhau rồi mới thay).

**Chuyển API sang nhánh khác**

- Hộp mới: gõ là lọc, không cần dấu; có nhánh gần đây và nhánh gợi ý; tạo nhánh mới ngay tại đó; có hoàn tác.

![Chuyển nhánh](images/v16_15_chuyen_nhanh.png)

**Danh sách đẩy**

- Mỗi dòng một ô chọn, chỉ dòng được chọn mới đẩy hoặc xuất. Bôi dòng không còn quyết định đẩy gì. Đẩy xong thì dòng tự bỏ chọn và ghi "Trên server".
- Đẩy lại dòng đã đẩy thì hỏi trước. Server lỗi 3 lần liền hoặc sai token thì dừng, báo còn bao nhiêu chưa lên.
- Không gửi gì tới site đang test.

![Danh sách đẩy](images/v16_15_danh_sach_day.png)

**Làm tiếp chỗ dở**

- Mở workspace là thấy lần trước đang ở nhánh nào, API cuối cùng, vai trò nào hết hạn đăng nhập, còn bao nhiêu request chưa đẩy. Bấm **Làm tiếp** để về đúng nhánh.

**Chữ trên giao diện**

- Rà lại mọi câu: một thứ một tên (chép, nhãn, luật, trùng, tải lại), hết viết hoa để nhấn, hết mũi tên gõ tay. "Site" là web đang test, "server" chỉ là server theo dõi.

**Sửa**

- Danh sách đẩy của workspace cũ ở lại màn hình và ghi đè lên danh sách của workspace vừa mở.
- Đổi round rồi đẩy thì những gì round cũ đã có không bao giờ lên round mới; đang đẩy mà đổi round thì nửa trước nửa sau vào hai round.
- Workspace chưa lưu ra đĩa làm Burp sinh ra thư mục "(không lưu ra đĩa)".
- Ghi chú đang gõ ở Danh sách đẩy có thể rơi sang dòng khác khi xóa dòng.
- Kéo thả rồi hoàn tác có lúc trả API về một chỗ cũ hơn. API thêm tay từ Burp bị bắt lại thành bản trùng.
- Nhánh tô màu "Cam" lại hiện xanh. Bảng tổng hợp đang ẩn vẫn đếm lại toàn bộ và làm chậm giao diện.
- Câu hỏi xóa nhánh ghi "nhánh nhánh".

## Điểm mới V_16.14_beta

Nhận diện đúng API khi phần thay đổi là số hay chữ, và xem lại mọi lần gọi của từng API trong Burp history ([`NHAN_DIEN_API_PLAN.md`](NHAN_DIEN_API_PLAN.md)).

**Cần biết trước khi nâng cấp**

- **Số API sẽ đổi**: ít đi vì các đường dẫn cùng API được gộp, có chỗ nhiều lên vì `/users/export` không còn bị `/users/{id}` nuốt.
- Workspace cũ giữ nguyên cách đếm cũ cho tới khi bạn xem trước và đồng ý. Có bản sao lưu, hoàn tác được. Workspace mới dùng cách mới ngay.
- Cả nhóm nên nâng cấp cùng lúc: bản cũ không hiểu mẫu đã đánh dấu nên đếm khác.

**Nhận diện API**

- Tự gộp khi trả lời chứng minh là cùng API. Chưa chắc thì để riêng và hỏi ở Hộp việc, không gộp âm thầm. Không lần gọi nào bị bỏ.
- **Đánh dấu {id}**: bôi đen phần thay đổi trên đường dẫn, số hay chữ, một hay nhiều phần, một phần của đoạn cũng được. Có xem trước, có cảnh báo khi
  đường dẫn giống một chức năng khác. Tách lại được ở "Các mẫu đã đánh dấu".
- Cây, bảng API, chặn request, so tài khoản, Excel, server theo dõi, danh sách đẩy và bản web dùng chung một cách hiểu.
- Đã thử với 963 mô tả API công khai (57.957 API): tự gộp nhầm 8.

![Bôi đen phần thay đổi](images/v16_14_danh_dau.png)

**Burp history của từng API**

- Khung chi tiết của API có ba tab: "Request, response", **"Trong Burp history"** và **"Bản cũ"**. Bảng API có thêm cột "Số lần".
- Ba nhóm: Đúng API này, Khác method, Gần giống; thêm ô tìm trong cả history. Chọn một dòng là thấy chỗ khác với bản đang dùng, token và cookie che sẵn.
- **Dùng bản này** thay bản gốc hoặc kết quả của một vai trò; **Đẩy bản này** đưa đúng bản đó lên server; **Thêm làm API riêng** cho lần gọi JCrawl chưa có.
- Không gửi gì tới site đang test.

![Burp history của một API](images/v16_14_history.png)

**Sửa**

- Gộp dữ liệu nhóm không còn làm mất mẫu hay lần gọi khi hai người cùng sửa.

## Điểm mới V_16.13_beta

Không mất dữ liệu, không mất bản 200, và làm được trên hai máy tách biệt ([`V16_13_PLAN.md`](V16_13_PLAN.md)).

**Giữ bản 200, đẩy đúng bản đã có**

- Gửi lại, sửa request hay đổi ID không còn đè lên bản 2xx đã bắt. Bản cũ nằm riêng, xem và lấy lại ở "Bản cũ".
- Workspace từ V_16.12 đang hiện 400 vì gửi lại: mục "Còn bản 200" trong Hộp việc lấy lại bản 200, không gửi gì tới site.
- **Đẩy lên server** ghi đúng request và response đã lưu. Trang Server có "Đẩy n API chưa có" thay cho nút cũ (nút cũ gửi lại request thật).
- Gửi POST, PUT, PATCH, DELETE tới site thì hỏi trước. Không còn đường nào thêm header hay request thử của JCrawl vào site đang test.

**Không mất workspace**

- `state.json` giữ thêm 3 bản cũ. File hỏng hay chép dở thì lấy bản tốt gần nhất, không bao giờ mở trống rồi ghi đè.
- Hai Burp mở cùng workspace, thư mục bị đổi hoặc biến mất: JCrawl dừng ghi, giữ phần mới trong bộ nhớ và hỏi bạn.

**Làm trên hai máy tách biệt**

- Menu workspace > **Làm trên hai máy** > **Tạo bản con mang đi**: ra một file `.jcrawl` có mật khẩu, mang sang máy kia làm tiếp, rồi **Trả về bản cha**. Máy cha tự gộp, cho xem
  trước, chỗ nào hai bên khác nhau thì hỏi, và hoàn tác được. Chép file bằng cách nào cũng được, hai máy không cần nối với nhau.
- Gộp hai workspace bất kỳ cũng dùng cùng cách đó. Lọc API theo máy đã làm: "Làm ở".
- Vai trò, bộ lọc, luật chặn, kiểu tên đi theo dự án. Token, cookie và mật khẩu thì không: phải nhập lại ở mỗi máy.

**Server theo dõi**

- Trang Server với 2.000 API và 500 dòng Excel mở trong khoảng 0,1 giây (trước đây 8 giây, Burp đứng). Trang không mở thì không tính.
- Không đọc lại được dòng trên server thì không ghi. Đổi round giữa chừng thì đợt ghi dừng lại; hoàn tác không bao giờ sang round khác.
- "Thay đổi" cộng dồn cho tới khi bạn bấm "Đã xem hết", kèm ai, lúc nào, có cả ghi chú và người phụ trách.

**Giao diện**

- Menu trái thu gọn thành icon (`Ctrl+Alt+M`).
- Chữ mờ đậm lên cho dễ đọc. Sửa các hộp thoại bị đè nút, mất ô nhập, cắt chữ. Nút của mọi hộp hỏi và hộp chọn file là tiếng Việt.
- "Site" là web đang test, "server" chỉ còn là server theo dõi: "Gửi tới site" và "Đẩy lên server" là hai việc khác nhau.
- Thông báo Danh sách đẩy có nút **Mở**.

## Điểm mới V_16.12_beta (bản ổn định)

Không thêm tính năng. Làm cái đang có dễ dùng, dễ kiểm hơn ([`V16_12_PLAN.md`](V16_12_PLAN.md)).

- **Ít trang hơn, một tầng chuyển:** 12 trang còn 10. **Thu thập** là một trang với 3 cách xem (Theo nhánh / Theo thời gian /
  Bảng API) thay cho 3 trang Cây / Lịch sử / API. **Đẩy lên server** gộp Danh sách đẩy và Tự đẩy đang hỏi (ô hỏi chỉ hiện khi
  Tự đẩy bật hoặc có request đang chờ). Lỗi về Hộp việc. Alt+1..9 theo đúng thứ tự thanh bên.
- **Cài đặt Cơ bản / Nâng cao:** mặc định ẩn 32 tùy chọn ít dùng (và cả mục Repeater); tích "Hiện tùy chọn nâng cao" hoặc gõ
  tìm để thấy. Chỉ ẩn, không đổi giá trị nào. Hai cột cân lại, thẻ không còn giãn cao.
- **Tự kiểm tra** (Cài đặt, Ctrl+K): lưu trữ ghi được không, Bắt, đường gửi Logger++ (Gửi riêng / trả về Proxy), host đã bắt
  nằm ngoài Target Scope, Chặn Proxy và request đang chờ, vai trò bật mà token hết hạn, server theo dõi có token chưa, bản web.
  Mỗi dòng Đạt / Cần xem / Lỗi kèm cách sửa; "Chép kết quả" để gửi khi báo lỗi. Không gửi gì tới web, không hiện token.
- **Tách Engine** (5.444 dòng còn 5.125): cổng chặn và gửi request đã chặn sang `HeldGate`, soạn / gửi tay / Repeater sang
  `RequestComposer`. Không đổi hành vi, mọi test cũ giữ nguyên. Tăng MAJOR (16) vì là thay đổi kiến trúc.
- **Kiểm tra trong Burp thật:** [`BURP_CHECKLIST.md`](BURP_CHECKLIST.md).
- Bản `_beta` từ nay hiện ở **Latest** trên GitHub (không còn pre-release).

## Điểm mới V_15.12_beta

- **Logger++ không thấy request đã chặn, vì sao và cách sửa:** Logger++ chỉ ghi request do extension gửi khi tích **Extender**
  trong Log From, và nếu tích **In scope items only** thì URL phải nằm trong Target Scope của Burp. Giờ trước khi "Gửi lên Server"
  một request đang chặn, nếu URL ngoài Scope, JCrawl hỏi: **Thêm vào Scope rồi gửi** / **Gửi luôn** / **Thôi**. Thông báo sau khi gửi
  nói rõ đường đi (qua Burp, tool Extensions) và Nhật ký ghi cảnh báo khi Logger++ sẽ bỏ qua.
- Tùy chọn mới (Hàng chờ Chặn và Cài đặt): **Gửi xong đẩy luôn lên server theo dõi**: bản request + response thật được ghi thẳng
  vào index của round, không phụ thuộc Logger++ (mỗi bản chỉ 1 lần). Mặc định tắt để không đẩy 2 lần.
- **Danh sách đẩy** (Hộp việc > Danh sách đẩy): trong Burp (HTTP history, Logger, Repeater...) chọn request đã xảy ra, chuột phải >
  **JCrawl: Thêm vào Danh sách đẩy**. Bấm nhiều lần để gom dần; trong JCrawl xem request / response, đổi thứ tự (Lên / Xuống, Alt+mũi tên),
  ghi chú (nhấp đúp), Bỏ trùng, Xóa; xong thì **Xuất file cho Logger++** (Import Json rồi Re Push) hoặc **Đẩy lên server ngay**.
  Không gửi lại gì tới web. Danh sách lưu trong workspace (`push-list.json`), tối đa 500 request.
- **Cây mới:** màu nhánh tô ngang cả hàng qua mọi cột (hàng nhánh đậm, API trong nhánh nhạt, có đường kẻ tách nhánh), cột **Excel** riêng
  (STT dòng Excel, bấm để mở), hàng nhánh gọn: "11 API · 6 chờ · 1 đã xóa" là chữ xám, chỉ việc cần xem mới là ô màu.
- **Thanh trên gọn hơn:** nhãn "Bắt request" / "Gửi theo vai trò" (màn hình rộng), tên nhánh đang crawl đọc được đầy đủ; thanh công cụ Cây
  dùng nút icon cho Mở hết / Thu hết / Tập trung / Cửa sổ riêng (rê chuột để xem tên).
- Chi tiết: `docs/V15_12_PLAN.md`.

![Cây V_15.12](images/v15_12_tree.png)
![Cây V_15.12 (tối)](images/v15_12_tree_dark.png)
![Danh sách đẩy](images/v15_12_push_list.png)

## Điểm mới V_15.11_beta (WCrawl, bản giao diện web, beta)

- Trong Burp bấm **Mở bản web (beta)** ở thanh trạng thái (hoặc Ctrl+K, gõ "web"): trình duyệt mở **WCrawl** với dữ liệu của Burp,
  giao diện kiểu trang quản trị: Tổng quan, API (+ chi tiết), Nhánh, Phân quyền, Lỗi, Vai trò, Chờ xử lý, Excel, Server, Nhật ký, Cài đặt.
- Làm được trên web: bật / tắt **Ghi API**; request **Đang chặn**: Cho qua / Cho qua, không lưu / Để sau / Hủy request; **Chờ đẩy**: Đẩy / Bỏ qua.
  Test quyền, sửa vai trò, ghi server... vẫn làm trong Burp.
- An toàn: chỉ `127.0.0.1`, cổng ngẫu nhiên, khóa ngẫu nhiên mỗi lần mở (link chỉ dùng 1 lần rồi chuyển sang cookie HttpOnly), chặn Host lạ,
  POST phải có header riêng và cùng nguồn, CSP chặt, không tải gì từ Internet. Token / cookie / mật khẩu không bao giờ hiện ở web.
- Kênh **beta** (GitHub đánh dấu pre-release). Chi tiết: `docs/V15_11_PLAN.md`.

![WCrawl Tổng quan](images/v15_11_web_tong-quan.png)
![WCrawl API (tối)](images/v15_11_web_api_2_dark.png)

## Điểm mới V_14.11

- **Sửa "Đưa bản gốc sang Logger++"**: Logger++ (Options > Import Json) chỉ đọc **dòng đầu tiên** của file; file của bản cũ viết nhiều dòng
  nên Logger++ báo "Imported 0 entries". File giờ nằm trên 1 dòng. Tạo lại file từ JCrawl rồi Import Json > Re Push.
- Response dạng luồng (`text/event-stream`, vd API chat AI): bật Burp **Settings > Network > HTTP > Streaming responses > Store streaming responses**,
  nếu không Burp không giữ nội dung response và không có gì để đẩy.

## Điểm mới V_14.10 (giao diện mới, số 14)

### Tự đẩy lên server (mặc định TẮT, bật / tắt tùy ý)
Logger++ của nhóm ghi Repeater + Extender, không ghi Proxy: request bấm trên trình duyệt không lên server, gửi lại thì nhiều API lỗi.
JCrawl giờ ghi **chính request + response vừa xảy ra** thẳng vào Elastic của round, đúng như Logger++ ghi (cùng tên trường, Index = round).
Không gửi lại, không đổi request.
1. **Dự án > Server > Tự đẩy lên server...** (hoặc Ctrl+K gõ "tu day"): bật công tắc, chọn điều kiện:
   chỉ Burp Scope, host / path (`*.shop.vn`, `/api/**`), trừ, **chỉ API có trong Excel** (API ngoài Excel: Hỏi / Đẩy / Bỏ),
   status (2xx / 2xx + 3xx / mọi), method, bỏ file tĩnh, chỉ khi đang Bắt.
2. **API đúp** (server đã có, JCrawl đã đẩy, cùng dòng Excel): **Hỏi tôi** (mặc định) / Luôn đẩy / Không đẩy.
   Hỏi tôi không chặn trình duyệt: dòng vào **Hộp việc > Chờ đẩy lên server** với nút Đẩy / Bỏ / Luôn đẩy API này / Không bao giờ đẩy API này.
   Bản y hệt đã đẩy thì không bao giờ đẩy lại.
3. Kết nối Elastic giống ô Elastic Exporter của Logger++ (địa chỉ, port, Basic / API key, mật khẩu lưu trên máy hoặc chỉ phiên này, proxy công ty).
   **Kiểm tra kết nối** đọc 1 bản ghi mẫu để ghi đúng định dạng Logger++ đang dùng.
4. Chuột phải request trong Burp > **theMythOf-JCrawl: Đẩy lên server ngay (KHÔNG gửi lại)**: hỏi trước rồi ghi.

Elastic: chỉ đọc 1 bản ghi mẫu và **thêm** bản ghi; không sửa, không xóa. Mật khẩu không ghi ra file / log. Gọi Elastic không qua Burp.

### Giao diện mới (giai đoạn 1 của `docs/V13_9_PLAN.md`)
- **Thanh dọc bên trái 5 khu vực**: Thu thập (Cây, API) · Phân quyền (Ma trận, Lỗi, Vai trò) · **Hộp việc** · Dự án (Excel, Server) · Cài đặt.
  **Ctrl+1 .. Ctrl+5** mở khu vực (mở lại trang dùng gần nhất); Alt+1..9 vẫn mở tab cũ.
- **Hộp việc > Tổng hợp**: chờ duyệt, API mới chờ xếp chỗ, lần bắt trùng, chờ đẩy lên server, chưa lên server, chưa đặt tên, lỗi đang mở;
  mỗi loại 1 nút chính. Số đỏ trên thanh dọc = tổng việc.
- **Thanh trạng thái** dưới cùng: Bắt, số API, hàng đợi gửi (bấm để hủy), gửi qua Burp / gửi riêng, round server, Tự đẩy, phiên bản.
- **Ctrl+K** tìm API / nhánh / vai trò và **chạy lệnh** (mọi khu vực, tên tab cũ, server, Tự đẩy, Cổng chặn...); gõ không dấu cũng được.

## Điểm mới V_12.10

### Đưa bản gốc sang Logger++ (không gửi lại)
Request đã xảy ra (vd POST trả 200 lúc chưa bật Logger++) mà gửi lại sẽ ra 400: giờ đẩy đúng bản gốc lên server.
1. Chuột phải request trong **Burp > Proxy > HTTP history** (hoặc Logger, Target, Repeater) > **theMythOf-JCrawl: Đưa bản gốc sang Logger++**,
   hoặc chuột phải API trên cây JCrawl > **Đưa bản gốc sang Logger++** (ưu tiên bản 2xx đầu tiên).
2. Tích dòng cần đẩy (dòng không phải 2xx không tích sẵn) > **Tạo file cho Logger++**: file nằm trong thư mục dự án `bao-cao/logger`, đường dẫn đã chép.
3. Trong Logger++: **Options > Import Json** (chọn file) > kiểm tra cột Exported > khung Elastic Exporter **Re Push**.

Không gửi gì tới web, đúng thời gian gốc, đúng response gốc. Re Push đẩy **mọi** dòng chưa xuất, kể cả dòng khác. Xóa file sau khi nhập (có token / cookie).

### Sửa trên server tracking (tab Server)
- **Sửa tên / Ghi chú / Người phụ trách**: hỏi xác nhận (cũ -> mới), cảnh báo item của người khác, đọc lại item ngay trước khi ghi, **Hoàn tác lần sửa cuối**.
- **Đặt tên theo nhánh JCrawl** cho nhiều item: chọn kiểu tên (Chuẩn JCrawl mặc định, Giống server `Toppage -> Home Page`, Bỏ cấp gốc,
  Chỉ cấp cuối, 2 cấp cuối, STT + đường dẫn, hoặc **Kiểu tên...** tự tạo: dấu nối, đổi chữ, chữ trước / sau với `{method}` `{stt}` `{account}`),
  sửa từng tên trong bảng xem trước rồi ghi. Mặc định chỉ tích item trống tên và item của bạn.
- Bảng có thêm cột Ghi chú, Phụ trách, **Tên khớp nhánh?**; thanh trên cùng có trạng thái round (Todo / Doing / Reviewed...).
- Chỉ dùng `PATCH` các trường name / note / owner. Không bao giờ PUT / DELETE.

### Quy tắc: JCrawl không thêm gì vào request
"Bảo vệ round" (header `X-JCrawl-Skip`) đã tắt.

## Điểm mới V_12.9

- **Màu nhánh**: không còn vẽ trong phần thụt lề (trong giao diện của Burp dải màu đè lên mũi tên mở / đóng nhánh).
  Màu giờ là 1 dải ở mép trái cây + nền nhạt cả dòng (Cài đặt > Giao diện > Màu nhánh trên cây).
- **Tìm lại workspace**: JCrawl tự ghi danh sách workspace đã dùng ra `~/.theMythOfCrawl/recent-workspaces.txt`. Gỡ jar rồi gắn
  lại (kể cả ở thư mục khác) mà Burp quên liên kết thì JCrawl vẫn mở workspace cũ và hỏi xác nhận.
- **Dự án > Tìm workspace cũ trên máy...**: liệt kê mọi workspace JCrawl tìm thấy (nhiều API nhất ở trên) để mở lại.

## Điểm mới V_12.8 (đổi kiến trúc: 11 -> 12)

### Request bị chặn, bấm "Gửi lên Server"
- JCrawl gửi ở luồng riêng qua Burp (Logger++ thấy, tool Extensions); luồng Proxy chỉ chờ tối đa 60 giây để trả
  response thật về trình duyệt. Server trả chậm hơn vẫn được ghi lại.
- Nhật ký ghi từng bước: `CHẶN CHỜ DUYỆT` -> `ĐANG GỬI ... qua Burp (Logger++ thấy)` -> `ĐÃ GỬI LÊN SERVER ... -> HTTP xxx`.
  Không thấy trong Logger++ thì nhìn dòng này để biết đi đường nào (qua Burp / gửi riêng / X-JCrawl-Skip).
- **Hết giờ chờ duyệt** (Cài đặt > Gửi request > *Chờ duyệt tối đa*, mặc định 10 phút): request KHÔNG gửi và được
  **giữ lại trên cây** (trước đây bị hủy không báo, đây là lý do "bấm Gửi mà không thấy gì").
- Bấm Gửi trên thẻ request đã hết giờ (thẻ còn mở): JCrawl **gửi muộn đúng 1 lần** qua Burp; request đã Hủy / đã gửi
  thì báo rõ, không gửi thêm. Không còn thông báo "đã gửi" khi thật ra chưa gửi.
- Request đang bị chặn mà JCrawl gặp lỗi: giữ lại trên cây, không lọt lên server.

### Cây dễ nhìn hơn
- **Mỗi nhánh 1 màu**: dải màu dọc từ icon nhánh xuống hết các mục bên trong, kèm nền nhạt cùng màu.
  Cài đặt > Giao diện: *Màu nhánh trên cây* (Tắt / Dải màu / Dải màu + nền nhạt) và *Màu lấy từ*
  (màu icon / mỗi nhánh lớn 1 màu / chỉ nhánh tôi chọn màu).
- Chuột phải nhánh > **Màu nhánh**: Tự động, 12 màu, hoặc Không tô. Màu đi theo khi đổi tên nhánh.
- *Chỉ mở nhánh đang xem*: mở 1 nhánh thì các nhánh bên cạnh tự đóng.
- Tên nhánh quá dài được rút gọn ở giữa; rê chuột xem đường dẫn đầy đủ.

| Sáng | Tối |
|---|---|
| ![Cây - màu nhánh, sáng](images/v128-cay-mau-nhanh-light.png) | ![Cây - màu nhánh, tối](images/v128-cay-mau-nhanh-dark.png) |

- **Đổi tên nhánh**: hộp gọn (rộng cố định), chỉ sửa tên cuối, thấy "Nằm trong: ...", xem trước *Thành: ...* và số
  nhánh con / API đi theo. Muốn chuyển sang nhánh cha khác thì tích *Sửa cả đường dẫn*.

  ![Đổi tên nhánh](images/v128-doi-ten-nhanh.png)

### Viết lại theo chuẩn PortSwigger (logic giữ nguyên)
- `Extension.initialize()` chỉ lắp ráp; mỗi handler là 1 lớp (`ProxyGateHandler`, `SpoofHttpHandler`,
  `ProxyCaptureHandler`, `CloneMenuProvider`).
- Gỡ extension dừng mọi luồng `JCrawl-...`; jar không kèm Montoya (`verifyJar`); xuất Excel / mở Excel chạy nền.
- `CLAUDE.md` và [`docs/STANDARDS.md`](STANDARDS.md): 12 tiêu chí BApp Store, các ngoại lệ có chủ đích, cách test.

## Điểm mới V_11.8

- Sửa hộp thoại **Server tracking**: mỗi ô một dòng (không còn bị bóp / bị khuất Địa chỉ server, Đường dẫn round), chia phần
  Kết nối server · Round · Bảo vệ round, có giải thích dưới từng ô và thanh cuộn.

## Điểm mới V_11.7: Server tracking (round) là nguồn sự thật

Plan chi tiết: `docs/V11_7_PLAN.md`. Trên server có bao nhiêu API thì tính bấy nhiêu; JCrawl đọc round về để đối chiếu.

- **Tab Server** (Alt+9): Tổng quan (tổng API trên server, theo người đẩy / host / status / ngày, độ phủ Excel chuẩn theo server),
  Danh sách server (đúng thứ tự round), Theo nhánh (từ `name`), **Đối chiếu** (Chỉ có trên server · Chưa lên server · Lệch · Khớp),
  Cần xử lý (chưa lên server, name trống kèm gợi ý tên nhánh, status lệch, vulnerable, dòng Excel chuẩn chưa có), Thay đổi từ lần lấy trước.
- **Cài đặt server**: địa chỉ, đường dẫn round, header (`Authorization: Token {token}`), **token chỉ lưu trên máy này** (không đồng bộ,
  không ghi file / log; gọi server **không qua Burp** để Logger++ không ghi lại token), **Round ID = ô Index của Logger++ > Export > Elastic**
  (lưu theo project Burp), tên server của bạn, tự lấy lại, Logger++ đẩy mỗi N giây.
- **Chống lấy nhầm round**: chỉ nhận số; lần đầu hiện tóm tắt round (số API, người đẩy, host, thời gian, API của bạn) để xác nhận; dòng ghi
  round khác bị loại; cảnh báo khi host không trùng; không đi theo chuyển hướng, không gửi token sang host khác.
- **Cây**: mỗi API có chip **Server** (xanh: đã lên · vàng: lệch status · đỏ: chưa lên server, chưa được tính; `VULN` khi server đánh dấu);
  dòng mờ **"API chỉ có trên server"** ở đúng nhánh theo `name`. Thanh trên có chip **Round 4902**.
- **Xuất Excel round** (`bao-cao/server/Round_<round>_<ngày>.xlsx`): Tổng quan (công thức), Danh sách server, Theo người, Theo nhánh,
  Excel chuẩn × Server, Chưa lên server, Chỉ có trên server, Lệch, Vulnerable, Cần đặt tên, Lịch sử, Thay đổi từ lần trước.
- **Bảo vệ round** (mặc định bật): gửi kiểm thử (vai trò khác, đổi ID, gửi hàng loạt) và GET trùng path chỉ khác giá trị tham số mang header
  `X-JCrawl-Skip: 1`; đặt một lần trong Logger++ > Export > Elastic > Filter: `!(Request.Headers CONTAINS "X-JCrawl-Skip")` thì chúng **không
  tạo dòng thừa** trên server. Nút **Kiểm tra bộ lọc Logger++** tự thử.
- **Xác nhận đã lên server**: sau mỗi lần gửi được tính, JCrawl chờ (Delay của Logger++ + 15 giây), lấy lại round và báo "Đã lên server" /
  "CHƯA thấy trên server" kèm nguyên nhân thường gặp. **Gửi lại lên server các API chưa lên** ở tab Đối chiếu.
- Sửa: workspace tạo bằng "+ Workspace trống trong dự án" giờ cũng được đồng bộ nhóm.

## Điểm mới V_11.6

Plan chi tiết: `docs/V11_6_PLAN.md`.

### Chặn & gửi lên Server

- **Request đang chặn -> "Gửi lên Server"**: JCrawl tự gửi qua Burp (giống gửi lại API đã xong) nên request **luôn tới server và hiện
  trong Logger++** (tool Extensions), kể cả khi trình duyệt đã bỏ kết nối trong lúc bạn duyệt; response thật được trả lại cho trình duyệt.
  Cách cũ (trả về Proxy Burp tự gửi) vẫn có trong Cài đặt > Gửi request; khi đó nếu sau 20 giây không có response, JCrawl gửi bù 1 lần.
- Mỗi lần gửi ghi rõ đường đi: `qua Burp (Logger++ thấy)` / `gửi riêng (Logger++ KHÔNG thấy)`. Khi "Gửi riêng" đang bật, thanh trên có chip
  cảnh báo (bấm để tắt). Nút **Kiểm tra Logger++** gửi 1 GET vô hại `?jcrawl-check=...` để tìm trong Logger++.
- **Phạm vi chặn thêm** (Chặn > Bước 1b): **Trong Scope của Burp**, **danh sách host / domain** (`*.shop.vn`, `api.x.com:8443`), **Loại trừ**
  (không bao giờ chặn), **Chỉ path** (`/api/*`, `/admin/**`), **Chỉ API trong file Excel chuẩn**. Phần "Thử với 1 request" cho biết vì sao.

### Excel chuẩn & cây

- **Cùng 1 dòng Excel trên cùng host = 1 API**: `/api/a/{id}/c/{id}` với ID bất kỳ (số, chữ, uuid), có tiền tố (`/v2/...`, `/tenant/55/...`)
  hay query khác vẫn là 1 API; **khác host luôn tách riêng**. Tải / đổi / bỏ Excel thì JCrawl tự gộp lại (hoặc tách lại) các API đã bắt.
  Chuột phải API > **Vì sao là API mới / trùng?** giải thích khóa gộp và dòng Excel đã khớp.
- **Chip Excel** trên Cây / bảng API **mở thẳng file Excel tại đúng dòng** (bản sao đã chọn sẵn dòng; file gốc giữ nguyên). Chuột phải >
  Excel dòng N: mở file / xem trong tab Excel / chép vị trí. JCrawl giữ đường dẫn file và 1 bản trong `excel-chuan/` của dự án.
- Chip **Q&A n**, **Lỗi n**, kết luận trên Cây bấm được, dẫn thẳng tới chỗ đó; **Alt+← / Alt+→** quay lại / tiến.

### Dự án, Excel, nhóm

- Nút **Dự án** trên thanh trên (thay nút Workspace): **Dự án mới...** (thư mục mới, không cho tạo trong dự án đang mở), **Mở dự án...**,
  **Dự án gần đây**, **Workspace của dự án này** (mỗi tài khoản web 1 workspace), Tổng quan, Làm chung, Nâng cao. Project Burp chưa gắn
  dự án thì JCrawl **hỏi** thay vì tự mở lại dự án cũ.
- Tab **Excel** chỉ còn 4 tab: **Tổng quan** (bạn là ai, việc cần làm, số liệu, nhật ký nhóm) · **Danh sách API** (theo dự án | file Excel
  chuẩn) · **Hỏi đáp & Khách hàng** (Q&A | vòng gửi khách) · **Báo cáo & Xuất**. Đồng đội (cũ) / Phòng LAN chuyển vào Nâng cao.
- **Đổi tên người làm**: ai cũng tự đổi tên mình (PIC đổi được mọi người, có thể khóa); mọi máy đổi theo (`Done (an)` -> `Done (An Nguyễn)`).
- **Nhật ký nhóm**: ai thêm / sửa / gộp tài khoản web, đổi tên, thêm / bỏ mẫu, đổi cài đặt; chấm trên nút Dự án khi có thay đổi chưa xem.
- **Không có Excel chuẩn**: mẫu "Cùng 1 API" **đồng bộ cho cả nhóm**; **Gợi ý gộp API** (các API chỉ khác 1 đoạn path); PIC **Lấy danh sách
  hiện tại làm Excel chuẩn** (cả nhóm tự nhận).

### Hỏi khách hàng

- File gửi khách có sheet **Hướng dẫn** đầu tiên và **mã vòng ẩn**. Khách trả lời qua **link OneDrive** (JCrawl tự thấy file đổi, mỗi phút)
  hoặc **gửi lại qua mail** (Nhập file khách gửi lại... / kéo thả: JCrawl tự nhận ra vòng, kể cả khi khách đổi tên file).
- **Vòng gửi khách hàng**: mỗi vòng 1 dòng: ngày gửi, người gửi, số câu, đã trả lời, **chờ nhận**, trạng thái; thông báo "Khách hàng đã sửa
  vòng N: k mục mới". Mục đã nhận được nhớ, lần sau không hiện lại.

## Điểm mới V_11.5

- **Đồng bộ thêm, luôn bật**: lỗi đã đánh dấu (tab Lỗi), tag, kết quả gửi lại theo vai trò của mọi tài khoản. Cột mới (bật trong **Cột...**):
  Lỗi đã đánh dấu, Tag, Kết quả theo vai trò; Excel > Dự án có lọc **Có lỗi đã đánh dấu**. Ô tài khoản ghi tên người làm: `Done (A) · An`.
- **Chia sẻ chi tiết** (mặc định **tắt**; PIC / PIC phụ bật ở Làm chung > PIC > D): mỗi người gửi thêm request / response của từng API
  (đã che token, cookie, mật khẩu, JWT; tối đa 256 KB mỗi phần) và Cây. Nội dung nằm trong thư mục Drive của dự án, Sheet chỉ giữ chỉ mục.
  Mở bằng **Excel > Dự án > Tài khoản > Xem workspace đồng đội (chỉ xem)**, hoặc nhấp đúp dòng mà chỉ đồng đội gọi được.
- **Ảnh khách hàng** dán vào file phản hồi tới đúng người tạo Q&A (gắn loại "Ảnh khách hàng") và có trong Excel của mọi người.
- **Thành viên** tự Gửi khách hàng / Nhập phản hồi cho tài khoản của mình; kết quả đồng bộ cho cả nhóm.
- **Tài khoản web** (tài khoản đăng nhập website: system, staff, guest...) tách khỏi **người làm** (ha, an, bình...). Mỗi tài khoản web
  1 cột; ô ghi người làm: `Done (an)`, `Done (ha, an)`, `Denied (an) 403`, `Done (ha) · Xung đột: Denied (an) 403`, `OOS (ha, đặt tay)`,
  `Done (khách hàng)`, `Missing`.
- **Danh sách tài khoản web dùng chung** (Excel > Dự án > Tài khoản web > Danh sách...): ai cũng thêm / đổi tên / thêm tên khác / gộp /
  tách, đồng bộ cho cả nhóm, ghi nhật ký. **Tài khoản web tiếp theo...** chọn từ danh sách (không tự gõ tên mới), gõ tên giống tài khoản
  đã có (sys ~ system) thì được hỏi.
- **Tự nhận cùng tài khoản**: cùng người đăng nhập (user trong JWT; chỉ gửi mã băm, không gửi token / tên) thì tự gộp vào 1 cột; tách lại
  được (không tự gộp lại). Hai người lỡ lấy cùng chữ cái cho 2 tài khoản web khác nhau: tự đổi sang chữ trống tiếp theo và báo.
- **Theo người làm**: lọc "Người làm" ở Excel > Dự án; Tổng quan có bảng theo người làm (API đã test, Done, Denied, Error, đặt tay, Q&A).

## Điểm mới V_11.4

Theo `VERSIONING.md`: kiến trúc dự án nhiều tài khoản + đồng bộ nhóm -> tăng MAJOR (10.4 -> 11.4). Plan chi tiết: `docs/V10_5_PLAN.md`.

### Excel > Dự án

![Excel > Dự án](images/v11_du_an.png)

- **Danh sách chuẩn** = file Excel chuẩn, hoặc dựng từ API tài khoản **A** (cao nhất) đã crawl, hoặc cả hai. Mọi tài khoản đối chiếu theo
  danh sách này: tài khoản con thấy **đủ mọi dòng**, dòng chưa gọi = `Missing (B)`.
- Mỗi tài khoản 1 cột: `Done (A)` gọi được · `Denied (B)` 401 / 403 · `Error` · `Missing` · `Doing` (ai đang test) · `OOS`; kèm `Info (A)` / `Q&A (A)`.
- Chuột phải ô tài khoản: **đặt tay** (luôn thắng kết quả crawl). API tài khoản khác tìm thêm hiện **Chỉ B có**, PIC chọn **Thêm vào
  danh sách chuẩn**. Cột **Kết luận phân quyền**: "Cần xem: B gọi được, A bị chặn".
- Cây > ... > **Hiện API tài khoản trên chưa gọi**: mỗi nhánh có thêm dòng mờ liệt kê API còn thiếu.

### Làm chung (Google Sheet + OneDrive của từng người)

- Mỗi người làm trong **workspace riêng** trên OneDrive của mình; **Google Sheet** là nơi đồng bộ (khoảng 12 giây / lần, 2 chiều);
  mỗi người tự có **Excel của tôi** (`excel/BangLamViec.xlsx`) đầy đủ dữ liệu cả nhóm, có ảnh, tự cập nhật.
- **PIC** (Excel > Dự án > Làm chung... > Tôi là PIC): A. dự án, B. chuyển dự án sang OneDrive, C. Google Sheet (Mở Google Sheets ->
  Tiện ích mở rộng > Apps Script -> dán mã JCrawl copy -> Triển khai > Ứng dụng web, Thực thi: Tôi, Ai có quyền: Bất kỳ ai -> dán URL ->
  Kiểm tra kết nối), D. danh sách chuẩn, E. thành viên & quyền (PIC / PIC phụ / Thành viên, giao tài khoản), F. **mã mời** (gửi riêng),
  G. theo dõi.
- **Thành viên** (Tôi là Thành viên): dán mã mời -> chọn thư mục OneDrive của mình -> Tham gia -> đăng nhập tài khoản được giao và crawl.
- Sửa tay trên Google Sheet (cột tài khoản, Ghi chú, "Khách hàng trả lời") được JCrawl kéo về. Hai người ghi khác nhau cùng 1 ô ->
  **Xung đột** cho PIC chọn (Sao lưu... > Xung đột). Chỉ gửi trạng thái, ghi chú, Q&A; **không bao giờ** gửi token / cookie.

### Báo cáo

- **Cột...**: chọn / ẩn / sắp xếp / đổi tên cột (mẫu cột: Nội bộ, Nộp khách hàng, Q&A, tự tạo). **Sổ dự án...**: thêm / xóa / đổi tên /
  lọc sheet (Tổng quan, Tổng hợp, từng tài khoản, Chênh lệch, Ngoài danh sách, Q&A, Chi tiết Q&A, Info, Phân quyền, Nhật ký, sheet lọc
  `missing:B`...) kèm thống kê.
- **Báo cáo > Xuất báo cáo**: cả dự án / tài khoản đang mở / chọn tài khoản, mỗi tài khoản 1 file. **Tổng quan** dùng công thức
  COUNTIFS (tự tính lại khi sửa Tổng hợp) + biểu đồ: Done / Denied / Missing... theo tài khoản, % phủ, hợp / giao, A và B, chỉ A, chỉ B,
  B được mà A bị chặn, Q&A theo tài khoản. File lưu vào `bao-cao/noi-bo | tung-tai-khoan | qa | khach-hang`.

### Q&A, khách hàng, sao lưu

- Q&A: mỗi ảnh là **Bước 1, 2...** / Kết quả thực tế / Kết quả mong đợi / Bổ sung / Ảnh khách hàng, có **tiêu đề + mô tả**; mức độ, cần ai
  trả lời, hạn, **trao đổi nhiều lượt**. Excel có sheet Chi tiết Q&A (bước + ảnh xếp dọc + ô trả lời).
- **Gửi khách hàng**: tạo `bao-cao/khach-hang/vong-N_ngày/goc` (giữ lại) và `chia-se` (share file này cho khách hàng trên OneDrive, Có thể
  chỉnh sửa). **Nhập phản hồi**: so với bản gốc, liệt kê câu trả lời, trạng thái, ghi chú, ảnh khách hàng dán, dòng bị xóa; PIC chọn nhận.
- **Sao lưu...**: bản lưu theo giờ (7 ngày) / ngày (30 ngày), Sao lưu ngay, So sánh & khôi phục, **Dựng lại Google Sheet từ máy này**,
  Dọn dữ liệu Sheet. Mất Sheet -> dựng lại từ máy bất kỳ; mất máy -> workspace trên OneDrive + dữ liệu nhóm trên Sheet.

## Điểm mới V_10.4

Theo `VERSIONING.md`: thêm kiến trúc họ workspace và đổi thuật toán khớp path -> tăng MAJOR (9.4 -> 10.4).

### Crawl từng tài khoản (từ cao xuống thấp)

- **Excel > Tài khoản > Tài khoản tiếp theo...** (hoặc menu Workspace): tạo **workspace con** cho tài khoản kế tiếp. Workspace con có sẵn
  **cây nhánh, luật nhánh, kiểu node và file Excel** của tài khoản trên nhưng **không có API**, nên Cây chỉ chứa API của tài khoản đó
  (không lẫn với hàng trăm API của tài khoản gốc). Workspace con nhớ workspace cha.
- Trên Cây của workspace con, mỗi API có chip **Có ở <tài khoản trên>** hoặc **Mới so với <tài khoản trên>**.
- **Excel > Tài khoản**: ma trận API x tài khoản (Có 200 / -), lọc "chỉ API không phải tài khoản nào cũng gọi được", nút **Mở tài khoản**
  để chuyển giữa các workspace trong họ, **Xuất báo cáo tổng hợp** (.xlsx): Tổng quan · Ma trận tài khoản · API từng tài khoản · Q&A.

### Hỏi đáp (Q&A / Info) có ảnh

- Chuột phải API (Cây / API) -> **Hỏi đáp (Q&A / Info)...**: câu hỏi hoặc ghi chú, **nhiều ảnh** (thêm từ file hoặc **dán Ctrl+V** ảnh
  chụp màn hình), trạng thái (Chờ trả lời / Đã trả lời / Đóng), ô **Khách hàng / dev trả lời**. API tự có tag **Q&A** / **INFO**.
- **Excel > Hỏi đáp**: quản lý mọi câu hỏi (lọc loại, trạng thái, tìm), sửa / trả lời, mở API, **Xuất Excel Q&A**: ảnh được **chèn
  thật vào ô** (mỗi ảnh một cột Ảnh 1, Ảnh 2...), có cột Khách hàng trả lời, Người trả lời, Ngày trả lời, Tài khoản khác gọi được;
  xuất riêng tài khoản này hoặc mọi tài khoản, có thể kèm báo cáo tổng hợp.

### Request bị chặn & Gửi riêng

- Mỗi request đang chờ hiện **Loại**: **API mới** / **Trùng API 12 · 3 lần bắt · nhánh** / **Đã xóa trước đây · chỗ cũ** để quyết định trước khi gửi.
- Gửi đồng loạt: chuột phải request chờ -> **Gửi N request đang chọn** / **Gửi tất cả N request đang chờ** (Hàng chặn cũng có **Gửi tất cả**).
- **Gửi riêng (không qua Logger++)**: JCrawl tự mở kết nối gửi thẳng tới server, không qua Burp, nên Logger / Logger++ không ghi
  (theo PortSwigger: request không đi qua networking của Burp thì Logger không thấy). Có ở menu **Gửi lại**, ở request đang chờ
  (trình duyệt vẫn nhận response thật) và công tắc trong **Cài đặt > Gửi request** cho mọi lần gửi.

### ID dạng chữ: cùng 1 API

- Dòng Excel `/api/a/b/{ID}`: `{ID}` khớp **mọi giá trị**, số hoặc chữ (`15`, `new`, `old`...). Request rơi vào cùng dòng `{ID}` là
  **cùng 1 API**: lần bắt đầu là bản gốc, `/api/a/b/old` sau `/api/a/b/new` là **bản trùng** (request đang chờ hiện "Trùng API n").
  API bắt trước khi nạp Excel được gộp lại tự động khi nạp / sửa Excel.
- Dòng Excel ghi path cụ thể (`/api/a/b/export`) luôn thắng dòng `{ID}`: API đó đứng riêng.
- Không có dòng Excel: chọn các API trên Cây / API -> chuột phải -> **Cùng 1 API...** -> tích đoạn path là ID -> **Gộp thành 1 API**.
  Quản lý / xóa mẫu ở **Cài đặt > Trùng lặp & vị trí > Mẫu path (ID dạng chữ)**.
- Muốn `{id}` chỉ khớp giá trị có chữ số / UUID: **Excel > {...} Placeholder** -> kiểu "Trông giống ID".

### Cây

- **Xóa API** (chuột phải / phím Delete): lần bắt trùng xóa luôn; **bản gốc** hỏi xác nhận rồi **lần bắt kế tiếp thành bản gốc**; API không
  còn lần bắt nào khác cũng hỏi trước (vẫn giữ chỗ).
- **Mở hết / Thu hết** trên thanh Cây; chuột phải nền Cây -> **Mở app: thu gọn hết Cây**.
- **Nhóm** (trước là Cụm): gom API trong một nhánh cho gọn mà không tạo nhánh con (chuột phải API -> Nhóm).

### Nhật ký

- Đổi tên thành **Nhật ký** (Menu / Tùy chọn / Cài đặt). Ghi thời gian phản hồi của từng thao tác, thao tác **chậm** (>= 300 ms), lúc
  **giao diện không phản hồi** (>= 0,8 s), **thói quen** (chuỗi 2–3 thao tác hay lặp lại để rút gọn sau này), tính năng dùng nhiều.
- **Báo lỗi**: nút nhỏ ở đầu mọi cửa sổ, Menu, hoặc **Ctrl+Alt+E**: ghi vấn đề bằng lời của bạn, kèm nơi xảy ra và 15 thao tác vừa làm.
- Xuất **Markdown** hoặc **JSONL** (mỗi dòng 1 sự kiện, dạng máy đọc). Chạy ngầm, giới hạn 4000 sự kiện, không làm chậm extension.

## Điểm mới V_9.4

- **Tài khoản crawl là dòng đầu (00) của tab Vai trò**, sửa y như vai trò khác: Thêm luật / Xóa luật / sửa giá trị / Cách
  (Thay, Thêm, Xóa, Đặt cookie, Xóa cookie). Ví dụ thêm `A: B` -> mọi request gốc JCrawl gửi đều có header `A: B`; khi Lưu, app hỏi
  có áp cho các API đã bắt không. Bật / tắt bằng công tắc của dòng.
- **Sửa request gốc an toàn**: sửa ở khung Request (dòng Tài khoản crawl) rồi bấm **Lưu request**; mọi vai trò dựng lại từ request
  mới. Lần sửa đầu tiên app giữ **bản lúc bắt**: nút **Khôi phục** (hoặc chuột phải -> *Khôi phục request lúc bắt*) đưa về đúng
  method, path, host, header, body ban đầu. Dòng Tài khoản crawl trên Cây hiện chip **Đã sửa**.
- Chuột phải API trên Cây: **Sửa request gốc (tài khoản crawl)...**.
- Nhãn lần bắt: **Gốc · còn 3 bản**; lần bắt lại khi bản gốc đã bị xóa: **Lần 5 · gốc đã xóa · còn 2 bản**.

## Điểm mới V_9.3 - một khái niệm, một tên

Rà soát toàn bộ chữ trên giao diện (khoảng 4.500 chuỗi): mỗi khái niệm chỉ còn **một tên**, nhãn ngắn, số luôn kèm chữ,
không viết hoa toàn bộ, chi tiết để ở tooltip khi rê chuột. Có test tự động chặn tên cũ quay lại.

### Từ điển

| Khái niệm | Tên dùng trong app | Tên cũ (đã bỏ) |
|---|---|---|
| Tài khoản bạn dùng khi crawl | **Tài khoản crawl** | API gốc, Acc Crawl, 00_Original, [API GỐC] |
| Tài khoản giả lập để test quyền | **Vai trò** | Role, Roles |
| Một API đã bắt | **API 12** | #12, G12, API Group |
| Lần bắt lại cùng API | **Lần 5 · gốc API 492** | #5 ← G492 |
| Lần bắt lại đang chờ bạn quyết | **Giữ lần 5?** | Trùng #5 |
| Bản đầu tiên của API | **Gốc · 3 lần** | GỐC · 3 |
| Thư mục trên Cây | **Nhánh** | Sub-folder, Group Path |
| Nhánh nhận request mới | **Nhánh đang crawl** | Đích |
| Gửi lại request | **Gửi / Gửi lại** | Send, Replay, Forward |
| Sửa request rồi gửi | **Sửa & gửi** | Composer |
| Chặn khi crawl + cách gửi lại | **Chặn & gửi lại** (1 cửa sổ) | Bảo vệ dữ liệu, Luật chặn, Action Workbench |
| Các lần bắt cùng API | **Các lần bắt** | Lineage, Bản Gốc & Trùng |
| Tìm nhanh | **Tìm** (Ctrl+K) | Spotlight |
| Dòng trong file Excel | **Excel 200** | #200 |
| API đoán là tải lại | **Tải lại?** | ? Refresh |
| Kết quả 1 vai trò | **Gọi được 200 · Bị chặn 403 · Chưa đăng nhập 401 · Nghi BAC · Chưa kết luận · Lỗi 500 · Chưa gửi** | OK: Thành công (200), INFO: Không đủ quyền (403)... |
| Tóm tắt 1 nhánh | **3/12 cần xem** · **2/2 gọi được** | 5/12 lệch, OK: 2/2 API 2xx |
| Chip đếm trên nhánh | **7 chờ** · **1 đã xóa** | ⧗ 7 · ⊡ 1 |
| Hoạt động của app | **Hoạt động** (Cài đặt) | Log |
| Xuất nhật ký cho Claude | **Nhật ký cho Claude** | |

### Giao diện

- **Thanh trên**: Bắt request **Tắt | Bắt** · gửi tự động **Không gửi | Tự gửi** · **Chờ gửi N** chỉ hiện khi đang có request chờ ·
  **Xử lý N** · **Nhánh** đang crawl · **Chặn: Tắt / Hỏi trước / 200 giả / Cắt**.
- **Tab**: Cây · API · Phân quyền · Lỗi · **Excel** · Vai trò · **Cần xử lý** · Cài đặt (Alt+1..8).
  - Excel là tab riêng (trước nằm trong Báo cáo): *Xuất & làm việc nhóm* · *Đối chiếu file Excel*.
  - Lịch sử nay là chế độ xem trong Cây: nút **Theo nhánh | Theo thời gian** trên thanh công cụ của Cây.
  - Cần xử lý (trước là Duyệt): *Chờ xác nhận* · *Giữ chỗ* · *Lần bắt trùng* · *Lịch sử chỗ*.
- **Chặn & gửi lại**: một cửa sổ, 6 trang: **Tổng quan** (2 câu hỏi: khi crawl chặn hay cho đi; khi gửi lại ID đã dùng thì làm gì)
  · Chế độ · Luật · Kiểm tra · ID & 200 · Hướng dẫn. Mọi nút "Bảo vệ dữ liệu" / "Luật chặn" cũ mở cửa sổ này.
- **Bảng API**: cột Dòng · Vai trò · Kết quả · Trạng thái · Mã · Độ dài · Chênh · Thời gian · Lần gửi · Ghi chú; bộ lọc
  **Đúng hết / Cần xem / Nghi BAC / Lỗi / Chưa gửi / Chờ xác nhận**.
- **Phân quyền**: chú giải gọn (Đúng · Bị chặn · Nghi BAC · Vi phạm · Khác nội dung · Thấy · bị chặn · Chưa rõ), rê chuột để xem nghĩa.
- **Vai trò**: nút **Kiểm tra phiên** (Còn hạn 200 / Hết hạn 401 / Bị chặn 403).
- **Excel**: bảng hiện Đã bắt / Cần xem / Chưa bắt / Ngoài phạm vi / Xung đột / Đang làm. File Excel và Google Sheets vẫn ghi mã
  Done / Info / Missing / OOS / Conflict / Doing để đồng đội dùng bản cũ vẫn đọc được.
- Dữ liệu workspace cũ mở bình thường; dòng "[API GỐC] 00_Original (Acc Crawl)" tự hiện thành "Tài khoản crawl".

## Điểm mới V_9.2 (bản chính thức)

Bản dùng lâu dài: gom V_8.2_beta + nâng thuật toán gửi lại theo vai trò và cách kết luận lỗi phân quyền (theo `VERSIONING.md`:
đổi thuật toán lõi -> tăng MAJOR, 8.2 -> 9.2; kênh `stable`, không còn nhãn beta).

### Gửi lại theo vai trò (chuột phải API trên Cây / API -> **Gửi lại**)

| Mục | Gửi những dòng nào |
|---|---|
| Tất cả | tài khoản crawl + mọi vai trò đang bật |
| Chỉ vai trò | mọi vai trò (như nút Gửi) |
| Chỉ tài khoản crawl | chỉ request gốc |
| Chỉ &lt;vai trò&gt; | đúng vai trò đang chọn trên Cây |
| Chỉ dòng lỗi / nghi BAC | dòng 4xx / 5xx / lệch / NGHI BAC để kiểm tra lại |
| Chọn vai trò... | hộp chọn vai trò (như trước) |
| **Mỗi vai trò 1 bản ghi riêng** | DELETE / PUT / PATCH / POST cho N vai trò, mỗi vai trò 1 ID khác nhau |

### DELETE gửi cho 10 vai trò: làm sao cả 10 lần đều có kết quả thật?

Gửi cùng 1 ID thì vai trò đầu tiên xóa mất bản ghi, 9 vai trò sau chỉ nhận 404 - trông như "bị chặn đúng" nhưng thật ra server
chưa hề kiểm tra quyền (dễ bỏ sót BOLA). **Mỗi vai trò 1 bản ghi** làm như sau:

1. Tìm API tạo **cùng họ API** (vd `POST /api/orders` cho `DELETE /api/orders/{id}`); có thì **tài khoản crawl tạo trước** 1 bản ghi
   cho mỗi vai trò (bản ghi thuộc tài khoản crawl = nạn nhân), lấy ID từ response 2xx.
2. Không có API tạo: lấy các ID **khác nhau** còn dùng được trong **Kho ID** cùng họ API.
3. Gửi DELETE của từng vai trò với ID riêng; **tài khoản crawl gửi cuối** với bản ghi riêng làm dòng đối chứng (mong đợi 2xx).
4. Mỗi dòng ghi lại **ID đã dùng** (cột *Ghi chú* bảng API, chip trên Cây) và **request thật đã gửi** (khung Request hiện đúng
   request ra response đó; HAR / Repeater cũng dùng request này).

Chế độ **Tự động / Đổi ID / Tạo trước** (Luật chặn -> Chế độ, hoặc Bảo vệ dữ liệu câu 2) dùng đúng cách này mỗi khi gửi nhiều vai trò
cùng lúc. Chế độ **Tắt** gửi y nguyên; dòng 404 / 410 do ID đã bị dòng khác dùng sẽ hiện **"Chưa kết luận: ID đã dùng"** thay vì "bị chặn".

### Kết luận lỗi phân quyền ngay trên Cây

Trước đây vai trò thấp gọi được API admin vẫn hiện xanh "OK: Thành công". Nay dòng vai trò hiện kết luận của tab Phân quyền:
**NGHI BAC** (vai trò không thấy chức năng khi crawl mà vẫn gọi được, nội dung giống tài khoản crawl), **VI PHẠM** (trái Quyền mong đợi),
**Chưa kết luận: ID đã dùng**. Dòng nghi BAC -> chuột phải -> *Đánh dấu lỗi...* để đưa vào tab Lỗi.

### Nhật ký cho Claude (Menu / Tùy chọn / Cài đặt mục 8)

Mọi thao tác được ghi theo thứ tự: bấm nút, chọn menu, đổi tab, đổi cài đặt (giá trị trước -> sau), từng lần gửi (API, vai trò, status,
ID đã dùng, chế độ), thông báo của app, lỗi kèm stack trace. **Nhật ký cho Claude** tạo 1 file Markdown gồm Môi trường, Trạng thái
hiện tại, Lỗi gần đây, Dòng thời gian - Copy hoặc Lưu .md rồi gửi cho Claude để nhờ phân tích. Token, cookie, JWT, mật khẩu, tham số
`token=` đều bị che **trước khi** ghi; không có body request / response. File `activity.jsonl` được ghi vào thư mục workspace khi đóng /
đổi workspace hoặc khi mở Nhật ký.

### Logger++ / server quản lý test case

Header đánh dấu `X-JCrawl-Ref` có thêm `bug=API1,API5` khi API có lỗi đang mở (mã OWASP API Top 10 2023), để server gắn test case.

## Điểm mới V_8.2_beta

- **Đánh dấu lỗi (tab Lỗi, Alt+4)**: chuột phải API (Cây / API) hoặc ô trong tab Phân quyền -> *Đánh dấu lỗi...*. Loại lỗi theo
  OWASP API Security Top 10 (2023) với tên ngắn: Dữ liệu người khác (API1 BOLA/IDOR), Vượt quyền (API5 BFLA), Trường cấm (API3 BOPLA),
  Đăng nhập (API2), Không giới hạn (API4), Nghiệp vụ (API6), SSRF (API7), Cấu hình (API8), Lộ thông tin, Khác. Mức độ, trạng thái
  (Nghi ngờ -> Đã xác nhận -> Đã báo -> Đã sửa / Bỏ qua), vai trò, ghi chú. Tab Lỗi có thống kê theo mức độ và loại, lọc, xuất Excel / JSON;
  API có lỗi mang tag **BUG**.
- **Kho ID theo họ API**: chỉ lấy ID từ response **2xx** của **cùng họ API** (`DELETE /api/a/b/c/15` dùng ID do `POST /api/a/b/c` tạo,
  hoặc từ `GET /api/a/b/c` danh sách). DELETE thành công -> ID đánh dấu đã dùng. Bảng Kho ID hiện **Lấy từ** (tạo mới / danh sách /
  đọc được / sửa được / nhập tay) và **API nguồn**.
- **Thanh trên thu gọn được**: chỉ giữ Capture, Crawl/Gửi và Chặn; mọi thứ khác (Đích, Hàng đợi, Trạng thái, Tìm nhanh, Tùy chọn,
  Workspace) vào nút **Menu**.
- **Tên gọi ngắn, rê chuột để xem chi tiết**: chế độ thao tác = Tắt · Tự động · Giữ lại · Bằng chứng 200 · Đổi ID · Tạo trước · Chờ duyệt.
  Cửa sổ "Action Workbench" đổi thành **Luật chặn** với 5 tab: Chế độ · Luật · Kiểm tra (Nhật ký / Thử luật) · ID & 200 · Hướng dẫn.
- **Tab Vai trò mới**: cột *Đăng nhập bằng* hiện Token / Cookie / Không token / Hết hạn thay cho REPLACE: Authorization; thống kê gọn 1 hàng.
- **Cài đặt mục 8**: hiện Sáng / Tối, Màn hình 100%... thay cho mã kỹ thuật (mã vẫn xem được khi rê chuột / Copy chẩn đoán).
- Sửa lỗi: phần Thử luật bị chồng chữ khi cửa sổ hẹp.

## Điểm mới V_7.2_beta

- **Cổng chặn Proxy gọn**: chọn lựa chọn nào thì mới hiện cấu hình của lựa chọn đó (host / host + path / nhánh; giải thích của
  đúng cách chặn đang chọn); phần Thử & luật khác thu gọn; vừa một màn hình, không tràn ngang.
- **Cuộn chuột nhanh** trong mọi cửa sổ và tab (khoảng 3 dòng mỗi nấc thay vì 1 px).
- **Action Workbench = màn hình nâng cao** của cùng danh sách luật mà nút "Chặn: …" và Bảo vệ dữ liệu dùng. Tab "CRUD" đổi tên thành
  **Danh sách luật (thêm / sửa / xóa)**; form tạo luật chỉ mở khi bấm **Tạo luật mới** hoặc chọn 1 luật để sửa (nút **Ẩn form** để thu lại).

## Điểm mới V_7.1_beta — Cổng chặn Proxy trực quan

![Cổng chặn Proxy](images/v71-cong-chan-proxy.png)

Bấm nút **Chặn: ...** trên thanh trên cùng (hoặc menu *Bảo vệ dữ liệu → Cổng chặn Proxy*). Một công tắc + 3 câu hỏi:

| Bước | Hỏi | Lựa chọn |
|---|---|---|
| 1 | **Chặn request nào?** | Mọi host · Chỉ 1 host · 1 host + path (`/api/orders` = mọi path bên dưới, `*` = bất kỳ) · Chỉ khi đang crawl ở 1 nhánh |
| 2 | **Method nào?** | Tích chọn GET / POST / PUT / PATCH / DELETE / HEAD / OPTIONS (mặc định chỉ POST, PUT, PATCH, DELETE) |
| 3 | **Làm gì với request bị chặn?** | **Hỏi tôi trước** (dừng ở Burp, bạn bấm Gửi/Hủy) · **Giữ lại, trả 200 giả cho trình duyệt** · **Chặn hẳn** |

- **"200 giả" nghĩa là gì?** Response 200 giả được trả về cho **trình duyệt**, không phải cho Server: Server **không nhận gì**, trình duyệt tưởng
  thành công và chạy tiếp, request được lưu trong JCrawl để gửi tay / gửi theo role sau. Dùng khi crawl nút Xóa / Hủy / Thanh toán mà không muốn đổi dữ liệu thật.
- **Sơ đồ luồng** Trình duyệt → Burp + JCrawl → Server vẽ lại ngay khi bạn đổi lựa chọn; câu tóm tắt cho biết chính xác cái gì bị chặn, cái gì đi thẳng.
- **Thử với 1 request**: nhập method + URL → biết ngay request đó sẽ bị xử lý ra sao (không gửi gì).
- Công tắc trên thanh trên cùng: BẬT = dùng thiết lập đã lưu · TẮT = tắt mọi chặn, request đi thẳng.
- **Nút bấm luôn có phản hồi**: bấm nút cần chọn dòng trước (Lên / Xuống / Xóa / Bật-Tắt / Format JSON / Gửi / Repeater…) khi chưa chọn
  sẽ hiện nhắc "Chọn … trước"; nếu thao tác gặp lỗi, lỗi hiện ngay cạnh nút và ghi vào tab Cài đặt → Log (trước đây lỗi bị nuốt, trông như
  "bấm không ra gì"); mọi dialog luôn mở trên cửa sổ Burp đang dùng, không bị khuất phía sau.
- Dialog **Bảo vệ dữ liệu**: câu 1 trỏ về Cổng chặn; câu 2 (gửi lại khi ID đã bị xóa) có thẻ **Đầu vào → Đầu ra** cho từng cách
  (Tự động / Gửi nguyên bản / Thay ID còn sống / Tạo bản ghi mới rồi gửi / Dùng lại kết quả 200 cũ).

## Điểm mới V_7.0_beta

Kế hoạch & giải thích đầy đủ: [`docs/V7_PLAN.md`](V7_PLAN.md).

### 1. Tab Cây dạng bảng thẳng hàng (tab mở mặc định)

![Tab Cây V_7.0](images/v7-cay-tree-table.png)

- Nhánh vẫn thụt lề như cây, nhưng **mọi dòng API / role / [CHỜ DUYỆT] vẽ trên cùng một lưới cột**:
  `Nhánh / API | Method | Path | Status | Length | Kết quả Role | Đánh giá · Tag` — API ở nhánh sâu hay nông đều thẳng hàng.
- Kéo mép tiêu đề cột để đổi độ rộng (nhớ lại lần sau), nhấp đúp mép cột để về mặc định.
- `Ctrl+Alt+2` ẩn/hiện khung Request/Response dưới cây · `Ctrl+Alt+0` chỉ còn cây · ô **Crawl bằng** chọn role đang crawl.

### 2. Tab API kiểu Burp HTTP History

![Tab API V_7.0](images/v7-api-light.png)

- Cột `# | Method | Host | Path | Status | Length | Kết quả Role | Nhánh | Đánh giá | Cách gửi lại | Time`; cột ít dùng ẩn mặc định (chuột phải header để bật).
- Cây bên trái chỉ còn nhánh + số đếm để lọc bảng; kéo dòng API thả vào nhánh để chuyển.
- `Ctrl+Alt+1/2/3/H` ẩn/hiện Cây / Chi tiết / Thanh công cụ / Thanh trên cùng · `Ctrl+Alt+0` chế độ Tối đa · nút **Bố cục ▾**.

### 3. Crawl N role không trùng & phát hiện BAC — tab **Ma trận Role**

![Ma trận Role](images/v7-ma-tran-role.png)

- Extension **tự nhận ra role đang crawl** bằng cách so token / cookie của request với rule từng Role (hoặc chọn tay ở ô *Đang crawl bằng*).
- API đã có mà role khác cũng thấy → **không tạo bản trùng**, chỉ ghi thêm vào cột **Thấy bởi**.
- Gửi lại mọi API bằng mọi role → **Gọi được**. Role **không thấy** chức năng trong UI nhưng **gọi được 2xx cùng nội dung** (so độ giống body)
  → **NGHI BAC**. Khai báo **Quyền mong đợi** theo nhánh (ví dụ `Toppage > Admin` chỉ `01_Admin`) → **VI PHẠM** chắc chắn.
- Xuất **test case** (Excel 2 sheet / JSON) cho server quản lý.

### 4. Đẩy sang Logger++ / Xuất HAR

- Nút **Đẩy sang Logger++**: gửi lại mỗi API **1 lần** qua HTTP client của Burp (Logger++ bật log tool *Extensions* sẽ ghi request + response thật).
  Mặc định chỉ API gốc **2xx** và chỉ **GET/HEAD** (POST/PUT/PATCH/DELETE phải bật riêng + xác nhận). Tùy chọn header `X-JCrawl-Ref: API#..;role=..;branch=..`
  để lọc trong Logger++ (mặc định tắt để không để lại dấu vết lạ trên server mục tiêu).
- **Xuất HAR** (không gửi gì) kèm trường `_jcrawl` (API #, nhánh, Thấy bởi, role, đánh giá).

### 5. Làm việc nhóm an toàn với SOC

| Cách | Mạng từ Burp | Ghi chú |
|---|---|---|
| **Thư mục chung** (khuyến nghị) — OneDrive / SharePoint / Google Drive / ổ mạng | **Không** | Mỗi người ghi `jcrawl-team/<tên>.jsonl`, đọc file của người khác mỗi 3 giây; tự nối lại khi mở Burp |
| **Excel nhóm** 6 sheet (Tổng hợp, Ma trận Role, Test case & Bug, Phân công, Xung đột, Theo thành viên) | **Không** | Mỗi người xuất 1 file, một người **Gộp** lại; phát hiện xung đột kiểu Git |
| Google Sheets (đã có) | HTTPS tới Google | Giới hạn Web App trong tổ chức |
| Phòng LAN | Mở cổng | Mặc định chỉ `127.0.0.1`, bắt buộc passcode ≥ 8 ký tự; mở LAN phải bật riêng có cảnh báo |

Chỉ chia sẻ metadata (method, host, path, trạng thái, tag, người tìm) — không bao giờ chia sẻ token / cookie.

### 6. Bảo vệ dữ liệu (thay cho mục Action khó hiểu — từ V_7.1 câu 1 là Cổng chặn Proxy)

![Bảo vệ dữ liệu](images/v7-bao-ve-du-lieu.png)

- **Câu 1** — khi trình duyệt gửi POST/PUT/PATCH/DELETE: *Cho đi bình thường* / *Hỏi tôi trước* / *Giữ lại, không gửi (200 giả)*;
  thêm luật riêng cho method / nhánh / API. Luật hiển thị bằng câu tiếng Việt, đọc từ trên xuống.
- **Thử luật**: nhập method + path + nhánh → biết ngay request sẽ bị xử lý ra sao (không gửi gì).
- **Câu 2** — khi gửi lại mà ID đã bị xóa: *Gửi nguyên bản* / *Thay ID còn sống* / *Tạo bản ghi mới rồi gửi* / *Dùng lại kết quả 200 cũ* / *Tự động*;
  cột **Cách gửi lại** trong bảng API cho biết lần gửi gần nhất đã làm gì.
- Nút **Gộp vào danh sách luật** chuyển mọi công tắc chặn kiểu cũ (giữ ở Proxy, chặn chờ theo nhánh/API, luật Proxy cũ) thành luật — hành vi giữ nguyên, chỉ còn **một nơi** để xem.
  Workbench cũ vẫn ở mục **Nâng cao**.

### 7. Tab gọn hơn

`Cây · API · Ma trận Role · Báo cáo (Lịch sử, Excel) · Roles · Cần xử lý · Cài đặt (Cấu hình, Log)` — `Alt+1..7`.
Thanh trên cùng dùng chữ rõ nghĩa: `API 12 · 6 nhánh`, `Xử lý 7`, `Gửi 0`.

## Tài liệu cũ (README trước V_16.12)

Giữ lại để tra cứu; tên tab, phím Alt và ảnh trong phần này là của các bản cũ.

### Giao diện (Light & Dark)

| Tab API (FlatLaf Light) | Tab API (FlatLaf Dark) |
|---|---|
| ![Tab API - Light](images/api-light.png) | ![Tab API - Dark](images/api-dark.png) |

| Lịch sử trực quan - Heatmap theo Role (Dark) | Tab Roles & JWT Inspector (Light) |
|---|---|
| ![Tab Lịch sử - Dark](images/history-cards-dark.png) | ![Tab Roles - Light](images/roles-light.png) |

### Cài đặt - chỉ cần 1 file

1. Tải **`theMythOf-JCrawl.jar`**: [link tải trực tiếp](https://github.com/hau2212/theMythOf-JCrawl/releases/latest/download/theMythOf-JCrawl.jar)
   (hoặc mục **Releases** bên phải trang repo). GitHub tự build lại mỗi lần có commit mới trên `main`.
2. Để file vào **một thư mục riêng**, ví dụ `D:\Tools\JCrawl\theMythOf-JCrawl.jar`.
   Dữ liệu sẽ được lưu ngay cạnh file: `D:\Tools\JCrawl\theMythOfCrawl_workspace\`.
3. Burp → **Extensions → Installed → Add** → Extension type **Java** → chọn file `.jar` → Next.
   Tab **`theMythOf-JCrawl`** xuất hiện trên thanh tab của Burp.

Không cần cài Jython, Python hay thư viện nào khác. Cần Burp Suite bản mới (có sẵn Java 21; bản 2024 trở lên).

**Cập nhật bản mới:** tải jar mới, ghi đè đúng file cũ (cùng thư mục) → trong Burp, Ctrl + click ô
*Loaded* của extension để nạp lại. Workspace (dữ liệu đã bắt) giữ nguyên.

**Tự build** (cần JDK 21): `gradlew.bat build` (hoặc `./gradlew build` trên Linux/macOS) → file ở
`build/libs/theMythOf-JCrawl.jar` (khi chạy từ `build/libs`, workspace nằm ở thư mục gốc của repo).

#### Gặp lỗi giao diện (mất màu / ô vuông emoji / vẫn thấy giao diện cũ)

1. Mở **Extensions → Installed → chọn `theMythOf-JCrawl` → Output**, kiểm tra dòng nạp:
   `theMythOf-JCrawl 2.0.0 loaded · LAF=... · dark=...`
2. Kiểm tra tên tab trên thanh tab Burp là **`theMythOf-JCrawl`**. Nếu không có dòng Output trên hoặc tên tab vẫn là tên cũ → Burp đang nạp file `.jar` cũ; hãy **Unload / Remove** extension cũ và **Add** lại file `theMythOf-JCrawl.jar` mới nhất.
3. Mở tab **Cấu hình → mục 8. Giới thiệu & chẩn đoán** (hoặc rê chuột vào chip trạng thái trên header) để xem phiên bản, LAF, màu `Panel.background` / `Table.background` / `Component.accentColor`, hệ số scale và cỡ chữ (`90% / 100% / 115%`); bấm **Copy thông tin chẩn đoán** nếu cần gửi kèm ảnh chụp màn hình.

### Dùng nhanh

1. Tab **Roles**: sửa các role mẫu (token / cookie / JWT của từng tài khoản test), tắt role không dùng bằng switch gạt.
   Thẻ **API gốc** ghim trên cùng áp rule trực tiếp lên request đã bắt (nếu bật).
2. Thanh trên cùng (2 hàng gọn): bấm vào **Đích** (dạng **Breadcrumb** tô màu từng cấp) hoặc mũi tên bên cạnh để chọn
   nhánh đích, ví dụ `Toppage > contact > button "send"` - mọi request mới sẽ vào nhánh này cho tới khi bạn đổi.
3. Bật nút gạt **Dừng / Capture** (có chấm đỏ nhấp nháy nhẹ khi đang bắt), duyệt web qua Proxy của Burp. Mỗi API được
   bắt sẽ nhân bản thành 1 API gốc + N role.
4. Gạt **CHỈ CRAWL / GỬI** sang **GỬI** (tự gửi mọi role theo hàng đợi chống 429 có thanh tiến độ mảnh), hoặc chọn API /
   nhánh rồi bấm **Gửi** (`Ctrl+Enter`). Màu trạng thái: xanh lá = OK, vàng hổ phách = role bị chặn / lệch quyền, cam =
   nghi bypass (Guest vẫn 2xx), đỏ = lỗi server, xanh dương = 3xx / chưa gửi, xám = chờ xác nhận vị trí.
5. Pill **Cần xử lý** (thanh trên cùng / tab **Audit**): xác nhận vị trí API mới, API quay về chỗ cũ, API trùng.
6. (Tùy chọn) Tab **Excel** → nạp danh sách API (`STT | PROTOCOL | PATH | POSITION`) để theo dõi độ phủ qua KPI **StatCard**;
   bấm icon Copy ở đầu dòng hoặc `Ctrl+Shift+C` để copy `STT. path`.
7. Xuất kết quả: tab **Lịch sử** → **Xuất** (Excel 7 sheet, báo cáo `.md`, ma trận JSON).

Mọi thao tác chính đều hiển thị thông báo nổi không chặn (**Toast trượt**) kèm nút **Hoàn tác** khi kéo thả di chuyển API, và có icon trợ giúp hình chữ `i` mở popover chi tiết.

### Các tab & điểm mới

| Tab | Nội dung & Cải tiến |
|---|---|
| **Thanh trên cùng** | Thiết kế 2 hàng (`<= 64 px`) vừa màn hình hẹp 1100 px: toggle **Dừng / Capture**, **CHỈ CRAWL / GỬI**, **Hàng đợi**, **Đích** dạng Breadcrumb từng cấp, pill **Cần xử lý**, tìm kiếm nhanh `Ctrl+K`, tùy chọn, tách cửa sổ, Workspace và dải chip thống kê bấm-lọc nhanh |
| **API** | Cây Sub-folder hỗ trợ **kéo thả API sang nhánh khác** (có Hoàn tác) và chip bấm trực tiếp Copy / Excel / Trùng; bảng API có **ô lọc nhanh (`Ctrl+F`)**, **dải chip lọc nhiều trạng thái cùng lúc**, **nhớ độ rộng / thứ tự / ẩn cột** (chuột phải lên header cột để chỉnh, key `tmoc.ui.columns.*`); bảng kết quả role kèm dải tổng hợp `OK / Lệch / Bypass / Lỗi` và luôn ghim hàng **GỐC** ở đầu khi sort; editor Pretty / Raw / Hex của Burp giữ nguyên bên dưới |
| **Lịch sử** | Báo cáo trực quan **HistoryReportView**: dải 8 **StatCard KPI** (nhánh, API, OK, Lệch, Bypass, Lỗi, Chưa gửi, % Excel) + 3 chế độ xem (**Thẻ** theo nhánh kèm ma trận ô vuông heatmap từng role — bấm để nhảy tới đúng API & Role ở tab API; **Ma trận** bảng Role × API tô màu trạng thái; **Văn bản** thuần để đọc/copy) |
| **Roles** | Thẻ **API gốc** ghim đầu; danh sách role dạng thẻ với avatar tròn 2 chữ cái, switch gạt và chip rule màu theo mode (`REPLACE`, `ADD`, `REMOVE`, `COOKIE_SET`, `COOKIE_REMOVE`); **JWT Inspector** tô màu cú pháp JSON header/payload kèm nhãn cảnh báo `exp` hết hạn / còn hạn |
| **Cấu hình** | 8 mục thẻ màu bố cục lưới 2 cột (tự chuyển 1 cột khi hẹp), ô tìm kiếm cài đặt ở trên cùng, placeholder + viền đỏ khi regex sai; **Mục 8** thêm chỉnh **cỡ chữ giao diện (`90% / 100% / 115%`)**, bật/tắt animation nhẹ (`<= 150 ms`) và copy thông tin chẩn đoán |
| **Log** | Cây tải lười nhánh → API → dòng log (giờ monospace + icon Java2D theo loại + tô màu dòng lỗi) kèm ô tìm kiếm và chip lọc **Bắt / Gửi / Lỗi / Di chuyển / Hệ thống** |
| **Excel** | Màn hình chờ **EmptyState** khi chưa nạp file; 4 thẻ KPI độ phủ + chip lọc nhanh + bảng timeline lịch sử các lần gặp (icon kết quả, giờ, vị trí đang đứng → nhánh lưu) |
| **Cây** | Cây lớn kèm thanh **Breadcrumb** theo nhánh/API đang chọn, đồng bộ tiêu đề cửa sổ khi bấm **Mở cửa sổ riêng** |
| **Audit** | 4 tab con dạng thẻ (`tabType=card`) có số đếm: **Cần xử lý** kèm thẻ **Chi tiết quyết định** chứa nút xử lý trực tiếp, **Giữ chỗ**, **API trùng & ẩn**, và **Nhật ký** tô màu theo hành động (hoàn tác được) |

### Phím tắt

| Phím tắt | Chức năng |
|---|---|
| `Ctrl+K` | Mở **Spotlight** tìm kiếm toàn cục (nhảy nhanh tới API theo `#gid` / path / STT Excel, Nhánh, hoặc Role) |
| `Ctrl+F` | Focus ô lọc / tìm kiếm trong tab hiện tại |
| `Ctrl+Shift+C` | Copy `STT. path` cho các API / nhánh đang chọn |
| `Ctrl+Enter` | Gửi API / phạm vi đang chọn qua N Roles |
| `Ctrl+R` | Đẩy API / phạm vi đang chọn sang Burp Repeater |
| `Alt+1` .. `Alt+7` | Chuyển nhanh giữa 7 tab chính (Cây, API, Ma trận Role, Báo cáo, Roles, Cần xử lý, Cài đặt) |
| `Delete` | Xóa các API đang chọn (có hộp thoại xác nhận, vẫn giữ chỗ) |

### Workspace - dữ liệu không mất khi tắt Burp / đổi project

Mọi thứ (request / response, kết quả từng role, cây nhánh, giữ chỗ, file Excel, lượt gặp, bộ đếm, cấu hình cột bảng, cỡ chữ và animation) lưu vào thư mục **`theMythOfCrawl_workspace`** trong thư mục dự án chứa file `.jar`
(chạy từ `build/libs` thì là thư mục gốc của repo):

```
theMythOfCrawl_workspace\
└── <Tên project Burp>\
    └── <Tên workspace>\
        ├── workspace.json      tên, thời gian tạo
        ├── state.json          nhánh, giữ chỗ, Excel, lượt gặp, quy tắc role, bộ đếm
        └── apis\<số API>\      meta.json + request / response gốc và của từng role
```

- Tự lưu mỗi 2 giây, chỉ ghi phần thay đổi; ghi kiểu nguyên tử (tắt Burp đột ngột không hỏng file).
- Mở lại Burp: tự mở workspace dùng gần nhất của project đó. Menu **Workspace**: tạo / mở / xóa, mở thư mục, đổi thư mục gốc.
- `theMythOfCrawl_workspace/` nằm trong `.gitignore`: dữ liệu bắt được (có token, cookie) không bao giờ bị đẩy lên GitHub.

### Hiệu năng (đo bằng `Bench`, 5000 API × 10 role)

| Thao tác | Thời gian |
|---|---|
| Bắt 5000 API (nhân bản 10 role) | ~4.1 s (~0.83 ms / API) |
| Dựng lại cây 5000 API | ~55 ms (mục tiêu <= 80 ms) |
| Nạp lại bảng API 5000 dòng | ~121 ms (mục tiêu <= 150 ms) |
| Dựng báo cáo Lịch sử trực quan (`HistoryReportView`) | ~31–44 ms |
| Lưu workspace | ~0.2–0.5 s |
| Mở lại workspace 5000 API | ~1.7 s |
| Xuất Excel 7 sheet | ~1.2 s |
| Bộ nhớ giữ lại | ~193 MB |

Giao diện chỉ cập nhật phần thay đổi (gom mỗi 200 ms), cây và danh sách thẻ lịch sử chỉ dựng phần tử đang nhìn thấy (virtualization / lazy tree), tab ẩn không vẽ lại, renderer cache màu/font/chip không tạo object thừa khi vẽ.

### Dựng request cho từng role

`src/main/java/themythofcrawl/rolereq/RoleRules.java` dựng request của mỗi role (header / cookie / JWT)
và của profile API gốc từ request đã bắt - giống bản Python. Hành vi được giữ bằng `RoleRulesTest`
(chuyển từ các test của bản Python).

### Kiểm thử

```bat
gradlew.bat test
```

- `CoreTest`, `EngineTest`, `SendDispatcherTest`, `WorkspaceTest`: lõi, bắt / gửi / 429 / giữ chỗ / trùng, lưu & mở lại.
- `RoleRulesTest`: request của từng role (thay / thêm / xóa header, cookie, JWT, profile API gốc, chạy song song).
- `ThemeContrastTest`: kiểm tra độ tương phản WCAG AA (>= 4.5:1 cho token, >= 3:1 cho chữ phụ) trên nền sáng/tối, kiểm tra mọi kit component & icon Java2D, và ràng buộc zero FlatLaf import / zero `new Color(` ngoài `Theme` / zero emoji literal trong `ui/`.
- `ThemedComponentTest`: kiểm tra `ThemedTree`/`ThemedTable` bảo toàn renderer qua `applyTheme` & runtime switch `FlatLightLaf / FlatDarkLaf / FlatIntelliJLaf / FlatDarculaLaf`, bố cục header 1100 px, `HistoryReportView` với 5000 API, `SpotlightDialog`, kéo thả + Hoàn tác, `ColumnMemory`, cỡ chữ, `SearchField`.
- `UiSmokeTest`, `ExtensionLoadTest`: dựng giao diện headless, nạp extension đúng chuẩn Montoya và lưu ra đĩa.
- `UiPreview` / `Bench` (trong `src/test`): chụp ma trận ảnh màn hình trên 4 theme FlatLaf (`-Dlaf=...`, `testImplementation` only — không đóng gói vào `.jar`) và benchmark 5000 API.
