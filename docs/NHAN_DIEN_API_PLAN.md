# Kế hoạch: Nhận diện đúng API, giữ bản 200, history của từng API

**Trạng thái: đã làm trong V_16.13 (mục 8) và V_16.14 (các mục còn lại).** Chỗ làm khác bản nháp ghi ở mục 17. Đi cùng [V16_13_PLAN.md](V16_13_PLAN.md),
[DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md), [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md) và [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md).
Mọi dữ liệu trong hình, bản chạy thử và bài kiểm là dữ liệu giả.

- Bản bấm thử: mở `docs/mockups/giao_dien/mot_api/mot_api.html` bằng trình duyệt.
- Thuật toán: `src/main/java/themythofcrawl/core/ApiMatch.java`. Bộ kiểm: `src/test/java/themythofcrawl/core/ApiMatchBench.java` và các test `V1614ApiMatch*`.

## 1. Yêu cầu (23/12/2026)

- API dạng `/api/{id}/a/{id}/b/{c}` hay `/api/{session}/a/{category}/b/...` bị coi là nhiều API khác nhau, vì phần thay đổi là **chữ**.
- Muốn lấy một API, **bôi đen phần nghĩ là `{id}`**, từ đó phần này không còn tạo ra API khác.
- Không được sai, vì gộp nhầm là mất hẳn một API. Phải thử thật khó, đồng nhất với mọi tính năng khác.
- API thao tác bấm gửi lên server thì bị chạy lại, bản 200 thành 400. Chỉ muốn **đẩy đúng bản 200 đang có**.
- Mỗi API có **bảng history**: dò trong Burp các lần gọi cùng API, đếm số lần, xem, và **chọn một bản để thay**.

## 2. Tóm tắt

| Việc | Hiện nay (V_16.12) | Sẽ làm |
|---|---|---|
| Phần thay đổi là số | Phải tự bật tùy chọn. Bật rồi thì gộp cả số không phải ID | Tự gộp khi **trả lời chứng minh** là cùng loại |
| Phần thay đổi là chữ | Mỗi chữ một API | Gom thành **một câu hỏi** kèm bằng chứng; hoặc tự bôi đen |
| Gộp nhầm | Request bị bỏ, không báo | Không bao giờ bỏ. Mọi lượt gọi đều nằm trong đúng một API, tách lại được |
| Đẩy lên server | Gửi lại tới site, bản 200 bị ghi đè | Đẩy bản đã lưu, site không nhận thêm request nào |
| History của một API | Không có | Tab "Trong Burp history (n)", so, thay, đẩy |

Kết quả thử trên 2.000 trang giả sinh ngẫu nhiên, 141.480 API, 400.392 lượt gọi (mục 6):

| Cách | Gộp nhầm (mất API) | Dòng thừa |
|---|--:|--:|
| V_16.12, để mặc định | 0 | 182.530 |
| V_16.12, bật gộp số và UUID | **3.720** | 100.358 |
| V_16.12, nhận mọi mẫu nó gợi ý | **72.825** | 32.992 |
| Mới, chưa trả lời câu nào | **0** | 76.913 |
| Mới, trả lời hết câu hỏi (khoảng 6 câu mỗi trang) | **0** | **233** |

**Không hứa đúng 100% mà không cần hỏi.** Có chỗ không ai biết được nếu chỉ nhìn đường dẫn và trả lời (mục 7). Điều bảo đảm được: phần chưa chắc
thì để riêng và hỏi, không gộp âm thầm, không làm mất lượt gọi nào.

## 3. Vì sao hiện nay sai

Chạy bằng engine thật của V_16.12, bridge giả, dữ liệu giả:

