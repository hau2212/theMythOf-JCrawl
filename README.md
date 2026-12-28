# theMythOf-JCrawl - V_16.25_beta

Extension cho Burp Suite (Java 21, Montoya API) để crawl một web app theo chức năng:

- bắt request từ trình duyệt vào **cây nhánh** (trang > chức năng > nút) và danh sách API;
- **gửi lại từng API bằng từng vai trò** (tài khoản test) để tìm lỗi phân quyền;
- **giữ request thao tác ở Proxy** (POST / PUT / DELETE...) cho tới khi bạn quyết gửi hay bỏ;
- giữ **file Excel**, **server theo dõi** và **Logger++** khớp với những gì đã test.

Lịch sử từng phiên bản: [`docs/CHANGELOG.md`](docs/CHANGELOG.md).

![Thu thập, xem theo nhánh](docs/images/v16_12_thu_thap.png)

## Cài đặt

1. Tải file `theMythOf-JCrawl_V_<phiên bản>.jar` ở [Releases > Latest](https://github.com/hau2212/theMythOf-JCrawl/releases/latest).
2. Để file vào một thư mục riêng, ví dụ `D:\Tools\JCrawl\`. Dữ liệu lưu cạnh file jar, trong `theMythOfCrawl_workspace\`.
3. Burp > **Extensions > Installed > Add** > Extension type **Java** > chọn file jar. Tab `theMythOf-JCrawl` xuất hiện.
4. Mở **Cài đặt > Tự kiểm tra**. Dòng nào "Cần xem" hoặc "Lỗi" có ghi cách sửa ngay bên dưới.

Cần Burp 2024 trở lên (đã có Java 21). Không cần Jython hay thư viện nào khác.
Cập nhật: thay file jar mới, trong Burp Ctrl + click ô *Loaded* của extension để nạp lại. Dữ liệu đã bắt giữ nguyên.

## 5 phút đầu

1. **Phân quyền > Vai trò:** thêm mỗi tài khoản test một vai trò (header, cookie hoặc JWT của tài khoản đó), bật vai trò cần dùng.
2. Thanh trên cùng: chọn **Nhánh** (request mới sẽ vào đây, ví dụ `Toppage > Orders > Chi tiết`), rồi bật **Bắt request**.
3. Duyệt web qua Proxy của Burp. API hiện ở trang **Thu thập**.
4. Chọn API hoặc cả nhánh, bấm `Ctrl+Enter` để gửi lại bằng từng vai trò. Kết quả: màu trên cây và **Phân quyền > Ma trận**.
5. Nếu bật **Chặn** (thanh trên), request thao tác bị giữ lại, trình duyệt đợi. Trong **Hàng chờ** bạn chọn **Gửi**, **Giữ trên cây** hoặc **Hủy**.

## Năm khu vực

Thanh bên trái, `Ctrl+1..5`. Mỗi trang có phím `Alt+số` riêng. `Ctrl+K` tìm lệnh, API, nhánh.

| Khu vực | Trang | Dùng để |
|---|---|---|
| **Thu thập** | Thu thập (`Alt+1`) | Mọi API đã bắt, 3 cách xem: Theo nhánh / Theo thời gian / Bảng API |
| **Phân quyền** | Ma trận (`Alt+2`), Vai trò (`Alt+3`) | Vai trò x API: ai gọi được gì; tài khoản test và token |
| **Hộp việc** | Đang chờ (`Alt+4`), Cần xử lý (`Alt+5`), Lỗi (`Alt+6`) | Việc cần quyết: vị trí API mới, API trùng, lỗi đã đánh dấu |
| **Dự án** | Tổng quan, Danh sách API (`Alt+7`), Hỏi đáp, Khách hàng, Xuất file, Server (`Alt+8`), Đẩy lên server (`Alt+9`), Đối chiếu (`Alt+0`) | Tiến độ so với file của khách, câu hỏi, file xuất, round trên server theo dõi, API nào còn thiếu ở đâu |
| **Cài đặt** | Cấu hình, Hoạt động | Tùy chọn (Cơ bản / Nâng cao), nhật ký, Tự kiểm tra |

| Cài đặt (Cơ bản) | Tự kiểm tra |
|---|---|
| ![Cài đặt](docs/images/v16_12_cai_dat.png) | ![Tự kiểm tra](docs/images/v16_12_tu_kiem_tra.png) |

![Theo nhánh](docs/images/v16_24_theo_nhanh.png)

Nhánh nằm bên trái, bấm một nhánh thì bên phải là API của nhánh đó; mỗi nhánh cấp 1 có một màu. **Hiển thị** chỉnh khoảng cách dòng, độ thụt, kiểu icon; giữ Ctrl rồi lăn chuột cũng đổi độ cao dòng.
Hàng nút đủ của thanh trên mở bằng mũi tên hoặc `Ctrl+Alt+B`, nút của một API nằm trong **Thao tác**. Menu trái thu gọn bằng `Ctrl+Alt+M`. Hàng **lọc nhanh** nằm dưới tên nhánh; số như 3/6 là số API đã gửi đủ mọi vai trò. Chuột phải > **Ghim lên đầu**; `Ctrl+Alt+1` thu danh sách thành **dải hẹp**; nút tâm ngắm cho danh sách **đi theo nhánh đang bắt**. Khung dưới chọn **Request / Cả hai / Response** (`Ctrl+Alt+R`), kéo thanh giữa để giãn, **Phóng to** bằng `Ctrl+Alt+4`.

## Hai đường dẫn, một API

`/api/orders/1041` và `/api/orders/1042` là một API. JCrawl tự gộp khi **trả lời chứng minh** hai giá trị là cùng loại; chưa chắc thì
để riêng và hỏi ở Hộp việc. Muốn tự nói: mở API, bấm **Thao tác > Đánh dấu {id}**, bôi đen phần thay đổi (số hay chữ đều được), xem trước rồi lưu.
Mẫu đã đánh dấu chia sẻ cho cả nhóm và tách lại được bất cứ lúc nào.

![Bôi đen phần thay đổi](docs/images/v16_14_danh_dau.png)

## Burp history của từng API

Mở một API, chọn **Burp history**: mọi lần trình duyệt đã gọi API đó, mỗi dòng nói sẵn khác bản đang dùng ở đâu; hai bản nằm ngang hàng, chỗ khác được tô (`F7` tới chỗ tiếp theo).
**Dùng bản này** thay bản đang dùng, bản trước nằm ở **Bản cũ**. Xem hay thay đều không gửi gì tới site đang test. Cookie và token hiện đủ, nhớ che khi chụp màn hình gửi người khác.

![Burp history của một API](docs/images/v16_23_doi_chieu.png)

## Đối chiếu Burp history, extension và server

**Dự án > Đối chiếu** trả lời câu "còn thiếu API nào". Chọn host cần tính (gõ `*.example.test` hoặc theo scope của Burp), mỗi API nằm trong đúng một nhóm:

- có trong Burp history, chưa có trong extension: **Thêm vào extension**, lấy đúng request và response đã có;
- có trong extension, chưa lên server: **Đẩy lên server**, xem từng dòng trước khi đẩy;
- có trên server, chưa có trong extension: thêm từ history, hoặc tạo dòng "Chưa gọi";
- **Chưa chắc**: vài đường dẫn có thể là một API, bạn quyết định gộp hay tách.

Để sau, bỏ qua (có lý do) và mọi thao tác thêm đều hoàn tác được. Trang này không gửi gì tới site đang test.

![Đối chiếu](docs/images/v16_16_doi_chieu.png)

## Xuất file Excel

**Dự án > Xuất file**: chọn loại file, tài khoản, sheet, tiếng Việt hay tiếng Anh, rồi **Duyệt và xuất file**: bật tắt cột, sửa ô, bỏ dòng, thấy đúng những gì sẽ nằm trong file. Nút **Mở trên web** mở cùng
bản đó trên trình duyệt, thao tác như Excel; ảnh gửi khách cắt, khoanh, che được ngay ở đó, ảnh gốc giữ nguyên. **Nhiều file một lần** xuất cả bộ; **Phần mới** tô chỗ đổi so với lần trước.
Khách đưa file riêng thì JCrawl điền kết quả vào một bản sao. Gõ thẳng vào **file tổng** cũng được: JCrawl hỏi rồi mới lấy vào dự án. Hỏi khách thì dùng **Dự án > Khách hàng**: một file dùng mãi, khách ghi vào ô vàng, JCrawl tự đọc câu trả lời. File gửi khách luôn được dò token, mật khẩu trước.

![Bảng Excel trên trình duyệt](docs/images/v16_19_bang_excel.png)

## Trang Server

**Dự án > Server** đọc round trên server theo dõi: việc cần làm, danh sách, ai vừa đổi gì, và lịch sử những lần bạn ghi. JCrawl chỉ sửa tên, ghi chú, người làm và luôn
hỏi trước; dòng người khác vừa sửa thì bỏ qua để bạn chọn. Mỗi lần ghi dừng được và hoàn tác được, kể cả sau khi mở lại Burp.

![Trang Server](docs/images/v16_17_server.png)

## STT của API

STT là thứ tự tìm thấy API và đi theo API: chuyển nhánh, đóng mở lại hay gộp hai máy đều giữ nguyên, trên cây và mọi file xuất là một số. API có trong file
Excel của khách dùng số của file. **Danh sách API > Thao tác > Đánh lại STT** để đánh lại, lấp chỗ trống, dán số của khách, hoặc khóa sau khi đã gửi file.

## Làm trên hai máy

Hai máy không cần nối với nhau. Menu workspace > **Làm trên hai máy** > **Tạo bản con mang đi** ra một file `.jcrawl` có mật khẩu.
Chọn mang tất cả hay chỉ vài nhánh, có hay không kèm request, response. Chép sang máy kia, thêm vào, làm tiếp, rồi **Trả về bản cha**. Máy cha cho xem trước phần gộp, chỗ nào hai bên khác nhau thì hỏi, và
hoàn tác được. Token, cookie và mật khẩu không nằm trong file: nhập lại ở mỗi máy.

## Logger++ không thấy request

Logger++ chỉ ghi request do extension gửi khi đủ các điều sau:

1. Logger++ > Options > Log From: tích **Extender** (bản mới gọi là **Extensions**).
2. Nếu Logger++ tích **In scope items only**: URL phải nằm trong **Target > Scope** của Burp. Tự kiểm tra liệt kê host
   đã bắt nằm ngoài Scope. Khi gửi một request đang chờ mà ngoài Scope, JCrawl hỏi trước: thêm vào Scope rồi gửi, gửi luôn, hay thôi.
3. **Gửi riêng** đang tắt (Cài đặt > Gửi request). Gửi riêng cố ý đi ngoài Burp nên Logger++ không bao giờ thấy.
4. Request đang chờ, bấm "Gửi": JCrawl tự gửi qua Burp, Logger++ thấy. Nếu bật "Trả request về Proxy (cách cũ)" trong
   Cài đặt > Chặn, Logger++ chỉ thấy khi tích ghi **Proxy**.

Thử nhanh: gửi lại một API bất kỳ từ JCrawl rồi tìm path của nó trong Logger++ (cột Tool là Extensions).

Không muốn phụ thuộc Logger++: chuột phải request trong Burp > Extensions > theMythOf-JCrawl > **Thêm vào Danh sách đẩy**, rồi ở **Dự án >
Đẩy lên server** tích các dòng cần đẩy, chọn đường đi (đẩy thẳng hoặc file cho Logger++) rồi bấm một nút. Cả hai dùng đúng request đã xảy ra, không gửi lại tới web.

## Những điều JCrawl không làm

- Không thêm header, tham số hay dấu gì vào request gửi tới web đang test.
- Đẩy request đã xảy ra lên server: không gửi lại tới web.
- Token server theo dõi không ghi ra file, nhật ký, file xuất hay Google Sheet; Tự kiểm tra cũng không hiện token.

## Dữ liệu

Mỗi project Burp có workspace riêng trong `theMythOfCrawl_workspace\<project Burp>\<workspace>\`: request / response, kết quả
từng vai trò, cây nhánh, file Excel đã nạp. Tự lưu mỗi 2 giây, ghi kiểu nguyên tử; mở lại Burp là mở lại workspace gần nhất.
Thư mục này có token và cookie: đừng gửi hay đẩy nó lên git (đã có trong `.gitignore`).

## Kiểm tra trong Burp thật

Test tự động chạy ngoài Burp. Trước khi dùng một bản mới cho dự án thật, chạy các bước trong
[`docs/BURP_CHECKLIST.md`](docs/BURP_CHECKLIST.md).

## Tự build

Cần JDK 21.

```bash
./gradlew build
```

File ở `build/libs/`. Quy tắc code: [`CLAUDE.md`](CLAUDE.md), [`docs/STANDARDS.md`](docs/STANDARDS.md). Đánh số phiên bản:
[`VERSIONING.md`](VERSIONING.md).
