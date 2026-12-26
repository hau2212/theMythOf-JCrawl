# V_16.21: chức năng cũ nay ở đâu

Mỗi màn được dựng lại trong V_16.21 có một bảng. Cột trái là nút, menu hoặc phím của bản V_16.20, cột phải là chỗ của nó bây giờ.
Không chức năng nào bị bỏ mà không ghi lý do.

## Thu thập, Theo thời gian (`TimePage` thay `HistoryTab`)

| Trước | Bây giờ |
|---|---|
| Thẻ số liệu và bản đồ nhiệt | Mỗi lần gọi là một dòng, kết quả từng vai trò ở chú giải của ô |
| Kiểu xem ma trận | Phân quyền, Ma trận |
| Kiểu xem chữ | Thao tác, Chép báo cáo dạng chữ |
| Độ phủ | Dự án, Tổng quan |
| Cây ở bên trái | Thu thập, Theo nhánh |
| Nút Tải lại | Bỏ: bảng tự cập nhật khi có lần gọi mới |

## Hộp việc, Lỗi (`BugsPage` thay `BugsTab`)

| Trước | Bây giờ |
|---|---|
| Thẻ đếm theo mức | Chip mức độ có số, bấm để lọc |
| Ô chọn Loại, Mức, Trạng thái | Menu "Loại", chip mức, menu "Tình trạng" |
| Nút Sửa, Xóa, Mở API | Khung dưới, phím F2, Delete, Enter, và chuột phải |
| Xuất Excel, xuất JSON | Nút "Xuất" |
| Dòng hướng dẫn | Màn trống có câu hướng dẫn và nút "Đánh dấu lỗi..." |
| Hỏi lại trước khi xóa | Xóa ngay, có nút Hoàn tác |

## Hộp việc, Cần xử lý (`PlacesPage` thay `AuditTab`)

| Trước | Bây giờ |
|---|---|
| Tab "Chờ xác nhận" | "Xếp chỗ", có gợi ý nhánh cho từng API |
| Tab "Lần bắt trùng" | "Bắt trùng", gom theo API |
| Tab "Giữ chỗ" | "Giữ chỗ" |
| Tab "Lịch sử chỗ" | "Lịch sử chỗ" |
| Giữ chỗ hiện tại, Giữ thêm | Enter hoặc nút xanh ("Đúng chỗ", "Giữ thêm lần này") |
| Về nơi vừa gặp | Khung chi tiết, và F2 |
| Path khác | "Chuyển nhánh..." (F2) |
| Không giữ | "Ẩn", hoàn tác được |
| Đặt làm gốc, Về cạnh bản gốc | "Đặt làm bản gốc" ở thanh dưới, "Đưa về cạnh bản gốc" ở khung chi tiết |
| Chỉ giữ bản gốc | "Chỉ giữ bản gốc" ở thanh dưới |
| Các lần bắt (hộp thoại) | Bảng "Bắt trùng" gom sẵn mọi lần bắt; chuột phải, "Xem chuỗi các lần bắt..." mở hộp cũ |
| Chép STT và path | Chuột phải, "Chép STT và đường dẫn" |
| Nhãn "Tự tải lại", Quản lý nhãn | Chuột phải, khung chi tiết; "Thao tác, Nhãn và API tải lại..." |
| Sửa, Thêm, Quên, Cho phép bắt lại (giữ chỗ) | "Đổi nhánh giữ..." (F2), "Thêm chỗ giữ...", "Quên chỗ" (Delete), "Cho bắt lại" |
| Lọc: đang có, chờ, đã xóa | Chip có số |
| Hoàn tác dòng nhật ký, Xóa nhật ký | "Hoàn tác dòng này"; "Thao tác, Xóa lịch sử chỗ..." |
| Bong bóng "các bản" khi bấm nhãn trùng (`DupPopup`) | Bỏ: không nơi nào còn gọi, nhãn trùng mở hộp "Các lần bắt" từ V_12 |

## Thu thập, Bảng API (`ApiTab`, `ApiPane`)

| Trước | Bây giờ |
|---|---|
| Chín nút menu phía trên bảng (Gửi, Chặn, Repeater, Nhánh, Công cụ, ...) | Một nút "Thao tác". Chưa chọn dòng nào: việc của cả trang. Đã chọn: việc của các API đó, "Cả trang" ở cuối |
| Gửi các API đang chọn | Nút cam "Gửi N mục chọn" |
| Gửi: cả nhánh đang chọn | Bấm nhánh ở cây rồi "Thao tác, Gửi các API đang hiện"; hoặc chuột phải vào nhánh |
| Gửi: request chưa gửi, tất cả API, hủy hàng đợi | "Thao tác" |
| Repeater: chọn vai trò, API đang chọn, cả nhánh, cách đặt tên tab | "Mở trong Repeater" (Ctrl+R) khi đã chọn API; phần còn lại ở "Thao tác, Repeater" |
| Nhánh đang chọn: thêm, đổi tên, đổi loại, xóa, chờ duyệt | Chuột phải vào nhánh trong cây, và "Thao tác, Nhánh đang xem" |
| Chặn và gửi lại | "Thao tác, Chặn và gửi lại"; của một API: "Vai trò, chặn, đổi ID" |
| Vai trò đang xem: xem request của tài khoản crawl, tạo lại các dòng vai trò, mở vai trò trong Repeater | Chọn API hoặc vai trò rồi "Thao tác", "Gửi cách khác" và "Đường dẫn và bản cũ" |
| Xuất Excel, báo cáo, ma trận | Nút "Xuất" |
| Lọc: chọn nhiều mức cùng lúc | Chip có số, mỗi lúc một chip: "Cần xem" đã gồm lỗi server và nghi sai phân quyền |
| Lọc: chỉ chờ xác nhận, chỉ trùng | Chip "Chờ xác nhận", "Trùng" |
| Lọc theo nhãn, theo máy | Nút "Lọc", tên bộ lọc hiện ngay trên nút |
| Ghim nhánh ("Chỉ hiện nhánh này") | Bấm nhánh ở cây; dòng "Đang xem nhánh ..." có "Xem cả N API". Chọn được nhiều nhánh (Ctrl) |
| Tab "Danh sách nhánh" cạnh cây | Bỏ: cây ghi sẵn số API của từng nhánh, đổi tên bằng chuột phải |
| Khung "API vừa bắt" | Bỏ: bấm tên cột "Giờ", hoặc trang Theo thời gian |
| Thanh làm việc (WorkBar) phía trên cây | Bỏ ở trang này: thanh trên cùng đã có nhánh đích và nút thêm nhánh |
| Dải nút các vai trò | Bảng "Theo vai trò" ở khung dưới, mỗi vai trò một dòng |
| "Thanh chi tiết đầy đủ" | Bỏ: khung dưới chỉ còn một thanh, thiếu chỗ thì nút rút còn icon |
| Bảng kết quả từng vai trò | "Theo vai trò"; thêm cột "Kết quả" và "Nhận xét" viết thành câu |
| Request và response | "Request và response", danh sách vai trò đứng bên trái |
| So với bản gốc | "Khác với lúc crawl": hai bản cạnh nhau, dòng khác được tô |
| Trong Burp history, Bản cũ | Hai mục cùng tên ở khung dưới |
| Lưu sửa, Khôi phục, Format JSON | Trên khung Request |
| Request đang bị giữ: Gửi, Lưu nháp, Hủy request, Hàng chờ | Thanh đỏ của khung dưới, thay cho thanh của API |
| Cột "Cách gửi lại", "Mã Repeater", "Nguồn", "Lần chép", ... | "Cột, Thêm cột". Cột Host, STT, Nhánh tự hiện khi có gì để nói |
| Phím Ctrl+Alt+1, 2, 3, 0, M, H | Giữ nguyên, ghi trong menu "Bố cục" |
| Bấm hai lần vào một dòng | Mở khung dưới (Enter cũng vậy); sửa STT hoặc nhánh ngay trong ô bằng F2 |

