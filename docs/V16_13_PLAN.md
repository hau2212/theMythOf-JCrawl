# V_16.13 trở đi: giao diện dễ nhìn hơn (cây, thanh trên, menu), tự chọn nội dung file xuất, file tổng, STT, thay API từ Burp history, chọn mục trong Danh sách đẩy

> **V_16.13 đến V_16.22 đã làm xong trên nhánh làm việc theo mục "Thứ tự làm"; còn thử trong Burp thật.** V_16.23 có kế hoạch riêng: [V16_23_PLAN.md](V16_23_PLAN.md). Mỗi lần bổ sung ghi vào mục "Nhật ký bổ sung"
> ở cuối file.

Nền: V_16.12_beta. Đây là tính năng mới, nên theo `VERSIONING.md` tăng MINOR. Việc nhiều, đề xuất chia 9 bản
(V_16.13 đến V_16.22, xem mục "Thứ tự làm"). Tên bản vẫn có hậu tố `_beta`.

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

Bổ sung 23/12/2026 (lần 2):

12. **Nhánh trên cùng** có **viền đậm ôm cạnh trên và cạnh trái**, để phân biệt hoàn toàn. Chọn **phương án 1** cho màu cây.
13. Đang làm một nhánh thì **các nhánh còn lại thành xám**; sang nhánh khác thì nhánh đó lên màu, nhánh cũ thành xám (mục L).
14. **Áp phong cách này cho toàn bộ giao diện**, kiểm tra lại từng màn (mục N).
15. **Rà soát toàn bộ**: cái nào không dùng, cái nào nâng cấp, tối ưu, loại bỏ được thì đề xuất hết (mục O).
16. Thiết kế lại hộp **"Chuyển API sang đường dẫn khác"**, đang rất khó nhìn (mục M).

Bổ sung 23/12/2026 (lần 3):

17. **Tự duyệt cột nào được xuất hiện**, thêm / xóa / sửa nhanh trong extension rồi mới xuất (mục A6).
18. Chưa có file Excel chuẩn thì **crawl như bình thường và đánh số theo thứ tự tìm thấy** API (mục D).
19. Quan trọng: làm trên **hai máy** (PC công ty khoảng 80%, laptop ở nhà) mà **workspace vẫn đồng nhất** (mục P). Hai máy
    **tách biệt hoàn toàn**: không chung OneDrive, không chung mạng.
    Workspace gốc **tạo bản con** để mang sang máy khác; làm xong bấm nút **trả về bản cha**, ra file; mang lên công ty thêm vào là
    **tự gộp** (mục P3).
20. Đề xuất thêm những gì giúp thuận công việc (mục Q).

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

Thêm lớp mới vào gói `export/` đã có (thuần Java, test được, không đụng Swing / Burp):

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

### A6. Duyệt rồi mới xuất

![Duyệt trước khi xuất](images/v16_13_duyet_truoc_khi_xuat.png)

Đã chốt 23/12/2026: người dùng duyệt cột nào được xuất hiện và sửa nhanh trong extension, xong mới ra file. Màn này là phần
"Xem trước" của A2, làm thành một bước bắt buộc với file gửi khách.

- **Cột chia 3 nhóm**: *Được xuất hiện* (đã duyệt), *Chờ bạn duyệt* (cột JCrawl mới thêm ở bản sau, **mặc định tắt**),
  *Chỉ nội bộ* (không vào file khách; muốn bật phải xác nhận riêng). Cột mới không bao giờ tự lọt ra file.
- **Sửa thẳng trong bảng**: bấm đúp vào ô để sửa, phím Delete để bỏ dòng, thêm dòng trống, thêm cột, kéo đổi thứ tự.
  Dán nhiều ô từ Excel vào được. Có Hoàn tác, Làm lại.
- **Sửa ở đây chỉ đổi file xuất.** Ô đã sửa có góc cam. Chuột phải ô: "Về chữ gốc" hoặc "Lưu luôn vào dự án" (chỉ với ô ghi
  chú, câu hỏi, tên chức năng, STT; không cho sửa kết quả test theo đường này).
- **Lần xuất sau nhớ chỉnh sửa cũ** (ghép theo Mã dòng). Dữ liệu gốc đổi sau khi đã sửa tay thì ô đó hiện cả hai để chọn.
- **Dải kiểm tra trước khi xuất**: số dòng, cột, ảnh; đã bỏ, sửa, thêm bao nhiêu; có token, cookie, email, IP nội bộ trong nội
  dung hay không. File gửi khách mà thấy thì khóa nút tới khi xử lý hoặc xác nhận.
- Nút chính: "Duyệt và xuất file". File nội bộ có thêm "Xuất nhanh": dùng mẫu đã duyệt lần trước, không hỏi lại.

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

**Đã chốt 23/12/2026:** không có file chuẩn thì crawl như bình thường, STT mặc định là **thứ tự tìm thấy** (API tìm thấy đầu tiên
là 1). Số hiện ngay ở cột STT của cây và Bảng API, trong lệnh Copy `{stt}. {path}` và trong file xuất.

- STT khác với "API 11": số API là số nội bộ, tính cả bản trùng và API đã xóa nên hay bị nhảy. STT chỉ đếm API thật của dự án,
  và **cùng một API ở mọi tài khoản có cùng STT**.
- Crawl trước, file chuẩn đến sau: dòng khớp hiện STT của file, số tìm thấy vẫn giữ ở cột riêng để đối chiếu.
- Làm ở hai máy: số đã có ở bản chính không đổi, API mới lấy số kế tiếp (mục P5).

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

**Cập nhật 23/12/2026:** phần này nằm trong [NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md) mục 9: mỗi API có tab "Trong Burp history (n)", đếm số lần, so và thay ngay tại
đó. E1 và E4 dưới đây giữ nguyên; E2, E3 thay bằng bản mới.

Ví dụ: API #12 `GET /api/v1/orders/{id}` của tài khoản A đang "Error 400". Trong Burp HTTP history có bản 200 người dùng
đã bấm trên trình duyệt. Người dùng chọn bản đó để thay, ô Excel thành "Done 200" và ghi nguồn.

### E1. Lấy history (chỉ đọc, không gửi gì)

- Thêm vào `Bridge`: `proxyHistory(HistoryQuery)` trả danh sách gọn (id, method, host, path, query, status, độ dài, giờ,
  `edited`). `MontoyaBridge` gọi `api.proxy().history(filter)` và lấy `finalRequest()` / `response()` (bản thực sự đã đi
  qua Proxy). Byte đầy đủ chỉ lấy khi người dùng bấm vào một dòng.
- Chạy trên luồng `JCrawl-history-N`, có nút dừng, tối đa 500 kết quả. History có thể rất lớn và Montoya lọc trên toàn
  bộ, nên lọc một lần bằng trường rẻ (host, path) rồi mới xếp hạng. Cần thử trên dự án Burp lớn (thêm vào
  `BURP_CHECKLIST.md`).
- Bộ đọc này dùng chung với trang Đối chiếu; cách đọc history rất lớn ghi ở mục 5 của [DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md).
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

- **Nhánh trên cùng có viền đậm**: vạch trái 6 px và vạch trên 4 px, màu xanh đen, liền nhau ở góc. Vạch trái chạy hết phần
  của nhánh đó. Giữa hai nhánh trên cùng có khoảng hở 8 px, nên nhìn là biết hết nhánh này sang nhánh khác. Màu này không
  trùng màu của cụm nào.
