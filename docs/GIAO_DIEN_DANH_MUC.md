# Danh mục giao diện (sinh tự động)

Đi kèm [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md). Sinh bằng `docs/mockups/giao_dien/soi/danh_muc.py` từ code V_16.12, không gõ tay.
File giao diện nào chưa xếp vào màn thì script báo lỗi, nên không sót được màn. Số trong bảng là số dòng trong file.

Tổng: 28 hộp thoại tự dựng, 89 chỗ hỏi hoặc báo (`JOptionPane`), 23 chỗ chọn file, 54 menu, 47 bảng, trong 117 file giao diện.

## S1. Khung chung: thanh trên, thanh trái, thanh trạng thái, tìm nhanh, menu

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `Commands` | 135 |  |  |  |  |  |
| `Help` | 64 |  |  |  |  |  |
| `MainPanel` | 2978 |  | 1724, 1755, 1855, 1902, 2130, 2504, 2931, 2943, 2947, 2951 | 1741, 1771, 1820, 2916 | 1133, 1475, 1558, 1582, 1629, 1662 |  |
| `Shell` | 462 |  |  |  |  |  |
| `SpotlightDialog` | 499 |  |  |  |  |  |
| `kit/Breadcrumb` | 435 |  |  |  | 208 |  |

## S2. Thu thập > Theo nhánh (cây)

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `BranchColorPainter` | 148 |  |  |  |  |  |
| `BranchTree` | 1191 |  |  |  |  |  |
| `Node` | 61 |  |  |  |  |  |
| `TreeColumns` | 310 |  |  |  |  |  |
| `TreeMenus` | 377 |  |  |  | 28 |  |
| `TreeRenderer` | 1353 |  |  |  |  |  |
| `TreeTab` | 1012 |  |  |  | 188, 618 |  |

## S3. Thu thập > Theo thời gian

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `HistoryReportView` | 1843 |  |  |  |  | 201 |
| `HistoryTab` | 168 |  |  |  | 58, 87, 146 |  |

## S4. Thu thập > Bảng API

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiTab` | 2325 |  |  |  | 341, 356, 680, 895, 978, 1091, 1201, 2023, 2108, 2147, 2182, 2201, 2218, 2245 | 149, 151, 152 |
| `BranchTableModel` | 123 |  |  |  |  |  |
| `DupPopup` | 156 |  |  |  | 80 | 55 |
| `GroupTableModel` | 432 |  |  |  |  |  |
| `LineageDialog` | 560 | 123 | 396 |  |  | 200 |
| `ResultTableModel` | 99 |  |  |  |  |  |
| `RoleStripRenderer` | 104 |  |  |  |  |  |

## S5. Phân quyền > Ma trận

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AccessMatrixTab` | 435 |  | 282 |  |  | 49 |

## S6. Phân quyền > Vai trò

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `RoleScopeDialog` | 293 | 77 |  |  |  |  |
| `RolesTab` | 2086 | 912, 1121, 1265 | 1406, 1452, 1477, 1491 | 1398 | 344, 1298, 1332 | 97, 123, 904, 1090, 1243 |

## S7. Hộp việc > Đang chờ

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AutoPushQueue` | 96 |  |  |  |  |  |
| `Inbox` | 192 |  |  |  |  |  |

## S8. Hộp việc > Cần xử lý

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AuditRenderer` | 962 |  |  |  |  |  |
| `AuditRows` | 12 |  |  |  |  |  |
| `AuditTab` | 877 |  | 497 |  | 192, 258, 379, 400, 580, 602, 706, 724 | 118 |

## S9. Hộp việc > Lỗi

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `BugsTab` | 416 |  | 398 |  |  | 46 |