## Phân quyền, Ma trận (`MatrixPage`, `MatrixFoot`, `ExpectedForm` thay `AccessMatrixTab`)

| Trước | Bây giờ |
|---|---|
| Nút "Crawl bằng" | "Thao tác, Crawl bằng", hoặc chuột phải vào tên vai trò ở đầu cột |
| Nút "Tính lại" | Bỏ: bảng tự tính lại khi có gì đổi. Vẫn bấm được F5 hoặc "Thao tác, Tính lại" |
| Gửi các vai trò chưa gửi | Nút cam, ghi sẵn số request sẽ gửi |
| Ô chọn "Chỉ hiện Nghi BAC / Vi phạm" | Chip "Cần xem" có số |
| Quyền mong đợi (sửa ở ba hộp nhỏ) | Nút "Quyền mong đợi" có số luật, mở một hộp duy nhất. Lưu ngay khi sửa, hoàn tác được. Có trong Ctrl+K |
| Xuất test case ra Excel, JSON | Nút "Xuất" |
| Đánh dấu lỗi, lời giải thích của một ô | Khung ngay dưới bảng, nói về đúng ô đang bôi |
| Đẩy lên server | Đã chọn API: chuột phải. Chưa chọn: "Thao tác", tính cho các API đang hiện |
| Ba hàng chú thích màu | Bỏ: ô ghi thẳng bằng chữ, khung dưới nói rõ hơn |
| Cột "Nhánh" | Màu nhánh ở mép trái; cột Nhánh tự hiện khi màn đủ rộng |
| Cột "Thấy bởi" | Câu "Thấy khi crawl bằng ..." ở khung dưới; dưới tên vai trò ghi "thấy N API" |
| Dòng tổng kết phía trên | Dòng cuối trang |
| Cuộn ngang mất cột đường dẫn | Hai cột đầu đứng yên khi cuộn ngang |

## Phân quyền, Vai trò (`RolesPage`, `RoleForm`, `RuleRows`, `RoleDialogs`, `RoleCheck` thay `RolesTab`)

| Trước | Bây giờ |
|---|---|
| Nút "Lưu Profile" | Bỏ: rời ô hoặc Enter là lưu, Ctrl+Z hoàn tác được 50 bước, chân trang ghi giờ lưu |
| Huy hiệu tầng quyền (ADM, MGR, STF...) | Chữ sau tên vai trò: Quản trị, Quản lý, Nhân viên, Người dùng, Chưa đăng nhập; màu ở mép trái |
| Công tắc bật, tắt | Cột "Bật" (bấm vào, hoặc phím cách; bôi nhiều dòng thì đổi cùng lúc) |
| Tóm tắt luật của vai trò | Cột "Đăng nhập bằng": Token, Cookie JSESSIONID, Bỏ token và cookie |
| Cảnh báo token hết hạn ở ba ô tóm tắt | Cột "Phiên" của từng vai trò và câu "N phiên không dùng được" ở chân trang, bấm để tới đúng vai trò |
| Bảng luật (tên, giá trị, Mode) | Mỗi dòng một header hoặc cookie, sửa tại chỗ; giá trị che bớt, nút con mắt để xem |
| Thêm luật, thêm JWT, đặt cookie, strip header, strip cookie, paste headers, paste cookies | Một nút "Dán đăng nhập...": dán token, dòng header, cả request, câu trả lời hoặc lệnh cURL, trang tự nhận ra. Sửa lẻ thì "Thêm dòng" rồi chọn cách ở nút bên cạnh |
| Trích token, cookie từ API đã bắt | "Lấy từ API đã bắt...": ghi rõ của tài khoản nào, còn hạn không, lấy từ API nào |
| Bảng giải mã JWT | Khung "Phiên đăng nhập" ghi tài khoản, quyền, hạn; "Xem cả nội dung token" mở đủ |
| Chú giải các chế độ (cột Mode) | Bỏ: mỗi cách có câu giải thích ngay trong menu |
| Chuyển luật lên, xuống | Bỏ nút: các dòng áp dụng từ trên xuống, dòng nào cần đứng sau thì xóa rồi thêm lại ở cuối |
| Kiểm tra phiên | Nút "Kiểm tra phiên..."; chọn được API và vai trò, có dòng đối chứng không đăng nhập, dừng được |
| So sánh 2 vai trò | "Thao tác, So sánh hai vai trò..." |
| Tài khoản crawl (nút riêng) | Dòng 00 trong cùng bảng; đổi xong hỏi áp dụng cho N API đã bắt |
| Bật, tắt vai trò theo nhánh hoặc API | Chuột phải, "Bật hoặc tắt ở một số nhánh, API..." |
| Nhân bản, xóa, đưa lên, đưa xuống | Chuột phải hoặc "Thao tác"; phím Delete, Alt+Lên, Alt+Xuống. Xóa làm ngay và có nút Hoàn tác |
| Import, export JSON, nạp 10 vai trò mẫu | "Thao tác" của trang; xuất được bản không kèm token và cookie |
| Chưa có: tên trống hoặc trùng làm mất kết quả cũ | Báo ngay dưới ô, tên cũ giữ nguyên; đổi tên thì kết quả đã gửi đi theo |
| Chưa có | Câu "Request vẫn mang ... của tài khoản crawl" khi vai trò chưa thay hết đăng nhập, kèm nút "Bỏ các thứ đó" |

Hộp "Bật, tắt vai trò" (`ScopeForm` thay `RoleScopeDialog`), mở từ Vai trò, cây, Bảng API:

| Trước | Bây giờ |
|---|---|
| Bốn nút tròn cho thao tác và phạm vi, tab Nhánh / API ở dưới | Hai hàng chọn "Tắt, Bật" và "Mọi API, Một số nhánh, Một số API"; bên phải chỉ hiện đúng danh sách cần chọn |
| Tab "Ngoại lệ đã đặt" | Cột "Đặt riêng" ngay ở dòng của nhánh và API, có chữ "Bỏ" để xóa; nút lọc "Đặt riêng N" |
| Mở từ Bảng API thì mọi vai trò đã chọn sẵn | Không chọn sẵn khi không biết vai trò nào; nút chính ghi đủ: "Tắt Khách ở 2 nhánh" |
| Ô "Cập nhật luôn các API đã bắt" | Công tắc "Cả API đã bắt" |
| Chưa có: tắt nhầm là mất kết quả của vai trò | Nút Hoàn tác trả lại cả kết quả đã có; trước khi bấm có ghi bao nhiêu dòng đã có kết quả |