| # | Chỗ sai | Ví dụ |
|---|---|---|
| N1 | Dòng `/api/users/{id}` trong Excel **nuốt** chức năng khác | Có `/users/1042` rồi thì `/users/export`, `/users/me`, `/users/search` bị coi là trùng và **bỏ luôn**, ở cả hai cách cài đặt |
| N2 | Cùng một đường dẫn, mỗi phần hiểu một kiểu | `/api/orders/1001`: lúc bắt giữ nguyên số; lúc so tài khoản, luật gửi, danh mục nhóm lại là `{id}` |
| N3 | Mẫu đường dẫn chỉ áp cho một method | Gộp cho GET thì DELETE vẫn tách |
| N4 | Gợi ý mẫu quá rộng | Đề nghị `/api/users/{id}` từ `list`, `binh`, `an`, `export`; đề nghị `/api/{id}/list` từ `users`, `orders`, `products` |
| N5 | Hộp mẫu hiện tại không có ngoại lệ, không cảnh báo | Tích cả đoạn, một method, gộp hết mọi giá trị |
| N6 | Gửi lại ghi đè bản gốc | Mục 8 |

Có **ít nhất 14 chỗ** trong code tự tính "có phải cùng API không" (mục 10). Đây là gốc của N2.

## 4. Thuật toán

Nguyên tắc: **gộp nhầm giấu mất một API, tách nhầm chỉ tốn một câu hỏi**. Nên chỉ tự gộp khi có bằng chứng.

### 4.1. Bằng chứng

| Bằng chứng | Dùng để |
|---|---|
| Kiểu giá trị: số, UUID, hex, ULID, JWT, email, ngày, danh sách, tọa độ, mã, chữ | Biết đoạn đó có thể là giá trị |
| **Kiểu trả về**: tên trường JSON tới 3 tầng, bỏ vỏ `code`, `message`, `data` | Hai giá trị trả về cùng kiểu: cùng API. Khác hẳn: khác API |
| Giá trị có trong dữ liệu mà API khác trả về | `binh` nằm trong danh sách người dùng thì là dữ liệu, không phải tên chức năng |
| Trả lời nhắc lại chính giá trị | `/users/binh` trả `"username": "binh"` |
| Phía sau lặp lại cùng khuôn | `/{?}/shelf/{?}/item` gặp nhiều lần |
| Tên giống chức năng: `export`, `search`, `me`, `danh-sach`, `getList` | Để riêng, dù trả về giống |

Trả lời lỗi (4xx, 5xx), rỗng, hay chỉ có `success` thì **không tính là bằng chứng**. Tên trong menu, danh sách quyền cũng không tính là dữ liệu.

### 4.2. Các bước

1. **Tách đoạn**: bỏ phần sau `?`, cổng mặc định, `/` cuối, `;jsessionid`. `%2F` không tách đoạn. Phân biệt hoa thường.
2. **Tách thao tác** khi một địa chỉ làm nhiều việc: GraphQL (có tên, không tên, mã băm, nhiều câu một lần), JSON-RPC, SOAP, `?action=`, `{"cmd":...}`,
   method ghi đè. Mỗi thao tác là một API.
3. **Áp phần bạn đã đánh dấu**. "Giữ riêng" luôn thắng "gộp".
4. **Tự gộp ID chắc chắn**: UUID, khóa ngẫu nhiên. Số thì **phải có** ít nhất hai giá trị trả về cùng kiểu, vì `/step/1`, `/step/2` hay `/func/7001` là chức năng.
5. **Tự gộp mã** kiểu `DH-10234` khi có từ 4 chữ số và trả về giống nhau.
6. **Loại giá trị trái ngược**: trả về khác hẳn nhóm thì để riêng và báo.
7. **Đặt câu hỏi** cho phần còn lại, chấm điểm theo bằng chứng, hỏi từ trên xuống. Câu ở dưới đợi câu ở trên, vì trả lời câu trên có thể làm câu dưới tự hết.
8. **Chỉ ra chỗ nên tách**: một địa chỉ mà kiểu trả về đổi theo đúng một tham số.

Kết quả không phụ thuộc thứ tự bắt request. Bắt thêm lần nữa không đổi kết quả.

