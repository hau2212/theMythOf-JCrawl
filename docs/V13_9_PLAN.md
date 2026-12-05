# Plan V_13.9: thiết kế lại toàn bộ giao diện + Server tracking + Logger++ (ĐÃ DUYỆT, đang làm)

> Mục tiêu: **đầy đủ và bao phủ** (không mất chức năng nào) nhưng **tối giản và hiện đại**: nhìn vào là biết đang ở đâu, việc gì
> cần làm, bấm vào đâu. Sẵn sàng đập lớp giao diện ra xây lại; **lõi xử lý (Engine, cổng chặn, gửi theo vai trò, Excel, server)
> giữ nguyên**, chỉ thay lớp hiển thị.
>
> Ảnh mẫu bên dưới là **bản vẽ mục tiêu** (dựng bằng HTML với đúng font của JCrawl: Be Vietnam Pro + JetBrains Mono), chưa phải
> code. Nguồn ảnh mẫu: `docs/mockups/v139/` (chạy lại được).

![Thu thập - mục tiêu](images/v139-crawl.png)

Phiên bản: lớp giao diện xây lại là đổi kiến trúc nên **12 -> 13**, giữ số phụ: **V_13.9**.

---

## 0. Tóm tắt trong 6 dòng

1. **9 tab + tab con 3 tầng -> 5 khu vực** ở thanh dọc bên trái: Thu thập, Phân quyền, Hộp việc, Dự án, Cài đặt.
2. **Đầu trang 2 tầng ~20 ô -> 1 dòng**: dự án, trạng thái Bắt, Cổng chặn, nhánh đang crawl, ô tìm / lệnh (Ctrl+K), chuông Hộp việc.
3. **Cây + API gộp thành "Thu thập"**: danh sách bên trái, **chi tiết bên phải** (không còn 3 tầng chồng dọc).
4. **Màu chỉ để báo trạng thái**: 1 màu nhấn (cam Burp) cho nút chính; đỏ / vàng / xanh chỉ khi có chuyện; bình thường thì im lặng.
5. **Mọi việc đang chờ bạn ở 1 chỗ: Hộp việc** (chờ duyệt, API mới chờ xếp chỗ, server chưa có, lỗi đang mở, xung đột, khách trả lời).
6. **Ctrl+K làm được mọi thao tác**: thanh công cụ chỉ giữ tối đa 5 nút, phần còn lại ở "..." và Ctrl+K.

---

## 1. Hiện trạng: vì sao rối

Chụp từ bản V_12.9 (dữ liệu mẫu):

![Tab API hiện tại](images/v139-hien-tai-api.png)

![Các tab hiện tại](images/v139-hien-tai-cac-tab.png)

| # | Vấn đề | Thấy ở đâu |
|---|---|---|
| 1 | Đầu trang **2 tầng, ~20 nút / ô**, nhiều chữ bị cắt ("Ord...", "Chi...", "De..."), 6 nút **chỉ có icon** không tên | Mọi tab |
| 2 | **9 tab, tab con tới 3 tầng**: Excel 4 tab con, Server 6, Cần xử lý 4, Cài đặt 2; hộp "Chặn & gửi lại" thêm 5 tab + 3 tab con. Nghiên cứu khuyên **tối đa 2 tầng** | Excel, Server, Cần xử lý, Chặn & gửi lại |
| 3 | **Một thứ ở nhiều chỗ**: cây ở cả tab Cây và tab API; "việc cần xử lý" rải ở Cần xử lý, Server > Cần xử lý, Hàng chờ chặn, Lỗi; "Xuất" ở 4 tab | Cây / API / Cần xử lý / Server / Lỗi |
| 4 | **Màu mang quá nhiều nghĩa**: màu nhánh, màu method, màu vai trò, màu mức lỗi, màu chip đếm, cam nút chính. Không còn biết màu nào là "có chuyện" | Cây, API, Phân quyền |
| 5 | **Chip có viền ở mọi dòng** ("4/11 cần xem", "6 chờ", "1 đã xóa", "2/2 gọi được"): trạng thái bình thường nổi bật như bất thường | Cây, API |
| 6 | Thanh công cụ **7-10 nút**, nhiều nút có menu thả; không rõ nút nào là chính | API, Cây, Lỗi, Phân quyền |
| 7 | Tab API **3 tầng chồng dọc** (danh sách / kết quả vai trò / request-response): chi tiết bị đẩy xuống, phải cuộn | API |
| 8 | **Bảng trống không hướng dẫn** (Lỗi, Cần xử lý, Server khi chưa cấu hình) | Lỗi, Server |
| 9 | Cài đặt **1 trang dài 2 cột ~60 ô**, nâng cao trộn với cơ bản, nhãn dài | Cài đặt |
| 10 | Ma trận phân quyền: mỗi ô "Chưa rõ 200" lặp lại, **tín hiệu thật bị chìm** | Phân quyền |
| 11 | Giao diện của Burp khác bản xem trước (thụt lề, viền): V_12.8 vẽ dải màu đè lên mũi tên cây (đã sửa ở V_12.9) | Cây trong Burp |