## Cài đặt (`SettingsPage`, `SettingLines`, `Setting`, `SettingRow` thay `SettingsTab`)

| Trước | Bây giờ |
|---|---|
| Một trang dài, nút "Áp dụng" ở cuối | Tám mục ở bên trái; đổi là lưu ngay, "Hoàn tác" được 100 bước |
| "Hiện tùy chọn nâng cao" | Dòng "Hiện thêm N tùy chọn ít dùng" ở cuối mỗi mục |
| Tìm cài đặt | Ô "Tìm cài đặt" (Ctrl+F), tìm cả từ không dấu; mọi cài đặt cũng có trong Ctrl+K |
| "Khôi phục mặc định" cho tất cả | Nút cùng tên, chọn một mục hoặc mọi mục, ghi rõ đổi mấy tùy chọn, hoàn tác được |
| Bắt API, Trùng lặp & vị trí | Bắt API; Trùng và vị trí |
| Regex sai vẫn lưu, JCrawl bắt mọi thứ | Báo ngay dưới ô và không lưu; Regex đúng thì ghi khớp mấy trong số API đã bắt |
| Nhãn và API tải lại, Các mẫu đã đánh dấu | Trùng và vị trí |
| Gửi request, Repeater (tên tab) | Gửi request |
| Chặn & gửi lại, chế độ thao tác, chờ duyệt tối đa, cách gửi request đang giữ | Chặn |
| File Excel đầu vào, Chép STT + path | File Excel |
| Phông chữ, kiểu nút, cỡ chữ, hiệu ứng | Giao diện |
| Khoảng cách dòng, màu trên cây, nhánh đang làm | Giao diện, phần đầu |
| Phiên bản, Màu, Cỡ hiển thị (chỉ để xem) | Hỗ trợ, Báo lỗi, "Chép thông tin máy"; sáng hay tối vẫn ở Giao diện |
| Nơi lưu workspace, Mở thư mục | Workspace |
| Nút Tự kiểm tra, Nhật ký, Chép chẩn đoán | Ba trang riêng dưới chữ "Hỗ trợ" trong cùng menu |
| Chưa có ở Cài đặt | Server theo dõi, Tự đẩy, kiểu tên; menu trái chỉ còn icon; bản web; bản lưu; mang sang máy khác |

## Hỗ trợ (`CheckPage`, `LogPage`, `LogReport`, `IssueForm`, `ReportPage` thay `SelfCheckDialog`, `LogTab`, `ClaudeLogDialog`, `ReportIssueDialog`)

| Trước | Bây giờ |
|---|---|
| Hộp Tự kiểm tra | Trang Tự kiểm tra: từng phần một dòng, chỗ sai có nút sửa ngay; tự chạy lại khi mở |
| Tab Nhật ký chia theo API | Trang Nhật ký theo thời gian, nút "Theo API" để gộp |
| Menu "Lọc: Tất cả" | Mỗi loại một nút có số dòng: Bắt, Gửi, Lỗi, Chuyển chỗ, Cài đặt, Hệ thống, Thao tác |
| "Mở hết", "Thu hết" | "Mở mọi API", "Thu gọn mọi API" khi đang gộp theo API |
| "Gửi lại với ID khác", "Chặn API này" trong nhật ký | Trong mục API của menu chuột phải, giống menu ở Bảng API |
| "Xuất Excel (.xlsx)..." | "Lưu các dòng đang hiện...": Excel hoặc chữ |
| "Xóa nhật ký hệ thống" | "Bắt đầu lại từ bây giờ": chỉ giấu dòng cũ, "Hiện hết" để xem lại |
| Nhật ký cho máy đọc, JSONL | "Lưu toàn bộ cho máy đọc..." |
| Hộp "Nhật ký" (báo cáo gửi người sửa) | Trang Báo lỗi: "Xem trước", "Chép báo cáo", "Lưu báo cáo ra file..." |
| Nút "Báo lỗi" trên hộp thoại | Vẫn ở đó, mở hộp nhỏ "Báo lỗi"; mô tả gõ dở được giữ |
| "Chép chẩn đoán" | "Chép thông tin máy" ở trang Báo lỗi |

## Hộp việc, Đang chờ (`Inbox`, `InboxRow`, `RestoreOkForm`; trước là "Tổng hợp")

| Trước | Bây giờ |
|---|---|
| Mười mấy ô bằng nhau, ô nào cũng hiện dù là 0 | Chỉ hiện việc đang có, việc gấp ở trên; các việc không có gì ghi chung một câu ở cuối |
| Số ở ô, nút mở ở góc | Mỗi việc một dòng: số, việc gì, vì sao, một nút; bấm vào dòng cũng như bấm nút |
| "Làm tiếp" là một thẻ riêng | Dòng đầu tiên của cùng danh sách |
| "Lấy lại bản 200" làm cho mọi API | Hộp chọn từng API, thấy mã đang hiện và mã lấy lại |
| Việc của server, danh sách đẩy, đối chiếu | Dưới chữ "Để biết thêm", không tính vào số cần xử lý |

## Gửi (`SendForm`, `SiteSend` thay `PushDialog` và hộp hỏi cũ)

| Trước | Bây giờ |
|---|---|
| Hai hộp: hộp chọn vai trò và hộp hỏi trước khi gửi | Một hộp "Gửi": gửi API nào, bằng ai, bao nhiêu request. Mở từ "Chọn vai trò..." hay hiện ra để hỏi thì cũng là hộp đó |
| Câu hỏi liệt kê vài API đầu, còn lại ghi "và 20 API khác" | Bảng đủ mọi API và mọi tài khoản, bỏ chọn được từng dòng trước khi gửi |
| "Chỉ vai trò lỗi hoặc nghi BAC" | Công tắc "Chỉ dòng lỗi hoặc nghi sai quyền", chỉ hiện khi có dòng như vậy |
| Không biết vai trò nào hết hạn đăng nhập | Cột "Đăng nhập" ghi "hết hạn", câu dưới bảng nhắc gửi sẽ bị từ chối |
| Không biết mất bao lâu | Ghi khoảng thời gian theo nhịp gửi đang đặt |
| Hỏi cả khi chỉ gửi GET | Chỉ hỏi khi có POST, PUT, PATCH, DELETE; "Không hỏi lại tới khi mở lại Burp" vẫn có |
| Enter là gửi | Enter là "Hủy"; phải bấm nút cam hoặc chuyển tới nó |
| Tên tab gọn hay đầy đủ, chép sẵn tên nhóm tab | Vẫn có khi chọn "Mở trong Repeater" |
| Bấm Gửi ở khung chi tiết thì request đang sửa được lưu ngay, dù sau đó bấm Hủy | Chỉ lưu sau khi đồng ý gửi |

## Soạn request (`ComposerForm` thay `RequestComposerDialog`)