- **Mỗi cụm** (cấp ngay dưới) cũng có viền trên và trái, mảnh hơn (2 px và 5 px), đúng màu của cụm.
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
- **Màu**: đã chốt phương án 1 (23/12/2026).
  - **Phương án 1 (đã chọn): mỗi cụm chức năng một màu.** Nhánh con dùng cùng màu với cụm, đậm nhạt xen kẽ. Cụm mặc
    định là cấp ngay dưới nhánh gốc, đổi được cấp trong Cài đặt.
  - Phương án 2, không chọn: mỗi cấp một màu (hình `images/v16_13_cay_theo_cap.png`). Cha và con khác màu rõ hơn, nhưng hai cụm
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

## L. Làm xám phần còn lại khi đang làm một nhánh

![Làm xám phần còn lại](images/v16_13_lam_xam.png)

Hiện có "Tập trung vào nhánh", nhưng nó **ẩn hẳn** các nhánh khác và dựng lại cây (`TreeTab.setFocusBranch`,
`BranchTree.setFocus`), muốn sang nhánh khác phải thoát ra trước. Cái cần thêm: vẫn thấy cả cây, chỉ nhánh đang làm có màu.

### L1. Cách hoạt động

- **Nhánh đang làm** là nhánh của dòng đang chọn (chọn API thì lấy nhánh chứa API đó), tính cả nhánh con của nó.
- Phần còn lại thành xám: vạch, dải ngang, icon, nhãn, chữ. Đường từ nhánh trên cùng xuống nhánh đang làm vẫn giữ màu để
  biết mình đang ở đâu.
- **Chọn sang nhánh khác thì tự đổi**: nhánh mới lên màu, nhánh cũ thành xám. Không phải bấm thêm gì.
- Cây không dựng lại, không cuộn, không đóng mở nhánh. Chỉ vẽ lại màu, nên vị trí các dòng đứng yên.
- **Dòng xám vẫn dùng được bình thường**: bấm, chuột phải, kéo thả.
- **Không bao giờ làm xám**: request chờ bạn duyệt, dòng đang gửi, dòng vừa bắt được. Trình duyệt đang đợi mà dòng đó bị
  chìm đi thì dễ bỏ sót. Thanh "Đang làm" cũng ghi số request chờ duyệt ở nhánh khác.
- Nhãn "cần xem" ở nhánh khác thành xám nhưng còn nguyên chữ và số.

### L2. Thanh "Đang làm"

Một hàng 38 px ngay trên cây: tên nhánh đang làm, chọn **Làm xám / Ẩn phần còn lại**, **Ghim**, **Hiện màu tất cả**.

- "Ẩn phần còn lại" chính là "Tập trung" hiện nay. Hai kiểu nằm chung một chỗ, bỏ dải "Tập trung" riêng ở Cây và ở Bảng API.
- **Ghim** giữ nguyên nhánh đang làm khi bấm xem dòng ở nhánh khác.
- Phím Esc trong cây: hiện màu tất cả. Chọn lại một dòng thì tiếp tục.
- Cài đặt > Giao diện > "Khi chọn một nhánh": Làm xám phần còn lại / Ẩn / Không làm gì.
- **Phạm vi có màu**: đúng nhánh đang chọn (như hình), hoặc cả cụm chức năng (câu hỏi 13).

### L3. Lưu ý khi làm

- Chữ xám vẫn phải đọc được: độ tương phản từ 4.5:1 trên nền trắng và nền tối, kiểm bằng `ThemeContrastTest`.
- Tính một lần khi đổi dòng chọn (tập nhánh đang làm), bộ vẽ chỉ tra tập đó. Không tính lại đường dẫn ở từng dòng.
- Giữ phím mũi tên chạy qua nhiều nhánh sẽ nhấp nháy: chờ khoảng 120 ms rồi mới đổi màu.
- Bảng API dùng cùng quy tắc: dòng thuộc nhánh khác thành xám.

## M. Hộp "Chuyển API sang nhánh khác"

![Hộp chuyển nhánh](images/v16_13_chuyen_nhanh.png)

### M1. Vì sao khó nhìn (`ui/PathPicker`)

- Danh sách phẳng, mỗi dòng là **cả đường dẫn**. Dòng nào cũng bắt đầu giống nhau, phần khác nhau nằm ở cuối thì bị cắt.
- Không icon, không màu, không thụt cấp, không biết nhánh có bao nhiêu API, không biết API đang nằm ở đâu.
- Ô nhập ở dưới cho gõ tự do: gõ sai một chữ là **tạo nhánh mới mà không báo**.
- Nút tên "Chọn", không nói sẽ làm gì. Cỡ cố định 640 × 520, không theo cỡ chữ.

### M2. Thiết kế mới

- **Trên cùng**: API nào đang được chuyển (Method, Path, số API) và **đang ở nhánh nào**. Nhiều API thì ghi "Chuyển 5 API từ
  3 nhánh", bấm để xem danh sách.
- **Ô tìm**: gõ vài chữ, không cần dấu, không cần đúng thứ tự.
- **Gần đây** (5 nhánh vừa dùng) và **Nhánh đích**: bấm một lần là chọn.
- **Cây cùng kiểu với cây chính** (viền đậm, vạch màu theo cụm, gộp chuỗi nhánh một con), mở sẵn đúng chỗ API đang nằm.
  Dòng "đang ở đây" bị mờ và không chọn được.
- **Khi tìm**: đổi thành danh sách 2 dòng, **tên nhánh ở trên, đường dẫn cha ở dưới**. Dài quá thì rút gọn ở giữa, tên cuối
  không bao giờ bị cắt. Chữ khớp được tô.
- **Khung "Sẽ nằm ở"**: đường dẫn đích đầy đủ và số API đang có. Nếu là nhánh chưa có thì khung đổi màu và ghi "Chưa có. Sẽ
  tạo 1 nhánh mới: ...". Nếu có nhánh tên gần giống thì gợi ý dùng nhánh đó.
- **"Nhánh mới trong ..."**: chỉ gõ tên nhánh, chọn loại (button, icon, menu...), không phải gõ cả đường dẫn.
- Nút chính ghi đúng việc: **"Chuyển 1 API"**. Enter để chuyển, Esc để hủy, mũi tên lên xuống chạy được từ ô tìm.
- Chuyển xong có thông báo kèm **Hoàn tác** và **Mở nhánh**. Kéo thả đã có Hoàn tác, chuyển bằng hộp này thì chưa.

### M3. Dùng chung một hộp cho mọi chỗ chọn nhánh

| Chỗ | Hiện tại |
|---|---|
| Chuyển API sang đường dẫn khác (`MainPanel`) | `PathPicker` |
| Chọn đích cho request mới (`MainPanel`) | `PathPicker` |
| Vị trí giữ chỗ, 2 chỗ (`AuditTab`) | `PathPicker` |
| Thêm vào nhánh khác, từ Burp history (mục J) | ô gõ chữ trơn |

## N. Áp phong cách này cho toàn bộ giao diện

![Các màn khác](images/v16_13_cac_man.png)

