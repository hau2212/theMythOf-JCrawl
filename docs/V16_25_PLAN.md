# V_16.25: gửi câu hỏi cho khách bằng một file dùng mãi, ảnh to nét, ô trả lời rõ ràng

**Trạng thái: mới là kế hoạch, chưa viết dòng code nào.** Viết ngày 27/12/2026, chờ bạn xem và chọn ở mục 13.

| Xem gì | Ở đâu |
|---|---|
| Ba file Excel mẫu, mở thử được ngay | [`mau1_hai_ben.xlsx`](mockups/gui_khach/mau1_hai_ben.xlsx), [`mau2_the_doc.xlsx`](mockups/gui_khach/mau2_the_doc.xlsx), [`mau3_bang_ngang.xlsx`](mockups/gui_khach/mau3_bang_ngang.xlsx) |
| Bản vẽ trang Khách hàng, bấm thử được | `docs/mockups/gui_khach/ve/` (mở file `.dc.html` bằng trình duyệt) |
| Ảnh chụp | `docs/mockups/gui_khach/anh/` |

Mọi tên, số và màn hình trong file mẫu, bản vẽ là dữ liệu giả.

## 1. Yêu cầu (27/12/2026)

| # | Bạn nói | Làm ở mục |
|---|---|---|
| 1 | Chưa hiểu cách xài, "mỗi vòng" là sao | 2 |
| 2 | Có tính năng dùng chung một file, ghi đè vào nữa | 4 |
| 3 | Trong file sắp xếp sao, không chỉ hàng ngang (không bắt buộc) | 5 |
| 4 | Ảnh gửi vào phải nét, đủ to, khách đọc được mà không cần kéo giãn | 6 |
| 5 | Phần trả lời của khách phải nhận diện được, để khách biết mà ghi vào đó thôi | 7 |
| 6 | Khách làm qua online sharing, hoặc chỉ đơn giản là gửi file | 8 |
| 7 | Hai ảnh chụp: danh sách bên trái hiện `Item[round=null, number=3]`, `Ask[item=QaItem[id=qa-…` | 3 |

## 2. "Vòng" là gì, và vì sao bỏ chữ đó đi

**Vòng = một lần gửi câu hỏi rồi đợi khách trả lời.** Ví dụ:

- Vòng 1: bạn gửi file có 10 câu. Khách trả lời 7 câu.
- Vòng 2: bạn gửi **file khác** có 3 câu còn lại và 5 câu mới.
- Vòng 3: lại thêm một file nữa.

Sau ba vòng khách có 3 file và 3 đường dẫn. Khách dễ ghi nhầm vào file cũ, còn bạn phải nhớ mình đang ở vòng mấy.

**Cách mới: chỉ có một file, dùng từ đầu tới cuối dự án.** Bạn chỉ cần nhớ ba việc:

1. Viết câu hỏi, kèm ảnh, ở trang **Hỏi đáp**.
2. Sang trang **Khách hàng**, bấm **Cập nhật file**. Câu mới được thêm vào đúng file đang dùng.
3. Khách ghi vào ô vàng. JCrawl thấy thì báo, bạn đọc rồi bấm **Nhận**.

Chữ "vòng" biến mất khỏi màn hình. Mỗi câu hỏi tự có tình trạng của nó: **Chưa vào file, Đang hỏi khách, Có trả lời mới, Đã xong**. Ảnh: `anh/GKVong.png`.

## 3. Lỗi phải sửa trước: danh sách hiện chữ thô

Trong hai ảnh bạn gửi, danh sách bên trái hiện `Item[round=null, number=3]` thay vì tên vòng và câu hỏi. Đây là **lỗi của JCrawl**, không phải do bạn bấm sai. Trang gần như không dùng được vì vậy.