| Trước | Bây giờ |
|---|---|
| "Sửa rồi gửi...", "Sửa & gửi...", "Sửa request..." | Cùng một tên "Soạn request..." ở mọi nơi, tìm được bằng Ctrl+K |
| Ô chữ thường, tiếng Việt trong body hiện sai | Khung xem request, response của Burp (tô màu, tìm, Pretty, Hex) |
| Ô https, host, cổng | Một ô "Tới": gõ hay dán cả địa chỉ; header Host khác địa chỉ thì nhắc và sửa hộ |
| "Gửi với" (một vai trò hoặc tất cả) | "Gửi bằng": một vai trò, mọi vai trò đang bật, hoặc chọn vài vai trò; vai trò hết hạn thì ghi rõ |
| "Chế độ Action lần này" | "ID": giữ nguyên, đổi sang ID còn dùng được, tạo bản ghi mới trước; chỉ hiện với API sửa dữ liệu |
| "Tự tính Content-Length", "Format JSON", "So với Gốc", "Khôi phục gốc" | Menu "Thao tác"; định dạng JSON không đổi một chữ hay con số nào; việc nào cũng hoàn tác được |
| Bấm một dòng lịch sử thì chữ đang soạn bị thay | Dòng đó chỉ hiện ở khung bên phải (Response hoặc Request đã gửi); "Soạn tiếp từ request này" nằm ở chuột phải |
| So hai lần gửi: không có | Bôi hai dòng, chuột phải, "So hai lần gửi..." |
| "Lưu đè vào API này" lưu kèm response gần nhất, dù response đó của request khác | Chỉ lưu kèm khi response đúng là của request này; bản 200 cũ vẫn giữ; có "Hoàn tác" |
| Đóng cửa sổ là mất chữ đang soạn | Mở lại vẫn còn, tới khi đóng Burp |
| "Ghim nổi" | Bỏ: cửa sổ này không chặn cửa sổ chính, luôn nằm trên nó |
| Gửi nhiều vai trò một lúc không dừng được, không theo nhịp gửi | Có nút "Dừng", giữa hai request chờ đúng nhịp ở Cài đặt |

## Dự án, Đẩy lên server (`PushListPage`, `PushPage`, `AutoPushQueue`, `PushForm`, `PushLook`)

| Trước | Bây giờ |
|---|---|
| Hai nút "Đẩy lên server" và "Xuất cho Logger++" cạnh nhau | Chọn "Đường đi" trước, rồi một nút ghi đúng việc sẽ làm: "Đẩy 5 request...", "Tạo file 5 request" hoặc "Nối với server..." |
| Hỏi bằng một câu, danh sách cắt sau 15 dòng | Hộp có đủ từng dòng, bỏ chọn được; bản đã có trong round thì không chọn sẵn; khi đẩy có tiến độ từng dòng và nút Dừng |
| Cột "Trên server" chỉ có khi JCrawl tự đẩy | Cột "Tình trạng": Trùng dòng 3, Đã đẩy, Đã đẩy một bản khác, Server đã có API này, Server chưa có, Chưa đọc round |
| "Chọn hết", "Bỏ hết" | Ô ở đầu cột đầu tiên; cũng có trong "Thao tác" |
| Lên, xuống, bỏ trùng, xóa hết | Menu "Thao tác" và chuột phải; Alt+Lên, Alt+Xuống. Bỏ trùng và làm trống có Hoàn tác nên không hỏi |
| "Xóa dòng đang bôi" | "Bỏ khỏi danh sách" ở góc phải, phím Delete, có Hoàn tác |
| Cột Host, Nguồn | Host ghi trước đường dẫn khi danh sách có nhiều host; nguồn ở dòng dưới bảng khi bôi một dòng |
| Cùng một lần gọi thêm hai lần thì cả hai đều được chọn | Bản sau không chọn sẵn; nếu bản trước lỗi mà bản sau 2xx thì chọn bản 2xx. Hai địa chỉ khác nhau phần sau dấu "?" không còn bị coi là trùng |
| "Tự đẩy đang hỏi": năm nút, bôi dòng | Tích ô, "Đẩy", "Bỏ" (có Hoàn tác), "Khác" cho Luôn đẩy và Không bao giờ đẩy; hai danh sách đó xem và sửa được ở Thiết lập tự đẩy |
| Hộp các bước cho Logger++ | Vẫn đủ bốn bước, thêm "Xóa file" vì file có token và cookie |

## Nhánh (`BranchForm`, `BranchDelete`, `KindsForm`, `IconForm`)

Thay cho `NodeEditorDialog`, `RenameBranchDialog`, `LevelsDialog`, `NodeTypeManagerDialog`, `IconPickerPanel` và hộp hỏi khi xóa nhánh.

| Trước | Bây giờ |
|---|---|
| Năm hộp: thêm mục, đổi tên, đổi loại, các cấp của nhánh đích, đường dẫn đầy đủ | Một hộp "Sửa nhánh" (hoặc "Thêm nhánh"): tên, nằm trong nhánh nào, loại. Dưới cùng luôn ghi đường dẫn sẽ có và cái gì đi theo |
| "Thêm mục cùng cấp" chỉ thêm được một cấp | Gõ dấu ">" giữa các tên để tạo nhiều cấp một lần |
| "Các cấp của nhánh đích": thêm, xóa, đổi thứ tự từng cấp | "Đổi tên, chuyển chỗ...": ô "Nằm trong" chọn nhánh khác, hoặc không nằm trong nhánh nào |
| Đổi tên trùng nhánh đang có thì thành hai nhánh cùng tên | Ghi rõ "hai nhánh sẽ gộp làm một" và nhánh kia có bao nhiêu API; nút ghi "Gộp hai nhánh" |
| Đổi tên xong thì cây đóng lại, bảng API trống | Nhánh đang mở, đang chọn, đang xem riêng vẫn y như vậy |
| Đổi tên, gộp, xóa nhánh, xóa API: không quay lại được | Có "Hoàn tác" ở thông báo, Ctrl+Z lùi từng bước. API đã xóa lấy lại được trong hai phút |
| Xóa nhánh trống cũng hỏi | Xóa luôn, có Hoàn tác. Nhánh có API thì chọn "Xóa nhánh, giữ API" hoặc "Xóa cả API"; Enter là "Hủy" |
| "Loại node và icon": hiện mã nội bộ, bấm "Lưu" mới giữ | "Loại nhánh và icon": đổi là lưu ngay, có Hoàn tác từng bước; mỗi loại ghi đang có bao nhiêu nhánh |
| 42 icon chia tám nhóm, phải bấm từng nhóm | Thấy cả 42 icon một lúc; tìm được cả khi gõ không dấu |
| Ảnh dài bị bóp thành vuông; file hỏng thì icon trống | Ảnh giữ đúng hình dạng; file không đọc được thì nói rõ, icon cũ giữ nguyên |
| Nạp file loại nhánh: file hỏng thì mất hết loại đang có | File hỏng thì nói rõ và không đổi gì. File đúng thì thêm vào, loại của bạn vẫn còn |

## Nhãn của API (`TagForm`, lõi `TagDesk`)

Thay cho `TagManagerDialog`.