Tôi chụp lại các màn của V_16.12 với dữ liệu giả và xem từng màn. Bốn hình trên là mẫu, các màn khác theo cùng luật.

**Bản chi tiết của mục này là [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md)** (lần 6): kết quả soi 115 hình, luật giao diện, phần Excel làm lại
thành 7 trang, mọi màn còn lại, cách kiểm trước và sau. Danh mục từng chỗ trong code: [GIAO_DIEN_DANH_MUC.md](GIAO_DIEN_DANH_MUC.md).
Chỗ nào hai bản khác nhau thì theo bản chi tiết.

### N1. Luật chung

1. **Vạch màu mép trái** cho biết cụm chức năng (dòng API) hoặc loại việc (dòng việc). Nền trắng, không tô cả dòng.
2. **Viền đậm trên và trái** chỉ dành cho nhóm lớn nhất của màn.
3. **Một chiều cao nút (30 px)**, một thanh công cụ một hàng, một nút chính mỗi màn. Gửi tới site luôn màu cam, việc khác màu
   xanh dương. Hiện "Gửi mục chọn" màu xanh còn "Gửi API" màu cam.
4. **Method một kiểu**: nhãn có viền. Hiện có 3 kiểu (nhãn, chữ màu, chữ trơn).
5. **Bảng nào cũng dùng `ThemedTable`**. Còn 5 bảng tự làm: `LoggerExportDialog`, `ServerEditor`, `ClientRoundsPanel`,
   `ServerTab`, `PushListPage`.
6. **Màn trống có hướng dẫn** một câu và một nút, không hiện dãy số 0.
7. **Mỗi số liệu hiện một chỗ.** "11 API, 6 nhánh" hiện ra 4 lần trên cùng một màn.
8. Chữ: không viết hoa cả dòng, không ghép tên API / nhánh vào dòng menu, không lẫn tiếng Anh ("Reset Dedup Cache",
   "Clear All", "Real-time").

### N2. Từng màn

| Màn | Đang vướng | Sửa |
|---|---|---|
| Thu thập | Tiêu đề trang chiếm riêng một hàng; công cụ bên phải hiện mờ khi chưa chọn gì | Gộp vào thanh trên (mục I); chưa chọn thì hiện hướng dẫn |
| Bảng API | "Cây nhánh" và "Danh sách nhánh" cạnh nhau, cùng nội dung | Chỉ còn cây; cột số API đưa vào dòng nhánh |
| Phân quyền > Ma trận | 5 nút và chú thích màu chiếm 3 hàng | Một hàng; chỉ ô cần xem có nền màu; chú thích khi rê chuột |
| Hộp việc > Đang chờ | Hiện cả mục bằng 0 | Chỉ hiện việc đang có, mỗi việc một nút |
| Hộp việc > Cần xử lý | Cùng nhóm nút lặp ở thanh trên và khung dưới (`AuditTab`) | Giữ một chỗ, cạnh API đang chọn |
| Hộp việc > Lỗi | 7 thẻ màu đều là 0 | Màn trống có hướng dẫn |
| Dự án | 4 lớp điều hướng, 4 kiểu khác nhau | Một hàng trang duy nhất |
| Dự án > Server | Một đoạn chữ dài, tiêu đề viết hoa | Thẻ số bấm được và biểu đồ thanh |
| Báo cáo & Xuất | Dãy nút to nhỏ khác nhau | Danh sách file: tên, mô tả một dòng, nút Xuất (làm cùng mục A) |
| Cài đặt | Tên tùy chọn bị cắt ("Kiểu n...", "Màu nhánh trên c..."), nút cuối bị cụt | Danh mục bên trái, cột tên đủ rộng |

### N3. Một khung hộp thoại chung

25 class tự dựng hộp thoại. Khoảng 9 class ghi cứng kích thước, 5 class đóng được bằng Esc. Khung chung lo: đầu, thân, chân
(việc phụ bên trái, Hủy và nút chính bên phải), kích thước theo cỡ chữ và không vượt màn hình, nhớ kích thước, Esc, Enter.
Chuyển dần theo từng bản, tới V_16.22 thì hết. 89 chỗ gọi `JOptionPane` cũng về khung này; chỗ hỏi trước khi xóa hoặc gửi làm trước.

## O. Rà soát toàn bộ: đề xuất bỏ, gộp, sửa, nâng cấp

Cách làm: đọc code, quét bytecode tìm hàm không ai gọi, chụp các màn. **Chưa chạy trong Burp thật.** Chưa sửa gì, chờ duyệt
từng dòng.

### O1. Sửa trước (đang sai hoặc trái luật)

| # | Chỗ | Vấn đề | Đề xuất |
|---|---|---|---|
| O1.1 | Ma trận > Đẩy sang Logger++ (`LoggerPushDialog`) | Có ô gắn header `X-JCrawl-Ref` (vai trò, nhánh) vào request gửi tới site. Tắt sẵn, nhưng bật là trái luật "không thêm gì vào request" | Bỏ ô và phần gắn header |
| O1.2 | Cài đặt > Kiểm tra Logger++ (`Engine.sendLoggerCheck`) | Gửi `GET /?jcrawl-check=...` với `User-Agent: JCrawl-check`, mặc định tới chính site đang test | Bỏ; thay bằng hướng dẫn tìm một request vừa gửi |
| O1.3 | Dự án > Server (`ServerTab`, khoảng dòng 320) | Ghi "Bảo vệ round: BẬT, gửi kiểm thử không tạo dòng mới". Từ V_13.9 phần này không còn chạy, nên **gửi kiểm thử vẫn được tính** | Sửa chữ cho đúng, bỏ dòng bộ lọc `X-JCrawl-Skip` |
| O1.4 | Thông báo khi thêm vào Danh sách đẩy (`MainPanel`) | Ghi sai chỗ mở: "Hộp việc > Danh sách đẩy". Trang đã chuyển sang Dự án | Sửa chữ, thêm nút mở thẳng |
| O1.5 | Hộp chọn nhánh (`PathPicker`) | Gõ sai là tạo nhánh mới, không báo | Mục M |
| O1.6 | `UiPreview` | Chụp toàn bộ màn dừng giữa chừng từ V_16.12 vì trang Cây đã đổi chỗ, 12 bước sau không được chụp | Sửa, để còn kiểm giao diện mới |
| O1.7 | Dữ liệu mẫu trong gợi ý, test, tài liệu cũ | Có tên và địa chỉ trông như thật | Đổi sang dữ liệu bịa |
| O1.8 | Mở / lưu workspace (`Engine.open`, `Engine.flush`) | `state.json` hỏng thì mở trống rồi ghi đè; hai máy mở cùng lúc, hoặc chép đè thư mục, thì xóa phần của nhau | Mục P2, P5, **làm đầu tiên** |

### O2. Bỏ (không ai dùng)

| # | Cái gì | Ghi chú |
|---|---|---|
| O2.1 | `DupPopup`, `Terms`, `kit/StatusDot`, `Palette` | Khoảng 390 dòng, không có chỗ dùng trong bản chạy |
| O2.2 | `ServerTab.checkLoggerFilter` | Không ai gọi; còn chứa phần gắn `X-JCrawl-Skip` |
| O2.3 | 47 hàm và 13 biến không có chỗ gọi, kể cả trong test | Xóa từng nhóm nhỏ, chạy đủ test sau mỗi nhóm |
| O2.4 | 74 hàm chỉ test gọi | **Giữ**; đa số là chỗ để test, bỏ sẽ mất test |