### 4.3. Giá trị mới sau khi đã đánh dấu

Đánh dấu `/api/users/{user}` rồi, gặp `/api/users/minh` thì nhận **khi có bằng chứng** (bảng trên). Chưa có thì giữ dòng riêng và hỏi.
Giá trị tự nhận được ghi lại, xem được ở "Các mẫu đã đánh dấu". Ai muốn gộp hết thì chọn "Luôn gộp"; khi đó giá trị trả về khác hẳn vẫn để riêng.

## 5. Bôi đen phần `{id}`

![Đánh dấu ba phần thay đổi](images/gd_mot_api_danh_dau.png)

| Phần | Chi tiết |
|---|---|
| Mở | Nút "Đánh dấu {id}" ở khung API, chuột phải trong cây, Bảng API, Burp history, trang Đối chiếu |
| Bôi đen | Kéo chuột trên phần thay đổi, hoặc bấm một đoạn để chọn cả đoạn. Nhiều phần cùng lúc. Một phần của đoạn cũng được: `don-{so}.json` |
| Tên biến | Gợi ý sẵn, sửa được: `session`, `danhmuc` |
| Là cùng một API | Mọi đường dẫn sẽ gộp, kèm lý do. Bỏ tích từng dòng được |
| Để riêng | Đường dẫn đứng cùng chỗ nhưng giống chức năng khác. Cố tích vào thì có cảnh báo màu cam |
| Kết quả | "7 dòng thành 1 API" tính ngay khi bôi |
| Phạm vi | Host này hoặc mọi host của dự án, **mọi method** |
| Hoàn tác | Ngay sau khi gộp, hoặc bất cứ lúc nào ở "Các mẫu đã đánh dấu" |

![Tên người dùng nằm cạnh chức năng](images/gd_mot_api_ten.png)

- JCrawl thấy chỗ đáng nghi thì hiện **một dòng** trên bảng: "2 chỗ có thể là phần thay đổi". Bấm vào là mở đúng hộp này, đã bôi sẵn. Không bật hộp thoại chen ngang.
- Không dùng ô tích từng đoạn như `PathPatternDialog` hiện tại; hộp này thay hẳn nó.

![Sau khi gộp](images/gd_mot_api_gop_xong.png)
![Các mẫu đã đánh dấu, tách lại được](images/gd_mot_api_mau.png)

## 6. Đã thử thế nào

| Bài thử | Làm gì | Kết quả |
|---|---|---|
| Bảng ca khó | 122 ca viết tay: 80 ca phải tự gộp đúng, 42 ca phải hỏi. Có hai ví dụ của bạn | 741 câu kiểm, 0 sai |
| Trang ngẫu nhiên | Trang giả biết trước đáp án; hơn nửa tên chức năng không có trong từ điển của thuật toán | 0 gộp nhầm |
| Giá trị tới sau | Đánh dấu xong mới gặp giá trị mới | Tự nhận 8.112 giá trị, nhầm **0**, hỏi thêm 4.410 câu |
| Trang không có trả lời | Chỉ có đường dẫn, như danh sách trên server | 0 gộp nhầm |
| Sáu luật | Không mất lượt gọi; đổi thứ tự bắt, thứ tự đánh dấu; hoàn tác; bắt lại; không gộp khác method hay host. Có dữ liệu rác | 1.440 lần kiểm, 0 sai |
| Độ phủ | Đo bằng JaCoCo | 774/774 dòng (100%), 892/900 nhánh rẽ (99,1%). 8 nhánh còn lại là điều kiện phòng hờ và ngưỡng lớn (40, 60 giá trị), bộ kiểm chưa chạm tới |
| Cố ý làm hỏng code | 315 lần đổi một dấu so sánh hoặc điều kiện rồi chạy lại bộ kiểm | 281 lần bị phát hiện. 34 lần còn lại đã xem từng cái: không cái nào làm gộp nhầm, chỉ đổi điểm, câu chữ của câu hỏi hoặc không đổi gì |
| Tốc độ | 50.143 lượt gọi, 27.449 API | 5,5 giây cho tất cả; thật ra chỉ tính lại host vừa đổi |

