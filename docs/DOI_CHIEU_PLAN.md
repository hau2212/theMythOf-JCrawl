# Kế hoạch: Đối chiếu Burp history, extension và server

**Trạng thái: đã làm trong V_16.16.** Bảng này là bản thiết kế; chỗ code khác bản thiết kế thì ghi ở mục cuối. Đi cùng [V16_13_PLAN.md](V16_13_PLAN.md),
[GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md) và [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md). Mọi dữ liệu trong hình và bản chạy thử là dữ liệu giả.

Bản chạy thử: mở `docs/mockups/giao_dien/doi_chieu/doi_chieu.html` bằng trình duyệt, bấm được hết.

## 1. Yêu cầu (23/12/2026)

- Nút "Gửi lại lên server các API chưa lên" hữu ích, làm thành tính năng đầy đủ.
- Đọc thêm **Burp history**, lọc theo **scope** hoặc theo **host tự chọn** (có 100 host, chỉ lấy 10).
- So mọi API, kể cả method, với API đã có trong extension, đã có trên server, hoặc chưa đẩy.
- Có **tab mới** để tự quyết định từng nhóm: "10 API trong history chưa có trong extension", "5 API trong extension chưa có trên server",
  "5 API trên server chưa có trong extension", rồi xử lý dần dần.

## 2. Trang Đối chiếu

![Trang Đối chiếu](images/gd_doi_chieu_chinh.png)

Nằm ở **Dự án > Đối chiếu**, cạnh tab Server. Ba phần: nguồn đang so, các nhóm có số, bảng và khung chi tiết.

### 2.1. Mỗi API nằm ở đúng một nhóm

Ba nơi, mỗi nơi có hoặc không, thành 7 trường hợp:

| History | Extension | Server | Nhóm | Làm gì được |
|:-:|:-:|:-:|---|---|
| có | | | **Có trong history, chưa có trong extension** | Thêm vào extension, để sau, bỏ qua |
| có | có | | **Có trong extension, chưa lên server** | Đẩy lên server, để sau, bỏ qua |
| | có | | **Có trong extension, chưa lên server** | Như trên, đẩy bản extension đã lưu |
| có | | có | **Có trên server, chưa có trong extension** | Lấy từ history |
| | | có | **Có trên server, chưa có trong extension** | Tạo dòng "Chưa gọi" để duyệt tới sau, hoặc "Đồng đội làm" |
| có | có | có | Khớp | Không cần làm gì |
| | có | có | Khớp | Không cần làm gì |

- Số ở các nhóm cộng lại luôn bằng tổng số API. Không API nào bị đếm hai lần.
- Việc chảy theo một hướng: thêm từ history vào extension xong, API tự chuyển sang nhóm "chưa lên server".
- Thêm ba chỗ chứa: **Chưa chắc** (mục 4.3), **Để sau**, **Bỏ qua**. Không có gì tự biến mất.

### 2.2. Chọn host

![Chọn host](images/gd_doi_chieu_host.png)

- Mỗi host có số request, số API, có trong scope hay không. Lọc: tất cả, trong scope, đang chọn. Tìm theo tên.
- "Chọn theo scope" lấy đúng scope của Burp. Hoặc tích tay. Hoặc gõ mẫu `*.example.test` rồi chọn hết.
- Scope của Burp có thể tính theo đường dẫn. Chọn theo scope thì chỉ lấy đúng URL trong scope, kể cả khi host đó còn phần ngoài scope.
- Nhớ theo dự án. Host mới xuất hiện sau đó thì báo "có 2 host mới", không tự thêm.
- Mặc định bỏ ảnh, css, js, font, OPTIONS, HEAD. Bật lại được. Chọn được khoảng thời gian: toàn bộ, hôm nay, từ lần trước.
- Host không chọn thì JCrawl chỉ đếm, không lưu gì của host đó.
- Danh sách host áp dụng cho **cả ba nơi**, nếu không API của host khác sẽ hiện nhầm là thiếu.

### 2.3. Xử lý dần