### O3. Gộp (hai thứ làm cùng một việc)

| # | Đang có | Đề xuất |
|---|---|---|
| O3.1 | "Đồng đội (cũ)" và "Phòng LAN" cạnh "Làm chung" của dự án. Khoảng 3.450 dòng; mỗi API bắt được còn bị ghi thêm một bản cho phần này | Bỏ phần cũ nếu nhóm không còn dùng (câu hỏi 14) |
| O3.2 | Hai đường sang Logger++: `LoggerPushDialog` **gửi lại request**, Danh sách đẩy thì không | Chỉ giữ Danh sách đẩy |
| O3.3 | Ba hộp cho việc chặn: Chặn, Chặn & gửi lại (6 tab), Bảo vệ dữ liệu | Một hộp, 3 phần. Làm sau cùng vì đụng việc giữ request |
| O3.4 | Hai bộ luật chặn trong lõi (`ActionInterceptRule`, `ActionPolicyLedger`) | Chỉ còn một; luật đã lưu tự chuyển sang |
| O3.5 | "Tập trung" viết hai lần (Cây, Bảng API) | Một thanh dùng chung (mục L) |
| O3.6 | "Crawl bằng" ở 2 màn; "Bắt" ở thanh trên và thanh dưới | Mỗi thứ một chỗ |
| O3.7 | Hơn 30 cách ghi khác nhau cho việc "Đẩy" | Ba động từ: **Gửi** (tới site), **Đẩy** (lên server), **Mở trong** (Repeater, Logger++) |
| O3.8 | Tùy chọn "trả về Proxy Burp tự gửi (cũ)" | Giữ tới khi thử trong Burp thật, rồi bỏ |

### O4. Nâng cấp và tối ưu

| # | Cái gì | Lợi |
|---|---|---|
| O4.1 | Khung hộp thoại chung (mục N3) | Cửa sổ nào cũng Esc được, không bị cắt chữ |
| O4.2 | 8 hàm tạo nút, khoảng 57 chỗ ghi cứng chiều cao: gom về một | Đồng đều, đổi cỡ chữ không vỡ |
| O4.3 | Tìm nhanh (Ctrl+K): bỏ 8 dòng "(tab ... cũ)", thêm tìm nhánh và API | Nhảy tới nhánh không cần cuộn |
| O4.4 | Hoàn tác cho mọi lần chuyển, đổi tên, xóa nhánh | Hiện chỉ một số thao tác có |
| O4.5 | Tách hàm quá dài (`ActionLedgerTabBuilder.build` 820 dòng, `ProxyInterceptDialog.buildView` 600...) | Dễ sửa, ít lỗi. Chỉ tách khi đụng tới, không đổi hành vi |
| O4.6 | Cây lớn: đo 5.000 dòng trước và sau khi vẽ kiểu mới | Đã đo, xem "Tốc độ với dự án lớn" trong `V16_21_CHO_CU_CHO_MOI.md` |

## P. Làm trên hai máy (PC công ty và laptop ở nhà)

![Hai máy](images/v16_13_hai_may.png)

Mục tiêu: crawl ở máy nào cũng thấy cùng cây, cùng số API, cùng vai trò và luật chặn.

**Đã chốt 23/12/2026:** hai máy tách biệt hoàn toàn, nên cách chính là **bản cha / bản con** (P3): cha tạo con, con trả về,
cha tự gộp (P5). Thư mục đồng bộ như OneDrive chỉ là phương án phụ (P6).

### P1. Hiện trạng (V_16.12)

| Nằm trong thư mục workspace / dự án (chép đi là có) | Nằm trong Burp của từng máy (không đi theo) |
|---|---|
| API, request, response, kết quả theo vai trò | Vai trò (header, cookie, JWT), tài khoản đang crawl |
| Cây nhánh, vị trí, màu, nhóm, số API | Cài đặt: bộ lọc bắt, tốc độ gửi, cách gửi lại |
| File Excel chuẩn đã nạp, lượt gặp | Luật chặn, chính sách request ghi / xóa |
| Hỏi đáp, ảnh, lỗi đã đánh dấu, Danh sách đẩy | Loại nhánh, Tag, `{placeholder}`, kiểu tên khi đẩy |
| Cấu hình dự án, báo cáo, sao lưu | Token server theo dõi, mật khẩu Elastic (**cố ý** không đi theo) |

Ba trường hợp mất dữ liệu, đã thử lại bằng dữ liệu giả:

- **Mở cùng lúc ở hai máy thì máy lưu sau xóa phần của máy kia.** JCrawl đọc `state.json` một lần lúc mở rồi ghi đè cả file.
  Số API cũng cấp riêng ở từng máy, nên hai API khác nhau có thể cùng số và ghi vào cùng thư mục `apis/<số>/`.
- **File tải về dở dang thì mất cả cây.** `state.json` hỏng thì JCrawl mở workspace trống, lần lưu kế tiếp ghi đè file cũ, không
  để lại bản dự phòng (`Engine.open`).

- **Chép đè hai thư mục đã làm riêng thì mất API.** Thử: chung API 1, 2; PC thêm 3, 4; laptop thêm 3. Chép đè xong, API 3 của PC
  biến mất.

Đã thử và **đúng**: tắt Burp, chép cả thư mục dự án sang máy khác (đường dẫn khác), làm tiếp, chép ngược về. Cây, API, request,
response đủ hết ở cả hai chiều.

"Làm chung" qua Google Sheet không thay được việc này: nó mang trạng thái, ghi chú, hỏi đáp; tùy chọn "Chia sẻ chi tiết" có thêm
request đã che token và cây, nhưng chỉ để **xem** của đồng đội, không thành workspace để làm tiếp.

### P2. Chặn mất dữ liệu (làm trước, kể cả khi chỉ dùng một máy)

- Giữ **3 bản `state.json` gần nhất**. Đọc hỏng thì dùng bản tốt gần nhất và báo, **không bao giờ** tự mở trống rồi ghi đè.
- Không đọc được bản nào: mở chế độ chỉ xem, hiện lý do và nút "Thử lại".
- Mỗi lần lưu ghi thêm `ban-ke.json`: số lần lưu, mã máy, phiên bản JCrawl, danh sách file kèm kích thước. Lúc mở so lại để biết
  còn thiếu file nào.
- Trước khi ghi: `state.json` trên đĩa khác bản mình đọc lần cuối thì **dừng ghi và hỏi**, không ghi đè.

### P3. Bản cha và bản con (cách chính, theo ý người dùng 23/12/2026)

| Bước | Ở đâu | Người dùng làm | JCrawl làm |
|---|---|---|---|
| 1 | PC công ty | Dự án > **"Tạo bản con mang đi..."** | Ra một file `.jcrawl` có mật khẩu; ghi vào cha: con tên gì, tạo lúc nào |
| 2 | Laptop | **"Thêm workspace từ file..."** | Mở như workspace bình thường, trên đầu có nhãn "Bản con của ... / PC công ty" |
| 3 | Laptop | Làm xong, bấm **"Trả về bản cha..."** | Ra file **chỉ gồm phần đã làm thêm hoặc đã đổi** nên nhẹ |
| 4 | PC công ty | **"Thêm workspace từ file..."** | Nhận ra con của mình, sao lưu, **tự gộp**, hiện kết quả và nút Hoàn tác |