| Trước | Bây giờ |
|---|---|
| Hai tab: "Endpoint đã gắn nhãn" và "Danh mục nhãn" | Một màn: các nhãn bên trái kèm số API, bấm một nhãn thì bên phải là tên, màu, mô tả và các API của nhãn đó |
| Ô lọc "Mọi API có nhãn hoặc được gợi ý", "Chỉ API được gợi ý là tải lại" | Hai dòng đầu của danh sách: "Tất cả API có nhãn" và "Có thể là tải lại" |
| Tên nhãn REFRESH, INIT, POLLING, ACTION-CORE, BUG, Q&A, INFO | Tải lại, Khởi tạo, Gọi định kỳ, Thao tác chính, Có lỗi, Có câu hỏi, Có ghi chú. File Excel và file của nhóm vẫn ghi mã cũ; tên bạn tự đặt thì giữ nguyên |
| Gõ "Mã nhãn", "Tên hiển thị", chọn màu bằng tên, bấm "Thêm / Cập nhật nhãn" | Gõ tên, bấm ô màu, đổi là lưu ngay. Mã tự đặt theo tên; tên trùng hoặc trống thì nói rõ và giữ tên cũ |
| Xóa nhãn: API vẫn mang mã nhãn đã xóa | Xóa là gỡ khỏi mọi API, có Hoàn tác nên không hỏi. Tải lại, Có lỗi, Có câu hỏi, Có ghi chú không xóa được và có nói lý do |
| "Khôi phục mặc định" xóa cả nhãn tự tạo | "Đưa nhãn có sẵn về ban đầu" trong "Thao tác": nhãn tự tạo vẫn còn, có Hoàn tác |
| Gợi ý "Tải lại?" không bỏ được | "Không phải tải lại": API đó không bị gợi ý nữa |
| "Gắn / gỡ nhãn Tải lại", "Gỡ tất cả nhãn", "Chỉ giữ bản gốc, ẩn các lần sau", "Xem các lần bắt..." | Hàng nút dưới bảng và chuột phải, làm được cho nhiều API một lúc, việc nào cũng hoàn tác được |
| Gỡ nhãn BUG khi API còn lỗi thì nhãn tự hiện lại | Nút mờ đi và nói vì sao |
| Cột "Sau hành động (Trigger)", "Lần lặp", "Số bản" | "Ngay sau", "Tự tải lại", "Lần bắt" |

## Các lần bắt (`CopiesForm`)

Thay cho `LineageDialog`.

| Trước | Bây giờ |
|---|---|
| Cột Bản, Vai trò, Mã API, Vị trí trong cây, Trạng thái, Nhãn, STT / Excel, Lần cuối | Lần, API, Nhánh, Tình trạng, STT, Nhãn, Bắt lúc. "Bản gốc" ghi ngay ở cột Lần |
| Khung lời khuyên dài phía trên | Một câu nói lần đang bôi là gì; nút chính đổi theo: "Giữ thêm lần này", "Hiện lại" hoặc "Chỉ giữ bản gốc" |
| Mười nút trong hai hàng | Bốn nút hay dùng dưới bảng, còn lại ở "Thao tác" và chuột phải: xem chỗ đang giữ, chuyển nhánh, sửa STT, gắn nhãn Tải lại, ẩn, xóa |
| Không việc nào hoàn tác được | Ẩn, hiện, giữ thêm, đổi bản gốc, chuyển nhánh, gắn nhãn, xóa: đều có Hoàn tác, Ctrl+Z |
| "Ghim nổi" | Bỏ: cửa sổ này không chặn cửa sổ chính, luôn nằm trên nó. Mở cho API khác thì dùng lại cửa sổ đang mở |

## Cách ghép path (`PathRuleForm`, lõi `PathTry`)

Thay cho `ExcelPlaceholderDialog`. Mở từ Danh sách API: chuột phải một dòng, hoặc "Thao tác".

| Trước | Bây giờ |
|---|---|
| Path của dòng, path thật, bảng khai báo và ô sửa nằm rời nhau, phải bấm "Lưu chỗ thay đổi" | Trên là path của dòng và path để thử, dưới là các chỗ thay đổi; đổi kiểu khớp là lưu ngay |
| Bấm một đoạn để đổi thành chỗ thay đổi | Vẫn vậy; thêm "Đặt tên khác...", "Ghi chữ cố định..." trong cùng menu của đoạn |
| Dòng ghi cả `https://host/...`: sửa một đoạn là mất host | Host, phần sau dấu "?" và các đoạn khác giữ nguyên |
| Đoạn như `v{num}` tự báo không khớp với path thử do chính nó tạo ra | Path thử luôn khớp mẫu của nó; Regex riêng mà không đoán được giá trị thì nói rõ |
| "Hai bên khác số đoạn, hoặc giá trị không đúng kiểu đã khai báo" | Nói đúng đoạn nào lệch và mẫu cần gì; nói thêm mẫu này khớp bao nhiêu API đã bắt và là API nào |
| Hai ô "Khớp cả khi path thật có thêm phần đầu", "Số và UUID trong mẫu coi như chỗ thay đổi" chỉ dùng để thử | Là cài đặt thật của dự án, đổi ở đây hay ở Cài đặt đều như nhau |
| Regex sai báo bằng tiếng Anh; Regex chạy mãi không dừng vẫn lưu được | Nói sai ở ký tự thứ mấy; Regex chạy quá lâu thì không nhận, cách khớp cũ giữ nguyên |
| Không hoàn tác được | Lưu dòng, đổi kiểu, thêm, xóa, đưa về ban đầu: việc nào cũng có Hoàn tác |

Tìm thấy khi viết test cho hộp này, đã sửa trong lõi:

- Dòng có `{num}`, `{uuid}` hoặc Regex riêng không nhận API nào khi mới bắt được một lần. Nay nhận như `{id}`, và chỉ nhận giá trị đúng kiểu.
- Hai dòng chỉ khác nhau ở kiểu (`{num}` và `{slug}`) giữ thành hai API.
- Đổi kiểu của `{id}` đúng lúc đang có request thì một dòng có thể giữ mẫu cũ.
- `/api/1.0/...` và `/api/2.0/...` từng bị hiểu là tọa độ, `/api/2023-10/...` và `/api/2024-01/...` là ngày, nên hai phiên bản nằm chung một dòng. Nay là hai API; workspace cũ tự tách khi mở lại.

## Đổi ID rồi gửi (`SwapIdForm`, lõi `IdSwap`)

Thay cho hộp mở từ "Đổi sang ID khác rồi gửi...". Mở từ chuột phải API sửa hoặc xóa dữ liệu, mục "Đổi ID rồi gửi...".