- Tích từng dòng, cả host, hoặc cả nhóm rồi làm một lần. Thao tác nào cũng có Hoàn tác, trừ đẩy lên server.
- **Thêm vào extension**: có sẵn nhánh gợi ý, lấy theo API gần giống nhất đã xếp nhánh. Không có thì vào "Từ history (chưa xếp)".
- **Chọn bản**: mặc định bản 2xx mới nhất. Khung bên phải liệt kê các bản (giờ, mã trả về, tài khoản) để chọn bản khác.
- **Bỏ qua**: chỉ API này, hoặc mọi API cùng dạng, kèm lý do. Chỉ ẩn khỏi trang này, không xóa ở đâu cả.
- **Để sau**: cất sang một bên. Tắt Burp mở lại vẫn còn.
- "Đọc phần mới": chỉ xét request sau lần đọc trước. Quyết định cũ giữ nguyên.
- Số "còn n việc" hiện cả ở Hộp việc, bấm vào là tới đây. Cùng một phép tính, không có hai con số khác nhau.

![Bỏ qua API](images/gd_doi_chieu_bo_qua.png)

![Có trên server, chưa có trong extension](images/gd_doi_chieu_server.png)

## 3. Đẩy API chưa lên server

![Hộp đẩy lên server](images/gd_doi_chieu_day.png)

Thay cho "Gửi lại lên server các API chưa lên". Nút cũ **gửi lại request thật tới site** để Logger++ bắt và đẩy; POST, DELETE có thể chạy
lần hai. Nút mới **đẩy đúng request và response đã lưu**, site không nhận thêm request nào.

| Bước | Chi tiết |
|---|---|
| 1. Kiểm trước | Đọc lại round. API đồng đội vừa đẩy thì bỏ ra. Thiếu cấu hình thì nói rõ thiếu gì |
| 2. Duyệt | Thấy đủ mọi dòng, bỏ tích được. Chỉ có bản 4xx, 5xx thì không tự tích. Chưa có response thì không đẩy được |
| 3. Đẩy | Từng dòng, có tiến độ, có Dừng. Round nhớ từ lúc bấm; đổi round giữa chừng thì dừng |
| 4. Chờ xác nhận | Dòng ghi "Đã đẩy, chờ server". Đọc lại round thấy thật mới chuyển sang Khớp |
| 5. Chưa thấy | Sau 3 lần đọc vẫn chưa có thì ghi "Đã đẩy, server chưa hiện". Không quay về "chưa lên", để không đẩy hai lần |
| 6. Đặt tên | Hỏi có ghi luôn tên theo nhánh không (việc có sẵn, vẫn hỏi trước khi ghi) |

![Đang đẩy](images/gd_doi_chieu_dang_day.png)

- **Mất mạng giữa chừng**: không biết dòng đó đã vào chưa. V_16.12 thử tới 3 lần, nên có thể tạo hai dòng giống nhau. Bản mới đọc
  lại round trước, chưa có mới đẩy lại.
- **Nhớ đã đẩy gì**: hiện chỉ nhớ trong phiên, tắt Burp là quên. Lưu dấu vân tay nội dung (SHA-256), giờ, round vào workspace. Không lưu nội dung.
- Chưa cấu hình Elastic thì không đẩy thẳng được. Khi đó hiện hai lối: mở cấu hình, hoặc xuất file Logger++ để nhập tay.
- Nội dung đẩy có header và cookie, giống Logger++ vẫn đẩy. Hộp hỏi ghi rõ điều này.

## 4. So thế nào cho đúng

### 4.1. Cách so hiện tại đang báo nhầm

Đo bằng class thật của V_16.12 với dữ liệu giả: 1.200 API (2/3 có ID trong path), 50.000 request của 100 host, chọn 10 host.