**Khả thi.** Đã thử gộp bằng dữ liệu giả ở mức file: chung 2 API, cha thêm 3, con thêm 3 (trùng 1) thì ra đủ 7 API; API nào đúng request và
response của nó; API gặp lại sau đó vẫn được nhận là trùng. Phải mang theo cả sổ vị trí (`places`), thiếu nó thì số thứ tự bản trùng bị sai.

Vì sao gộp tự động được: bản con giữ **ảnh chụp lúc tách** (dấu của từng API, kết quả, vị trí). So ba bên lúc tách / cha / con thì biết bên
nào đã đổi cái gì, kể cả **xóa**:

| Lúc tách so với bây giờ | Kết quả gộp |
|---|---|
| Chỉ con đổi, thêm hoặc xóa | Lấy của con |
| Chỉ cha đổi, thêm hoặc xóa | Giữ của cha |
| Cả hai đổi giống nhau | Giữ một |
| Cả hai đổi khác nhau | Lấy bản mới hơn, giữ bản kia trong lịch sử, đưa vào **Cần xử lý** để xem lại |
| Một bên xóa, bên kia sửa | Giữ lại, đưa vào **Cần xử lý** |

Chi tiết phải làm đúng:

- **Một cửa vào**: chỉ có một nút "Thêm workspace từ file...". File tự nói nó là bản con, file trả về hay workspace thường.
- **Thêm trùng file không sao**: file trả về đã gộp rồi thì báo "đã gộp lúc ...", không gộp lần hai.
- **Trả về nhiều lần được**: con dùng tiếp sau khi trả; lần sau chỉ gửi phần mới.
- **Mang bản con mới về mà laptop còn việc chưa trả**: gộp vào con đang có, không ghi đè.
- **Số API**: bản cha không đổi số nào. API mới của con giữ số nếu còn trống, không thì lấy số kế tiếp; kết quả gộp ghi "231 thành 245".
- **File của cha khác**: không tự gộp, hỏi chọn dự án rồi mới gộp (P5).
- **Cha không bị khóa** khi con đang ở ngoài. Mất con thì bấm "Bỏ bản con này", cha không ảnh hưởng.
- **Bản con mặc định không nối Google Sheet của nhóm**, để không gửi trùng dưới cùng một tên. Trả về rồi thì cha gửi.
- Mỗi tài khoản web là một workspace: mặc định mang cái đang mở, có ô chọn mang thêm các tài khoản khác của dự án.
- File có mật khẩu (AES-GCM, khóa dẫn từ mật khẩu bằng PBKDF2, có sẵn trong JDK), kiểm đủ và đúng trước khi đụng tới bản đang có.
  Hai máy khác phiên bản JCrawl thì báo máy nào cần cập nhật.

Phải thêm vào dữ liệu (hiện chưa có):

- **Mã cố định** cho workspace. Hiện chỉ có tên và đường dẫn.
- **Giờ gửi** cho từng kết quả của vai trò. Hiện không lưu, nên không biết kết quả nào mới hơn. Kết quả cũ không có giờ thì đưa vào Cần xử
  lý khi hai bên khác nhau.
- Trường riêng `clone_of`. **Không** dùng `parent` sẵn có: nó đang nghĩa là "tài khoản web kế tiếp" (bắt đầu không có API), dùng chung thì sổ
  dự án sẽ đếm bản con thành một tài khoản nữa.

#### Mở rộng thêm

| # | Mở rộng | Lợi | Đánh giá |
|---|---|---|---|
| R1 | **Nhiều bản con** cùng lúc, có danh sách: con nào, ở đâu, tạo lúc nào, đã trả chưa | Nhiều máy, hoặc đưa cho đồng nghiệp làm phụ | Nên làm |
| R2 | **Nhắc chưa trả**: ở con "12 API chưa trả về cha", ở cha "Laptop 3 ngày chưa trả" | Đỡ quên | Nên làm |
| R3 | **Xóa bản con sau khi trả** (hỏi trước, nhắc nếu còn việc chưa trả) | Không để dữ liệu khách trên máy cá nhân | Nên làm |
| R4 | **Nhãn "làm ở máy nào"**: lọc API theo PC công ty / Laptop | Kiểm lại phần làm ở nhà | Nên làm |
| R5 | **Mang một phần**: chỉ vài nhánh, hoặc gói nhẹ không kèm request, response, token | File nhỏ, ít dữ liệu khách ra ngoài | Nên làm, sau |
| R6 | **Giao việc**: chọn nhánh cần làm ở nhà, lúc trả về báo "xong 12/15" | Hợp khi chia cho đồng nghiệp | Tùy |
| R7 | Con của con | Dễ rối, ít khi cần | Không nên |

### P4. Cài đặt đi theo dự án

- Thêm `cau-hinh-may.json` trong thư mục dự án: vai trò, bộ lọc, luật chặn, loại nhánh, tag, placeholder, kiểu tên, mẫu xuất.
- Mở ở máy khác mà thấy khác thì hiện bảng so sánh, chọn "Dùng của dự án" hoặc "Giữ của máy này" cho từng mục.
- **Không bao giờ ghi vào**: token server theo dõi, mật khẩu Elastic. Nhập riêng ở mỗi máy một lần.
- Chỉ ở từng máy: cỡ chữ, bố cục, kích thước cửa sổ.
- Token đăng nhập trong vai trò: mặc định **không** kèm, có ô để bật (câu hỏi 17). Lưu ý request đã bắt trong workspace vốn đã
  chứa token và cookie.

### P5. Gộp hai bản đã lệch nhau

Dùng chung bộ gộp của P3 cho hai workspace **không** có quan hệ cha con: **lần đầu** gom hai bản đang rời nhau hiện nay (chọn một bản làm
cha), hoặc khi đồng nghiệp gửi workspace. Khác P3 ở chỗ không có ảnh chụp lúc tách, nên **xem trước rồi mới gộp**.

- Ghép API theo Method + host + path đã chuẩn hóa, **không** theo số.
- **Số đang dùng ở bản chính giữ nguyên.** API mới từ bản kia lấy số kế tiếp, theo thứ tự lúc tìm thấy. STT (mục D) cũng vậy.
- Không đoán được bên nào đã xóa: API chỉ có ở một bên thì giữ.
- Vị trí hoặc kết quả khác nhau: đưa vào danh sách để chọn, có "Lấy hết của bản chính" và "Lấy hết của bản kia".
- Tự sao lưu trước khi gộp. Có Hoàn tác.

### P6. Thư mục đồng bộ (phụ, chỉ làm khi có người cần)

- Dành cho hai máy cùng đăng nhập một OneDrive công ty. Ghi "máy nào đang giữ" vào workspace, có nút "Xong ở máy này"; máy kia mở khi
  chưa bàn giao thì chọn Chờ, Chỉ xem, hoặc làm bản riêng rồi gộp.
- Thấy file trùng do OneDrive tách ra (tên có thêm tên máy) thì báo và mở phần gộp (P5).

### P7. So sánh các cách