| Trước | Bây giờ |
|---|---|
| ID cần thay là một con số, không biết nằm ở đâu | Nói rõ chỗ: "4408, sau products trên đường dẫn". Chọn sẵn ID mà API thật sự tác động lên |
| Kho ID là ô xổ chỉ có số | Bảng: ID, lấy từ đâu, API nào đã thấy, lúc nào. Chỉ có ID cùng loại; gõ ID khác cũng được |
| Mọi chỗ trùng số đều bị đổi (user 5 đổi theo order 5) | Chỗ chắc chắn cùng một bản ghi thì chọn sẵn, chỗ chỉ trùng số thì để trống cho người dùng chọn |
| Không biết request gửi đi ra sao, ai gửi | Có dòng request sẽ gửi, các chỗ đổi trong body, và bảng tài khoản để chọn |
| Bỏ chọn "Cập nhật ID mới làm trạng thái chính" thì request vẫn gửi ID cũ | "Chỉ lần gửi này" gửi đúng ID mới, API giữ nguyên; "Dùng luôn cho API này" đổi cho mọi vai trò |
| "Lưu ID mới vào Kho ID sống" luôn hiện | Chỉ hiện khi ID gõ tay chưa có trong kho |
| Enter là gửi | Enter không gửi; Ctrl+Enter mới gửi |

Tìm thấy khi viết test cho phần đổi ID, đã sửa trong lõi:

- `/shops/3/products/41`: "Gửi với ID kế tiếp" từng thay số cửa hàng bằng ID sản phẩm. Nay thay ID sản phẩm.
- Xóa order 5 làm user 5 cũng bị coi là đã xóa, lần PUT sau đi sang user khác. Nay mỗi loại tính riêng.
- Kho ID của đơn hàng có lẫn ID của khách nằm trong đơn. Nay chỉ nhận ID của chính danh sách đó.
- "Tạo mới rồi gửi": khi câu trả lời không nói ID mới, JCrawl từng lấy đại một ID khác (ví dụ `ownerId`) rồi gửi DELETE lên đó. Nay ghi vào Nhật ký và giữ ID cũ.
- `POST /orders/78/cancel` từng được coi là API tạo đơn hàng; `POST /orders` có `productId` từng bị thay số sản phẩm bằng ID đơn hàng.
- Body có file từng bị hỏng khi đổi ID hoặc khi đổi email, username để tránh lỗi 409. Nay giữ nguyên từng byte.

## Làm chung (`TeamForm`, lõi `TeamDesk` thay `TeamWizard`)

| Trước | Bây giờ |
|---|---|
| Trình hướng dẫn nhiều bước, chỉ đi tới đi lui | Một cửa sổ, các bước nằm bên trái và nói rõ bước nào xong; bấm vào bước nào cũng được |
| Bật Google Sheet mà không kiểm tra địa chỉ | Kiểm tra trước, sai thì nói sai gì và sửa thế nào (dán nhầm link của Sheet, chưa triển khai, chưa cho truy cập) |
| Mở lúc dự án A, bấm Lưu lúc đã sang dự án B thì ghi vào A | Luôn ghi vào dự án đang mở |
| Thành viên bấm "Lưu" là tự thành PIC và người PIC thật bị hạ xuống | Thành viên chỉ sửa được phần của mình |
| Lưu danh sách người ghi đè phần người khác vừa sửa | Chỉ ghi đúng người vừa sửa |
| Đổi tên mình thì tài khoản cũ mất chủ | Đổi tên đi theo mọi chỗ |
| Bấm "Tham gia" hai lần tạo hai workspace; vào dự án trùng tên thì ghi đè cài đặt của dự án kia | Một lần, và nhận dự án theo mã chứ không theo tên |

## API của người khác (`TheirsForm` thay `TeammateDialog`)

| Trước | Bây giờ |
|---|---|
| Cây và ba tab chữ, chọn tài khoản trong ô xổ | Danh sách có tìm, lọc, gom theo nhánh; request và response nằm cạnh nhau |
| "Chưa gửi" không nói vì sao | Nói rõ đang chờ máy của ai, hay do nhóm chưa bật chia sẻ, kèm nút mở đúng chỗ bật |
| Bấm nhanh nhiều API thì nội dung API trước có thể hiện ở API sau | Chỉ hiện nội dung của API đang chọn |

## Chuyển dự án sang thư mục khác (`MoveForm`, lõi `ProjectCopy`)

| Trước | Bây giờ |
|---|---|
| Hộp chọn thư mục, một câu hỏi, rồi chép không biết tới đâu | Nói trước dự án có bao nhiêu và sẽ nằm ở đâu; có tiến độ và nút Dừng |
| Chép vào chính nó thì chép mãi không hết | Báo ngay là không được |
| API bắt được trong lúc chép không có ở bản mới | Chép xong thì chép nốt phần mới rồi mới chuyển |
| Hỏng giữa chừng để lại nửa bản | Dọn bản dở, dự án cũ vẫn dùng tiếp |

## Ngừng lưu (`SaveHoldDialog`)

Cùng khung với các hộp khác: nói vì sao ngừng lưu, dữ liệu đang ở đâu, và các cách làm tiếp. Chức năng giữ nguyên.

## Làm chung kiểu cũ (`OldTeamForm` thay `TeamCollabDialog`, `InventoryBoardPanel`)

Mở từ Dự án > Tổng quan, menu của nút Làm chung, mục "Làm chung kiểu cũ, phòng LAN...".

| Trước | Bây giờ |
|---|---|
| Hai cửa sổ: bảng API của nhóm và hộp đồng bộ nhiều tab | Một cửa sổ năm trang: API, Nối với nhóm, Google Sheet, Nhãn, Ghi khác nhau |
| Bảy cách xem bằng bảy nút | "Gom theo", vẫn đủ bảy cách, kèm lọc trạng thái, lọc nhãn và ô tìm |
| Đổi trạng thái, gắn nhãn, ghi chú cho từng dòng | Cho nhiều dòng một lần |
| Xóa nhãn, sửa ghi chú, chọn bản khi ghi khác nhau: không lấy lại được | Việc nào cũng có Hoàn tác |
| Hộp hỏi riêng cho từng chỗ ghi khác nhau | Hai bản nằm cạnh nhau, chỗ khác được tô màu, bốn cách chọn và một câu gợi ý |
| Thư mục chung, phòng LAN, file Excel nằm chung một trang dài | Chọn cách nối trước, chỉ hiện phần của cách đó |

Tìm thấy khi viết test cho phần này, đã sửa trong lõi:

- Mỗi API bắt được từng bị ghi thêm một bản cho phần này dù không ai dùng. Nay chỉ ghi khi đã nối.
- Ghi vào thư mục chung ngay trên giao diện: ổ mạng chậm là Burp đứng, ghi lỗi là mất dòng. Nay ghi ở nền, chưa ghi được thì giữ lại cho lần sau.
- Kéo từ Google Sheet về tạo ra nhánh tên "Giỏ hàng (+1 nhánh)" và báo khác nhau dù hai bên giống hệt.
- Sheet đẩy lên rồi kéo về: người đẩy sau cùng bị ghi là người tìm ra mọi API; API chưa ai bắt bị coi là ý kiến khác. Nay đọc đúng cột người tìm.
- Ghi chú bắt đầu bằng dấu "=" bị Google Sheet tính thành công thức và thành "#ERROR!".
- Người vào sau không thấy chỗ khác nhau với những API mình đã bắt trước đó.
- API đã xóa vẫn nằm trong bảng.

## Mở dự án (`WorkspacesForm` thay bốn hộp chọn) và Dự án mới (`NewProjectForm`)

