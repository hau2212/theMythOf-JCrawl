# Kế hoạch: bản web mở rộng và chỉnh phần Server

**Trạng thái: đã làm xong, trừ W5.** Phần Server (mục 5) đã xong trong V_16.17, bảng Excel trên web (W1) và sửa ảnh (W4) trong V_16.19; W2, W3 và S18 trong V_16.21. W5 chưa làm, chờ bạn cần. Đi cùng [V16_13_PLAN.md](V16_13_PLAN.md) và
[GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md). Mọi dữ liệu trong hình và bản chạy thử đều là dữ liệu giả.

Bản chạy thử bảng Excel trên web: mở `docs/mockups/giao_dien/web/excel.html` bằng trình duyệt, bấm kéo sửa được ngay.

## 1. Yêu cầu (23/12/2026)

- Mở file Excel sắp xuất ngay trên trình duyệt, nhìn như Excel thật, để xem đã ưng chưa.
- Sắp xếp, thao tác với cột và hàng ngay ở đó, ưng rồi mới xuất.
- Tính năng sẵn có của extension **không đổi**. Bản web chỉ thêm phần nâng cao.
- Không chỉ Excel: tính năng khác hợp lý thì đề xuất, không thì thôi.
- Chỉnh phần Server cho mượt và đúng nhất có thể.

## 2. Luật chung của bản web

1. Không mở bản web thì extension vẫn làm được mọi việc như bây giờ. Màn duyệt trước khi xuất (mục A6) vẫn có trong Burp.
2. Chỉ đưa lên web việc cần **màn hình rộng** hoặc **thao tác tự do**: bảng lớn, so hai bên, vẽ lên ảnh.
3. Không bao giờ đưa lên web: token server theo dõi, mật khẩu Elastic, giá trị header của vai trò. Cài đặt token, gửi request theo vai trò và
   luật chặn vẫn chỉ làm trong Burp.
4. Giữ nguyên các lớp bảo vệ của V_15.11: chỉ máy này mở được, đường dẫn có mã bí mật, không tải gì từ mạng.
5. Dùng chung màu và từ với extension (mục 3 của kế hoạch giao diện).

## 3. W1. Duyệt file Excel trên web

![Bảng Excel trên web](images/gd_web_excel.png)

### 3.1. Đường đi

1. Trong Burp, ở trang Xuất file hoặc màn duyệt, bấm **"Mở trên web"**. Trình duyệt mở đúng bản đang duyệt.
2. Sửa thoải mái. Mỗi thao tác tự lưu vào bản nháp, tắt trình duyệt mở lại vẫn còn.
3. Bấm **"Duyệt và xuất file"**. File nằm ở thư mục báo cáo của dự án, có nút "Mở file" và "Tải về".

### 3.2. Làm được gì

| Nhóm | Thao tác |
|---|---|
| Cột | Kéo đổi chỗ, kéo giãn, bấm đúp mép để vừa chữ, ẩn, hiện, chèn, đổi tên, cố định |
| Hàng | Kéo đổi chỗ, chèn, bỏ khỏi file, chọn nhiều hàng |
| Ô | Bấm đúp hoặc gõ thẳng để sửa, xuống dòng, in đậm, tô 4 màu trạng thái, về chữ gốc |
| Cả bảng | Xếp A đến Z, lọc theo giá trị, tìm, thu phóng, đổi tên sheet |
| Với Excel thật | Chép và dán nhiều ô qua lại |
| An tâm | Hoàn tác, Làm lại từng bước; ô đã sửa có góc cam; dữ liệu gốc của dự án không đổi |

- Lọc chỉ để xem. Hàng bị lọc **vẫn có trong file**; muốn bỏ thì chọn rồi bấm "Bỏ hàng". Khung bên phải nhắc điều này khi đang lọc.
- Cột chia 3 nhóm như A6. File gửi khách mà bật cột nội bộ thì phải xác nhận.
- Còn ô có email, token hoặc IP thì **chưa cho xuất file gửi khách**, có nút "Tới ô đầu tiên" và "Che hết".

![Chặn xuất khi còn email](images/gd_web_excel_chan.png)

![Kéo cột sang chỗ khác](images/gd_web_excel_keo.png)