| # | Chỗ sai | Đo được | Sửa |
|---|---|---|---|
| K1 | Cùng API nhưng khác ID thì coi là hai API | Báo **700** API chưa lên server, đúng ra là 240. Bật tùy chọn gộp ID vẫn báo 460 | Mục 4.2 và 4.3 |
| K2 | Bắt cùng một API ở hai nhánh, server có một dòng | Vẫn báo 1 API chưa lên | Mọi bản của cùng API dùng chung kết quả |
| K3 | Thêm API từ history khi đang bật "Tự gửi" | Bridge giả **nhận request gửi tới site** ngay | Đường thêm riêng, không bao giờ tự gửi |
| K4 | GET thêm cùng lúc với một DELETE | Bị đoán nhầm là "tự làm mới sau thao tác" | Không đoán với dữ liệu lấy từ history, vì giờ không phải giờ thật |

K1 ảnh hưởng cả con số trên trang Server hiện nay, không chỉ tính năng mới.

### 4.2. Khi nào hai API là một

**Cập nhật 23/12/2026:** cách nhận diện đầy đủ, đã thử trên 141.480 API giả, ở [NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md) mục 4. Mục này và 4.3 giữ lại phần dành
cho trang Đối chiếu. Khác với bên dưới: **số cũng cần bằng chứng** mới tự gộp, và mã kiểu `DH-10234` tự gộp được khi trả về giống nhau.

So lần lượt, khớp ở bước nào thì dừng:

1. Cùng dòng trong file Excel chuẩn.
2. Cùng mẫu đường dẫn bạn đã gộp trước đó.
3. Cùng **method + host + cổng + đường dẫn**, trong đó số, UUID, chuỗi hex dài được coi là ID.

- **Method luôn tính.** `GET`, `PUT`, `DELETE /orders/{id}` là ba API. Dòng thiếu có ghi "Cùng đường dẫn với GET".
- Không tính phần sau dấu `?`, dấu `/` cuối, mã phiên kiểu `;jsessionid=`.
- `/v1` và `/v2` là hai API, có ghi chú "Khác phiên bản".
- `http` và `https` cùng host, cổng mặc định: coi là một, có ghi chú.
- Chữ hoa, chữ thường trong đường dẫn: coi là khác, chỉ gợi ý.

### 4.3. Chưa chắc thì hỏi, không tự đoán

![Chưa chắc là một hay nhiều API](images/gd_doi_chieu_chua_chac.png)

| Dấu hiệu | Ví dụ | Hỏi |
|---|---|---|
| Chỗ đó có chữ lẫn số, hoặc ngày | `/orders/ORD-10234`, `/reports/2026-12-01` | Gộp thành một? |
| Chỗ đó có từ 4 giá trị chữ trở lên | `/products/ao-thun-den` | Gộp thành một? |
| Cùng đường dẫn, mỗi lần làm việc khác | GraphQL `operationName`, JSON-RPC `method`, `SOAPAction`, `?action=` | Tách ra? |

- Trả lời một lần, nhớ luôn, dùng chung cho cả extension (cùng chỗ với "gộp API" đang có).
- Chưa trả lời thì **không tính vào số thiếu** của ba nhóm kia, và ghi rõ còn mấy cái chưa chắc.

Kết quả đo khi đồng ý hết gợi ý (số đúng là 600 khớp cả ba, 200, 60, 80):

| Cách so | Khớp cả ba | Có history và extension | Có history và server | Chỉ có history |
|---|--:|--:|--:|--:|
| Nguyên đường dẫn | 214 | 162 | 170 | 10.381 |
| Tự gộp số, UUID, hex | 414 | 228 | 190 | 4.357 |
| Thêm mã lẫn số, ngày | 514 | 261 | 200 | 1.319 |
| Thêm gợi ý ID dạng chữ | **600** | **200** | **60** | **80** |

- Gợi ý ID dạng chữ đúng 158, sai 0. Luật bản đầu sai 85; đã thêm hai điều kiện: không xét tên tài nguyên ngay sau `/api/v1`, không xét đoạn đứng
  ngay trước một ID. Trang thật sẽ khó hơn dữ liệu giả, nên vẫn phải hỏi.
- Không thấy trong history thì thiếu bằng chứng: 14 API chỉ có ở extension vẫn bị báo thừa (54 thay vì 40). Có nút "Gộp vào API khác" để sửa tay.
- So 50.000 dòng mất khoảng 0,1 giây, **chưa tính** thời gian Burp đưa history ra.