| Trước | Bây giờ |
|---|---|
| "Mở dự án...": hộp chọn thư mục | Một cửa sổ có danh sách mọi workspace, gom theo dự án, dự án đang mở nằm đầu. Nút "Chọn thư mục..." vẫn còn |
| "Mở workspace bất kỳ trong thư mục gốc...": hộp chọn theo tên | Cùng danh sách đó, có ô tìm |
| "Tìm workspace cũ trên máy...": đợi tìm xong mới thấy | Nút "Tìm thêm trên máy": tìm ở nền, thấy tới đâu hiện tới đó, bấm lần nữa là dừng |
| "Xóa một workspace khác...": hộp chọn theo tên | Bôi một hay nhiều dòng rồi bấm "Xóa...". Câu hỏi ghi rõ tên, số API và thư mục của từng cái |
| "Dự án mới": hỏi ba lần (tên, tài khoản, thư mục) | Một cửa sổ, thư mục đi theo tên, nói trước dự án sẽ nằm ở đâu |

Lỗi của bản cũ đã sửa:

- Hộp chọn tìm lại workspace bằng tên hiện ra. Hai workspace trùng tên thì có thể mở nhầm, hoặc xóa vĩnh viễn nhầm cái kia.
- Xóa được cả workspace đang mở ở một cửa sổ Burp khác. Nay báo là đang mở và không đụng vào.
- Có file đang bị chương trình khác giữ thì xóa được một nửa rồi dừng. Nay hoặc xóa hết, hoặc còn nguyên.
- Xóa và tìm chạy ngay trên giao diện, thư mục lớn là Burp đứng.
- Một thư mục không có quyền đọc làm cả danh sách trống.
- Dự án mới tên "con", "nul" không tạo được trên Windows; chọn một thư mục đang có file khác thì các file bị trộn vào nhau.

## Xuất HAR (`HarForm`, trang Xuất file)

Nút này từng nằm trong hộp đẩy cũ. Khi hộp đó được thay ở V_16.13 thì nút mất theo mà không ai để ý. Nay có lại ở trang Xuất file (nhóm Dụng cụ) và trong Ctrl+K.

| Trước | Bây giờ |
|---|---|
| Xuất theo các API đang tích trong hộp đẩy | Chọn mọi API hay chỉ các API đang bôi, có lấy kết quả từng vai trò không, có chỉ lấy lần gọi được không; nói trước bao nhiêu API vào file |
| Địa chỉ luôn là địa chỉ bắt được đầu tiên | Đúng địa chỉ đã gửi, kể cả khi vai trò đó được gửi bằng ID khác |
| Ảnh và file nén thành chữ hỏng | Ảnh giữ nguyên từng byte, nội dung nén được mở ra |
| Không có tham số sau dấu "?" | Có, đã đọc lại thành chữ thường |

File được kiểm bằng bản mô tả HAR 1.2 công khai (`har-schema`): 121 dòng, không lỗi.

## Hướng dẫn trong menu (`Help`)

Bảy bài viết lại theo giao diện hiện nay. Bản cũ còn nhắc "Breadcrumb", "tab Cấu hình (mục 8)" và các nút không còn nữa.

## Code đã bỏ

Tìm bằng cách đi từ chỗ Burp gọi vào, xem còn hàm nào tới được, rồi bỏ những gì không tới được từ cả bản chạy lẫn test.

| Bỏ | Bao nhiêu |
|---|---|
| Lớp không ai dùng: `Palette`, `Terms`, `CheckList`, `RowTable`, `StatusDot`, `StatCard`, `Breadcrumb`, `StructuredAdviceCard`, `SectionBorder` | 9 |
| Hàm không ai gọi | 215 |
| Biến và hằng số chỉ ghi mà không đọc | 20 |

Giữ lại: hàm chỉ test gọi (để còn test), và phần chặn request, vì phần đó được làm lại ở V_16.22.

## Tốc độ với dự án lớn

Đo bằng `ui/Bench`: 5.000 API, 10 vai trò, file chuẩn 2.000 dòng, cùng một máy.

| Việc | V_16.12 | Trước khi sửa | Bây giờ |
|---|---|---|---|
| Vẽ lại cả cây | 27 ms | 36 ms | 35 ms |
| Tải lại Bảng API | 134 ms | 168 ms | 113 ms |
| Bắt một API | 0,9 ms | 4,5 ms | 2,0 ms |
| Xuất file Excel | 697 ms | 3.818 ms | 1.313 ms |
| Mở lại workspace | 3.381 ms | 1.149 ms | 1.064 ms |

- Cách vẽ cây mới (ngăn màu, dòng cao thấp khác nhau) không làm cây chậm thấy được.
- Bắt API lâu hơn V_16.12 vì nay mỗi request được so với mọi request trước đó để nhận ra cùng một API. Số này không tăng theo số API: 10.000 API vẫn 2,5 ms mỗi cái.
- Ba chỗ đã sửa: file chuẩn dài không còn bị đọc lại từ đầu ở mỗi request; một request chỉ so với những dòng có cùng phần đầu; soi token khi xuất không soi lại những ô giống nhau. Mỗi cách nhanh đều có test so với cách chậm trên dữ liệu ngẫu nhiên.

## Cây ở Theo nhánh (S2): không còn thanh cuộn ngang

| Trước | Nay |
|---|---|
| Bề ngang các cột cố định, cửa sổ dưới 1.460 điểm là phải cuộn ngang mới thấy cột cuối | Các cột chia nhau bề ngang đang thấy; cửa sổ rộng thì Path và cột cuối rộng thêm, hẹp thì Path nhường trước |
| Kéo mép một cột là đẩy mọi cột phía sau ra ngoài | Mép đi theo chuột, Path (hoặc cột cuối) nhường chỗ, bề ngang giữ nguyên; bấm hai lần ở mép vẫn về mặc định |
| Hàng có nhiều nhãn thì nhãn sau nằm ngoài khung | Việc cần xem đứng trước (chờ xác nhận, đánh giá, lỗi, hỏi đáp), nhãn không đủ chỗ gộp thành "+n": đưa chuột vào đọc được hết, bấm vào thì mở danh sách và làm đúng việc của từng nhãn |
| Path dài bị cắt, không có cách đọc hết tại chỗ | Đưa chuột vào hàng đọc được cả path |
| Nhánh sâu thì cột Method, Path của API lệch sang phải so với các hàng khác | Cột đầu tự rộng theo nhánh sâu nhất (tối đa 45 % bề ngang), mọi hàng thẳng cột |
| Có nhiều vai trò hơn chỗ của cột thì các ô sau không hiện | Ô vuông thu mỏng lại, vai trò nào cũng có ô của mình |
| Tên nhánh dài hơn khung bị cắt cụt | Tên thu ngắn ở giữa, chuỗi nhánh con một thì mỗi tên nhường một ít; đưa chuột vào đọc cả đường dẫn |

## Bản web WCrawl (S18): `app.js` + `pages.js` + `WebReads`

Trang web nay dùng đúng chữ, đúng màu và đúng con số của extension. Mọi việc bấm được trên trang cũ đều còn.