## E1. Dự án > Tổng quan

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ProjectOverview` | 265 |  | 243, 251 |  |  |  |
| `TeamCollabDialog` | 624 | 64 | 138, 246, 258, 267, 310, 334, 353 |  |  | 223, 527 |
| `TeamWizard` | 562 | 55 |  | 448 |  | 158, 319 |
| `TeammateDialog` | 276 | 206 |  |  |  |  |

## E2. Dự án > Danh sách API

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ExcelJump` | 102 |  |  |  |  |  |
| `ExcelPlaceholderDialog` | 711 | 62 | 263, 271, 358, 367, 374, 405, 583, 599 |  | 236, 572 | 128, 308 |
| `ExcelTab` | 891 |  | 491, 506, 514 | 480 | 189, 432 | 77, 79 |
| `PathPatternDialog` | 199 | 50 | 38 |  |  |  |
| `ProjectDialogs` | 1321 | 62 | 371, 1180, 1207 | 649, 1259 |  | 217, 666, 759, 1005, 1036, 1106 |
| `ProjectService` | 444 |  |  |  |  |  |
| `ProjectTab` | 565 |  |  |  | 351, 470, 483 | 54 |

## E3. Dự án > Hỏi đáp

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `QaDialog` | 343 | 86 |  | 193 |  |  |
| `QaTab` | 180 |  | 140 | 165 |  | 36 |

## E4. Dự án > Khách hàng

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ClientRoundsPanel` | 304 |  | 242 | 224 |  | 33 |

## E5. Dự án > Xuất file

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `FamilyTab` | 262 |  | 146 | 227 | 211 | 42 |
| `RoundWorkbook` | 191 |  |  |  |  |  |

## S10. Dự án > Server

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ServerEditor` | 447 |  | 115, 155, 430 |  |  | 239 |
| `ServerTab` | 601 |  | 485 |  | 222 | 153 |
| `TrackingDialog` | 176 |  |  |  |  |  |
| `TrackingService` | 570 |  | 429 |  |  |  |

## S11. Dự án > Đẩy lên server

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AutoPushDialog` | 200 |  | 174 |  |  |  |
| `AutoPushService` | 426 |  |  |  |  |  |
| `LoggerExportDialog` | 283 |  |  |  |  | 170 |
| `LoggerPushDialog` | 79 |  | 53 |  |  |  |
| `PushListPage` | 363 |  |  |  |  | 45 |
| `PushPage` | 102 |  |  |  |  |  |

## S12. Cài đặt

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `SettingsTab` | 1043 |  | 808, 825 |  |  |  |
| `UiDisplayMode` | 100 |  |  |  |  |  |
| `UiPrefs` | 297 |  |  |  |  |  |

## S13. Cài đặt > Nhật ký, tự kiểm tra, báo lỗi

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ClaudeLogDialog` | 222 | 169 |  | 187, 201 |  |  |
| `Diagnostics` | 113 |  |  |  |  |  |
| `LogTab` | 506 |  |  |  | 133, 172 |  |
| `ReportIssueDialog` | 65 | 30 |  |  |  |  |
| `SelfCheckDialog` | 241 |  |  |  |  |  |

