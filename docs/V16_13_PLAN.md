# V_16.13 trở đi: giao diện dễ nhìn hơn (cây, thanh trên, menu), tự chọn nội dung file xuất, file tổng, STT, thay API từ Burp history, chọn mục trong Danh sách đẩy

> **Bản nháp, sẽ bổ sung liên tục, chưa phải bản cuối.** Chưa code gì. Mỗi lần bổ sung ghi vào mục "Nhật ký bổ sung"
> ở cuối file.

Nền: V_16.12_beta. Đây là tính năng mới, nên theo `VERSIONING.md` tăng MINOR. Việc nhiều, đề xuất chia 4 bản
(V_16.13 đến V_16.16, xem mục "Thứ tự làm"). Tên bản vẫn có hậu tố `_beta`.

Ví dụ trong file này là dữ liệu giả (`GET /api/v1/orders/{id}`, tài khoản A / B, người test `tester1`). Không ghi host,
đường dẫn hay tên người của dự án thật vào repo.

## Yêu cầu (tóm tắt lời người dùng)

1. Mọi chỗ liên quan tới Excel và xuất file: **tự chọn cột** và **ngôn ngữ file** (Tiếng Việt / English).
   File Hỏi đáp gửi khách phải làm lại: khách chỉ quan tâm câu hỏi và chỗ trả lời, không cần các cột nội bộ.
2. Trong extension có **màn xem trước**: xem cột, câu hỏi, ảnh... rồi bật / tắt từng cột, từng dòng, từng ô, sửa,
   thêm cột. Bấm xác nhận thì thành **cấu hình chung của dự án**.
3. Khi không có danh sách API mẫu: **tự chọn / gán STT** cho API tìm được.
4. Người dùng kiểm soát toàn bộ: **file tổng** chứa tất cả file khác (mỗi loại một sheet), và **file lẻ** theo lựa chọn.
5. Ở mỗi API trong tool: **mở các request tương ứng trong Burp HTTP history**, chọn một cái để **thay** API đang lỗi
   (ví dụ API crawl được bị 400, chọn bản 200 trong history; có thể khác tham số, thậm chí API khác hẳn).
6. **Danh sách đẩy**: thêm ô chọn ở từng dòng. Lỡ thêm nhầm thì bỏ chọn, không phải xóa.

Bổ sung 23/12/2026:

7. **Cây**: đang khó nhìn. Nhánh cha và con có thêm **ngăn màu dọc kết hợp ngang**; chỉnh **khoảng cách dòng** giữa nhánh
   và API để phân biệt được.
8. **Thanh trên**: thiết kế lại toàn bộ cho đồng đều. Hiện cái nhỏ cái lớn, khó đọc, khó hiểu.
9. **Menu chuột phải của nhánh** đang bị kéo dài gần hết màn hình.
10. **Menu của extension trong Burp history**: thiết kế lại luôn.
11. Chia **theo cụm chức năng, có màu**, để dễ nhìn hơn.

## Hiện trạng (đọc code V_16.12)

| Chỗ | Hiện có | Thiếu |
|---|---|---|
| Sổ dự án (`project/ProjectWorkbook`) | Chọn sheet (`SheetDef`), mẫu cột (`ProjectConfig.Profile`, hộp "Cột..."), PIC / PIC phụ gửi mẫu cho cả nhóm | Không xem trước; tên cột chỉ tiếng Việt (`Columns.defaultHeader`) |
| Sheet Hỏi đáp (`ProjectWorkbook.qa`) | Cột cố định: Mã, Mã Q&A, Loại, Tài khoản, STT, Method, Path, Nhánh, Câu hỏi, Mức độ, Cần ai trả lời, Hạn, Trạng thái, Ảnh 1..n, Khách hàng trả lời, Người trả lời, Ngày trả lời, Trao đổi, Người hỏi, Ngày hỏi, Tài khoản khác gọi được | Không bỏ được cột nào; file khách thấy hết cột nội bộ |
| Khoảng 20 nút xuất khác (Ma trận, Lỗi, Bảng API, Lịch sử, Nhật ký, Bảng kiểm kê, Server round, Nhóm, Danh sách đẩy...) | Mỗi nút tự viết cột cố định | Không chọn cột, không chọn ngôn ngữ, không gộp được vào một file |
| Bộ ghi Excel (`excel/Xlsx`) | Cố định dòng đầu, ẩn cột, ảnh `oneCellAnchor`, biểu đồ, tên ẩn | Không có khóa sheet, ô mở khóa, danh sách chọn (data validation), liên kết nội bộ giữa sheet |
| STT (`ProjectData`, khoảng dòng 868) | Có danh sách chuẩn thì dùng STT của file. Không có thì **tính lại mỗi lần dựng** (theo nguồn, nhánh, lúc thấy, path) | STT **không ổn định**: thêm một API mới là các số sau bị dời. Chỉ có "Lấy danh sách hiện tại làm Excel chuẩn (PIC)" đánh số 1 lần |
| Burp HTTP history | Chuột phải trong Burp: "theMythOf-JCrawl: Thêm vào Danh sách đẩy" (`CloneMenuProvider`) | JCrawl chưa đọc Proxy history ở đâu cả |
| Danh sách đẩy (`core/PushList`, `ui/PushListPage`) | Thêm, bỏ, đổi chỗ, ghi chú, gộp trùng, xuất cho Logger++, đẩy ngay (đẩy dòng đang bôi, không bôi thì đẩy hết) | Không có ô chọn; lỡ thêm nhầm phải xóa |

## A. Bộ thiết kế file xuất (dùng chung cho mọi nút xuất)

### A1. Một mô hình chung thay cho cột viết cứng

Gói mới `export/` (thuần Java, test được, không đụng Swing / Burp):

- `ExportSource`: một loại dữ liệu xuất được (Hỏi đáp, Danh sách API theo tài khoản, Ma trận phân quyền, Lỗi, Nhật
  ký...). Khai báo `id`, tên (VI / EN), **danh sách cột có thể có** (`ColumnDef`: id, nhãn VI / EN, kiểu chữ / số / ngày /
  trạng thái / ảnh / liên kết, bật sẵn hay không, **chỉ nội bộ** hay không) và hàm lấy dòng.
