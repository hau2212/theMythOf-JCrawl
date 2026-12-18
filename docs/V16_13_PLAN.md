# V_16.13 trở đi: tự chọn nội dung file xuất, file tổng, STT, thay API từ Burp history, chọn mục trong Danh sách đẩy

> **Bản nháp, sẽ bổ sung liên tục, chưa phải bản cuối.** Chưa code gì. Mỗi lần bổ sung ghi vào mục "Nhật ký bổ sung"
> ở cuối file.

Nền: V_16.12_beta. Đây là tính năng mới, nên theo `VERSIONING.md` tăng MINOR. Việc nhiều, đề xuất chia 3 bản
(V_16.13, V_16.14, V_16.15, xem mục "Thứ tự làm"). Tên bản vẫn có hậu tố `_beta`.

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

## Thứ tự làm (đề xuất, chờ chốt)

| Bản | Nội dung | Vì sao |
|---|---|---|
| V_16.13 | F (ô chọn Danh sách đẩy), E (thay API từ history), D (STT cố định) | Việc nhỏ, độc lập, sửa ngay các ô lỗi trong Excel hiện tại |
| V_16.14 | A1 đến A5 (mô hình xuất, màn thiết kế, VI / EN, bổ sung `Xlsx`), B (file Hỏi đáp gửi khách) | Lõi mới; làm trước cho sổ dự án và Hỏi đáp |
| V_16.15 | Chuyển mọi nút xuất còn lại sang mô hình mới, C (file tổng, file lẻ, bộ xuất), mẫu chung cả nhóm | Nhiều chỗ chạm, cần test golden cho từng nút |

## Test (đặt tên theo bản)

- `V1613PushListIncludedTest`: đọc JSON cũ (thiếu `on`) vẫn bật; đẩy / xuất chỉ lấy mục chọn; số trên nút đúng.
- `V1613HistoryMatchTest`: xếp hạng 5 mức với dữ liệu giả; ID kiểu số, UUID, chữ.
- `V1613ReplaceFromHistoryTest`: Engine với bridge giả: thay xong ô thành Done, bản cũ vào lịch sử, trả lại được,
  **bridge không gửi request nào**.
- `V1613SttTest`: thêm API mới không đổi số cũ; sửa tay giữ qua lần dựng sau; đánh lại có xem trước; khóa chặn sửa;
  dán danh sách ghép đúng.
- `V1614ExportSpecTest`: lưu / đọc JSON; mẫu mặc định ra file giống bản cũ (golden).
- `V1614ExportLabelsTest`: mọi khóa có đủ VI / EN; file English không còn chữ tiếng Việt ở phần JCrawl sinh ra.
- `V1614XlsxProtectionTest`: thứ tự thẻ OOXML, ô trả lời mở khóa, cột Mã khóa, `dataValidation` đúng.
- `V1614ClientQaTest`: file khách không có cột nội bộ; nhập lại câu trả lời được (cả "Mã" và "Key").
- `V1615MasterWorkbookTest`: luật tên sheet (31 ký tự, ký tự cấm, trùng, "History"); mục lục có liên kết tới đủ sheet.
- Xem trước giao diện: `UiPreview -Donly=exportdesigner`, `-Donly=historypick`, `-Donly=pushlist`.
- Thêm các bước thử trong Burp thật vào `BURP_CHECKLIST.md`: đọc history lớn, thay API, chuột phải trong history.

## Rủi ro

- History lớn làm chậm: luồng nền, giới hạn kết quả, nút dừng; cần đo trong Burp thật.
- Đổi cách chọn mục khi đẩy (F): người quen bôi dòng có thể bất ngờ; ghi rõ trên nút số mục sẽ đẩy.
- Chuyển 20 nút xuất: dễ lệch so với bản cũ; mỗi nút một test golden trước khi chuyển.
- Ảnh trong Excel khi khách sắp xếp: mặc định dùng sheet ảnh riêng.
- Mẫu chung vượt giới hạn ô Google Sheet: tách phần chỉnh ô thành bản ghi riêng.
- Dữ liệu khách: xem trước và file thử nằm trong thư mục dự án, không gửi đi đâu; test chỉ dùng dữ liệu giả.

## Câu hỏi cần chốt

1. Thứ tự 16.13 / 16.14 / 16.15 như trên được không, hay làm phần Excel trước?
2. File Hỏi đáp gửi khách: các cột mặc định ở mục B đã đủ chưa? Khách có cần thấy API (Method + Path), Hạn, Mức độ không?
3. Ảnh trong file khách: sheet ảnh riêng có liên kết, hay ảnh ngay trong dòng?
4. English: có muốn ô "Bản tiếng Anh" cho câu hỏi để tự gõ không?
5. STT: chỉ số (1, 2, 3) hay kèm mã nhánh? Xóa API có dồn số không? Khóa STT sau khi gửi khách?
6. Thay bằng API khác hẳn: Excel giữ path cũ (kèm ghi chú) hay đổi theo path mới?
7. Thay request: chỉ đổi kết quả của tài khoản đang lỗi, hay đổi luôn bản gốc dùng để gửi lại cho các vai trò?
8. "Áp dụng cho dự án": chỉ PIC / PIC phụ như mẫu cột bây giờ, hay ai cũng được?
9. Danh sách đẩy: đẩy xong có tự bỏ chọn và ghi "Đã đẩy lúc..." không?
10. Lấy history: chỉ Proxy HTTP history, hay thêm Site map / Organizer?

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
- Montoya 2026.7 (đọc bằng `javap`): `Proxy.history()`, `history(ProxyHistoryFilter)`, `ProxyHttpRequestResponse`
  (`finalRequest`, `response`, `originalResponse`, `edited`, `time`, `id`...), `Organizer.items(...)`.

## Nhật ký bổ sung

- 18/12/2026: bản nháp đầu.