- **Nguyên nhân:** cùng loại với lỗi cây đã sửa ở V_16.23. Burp áp giao diện của nó lên cửa sổ và thay luôn phần vẽ từng dòng. Cây và bảng đã được bảo vệ, còn **danh sách thì chưa**.
- **Ảnh hưởng:** 13 danh sách, gồm Khách hàng, Hỏi đáp, Xuất file, hộp chọn cột, chọn nhánh, hàng chờ, nhãn, luật đường dẫn, Cài đặt. 11 chỗ tự vẽ dòng cho ô chọn (kéo xuống) cũng cần soi.
- **Cách sửa:** một lớp danh sách dùng chung (`ThemedList`), không cho giao diện lạ đổi cách vẽ dòng, giống `ThemedTree`. Mọi màn dùng lớp này. Có test bắt buộc: thêm danh sách kiểu cũ vào code là build đỏ.
- **Kiểm:** mở rộng `V1623ForeignThemeTest`, giả lập Burp áp giao diện lên từng màn, rồi đọc chữ của từng dòng.

Tôi đề nghị **sửa lỗi này trước tiên**, không đợi các phần dưới.

## 4. Một file chung, ghi đè vào chính nó

### Bạn thấy gì

Trang Khách hàng có một dòng trên cùng: tên file, bạn cập nhật lúc nào, khách ghi lúc nào. Bên dưới là bảng mọi câu hỏi. Nút **Cập nhật file, thêm 2 câu...** mở một hộp nói trước sẽ làm gì:

- Thêm câu 7, câu 8, đứng đầu file, có chữ **MỚI**.
- Giữ câu 1, câu 2 đang hỏi, kể cả chữ khách đang ghi dở.
- Câu 3, câu 4 khách vừa trả lời: đọc về JCrawl trước, trong file vẫn còn.
- Câu 5, câu 6 đã xong: nằm ở sheet **Đã xong**.

Ảnh: `anh/GKTrang.png`, `anh/GKTrang_cap_nhat.png`.

### Bên trong, theo đúng thứ tự này

1. **Đọc file khách trước.** Chữ và ảnh khách đã ghi được cất vào JCrawl.
2. **Lưu một bản của file hiện tại** vào `bao-cao/khach-hang/chung/ban-luu/` (giữ 20 bản gần nhất, và mọi bản có câu trả lời chưa nhận).
3. **Dựng file mới.** Chữ khách ghi, kể cả chưa nhận, được đặt lại đúng ô, đúng từng chữ. Ghép theo **mã câu hỏi ẩn**, không theo số dòng.
4. **So lại lần nữa:** nếu trong lúc dựng file khách vừa lưu thêm thì quay lại bước 1.
5. **Ghi vào chính file đó**, không xóa rồi tạo lại, để đường dẫn chia sẻ còn dùng được.
6. **Mở ra đọc lại** xem đủ câu, đủ chữ của khách, đủ ảnh. Thiếu bất cứ thứ gì thì trả lại bản vừa lưu và báo rõ.

Luật cao nhất: **không bao giờ làm mất chữ khách đã ghi.** Không chắc thì dừng lại hỏi, không ghi.

### Các trường hợp dễ hỏng