---

## 2. Nghiên cứu: nguồn và 10 nguyên tắc rút ra

Nguồn đã đọc:
- NN/g: [Progressive disclosure](https://www.nngroup.com/articles/progressive-disclosure/) (tách tính năng chính / phụ, **không quá 2 tầng**).
- [UX Collective: Designing for information density](https://uxdesign.cc/designing-for-information-density-69775165a18e).
- Linear: [How we redesigned the Linear UI](https://linear.app/blog/how-we-redesigned-the-linear-ui), [changelog 2024-03-20](https://linear.app/changelog/2024-03-20-new-linear-ui),
  [UI refresh 2026-03-12](https://linear.app/changelog/2026-03-12-ui-refresh) (giảm nhiễu, dày thông tin mà không ngợp, "đừng tranh sự chú ý khi chưa có lý do").
- JetBrains: [New UI](https://www.jetbrains.com/help/idea/new-ui.html) (thanh công cụ gọn, icon mới, **Compact Mode** giảm chiều cao / khoảng cách: cùng là Swing như JCrawl).
- IBM Carbon: [Data table style](https://carbondesignsystem.com/components/data-table/style) / [usage](https://carbondesignsystem.com/components/data-table/usage/)
  (hàng 24 / 32 / 40 / 48 px, **tối đa 5 hành động trên thanh công cụ**, thanh thao tác hàng loạt chỉ hiện khi chọn dòng),
  [Tree view](https://carbondesignsystem.com/components/tree-view/usage/).
- GitHub Primer: [Tree view guidelines](https://primer.style/product/components/tree-view/guidelines) (thụt lề theo cấp, giữ trạng thái mở của nhánh con, cây quá sâu thì bắt đầu từ nhánh sâu hơn).
- Master-detail: [Microsoft list/details](https://learn.microsoft.com/windows/apps/design/controls/list-details),
  [Eclipse forms master/details](https://help.eclipse.org/latest/topic/org.eclipse.platform.doc.isv/guide/forms_master_details.htm),
  [SAP master-detail](https://www.sap.com/design-system/hcm/patterns/structure-and-layout/master-detail/usage).
- Màu theo nghĩa: [SAP Fiori semantic colors](https://www.sap.com/design-system/fiori-design-web/v1-136/foundations/best-practices/ui-elements/how-to-use-semantic-colors),
  [Apple HIG color](https://developer.apple.com/design/human-interface-guidelines/color), [Microsoft color](https://learn.microsoft.com/en-ie/Windows/Win32/uxguide/vis-color).
- Command palette: [Retool](https://retool.com/blog/designing-the-command-palette), [Superhuman](https://blog.superhuman.com/how-to-build-a-remarkable-command-palette/),
  [W3C combobox pattern](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/).
- Burp: hướng dẫn UI + accessibility trong repo kỹ năng (`burp-ui-development.md`, `accessibility.md`): không làm việc chậm trên EDT,
  icon phải có tên, **không báo trạng thái chỉ bằng màu**, cây / bảng giữ phím tắt chuẩn.

| # | Nguyên tắc | Áp dụng vào JCrawl |
|---|---|---|
| 1 | **Một màu nhấn**, màu ngữ nghĩa chỉ cho trạng thái, luôn kèm chữ / icon | Cam Burp = nút chính + mục đang chọn. Đỏ = lỗi, vàng = cần xem / chờ, xanh lá = ổn (chỉ trong chi tiết), xanh dương = thông tin |
| 2 | **Bình thường thì im lặng** | Bỏ chip "2/2 gọi được", "ổn"; chỉ hiện cột "Cần chú ý" khi có chuyện |
| 3 | **Tiết lộ dần, tối đa 2 tầng** | 5 khu vực -> 1 tầng chuyển nhanh (segmented) bên trong. Không còn tab con trong tab con |
| 4 | **Master-detail** | Danh sách trái, chi tiết phải (đổi được: dưới) |
| 5 | **≤ 5 hành động / thanh công cụ** + "..." + thanh thao tác hàng loạt khi chọn nhiều | Mọi khu vực |
| 6 | **Mật độ có chủ đích** | 2 chế độ: Gọn (hàng 24 px) / Thoáng (28 px), như Compact Mode của IntelliJ |
| 7 | **Bàn phím trước, nút vẫn nhìn thấy** | Ctrl+K mọi lệnh, Alt+1..5 khu vực, phím tắt in trong menu / tooltip |
| 8 | **Cây rõ cấp** | Thụt lề đều, đường dẫn cấp 1 px, giữ trạng thái mở nhánh con, "Tập trung" bắt đầu từ nhánh sâu |
| 9 | **Trạng thái rỗng có hướng dẫn** | 1 câu giải thích + 1 nút chính (vd "Bật Bắt") |
| 10 | **Một chức năng, một nhà** | Mỗi việc có đúng 1 nơi; nơi khác chỉ là lối tắt mở tới đó |

---

## 3. Kiến trúc mới: 5 khu vực

![Khung chung](images/v139-crawl-dark.png)

```
┌ Đầu trang (1 dòng) ─────────────────────────────────────────────────────────────────────────────┐
│ JCrawl · Dự án/Workspace ▾ · [Tắt|Bắt|Bắt + tự gửi] · Cổng chặn: ... · Đang crawl: A › B ▾ · Tìm/lệnh Ctrl K · Hộp việc (6) · ... │
├──────┬──────────────────────────────────────────────────────────────────────────────────────────┤
│ Thu  │ Tiêu đề khu vực · chuyển nhanh (segmented) · bộ lọc nhanh ·············· ≤ 5 nút · nút chính│
│ thập │──────────────────────────────────────────────┬───────────────────────────────────────────│
│ Phân │ Danh sách / cây / bảng                       │ Chi tiết của mục đang chọn                │
│ quyền│                                              │ (tab: Tổng quan · Vai trò · Request ·     │
│ Hộp  │                                              │  Response · Lịch sử)                      │
│ việc │                                              │                                           │
│ Dự án│                                              │                                           │
│ Cài  │                                              │                                           │
│ đặt  │                                              │                                           │
├──────┴──────────────────────────────────────────────┴───────────────────────────────────────────┤
│ Thanh trạng thái: Bắt · số API · hàng đợi gửi · đường gửi (qua Burp / gửi riêng) · server round · workspace · phiên bản│
└──────────────────────────────────────────────────────────────────────────────────────────────────┘
```

### 3.1 Bảng đối chiếu: mọi chỗ cũ đi đâu (không mất chức năng)

| Hiện tại (V_12.9) | Chỗ mới (V_13.9) |
|---|---|
| Tab **Cây** (theo nhánh / theo thời gian) | **Thu thập** > Cây / Theo thời gian |
| Tab **API** (bảng kiểu Burp history + cây nhánh + danh sách nhánh) | **Thu thập** > Danh sách (cột Nhánh lọc được); cây trái là chung |
| Tab API: kết quả vai trò (bảng giữa), Request / Response (dưới) | **Thu thập** > chi tiết bên phải: tab Vai trò, Request, Response |
| Tab **Phân quyền** | **Phân quyền** > Ma trận |
| Tab **Lỗi** | **Phân quyền** > Lỗi (lỗi đang mở cũng hiện trong **Hộp việc**) |
| Tab **Vai trò** (token / cookie / JWT) | **Phân quyền** > Vai trò |
| Tab **Excel** > Tổng quan | **Dự án** > Tổng quan |
| Tab Excel > Danh sách API | **Dự án** > Danh sách API (Excel) |
| Tab Excel > Hỏi đáp & Khách hàng | **Dự án** > Khách hàng & Q&A (khách trả lời chờ nhận -> **Hộp việc**) |
| Tab Excel > Báo cáo & Xuất; nút Xuất ở Lỗi / Phân quyền / Server | **Dự án** > Xuất (1 chỗ cho mọi kiểu xuất: Excel, JSON, HAR, Logger++, báo cáo) |
| Tab **Cần xử lý** > Chờ xác nhận / Giữ chỗ / Lần bắt trùng | **Hộp việc** > API mới chờ xếp chỗ / Giữ chỗ / Lần bắt trùng |
| Tab Cần xử lý > Lịch sử chỗ | **Thu thập** > chi tiết API > Lịch sử (và Cài đặt > Nhật ký) |
| Tab **Server** > Tổng quan / Danh sách / Theo nhánh / Đối chiếu / Thay đổi | **Dự án** > Server round (1 bảng + bộ lọc thay vì 5 tab con) |
| Tab Server > Cần xử lý | **Hộp việc** > Server: chưa có trên server |
| Tab **Cài đặt** > Cấu hình | **Cài đặt** (danh mục bên trái + ô tìm) |
| Tab Cài đặt > Hoạt động (nhật ký) | **Cài đặt** > Nhật ký (mở nhanh từ thanh trạng thái) |
| Hộp **Hàng chờ Chặn** (ProxyInterceptDialog) | **Hộp việc** > Chờ duyệt (sửa request ngay trong chi tiết) |
| Hộp **Chặn & gửi lại** (Chế độ, Luật, Kiểm tra, ID & 200, Hướng dẫn) | **Cài đặt** > Cổng chặn và Gửi lại API thao tác (cho cả dự án); chi tiết API > "Luật cho API này" (cho 1 API) |
| Hộp **Cổng chặn Proxy** (ProxyGateDialog) | **Cài đặt** > Cổng chặn; nút pill "Cổng chặn" trên đầu trang mở thẳng tới đó |
| Đầu trang: Tắt / Bật bắt; Không gửi / Tự gửi | 1 nút chọn 3 trạng thái: **Tắt / Bắt / Bắt + tự gửi** |
| Đầu trang: breadcrumb nhánh, «, ▾, + | "Đang crawl: A › B ▾" (menu: chọn nhánh, nhánh mới, quay lại nhánh trước) |
| Đầu trang: chip "API 11 · 6 nhánh", "Xử lý 6", hàng đợi gửi, chip Gửi riêng | Thanh trạng thái (số API, hàng đợi, đường gửi); chuông **Hộp việc** có số; "Gửi riêng" bật thì hiện pill vàng trên đầu trang |
| Đầu trang: nút tìm (Spotlight), cột, cài đặt nhanh, tách cửa sổ, menu dự án "De...", thu gọn | Ô **Tìm / lệnh (Ctrl+K)**; menu **...** (tách cửa sổ, mật độ, hướng dẫn, báo lỗi); **Dự án / Workspace ▾** |
| Thanh công cụ API: Gửi API, Tùy chọn gửi, Chặn & gửi lại, Repeater, Nhánh, Tập trung, Công cụ, Bố cục, Tìm, Lọc | Nút chính **Gửi** (theo mục chọn) + ≤ 4 nút; phần còn lại ở "..." / chuột phải / Ctrl+K |
| 24 hộp thoại | Còn ~10 hộp thoại 3 cỡ (S / M / L); phần lớn chuyển thành trang trong khu vực tương ứng |

### 3.2 Phím tắt

| Phím | Việc |
|---|---|
| Alt+1 .. Alt+5 | Thu thập, Phân quyền, Hộp việc, Dự án, Cài đặt |
| Ctrl+K | Tìm API / nhánh / cài đặt và chạy mọi lệnh |
| Ctrl+Enter | Gửi mục đang chọn (API hoặc nhánh) |
| J / K, Enter | Hộp việc: xuống / lên, chạy hành động chính |
| Ctrl+F | Lọc danh sách đang xem |
| Esc | Đóng chi tiết / hộp thoại / bỏ chọn |

---

## 4. Hệ thống thiết kế (dùng chung cho mọi màn hình)

### 4.1 Màu (token, sáng / tối lấy nền theo Burp)

| Token | Sáng | Tối | Dùng cho |
|---|---|---|---|
| Nền / bề mặt / bề mặt 2 | theo Burp / #F7F7F8 / #EFEFF1 | theo Burp / #26282B / #2E3034 | Nền, thanh dọc, ô chọn nhanh |
| Viền / viền đậm | #E4E4E7 / #D4D4D8 | #393B40 / #4A4D53 | Đường chia, viền nút |
| Chữ / phụ / mờ | #18181B / #71717A / #A1A1AA | #DFE1E5 / #9AA0A6 / #6F737A | 3 mức chữ, không hơn |
| **Nhấn (cam Burp)** | #E8590C | #F97316 | Nút chính, mục đang chọn, tab đang mở. **Không dùng cho trạng thái** |
| Đỏ / vàng / xanh lá / xanh dương | #B91C1C / #B45309 / #15803D / #1D4ED8 | #F87171 / #FBBF24 / #4ADE80 / #60A5FA | Chỉ trạng thái: lỗi / cần xem, chờ / ổn / thông tin. **Luôn kèm chữ** |
| Màu nhánh (12) | bảng V_12.8 | như trên | **Chỉ dải 3 px** bên trái dòng, không tô chữ, không chip |

Quy ước: method **không còn ô màu**: GET / HEAD chữ mờ, POST / PUT / PATCH / DELETE chữ cam đậm (biết ngay đâu là API thao tác).
Status 2xx chữ thường, 4xx / 5xx chữ đỏ. Kết quả vai trò: ô nhỏ xanh nhạt (gọi được) / đỏ (bị chặn) / xám (chưa gửi).

### 4.2 Chữ, khoảng cách, kích thước

- Chữ: Be Vietnam Pro 12.5 (thân), 11.5 (phụ, tiêu đề cột), 15 semibold (tiêu đề khu vực); JetBrains Mono 12 cho path / request.
- Lưới 4 px; đệm 8 / 12 / 16. Đầu trang 44, thanh công cụ 44, hàng 24 (Gọn) / 28 (Thoáng), tiêu đề bảng = chiều cao hàng, thanh trạng thái 26.
- Bo góc: nút / ô 7 px, thẻ 10 px, hộp thoại 12 px. Viền 1 px; bóng chỉ cho lớp nổi (Ctrl+K, menu, toast).
- Icon: 1 bộ nét 1.6 px, cỡ 14 / 16 / 20. Nút chỉ có icon luôn có tooltip + tên cho trình đọc màn hình.
- Chuyển động ≤ 150 ms, tắt được (giữ tùy chọn "Hiệu ứng" hiện có).

### 4.3 Bộ thành phần (ui/kit, dùng lại ở mọi nơi)

| Thành phần | Quy tắc |
|---|---|
| Button | 4 kiểu: chính (cam, tối đa 1 / vùng), phụ (viền), trong suốt, nguy hiểm (đỏ, chỉ cho xóa) |
| Segmented | Chuyển giữa các chế độ xem cùng 1 khu vực (thay tab con) |
| FilterChip | Bộ lọc nhanh bật / tắt; nét đứt khi tắt, nền khi bật |
| Tag | Nhãn trạng thái nhỏ, nền nhạt, **không viền**; chỉ khi có ý nghĩa |
| Counter | Số đếm dạng chữ mờ ("11 API"), không chip |
| TreeTable row | Dải màu nhánh 3 px · thụt lề · tên · số đếm mờ · cột "Cần chú ý" chỉ khi có chuyện |
| Inspector | Tiêu đề (method + path) · nhãn · 1-2 nút · tab · nội dung |
| Callout | Khung nhận xét ok / thông tin / cảnh báo / lỗi, 1-2 câu |
| EmptyState | Icon · 1 câu · 1 nút chính (+ 1 nút phụ) |
| Form row | Nhãn + 1 dòng giải thích bên trái, ô nhập bên phải; nhóm "Nâng cao (n)" thu gọn |
| CommandPalette | Ô tìm + nhóm kết quả (Lệnh, API, Nhánh, Cài đặt) + phím tắt |
| Toast | Thông báo ngắn góc dưới, có "Hoàn tác" khi xóa / chuyển |
| Dialog | 3 cỡ S (420) / M (640) / L (900); đầu · thân cuộn · chân nút phải |

---

## 5. Từng khu vực

### 5.1 Thu thập (Cây + API gộp lại)

![Thu thập](images/v139-crawl.png)

- **Thanh công cụ**: Cây / Danh sách / Theo thời gian · bộ lọc nhanh: *Cần chú ý*, *Chờ duyệt*, *+ Bộ lọc* (Lỗi, Chưa lên server,
  Excel dòng, Method, Vai trò...) · Mở hết · Nhánh mới · nút chính **Gửi** (đổi chữ theo mục chọn: "Gửi API 3" / "Gửi nhánh Orders").
- **Cây**: dòng nhánh = tên + số API (mờ) + "Cần chú ý" (chỉ khi có: "4 cần xem", "2 chờ duyệt", "1 lỗi"). Bỏ các chip "2/2 gọi được",
  "1 đã xóa" (xem trong chi tiết). Request đang chờ duyệt hiện ngay trong nhánh, chữ vàng "Chờ duyệt".
- **Chi tiết bên phải** (đổi được: dưới / ẩn): tiêu đề method + path; nhãn (API 3, Excel dòng 201, đánh giá); tab
  **Tổng quan** (nhánh, Excel, tag, ghi chú, Q&A, server), **Vai trò** (kết luận 1 câu + danh sách vai trò), **Request** (sửa được),
  **Response**, **Lịch sử** (lần gửi, chỗ cũ, lần bắt trùng).
- **Chọn nhiều dòng** -> thanh thao tác hàng loạt thay thanh công cụ: Gửi · Gửi riêng · Chuyển nhánh · Gắn tag · Xóa · Bỏ chọn.
- **Chuột phải** gọn còn ≤ 12 mục, chia 3 nhóm (Gửi · Sắp xếp · Khác); mục ít dùng ở Ctrl+K.
- **Trống**: "Chưa có API nào" + Bật Bắt / Nạp Excel / Mở dự án khác.

![Trống](images/v139-empty.png)

### 5.2 Phân quyền (Ma trận · Lỗi · Vai trò)

![Phân quyền](images/v139-matrix.png)

- Ma trận chỉ **làm nổi ô bất thường** ("200 !" đỏ: gọi được nhưng không được phép); ô đúng mong đợi là dấu mờ.
  Bộ lọc mặc định **Chỉ hiện bất thường**. Bấm ô -> so response vai trò đó với vai trò được phép -> đánh dấu Lỗi / Đúng.
- Lỗi: danh sách + thống kê theo mức độ (như tab Lỗi hiện tại), xuất ở Dự án > Xuất.
- Vai trò: danh sách tài khoản test, token / cookie / JWT, hết hạn (như tab Vai trò hiện tại, sắp xếp lại theo khung chi tiết phải).

### 5.3 Hộp việc (mọi thứ đang chờ bạn)

![Hộp việc](images/v139-inbox.png)

- Nhóm: **Chờ duyệt** (có đồng hồ còn bao lâu) · **API mới chờ xếp chỗ** · Giữ chỗ · Lần bắt trùng · **Server: chưa có** ·
  **Lỗi đang mở** · Xung đột làm chung · Khách trả lời chờ nhận.
- Mỗi dòng có **1 nút hành động chính** (Gửi lên server, Đặt vào đây, Gửi qua Burp, Mở...). Chi tiết bên phải cho phép sửa
  request rồi gửi / gửi riêng / giữ lại / hủy.
- Số trên chuông đầu trang = tổng việc. Phím J / K / Enter để xử lý nhanh không cần chuột.

### 5.4 Dự án (Tổng quan · Danh sách API · Khách hàng & Q&A · Server round · Xuất)

![Dự án](images/v139-project.png)

- Tổng quan dạng thẻ: tiến độ crawl so với Excel, server round, việc cần làm, nhóm, lỗi, nhật ký nhóm.
- Server round: **1 bảng** + bộ lọc (Đã lên / Chưa lên / Chỉ có trên server / Thay đổi) thay cho 5 tab con.
- **Xuất**: 1 trang cho mọi kiểu xuất (Excel dự án, Excel round, báo cáo lỗi, JSON, HAR, đẩy Logger++, sao lưu).

### 5.5 Cài đặt

![Cài đặt](images/v139-settings.png)

- Danh mục trái: Bắt API · Trùng lặp & vị trí · Gửi request · **Cổng chặn** · File Excel · Repeater & Copy · Server tracking ·
  Làm chung · Giao diện (mật độ, màu nhánh, font) · Workspace · Nhật ký.
- Ô tìm lọc ngay mọi cài đặt (giữ tính năng tìm hiện có). Mỗi dòng: tên + 1 câu giải thích + ô nhập. "Nâng cao (n)" thu gọn.
- Tự lưu (như hiện tại), hiện "Đã lưu" ở góc.

### 5.6 Ctrl+K: tìm và chạy lệnh

![Ctrl+K](images/v139-palette.png)

- Mở rộng `SpotlightDialog` hiện có (đang tìm API / nhánh / vai trò) thành bảng lệnh: **mọi nút trong giao diện đều có ở đây**,
  kèm phím tắt. Nhóm: Lệnh · API · Nhánh · Cài đặt. Esc đóng, Enter chạy.

### 5.7 Đầu trang và thanh trạng thái

- Đầu trang 1 dòng, không chữ bị cắt ở màn 1280 px (có test). Khi hẹp: breadcrumb rút gọn giữa ("Toppage › ... › Chi tiết").
- "Gửi riêng" đang bật -> pill vàng "Gửi riêng: Logger++ không thấy" trên đầu trang (không thể quên).
- Thanh trạng thái: bấm "Hàng đợi" để hủy, bấm "Gửi qua Burp" để mở Kiểm tra Logger++, bấm phiên bản để mở Nhật ký.

---

## 6. Làm thế nào (giữ đúng logic)

- **Không đụng lõi**: `app/Engine`, `core/*`, `burp/*`, `project/*`, `server/*`, `excel/*` giữ nguyên. Chỉ thay `ui/*`.
- Khung mới: `ui/shell` (AppShell, NavRail, HeaderBar, StatusBar, CommandPalette, Inbox model), thêm thành phần vào `ui/kit`,
  token màu vào `ui/theme/Theme` (vẫn lấy nền theo Burp, vẫn qua `ThemeContrastTest`).
- Mỗi khu vực là 1 class trong `ui/sections/` dùng lại các bảng / model hiện có (GroupTableModel, BranchTree, AccessMatrix...) rồi thay dần.
- **Theo giai đoạn, mỗi giai đoạn 1 bản phát hành, test xanh, chụp ảnh trước / sau, thử trong Burp thật**:

| Giai đoạn | Nội dung | Phiên bản |
|---|---|---|
| P1 | Khung mới (đầu trang 1 dòng, thanh dọc 5 khu vực, thanh trạng thái), token màu, bộ thành phần, Ctrl+K có lệnh. Các tab cũ **tạm đặt vào** khu vực mới (không mất gì) | V_13.9 |
| P2 | Thu thập: gộp Cây + API, chi tiết bên phải, bộ lọc nhanh, thanh hàng loạt, cây mới (bỏ chip thừa) | V_13.10 |
| P3 | Hộp việc: gom chờ duyệt, xếp chỗ, giữ chỗ, trùng, server, lỗi, xung đột, khách trả lời | V_13.11 |
| P4 | Phân quyền (ma trận chỉ bất thường, Lỗi, Vai trò), Dự án (thẻ, server 1 bảng, Xuất 1 chỗ), Cài đặt (danh mục) | V_13.12 |
| P5 | Gom 24 hộp thoại còn ~10 theo 3 cỡ, chuột phải gọn, trạng thái rỗng, phím tắt, accessibility, tài liệu | V_13.13 |

- Test: cập nhật test UI đang dựa vào tên / vị trí tab (Alt+1..9, `UiSmokeTest`...); thêm test:
  mọi chức năng cũ có lối vào (bảng 3.1 thành danh sách lệnh trong Ctrl+K), đầu trang không bị cắt ở 1280 px, đi hết các khu vực
  bằng bàn phím, ảnh chụp sáng / tối và giả lập giao diện Burp (`-DsimulateBurp`).

---

## 7. Rủi ro

| Rủi ro | Cách giảm |
|---|---|
| Giao diện Burp khác bản xem trước (như lỗi dải màu V_12.8) | Không vẽ vào vùng của Burp (thụt lề, mũi tên); mỗi giai đoạn thử trong Burp thật trước khi phát hành |
| Quen tay chỗ cũ | Tuần đầu: mở chỗ cũ (Alt+số cũ) thì hiện gợi ý "Tab X giờ ở Y"; Ctrl+K tìm được theo tên tab cũ |
| Khối lượng lớn (~41.000 dòng UI) | Chia 5 giai đoạn, mỗi giai đoạn chạy được và phát hành riêng |
| Mất chức năng khi gộp | Bảng 3.1 thành test: mỗi dòng cũ phải có lệnh / nút ở chỗ mới |

---

## 8. Cần bạn trả lời

1. **Làm theo 5 giai đoạn** (mỗi giai đoạn 1 bản, dùng được ngay) hay **làm 1 lần** rồi mới phát hành?
2. **Thanh dọc bên trái (5 khu vực)** như ảnh, hay vẫn **tab ngang trên cùng** (5 tab)?
3. **Gộp tab Cây và tab API** thành "Thu thập" (1 cây, đổi chế độ xem): đồng ý?
4. **Chi tiết bên phải** (mặc định) hay **ở dưới** như tab API bây giờ?
5. Mật độ mặc định: **Gọn (hàng 24 px)** hay **Thoáng (28 px)**?
6. Có cần nút **"Giao diện cũ"** trong 1-2 bản đầu để quay lại khi chưa quen không?
7. Có màn hình / thao tác nào bạn dùng nhiều nhất mà ảnh mẫu chưa thể hiện đúng không (để ưu tiên làm trước)?

---

## 9. Đã chốt (trả lời của bạn + mặc định mình chọn)

| Câu | Chốt |
|---|---|
| Làm theo giai đoạn hay 1 lần | Gộp thành plan lớn, **làm luôn theo các giai đoạn** ở mục 6, mỗi giai đoạn chạy được |
| Thanh dọc trái / tab ngang | Thanh dọc trái 5 khu vực (mặc định của plan) |
| Gộp Cây + API | Gộp thành Thu thập |
| Chi tiết bên phải / dưới | Bên phải (đổi được: dưới / ẩn) |
| Mật độ | Gọn (hàng 24 px), đổi được trong Giao diện |
| Nút "Giao diện cũ" | Không: ở P1 các tab cũ đặt nguyên trong khu vực mới nên không mất gì |

### Quy tắc bắt buộc (cho mọi plan)
1. **JCrawl không thêm bất cứ thứ gì vào request** gửi tới web đang test. Cấm 100%. => "Bảo vệ round" (header `X-JCrawl-Skip`) **đã tắt hẳn** (`Engine.guardUpload` trả nguyên request).
2. Đẩy bản gốc **không gửi lại** tới web.
3. Server tracking: chỉ `GET` và `PATCH` các trường `name`, `note`, `owner`. **Không PUT, không DELETE.**
4. Token không ghi ra file / log / Excel / Sheet, gọi server không qua Burp.

---

## 10. Server tracking trong giao diện mới (gộp từ plan V_12.10)

Đã biết từ DevTools của bạn: `PATCH .../round/{round}/path/{id}/` body `{"name": ...}` hoặc `{"note": ...}`; item có `owner`, `status`
(Todo / Doing / Reviewed...), `note`, `es_requests`; `GET .../round/{round}/status/` đếm theo trạng thái. Web vào tracking qua proxy
công ty `10.16.32.14:8080`.

**Lõi đã làm** (`server/TrackingClient.update` / `status`, `server/NameStyle`, có test `V139ServerCoreTest`):
chỉ cho `name` / `note` / `owner`, ID item phải là ID trơn, đúng host, không theo chuyển hướng, chỉ HTTPS.

### 10.1 Chỗ thao tác (giao diện mới)
| Chỗ | Việc |
|---|---|
| **Dự án > Server round** (bảng item) | Nhấp đúp ô **Tên / Ghi chú / Người phụ trách** để sửa -> **hỏi xác nhận** -> đẩy lên ngay. Chọn nhiều -> "Đặt tên theo nhánh" |
| **Thu thập** > chi tiết API > tab Tổng quan > khung Server | Tên trên server, ghi chú, người phụ trách, trạng thái, số lần gọi; nút **Đặt tên theo nhánh này** |
| **Chuột phải nhánh trên cây** | "Đặt tên trên server cho các API trong nhánh..." |
| **Hộp việc** > nhóm "Server: chưa đặt tên" | Item trống tên có gợi ý tên từ nhánh, 1 nút **Đặt tên** |
| Thanh trạng thái + thẻ Dự án | `Round 4903 · Todo 718 · Doing 98 · Reviewed 274` (đọc `status/`) |

### 10.2 Kiểu đặt tên (đa dạng)
- **Mặc định: Chuẩn JCrawl** (đúng đường dẫn nhánh). Có sẵn: Giống server (Toppage -> Home Page), Bỏ cấp gốc, Chỉ cấp cuối, 2 cấp cuối,
  STT Excel + đường dẫn.
- **Tự tạo**: dấu nối, đổi tên gốc, đổi chữ (vd `button` -> `Click button`), chữ trước / sau với `{method}` `{stt}` `{account}` `{leaf}`,
  độ dài tối đa. Lưu theo dự án.
- **Lấy nguyên tên đã đặt trên cây** (path nhánh) hoặc **tự gõ**.
- **Đối chiếu**: cột "Khớp nhánh?" so tên server với nhánh JCrawl bỏ qua khác biệt dấu cách / dấu nối / hoa thường
  (`Home Page > A >B` = `home page>A > B`); lọc "Tên khác nhánh".

### 10.3 Hỏi trước (theo yêu cầu)
- **Mọi lần ghi** (tên, ghi chú, người phụ trách) hiện hộp xác nhận: item, trường, **giá trị cũ -> mới**.
- Item **của người khác** (owner / user không phải bạn): hộp xác nhận có cảnh báo riêng.
- Đọc lại item ngay trước khi ghi; ai đó vừa đổi thì hỏi lại. **Hoàn tác** = ghi lại giá trị cũ. Mọi lần ghi vào Nhật ký + nhật ký nhóm.
- Người phụ trách: `PATCH {"owner": ...}` theo cùng mẫu với note; **lần đầu dùng sẽ kiểm tra lại** bằng cách đọc item sau khi ghi.

---

## 11. Đưa bản gốc sang Logger++ (đẩy request + response đã xảy ra)

Đã kiểm chứng trong file Logger++ của bạn và file mẫu `LoggerPlusPlus.json`:
- **Import Json** đọc mảng `{Entry, Request, Response}`; lấy `Request.AsBase64`, `Response.AsBase64`, `Request.Time`, `Response.Time`,
  `Entry.Exported`, `Entry.Tool`; thời gian theo mẫu `MMM d, yyyy, h:mm:ss a`. Không tự đẩy, nhưng **giữ cờ Exported**.
- **Re Push** đẩy mọi dòng **chưa xuất**.
- Lõi đã làm: `export/LoggerPlusPlusJson` ghi đúng định dạng đó, `Exported = false`, thời gian gốc (có test).

| Chỗ | Việc |
|---|---|
| **Burp > Proxy history / Logger / Target / Repeater**: chọn dòng -> chuột phải | **JCrawl: Đưa bản gốc sang Logger++** |
| **Thu thập**: chuột phải API | **Đưa bản gốc sang Logger++** (bản lúc bắt, ưu tiên bản 2xx đầu tiên) |

JCrawl: kiểm tra status (không phải 2xx thì cảnh báo), đối chiếu round, ghi file vào thư mục dự án, hiện 3 bước
(**Logger++ > Options > Import Json** -> kiểm tra cột Exported -> **Re Push**), rồi tự lấy lại round để xác nhận. Không gửi gì tới web.
Lưu ý trên hộp hướng dẫn: Re Push đẩy **mọi** dòng chưa xuất, kể cả dòng khác.

---

## 12. Ghi chú: "Gửi lên Server" ở V_11.8 không thấy trong Logger++
- Bản V_11.8 còn lỗi đã sửa ở **V_12.8 / V_12.9** (hết giờ chờ bị hủy âm thầm, thẻ cũ báo "đã gửi" khi chưa gửi). Cập nhật lên V_12.9.
- Trong Logger++ > Options > Log From: **In scope items only** đang tích. Request JCrawl gửi là tool **Extensions**;
  host web phải nằm trong **Burp Target scope**, nếu không Logger++ bỏ qua. Kiểm tra Target > Scope có host đó.
- Log From đang tích Repeater và Extender (đúng). Proxy không tích: nếu chọn "trả về Proxy Burp tự gửi" thì Logger++ không ghi.