**Không làm** (Excel làm tốt hơn): tự gõ công thức, gộp ô, vẽ biểu đồ, định dạng tùy ý. Công thức và biểu đồ có sẵn trong báo cáo vẫn hiện và
vẫn ra file, chỉ là không sửa ở đây. Ảnh trong ô thấy được, sửa ảnh ở W4.

### 3.3. Đã thử những gì

`node docs/mockups/giao_dien/web/thu.js` tự bấm như người dùng: 32 bước kiểm đều đúng (kéo, dán, hoàn tác, lọc, ẩn, chặn xuất...). Lần chạy đầu lộ một lỗi
thật: kéo cột xong bảng nhảy xuống cuối; đã sửa và có bước kiểm riêng.

| Với 3.000 hàng | Thời gian |
|---|---|
| Sắp xếp cả bảng | khoảng 20 ms |
| Tìm trong sheet | khoảng 20 ms |
| Hoàn tác | dưới 10 ms |
| Cuộn nhanh | 95% khung hình trong 19 ms (mắt thấy mượt) |

Mượt là nhờ chỉ vẽ các hàng đang thấy (189 ô thay vì hơn 20.000). Trang cũng chạy được dưới đúng luật bảo mật hiện có của WCrawl, 0 vi phạm.
**Chưa thử**: Firefox, Safari.

Bản nối với extension (V_16.19) có hai bài bấm thử chạy cùng test: `src/test/js/bang_excel.js` (108 bước) và `src/test/js/anh_gui_khach.js` (51 bước). Đo với 3.000 dòng, 6 tài khoản:
mở trang tới lúc thấy bảng 1 giây (tải về 1,3 MB trong máy), tìm và xếp dưới 20 ms, cuộn 95% khung hình trong 18 ms, hoàn tác một lần xếp cả bảng 0,2 giây.

### 3.4. Cách làm

- **Một bản nháp chung** `export/ExportDraft` (thuần Java): dữ liệu gốc từ `ExportSpec` (A1) cộng một danh sách thao tác: ẩn cột, chuyển cột, sửa ô, bỏ hàng...
  Hoàn tác là bỏ thao tác cuối. Màn duyệt trong Burp và trang web cùng sửa bản nháp này.
- File ghi ra từ chính bản nháp đó qua `Xlsx`. **Thấy gì ra đúng cái đó**, có test đọc ngược file để so.
- Mỗi lần lưu có số thứ tự. Mở cùng lúc ở Burp và web mà lệch nhau thì trang tự tải lại phần mới, không đè lên nhau.
- Chụp dữ liệu một lần rồi làm trên luồng `JCrawl-export-N`, Burp không đứng. Web lấy từng đoạn 500 hàng; dán nhiều thì chia nhỏ để không quá 64 KB mỗi lần.
- `Xlsx` cần thêm: cố định cột (hiện chỉ cố định dòng đầu), vừa tô màu vừa xuống dòng. Bảng web **chỉ có nút cho thứ file ghi được**.
- Chữ bắt đầu bằng `=`, `+`, `-`, `@` luôn ghi dạng chữ, không thành công thức.
- **Tự viết, không dùng thư viện bảng tính.** Handsontable tính phí khi dùng cho công việc; Luckysheet đã ngừng; Univer để phần nhập xuất Excel ở gói trả tiền.
  Bản chạy thử khoảng 47 KB, không cần gì thêm.

## 4. Tính năng web khác

Đã đối chiếu với extension để không làm trùng: hiện chỉ so được **header** của hai vai trò, chưa so được nội dung trả về; ảnh Hỏi đáp chỉ dán được, chưa cắt hay che được.

| Mã | Tính năng | Vì sao cần web | Đề xuất |
|---|---|---|---|
| W2 | So kết quả hai vai trò cạnh nhau | Hai cột nội dung dài, cần màn rộng | Nên làm |
| W3 | Đặt tên hàng loạt trên server | Bảng hơn 100 dòng, tên cũ và tên mới cạnh nhau, dán từ Excel | Nên làm |
| W4 | Sửa ảnh trước khi gửi khách | Cắt, khoanh, che phần nhạy cảm; hiện phải mở app khác | Nên làm |
| W5 | Màn hình phụ khi crawl: API vừa bắt, nhánh đang làm, tiến độ | Để ở màn hình thứ hai, chỉ xem | Nhỏ, làm nếu bạn cần |