- `ExportSpec`: cách xuất một nguồn: cột nào bật, thứ tự, tên cột tự đặt (VI và EN), độ rộng, **cột thêm** (cột trống
  cho khách ghi, cột chữ cố định), bộ lọc dòng, **dòng bỏ ra**, **ô bị ẩn / sửa chữ**, cách đặt ảnh.
- `ExportPreset` ("mẫu xuất"): tên, đối tượng (Nội bộ / Khách hàng / Logger++...), ngôn ngữ, danh sách sheet (mỗi sheet
  một `ExportSpec`), có mục lục hay không.
- `ExportRunner`: dựng bảng từ mẫu, ra `Xlsx.OutSheet`. Cùng một hàm dùng cho xem trước (giới hạn số dòng) và cho xuất
  thật, nên xem trước thấy gì thì file ra đúng như vậy.

Hệ cột hiện có của sổ dự án (`Columns`, `Profile`, `SheetDef`) trở thành một họ nguồn trong mô hình này. Cấu hình cũ
vẫn đọc được (chuyển đổi khi mở).

**Không đổi hành vi khi người dùng chưa chỉnh gì:** mẫu mặc định của mỗi nút xuất tái tạo đúng cột của hôm nay. Có test
so file ra với bản cũ (test "golden").

### A2. Màn "Thiết kế file xuất"

Mở từ mọi nút xuất. Nút xuất cũ đổi thành 2 lựa chọn: **Xuất** (dùng mẫu đang chọn cho nguồn đó, như bây giờ) và
**Tùy chỉnh...** (mở màn này, chọn sẵn nguồn đó).

```
+ Thiết kế file xuất ---------------------------------------------------------------------------+
| Mẫu: [Khách hàng - Hỏi đáp   v]  [Lưu]  [Lưu thành mẫu mới]  [Áp dụng cho dự án]               |
| Ngôn ngữ file: (o) Tiếng Việt  ( ) English        Xuất thành: (o) File lẻ  ( ) Thêm vào file tổng |
+----------------+---------------------------+--------------------------------------------------+
| Sheet          | Cột                       | Xem trước (dữ liệu thật, 50 dòng đầu)            |
| [x] Hướng dẫn  | [x] STT              ^ v  |  STT | Chức năng | Câu hỏi        | Ảnh | Trả lời  |
| [x] Hỏi đáp    | [x] Chức năng        ^ v  |   1  | Đơn hàng  | Trường status  | [#] |          |
| [ ] Thông tin  | [x] Câu hỏi          ^ v  |   2  | Đơn hàng  | Vì sao B xem.. | [#] |          |
| [ ] Nhật ký    | [x] Ảnh minh họa     ^ v  |  ...                                             |
| + Thêm sheet   | [x] Khách hàng trả lời    |                                                  |
|                | [ ] Tài khoản (nội bộ)    |  Chuột phải ô: Ẩn ô này / Sửa chữ / Bỏ dòng này   |
|                | [ ] Người hỏi (nội bộ)    |  Bấm tiêu đề cột: đổi tên (VI / EN)               |
|                | + Thêm cột                |                                                  |
+----------------+---------------------------+--------------------------------------------------+
| Ảnh: (o) Sheet ảnh riêng + liên kết  ( ) Ảnh trong dòng  ( ) Chỉ liên kết    Cỡ tối đa: [480] px |
| 12 dòng, 7 cột, 9 ảnh. Đã bỏ 2 dòng, ẩn 1 ô.                         [Hủy]  [Xuất file...]     |
+------------------------------------------------------------------------------------------------+
```

- Cột: bật / tắt, kéo đổi thứ tự (hoặc nút lên / xuống), đổi tên theo từng ngôn ngữ, chỉnh độ rộng, thêm cột (trống
  hoặc chữ cố định). Cột "chỉ nội bộ" có nhãn riêng để không lỡ gửi khách.
- Dòng: ô chọn ở đầu mỗi dòng trong xem trước; bỏ chọn là dòng không vào file (không xóa dữ liệu). Có "Chọn hết / Bỏ hết"
  và bộ lọc sẵn có (Lỗi, Cần xem, Có Q&A...).
- Ô: chuột phải để ẩn một ô hoặc sửa chữ chỉ trong file xuất (dữ liệu gốc không đổi). Ô đã chỉnh có dấu riêng và có
  "Bỏ mọi chỉnh ô".
- Ảnh: xem thu nhỏ, bật / tắt từng ảnh, sửa chú thích.
- Xem trước chạy trong `SwingWorker`, chờ 300 ms sau lần chỉnh cuối mới dựng lại; không làm chậm EDT.
- Kiểm tra trước khi xuất (theo mẫu Mendix: không có cột nào thì nút xuất bị khóa):
  - không có cột nào được bật;
  - tên sheet trùng hoặc sai luật (mục C);
  - file khách mà còn cột "chỉ nội bộ";
  - cột Mã (ẩn) bị tắt ở file khách: báo "file này nhập lại câu trả lời sẽ không được".
- "Mở thử bằng Excel": ghi file vào thư mục xuất của dự án rồi mở.

### A3. Ngôn ngữ file (Tiếng Việt / English)