| Cách | Giống nhau tới đâu | Điều kiện |
|---|---|---|
| **Bản cha / bản con (đã chọn)** | Giống hết sau mỗi lần trả về và gộp, trừ token từng máy | Mang được một file giữa hai máy |
| Một workspace trong OneDrive công ty | Giống hết, trừ token từng máy | Hai máy chung OneDrive: **không có** |
| Điều khiển từ xa vào PC công ty | 100%, vì là cùng một máy | Hai máy có mạng tới nhau: **không có** |
| Không mang được file nào | **Không thể giống nhau** | Mỗi máy một phạm vi riêng |

- **File project của Burp (`.burp`) không để trong OneDrive**: PortSwigger ghi nhận hỏng file khi để ở thư mục đồng bộ hay ổ mạng.
  Để ở ổ cứng từng máy. Workspace JCrawl không phụ thuộc file này, nhưng **history của Burp vẫn riêng từng máy**, nên mục E ở
  laptop chỉ thấy history của laptop.
- Dữ liệu là của khách: hỏi công ty trước khi mang về nhà; ổ laptop và USB nên mã hóa (BitLocker).

## Q. Đề xuất thêm cho thuận việc (chờ duyệt từng dòng)

| # | Đề xuất | Lợi | Đánh giá |
|---|---|---|---|
| Q1 | **Điền kết quả vào file gốc của khách**: xuất bản sao giữ nguyên màu, công thức, sheet khác; chỉ điền vào cột được chọn | Không phải chép tay từ file JCrawl sang file khách | Nên làm |
| Q2 | **So với lần xuất trước**: tô ô thay đổi, thêm sheet "Có gì mới" | Khách và PIC thấy ngay phần mới | Nên làm |
| Q3 | **Báo cáo cuối ngày** một nút: API mới, kết quả đổi, câu hỏi mới, việc còn chờ | Đỡ tự tổng hợp | Nên làm |
| Q4 | **"Làm tiếp chỗ dở"** khi mở: nhánh đang làm, API chờ xếp chỗ, vai trò hết hạn đăng nhập | Hợp với đổi máy | Nên làm |
| Q5 | **Quét token, cookie, email, IP** trước khi gửi khách (A6) | Tránh lộ dữ liệu | Nên làm |
| Q6 | **"Excel của tôi" nhận sửa tay**: thấy ô bị sửa thì hỏi "lấy vào dự án" trước khi ghi đè. Hiện bị ghi đè luôn | Không mất công sửa | Nên làm |
| Q7 | **Xuất và nạp Excel chạy nền**: nạp file, độ phủ, Lỗi, Ma trận, Hỏi đáp, gửi khách, lấy danh sách làm Excel chuẩn | Burp không đứng với file lớn | Nên làm, nhỏ |
| Q8 | Tiến độ theo nhánh: đã test / tổng, còn thiếu vai trò nào | Biết còn bao nhiêu việc | Tùy |
| Q9 | Hẹn giờ tự xuất hằng ngày | Ít cần khi đã có Q3 | Chưa cần |

## Thứ tự làm (đề xuất, chờ chốt)

| Bản | Nội dung | Vì sao |
|---|---|---|
| V_16.13 | P2 đến P5 (hai máy: chặn mất dữ liệu, bản cha / bản con, cài đặt theo dự án, gộp), R1 đến R4, O1 (sửa chỗ sai), chữ mờ và B1 đến B4, B6, B12, B13 của kế hoạch giao diện, V1 đến V6 của phần Server, **giữ và đẩy đúng bản 200** ([NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md) mục 8) | Đang có thể mất dữ liệu thật; ít đụng giao diện |
| V_16.14 | **Nhận diện đúng API**, bôi đen phần `{id}`, history của từng API, E (thay API từ history) ([NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md)) | STT, đối chiếu, Excel, server đều đếm theo số API; đếm sai thì các phần sau sai theo |
| V_16.15 | G, L (cây, viền đậm, làm xám), M (hộp chuyển nhánh), H, I, J, K (menu, thanh trên), F (ô chọn Danh sách đẩy), Q4 | Dùng hằng ngày |
| V_16.16 | D (STT theo thứ tự tìm thấy), R5, **trang Đối chiếu** Burp history, extension, server ([DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md)) | Đánh số lần đầu theo số API đã gộp, nên làm sau P5 và V_16.14; dùng lại bộ đọc history của V_16.14 |
| V_16.17 | Excel: Tổng quan, Danh sách API, Hỏi đáp, Khách hàng (E1 đến E4 của kế hoạch giao diện), khung hộp thoại và bảng dùng chung, trang Server mới | Cần khung cây và thanh trên của V_16.15 |
| V_16.18 | A1 đến A6 (mô hình xuất, màn duyệt, VI / EN, bổ sung `Xlsx`), B (file Hỏi đáp gửi khách), Q1, Q5, Q6, Q7 | Lõi mới; làm trước cho sổ dự án và Hỏi đáp |
| V_16.19 | **Bảng Excel trên web** (W1), sửa ảnh trước khi gửi khách (W4), xem [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md) | Dùng chung bản nháp với màn duyệt của V_16.18 |
| V_16.20 | Chuyển mọi nút xuất còn lại sang mô hình mới, C (file tổng, file lẻ, bộ xuất), Q2, Q3, mẫu chung cả nhóm | Nhiều chỗ chạm, cần test golden cho từng nút |
| V_16.21 | N: các màn còn lại, O2 (bỏ code thừa), O3 trừ O3.3 và O3.4; web: so hai vai trò, đặt tên trên server (W2, W3), chỉnh bản web hiện tại | Dùng lại khung và bảng của V_16.17 |
| V_16.22 | Chặn (O3.3, O3.4) | Sai là lọt request chưa duyệt, nên làm sau cùng |

Gộp phần chặn request (O3.3, O3.4) để riêng một bản sau cùng, vì lỗi ở đây có thể làm lọt request chưa duyệt.

## Test (đặt tên theo bản)

- `V1615TreeLanesTest`: số vạch dọc của một dòng bằng số nhánh cha; vạch không đè mũi tên ở nhiều giao diện và cỡ chữ; dòng
  API không có dải ngang; màu tự gán không dùng cam, vàng, đỏ; màu người dùng chọn được ưu tiên.
- `V1615TreeSpacingTest`: chiều cao theo loại dòng ở 3 mức Gọn / Vừa / Thoáng; cột vẫn thẳng hàng; đổi giao diện không mất.
- `V1615ChainTest`: chỉ gộp nhánh không có API riêng và có đúng một con; đường dẫn dữ liệu không đổi.
- `V1615MenuTest`: không dòng menu nào chứa đường dẫn nhánh; đủ 18 chức năng cũ; menu con chỉ một lớp; menu trong Burp không
  còn chữ tiếng Anh cũ.
- `V1615HeaderTest`: mọi nút của hai hàng cùng chiều cao; ở các độ rộng 1000 đến 1920 px không xuống dòng và tên nhánh đích
  không bị cắt (tên quá dài thì rút gọn và có chú thích đầy đủ).
- `V1615TopFrameTest`: mỗi nhánh trên cùng có viền trên và trái liền nhau, chạy tới dòng cuối của nhánh; màu không trùng cụm.
- `V1615DimTest`: chọn dòng thì đúng nhánh đó có màu, phần còn lại xám; đổi dòng thì đổi theo; Ghim giữ nguyên; request chờ
  duyệt không bao giờ xám; cây không dựng lại, không đổi vị trí cuộn.