**Không đề xuất**: kéo thả cây nhánh trên web, xuất PDF, đăng nhập từ máy khác. Trùng với Burp, ít lợi, hoặc mở thêm lỗ hổng.

### W2. So hai vai trò

![So hai vai trò](images/gd_web_so_vai_tro.png)

- Lấy từ kết quả **đã có**, không gửi request nào. Vai trò chưa chạy API đó thì ghi "Chưa gọi".
- JSON được sắp lại theo tên trường rồi mới so, để thứ tự khác nhau không bị tính là khác. File rất lớn thì chỉ so 2 MB đầu và nói rõ.
- "Đánh dấu lỗi", "Đưa vào Hỏi đáp" dùng đúng chức năng đang có của extension.

### W3. Đặt tên trên server

![Đặt tên trên server](images/gd_web_dat_ten.png)

- Bấm "Ghi" thì hộp hỏi hiện **trong Burp**, đồng ý rồi mới ghi (câu 23).
- Dùng chung cách ghi an toàn ở mục 5.3.

### W4. Sửa ảnh

![Sửa ảnh](images/gd_web_sua_anh.png)

- "Che" tô đặc hẳn vào ảnh mới, không phải lớp phủ gỡ ra được. Không dùng làm mờ, vì chữ mờ có thể đoán lại.
- Ảnh gốc giữ trong dự án. File gửi khách chỉ dùng bản đã sửa, và xóa thông tin ẩn trong ảnh (nơi chụp, máy chụp).

### Sửa ở bản web hiện tại (S18)

Đã soi 11 trang ở hai cỡ màn hình: không có chữ mờ, chữ cắt hay lỗi. Cần chỉnh:

- Bảng API: cột vai trò bị khuất bên phải, phải cuộn trong khung mới thấy.
- Chữ dưới 12 px: từ 6 tới 41 chỗ mỗi trang.
- Từ khác extension: "Ghi API", "Thiếu trên server", "Cho qua"; "gửi lên server qua Burp" trong khi đó là site đang test.
- Trang Server ghi "Chưa cấu hình" mà vẫn hiện các con số.

## 5. Phần Server

Đọc code và đo với dữ liệu giả ở V_16.12. Chưa thử với server thật.

### 5.1. Chỗ sai, sửa trước

| # | Vấn đề | Hậu quả | Cách sửa |
|---|---|---|---|
| V1 | `ServerTab.onServer` dò lại toàn bộ server cho **từng dòng Excel**, hai lần mỗi lần tải, ngay trên luồng giao diện, kể cả khi không mở trang | **Burp đứng**: 500 API và 300 dòng Excel 1,8 giây; 2.000 API và 500 dòng **8,1 giây** | Dò server một lần, nhớ kết quả: đo được **0,07 giây**, khớp đủ 500 / 500 dòng. Trang không mở thì không tính |
| V2 | `TrackingService.writeNow`: đọc lại dòng trên server bị lỗi thì **vẫn ghi** | Có thể đè lên tên người khác vừa sửa | Không đọc được thì không ghi, báo lý do |
| V3 | Lần sửa không nhớ thuộc round nào; ghi hàng loạt cũng lấy round đang chọn ở từng dòng | Đổi round giữa chừng thì phần còn lại, hoặc lần hoàn tác, đi sang round khác với mã cũ | Nhớ round theo lần ghi; khác round thì dừng và báo |
| V4 | Đổi round nhưng số Todo, Doing và giờ lấy vẫn của round cũ | Đọc nhầm tiến độ | Xóa cùng lúc với danh sách |
| V5 | "Gửi lại lên server các API chưa lên" **gửi lại request thật tới site** | Trái với luật "đẩy request cũ thì không gửi lại"; POST, DELETE có thể chạy hai lần | Đổi thành "Đẩy n API chưa có": đẩy bản đã lưu, như Danh sách đẩy. Thiết kế đầy đủ: [DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md) |
| V6 | "Thay đổi" chỉ so với lần lấy ngay trước | Bật tự lấy lại thì thay đổi của đồng đội biến mất trước khi kịp thấy; bỏ sót sửa ghi chú, đổi người làm | Cộng dồn từ lần bạn xem gần nhất, kèm ai sửa, lúc nào |

### 5.2. Trang Server mới (S10)