## 5. Đọc Burp history

- Dùng chung bộ đọc với "Thay API bằng bản trong history" (mục E của kế hoạch chính): `Bridge.proxyHistory`, luồng `JCrawl-history-N`, có tiến độ và Dừng.
- Montoya chưa có cách lấy từng trang hay lấy thẳng theo số thứ tự; bộ lọc được gọi cho **mọi** dòng. Có người báo `Proxy.history()` quá 30 giây trên
  file dự án 5,6 GB. Vì vậy:
  - Đọc một lượt, chỉ ghi lại method, host, path, mã, giờ, số thứ tự. Bộ lọc trả về "không lấy" để Burp khỏi dựng danh sách lớn.
  - Mỗi API chỉ nhớ số lần gọi và tối đa 5 bản (ưu tiên 2xx mới nhất, rồi mỗi mã trả về một bản). Nội dung chỉ lấy khi bạn thêm hoặc xem.
  - Lần sau bỏ qua số thứ tự đã đọc. Đổi file dự án Burp thì đọc lại từ đầu.
  - Hỏi scope một lần cho mỗi API, không hỏi từng request.
- Request đi qua trình duyệt trong lúc đang mở trang: đếm và ghi ở nút "Đọc phần mới (12)", không tự đọc lại.
- Lấy bản **đã thật sự gửi đi** (`finalRequest`), không phải bản trước khi sửa ở Proxy.
- Request JCrawl gửi theo vai trò không nằm trong Proxy history, nên không làm nhiễu. Bạn xóa history thì phần đó không so được, trang ghi "Không thấy" chứ không nói "chưa gọi".
- Không đọc WebSocket.

**Chưa thử được ở đây, phải đo trong Burp thật:** thời gian đọc dự án lớn, bộ nhớ, cách trả về "không lấy", lấy lại nội dung theo số thứ tự.

## 6. Thêm vào extension mà không gửi gì

- Hàm riêng `Engine.addFromHistory`. Khác đường bắt thường ở chỗ: không tự gửi, không tự mở Repeater, không đoán "tự làm mới", giữ **giờ thật** của
  request (để STT theo thứ tự tìm thấy vẫn đúng), và không tạo bản trùng.
- Nhận ra tài khoản như khi bắt thường. Không nhận ra thì ghi "Không rõ".
- Muốn chạy các vai trò cho API vừa thêm thì bấm gửi như mọi API khác.
- Dòng "Chưa gọi" tạo từ server: chỉ có method, đường dẫn, tên. Khi bạn duyệt tới đúng API đó thì tự điền, không tạo thêm.

## 7. Các cách đã xem xét

| Việc | Cách | Chọn | Vì sao |
|---|---|:-:|---|
| Bố cục | Một bảng lớn, ba cột có / không | | Phải tự lọc mới ra việc cần làm |
| | Ba danh sách đặt cạnh nhau | | Tốn ngang, khó làm hàng loạt |
| | **Nhóm theo việc, một bảng, khung bằng chứng** | x | Đúng câu bạn nói; xử lý hết nhóm này sang nhóm khác |
| Chỗ đặt | Trong trang Server | | Người không dùng server vẫn cần so với history |
| | Trong Hộp việc | | 100 dòng sẽ lấp việc gấp; chỉ để một dòng dẫn tới |
| | **Tab riêng trong Dự án** | x | |
| Nguồn | Chỉ nghe Proxy từ lúc cài | | Mất phần trước đó |
| | Site map | | Không giữ đủ từng lần gọi và giờ |
| | **Đọc history khi bấm** | x | Đủ, và chỉ tốn khi cần |
| Tự động | Tự thêm, tự đẩy khi thấy thiếu | | Bạn muốn tự quyết; dễ đẩy nhầm |

Các công cụ quản lý API làm giống vậy: so danh sách khai báo với lưu lượng thật, và cho mỗi API tìm thấy ba trạng thái chờ xem, đã lưu, bỏ qua (Cloudflare).

## 8. Đề xuất thêm