Những lần sai đã gặp trong lúc thử và đã sửa, đều thành ca kiểm:

- `mau_01`, `mau_02` là hai biểu mẫu nhưng bị gộp như mã. Nay mã cần từ 4 chữ số.
- `7001`, `7002` bị gộp khi một bên chỉ trả lỗi. Nay số luôn cần bằng chứng.
- Trả lời xong một câu thì chức năng lạ đứng cạnh bị kéo theo. Nay câu hỏi liệt kê hết giá trị đứng cùng chỗ.
- Chức năng `biggest` trả về giống hệt chi tiết đơn nên bị nhận làm giá trị. Nay chữ thường cần bằng chứng khác ngoài kiểu trả về.
- Ví dụ ba biến chữ của bạn ban đầu **không ra câu hỏi nào**. Nay ra, và trả lời ba câu là đúng.

### 6.1. Thử với đường dẫn thật

Trang tự tạo thì thuật toán không sai lần nào, nên phải thử bằng dữ liệu không do mình nghĩ ra. Nguồn: 963 bản mô tả API công khai của
[APIs.guru](https://github.com/APIs-guru/openapi-directory) (giấy phép CC0), đổi thành 135.657 lượt gọi có giá trị và trả lời mẫu, 57.957 API thật.

| | Lần đầu | Sau khi sửa |
|---|---|---|
| Tự gộp nhầm, chưa hỏi câu nào | 13 | **8** |
| Gộp nhầm sau khi trả lời đúng mọi câu | 731 | **29** |
| Gộp nhầm khi nhận thêm giá trị mới | 979 | **22** |
| Dòng thừa sau khi trả lời | 6.106 | **1.513** (2,6% số API) |
| Câu có đề nghị sẵn mà đề nghị sai | chưa đo | 53 trên 865 |

Đã sửa nhờ dữ liệu thật: `{tên}:cancel` và `{tên}.json` là hàm riêng, đuôi lạ (`.rdf`, `.ttl`, `.jsonld`), `series-{mã}`, `X-Amz-Target`, `?acl` không có dấu bằng,
nhóm chức năng ở đầu đường dẫn (`/v1/customers`, `/v1/invoices`) không còn được đề nghị gộp chỉ vì phía sau giống nhau.
Câu hỏi giờ chia hai loại: **có đề nghị sẵn** (tích sẵn) và **tự chọn** (không tích gì).

Chỗ còn nhầm: phần lớn vì chính bản mô tả viết hai kiểu cho một đường dẫn (`/{authenticator}/...` cạnh `/authn-ldap/...`), hoặc coi `?view=status` là API riêng.
16 bản mô tả tiêu biểu nằm trong `src/test/resources/nhan_dien_that.tsv.gz`, chạy cùng bộ test, bắt buộc gộp nhầm bằng 0.

## 7. Giới hạn đã biết

- **Chưa thử với history thật của bạn**. Đã thử với đường dẫn của API công khai (mục 6.1); trang của bạn có thể khó hơn. Vì vậy workspace cũ luôn xem trước rồi mới đổi.
- Chức năng trả về **giống hệt** chi tiết (`/users/newest`) có thể vẫn bị đưa vào câu hỏi thừa: 1.466 câu trên 2.000 trang.
- Bấm nhận mọi đề xuất điểm cao mà **không đọc** thì có gộp nhầm: 609 chỗ trên 2.000 trang. "Luôn gộp" cũng vậy: 2.268 giá trị. Vì vậy mặc định là hỏi.
- Mã chức năng dạng số, trả về giống nhau, thì không phân biệt được với ID nếu bạn không nói.
- Đường dẫn chỉ khác chữ hoa chữ thường thì để riêng.

## 8. Đẩy đúng bản 200, không làm mất nó

Thử lại được trên V_16.12: bắt một DELETE trả 200, bấm gửi lại lên server, trạng thái thành 400 và bản 200 bị ghi đè. Trong cùng phiên còn "Khôi phục 200 gốc";
**đóng rồi mở lại workspace thì hết**, vì bản 200 chỉ nằm trong bộ nhớ. File `orig.resp` trên đĩa vẫn còn nội dung 200, chỉ là không ai đọc.

| # | Sửa | Chi tiết |
|---|---|---|
| G1 | Đẩy = gửi bản đã lưu cho server | Không có đường nào từ nút Đẩy tới site. Lệnh "Gửi lại lên server các API chưa lên" **bỏ hẳn** |
| G2 | Gửi lại không ghi đè bản gốc | Kết quả gửi lại lưu thành một lần gọi riêng, có nhãn "Do gửi lại" |
| G3 | Bản 200 đầu tiên lưu xuống đĩa | Còn sau khi mở lại, đi theo bản con và gói mang về nhà |
| G4 | Cứu workspace cũ | Trạng thái là 4xx mà `orig.resp` là 2xx thì hiện "Còn bản 200", bấm để lấy lại. Không tự đổi |
| G5 | Chọn bản để đẩy | Bản đang dùng là 2xx thì đẩy nó. Là 4xx mà còn bản 200 thì đề nghị bản 200. Chưa từng có 2xx thì không tích sẵn |
| G6 | Gửi lại tới site là nút khác | Tên khác, màu khác, hỏi trước với POST, PUT, PATCH, DELETE |

![Hộp đẩy nói rõ bản nào](images/gd_mot_api_day.png)

G1 trả lời luôn câu 27: không giữ lệnh gửi lại để Logger++ đẩy. Máy chưa cấu hình server thì xuất file để nhập tay.

## 9. History của từng API

![History của một API](images/gd_mot_api_history.png)

- Tab **"Trong Burp history (n)"** ở khung chi tiết API, và cột **"Số lần"** trong Bảng API.
- Bấm một dòng là so ngay với bản đang dùng, chỗ khác tô vàng. Cookie và token che sẵn.

| Nhóm | Nghĩa | Nút |
|---|---|---|
| Đúng API này | Cùng method, cùng mẫu đường dẫn | **Dùng bản này**, Đẩy bản này, Repeater |
| Khác method | Cùng đường dẫn, method khác | Chọn API đó |
| Gần giống | Khác một hai đoạn | Đánh dấu là cùng API, hoặc thêm làm API riêng |

- **Dùng bản này**: thay cho bản gốc hoặc cho kết quả của một tài khoản. Bản cũ vào tab "Bản cũ", bấm "Dùng lại" là về. Lỗi đã ghi và câu hỏi giữ nguyên.
- **Số lần** chỉ đếm request của trình duyệt trong Proxy history. Lần do extension gửi không nằm trong đó, hiện riêng nếu đang dùng.
- Đổi project Burp thì history trống. Khi đó ghi "Không thấy trong history của project Burp này", không ghi 0 như thể chưa từng gọi.
- **Không gửi gì tới site.** Repeater chỉ mở, bạn tự bấm Send.

![Bản cũ, dùng lại được](images/gd_mot_api_ban_cu.png)

Cách chạy: đọc history một lần trên luồng `JCrawl-history-N`, giữ bảng gọn (số thứ tự Burp, method, host, đường dẫn, mã, độ dài, giờ, kiểu trả về); lần sau chỉ xét dòng mới
theo `id()`. Nội dung đầy đủ chỉ lấy khi bấm vào dòng. Dùng chung với trang Đối chiếu.

Phần này thay cho mục E của kế hoạch chính: E1 (bộ đọc) và E4 (giữ bản cũ) giữ nguyên, E2 (5 hạng) rút còn 3 nhóm ở trên cộng ô tìm tự do, E3 (hộp chọn) thành tab ngay trong API.

## 10. Một cách hiểu cho mọi nơi

Mọi nơi hỏi "có phải cùng API không" đi qua **một hàm** `core/ApiMatch`. Đổi một mẫu thì mọi con số đổi theo cùng lúc.

| Nơi đang tự tính | Dùng cho |
|---|---|
| `Engine.placeKey`, `canonicalPath`, `dedupKey` | Bắt request, chống trùng, cây |
| `Engine.endpointKey` | So tài khoản |
| `core/ActionEngine` (mẫu, giữ request, họ API, kho ID) | Luật gửi, chặn, chọn ID cho vai trò |
| `model/ActionPolicy`, `ActionInterceptRule` | Luật chặn theo mẫu |
| `server/Reconcile`, `ServerItem`, `RoundGuard` | So với server theo dõi |
| `ui/AutoPushService`, `core/PushList`, `ui/LoggerExportDialog` | Đẩy, danh sách đẩy |
| `collab/InventoryCatalog`, `ConflictRecord` | Danh mục nhóm, xung đột |
| `project/ProjectData`, `ui/ProjectService`, `ui/ProjectDialogs` | Khớp file Excel, bản cha và bản con |
| `store/FamilyReport`, `excel/PatternSuggest`, `ui/PathPatternDialog`, `ui/WebBridge` | Báo cáo, gợi ý mẫu, web |

- Một test đưa cùng 122 ca khó qua **mọi** nơi trên và bắt buộc ra cùng kết quả.
- **Dòng Excel** `/users/{id}` được coi như bạn đã đánh dấu, nhưng vẫn theo luật giá trị mới. Dòng Excel ghi rõ `/users/export` luôn thắng dòng có `{id}`. Hết N1.
- **Chặn request**: request chưa chắc thuộc API nào thì coi là **API mới**, nên vẫn bị giữ. Không bao giờ cho đi vì đoán.
- **Gửi theo vai trò**: chỉ lấy giá trị đã thấy của đúng biến đó.

## 11. Chạy trong extension

- **Bắt request không chờ thuật toán.** Request vào là có dòng ngay. Phép tính chạy trên luồng `JCrawl-nhan-dien-N`, chỉ cho host vừa đổi, rồi mới gộp dòng.
- **Giữ lượt gọi của mỗi giá trị**: đường dẫn, mã, giờ, kiểu trả về, số thứ tự Burp; kèm nội dung lần đầu tiên. Nhờ vậy tách lại không thiếu gì.
- **Gộp hai dòng đã có dữ liệu**: kết quả tài khoản, lỗi, câu hỏi, ảnh, tên trên server được **gom lại**, không xóa. Hai bên khác nhau thì giữ cả hai và hỏi.
- **Workspace cũ**: lần đầu mở chỉ hiện "sẽ gộp a dòng, tách b dòng, c câu hỏi", bạn duyệt rồi mới đổi. Có bản sao lưu trước khi đổi.
- **Lưu**: mẫu đã đánh dấu nằm trong workspace, đi theo bản con và gói mang về nhà. Gộp hai máy mà hai bên đánh dấu trái nhau thì để riêng và hỏi.
- **Web**: xem được câu hỏi và mẫu, đánh dấu được. Không hiện nội dung request có token.

## 12. Thứ tự làm

| Bản | Phần | Vì sao |
|---|---|---|
| V_16.13 | Mục 8 (G1 đến G6) | Đang mất bản 200 thật |
| **V_16.14 (mới)** | Mục 4, 5, 9, 10, 11: nhận diện, bôi đen, history từng API, một cách hiểu cho mọi nơi | STT, đối chiếu, Excel, server đều đếm theo số API. Đếm sai thì các phần sau sai theo |
| V_16.16 | Trang Đối chiếu dùng lại bộ đọc history và thuật toán này | |

Thêm một bản nên các bản V_16.14 đến V_16.21 cũ lùi một số, thành V_16.15 đến V_16.22.

V_16.14 làm theo bốn bước, bước nào cũng chạy được: (1) đưa `ApiMatch` vào `core/`, chạy **chỉ xem** trên workspace thật; (2) chuyển từng nơi ở mục 10; (3) hộp bôi đen, câu hỏi; (4) history từng API.

## 13. Test

- `V1613KeepOkTest`: gửi lại trả 400 thì bản 200 còn nguyên, còn sau khi đóng mở, còn trong bản con.
- `V1613RecoverOkTest`: workspace cũ có 400 và `orig.resp` 200 thì lấy lại được; không tự đổi.
- `V1613PushStoredTest`: bấm mọi nút Đẩy, bridge **không nhận request nào** tới site; nội dung đẩy đúng từng byte bản đã chọn.
- `V1614ApiMatchTest`: bảng 122 ca và 741 câu kiểm. `V1614ApiMatchRandomTest`: trang ngẫu nhiên, gộp nhầm bằng 0. `V1614ApiMatchLawsTest`: sáu luật.
- `V1614OneIdentityTest`: mọi nơi ở mục 10 cho cùng kết quả.
- `V1614ExcelRowTest`: dòng `{id}` không nuốt `export`, `me`, `search`.
- `V1614GateUnknownTest`: request chưa chắc thì vẫn bị giữ.
- `V1614MarkTest`: bôi cả đoạn, một phần, nhiều phần; bỏ tích; cảnh báo; hoàn tác; tách lại; dùng cho mọi method.
- `V1614MergeRowsTest`: gộp hai dòng có lỗi, câu hỏi, ảnh, kết quả tài khoản không mất gì; tách lại đúng như trước.
- `V1614MigrateTest`: workspace cũ chỉ đổi sau khi duyệt, có sao lưu, bỏ duyệt thì y nguyên.
- `V1614ApiHistoryTest`: đếm đúng, nhóm đúng, thay và trả lại, thay cho một tài khoản, đổi project Burp, dừng giữa chừng, 0 request.
- Bài bấm thử `mot_api/thu.js` (40 bước) chuyển thành test cho màn Swing.
- `BURP_CHECKLIST.md`: chạy chỉ xem trên workspace thật, so số API trước và sau; đẩy một DELETE 200 rồi xem Logger của Burp không có request tới site.

## 14. Rủi ro

- **Số API sẽ đổi** khi lên V_16.14: ít đi vì gộp đúng, có chỗ nhiều lên vì thôi nuốt. Ghi vào CHANGELOG và hiện bảng trước, sau.
- Chạm 14 chỗ. Vì vậy có bước chỉ xem và test bắt mọi nơi ra cùng kết quả.
- Trang trả về dữ liệu mã hóa hay nhị phân thì không so được kiểu trả về. Khi đó câu hỏi nhiều hơn, không gộp bừa.
- Giữ nội dung lần đầu của mỗi giá trị tốn đĩa. Quá 200 giá trị một API thì chỉ giữ phần gọn, nội dung lấy lại từ Burp history.

## 15. Câu hỏi cần chốt

Đã làm theo đề xuất ở cả bốn câu. Nối tiếp câu 1 đến 30. Câu 27 coi như đã trả lời: bỏ lệnh gửi lại để Logger++ đẩy.

31. Mẫu bạn đánh dấu: chia sẻ cho cả nhóm (đề xuất, để mọi người đếm giống nhau) hay chỉ máy bạn?
32. Workspace cũ: xem trước rồi mới gộp (đề xuất), hay tự gộp phần có bằng chứng?
33. Bản đang dùng là 4xx mà history có 200: chỉ báo "Còn bản 200" (đề xuất), hay tự thay?
34. Làm nhận diện API ở V_16.14, trước giao diện cây (đề xuất), hay giữ giao diện trước?

## 16. Nguồn

- Suy ra tham số đường dẫn từ lưu lượng thật bằng cây đường dẫn và gọi thử thêm: APICARV, https://ar5iv.labs.arxiv.org/html/2305.14692. JCrawl không gọi thử vì không được tự gửi gì tới site.
- Gom nhóm theo mẫu, làm từ tài liệu: D2Spec, https://ar5iv.labs.arxiv.org/html/1801.08928
- Công cụ tương tự chỉ tự nhận số và UUID, phần còn lại sửa tay: https://github.com/alufers/mitmproxy2swagger, https://docs.rs/crate/mitm2openapi/0.6.0/source/src/path_matching.rs
- ZAP để người dùng chỉ ra đoạn nào là dữ liệu, và ghi rõ là không tự nhận ra được: https://www.zaproxy.org/docs/desktop/start/features/ddc/,
  https://www.zaproxy.org/blog/2020-09-22-sites-tree-modifiers/
- Đường dẫn cụ thể thắng đường dẫn có biến: https://redocly.com/learn/openapi/openapi-visual-reference/paths, https://docs.cloud.google.com/api-gateway/docs/path-templating
- Gom mẫu dòng log theo cây: Drain, https://pinjiahe.github.io/files/pdf/research/ICWS17.pdf
- Burp: `ProxyHttpRequestResponse` có `id()`, `time()`, `finalRequest()`, `originalResponse()`, `edited()` (đọc từ thư viện Montoya 2026.7);
  https://portswigger.github.io/burp-extensions-montoya-api/javadoc/burp/api/montoya/proxy/ProxyHttpRequestResponse.html
- Các trang web ở trên đọc qua bản tóm tắt của công cụ tìm kiếm, vì mạng ở đây chặn phần lớn trang gốc.

## 17. Đã làm khác bản nháp ở đâu

| Chỗ | Đã làm | Vì sao |
|---|---|---|
| Số tự gộp | Cần bằng chứng: hai trả lời GET có từ 3 trường hoặc có `id`, cùng kiểu | `/step/1`, `/step/2` trả về vỏ giống nhau vẫn là hai chức năng |
| History cũng là bằng chứng | Lần gọi chỉ có trong Burp history làm chứng cho nhau, và chỉ vào một API khi đó là API **duy nhất** nó có thể thuộc về | Mới bắt `/users/101` thì `/users/102`, `/users/103` trong history vẫn đếm đúng |
| Chỉ xem thì không đổi gì | Phép tính trên history chạy trên bản sao, không ghi vào chỉ mục | Mở tab không được làm đổi số API |
| Dùng bản này ở địa chỉ khác | API chuyển sang địa chỉ mới, mang theo bằng chứng; hoàn tác trả lại như cũ | Không thì địa chỉ cũ còn lại mà không dòng nào giữ |
| Số lần | Trống khi chưa đọc hoặc history trống, không ghi 0 | Không báo "chưa từng gọi" khi thật ra là không biết |
| Repeater | Chỉ mở, chưa gửi | Như nháp |

Kiểm với dữ liệu thật (16 API công khai, 4.171 lần gọi, một nửa địa chỉ chưa bắt): 408 lần chưa bắt vào đúng một API, 0 lần vào sai; phần còn lại hiện ở
"Gần giống" để bạn quyết. History 60.000 dòng: lần đầu khoảng 14 giây trên luồng nền, các lần sau 0,2 giây.

Test: `V1614ApiMatch*`, `V1614OneIdentityTest`, `V1614LinesTest`, `V1614MarkingTest`, `V1614MarkDialogTest`, `V1614MigrateTest`, `V1614ApiHistoryTest`,
`V1614ApiHistoryUiTest`, `V1614ExchangeDiffTest`, `V1614HistoryRealTest`, `V1614BridgeHistoryTest`.