- `V1615BranchPickerTest`: tìm không dấu; tên cuối không bị cắt ở mọi độ rộng; nhánh chưa có thì báo trước khi tạo; không chọn
  được nhánh đang ở; Hoàn tác trả về đúng chỗ.
- `V1613NoMarkerTest`: không đường gửi nào thêm header hay tham số của JCrawl (quét cả `X-JCrawl`, `jcrawl-check`).
- `V1617DialogTest`: mọi hộp thoại dùng khung chung đóng được bằng Esc, có nút chính, không vượt màn hình 1366 × 768.
- `V1615PushListIncludedTest`: đọc JSON cũ (thiếu `on`) vẫn bật; đẩy / xuất chỉ lấy mục chọn; số trên nút đúng.
- `V1613StateSafetyTest`: `state.json` cụt, rỗng, thiếu: không mở trống, không ghi đè, lấy được bản tốt gần nhất.
- `V1613CarryFileTest`: tạo con rồi thêm ở đường dẫn khác thì đủ cây, API, request, response; con không bị tính thành tài khoản web mới; trong
  file không có token server và mật khẩu Elastic; sai mật khẩu hoặc file cụt thì bản đang có không đổi.
- `V1613ReturnToParentTest`: đủ 5 dòng của bảng gộp ở P3; thêm cùng một file hai lần thì lần hai không đổi gì; trả về hai lần chỉ gửi phần
  mới; số API của cha không đổi; Hoàn tác về đúng như trước.
- `V1613StateSafetyTest`: `state.json` trên đĩa đã bị đổi thì dừng ghi và hỏi.
- `V1613ProjectSettingsTest`: vai trò, bộ lọc, luật chặn đi theo dự án; token server và mật khẩu Elastic không có trong file nào.
- `V1613MergeSafetyTest`, `V1613MergeTableTest`: chung API 1, 2, mỗi máy thêm số 3 khác nhau thì còn đủ cả hai; số cũ không đổi, không mất API nào, xung đột vào danh sách, hoàn tác về đúng như trước.
- `V1618ReviewExportTest`: cột mới mặc định tắt; file khách không có cột nội bộ; sửa ô không đổi dữ liệu gốc; lần sau nhớ chỉnh sửa;
  thấy token thì khóa nút xuất.
- `V1614HistoryMatchTest`: xếp hạng 5 mức với dữ liệu giả; ID kiểu số, UUID, chữ.
- `V1614ReplaceFromHistoryTest`: Engine với bridge giả: thay xong ô thành Done, bản cũ vào lịch sử, trả lại được,
  **bridge không gửi request nào**.
- `V1616SttTest`: thêm API mới không đổi số cũ; sửa tay giữ qua lần dựng sau; đánh lại có xem trước; khóa chặn sửa;
  dán danh sách ghép đúng.
- `V1618ExportSpecTest`: lưu / đọc JSON; mẫu mặc định ra file giống bản cũ (golden).
- `V1618ExportLabelsTest`: mọi khóa có đủ VI / EN; file English không còn chữ tiếng Việt ở phần JCrawl sinh ra.
- `V1618XlsxProtectionTest`: thứ tự thẻ OOXML, ô trả lời mở khóa, cột Mã khóa, `dataValidation` đúng.
- `V1618ClientQaTest`: file khách không có cột nội bộ; nhập lại câu trả lời được (cả "Mã" và "Key").
- `V1620MasterWorkbookTest`: luật tên sheet (31 ký tự, ký tự cấm, trùng, "History"); mục lục có liên kết tới đủ sheet.
- Xem trước giao diện: `UiPreview` cho cây (sáng, tối, 3 mức khoảng cách) và hai menu, `-Donly=exportdesigner`, `-Donly=historypick`, `-Donly=pushlist`.
- Thêm các bước thử trong Burp thật vào `BURP_CHECKLIST.md`: đọc history lớn, thay API, chuột phải trong history, cây 250
  API trở lên, đổi giao diện sáng / tối, cỡ chữ lớn.

## Rủi ro

- Vạch dọc đè mũi tên trong giao diện Burp (đã xảy ra ở V_12.8): đo mũi tên thật và thử trong Burp thật trước khi phát hành.
- Dòng cao thấp khác nhau làm cây lớn chậm: đo trước, có sẵn cách dự phòng (mục G3).
- Hai máy: quên trả về thì hai bản lệch nhau. Có nhắc (R2) và phần gộp; phải thử thật trên hai máy.
- Dữ liệu khách nằm trên laptop cá nhân: cần công ty đồng ý; file mang đi bắt buộc mật khẩu, trả xong nên xóa bản con (R3).
- Làm xám khiến bỏ sót việc ở nhánh khác: request chờ duyệt luôn giữ màu, thanh "Đang làm" có số đếm.
- Bỏ nhầm thứ người khác trong nhóm còn dùng: hỏi trước từng dòng ở mục O, mỗi nhóm xóa một commit riêng để lấy lại được.
- Người quen menu cũ phải tìm lại: giữ nguyên tên việc, ghi bảng "chỗ cũ, chỗ mới" vào CHANGELOG.
- History lớn làm chậm: luồng nền, giới hạn kết quả, nút dừng; cần đo trong Burp thật.
- Đổi cách chọn mục khi đẩy (F): người quen bôi dòng có thể bất ngờ; ghi rõ trên nút số mục sẽ đẩy.
- Chuyển 20 nút xuất: dễ lệch so với bản cũ; mỗi nút một test golden trước khi chuyển.
- Ảnh trong Excel khi khách sắp xếp: mặc định dùng sheet ảnh riêng.
- Mẫu chung vượt giới hạn ô Google Sheet: tách phần chỉnh ô thành bản ghi riêng.
- Dữ liệu khách: xem trước và file thử nằm trong thư mục dự án, không gửi đi đâu; test chỉ dùng dữ liệu giả.

## Câu hỏi cần chốt

1. Thứ tự 9 bản như trên (hai máy trước vì có thể mất dữ liệu, rồi giao diện, STT, Excel) được không?
2. File Hỏi đáp gửi khách: các cột mặc định ở mục B đã đủ chưa? Khách có cần thấy API (Method + Path), Hạn, Mức độ không?
3. Ảnh trong file khách: sheet ảnh riêng có liên kết, hay ảnh ngay trong dòng?
4. English: có muốn ô "Bản tiếng Anh" cho câu hỏi để tự gõ không?
5. STT: ~~chỉ số hay kèm mã nhánh~~ **đã chốt: số 1, 2, 3 theo thứ tự tìm thấy**. Xóa API có dồn số không? Khóa STT sau khi gửi khách?
6. Thay bằng API khác hẳn: Excel giữ path cũ (kèm ghi chú) hay đổi theo path mới?
7. Thay request: chỉ đổi kết quả của tài khoản đang lỗi, hay đổi luôn bản gốc dùng để gửi lại cho các vai trò?
8. "Áp dụng cho dự án": chỉ PIC / PIC phụ như mẫu cột bây giờ, hay ai cũng được?
9. Danh sách đẩy: đẩy xong có tự bỏ chọn và ghi "Đã đẩy lúc..." không?
10. Lấy history: chỉ Proxy HTTP history, hay thêm Site map / Organizer?
11. ~~Màu cây~~: **đã chốt phương án 1**, mỗi cụm chức năng một màu (23/12/2026).
12. Gộp chuỗi nhánh một con thành một dòng: bật sẵn hay tắt sẵn?
13. Khi làm xám: chỉ nhánh đang chọn có màu (như hình), hay cả cụm chức năng chứa nó? Bật sẵn hay tắt sẵn?
14. Nhóm còn ai dùng "Đồng đội (cũ)" hoặc "Phòng LAN" không? Không thì bỏ.
15. Duyệt các bảng ở mục O: dòng nào **không** đồng ý?
16. ~~OneDrive~~: **không dùng, hai máy tách biệt** (23/12/2026). Mang file qua lại bằng tay. Còn lại: có được mang request của
    khách ra ngoài không, hay chỉ gói nhẹ (R5)?