| # | Ý | Lợi |
|---|---|---|
| C1 | Hiện "Có trong Excel, dòng 12" và lọc "Chỉ API có trong Excel" | Biết ngay API nào khách cần |
| C2 | "Từ lần trước: thêm 3, xong 7" | Thấy tiến triển |
| C3 | Chuột phải trong Burp history: "Xem trong Đối chiếu" | Đi từ request tới đúng dòng |
| C4 | Xuất danh sách chênh lệch ra Excel, chọn cột như mọi file khác | Gửi đồng đội |
| C5 | API đã khớp nhưng history có tài khoản mà extension chưa ghi nhận | Bổ sung "Thấy bởi" không cần gửi |

## 9. Thứ tự làm

Đi theo thứ tự chung ở [V16_13_PLAN.md](V16_13_PLAN.md).

| Bản | Phần | Cần có trước |
|---|---|---|
| V_16.13 | Nút cũ thôi gửi lại tới site (V5), sửa K2, nhớ đã đẩy gì, không tự đẩy lại mù | Không |
| V_16.14 | Bộ đọc history dùng chung, `core/ApiMatch` (4.2, 4.3, sửa K1), `addFromHistory` (K3, K4), nằm trong [NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md) | Không |
| V_16.16 | **Trang Đối chiếu**, C1, C3 | Hộp chọn nhánh của V_16.15 |
| V_16.17 | Trang Server và Hộp việc dùng chung số; nút "Chưa đẩy" ở Server mở trang này; C2, C5 | Trang Server mới |
| V_16.20 | C4 | Lõi xuất file |

- Phần bảng của trang này viết sẵn thành bảng dùng chung, V_16.17 dùng lại.
- Số API chưa lên ở trang Server sẽ **giảm hẳn** khi sửa K1. Ghi vào CHANGELOG để không tưởng là mất dữ liệu.

## 10. Test

- `V1613ReconcileCopiesTest`: hai bản của một API, server có một dòng, không báo thiếu.
- `V1613PushMemoryTest`: đẩy, tắt, mở lại vẫn nhớ; lỗi mạng thì đọc lại round trước khi đẩy lại; đổi round giữa chừng thì dừng.
- `V1614ApiMatchTest`: method, ID số, UUID, hex, `/v1` và `/v2`, `http` và `https`, dấu `/` cuối; mã lẫn số và ID dạng chữ chỉ gợi ý.
- `V1614OperationSplitTest`: GraphQL, JSON-RPC, SOAPAction tách đúng việc; body hỏng thì không lỗi.
- `V1616CompareGroupsTest`: đủ 7 trường hợp; mỗi API đúng một nhóm; tổng các nhóm bằng tổng API, kể cả sau bỏ qua, gộp, tách, đổi host.
- `V1614AddFromHistoryTest`: bật "Tự gửi" và "Tự mở Repeater", thêm 20 API, bridge **không gửi request nào**; giờ là giờ trong history; không có bản trùng.
- `V1614HistoryReaderTest`: 50.000 dòng giả; dừng được; lần hai chỉ xét dòng mới; host không chọn không để lại dữ liệu.
- `V1616ComparePushTest`: site 0 request; tới Elastic chỉ có đọc mẫu và thêm mới; 403 không tự tích; chưa có response thì không đẩy.
- `V1616CompareDecisionsTest`: bỏ qua, để sau, gộp, tách còn sau khi mở lại, đi theo bản con và gộp về bản cha.
- Bài bấm thử `doi_chieu/thu.js` (35 kiểm tra) chuyển thành test cho trang Swing.
- Thêm vào `BURP_CHECKLIST.md`: đọc history từ 50.000 dòng, bấm Dừng, đổi scope, đổi file dự án Burp, đẩy 3 API rồi xem Logger của Burp không có request tới site.

## 11. Rủi ro

- History của Burp có thể rất lớn. Nếu đo thật thấy chậm thì mặc định chỉ đọc hôm nay, có nút đọc hết.
- Gộp nhầm nguy hiểm hơn tách nhầm, vì **giấu mất** một API chưa test. Nên phần không chắc luôn hỏi, và gộp nào cũng gỡ được.
- Server không giữ request. API chỉ có trên server mà history không có thì không dựng lại được, phải duyệt tới.
- Đẩy lên rồi thì JCrawl không xóa được, theo luật chỉ thêm. Nên bước duyệt phải rõ.
- History có token của tài khoản test. Chỉ API bạn thêm mới được lưu vào workspace.