- Mọi chữ do JCrawl sinh ra đi qua một bảng nhãn: tên cột, tên sheet, chữ trạng thái, câu tự sinh (ví dụ "Cần xem: A gọi
  được, B bị chặn" / "Check: A allowed, B blocked"), sheet Hướng dẫn, định dạng ngày (`dd/MM/yyyy` / `yyyy-MM-dd`).
- Bảng nhãn đặt trong `src/main/resources/export/labels_vi.properties` và `labels_en.properties` (UTF-8). Test kiểm
  mọi khóa có đủ 2 thứ tiếng.
- Chữ người dùng gõ (câu hỏi, ghi chú, path) giữ nguyên. **Không dịch máy**: dữ liệu khách không được gửi ra dịch vụ
  ngoài. Thay vào đó, mỗi Q&A có thêm ô tùy chọn "Bản tiếng Anh". File English dùng ô này nếu có, không có thì dùng bản
  gốc và tô màu nhắc.
- Cột Mã (ẩn) nhận cả "Mã" và "Key" khi nhập lại câu trả lời (`ClientRound` đang tìm đúng chữ "Mã").

### A4. Lưu và dùng chung

- "Lưu": lưu mẫu trên máy này.
- "Áp dụng cho dự án": lưu vào `ProjectConfig` và gửi cả nhóm qua bản ghi `project` như mẫu cột bây giờ. Theo luật
  hiện có, chỉ **PIC / PIC phụ** (`canManage`) làm được; người khác chỉ lưu trên máy mình. Cần chốt (câu hỏi 8).
- Giữ 5 bản trước của mỗi mẫu chung để khôi phục khi lỡ tay.
- Lưu ý: một ô Google Sheet chứa tối đa 50.000 ký tự. Mẫu có nhiều chỉnh ô có thể vượt, nên phần chỉnh ô lưu thành bản
  ghi riêng (mỗi mẫu một bản ghi, chia nhỏ nếu cần), không nhét chung vào `project`.

### A5. Mẫu có sẵn

| Mẫu | Dùng cho | Ghi chú |
|---|---|---|
| Nội bộ đầy đủ | Cả nhóm | Mọi cột, như hôm nay |
| Khách hàng: Hỏi đáp | Gửi khách trả lời | Xem mục B |
| Khách hàng: Báo cáo | Gửi khách đọc | Không có cột nội bộ, không Nhật ký |
| Logger++ / server | Danh sách đẩy | Cột cho file nhập Logger++ |

## B. Làm lại file Hỏi đáp gửi khách

Khách chỉ cần đọc câu hỏi và trả lời. Mẫu mặc định "Khách hàng: Hỏi đáp" (người dùng chỉnh thêm được trong màn A2):

| Cột | Mặc định | Ghi chú |
|---|---|---|
| Mã (ẩn, khóa) | bật, ẩn | Để nhập lại câu trả lời; không hiện cho khách |
| STT câu hỏi | bật | 1, 2, 3 theo thứ tự trong file |
| Chức năng / màn hình | bật | Lấy từ Nhánh |
| API (Method + Path) | tắt | Bật khi khách là đội phát triển |
| Câu hỏi | bật | Bản tiếng Anh nếu xuất English |
| Ảnh minh họa | bật | Theo cách đặt ảnh đã chọn |
| Hạn trả lời | tắt | |
| Trả lời của khách | bật, **mở khóa**, tô nền | Ô duy nhất khách cần gõ |
| Người trả lời, Ngày trả lời | bật, mở khóa | |
| Loại, Tài khoản, Mức độ, Cần ai trả lời, Trạng thái, Người hỏi, Ngày hỏi, Trao đổi, Tài khoản khác gọi được | tắt | Chỉ nội bộ |

- Sheet được **khóa nhẹ** (không mật khẩu): khách chỉ sửa được các ô trả lời, không lỡ xóa cột Mã. Cần thêm vào `Xlsx`:
  `sheetProtection` và kiểu ô `protection locked="0"`. Thứ tự thẻ trong `worksheet` phải đúng chuẩn OOXML
  (`sheetData`, `sheetProtection`, ..., `dataValidations`, `hyperlinks`, ..., `drawing`), sai thứ tự là Excel báo
  hỏng file. Có test kiểm thứ tự.
- Tùy chọn: ô "Trạng thái trả lời" có danh sách chọn (`dataValidation`, ví dụ Đã trả lời / Cần hỏi lại).
- **Ảnh** (theo tìm hiểu, ảnh nổi không đi theo dòng khi khách sắp xếp; ô gộp làm lệch ảnh):
  - Mặc định đề xuất: **sheet ảnh riêng** ("Ảnh"), mỗi câu hỏi một khối ảnh có tiêu đề; ở dòng câu hỏi có liên kết
    "Xem ảnh" nhảy tới khối đó. Khách sắp xếp, lọc bảng câu hỏi thoải mái.
  - "Ảnh trong dòng": dòng cao theo ảnh, ảnh nằm gọn trong ô, neo kiểu "di chuyển và đổi cỡ theo ô" (`twoCellAnchor`
    `editAs="twoCell"`) để lọc vẫn đúng; ghi chú ở sheet Hướng dẫn: không sắp xếp bảng có ảnh.
  - "Chỉ liên kết": như kiểu HYPERLINK hiện có.
  - Không dùng ô gộp; tiêu đề dùng "căn giữa qua vùng chọn".
- Sheet Hướng dẫn có 2 thứ tiếng theo ngôn ngữ file.

## C. File tổng và file lẻ

- **File tổng**: một file chứa mọi báo cáo, mỗi loại một sheet, theo thứ tự người dùng chọn. Sheet đầu "Mục lục"
  (EN: "Contents"): tên dự án, lúc xuất, ngôn ngữ, mẫu đã dùng, danh sách sheet kèm số dòng và **liên kết** tới từng
  sheet.
- Nguồn có thể đưa vào file tổng: Tổng quan, Danh sách API (theo tài khoản), Khác nhau giữa tài khoản, Chỉ một số tài
  khoản có, Phân quyền (BAC), Ma trận, Lỗi, Hỏi đáp, Thông tin, Ảnh Q&A, Độ phủ so với file chuẩn, Kết quả round
  server, Danh sách đẩy, Bảng kiểm kê, Thống kê nhóm, Nhật ký.
- **File lẻ**: mỗi nguồn xuất riêng như bây giờ, cùng mẫu với file tổng (chỉnh một chỗ, dùng hai nơi). Có thêm "Xuất
  nhiều file lẻ một lần" vào một thư mục.
- **Bộ xuất** lưu được: ví dụ "Gửi khách hằng tuần" = Hướng dẫn + Hỏi đáp (khách hàng), English; "Nội bộ" = file tổng.
- Luật tên sheet (kiểm khi lưu mẫu, tự sửa khi xuất): tối đa 31 ký tự, không có `[ ] : * ? / \`, không bắt đầu hay kết
  thúc bằng dấu `'`, không trùng (không phân biệt hoa thường), không đặt "History" (Excel giữ tên này).
- File tổng có ảnh dễ rất nặng: tùy chọn "Không kèm ảnh trong file tổng, chỉ liên kết". Hiện ước lượng dung lượng trước
  khi xuất.

## D. STT khi không có danh sách API mẫu

Vấn đề: STT của API crawl được tính lại mỗi lần dựng sổ dự án, nên thêm một API là số của các API sau bị đổi. Người dùng
gửi khách STT 12 hôm nay, mai nó thành 13.

Đề xuất:

- **STT cố định**: API được gán số một lần rồi giữ. Lưu trong dự án theo Mã dòng (bản ghi mới `stt`, đồng bộ cả nhóm,
  có phát hiện xung đột như các bản ghi gõ tay khác).
- Cách gán (chọn trong Cài đặt dự án):
  - **Tự đánh khi gặp**: API mới lấy số kế tiếp, không dời số cũ.
  - **Tự nhập**: sửa STT ngay trong Bảng API / Danh sách API (ô sửa được), báo nếu trùng.
  - **Đánh lại** (nút, có xem trước và xác nhận): theo nhánh, theo lúc thấy, theo path. Đã gửi khách thì cảnh báo.
  - **Dán danh sách**: dán `STT, Method, Path` (từ khách hay file khác), JCrawl ghép với API đang có, hiện chỗ không
    khớp để chọn tay.
- **Khóa STT** sau khi gửi khách: muốn đổi phải mở khóa.
- Xóa hay gộp API: để trống số, không dồn. Có nút "Dồn số" riêng.
- Có danh sách chuẩn thì giữ cách hiện tại (API ngoài danh sách có dấu `+`), nhưng số `+n` cũng cố định.
- STT hiện giống nhau ở mọi nơi: cây, Bảng API, Hỏi đáp, Danh sách đẩy, hộp thay API (mục E).
- "Lấy danh sách hiện tại làm Excel chuẩn (PIC)" giữ nguyên và dùng STT cố định thay vì đánh lại từ 1.

## E. Thay API đang lỗi bằng request trong Burp HTTP history

Ví dụ: API #12 `GET /api/v1/orders/{id}` của tài khoản A đang "Error 400". Trong Burp HTTP history có bản 200 người dùng
đã bấm trên trình duyệt. Người dùng chọn bản đó để thay, ô Excel thành "Done 200" và ghi nguồn.

### E1. Lấy history (chỉ đọc, không gửi gì)

- Thêm vào `Bridge`: `proxyHistory(HistoryQuery)` trả danh sách gọn (id, method, host, path, query, status, độ dài, giờ,
  `edited`). `MontoyaBridge` gọi `api.proxy().history(filter)` và lấy `finalRequest()` / `response()` (bản thực sự đã đi
  qua Proxy). Byte đầy đủ chỉ lấy khi người dùng bấm vào một dòng.
- Chạy trên luồng `JCrawl-history-N`, có nút dừng, tối đa 500 kết quả. History có thể rất lớn và Montoya lọc trên toàn
  bộ, nên lọc một lần bằng trường rẻ (host, path) rồi mới xếp hạng. Cần thử trên dự án Burp lớn (thêm vào
  `BURP_CHECKLIST.md`).
- Nguồn tùy chọn thêm: Site map, Organizer (`api.organizer().items()`). Cần thử trong Burp xem có đủ request không.
- **Không gửi request nào tới site đang test.** Thay chỉ đổi dữ liệu trong JCrawl. Muốn gửi lại cho các vai trò thì
  dùng nút gửi lại sẵn có, người dùng tự bấm.

### E2. Xếp hạng ứng viên (hàm thuần `core/HistoryMatch`)

| Hạng | Khớp | Ví dụ với `GET /api/v1/orders/{id}` |
|---|---|---|
| 1 | Đúng API (cùng method, cùng path sau khi thay ID bằng chỗ trống, dùng luật ID của V_10.4) | `GET /api/v1/orders/1001` |
| 2 | Khác tham số (query / body khác) | `GET /api/v1/orders/1001?expand=items` |
| 3 | Khác method hoặc gần giống path | `POST /api/v1/orders/1001`, `GET /api/v1/order/1001` |
| 4 | Cùng host | `GET /api/v1/customers/7` |
| 5 | Tìm tự do (gõ chữ) | API khác hoàn toàn |

Trong cùng hạng: 2xx lên trước, mới hơn lên trước. Có ô "Chỉ 2xx".

### E3. Màn chọn

```
+ Thay request cho API #12  GET /api/v1/orders/{id}   (A: Error 400) -----------------------------+
| Tìm: [orders               ]  Phạm vi: (o) Cùng API  ( ) Cùng host  ( ) Tất cả  [x] Chỉ 2xx [Tải lại] |
+-------+--------------+--------+------------------------------+--------+--------+-------+----------+
| #     | Khớp         | Method | Path                         | Status | Độ dài | Giờ   | Tài khoản|
| 1532  | Đúng API     | GET    | /api/v1/orders/1001          | 200    | 2.140  | 10:02 | A        |
| 1498  | Khác tham số | GET    | /api/v1/orders/1001?expand=1 | 200    | 3.020  | 09:58 | A        |
+-------+--------------+--------+------------------------------+--------+--------+-------+----------+
| Đang có (400)                          | Bản chọn (200)                     [Xem khác nhau]       |
| GET /api/v1/orders/abc ...             | GET /api/v1/orders/1001 ...                              |
+----------------------------------------------------------------------------------------------------+
| Thay cho tài khoản: [A v]   [x] Giữ bản cũ để trả lại   [ ] Thêm bản này vào Danh sách đẩy          |
|                                                                        [Hủy]  [Thay request]       |
+----------------------------------------------------------------------------------------------------+
```

- Mở từ: chuột phải API trong cây / Bảng API / Danh sách API của dự án ("Thay bằng request trong Burp history...");
  và ngược lại, chuột phải trong Burp history: "theMythOf-JCrawl: Thay cho API..." rồi chọn API (tìm theo STT / path).
- Cột "Tài khoản": đoán từ token / cookie theo vai trò đã khai báo (cách nhận người crawl của V_7). Người dùng sửa được.
- Bản chọn khác API (hạng 3 trở xuống): hỏi lại, ghi rõ "thay bằng API khác: POST /api/v1/x".

### E4. Khi bấm "Thay request"

- Lưu bản cũ vào lịch sử phiên bản của API (hộp "Bản" đã có, `LineageDialog`), kèm: history #id, lúc thay, người thay,
  status cũ / mới, tài khoản.
- Ghi kết quả mới cho tài khoản đó: ô ở cột tài khoản A thành "Done (tester1) 200", cột Nguồn ghi "Thay từ Burp history
  #1532". Bản ghi
  gửi cả nhóm như kết quả thường.
- "Trả lại bản cũ" trong hộp Bản (hoàn tác).
- Lỗi đã đánh dấu và Q&A gắn với API giữ nguyên; nếu lỗi được đánh vì 400 thì gợi ý đóng.
- Tùy chọn đưa bản mới vào Danh sách đẩy (mục F) để đẩy lên server.

## F. Ô chọn trong Danh sách đẩy

- `PushList.Item` thêm trường `included` (mặc định bật). JSON ghi `"on"`; file cũ không có trường này thì coi là bật.
- Cột đầu của bảng là ô chọn. Phím cách bật / tắt các dòng đang bôi. Nút "Chọn hết", "Bỏ hết".
- Đầu trang ghi "Danh sách đẩy (12, chọn 10)". Nút ghi rõ số: "Đẩy 10 mục lên server", "Xuất 10 mục cho Logger++".
- **Đẩy và xuất chỉ lấy mục được chọn.** Bôi dòng chỉ để xem, không còn quyết định mục nào được đẩy (đổi so với bây giờ,
  ghi vào CHANGELOG).
- Tùy chọn: đẩy xong thì tự bỏ chọn và ghi "Đã đẩy lúc 10:05" để không đẩy trùng (server chỉ thêm bản ghi mới, đẩy 2
  lần là ra 2 bản).

## G. Cây: ngăn màu dọc + ngang, khoảng cách dòng

![Cây, phương án 1](images/v16_13_cay_theo_cum.png)

### G1. Vì sao đang khó nhìn

- **Màu đang theo loại icon, không theo chức năng** (`treeColorSource = ICON`): mọi `button` màu cam, mọi `icon` màu tím.
  Hai nhánh không liên quan vẫn cùng màu, còn cha và con lại khác màu.
- **Chỉ có một vạch dọc** ở mép trái, mang màu của nhánh gần nhất (`BranchColorPainter.colouredIndex`). Nhìn một API sâu
  6 cấp không thấy được nó nằm trong những nhánh nào.
- **Dải ngang tô từ mép trái (x = 0)** cho mọi cấp, nên cha và con thành các sọc bằng nhau.
- **Mọi dòng cao 24 px** (`Theme.ROW_TREE`), không có khoảng hở giữa hai nhánh.
- Nhãn "cần xem" màu cam nằm trên dòng cam nên bị chìm.
- Chuỗi nhánh chỉ có một con (A > B > C > D cùng "37 API") chiếm 4 dòng mà không cho thêm thông tin.

### G2. Cách vẽ mới

- **Vạch dọc theo từng cấp cha**: mỗi nhánh có một vạch 4 px ở đầu chỗ thụt vào của nó, chạy từ dòng nhánh xuống hết API
  và nhánh con cuối cùng. Đếm số vạch là biết API nằm trong mấy lớp.
- **Dải ngang chỉ ở dòng nhánh**, bắt đầu từ vạch dọc của chính nhánh đó tới hết hàng. Nhánh càng sâu tô càng nhạt.
- **Dòng API nền trắng**, chỉ có vạch dọc đi qua và một đường kẻ mảnh phía dưới. Nhìn là phân biệt được nhánh với API.
- **Khoảng cách dòng** (số đề xuất, tính theo cỡ chữ 13):

  | Dòng | Cao | Khoảng hở phía trên |
  |---|---|---|
  | Nhánh cấp 1, 2 (cụm chức năng) | 32 px, chữ to hơn một chút | 8 px |
  | Nhánh con | 29 px | 4 px |
  | API, vai trò | 25 px | 0 |

  Cài đặt "Khoảng cách dòng": **Gọn / Vừa (mặc định) / Thoáng**.
- **Gộp chuỗi nhánh một con**: nhánh không có API riêng và chỉ có đúng một nhánh con thì viết chung một dòng
  (`button "Thanh toán" > switch "Giao nhanh" > button "Đặt hàng"`). Bật / tắt được. Dữ liệu và đường dẫn không đổi, chuột
  phải vào phần nào thì thao tác trên nhánh đó.
- **Màu**: hai phương án, cùng cách kẻ, chỉ khác cách chọn màu.
  - **Phương án 1 (đề xuất): mỗi cụm chức năng một màu.** Nhánh con dùng cùng màu với cụm, đậm nhạt xen kẽ. Cụm mặc
    định là cấp ngay dưới nhánh gốc, đổi được cấp trong Cài đặt.
  - **Phương án 2: mỗi cấp một màu** (hình `images/v16_13_cay_theo_cap.png`). Cha và con khác màu rõ hơn, nhưng hai cụm
    khác nhau lại cùng màu.
  - Cách "theo màu icon" hiện tại vẫn giữ trong Cài đặt. Màu người dùng tự chọn cho nhánh luôn được ưu tiên.
- Màu tự gán cho cụm **không dùng cam, vàng, đỏ**: ba màu này để dành cho "cần xem" và lỗi.
- Áp dụng cho cả 3 cách xem của Thu thập: cây ở **Theo nhánh** và **Theo thời gian**, cây lọc trong **Bảng API**. Dòng của
  Bảng API có vạch màu của cụm ở đầu dòng.

### G3. Lưu ý khi làm

- V_12.9 từng phải bỏ phần vẽ trong chỗ thụt vào vì **đè lên mũi tên mở / đóng** của giao diện Burp. Lần này phải đo mũi
  tên thật (`Tree.expandedIcon`) rồi đặt lại độ thụt (`BasicTreeUI.setLeftChildIndent`) để vạch và mũi tên có chỗ riêng.
  Đặt lại sau mỗi lần Burp đổi giao diện. `TreeColumns.nodeX` đã đọc độ thụt thật nên các cột vẫn thẳng hàng.
- Tắt đường nối của cây (`JTree.paintLines`) khi có vạch dọc, để không có hai loại đường kẻ.
- Dòng cao thấp khác nhau cần `setRowHeight(0)`: Swing hỏi chiều cao từng dòng qua bộ vẽ. `TreeRenderer` phải trả chiều
  cao theo loại dòng mà không dựng cả dòng. Các chỗ đang coi chiều cao là số dương cố định phải sửa theo:
  `ThemedTree.updateUI`, `TreeColumns.refresh`, `TreeRenderer`.
- Đo bằng `Bench` với cây 5.000 dòng. Nếu chậm thấy rõ thì giữ một chiều cao cố định và tạo khoảng hở bằng cách vẽ dải
  ngang thấp hơn dòng.

## H. Menu chuột phải của nhánh

![Menu nhánh và menu trong Burp history](images/v16_13_menu.png)

Nguyên nhân kéo dài: `TreeMenus` ghép **cả đường dẫn nhánh** vào 9 trong 18 dòng, 4 dòng khác ghép tên nhánh. Tên nhánh vốn
đã có dấu ngoặc kép nên hiện thành `""Tên""`.

- **Tên nhánh chỉ ghi một lần** ở đầu menu: tên, đường dẫn rút gọn (tối đa 60 ký tự, giữ phần cuối), số API. Rê chuột thấy
  đường dẫn đầy đủ. Các dòng bên dưới không nhắc lại tên.
- Menu rộng tối đa khoảng 360 px, 18 dòng còn 10, chia cụm có màu (mục K), menu con chỉ một lớp.
- **Không bỏ chức năng nào:**

| Hiện tại | Chỗ mới |
|---|---|
| Tập trung vào nhánh; Đặt làm đích | giữ ở ngoài (cụm Xem) |
| Gửi cả nhánh | giữ ở ngoài (cụm Gửi) |
| Đẩy / Gửi có chọn vai trò; Đẩy sang Burp Repeater | Gửi cách khác |
| Xác nhận vị trí; Thêm mục con | giữ ở ngoài (cụm Sắp xếp) |
| Đổi tên; Đổi loại & Icon; Màu nhánh; Chuyển API sang đường dẫn khác; Đưa API về vị trí trước | Sửa nhánh |
| Bật / Tắt vai trò; Bật Chặn chờ duyệt; Luật cho nhánh | Vai trò và luật |
| Copy path nhánh; Copy STT + Path | Chép |
| Xóa nhánh | giữ ở ngoài, cuối menu, màu đỏ |

- Luật chung cho **mọi menu** của JCrawl (nhánh đích, API, vai trò, request đang chờ...): không ghép đường dẫn vào chữ của
  dòng menu. Có test quét mọi menu.

## I. Thiết kế lại thanh trên

![Thanh trên](images/v16_13_thanh_tren.png)

### I1. Vì sao đang rối

- Hàng 1 ép cao 24 px, hàng 2 (Gửi mục chọn, Thao tác...) dùng cỡ mặc định nên to hơn.
- Có 5 kiểu nút khác nhau cạnh nhau: nền đậm, viền xanh, nhãn xám, icon trơn, công tắc.
- **Đường dẫn nhánh hiện 3 lần** (nhánh đích ở hàng 1, mục đang chọn ở hàng 2, dòng chữ "Nhánh đang crawl") mà lần nào cũng
  bị cắt (`"The...`, `but...`), vì ô nhánh cố định 64 px và nút workspace tối đa 96 px.
- Cửa sổ hẹp thì hàng 2 xuống thành 3 dòng. Tên của công tắc ("Bắt request", "Gửi theo vai trò") bị ẩn, chỉ còn chữ "Tắt",
  "Bắt" nên không biết đang tắt cái gì.

### I2. Thiết kế mới

- **Một chiều cao cho mọi nút** (30 px ở cỡ chữ 13), một cỡ chữ, một khoảng cách (8 px), dùng cho cả hai hàng. Đặt thành số
  chung trong `Theme`, không ghi số riêng ở từng nút.
- Hàng 1 chia cụm, mỗi cụm có **tên và màu ở đầu**:

  | Cụm | Có gì |
  |---|---|
  | Bắt | Tắt / Đang bắt |
  | Gửi vai trò | Không gửi / Tự gửi |
  | Chặn | công tắc, bấm vào tên để mở thiết lập |
  | Nhánh đích | tên nhánh cuối **luôn hiện đủ**, phần cha rút gọn; mũi tên để đổi, dấu cộng để thêm mục con |
  | Bên phải | số API, số việc cần xử lý, tìm, dự án, Menu |

- Kiểu hiện nút, tách cửa sổ, tùy chọn nhanh gộp vào **Menu**. Các nhãn chỉ hiện khi cần (round, Gửi riêng) giữ nguyên.
- Hàng 2 chỉ còn việc của trang: cách xem, mở hết / thu hết / tập trung, Crawl bằng, **Gửi N mục chọn** (ghi rõ số), Thao tác.
- Đường dẫn đầy đủ của mục đang chọn chuyển xuống **thanh trạng thái dưới cùng**, bấm để chép.
- Khi hẹp: ẩn dần theo thứ tự (đường dẫn cha, tên workspace, số API, rồi chữ của Crawl bằng), **không xuống dòng**. Tên cụm
  không bị ẩn; hẹp quá thì cả cụm vào Menu.
- Các trang khác (Phân quyền, Hộp việc, Dự án, Cài đặt) dùng cùng chiều cao và kiểu nút cho hàng 2.

## J. Menu của JCrawl trong Burp history

Hiện trạng (`burp/CloneMenuProvider`): 6 dòng ngang hàng, dòng nào cũng lặp "theMythOf-JCrawl:", 2 dòng ghép cả đường dẫn
nhánh, lẫn tiếng Anh ("Clone to NEW Group Path...", "apply capture filters + dedup", "message(s)").

- **Một mục cha "theMythOf-JCrawl"**, bên trong 3 cụm có màu, toàn tiếng Việt (hình ở mục H):

| Cụm | Dòng mới | Thay cho |
|---|---|---|
| Đưa vào cây | Thêm vào nhánh đích | Clone to '...' |
| | Thêm vào nhánh đích, lọc như khi bắt | Clone to '...' (apply capture filters + dedup) |
| | Thêm vào nhánh khác... (hộp chọn nhánh có tìm kiếm, không phải gõ đường dẫn) | Clone to NEW Group Path... |
| Thay thế | Thay cho API đang lỗi... (mục E, hiện khi E làm xong) | mới |
| Đẩy lên server | Thêm vào Danh sách đẩy (đang có N) | như cũ |
| | Đưa sang Logger++... | Đưa bản gốc sang Logger++ |
| | Đẩy lên server ngay... | như cũ |

- Đầu menu ghi số request đang chọn và tên nhánh đích.
- Cụm "Đẩy lên server" có một dòng chú thích chung **"Không gửi lại request tới site"** thay vì lặp ở từng dòng.
- Request chưa có response: các dòng đẩy hiện mờ kèm lý do, thay vì biến mất.
- Cần thử trong Burp thật: Burp có tự gom các dòng của extension vào một mục mang tên extension hay không. Nếu có thì bỏ mục
  cha của JCrawl để không bị hai lớp trùng tên. Thử cả icon màu ở giao diện sáng và tối.

## K. Màu theo cụm chức năng (dùng chung)

Cùng một loại việc thì cùng màu ở menu nhánh, thanh trên và menu trong Burp:

| Cụm | Màu | Ví dụ |
|---|---|---|
| Xem, chọn nhánh đích | xanh dương | Tập trung, Đặt làm nhánh đích |
| Gửi tới site | cam | Gửi cả nhánh, Gửi vai trò |
| Sắp xếp cây | xanh lá | Xác nhận vị trí, Sửa nhánh, Thêm vào nhánh |
| Đẩy lên server, Logger++ | xanh ngọc | Danh sách đẩy |
| Vai trò, chặn, luật | vàng | Chặn, Luật cho nhánh |
| Thay thế, phiên bản | tím | Thay cho API đang lỗi |
| Xóa; đang bắt | đỏ | Xóa nhánh, Đang bắt |
| Chép, việc phụ | xám | Chép |

- Màu chỉ nằm ở icon và vạch đầu dòng, chữ vẫn màu thường. Luôn đi kèm icon, chữ và đường ngăn cụm, nên không phân biệt
  được màu vẫn dùng được.
- Khai báo một chỗ trong `Theme` (tên theo cụm, không theo màu). Kiểm độ tương phản sáng / tối bằng `ThemeContrastTest`.

## Thứ tự làm (đề xuất, chờ chốt)

| Bản | Nội dung | Vì sao |
|---|---|---|
| V_16.13 | G, H, I, J, K (cây, menu nhánh, thanh trên, menu trong Burp, màu theo cụm), F (ô chọn Danh sách đẩy) | Dùng hằng ngày, không đụng dữ liệu đã lưu |
| V_16.14 | E (thay API từ history), D (STT cố định) | Sửa các ô lỗi trong Excel; menu ở J đã có sẵn chỗ cho E |
| V_16.15 | A1 đến A5 (mô hình xuất, màn thiết kế, VI / EN, bổ sung `Xlsx`), B (file Hỏi đáp gửi khách) | Lõi mới; làm trước cho sổ dự án và Hỏi đáp |
| V_16.16 | Chuyển mọi nút xuất còn lại sang mô hình mới, C (file tổng, file lẻ, bộ xuất), mẫu chung cả nhóm | Nhiều chỗ chạm, cần test golden cho từng nút |

## Test (đặt tên theo bản)

- `V1613TreeLanesTest`: số vạch dọc của một dòng bằng số nhánh cha; vạch không đè mũi tên ở nhiều giao diện và cỡ chữ; dòng
  API không có dải ngang; màu tự gán không dùng cam, vàng, đỏ; màu người dùng chọn được ưu tiên.
- `V1613TreeSpacingTest`: chiều cao theo loại dòng ở 3 mức Gọn / Vừa / Thoáng; cột vẫn thẳng hàng; đổi giao diện không mất.
- `V1613ChainTest`: chỉ gộp nhánh không có API riêng và có đúng một con; đường dẫn dữ liệu không đổi.
- `V1613MenuTest`: không dòng menu nào chứa đường dẫn nhánh; đủ 18 chức năng cũ; menu con chỉ một lớp; menu trong Burp không
  còn chữ tiếng Anh cũ.
- `V1613HeaderTest`: mọi nút của hai hàng cùng chiều cao; ở các độ rộng 1000 đến 1920 px không xuống dòng và tên nhánh đích
  không bị cắt (tên quá dài thì rút gọn và có chú thích đầy đủ).
- `V1613PushListIncludedTest`: đọc JSON cũ (thiếu `on`) vẫn bật; đẩy / xuất chỉ lấy mục chọn; số trên nút đúng.
- `V1614HistoryMatchTest`: xếp hạng 5 mức với dữ liệu giả; ID kiểu số, UUID, chữ.
- `V1614ReplaceFromHistoryTest`: Engine với bridge giả: thay xong ô thành Done, bản cũ vào lịch sử, trả lại được,
  **bridge không gửi request nào**.
- `V1614SttTest`: thêm API mới không đổi số cũ; sửa tay giữ qua lần dựng sau; đánh lại có xem trước; khóa chặn sửa;
  dán danh sách ghép đúng.
- `V1615ExportSpecTest`: lưu / đọc JSON; mẫu mặc định ra file giống bản cũ (golden).
- `V1615ExportLabelsTest`: mọi khóa có đủ VI / EN; file English không còn chữ tiếng Việt ở phần JCrawl sinh ra.
- `V1615XlsxProtectionTest`: thứ tự thẻ OOXML, ô trả lời mở khóa, cột Mã khóa, `dataValidation` đúng.
- `V1615ClientQaTest`: file khách không có cột nội bộ; nhập lại câu trả lời được (cả "Mã" và "Key").
- `V1616MasterWorkbookTest`: luật tên sheet (31 ký tự, ký tự cấm, trùng, "History"); mục lục có liên kết tới đủ sheet.
- Xem trước giao diện: `UiPreview` cho cây (sáng, tối, 3 mức khoảng cách) và hai menu, `-Donly=exportdesigner`, `-Donly=historypick`, `-Donly=pushlist`.
- Thêm các bước thử trong Burp thật vào `BURP_CHECKLIST.md`: đọc history lớn, thay API, chuột phải trong history, cây 250
  API trở lên, đổi giao diện sáng / tối, cỡ chữ lớn.

## Rủi ro

- Vạch dọc đè mũi tên trong giao diện Burp (đã xảy ra ở V_12.8): đo mũi tên thật và thử trong Burp thật trước khi phát hành.
- Dòng cao thấp khác nhau làm cây lớn chậm: đo trước, có sẵn cách dự phòng (mục G3).
- Người quen menu cũ phải tìm lại: giữ nguyên tên việc, ghi bảng "chỗ cũ, chỗ mới" vào CHANGELOG.
- History lớn làm chậm: luồng nền, giới hạn kết quả, nút dừng; cần đo trong Burp thật.
- Đổi cách chọn mục khi đẩy (F): người quen bôi dòng có thể bất ngờ; ghi rõ trên nút số mục sẽ đẩy.
- Chuyển 20 nút xuất: dễ lệch so với bản cũ; mỗi nút một test golden trước khi chuyển.
- Ảnh trong Excel khi khách sắp xếp: mặc định dùng sheet ảnh riêng.
- Mẫu chung vượt giới hạn ô Google Sheet: tách phần chỉnh ô thành bản ghi riêng.
- Dữ liệu khách: xem trước và file thử nằm trong thư mục dự án, không gửi đi đâu; test chỉ dùng dữ liệu giả.

## Câu hỏi cần chốt

1. Thứ tự 4 bản như trên (giao diện trước, rồi thay API và STT, rồi Excel) được không, hay làm phần Excel trước?
2. File Hỏi đáp gửi khách: các cột mặc định ở mục B đã đủ chưa? Khách có cần thấy API (Method + Path), Hạn, Mức độ không?
3. Ảnh trong file khách: sheet ảnh riêng có liên kết, hay ảnh ngay trong dòng?
4. English: có muốn ô "Bản tiếng Anh" cho câu hỏi để tự gõ không?
5. STT: chỉ số (1, 2, 3) hay kèm mã nhánh? Xóa API có dồn số không? Khóa STT sau khi gửi khách?
6. Thay bằng API khác hẳn: Excel giữ path cũ (kèm ghi chú) hay đổi theo path mới?
7. Thay request: chỉ đổi kết quả của tài khoản đang lỗi, hay đổi luôn bản gốc dùng để gửi lại cho các vai trò?
8. "Áp dụng cho dự án": chỉ PIC / PIC phụ như mẫu cột bây giờ, hay ai cũng được?
9. Danh sách đẩy: đẩy xong có tự bỏ chọn và ghi "Đã đẩy lúc..." không?
10. Lấy history: chỉ Proxy HTTP history, hay thêm Site map / Organizer?
11. Màu cây: phương án 1 (mỗi cụm chức năng một màu) hay phương án 2 (mỗi cấp một màu)?
12. Gộp chuỗi nhánh một con thành một dòng: bật sẵn hay tắt sẵn?

## Đề xuất chưa được duyệt

Hai ý nảy ra khi hỗ trợ, **chưa tính vào bản nào**:

- Nút **"Làm lại từ đầu"**: như Clear All nhưng quên luôn các vị trí giữ chỗ (hiện chỉ quên được từng mục).
- **Xuất / nhập Cài đặt và Vai trò** để chuyển sang máy khác, không kèm token hay mật khẩu.

## Nguồn đã tìm hiểu

- Montoya `ProxyHistoryFilter`, cách lọc history:
  https://forum.portswigger.net/thread/how-is-the-proxyhistoryfilter-used-a1a73766
- Lấy request đang chọn trong Proxy history:
  https://forum.portswigger.net/thread/get-only-selected-requests-in-proxy-history-cb779c7f
- Ví dụ script lọc history của PortSwigger:
  https://portswigger.net/burp/documentation/desktop/tools/proxy/websockets-history/scripts
- Chọn cột khi xuất (kéo đổi thứ tự, đổi tên, khóa nút khi không có cột): https://marketplace.mendix.com/link/component/251419
- SAP Fiori, xuất bảng tính (xuất để tính toán hay để trình bày):
  https://www.sap.com/design-system/fiori-design-web/v1-120/ui-elements/export-to-spreadsheet/usage
- AG Grid, mặc định xuất các cột đang hiện: https://www.ag-grid.com/javascript-data-grid/excel-export-columns.md
- Ảnh trong Excel khi sắp xếp / lọc: https://techcommunity.microsoft.com/discussions/excelgeneral/sorting-with-images/216839,
  https://www.mrexcel.com/board/threads/sorting-and-filtering-excel-sheet-with-pictures.1170322/,
  https://www.wps.com/office-quick-solution/document-file-issues/how-to-sort-excel-data-with-merged-cells-and-pictures/
- Cây nhiều cấp: đường kẻ dọc giúp dễ đọc (https://forum.cursor.com/t/folder-structure-panel-needs-indent-guides-and-possibly-larger-indents/17895);
  Microsoft khuyên không quá 4 cấp (https://learn.microsoft.com/en-ie/Windows/Win32/uxguide/ctrl-tree-views), Primer khuyên
  xem lại khi quá 10 cấp (https://primer.style/product/components/tree-view/guidelines). Đây là lý do có phần gộp chuỗi nhánh.
- Menu chuột phải: Apple khuyên menu con một lớp, khoảng 3 cụm, chữ lặp lại ở hơn 2 dòng thì gom vào menu con
  (https://developer.apple.com/design/human-interface-guidelines/context-menus.md,
  https://developer.apple.com/design/human-interface-guidelines/menus.md); Microsoft khuyên ngăn cụm bằng đường kẻ
  (https://learn.microsoft.com/en-us/windows/win32/uxguide/cmd-menus). Menu nhánh có 5 cụm vì nhiều việc hơn.
- Swing: `setRowHeight` bằng 0 thì hỏi bộ vẽ chiều cao từng dòng
  (https://docs.oracle.com/javase/jp/8/docs/api/javax/swing/tree/VariableHeightLayoutCache.html).
- Montoya 2026.7 (đọc bằng `javap`): `Proxy.history()`, `history(ProxyHistoryFilter)`, `ProxyHttpRequestResponse`
  (`finalRequest`, `response`, `originalResponse`, `edited`, `time`, `id`...), `Organizer.items(...)`.

## Nhật ký bổ sung

- 18/12/2026: bản nháp đầu.
- 23/12/2026: thêm mục G đến K (cây, menu nhánh, thanh trên, menu trong Burp history, màu theo cụm), hình mẫu
  (`docs/mockups/v16_13/`, dữ liệu giả), xếp lại thành 4 bản, câu hỏi 11 và 12, mục "Đề xuất chưa được duyệt".