17. Token đăng nhập của vai trò: đi theo bản con sang laptop, hay nhập lại ở từng máy?
18. Mục Q và bảng Mở rộng ở P3 (R1 đến R7): chọn những dòng nào?

Câu 19 đến 22 nằm ở mục 11 của [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md), câu 23 đến 25 ở mục 9 của [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md),
câu 26 đến 30 ở mục 12 của [DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md).

## Đề xuất chưa được duyệt

Ý nảy ra khi hỗ trợ, **chưa tính vào bản nào**:

- Nút **"Làm lại từ đầu"**: như Clear All nhưng quên luôn các vị trí giữ chỗ (hiện chỉ quên được từng mục).
- ~~Xuất / nhập Cài đặt và Vai trò~~: đã đưa vào mục P3 và P4.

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

- Làm mờ phần không làm việc: Obsidian Focus Mode (https://community.obsidian.md/plugins/obsidian-focus-mode), Focus Lens
  (https://community.obsidian.md/plugins/focus-lens); người dùng phải luôn biết mình đang ở đâu
  (https://lightningdesignsystem.com/accessibility/guidelines/global-focus).
- Hộp chọn nơi chuyển tới: cho thấy cái gì được chuyển, từ đâu, tới đâu, nút ghi đúng việc
  (https://screensdesign.com/articles/mobile-folder-destination-picker-ux/); mở sẵn ở chỗ hiện tại
  (https://jira.magnolia-cms.com/browse/MGNLUI-3761); tạo thư mục mới ngay trong hộp
  (https://www.saasframe.io/examples/paper-move-file).
- Đường dẫn dài: không cắt phần cuối
  (https://claudeissues.com/issue/27240-feature-folder-picker-should-show-trailing-path-segments-instead-of-truncating-t);
  tìm theo cả tên và đường dẫn (https://invent.kde.org/utilities/kate/-/merge_requests/168).

- Hai máy: OneDrive giữ cả hai bản và thêm tên máy khi không gộp được
  (https://support.microsoft.com/onedrive/duplicate-files-in-onedrive); file chỉ có trên mạng thì không mở được khi mất mạng, "Luôn
  giữ trên thiết bị này" thì tải sẵn (https://support.microsoft.com/en-us/office/files-on-demand-0e6860d3-d9f3-4971-b321-7092438fb38e).
- File project Burp hỏng khi ở thư mục đồng bộ hoặc ổ mạng: https://forum.portswigger.net/thread/corrupted-project-files-3e5605dffc14,
  https://forum.portswigger.net/thread/unable-to-create-projects-on-a-network-drive-dd46d6b1 (diễn đàn cũ, bản Burp mới có thể khác).
- Đóng ứng dụng trước khi đổi máy, không để dịch vụ đám mây đồng bộ thẳng thư mục dữ liệu đang mở:
  https://forums.zotero.org/discussion/111804/question-mirroring-zotero-storage-folder-on-several-computers.

## Nhật ký bổ sung

- 18/12/2026: bản nháp đầu.
- 23/12/2026: thêm mục G đến K (cây, menu nhánh, thanh trên, menu trong Burp history, màu theo cụm), hình mẫu
  (`docs/mockups/v16_13/`, dữ liệu giả), xếp lại thành 4 bản, câu hỏi 11 và 12, mục "Đề xuất chưa được duyệt".
- 23/12/2026 (lần 2): chốt màu cây phương án 1, thêm viền đậm cho nhánh trên cùng (G2); thêm mục L (làm xám phần còn lại),
  M (hộp chuyển nhánh), N (toàn bộ giao diện), O (rà soát: sửa, bỏ, gộp, nâng cấp); xếp lại thành 5 bản; câu hỏi 13 đến 15.
- 23/12/2026 (lần 3): thêm A6 (duyệt rồi mới xuất), chốt STT theo thứ tự tìm thấy (D), mục P (làm trên hai máy), mục Q (đề xuất
  thêm), O1.8 (hai lỗi mất dữ liệu đã thử lại được); xếp lại thành 6 bản, hai máy lên đầu; câu hỏi 16 đến 18.
- 23/12/2026 (lần 4): hai máy tách biệt hoàn toàn, nên gói chuyển máy (P3) thành cách chính, gộp (P5) lên V_16.13, OneDrive thành
  phương án phụ (P6); thêm kết quả thử chép thư mục qua lại; sửa câu về "Làm chung" (có tùy chọn chia sẻ request đã che và cây để xem).
- 23/12/2026 (lần 5): theo ý người dùng, P3 thành **bản cha / bản con** (tạo con, trả về, tự gộp), thêm bảng gộp ba bên, bảng Mở rộng R1 đến
  R7, kết quả thử gộp; phát hiện kết quả vai trò chưa lưu giờ gửi và workspace chưa có mã cố định.
- 23/12/2026 (lần 6): thêm [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md) (thiết kế lại toàn bộ giao diện, trọng tâm là phần Excel) và danh mục sinh tự
  động; 16 hình mới; công cụ soi để so trước và sau; tách thêm V_16.19 và V_16.20; câu hỏi 19 đến 22.
- 23/12/2026 (lần 7): thêm [WEB_SERVER_PLAN.md](WEB_SERVER_PLAN.md): bảng Excel trên web (có bản chạy thử bấm được), ba tính năng web khác, sáu
  chỗ sai của phần Server kèm số đo, trang Server mới; chèn V_16.18 cho web nên V_16.18 đến V_16.20 cũ lùi một số; câu hỏi 23 đến 25.
- 23/12/2026 (lần 8): thêm [DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md): "Gửi lại lên server các API chưa lên" thành tính năng đầy đủ (đẩy bản đã lưu, không
  gửi lại tới site), trang Đối chiếu ba nơi có bản chạy thử, bốn chỗ báo nhầm đo được; xếp vào V_16.15; câu hỏi 26 đến 30.
- 23/12/2026 (lần 9): thêm [NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md): nhận diện API có phần thay đổi là chữ, bôi đen phần `{id}`, history của từng API, giữ và
  đẩy đúng bản 200; thuật toán kèm bộ kiểm (nay ở `src/`, `core/ApiMatch`); chèn V_16.14 nên V_16.14 đến V_16.21 cũ lùi một số;
  câu 27 đã chốt (không gửi lại tới site để đẩy); câu hỏi 31 đến 34.