## S14. Chặn: hàng chờ, thiết lập, luật

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ActionGuideTabBuilder` | 365 |  |  |  |  |  |
| `ActionLedgerTabBuilder` | 976 | 911 | 842, 853, 856, 870, 873, 885, 908 | 837, 862 | 822 | 151, 931 |
| `ActionMenus` | 393 | 299 | 356 |  |  |  |
| `ActionProtocolAuditTabBuilder` | 419 |  |  |  |  | 135, 284 |
| `ActionWorkbenchDialog` | 1189 | 113 | 441, 709, 711, 723, 725, 941 | 702, 717 |  | 611 |
| `DataProtectionDialog` | 343 |  | 220, 327 |  |  |  |
| `InventoryBoardPanel` | 418 |  | 336, 350, 382, 386 | 368 | 305 | 163 |
| `ProxyFlowDiagram` | 183 |  |  |  |  |  |
| `ProxyGateDialog` | 529 | 51 |  |  |  |  |
| `ProxyInterceptDialog` | 960 | 140 |  |  |  | 344 |
| `burp/ProxyGateHandler` | 400 |  |  |  |  |  |

## S15. Hộp thoại về nhánh

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `LevelsDialog` | 145 | 34 | 58, 67 |  |  |  |
| `NodeEditorDialog` | 536 | 61, 275 |  |  |  |  |
| `NodeTypeManagerDialog` | 355 | 53 | 208, 212, 230, 232, 248, 250, 256, 309 | 224, 238 |  |  |
| `PathPicker` | 101 | 35 |  |  |  |  |
| `RenameBranchDialog` | 246 | 112 |  |  |  |  |
| `TagManagerDialog` | 429 | 56 | 229, 239 |  |  | 112, 180 |
| `kit/IconPickerPanel` | 649 |  |  | 374 |  |  |

## S16. Gửi và soạn request

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `PushDialog` | 174 | 48 |  |  |  |  |
| `RequestComposerDialog` | 802 | 130 | 494, 515 |  |  | 416 |
| `SendMenus` | 114 |  |  |  |  |  |

## S17. Chuột phải trong Burp

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `burp/CloneMenuProvider` | 125 |  | 96 |  |  |  |

## S18. Bản web WCrawl (beta)

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `WebBridge` | 773 |  |  |  |  |  |

## K. Linh kiện dùng chung, không phải màn

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `CheckList` | 176 |  |  |  |  | 49 |
| `ColumnMemory` | 436 |  |  |  | 397 |  |
| `Icons` | 1840 |  |  |  |  |  |
| `Palette` | 99 |  |  |  |  |  |
| `RowsModel` | 63 |  |  |  |  |  |
| `Terms` | 43 |  |  |  |  |  |
| `Ui` | 743 |  |  |  | 683 |  |
| `UiHost` | 32 |  |  |  |  |  |
| `WrapLayout` | 97 |  |  |  |  |  |
| `kit/Card` | 156 |  |  |  |  |  |
| `kit/EmptyState` | 91 |  |  |  |  |  |
| `kit/MethodChipBar` | 298 |  |  |  |  |  |
| `kit/ModernToggleSwitch` | 287 |  |  |  |  |  |
| `kit/Pill` | 327 |  |  |  |  |  |
| `kit/RichHoverCard` | 411 |  |  |  |  |  |
| `kit/SearchField` | 129 |  |  |  |  |  |
| `kit/SectionBorder` | 62 |  |  |  |  |  |
| `kit/SectionHeader` | 73 |  |  |  |  |  |
| `kit/SegmentedToggle` | 317 |  |  |  |  |  |
| `kit/StatCard` | 130 |  |  |  |  |  |
| `kit/StatusDot` | 89 |  |  |  |  |  |
| `kit/StructuredAdviceCard` | 254 |  |  |  |  |  |
| `kit/ThemedTable` | 322 |  |  |  |  |  |
| `kit/ThemedTree` | 197 |  |  |  |  |  |
| `kit/ToastPane` | 238 |  |  |  |  |  |
| `kit/ToolbarGroup` | 105 |  |  |  |  |  |
| `kit/WrappedText` | 142 |  |  |  |  |  |
| `theme/FontManager` | 271 |  |  |  |  |  |
| `theme/Theme` | 625 |  |  |  |  |  |

## Chữ và dấu câu cần sửa

Sinh bằng `docs/mockups/giao_dien/soi/chu.py --list`. Loại nhiều chỗ chỉ ghi số dòng.

6616 chuỗi tiếng Việt trong 166 file

### Lặp từ: 2

- `ui/MainPanel.java:2504` Bạn muốn xóa nhánh nhánh '
- `ui/SpotlightDialog.java:252` Nhánh nhánh · 

### Cách trước dấu câu: 11

- `ui/ActionWorkbenchDialog.java:850` ID cũ phát hiện : 
- `ui/ActionWorkbenchDialog.java:851`    ->   ID mới dự kiến : 
- `ui/ActionWorkbenchDialog.java:855` TRƯỚC : 
- `ui/ActionWorkbenchDialog.java:858` BODY TRƯỚC : 
- `ui/TagManagerDialog.java:121` Chỉ gợi ý ? REFRESH
- `ui/TagManagerDialog.java:320` Chỉ gợi ý ? REFRESH
- `ui/TeamCollabDialog.java:568` Thành viên : 
- `ui/TeamCollabDialog.java:569` Trạng thái : 
- `ui/TeamCollabDialog.java:573` Thành viên : 
- `ui/TeamCollabDialog.java:574` Trạng thái : 
- `ui/TrackingDialog.java:119` Tên header : giá trị. {token} được thay bằng token (vd Authorization : Token {token})

### Thiếu cách sau dấu phẩy: 0


### Dấu cộng hay chữ trong nút thay cho icon: 13

- `ui/ActionLedgerTabBuilder.java:481` + Cho qua luôn (ALLOW)
- `ui/ActionProtocolAuditTabBuilder.java:153` + Chờ duyệt
- `ui/ActionProtocolAuditTabBuilder.java:154` + Giữ lại
- `ui/ActionWorkbenchDialog.java:742` + Thêm & Lưu vào Kho
- `ui/InventoryBoardPanel.java:335` + Tạo Tag mới...
- `ui/MainPanel.java:1690` + Tài khoản web tiếp theo (giữ cây nhánh + Excel)...
- `ui/MainPanel.java:1695` + Workspace trống trong dự án này...
- `ui/ProxyInterceptDialog.java:296` + Chặn nhánh hiện tại
- `ui/ProxyInterceptDialog.java:297` + Chặn API đang chọn
- `ui/RolesTab.java:1299` + Header mới (REPLACE)
- `ui/RolesTab.java:1303` + Trích xuất Token / Cookie từ API đã bắt...
- `ui/TeamCollabDialog.java:485` + Tạo Tag mới
- `ui/TreeMenus.java:178` + Cho API này đi thẳng & Gửi

### Hai dấu cách liền nhau: 35

- `export/Reports.java:212`    /   Tổng số API đã đi qua: 
- `ui/ActionGuideTabBuilder.java:99` [Trình duyệt]  bạn bấm Lưu / Xóa / Duyệt trên web\n
- `ui/ActionGuideTabBuilder.java:109`          v   (API đã lưu vào Cây)\n
- `ui/ActionLedgerTabBuilder.java:570`   /  Khi gửi lại: 
- `ui/ActionWorkbenchDialog.java:851`    ->   ID mới dự kiến : 
- `ui/ActionWorkbenchDialog.java:852` Vị trí sẽ thay  : 
- `ui/ApiTab.java:800`   ·  Nhánh: 
- `ui/BranchTree.java:933`    ·   chưa gọi
- `ui/BranchTree.java:949`    ·   xóa 
- `ui/BranchTree.java:950` )   ·   gặp 
- `ui/BranchTree.java:951`    ·   lần cuối gặp tại 
- `ui/BranchTree.java:968`    ·   đang đặt ở đây
- `ui/BranchTree.java:971`    ·   chuột phải để chuyển sang đây
- `ui/ExcelTab.java:639`    ·   gặp 
- `ui/ExcelTab.java:641`    ·   chỉ giữ 
- `ui/ExcelTab.java:642`    ·   click đúp 1 dòng để mở API
- `ui/ExcelTab.java:678`   ·  Đã copy 
- `ui/ExcelTab.java:679`   ·  Chế độ: 
- `ui/LineageDialog.java:276`   ·  Kéo thả hoặc mở rộng cửa sổ tùy ý · Chọn dòng để xử lý
- `ui/LogTab.java:364` Hệ thống & thao tác   ·   
- `ui/LoggerExportDialog.java:177`   3. Khung Elastic Exporter > Re Push  ->  lên server đúng bản gốc, đúng thời gian gốc.\n
- `ui/MainPanel.java:1666`   ·  đang mở: 
- `ui/PathPatternDialog.java:118`    ·   gộp 
- `ui/RequestComposerDialog.java:233`   /  Chỉnh sửa tự do, chọn vai trò & chế độ Action cho riêng lần gửi này, xem Response tức thì hoặc Lưu đè / T
- `ui/RoleScopeDialog.java:179`  Thứ tự ưu tiên: cờ Enabled toàn bộ  >  nhánh (nhánh sâu hơn thắng)  >  từng API.
- `ui/RoleScopeDialog.java:286`   ·  chỉ áp dụng cho API bắt sau này
- `ui/ServerTab.java:292`    ·   Chưa đặt tên (name trống): 
- `ui/SettingsTab.java:661` Đổi sáng / tối ở Burp: Settings > User interface > Appearance.  Kỹ thuật: 
- `ui/SettingsTab.java:829` \n  nếu \"Gửi riêng\" đang bật thì tắt nó (Gửi riêng cố ý đi ngoài Burp).
- `ui/TeamCollabDialog.java:570` Nhánh UI   : 
- `ui/TeamCollabDialog.java:572` Ghi chú    : 
- `ui/TeamCollabDialog.java:575` Nhánh UI   : 
- `ui/TeamCollabDialog.java:577` Ghi chú    : 
- `ui/TeammateDialog.java:61`    ·   chưa gửi
- `ui/TreeTab.java:774`   ·  Nhánh đang crawl: 

### Dấu chấm than: 8

- `project/ProjectWorkbook.java:171` Cảm ơn quý khách!
- `ui/ActionGuideTabBuilder.java:182` Đã bật Chặn chờ duyệt (POST/PUT/PATCH/DELETE) trên mọi nhánh — hãy bấm nút trên trình duyệt và xem ngay trên C
- `ui/ActionLedgerTabBuilder.java:669` \" — áp dụng tức thì!
- `ui/ApiTab.java:2287`  — request sẽ hiện ngay trên Cây!
- `ui/LoggerPushDialog.java:37` Cho phép cả POST / PUT / PATCH / DELETE (có thể thay đổi dữ liệu thật!)
- `ui/ProxyInterceptDialog.java:249` Xem đầy đủ Nhánh đích, Host, Method và chỉnh Raw HTTP trước khi bấm Gửi lên Server. (Mọi request chờ cũng hiện
- `ui/TeamCollabDialog.java:405` Đã copy mã Apps Script! Dán vào Google Sheet -> Tiện ích mở rộng -> Apps Script -> Deploy Web App.
- `ui/TreeMenus.java:186` Đã thêm ngoại lệ ALLOW & gửi lên Server!

### Gạch dài: 86

- `app/Engine.java`: 1170, 2281, 2287, 2292, 2296, 2298, 2459, 2542
- `burp/ProxyGateHandler.java`: 175
- `model/ApiTagCatalog.java`: 79
- `place/Decisions.java`: 132, 133, 157, 203, 213, 220
- `ui/AccessMatrixTab.java`: 227
- `ui/ActionGuideTabBuilder.java`: 175, 182, 187, 214, 255
- `ui/ActionLedgerTabBuilder.java`: 669
- `ui/ActionMenus.java`: 299
- `ui/ActionWorkbenchDialog.java`: 109, 111, 916, 922
- `ui/ApiTab.java`: 704, 803, 838, 1624, 1967, 2287
- `ui/DataProtectionDialog.java`: 97
- `ui/ExcelPlaceholderDialog.java`: 99, 162, 208, 209
- `ui/InventoryBoardPanel.java`: 316
- `ui/LevelsDialog.java`: 118
- `ui/LineageDialog.java`: 274
- `ui/MainPanel.java`: 867, 1404, 1436, 2117, 2199
- `ui/NodeEditorDialog.java`: 251
- `ui/NodeTypeManagerDialog.java`: 331
- `ui/ProxyGateDialog.java`: 169, 239, 255, 275, 474
- `ui/ProxyInterceptDialog.java`: 140, 273, 284, 364, 551
- `ui/RequestComposerDialog.java`: 128, 230, 297, 372
- `ui/RolesTab.java`: 1718
- `ui/TeamCollabDialog.java`: 176, 205, 295, 356, 462
- `ui/TreeMenus.java`: 123, 171, 222
- `ui/TreeTab.java`: 63, 236, 245, 471, 499, 528, 706, 707, 809, 846
- `ui/kit/IconPickerPanel.java`: 78, 354, 507

### Mũi tên gõ bằng chữ: 68

- `app/Engine.java`: 330, 402, 443, 1863, 2255, 2656, 3315, 3412, 3596, 3618
- `app/HeldGate.java`: 221, 244
- `burp/ProxyGateHandler.java`: 205, 287
- `core/ActionEngine.java`: 32
- `core/ActionPolicyLedger.java`: 50, 773
- `core/DataProtection.java`: 91, 94
- `export/Reports.java`: 250
- `send/SendDispatcher.java`: 202
- `server/NameStyle.java`: 48
- `ui/ActionGuideTabBuilder.java`: 145, 157, 161, 175, 188
- `ui/ActionLedgerTabBuilder.java`: 565
- `ui/ActionMenus.java`: 108
- `ui/ActionWorkbenchDialog.java`: 851, 946
- `ui/ApiTab.java`: 374, 375, 1133, 1134, 2122, 2168, 2169, 2204, 2205, 2206, 2247
- `ui/AutoPushDialog.java`: 143
- `ui/BugsTab.java`: 249, 262
- `ui/ClaudeLogDialog.java`: 43, 137
- `ui/ClientRoundsPanel.java`: 179
- `ui/ExcelTab.java`: 194
- `ui/FamilyTab.java`: 67
- `ui/LoggerExportDialog.java`: 177, 203
- `ui/LoggerPushDialog.java`: 73
- `ui/ProjectDialogs.java`: 607, 611, 672, 936
- `ui/ProxyGateDialog.java`: 100
- `ui/QaTab.java`: 65
- `ui/ServerEditor.java`: 407
- `ui/SettingsTab.java`: 118, 828
- `ui/TeamCollabDialog.java`: 405
- `ui/TeamWizard.java`: 219, 220, 221, 222
- `ui/TreeTab.java`: 621

### Viết hoa cả chữ để nhấn: 56

- `app/Engine.java`: 639, 3257, 3642, 3664
- `app/HeldGate.java`: 59, 136, 138
- `burp/CloneMenuProvider.java`: 106, 110, 115
- `burp/ProxyGateHandler.java`: 146, 206, 218, 250, 295
- `collab/InventoryCatalog.java`: 965
- `core/AccessMatrix.java`: 39
- `core/ActionEngine.java`: 36
- `core/DataProtection.java`: 97
- `core/ProxyGate.java`: 49
- `excel/PlaceholderCatalog.java`: 124
- `place/Decisions.java`: 222
- `project/ProjectWorkbook.java`: 167
- `ui/ApiTab.java`: 2043
- `ui/AutoPushDialog.java`: 34, 65, 159
- `ui/AutoPushService.java`: 92, 122, 124, 177, 311, 336
- `ui/ExcelPlaceholderDialog.java`: 158
- `ui/Help.java`: 12
- `ui/LoggerExportDialog.java`: 174, 176
- `ui/MainPanel.java`: 2131, 2132
- `ui/ProjectOverview.java`: 170
- `ui/ProxyFlowDiagram.java`: 76
- `ui/RequestComposerDialog.java`: 457
- `ui/RoundWorkbook.java`: 36, 115
- `ui/ServerEditor.java`: 141
- `ui/ServerTab.java`: 271, 293, 308, 320, 546, 566
- `ui/SettingsTab.java`: 261
- `ui/TrackingDialog.java`: 122
- `ui/TrackingService.java`: 465
- `ui/TreeMenus.java`: 273

### "Vd", "VD" thay cho "Ví dụ": 35

- `burp/CloneMenuProvider.java:97` Nhập đường dẫn nhánh (VD: Toppage > menu > button \"Search\"):
- `core/DataProtection.java:90` Kho ID cùng họ API: ID từ response 2xx (vd POST /orders tạo 77, GET /orders trả 78)
- `core/DataProtection.java:93` API tạo của cùng họ API (vd POST /orders, tự nhận ra khi crawl), gửi bằng tài khoản crawl
- `excel/PlaceholderCatalog.java:125` Mã phiên ngẫu nhiên (VD: /api/a/{session}/c)
- `project/Columns.java:68` Bao nhiêu tài khoản gọi được (2xx), vd 2/3
- `project/Columns.java:73` Gửi lại theo vai trò: status của từng vai trò, vd 01_Admin 200 · 02_User 403
- `project/SheetDef.java:31` Dòng của Tổng hợp theo bộ lọc (vd còn thiếu của B)
- `ui/ActionWorkbenchDialog.java:839` Hãy mở Chặn & gửi lại từ một API cụ thể (VD: DELETE /api/v1/orders/78) để xem bản xem trước Diff Request.
- `ui/AutoPushDialog.java:75` Vd: POST, PUT, DELETE. Trống = mọi method
- `ui/AutoPushDialog.java:89` (có địa chỉ hoặc tên mẫu, đổi sang dữ liệu bịa: O1.7)
- `ui/ExcelPlaceholderDialog.java:179` Nhập đường dẫn bắt đầu bằng '/' (VD: /api/a/9f8e7d6c/c) để tách đoạn.
- `ui/ExcelPlaceholderDialog.java:321` Tên placeholder (VD: session, tenantId, orderCode)
- `ui/FamilyTab.java:158` Tên tài khoản web mới (vd user, staff, guest):
- `ui/MainPanel.java:1696` Tên workspace mới (tài khoản web, vd staff) trong dự án 
- `ui/MainPanel.java:1787` Tài khoản web đầu tiên bạn crawl (vd system, admin):
- `ui/MainPanel.java:2469` Nhập mã Tag mới (VD: AUTH, PAYMENT, NOISE):
- `ui/ProjectDialogs.java:188` Chọn cột, sắp xếp thứ tự (vd STT, Path, Method...), đổi tên hiển thị. Dùng cho bảng Dự án, 
- `ui/ProjectDialogs.java:1152` Thêm tài khoản web (vd system, staff, guest)
- `ui/ProjectDialogs.java:1195` Chọn tài khoản web cần gộp (vd B · sys)
- `ui/ProxyGateDialog.java:451` (cũng khớp subdomain, vd api.&lt;host>)
- `ui/ProxyInterceptDialog.java:364` Chưa có request nào đang đợi. Bật công tắc đang chặn ở trên (hoặc ghim nhánh/API cần chặn), sau đó thao tác tr
- `ui/QaDialog.java:68` Tiêu đề, vd Đăng nhập bằng tài khoản B
- `ui/RoleScopeDialog.java:138` Lọc nhánh, vd: contact
- `ui/RolesTab.java:1120` Chọn API GET mẫu (VD: /profile, /me) và bấm 'Chạy Ping' để kiểm tra toàn bộ 
- `ui/SettingsTab.java:130` Cho phép path thực tế có thêm tiền tố phía trước (vd /api/v1 + /apt/test)
- `ui/SettingsTab.java:137` Khi xuất Excel: cột POSITION trống ghi theo định dạng copy (vd 200. / > contact > send)
- `ui/SpotlightDialog.java:61` Tìm API, nhánh, vai trò hoặc lệnh (vd: tự đẩy, server, cổng chặn)...
- `ui/TagManagerDialog.java:205` Nhập mã Tag (VD: REFRESH, AUTH, NOISE...).
- `ui/TeamWizard.java:150` Tài khoản web (tài khoản đăng nhập website, vd system, staff)
- `ui/TeamWizard.java:315` Tài khoản web được giao (vd A, hoặc A, C)
- `ui/TrackingDialog.java:109` (có địa chỉ hoặc tên mẫu, đổi sang dữ liệu bịa: O1.7)
- `ui/TrackingDialog.java:119` Tên header : giá trị. {token} được thay bằng token (vd Authorization : Token {token})
- `ui/TrackingDialog.java:126` (có địa chỉ hoặc tên mẫu, đổi sang dữ liệu bịa: O1.7)
- `ui/TrackingDialog.java:137` (có địa chỉ hoặc tên mẫu, đổi sang dữ liệu bịa: O1.7)
- `ui/kit/IconPickerPanel.java:66` Tìm biểu tượng (VD: button, giỏ hàng, bảo mật, api)...