![Trang Server mới](images/gd_server.png)

- 4 tab: **Cần làm, Danh sách, Thay đổi, Lịch sử ghi**. Không mất chức năng nào:

| Tab cũ | Chỗ mới |
|---|---|
| Tổng quan | Dòng tình trạng và chip có số; bảng theo người, host, ngày mở bằng nút "Thống kê" |
| Danh sách server | Danh sách |
| Theo nhánh | Danh sách, chọn "Gom theo nhánh" |
| Đối chiếu | Danh sách, cột Tình trạng và chip lọc. Phần quyết định từng API và so với Burp history: trang [Đối chiếu](DOI_CHIEU_PLAN.md) riêng, dùng chung số |
| Cần xử lý | Cần làm |
| Thay đổi | Thay đổi, có thêm ghi chú và người làm |

- Sửa tên, ghi chú, người làm ngay ở khung bên phải, thấy luôn "Trên server đang là" gì.
- Tải lại không làm mất dòng đang chọn và chỗ đang cuộn. Gõ tìm không tải lại cả bảng từng chữ.
- Cùng một con số ở trang này, thanh trên, bản web và file xuất.

### 5.3. Đọc và ghi mượt hơn

| Việc | Hiện tại | Mới |
|---|---|---|
| Đọc round | Một trang lỗi là bỏ hết; không thấy tới đâu, không dừng được | Hiện "trang 3 / 5", có Dừng; lỗi mạng tự thử lại 3 lần, cách nhau lâu dần |
| Đang đọc mà muốn sửa | Phải đợi đọc xong | Sửa chen vào giữa hai trang |
| Ghi nhiều tên | Từng dòng, mỗi dòng tính lại cả trang; không dừng được | Tính lại **một lần** khi xong; có tiến độ, Dừng, làm tiếp phần còn lại |
| Hộp hỏi trước khi ghi | Chỉ thấy 12 dòng đầu | Xem đủ mọi dòng, bỏ tích được từng dòng |
| Người khác vừa sửa | Báo lỗi cuối đợt | Bỏ qua dòng đó, gom lại để bạn chọn giữ bên nào |
| Hoàn tác | Từng dòng, mất khi tắt Burp | Hoàn tác cả lần ghi, còn sau khi mở lại Burp; dòng nào đã bị người khác sửa tiếp thì không đụng tới |
| Sau khi đẩy | Mỗi lần đẩy là đọc lại cả round | Gom một lần sau cả đợt |

- Với 2.000 API và 500 dòng Excel, ghi 120 tên hiện làm Burp đứng tổng cộng ước khoảng 16 phút (120 lần tải lại, mỗi lần 8,1 giây). Sau V1 và tính lại một lần thì
  chỉ còn thời gian mạng.
- **Lịch sử ghi**: ai, lúc nào, round nào, dòng nào, từ gì thành gì. Lưu trong workspace, không có token.
- Chỉ tự thử lại việc **đọc**. Ghi bị lỗi mạng thì đọc lại dòng đó xem đã vào chưa rồi mới hỏi, không ghi mù lần hai.
- Lệch hiện chỉ so mã trả về. Thêm: tên khác nhánh JCrawl, người làm trống.

### 5.4. Giữ nguyên

- Chỉ đọc, và sửa tên, ghi chú, người làm. **Không bao giờ** xóa hay thay cả dòng trên server. Luôn hỏi trước khi ghi.
- Token chỉ ở bộ nhớ máy bạn, không vào file, nhật ký, bản web. Không đi qua Burp.
- Không thêm gì vào request gửi tới site.

## 6. Thứ tự làm

Thêm một bản so với kế hoạch cũ, để bảng Excel trên web có bản riêng và không làm chậm phần lõi xuất file.

| Bản | Phần của kế hoạch này | Cần có trước |
|---|---|---|
| V_16.13 | V1 đến V6 | Không |
| V_16.14 | Web xem và đánh dấu mẫu đường dẫn, xem [NHAN_DIEN_API_PLAN.md](NHAN_DIEN_API_PLAN.md) | Không |
| V_16.16 | Trang Đối chiếu, xem [DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md) | Bộ đọc Burp history của V_16.14 |
| V_16.17 | Trang Server mới (5.2), đọc và ghi (5.3), Lịch sử ghi | Bảng dùng chung |
| V_16.18 | Bản nháp chung `ExportDraft`, màn duyệt trong Burp (A6) | |
| V_16.19 | **W1 bảng Excel trên web**, W4 sửa ảnh | `ExportDraft` |
| V_16.21 | W2, W3, chỉnh bản web hiện tại (S18), W5 nếu cần | Trang Server mới |

