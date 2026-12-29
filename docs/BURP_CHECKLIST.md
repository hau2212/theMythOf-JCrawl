# Kiểm tra trong Burp thật

Test tự động (`./gradlew build`) chạy ngoài Burp với Burp giả. Chúng không chứng minh được những gì chỉ Burp thật làm: Proxy giữ
request, Logger++ ghi hay không, menu chuột phải, nạp và gỡ extension. Danh sách này kiểm phần đó, mỗi khi có
bản mới và trước khi dùng cho dự án thật. Ít thời gian thì làm bước 1 đến 15 và bước cuối trước.

**Dùng web thử của bạn hoặc một web lab, không dùng hệ thống của khách.** Mỗi bước ghi Đạt / Không đạt; bước không đạt thì
chép kết quả Tự kiểm tra (bước 2) và dòng Nhật ký liên quan khi báo lỗi.

Chuẩn bị: Burp 2024 trở lên, trình duyệt đi qua Proxy của Burp, Logger++ đã cài và tích Log From **Extender** (bản mới gọi là
**Extensions**). Một tài khoản test đăng nhập được.

| # | Làm gì | Kết quả đúng | Kết quả |
|---|---|---|---|
| 1 | Extensions > Installed > Add > Java > chọn `theMythOf-JCrawl_V_<bản>.jar` | Tab `theMythOf-JCrawl` hiện ra. Output ghi phiên bản đúng, Errors trống | |
| 2 | Cài đặt > **Tự kiểm tra** | Dòng Burp ghi đúng phiên bản Burp; Lưu trữ "Đạt" với thư mục cạnh file jar. Chép kết quả lại | |
| 3 | Thêm host web thử vào Target > Scope. Chọn nhánh, bật **Bắt request**, mở 2-3 trang | API hiện ở Thu thập, đúng nhánh đã chọn. Đổi 3 cách xem (Theo nhánh / Theo thời gian / Bảng API) đều thấy cùng API | |
| 4 | Tắt Bắt request, tải lại trang | Không thêm API mới | |
| 5 | Phân quyền > Vai trò: thêm 1 vai trò với cookie / token của tài khoản test, bật nó. Chọn 1 API GET, `Ctrl+Enter` | Có kết quả theo vai trò (mã HTTP), Ma trận cập nhật. Logger++ thấy các request này (tool Extensions) | |
| 6 | Bật **Chặn** (Cài đặt > Chặn: Method có POST, Khi chặn thì = Hỏi tôi trước). Trên trình duyệt bấm 1 nút gửi POST | Trình duyệt đợi. Request hiện trong Hàng chờ. Tự kiểm tra (mở lại) ghi "1 request đang chờ duyệt" | |
| 7 | Trong **Hàng chờ** bấm **Gửi 1 request** | Trình duyệt nhận phản hồi, chữ tiếng Việt và ảnh hiện đúng. Nhật ký ghi "Đã gửi tới site ... qua Burp". **Logger++ thấy đúng request đó** | |
| 8 | Bỏ host khỏi Target > Scope. Bật Logger++ "In scope items only". Lặp lại bước 6-7 | Trước khi gửi, JCrawl hỏi: Thêm vào Scope rồi gửi / Gửi luôn / Thôi. Chọn "Thêm vào Scope rồi gửi": host trở lại Scope và Logger++ thấy request | |
| 9 | Lặp lại bước 6, lần này bấm **Hủy 1 request** (ở thanh đỏ trên cây là **Hủy request**) | Request không tới site (Logger++ không có, web không đổi) | |
| 10 | Đặt "Chờ duyệt tối đa" = 1 phút, bật **Tự gửi**. Lặp lại bước 6 và không bấm gì | Sau 1 phút trình duyệt được trả lời; request được giữ trên cây. Site và Logger++ không thấy request nào, cả từ các vai trò khác | |
| 11 | Proxy > HTTP history: chọn 3 request, chuột phải > Extensions > theMythOf-JCrawl > **Thêm vào Danh sách đẩy** | Menu có 6 dòng của JCrawl, nằm gọn trong một mục, có icon màu. Dự án > Đẩy lên server có 3 dòng đã chọn; xem được request / response; sửa ghi chú, bỏ chọn, xóa 1 dòng được | |
| 12 | **Xuất file cho Logger++**, nạp file đó vào Logger++ | Logger++ hiện đúng các request trong danh sách. Web thử không nhận thêm request nào (không gửi lại) | |
| 13 | Cài đặt: bấm "Hiện thêm ... tùy chọn ít dùng" rồi "Ẩn bớt tùy chọn ít dùng"; gõ "Repeater" vào ô tìm | Ẩn bớt thì chỉ còn tùy chọn hay dùng; gõ tìm thì hiện cả dòng ít dùng khớp. Không giá trị nào đổi | |
| 14 | `Ctrl+1..5`, `Alt+1..9`, `Alt+0`, `Ctrl+K` gõ "tự kiểm tra" | Đúng khu vực / trang như README; lệnh mở được Tự kiểm tra | |
| 15 | Đóng Burp và mở lại cùng project | Workspace mở lại, API và vai trò còn nguyên | |
| 16 | Gửi lại một API đang 200 với dữ liệu sai để site trả 400 | API vẫn hiện 200; mở "Bản cũ" thấy lần 400. Đẩy API đó lên server: đẩy bản 200, Logger++ không có thêm request nào tới site | |
| 17 | Mở Burp thứ hai cùng workspace, bắt thêm API ở cả hai | Bên mở sau báo đang tạm dừng ghi và cho chọn cách làm tiếp; không API nào mất | |
| 18 | Đang bắt API thì tắt ngang Burp (Task Manager), mở lại | Workspace mở lại đủ API; nếu file cuối dở dang thì có thông báo đã lấy bản trước | |
| 19 | Menu workspace > Làm trên hai máy > **Tạo bản con mang đi**. Mang file `.jcrawl` sang máy khác, thêm vào, bắt 2 API mới, bấm **Trả về bản cha** | Máy cha cho xem trước phần gộp rồi mới gộp; đủ API cũ và mới, có request và response. Hoàn tác về đúng như trước | |
| 20 | Trên máy thứ hai mở Phân quyền > Vai trò | Có tên vai trò và luật, không có token hay cookie; vai trò thiếu đăng nhập đang tắt | |
| 21 | Dự án > Server: Lấy round, sửa tên một dòng rồi Hoàn tác | Tên đổi rồi trở lại. Đổi sang round khác rồi bấm Hoàn tác thì JCrawl từ chối và nói round nào | |
| 22 | Trình duyệt mở cùng một chức năng với 3 mã khác nhau (ví dụ 3 đơn hàng) | Thu thập còn 1 API với đường dẫn có `{id}`, cột "Số lần" là 3 (đợi vài giây). Chưa chắc thì có câu hỏi ở Hộp việc | |
| 23 | Mở một API có phần thay đổi là chữ, bấm **Đánh dấu {id}**, bôi đen phần đó, lưu, rồi Hoàn tác | Xem trước ghi đúng số dòng gộp; hoàn tác trả về đúng như cũ | |
| 24 | Mở một API, phần **Burp history** | Số dòng bằng số lần gọi API đó trong Proxy > HTTP history. Bấm từng dòng thấy đúng request và response | |
| 25 | Chọn một lần gọi khác, bấm **Dùng bản này**, rồi mở **Bản cũ**, bấm **Dùng lại** | Bản đang dùng đổi rồi trở về. Logger của Burp không có thêm request nào tới site | |
| 26 | Mở một project Burp thật lớn (từ 50.000 dòng history), mở phần **Burp history** | Burp vẫn thao tác bình thường trong lúc đọc. Ghi lại lần đọc đầu mất bao lâu | |
| 27 | Mở một workspace tạo bằng V_16.12 hoặc cũ hơn | Số API giữ nguyên. Hộp việc mời xem trước cách đếm mới; bấm xem trước chưa đổi gì; đồng ý rồi thì hoàn tác được | |
| 28 | Thu nhỏ rồi phóng to cửa sổ Burp, đổi sáng và tối (Settings > User interface) | Thanh trên không mất nút nào, chữ đọc được ở cả hai giao diện; nhánh đích hiện đủ đường dẫn khi đủ chỗ | |
| 29 | Trong Danh sách đẩy bỏ chọn 1 dòng, Đường đi là **Đẩy thẳng lên server**, bấm **Đẩy N request...** (server thử, round thử) | Hộp hỏi có đủ các dòng được chọn. Đẩy xong các dòng đó tự bỏ chọn, cột "Tình trạng" ghi Đã đẩy; dòng kia không lên server; web thử không nhận thêm request nào | |
| 30 | Proxy > HTTP history: chọn lần gọi 200 của một API đang lỗi trên cây, chuột phải > **Thay cho API đang lỗi** | Cho xem khác nhau rồi mới thay; API trên cây hiện 200; hoàn tác được; không có request nào tới site | |
| 31 | Có 2 dòng trong Danh sách đẩy, mở workspace khác, thêm 1 request, rồi mở lại workspace đầu | Mỗi workspace giữ danh sách riêng: 2 dòng và 1 dòng. Khi mở có thông báo **Làm tiếp**, bấm vào về đúng nhánh | |
| 32 | Dự án > **Đối chiếu** (`Alt+0`), bấm **Chọn host**, chọn 2 host của web thử, **Đối chiếu** | Bốn nhóm có số. Lấy vài API trong nhóm "Có trong history": tìm trong cây đúng là chưa có. Burp vẫn thao tác bình thường trong lúc đọc | |
| 33 | Chọn 3 API ở nhóm đó, **Thêm vào extension**, rồi **Hoàn tác** | API hiện ở Thu thập với đúng request và response của history, hoàn tác thì mất. Logger của Burp không có thêm request nào tới site | |
| 34 | Nhóm "Có trong extension, chưa lên server": chọn 3 API, **Đẩy lên server** (server thử, round thử) | Hộp hỏi hiện từng dòng, bản 403 không tích sẵn. Đẩy xong đọc lại round, 3 API sang nhóm Khớp. Logger của Burp không có thêm request nào tới site | |
| 35 | Đẩy nhiều API rồi bấm **Dừng** giữa chừng; tắt mạng rồi thử đẩy | Dừng sau API đang làm dở, phần còn lại vẫn ở nhóm. Mất mạng thì báo "Chưa đẩy gì". Trên server không có dòng trùng | |
| 36 | Mở trang Đối chiếu, duyệt thêm vài trang web, rồi đổi Target > Scope | Có nút **Đọc phần mới** với số API mới, bảng không tự nhảy. Theo scope thì host mới vào scope được tính thêm | |
| 37 | Mở project Burp có từ 50.000 dòng history, mở Đối chiếu | Burp không đứng. Ghi lại lần đọc đầu mất bao lâu; lần sau gần như ngay | |
| 38 | Bắt 3 API, xem STT; chuyển 1 API sang nhánh khác, đóng và mở lại Burp | STT giữ nguyên trên cây, bảng, file Excel xuất ra | |
| 39 | Dự án > **Danh sách API** (`Alt+7`), nạp một file Excel thử, đổi 3 góc nhìn, bôi 3 dòng rồi đặt trạng thái, **Hoàn tác** | Xem trước ghi đúng số dòng của file. Số ở Tổng quan, Danh sách API và bản web giống nhau. Hoàn tác trả về như cũ | |
| 40 | Hỏi đáp: thêm một câu hỏi, một ghi chú nội bộ, rồi Khách hàng > tạo file gửi khách | File có câu hỏi, không có ghi chú nội bộ | |
| 41 | Dự án > **Server** (round thử): đổi tên 3 dòng, **Ghi lên server**, bấm Dừng sau dòng đầu, **Ghi tiếp**, đóng và mở lại Burp, Lịch sử ghi > **Hoàn tác** | Hộp hỏi hiện từng dòng trước khi ghi. Trên server đúng 3 dòng đổi rồi trở lại như cũ | |
| 42 | Sửa một dòng ở JCrawl nhưng chưa ghi; đổi tên chính dòng đó trên web của server; rồi mới ghi | Dòng đó bị bỏ qua, có nút "1 dòng người khác vừa sửa...", chọn giữ bản nào thì đúng bản đó | |
| 43 | Tắt mạng rồi bấm **Lấy lại** ở trang Server | Báo không lấy được và lý do; danh sách cũ còn nguyên; bật mạng, bấm Thử lại thì được | |
| 44 | Dự án > **Xuất file** > Báo cáo cho khách > **Duyệt và xuất file**: tắt một cột, đổi tên một cột, sửa một ô, bỏ một dòng, chọn English, xuất. Mở bằng Excel | File giống hệt bảng đã xem. Dữ liệu trong JCrawl không đổi. Xuất lần nữa ra file mới có số phía sau, không ghi đè | |
| 45 | Xuất **Hỏi đáp** cho khách, mở bằng Excel, trả lời một câu, sắp xếp lại dòng, đổi tên file, rồi nhận lại ở trang Khách hàng | Chỉ sửa được ô trả lời và ô chọn. Ảnh đúng dòng. Câu trả lời vào đúng câu | |
| 46 | Gõ một token giả vào một câu hỏi rồi xuất file cho khách | Không xuất được, chỉ đúng chỗ có token. Bấm che thì xuất được và file không còn token | |
| 47 | Lấy một file Excel có màu, công thức, macro; Dự án > Xuất file > **Điền vào file của khách** | Bản sao mở bằng Excel không báo sửa lỗi. Màu, công thức, macro còn nguyên, chỉ cột đã chọn có thêm kết quả | |
| 48 | **Mở file tổng**, sửa một ghi chú và một trạng thái, thêm một sheet, lưu và đóng Excel trong lúc Burp đang chạy, đợi 1 phút | JCrawl báo có chỗ sửa tay. Lấy vào dự án thì hai chỗ đó đúng, sheet bạn thêm vẫn còn, bản sửa tay nằm trong `excel/ban-sua-tay` | |
| 49 | Đang mở file tổng trong Excel, đổi trạng thái vài API ở JCrawl | Excel không bị báo lỗi, trang Xuất file ghi "File đang mở trong Excel". Đóng Excel thì file được ghi lại | |
| 50 | Dự án > **Xuất file** > Báo cáo dự án > **Mở trên web** | Trình duyệt mở đúng bản đang duyệt. Sửa một ô trên trang thì màn duyệt trong Burp đổi theo, và ngược lại. Burp vẫn thao tác bình thường | |
| 51 | Trên trang: kéo một cột sang chỗ khác, ẩn một cột, tô xanh và in đậm vài ô, **Cố định cột** ở cột Path, dán 3 dòng chép từ Excel, rồi xuất. Mở bằng Excel | File giống hệt trang: thứ tự cột, màu, chữ đậm, cột bên trái đứng yên khi cuộn ngang. Excel không báo sửa lỗi | |
| 52 | Hỏi đáp có ảnh chụp màn hình: trong file Hỏi đáp cho khách bấm vào ảnh > **Sửa ảnh**, che một chỗ, cắt bớt, lưu, rồi xuất | Ảnh trong file đã cắt và che; lưu ảnh từ Excel ra, chỗ che là màu đặc. Ảnh gốc trong Hỏi đáp của JCrawl còn nguyên | |
| 53 | Đóng Burp rồi bấm lưu trên trang còn mở; chép địa chỉ trang sang máy khác | Trang báo mất kết nối với Burp và không nhận sửa thêm. Máy khác không mở được | |
| 54 | Dự án > Xuất file > **Mỗi báo cáo một file**, tích thêm Đối chiếu, bấm **Xuất ... file**; rồi mở **Tất cả báo cáo** bằng Excel | Ra một thư mục có đủ số file ghi trên nút. Trong file tổng, bấm từng dòng ở Mục lục thì tới đúng sheet | |
| 55 | Xuất Báo cáo dự án; bắt thêm 1 API, đổi một ghi chú; bật **Phần mới**, xuất lần nữa, mở bằng Excel | Dòng mới và ô ghi chú được tô, sheet "Có gì mới" ghi đúng hai chỗ đó | |
| 56 | Cuối buổi mở **Báo cáo cuối ngày**, hôm sau chọn lại ngày đó | Đúng những gì đã làm trong ngày; hôm sau xem lại vẫn như vậy | |
| 57 | Dự án làm chung, hai máy: PIC đổi cột của Hỏi đáp nội bộ, Mẫu > **Cho cả nhóm dùng mẫu này**; máy kia chưa sửa mẫu, đợi đồng bộ | Máy kia thấy cột mới. PIC lấy lại bản trước thì cả hai trở lại. Người không phải PIC thấy mục này xám và có lý do | |
| 58 | Trong Google Sheet của nhóm: trả lời một câu hỏi bằng chữ bắt đầu bằng dấu `=`, đợi đồng bộ | Sheet hiện đúng chữ đã viết, không có #ERROR! hay kết quả tính | |
| 59 | Tạo mẫu riêng, tạo bản con `.jcrawl` mang sang máy khác, đổi mẫu ở đó, trả về | Mẫu có ở máy kia và quay về đúng bản đã đổi | |
| 60 | Phân quyền > **Vai trò**: dán token mới cho một vai trò, gửi lại một API đã bắt từ trước khi đổi token | Logger++ thấy request mang token mới, kể cả API bắt từ trước | |
| 61 | Mở một API > **Soạn request**: sửa nội dung có chữ tiếng Việt, chọn 2 vai trò, gửi; đóng cửa sổ rồi mở lại | Đúng 2 request trong Logger++, chữ tiếng Việt nguyên vẹn. Danh sách các lần gửi và chữ đang gõ còn nguyên | |
| 62 | Một API có hai ID trong đường dẫn (ví dụ `/users/{id}/orders/{id}`): **Đổi ID rồi gửi** | ID đơn hàng được đổi, ID người dùng giữ nguyên; xem lại được request trước khi gửi | |
| 63 | Đổi tên một nhánh đang có **Quyền mong đợi** và luật chặn, xem hai chỗ đó, rồi `Ctrl+Z` | Cả hai theo tên mới, hoàn tác thì theo tên cũ. Cây không tự đóng lại | |
| 64 | Xóa 2 API và một nhánh, rồi `Ctrl+Z` từng bước | Mọi thứ trở lại đúng chỗ, đúng STT, kết quả các vai trò còn nguyên | |
| 65 | **Xuất HAR** vài API, nạp vào DevTools của trình duyệt (Network > Import HAR) | Đúng địa chỉ, nội dung đọc được, ảnh xem được. Hộp xuất có nhắc file còn token và cookie | |
| 66 | Bản web > **Ma trận**: bấm một ô, xem **So hai vai trò**, F3 vài lần, bỏ che rồi che lại | Chỗ khác được tô ở cả hai bên. Token không hiện kể cả khi bỏ che | |
| 67 | Bản web > **Đặt tên trên server** (server thử, round thử): dán 3 tên chép từ Excel, bấm **Ghi**, đồng ý trong Burp, rồi **Hoàn tác lần ghi này** | Cửa sổ Burp hiện lên phía trước và hỏi. Trước khi đồng ý, trên server chưa đổi gì. Hoàn tác trả lại tên cũ | |
| 68 | Để bản web mở 10 phút không đụng tới, rồi bấm một trang khác | Trang vẫn chạy, không báo mất kết nối | |
| 69 | Kéo cửa sổ Burp còn khoảng 1000 px, đi qua mọi trang | Không mất nút nào; chỗ thiếu chỗ thì gom vào nút ba chấm hoặc "+n" | |
| 70 | Tạo hai workspace cùng tên ở hai thư mục, bắt 1 API vào cái thứ hai, rồi vào **Mở dự án** xóa cái thứ nhất | Xóa đúng cái đã chọn; API ở cái thứ hai còn nguyên | |
| 71 | Bật **Chặn**, để 3 request đứng lại ở 2 nhánh. Trong **Hàng chờ** sửa nội dung 1 cái (có chữ tiếng Việt), bấm **Chọn hết** rồi **Gửi 3 request** | Site nhận đúng 3 request, cái đã sửa là bản đã sửa, chữ tiếng Việt nguyên vẹn. Trình duyệt nhận đủ phản hồi. Logger++ thấy cả 3 | |
| 72 | Với 1 request đang chờ, bấm **Giữ 1 request trên cây**. Sau đó chọn nó trên cây rồi gửi | Trước khi gửi, site và Logger++ không thấy gì. Gửi từ cây thì Logger++ thấy đúng 1 request | |
| 73 | Chuột phải một nhánh > **Vai trò và luật** > **Chờ duyệt**. Bấm nút gửi POST khi đang crawl ở nhánh đó, rồi ở nhánh khác. Nạp lại extension và làm lại | Chỉ nhánh đã chọn bị dừng, cả sau khi nạp lại. `Ctrl+Z` ngay sau khi đặt thì hết dừng | |
| 74 | Cài đặt > Chặn > **Luật riêng**: thêm luật cho đường dẫn đăng nhập / làm mới token đi thẳng, rồi bật Chặn với mọi POST | Đăng nhập và làm mới token chạy bình thường, POST khác đứng lại | |
| 75 | Tắt **Chặn** ở thanh trên, bấm nút gửi POST, rồi bật lại | Lúc tắt request đi thẳng. Bật lại thì luật và thiết lập còn nguyên | |
| 76 | Cài đặt > Chặn > **Thử một request**: dán một địa chỉ thật, đọc câu trả lời, rồi làm đúng request đó trên trình duyệt | Kết quả trên trình duyệt giống câu trả lời. Dòng mới trong **Nhật ký chặn** ghi cùng luật đó | |
| 77 | Web thử: bắt API danh sách và API DELETE của cùng loại bản ghi, đặt **Cách gửi lại** = Tự động, gửi DELETE bằng 2 vai trò | Logger++ thấy mỗi vai trò xóa một ID khác nhau. **Kho ID** đánh dấu các ID đó đã dùng | |
| 78 | Web thử: API DELETE, **Cách gửi lại** = Tạo trước, chọn API tạo và chỗ lấy ID mới, rồi **Gọi API tạo trước rồi gửi** | Logger++ thấy POST tạo rồi DELETE với đúng ID vừa tạo, mỗi tài khoản một cặp. Request của API không đổi | |
| 79 | Web thử: API POST tạo bản ghi có mã hoặc email không được trùng, chọn **Đổi trường không được trùng rồi gửi** bằng 2 tài khoản | Hai bản ghi mới trên site với hai giá trị khác nhau. Request của API không đổi | |
| 80 | Bật **Trả request về Proxy (cách cũ)** trong Cài đặt > Chặn, làm lại bước 6 và 7, rồi tắt | Trình duyệt vẫn nhận phản hồi. Nếu bước 7 đạt khi công tắc này tắt thì báo lại để bỏ hẳn cách cũ | |
| 81 | Để 1 request đang chờ rồi bỏ tích *Loaded* của extension | Trình duyệt được trả lời ngay, không treo. Request đó không tới site | |
| 82 | Đặt "Khi chặn thì" = giữ lại, trả 200 giả. Trên trình duyệt bấm nút Xóa hai lần thật nhanh | Cả hai request ở trên cây, trình duyệt nhận 200 giả, site và Logger++ không thấy cái nào | |
| 83 | Mở trang Thu thập trong Burp, xem **Theo nhánh**. Đổi giao diện Burp (Settings > User interface > Theme) sáng sang tối rồi ngược lại, đổi cỡ chữ Burp, chuyển qua lại vài tab | Danh sách nhánh giữ đúng độ cao dòng và độ thụt, vạch màu không cắt ngang chữ, không dòng nào bị xén. Mọi bảng cũng vậy, cả sau khi nạp lại extension | |
| 84 | **Hiển thị**: kéo ba thanh Cao mỗi dòng, Thụt mỗi cấp, Cách giữa các tên; giữ Ctrl rồi lăn chuột trên danh sách. Đóng và mở lại Burp | Mọi danh sách và bảng đổi theo ngay, mở lại Burp vẫn như đã chỉnh | |
| 85 | Bấm một nhánh bên trái, kéo một API từ bên phải thả vào nhánh khác bên trái, rồi **Hoàn tác** | Bên phải chỉ có API của nhánh đã bấm. API sang đúng nhánh, hoàn tác thì về chỗ cũ | |
| 86 | Đóng, mở hàng nút của thanh trên (`Ctrl+Alt+B`) và nút **Thao tác** của khung request; nạp lại extension | Mỗi hàng giữ đúng trạng thái đóng hay mở. Khung Request / Response của Burp vừa chỗ, không bị cắt mất dòng nào. `Ctrl+Enter` vẫn gửi khi hàng nút đang đóng | |
| 87 | Mở một API > **Burp history**, chọn một lần gọi khác, bấm nút xuống vài lần, đổi **Chỉ chỗ khác / Tất cả** | Mỗi dòng bên trái nói đúng chỗ khác. Hai bản nằm ngang hàng, chỗ khác được tô. Cookie và token hiện đủ. Không có request nào tới site | |
| 88 | Mở một API, kéo thanh giữa Request và Response sát từng mép, bấm **Request / Cả hai / Response**, đổi **Trên dưới**, bấm hai lần vào thanh giữa. Gõ dở vài chữ vào Request rồi làm lại | Kéo hẹp tới đâu cũng được, bên bị thu mở lại đúng chỗ cũ. Chữ đang gõ, chỗ cuộn và tab Pretty / Raw của Burp còn nguyên | |
| 89 | `Ctrl+Alt+R` vài lần, `Ctrl+Alt+4`, `Ctrl+Alt+1`, `Ctrl+Alt+B` khi đang ở tab theMythOf-JCrawl và khi con trỏ nằm trong ô Request của Burp | JCrawl nhận phím, Burp không làm gì khác. Phím nào Burp giữ thì ghi lại | |
| 90 | Làm bước 88 ở **Lỗi**, **Đẩy lên server** và **Soạn request**; đóng rồi mở lại Burp | Mỗi trang nhớ kiểu xem của nó. Theo nhánh và Bảng API dùng chung một kiểu | |
| 91 | Bấm từng nút lọc ở một nhánh, đếm số dòng, rồi sang **Bảng API**. Gửi một API chưa gửi trong lúc đang lọc **Chưa gửi** | Số trên nút bằng số dòng, sang Bảng API vẫn lọc như vậy. API vừa gửi còn ở đó cho tới khi bạn chọn cái khác | |
| 92 | Gửi một nhánh 5 API bằng 2 trong 3 vai trò, xem số ở nhánh, gửi nốt vai trò còn lại, rồi tắt một vai trò | Lúc đầu 0/5 với vạch vàng, sau đó 5/5 màu xanh. Tắt một vai trò thì vẫn 5/5 | |
| 93 | Ghim 3 nhánh, kéo đổi thứ tự trong nhóm **Đã ghim**, kéo một API thả vào nhánh ghim, đổi tên một nhánh ghim, nạp lại extension | Thứ tự và tên đúng sau khi nạp lại, API sang đúng nhánh thật, `Ctrl+Z` trả về | |
| 94 | `Ctrl+Alt+1` để có dải hẹp, rê chuột lên từng ô, bấm một ô, kéo một API thả vào một ô | Hiện tên đầy đủ và tiến độ, bên phải đổi theo, API sang đúng nhánh. Bảng API rộng hơn | |
| 95 | Đang bật bắt request, bấm trên trình duyệt ở hai chức năng thuộc hai nhánh, chờ 1 giây sau mỗi lần. Không đụng vào Burp | Danh sách mở đúng nhánh vừa bấm, dòng API sáng khoảng 6 giây. API đang mở ở khung dưới không đổi. Trình duyệt không chậm đi | |
| 96 | Vừa cuộn bảng API vừa để trang tải thêm request; rồi mở menu chuột phải và làm lại; rồi bấm nút **... API mới ở ...** | Danh sách đứng yên trong lúc bạn đang làm. Bấm nút thì tới đúng dòng mới | |
| 97 | Mở một trang tự gọi lại API mỗi vài giây (kiểm thông báo) và ngồi yên xem nhánh khác | Dòng đó có sáng nhưng danh sách không bị kéo về | |
| 98 | **Khách hàng** > **Chọn thư mục OneDrive...**, tạo file với 3 câu có ảnh. Mở file bằng Excel trên máy, rồi bằng Excel trên web | Mở không báo lỗi. Phần có ô vàng đứng yên khi cuộn ảnh, ảnh rõ, các nút chuyển sang đúng câu. Ghi vào ô vàng được ở cả hai nơi | |
| 99 | Trong file đó: ghi một câu trả lời, dán một ảnh chụp màn hình cạnh câu hỏi, ghi vài chữ ra ngoài ô vàng. Đợi khoảng 2 phút | Ô chuyển xanh, số câu chưa trả lời giảm. JCrawl báo có trả lời mới, hiện ảnh và chữ ghi ngoài ô kèm đúng tên ô | |
| 100 | Chia sẻ file cho một email khác, mở đường dẫn đó, rồi bấm **Cập nhật file** trong JCrawl thêm 1 câu | Đường dẫn cũ vẫn mở được và thấy câu mới. Chữ đã ghi còn nguyên. **Đây là điều chỉ OneDrive thật mới trả lời được** | |
| 101 | Mở file bằng Excel trên web và để đó, gõ dở một ô, bấm **Cập nhật file**. Làm cả **Đợi rồi tự ghi** và **Vẫn ghi ngay** | Không mất chữ đã ghi xong. Nếu OneDrive tạo bản trùng tên thì JCrawl đọc cả bản đó. Ghi lại điều nhìn thấy trên web | |
| 102 | Gửi file qua mail cho chính mình, đổi tên, trả lời, kéo file vào trang Khách hàng. Sau đó kéo một file của lần cập nhật trước | Câu trả lời vào đúng câu ở cả hai lần. File của dự án khác thì bị từ chối và nói lý do | |
| 103 | Nút đồng hồ > **Các lần đã cập nhật file...**, ghi lại như lần trước, rồi đổi **Cách sắp xếp** sang Bảng và cập nhật | File như lần đã chọn, chữ khách vẫn còn. Đổi cách sắp xếp cũng vậy | |
| 104 | Ở Theo nhánh bấm dấu X của khung Request / Response, rồi bấm thanh mỏng ở đáy trang. Đóng lại, bấm hai lần vào một API. Đóng lại, bấm `Ctrl+Alt+2`. Làm lại ở Bảng API, Lỗi, Đẩy lên server | Cả ba cách đều mở lại khung, đúng cỡ cũ (Lỗi và Đẩy lên server: thanh mỏng và phím tắt) | |
| 105 | Extensions > Installed: bỏ tích *Loaded* của theMythOf-JCrawl | Gỡ không lỗi (Errors trống). Burp không còn luồng `JCrawl-...` (nếu có công cụ xem luồng, ví dụ `jstack`) | |

Ghi chú

- Bước 5, 7 và 12 là ba đường mà Logger++ hay "không thấy": gửi theo vai trò, request đang chặn, và request đã xảy ra. Nếu
  Logger++ không thấy, xem mục "Logger++ không thấy request" trong README trước khi báo lỗi.
- Kết quả từng lần chạy có thể ghi thẳng vào cột cuối và lưu lại cùng phiên bản đã thử.