| Chuyện xảy ra | JCrawl làm gì |
|---|---|
| Khách đang mở file (file vừa đổi trong 5 phút, hoặc có file khóa của Excel) | Hỏi: **Đợi rồi tự ghi** hoặc vẫn ghi ngay. Ảnh: `anh/GKTrang_khach_dang_mo.png` |
| OneDrive tạo bản thứ hai vì hai bên cùng ghi (tên file kèm tên máy) | Tự thấy, ghép theo từng câu. Hai bản khác nhau ở cùng một câu thì đưa cả hai cho bạn chọn |
| Bạn sửa chữ một câu đã gửi | File có chữ **ĐÃ SỬA** ở câu đó. Câu trả lời cũ của khách vẫn giữ |
| Khách hỏi lại thay vì trả lời | Câu có tình trạng **Khách hỏi lại**. Bạn bấm **Trả lời khách...**; lần cập nhật sau, trong khối đó có đoạn hỏi qua lại ở trên và một ô vàng trống mới |
| Bạn muốn rút một câu | Câu rời khỏi file. Nếu khách đã ghi thì chữ đó vẫn lưu trong JCrawl |
| Khách xóa câu trả lời cũ, đổi ý | Báo **Khách vừa đổi câu trả lời**, hiện cả cũ và mới, bạn chọn |
| Khách đổi tên file, chèn dòng, sắp xếp lại | Vẫn nhận ra nhờ dấu ẩn trong file và mã câu hỏi |
| Hai người trong nhóm cùng bấm Cập nhật | File có số lần cập nhật. Máy đến sau thấy số đã tăng thì đọc lại rồi mới ghi |
| File bị xóa hoặc dời chỗ | Báo ngay, cho chọn lại file hoặc tạo lại từ bản lưu |
| Ghi nhầm, muốn quay lại | Nút đồng hồ: danh sách các lần cập nhật, **Quay về bản này**. Chữ khách ghi sau lần đó vẫn giữ |

### Các vòng đã gửi trước đây

Không mất gì. Lần đầu bấm Cập nhật, JCrawl hỏi có gom câu chưa trả lời của các vòng cũ vào file chung không. File cũ giữ nguyên, khách lỡ trả lời vào file cũ vẫn nhận được. Ai muốn mỗi lần một file riêng thì vẫn chọn được trong **Cách gửi khách...**

## 5. Sắp xếp trong file: ba cách

| | Mẫu 1. Hai bên (đề xuất) | Mẫu 2. Từng khối | Mẫu 3. Bảng ngang |
|---|---|---|---|
| Hình dung | Câu hỏi và ảnh bên trái, ô vàng chạy dọc bên phải | Câu hỏi, ô vàng ngay dưới, rồi ảnh thật to | Mỗi câu một dòng, như hiện nay |
| Câu có 8 ảnh | Ảnh xếp dọc, **ô vàng luôn đứng cạnh** | Ảnh xếp dọc, phải cuộn lên lại để trả lời | Chỉ ảnh đầu trong dòng, 7 ảnh kia ở sheet Ảnh |
| Ảnh rộng | 860 điểm | 1.200 điểm | 600 điểm |
| Lọc, sắp xếp | Không, có sheet Mục lục | Không, có sheet Mục lục | Có |
| Hợp khi | Có ảnh, khách đọc rồi trả lời ngay | Ảnh nhiều chi tiết nhỏ | Nhiều câu ngắn, ít ảnh |
| Ảnh chụp | `anh/mau1.png`, `anh/mau1_8_anh.png` | `anh/mau2.png` | `anh/mau3.png` |

Cả ba file có cùng các sheet: **Hỏi đáp** (mở lên là thấy), **Mục lục** (bấm số câu để tới, có Đã / Chưa trả lời), **Đã xong**, **Ảnh đầy đủ**. Chọn một lần, dự án nhớ. Đổi mẫu lúc nào cũng được, câu trả lời của khách đi theo.

Cách "mỗi câu một sheet" đã cân nhắc và bỏ: 30 câu là 30 tab, khách khó thấy còn câu nào.

## 6. Ảnh to và nét

### Vì sao bây giờ mờ và nhỏ

Đo trên file do V_16.23 tạo ra, bằng ảnh màn hình 1920 x 1080:

| | Bây giờ | Mới |
|---|---|---|
| Chất lượng | Bị nén lại thành JPEG 1600 x 900 | **Giữ nguyên file ảnh gốc** |
| Chỗ để ảnh | Đặt sẵn là ở sheet Ảnh riêng (rộng tối đa 960 điểm), khách phải nhảy qua lại giữa ảnh và ô trả lời | Ngay cạnh ô trả lời |
| Rộng, khi chọn để ảnh trong dòng | 480 điểm, chữ còn **25%** cỡ thật | 860 điểm, chữ còn 45%. Cắt lấy phần chính thì còn **86%** |
| Nhiều ảnh trong một câu | Trong dòng thì mỗi ảnh một cột: 8 ảnh kéo ngang khoảng 4.400 điểm, cột trả lời bị đẩy ra ngoài màn hình | Xếp dọc, không kéo ngang |
| Ảnh cao (chụp điện thoại) | Cần dòng cao 728, mà [Excel chỉ cho tối đa 409](https://support.microsoft.com/en-us/excel/excel-specifications-and-limits), nên tính ra ảnh đè lên câu sau | Ảnh trải trên nhiều dòng thấp, không đè |

Ảnh so sánh: `anh/net_truoc_sau.png`. File hiện nay: `anh/nay_1.png`, `anh/nay_2.png`.

### Cách làm

- **Ảnh gốc, không nén lại.** Ảnh rộng hơn 2.560 điểm mới thu nhỏ, bằng cách thu giữ nét, lưu PNG.
- **Cỡ ảnh:** Vừa (640), **Lớn (860, đặt sẵn)**, Rất lớn (1.200). Cỡ Lớn vừa màn laptop 1366, khách không phải kéo ngang.
- **Báo trước chữ nhỏ.** Ảnh vào file mà còn dưới 60% cỡ thật thì hộp cập nhật nói rõ câu nào, ảnh nào, kèm nút **Cắt lấy phần chính**. JCrawl đề nghị sẵn vùng cắt, bạn sửa được. Không tự cắt khi bạn chưa đồng ý.
- **Ảnh đã cắt** có dòng **Xem ảnh đầy đủ**, bấm là tới ảnh nguyên cỡ.
- **Mỗi ảnh có dòng chú thích** "Câu 7, ảnh 6 trong 8: giỏ trống", nên cuộn tới đâu cũng biết đang ở câu nào.
- **Dung lượng:** cùng một ảnh dùng hai chỗ chỉ lưu một lần. Câu đã xong không mang ảnh theo nữa. File quá 15 MB thì báo trước, vì nhiều hộp mail không nhận.

## 7. Khách nhìn là biết ghi vào đâu

| Dấu hiệu | Chi tiết |
|---|---|
| Một màu riêng | **Ô vàng viền cam** chỉ dùng cho chỗ trả lời, không dùng cho thứ gì khác |
| Chữ ngay trên ô | "TRẢ LỜI CÂU 1 VÀO Ô VÀNG" |
| Tự đổi màu | Ghi xong ô chuyển **xanh lá**, chữ đổi thành "CÂU 1 ĐÃ TRẢ LỜI". Ảnh: `anh/mau1_da_tra_loi.png` |
| Đếm sẵn | Dòng trên cùng luôn hiện "Còn 3 câu chưa trả lời" |
| Nhắc khi bấm vào ô | "Ghi câu trả lời vào ô này. Xuống dòng: Alt+Enter." |
| Chỗ khác không gõ được | Khóa nhẹ, không mật khẩu. Khách vẫn dán được ảnh, vẫn kéo cột, dòng |

**JCrawl nhận ra câu trả lời bằng gì:** mỗi ô vàng có một dấu ẩn riêng gắn với mã câu hỏi, không dựa vào vị trí cột hay màu. Đã thử: ghi câu trả lời vào Mẫu 1, mở và lưu lại bằng LibreOffice (chưa phải Excel thật), mã câu, chữ khách ghi và 5 ảnh vẫn còn đủ. Cũng thấy rằng nếu chỉ đọc theo cột thì dòng chữ hướng dẫn bị hiểu nhầm là câu trả lời, nên dấu ẩn là bắt buộc.

Khách ghi ra ngoài ô vàng (sau khi tự mở khóa) thì chữ đó không bị bỏ: JCrawl hiện "Khách ghi ở chỗ khác" và đoán câu gần nhất để bạn xác nhận. Ảnh khách dán vào được gắn với câu đang ở ngang nó.

## 8. Khách làm online hay chỉ nhận file, đều được

Cùng một file, hai đường. Màn lần đầu hỏi đúng một câu "Khách trả lời bằng cách nào?". Ảnh: `anh/GKLanDau.png`.

| | Làm chung qua đường dẫn | Gửi file |
|---|---|---|
| Bạn làm | Chọn thư mục OneDrive của công ty. Chuột phải file, Chia sẻ, gửi đường dẫn cho khách **một lần** | Bấm Cập nhật file, kéo file vào mail hay chat |
| Khách làm | Mở đường dẫn, ghi vào ô vàng | Mở file, ghi vào ô vàng, gửi lại |
| Có trả lời thì | JCrawl tự đọc mỗi phút khi Burp đang mở | Kéo file khách gửi, thả vào trang Khách hàng |
| Khách trả lời bản cũ | Không có bản cũ | Vẫn được: ghép theo từng câu, câu nào đã nhận rồi thì bỏ qua |

Đổi qua lại lúc nào cũng được, ví dụ khách online hôm sau lại gửi file. JCrawl không đăng nhập OneDrive, không gửi mail thay bạn, chỉ đọc ghi file trên máy bạn.

**Hai điều cần nhớ khi chia sẻ:** nên chọn "chỉ người được chọn" thay vì ai có đường dẫn cũng mở được; và OneDrive giữ các bản cũ của file, nên câu đã rút vẫn có thể xem lại được ở đó. Màn hướng dẫn sẽ nói rõ hai điều này. Trước khi ghi, JCrawl vẫn soi token, cookie trong chữ như đang làm. Ảnh thì không soi được, nên hộp cập nhật có nút xem từng ảnh để che.

## 9. Trang Khách hàng mới

- **Một dòng file** thay cho danh sách vòng.
- **Năm nút lọc** theo đúng thứ tự câu hỏi đi qua: Tất cả, Chưa vào file, Đang hỏi khách, Có trả lời mới, Đã xong.
- **Một bảng câu hỏi**, câu cần bạn xem đứng trên. Bấm một dòng thì bên phải hiện đủ câu hỏi, câu trả lời, ảnh, và nút hợp với tình trạng đó.
- **Một nút chính** ở góc phải, đổi theo việc cần làm: có trả lời thì **Nhận 1 câu trả lời**, có câu mới thì **Cập nhật file**.
- **Chưa có câu nào** thì trang chỉ cách bắt đầu, không để trống.

Không bỏ chức năng nào đang có: Hoàn tác, Hỏi lại, câu lạc phải chọn câu, mở thư mục, xem lịch sử, Duyệt từng ô trước khi xuất. Khi làm sẽ có bảng "nút cũ, chỗ mới" như V_16.23.

## 10. Thứ tự làm

| Bước | Việc | Xong bước này bạn có |
|---|---|---|
| 1 | Sửa danh sách hiện chữ thô, mọi màn | Trang hiện tại dùng được, có bản chạy thử ngay |
| 2 | Phần ghi Excel: ô gộp, tự đổi màu, lời nhắc trong ô, ảnh trải nhiều dòng, ảnh gốc, dấu ẩn cho ô trả lời | File gửi theo cách cũ cũng có ảnh nét |
| 3 | Mẫu 1, 2, 3, Mục lục, Đã xong, Ảnh đầy đủ, và phần đọc lại | Chọn được cách sắp xếp |
| 4 | Một file chung: đọc, lưu, ghép, ghi, đọc lại, quay về bản cũ | Cập nhật vào một file |
| 5 | Trang Khách hàng mới, màn lần đầu, gom các vòng cũ | Đủ như bản vẽ |
| 6 | Giấy tờ, checklist, ảnh sáng và tối, build đầy đủ | Bản chạy thử V_16.25 |

Bước 1 không phụ thuộc gì, có thể làm trước cả V_16.24.

## 11. Kiểm thử

| Thử gì | Cách |
|---|---|
| Danh sách | Áp giao diện lạ lên mọi màn, đọc từng dòng: không dòng nào hiện chữ thô |
| Không mất chữ khách | Hàng nghìn lượt ngẫu nhiên: khách ghi, xóa, sửa, dán ảnh xen giữa các lần cập nhật. Sau mỗi lượt so từng chữ |
| Ghi giữa chừng bị ngắt | Ngắt ở từng bước: hết dung lượng, file bị khóa, tắt Burp. Mở lại phải còn file dùng được |
| Hai bên cùng ghi | Bản trùng của OneDrive, hai máy trong nhóm, file mail cũ về trễ, theo mọi thứ tự |
| Ảnh | 0, 1, 8, 40 ảnh một câu. Ảnh ngang, dọc, rất dài, trong suốt, hỏng. So từng điểm ảnh với bản gốc, không ảnh nào đè ảnh nào |
| Đổi mẫu | 1 sang 2 sang 3 rồi về 1: câu trả lời và ảnh khách dán còn nguyên |
| Vòng cũ | File tạo từ V_11.6 đến V_16.23 vẫn đọc được, gom được |
| Nặng | 300 câu, 1.000 ảnh: bấm nút là màn hình vẫn trả lời, có thanh tiến độ, dừng được |
| File xuất khác | Giống từng byte với bản trước ở mọi file không gửi khách |

**Chỉ thử tay mới biết được, sẽ ghi vào `BURP_CHECKLIST.md`:**

1. Burp thật: danh sách đúng sau khi đổi giao diện.
2. Excel thật và Excel trên web: ô vàng dài bấm vào gõ có bị nhảy lên đầu không, đổi màu xanh, dán ảnh, khóa nhẹ. Có người báo Excel trên web từng [hiện ô đã mở khóa như đang bị khóa](https://techcommunity.microsoft.com/discussions/excelgeneral/protected-sheets-with-unlocked-cells-shows-all-cells-as-protected-in-excel-onlin/4012476). Nếu gặp thì chuyển sang không khóa, chỉ dựa vào màu.
3. OneDrive thật: ghi đè xong đường dẫn cũ còn mở được. Theo [người dùng báo lại](https://learn.microsoft.com/en-us/answers/questions/5407650/replace-a-file-without-breaking-the-sharepoint-lin) thì ghi đè tại chỗ giữ được đường dẫn, còn xóa rồi tạo lại thì mất. Tôi chưa tự thử được.
4. OneDrive thật: khách đang mở trên web mà JCrawl ghi thì ra sao.

Mục 3 và 4 quyết định cách làm bước 4, nên tôi sẽ đưa bạn một file thử nhỏ để kiểm **trước** khi viết bước đó.

## 12. Không làm trong bản này

- Không tự gửi mail, không tự tạo đường dẫn chia sẻ.
- Không dùng Google Sheet cho khách (bạn đã chọn chỉ Microsoft).
- Không làm trang web riêng cho khách trả lời.

## 13. Cần bạn chọn

| # | Câu hỏi | Đề xuất |
|---|---|---|
| 1 | Sắp xếp trong file: Mẫu 1, 2 hay 3? | **Mẫu 1**, hai mẫu kia vẫn chọn được |
| 2 | Một file dùng mãi có phải là cách đặt sẵn không? | **Có**, cách mỗi lần một file để làm lựa chọn phụ |
| 3 | Khách của bạn thường làm online hay nhận file? | Làm cả hai, câu trả lời chỉ để biết thử kỹ bên nào trước |
| 4 | Sửa lỗi danh sách (bước 1) trước, không đợi phần còn lại? | **Có** |