## 7. Test

- `V1613ServerCoverageTest`: đếm dòng Excel đã có trên server ra cùng kết quả như cũ; 2.000 x 500 dưới 0,5 giây; trang ẩn thì không tính.
- `V1613ServerWriteTest`: không đọc được thì không ghi; đổi round giữa đợt thì dừng; hoàn tác khác round bị từ chối; không có lệnh nào ngoài đọc và sửa 3 trường.
- `V1613ServerPushMissingTest`: "Đẩy API chưa có" không gửi request nào tới site.
- `V1613ServerChangesTest`: hai lần tự lấy lại vẫn còn thay đổi chưa xem; thấy cả ghi chú và người làm.
- `V1617ServerBatchTest`: dừng, làm tiếp, một dòng lỗi giữa chừng, hoàn tác cả lần, còn sau khi mở lại.
- `V1617ServerRetryTest`: đọc thử lại 3 lần; ghi không bao giờ tự thử lại.
- `V1618ExportDraftTest`: từng thao tác và hoàn tác; hai bên cùng sửa thì không đè.
- `V1619WebSheetGoldenTest`: đọc ngược file, so từng ô với bảng trên web; chữ bắt đầu bằng `=` vẫn là chữ; chưa sửa gì thì giống file cũ.
- `V1619WebSafetyTest`: token, mật khẩu, header vai trò không có trong bất kỳ trả lời nào của web; chỉ tải được file vừa xuất.
- `V1619ImageRedactTest`: điểm ảnh ở vùng che là màu đặc, không còn dữ liệu cũ, không còn thông tin ẩn.
- `V1621RoleDiffTest`: thứ tự trường khác nhau không tính là khác; không gửi request.
- `V1619WebBrowserTest`: bấm thử trang thật trong trình duyệt với extension có dữ liệu giả (bỏ qua khi máy không có trình duyệt).
- `V1619PictureDeskTest`, `V1619CarryPicturesTest`: ảnh đã sửa dùng cho mọi file gửi khách, và theo cùng khi chép sang máy khác.

## 8. Rủi ro

- Bảng tự viết sẽ không đủ mọi thứ của Excel. Mục 3.2 là giới hạn cố ý; cần hơn thì xuất rồi sửa bằng Excel.
- Chữ trong trình duyệt và trong Excel rộng hẹp khác nhau chút ít, nên chỗ xuống dòng có thể lệch.
- Kết quả đo server là với dữ liệu giả trong máy, chưa tính tốc độ mạng và server thật.
- Đọc rồi mới ghi vẫn có khe hở rất ngắn nếu người khác sửa đúng lúc đó. Ghi xong đọc lại dòng trả về để phát hiện, không chặn được tuyệt đối vì server không hỗ trợ khóa (chưa xác nhận với người
  quản lý server).
- V5 đổi hành vi của một nút đang có. Có giữ lệnh gửi lại thật hay không: câu 27 của [DOI_CHIEU_PLAN.md](DOI_CHIEU_PLAN.md).

## 9. Câu hỏi cần chốt

Nối tiếp câu 1 đến 22.

23. Ghi tên lên server từ web: hộp hỏi hiện trong Burp (an toàn hơn, đề xuất), hay xác nhận ngay trên web (nhanh hơn)?
24. W2, W3, W4: làm cả ba chứ? W5 có cần không?
25. Bảng Excel trên web còn thiếu thao tác nào bạn hay dùng? Thử bản chạy thử rồi nói.

## 10. Nguồn

- Thư viện bảng tính: https://www.npmjs.com/package/handsontable, https://www.issoh.co.jp/tech/details/19194/,
  https://www.opensourcealternatives.to/item/univer, https://segmentfault.com/a/1190000048309250
- Chữ thành công thức khi mở bằng Excel: https://owasp.org/www-community/attacks/CSV_Injection
- Bảng sửa được bằng bàn phím: https://www.w3.org/WAI/ARIA/apg/patterns/grid/