## 12. Câu hỏi cần chốt

Nối tiếp câu 1 đến 25.

26. API chỉ có trên server do đồng đội làm: để chung nhóm rồi lọc theo người (đề xuất), hay tự chuyển sang "Đồng đội làm"?
27. **Đã chốt 23/12/2026:** bỏ hẳn lệnh gửi lại tới site để Logger++ đẩy, chỉ đẩy đúng bản đã lưu. Máy chưa cấu hình Elastic thì xuất file để nhập tay.
28. Chống trùng khi mất mạng: cho phép JCrawl tự đặt mã cho dòng mới trên Elastic không? Server sẽ từ chối dòng trùng mã, vẫn là chỉ thêm. Cần thử xem server
    theo dõi có đọc được không.
29. Quyết định bỏ qua, gộp: giữ riêng từng người (đề xuất), hay chia sẻ cho cả nhóm?
30. Mục 8: chọn C1 đến C5 nào?

## 13. Nguồn

- Montoya 2026.7, tài liệu trong mã nguồn: `Proxy.history(filter)`, `ProxyHistoryFilter` ("invoked for every item in the Proxy history"), `ProxyHttpRequestResponse`, `Scope`:
  https://repo1.maven.org/maven2/net/portswigger/burp/extensions/montoya-api/2026.7/
- Đọc history quá giờ trên dự án 5,6 GB, chưa có cách đọc từng trang: https://github.com/momomuchu/burpctl/issues/32
- So danh sách khai báo với lưu lượng thật: https://docs.wallarm.com/api-discovery/rogue-api/, https://www.cloudflare.com/learning/security/api/what-is-shadow-api/
- Ba trạng thái chờ xem, đã lưu, bỏ qua; làm từng dòng hoặc hàng loạt: https://developers.cloudflare.com/api-shield/security/api-discovery/,
  https://developers.cloudflare.com/api/resources/api_gateway/subresources/discovery
- Nhận ra ID trong đường dẫn bằng số giá trị khác nhau: https://www.fastly.com/documentation/guides/security/api-security/api-discovery/about-api-discovery/,
  https://docs.rs/crate/mitm2openapi/0.6.0/source/src/path_matching.rs, https://arxiv.org/abs/2603.23852
- Thêm mới không trùng bằng mã tự đặt (`_create`, trả 409 khi đã có): https://www.elastic.co/docs/api/doc/elasticsearch/operation/operation-create
- Các trang Wallarm, Cloudflare, Fastly, Elastic, arXiv chỉ đọc được qua bản tóm tắt của công cụ tìm kiếm, vì mạng ở đây không mở được trang gốc.

## 14. Làm trong V_16.16: chỗ khác bản thiết kế

- Thao tác GraphQL cùng một đường dẫn được tách sẵn từ V_16.14, nên không có câu hỏi "Tách GraphQL". Nhóm **Chưa chắc** chỉ còn câu hỏi "một hay nhiều API".
- Một câu hỏi cho cả một chỗ trong đường dẫn, dù có nhiều method. Khung bên cạnh nêu cả những API đã khớp ở chỗ đó, để không hiểu nhầm là còn thiếu.
- Để sau, bỏ qua và danh sách đã đẩy nằm trong workspace, nên đi theo bản con sang máy khác và gộp lại được.
- Nút **Gửi lại các API chưa lên** cũ đã bỏ. Hộp việc, trang Server và menu trong Burp đều dẫn tới trang Đối chiếu.
- Test: `V1616CompareGroupsTest`, `V1616CompareDecisionsTest`, `V1616AdoptTest`, `V1616CompareRealTest` (dữ liệu OpenAPI công khai), `V1616PushMemoryTest`,
  `V1616ComparePageTest`, `V1616ComparePushTest`, `V1616CompareDialogTest` (cần màn hình).