| Chỗ cũ | Chỗ mới |
|---|---|
| Menu trái chỉ có một kiểu | Thu gọn thành icon được, nhớ cho lần sau; khi thu gọn chỉ còn số của "Đang chờ", số khác nằm ở chú thích của icon |
| Nút "Ghi API" ở thanh trên | "Đang bắt / Đã tắt bắt", như trong Burp |
| "Chặn: 0 đang chờ", lúc nào cũng ghi "Hỏi trước" | "Chặn" nói đúng thiết lập hiện tại; có request chờ thì đổi màu và ghi số |
| Trang API: thẻ Tất cả, Mới, Nghi lỗi, Thiếu trên server; tối đa 1.500 dòng | Bảng API: các chip của Bảng API trong Burp, thêm "Chưa đẩy"; không giới hạn 1.500 dòng; bấm tên cột để xếp |
| Mỗi vai trò một cột rộng, nhiều vai trò là phải cuộn ngang | Ô tự thu: chữ, rồi mã trả về, rồi ô màu; vai trò nào cũng thấy |
| Cột Excel | "File chuẩn" ở khung chi tiết của API |
| Chi tiết API: tải lại là nhảy về đầu, khung request tự đóng | Giữ nguyên chỗ đang đọc, chữ đang bôi, phần đang mở |
| Trang Nhánh: chỉ các nhánh đã tạo, không có dòng của nhánh cha | Theo nhánh: đứng như cây trong Burp, số ở mỗi dòng tính cả nhánh con; bấm vào thì Bảng API lọc theo nhánh đó |
| Phân quyền, thẻ "Có vấn đề" và "Ma trận" | Ma trận, chip "Cần xem" và "Chưa gửi"; lý do nằm ở chú thích của ô và ở chi tiết API |
| Chờ xử lý: Cho qua, Cho qua không lưu, Để sau, Hủy request | Đang chờ: Gửi tới site, Gửi riêng, Lưu nháp, Hủy request; có đếm ngược từng request |
| Chờ đẩy: Đẩy, Bỏ qua, Nhớ cho API này | Giữ nguyên, thêm Hoàn tác khi đã bỏ |
| Trang Excel | Danh sách API (cùng số với trang trong Burp); "Bảng Excel" là trang sửa file |
| Trang Server: Cần xử lý, Trên server | Các chip của trang Server trong Burp; chưa cấu hình thì nói rõ, không hiện số 0 |
| Nhật ký, Cài đặt chỉ xem | Vẫn chỉ xem, cùng tên mục với Burp; mục đã đổi so với mặc định có dấu |
| Muốn sửa phải tự tìm trong Burp | Mỗi trang có nút "Mở trong Burp" hoặc "Sửa trong Burp", đưa cửa sổ Burp lên trước |

Tốc độ, 3.000 API và 10 vai trò: ma trận không còn tính trên luồng giao diện của Burp; không có gì mới thì server trả lời "không đổi" và không gửi lại 1 MB mỗi 2 giây; bảng chỉ vẽ những dòng đang thấy (vẽ lại 26 ms, trước là 126 ms).

## Trang "So hai vai trò" trên web (W2): `compare.js` + `WebCompare`

Trang mới, chỉ đọc kết quả đã có, không gửi gì tới site. Mở bằng cách bấm một ô trong Ma trận, một vai trò ở chi tiết API, hoặc từ menu trái.

| Trong hình mẫu | Trên trang |
|---|---|
| Hai ô chọn "A", "B" nằm riêng một hàng | Ô chọn nằm ngay trên đầu mỗi bên, kèm mã trả về và độ dài; nút ở giữa đổi hai bên cho nhau |
| Trả về, Header, Gửi đi | Giữ nguyên; field của JSON xếp theo tên nên khác thứ tự không bị coi là khác |
| Cuộn cùng nhau, Chỉ hiện chỗ khác | Giữ nguyên, thêm nút tới chỗ khác trước và sau (F3, Shift F3); ô tìm ở thanh trên tìm trong cả nội dung |
| Số điện thoại, địa chỉ được che | Che sẵn, bỏ chọn thì hiện. Token, cookie, mật khẩu thì không bao giờ hiện; hai bên khác nhau ở phần bị che thì dòng đó nói rõ |
| "Đúng quyền, bỏ qua" | "Quyền mong đợi": mở hộp Quyền mong đợi trong Burp. Luật đặt theo nhánh, nên không có việc bỏ qua riêng một ô |
| Đưa vào Hỏi đáp, Đánh dấu lỗi | Điền trên web, lưu vào đúng chỗ của extension, có Hoàn tác; đóng hộp giữa chừng thì chữ đang gõ còn nguyên |
| Vai trò chưa gọi | Nói "Vai trò này chưa gọi API này", không so request chưa gửi như thể đã gửi |

Nội dung quá 2 MB thì so 2 MB đầu và nói rõ. 24.000 dòng: chỉ những dòng đang thấy được đọc và vẽ.

## Trang "Đặt tên trên server" trên web (W3): `names.js` + `WebNameDesk`

Cùng luật với hộp "Đặt tên trên server theo nhánh" trong Burp (`NameDraft`, dùng chung cho cả hai). Hộp trong Burp giữ nguyên; khác một chỗ: xóa trắng ô "Tên mới" thì tên theo nhánh trở lại, trước đây ô đứng trống và không ghi.

| Trong hình mẫu | Trên trang |
|---|---|
| Sẽ ghi, Người khác vừa sửa, Không đổi | Giữ nguyên, thêm "Chưa chọn" và "Chưa gợi ý được" để tổng các số luôn bằng số dòng của round |
| Chọn sẵn các dòng chưa có tên | Giữ nguyên. Tên đã có thì không bao giờ tự chọn, kể cả khi mọi dòng đều có tên |
| Bấm vào tên mới để sửa | Bấm, Enter hoặc F2; Enter lưu và xuống dòng dưới, Shift Enter lên dòng trên, Esc bỏ, Delete về tên theo nhánh, phím cách chọn hoặc bỏ chọn |
| Dán từ Excel | Dán một cột vào ô đang sửa thì điền xuống các dòng bên dưới, theo đúng thứ tự đang thấy; cả lần dán là một bước hoàn tác |
| Hoàn tác | Từng bước, tới 100 bước (Ctrl Z). Bản nháp nằm trong Burp nên tải lại trang vẫn còn, mỗi round một bản |
| Ghi tên, hỏi trong Burp | Hộp hỏi hiện từng dòng trong Burp; chưa đồng ý thì chưa ghi gì. Trong lúc ghi có tiến độ và nút Dừng; ghi xong có Hoàn tác lần ghi này, cũng hỏi trước |
| Người khác vừa sửa | Không ghi đè. Bấm "Giữ của họ" hoặc "Ghi của tôi" ngay trên dòng. Tên trên server đổi trong lúc đang nháp cũng vào mục này |
| Kiểu tên | Chọn ngay trên trang, "Luôn dùng kiểu này" có Hoàn tác, "Thêm kiểu tên" mở hộp trong Burp |

Trang chỉ gửi yêu cầu cho extension; token không có trên trang, và phần ghi vẫn chỉ là PATCH đúng field tên. 4.000 dòng: chỉ những dòng đang thấy được vẽ.
