# Danh mục giao diện (sinh tự động)

Đi kèm [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md). Sinh bằng `docs/mockups/giao_dien/soi/danh_muc.py` từ code V_16.21_beta, không gõ tay.
File giao diện nào chưa xếp vào màn thì script báo lỗi, nên không sót được màn. Số trong bảng là số dòng trong file.

Tổng: 100 hộp thoại, 29 chỗ hỏi hoặc báo, 22 chỗ chọn file, 106 menu, 72 bảng, trong 232 file giao diện.

## S1. Khung chung: thanh trên, thanh trái, thanh trạng thái, tìm nhanh, menu

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `Commands` | 254 |  |  |  |  |  |
| `CompareLine` | 155 |  |  |  |  |  |
| `CrawlRoleButton` | 59 |  |  |  | 35 |  |
| `Help` | 85 |  |  |  |  |  |
| `MainPanel` | 2140 |  | 1030, 1305, 2101, 2113, 2117, 2121 | 971, 2090 | 2006 |  |
| `Reachable` | 194 |  |  |  |  |  |
| `Resume` | 121 |  |  |  |  |  |
| `Shell` | 726 |  |  |  | 243 |  |
| `SpotlightDialog` | 520 |  |  |  |  |  |
| `TopBar` | 367 |  |  |  | 297 |  |
| `TopMenus` | 232 |  |  |  | 33, 59, 92, 139, 205 |  |
| `WorkBar` | 296 |  |  |  |  |  |

## S2. Thu thập > Theo nhánh (cây)

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiMenus` | 258 |  |  |  | 41 |  |
| `BranchColorPainter` | 522 |  |  |  |  |  |
| `BranchTree` | 1417 |  |  |  |  |  |
| `CallPane` | 357 |  |  |  |  | 52 |
| `CallTabs` | 125 |  |  |  |  |  |
| `HistoryPane` | 539 |  | 463 |  | 78, 420 |  |
| `MarkDialog` | 706 | 105 |  |  |  | 574 |
| `MarkDialogs` | 370 | 65, 195, 214 |  |  |  | 68, 260 |
| `MarkField` | 532 |  |  |  |  |  |
| `Node` | 106 |  |  |  |  |  |
| `ReplaceDialog` | 287 | 115 |  |  |  | 116 |
| `TreeColumns` | 443 |  |  |  |  |  |
| `TreeMenus` | 338 |  |  |  | 45, 195 |  |
| `TreeRenderer` | 1621 |  |  |  |  |  |
| `TreeTab` | 907 |  |  |  | 188, 557 |  |
| `VersionsPane` | 119 |  |  |  |  |  |

## S3. Thu thập > Theo thời gian

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `TimePage` | 458 |  |  |  | 89, 306, 366, 427 | 63 |

## S4. Thu thập > Bảng API

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiCells` | 224 |  |  |  |  |  |
| `ApiChips` | 76 |  |  |  |  |  |
| `ApiPane` | 696 |  |  |  | 345 | 75 |
| `ApiPathLine` | 72 |  |  |  |  |  |
| `ApiTab` | 1072 |  |  |  |  | 160 |
| `ApiTabMenus` | 230 |  |  |  | 47, 134, 148, 179, 204 |  |
| `GroupTableModel` | 549 |  |  |  |  |  |
| `RoleStrip` | 40 |  |  |  |  |  |

## S5. Phân quyền > Ma trận

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ComparePane` | 314 |  |  |  |  |  |
| `ExpectedForm` | 237 | 226 |  |  |  | 41 |
| `MatrixFoot` | 174 |  |  |  |  |  |
| `MatrixPage` | 749 |  |  |  | 663, 711, 732 | 70 |

## S6. Phân quyền > Vai trò

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `LoginForm` | 142 |  |  |  |  | 34 |
| `LoginScan` | 62 |  |  |  |  |  |
| `RoleCheck` | 229 | 195 |  |  |  | 38 |
| `RoleDialogs` | 457 | 147, 174, 213, 269, 331 | 404, 441 | 365 |  | 218, 328 |
| `RoleForm` | 489 |  |  |  |  |  |
| `RolesPage` | 981 |  |  |  | 911, 960 | 64 |
| `RuleRows` | 416 |  |  |  | 135 |  |
| `ScopeForm` | 429 | 421 |  |  |  | 50, 51, 52 |

## S7. Hộp việc > Đang chờ

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AutoPushQueue` | 141 |  |  |  | 50 | 33 |
| `Inbox` | 367 |  |  |  |  |  |
| `InboxRow` | 189 |  |  |  |  |  |

## S8. Hộp việc > Cần xử lý

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiChoose` | 111 | 42 |  |  |  |  |
| `AuditRenderer` | 973 |  |  |  |  |  |
| `AuditRows` | 22 |  |  |  |  |  |
| `PlaceForm` | 104 | 80 |  |  |  |  |
| `PlacesPage` | 1252 |  |  |  | 317, 954 | 167 |
| `PlacesSide` | 253 |  |  |  |  |  |

## S9. Hộp việc > Lỗi

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `BugForm` | 129 | 101 |  |  |  |  |
| `BugSide` | 253 |  |  |  | 113, 121 |  |
| `BugsPage` | 565 |  |  |  | 169, 244, 404, 418 | 62 |

## E1. Dự án > Tổng quan

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `HandDialog` | 172 | 58 |  |  |  |  |
| `HandForm` | 113 |  |  |  |  | 27 |
| `OverviewPage` | 814 | 647 |  |  | 668 |  |
| `ProjectService` | 760 |  |  |  |  |  |

## E2. Dự án > Danh sách API

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `BaselineDialog` | 637 | 140 |  | 127 | 533 |  |
| `ExcelJump` | 102 |  |  |  |  |  |
| `ListCells` | 290 |  |  |  |  |  |
| `ListColumnsDialog` | 318 | 60 |  |  | 139 |  |
| `ListFacts` | 117 |  |  |  |  |  |
| `ListPage` | 1337 |  |  |  | 251, 624, 661, 726, 783, 1208, 1220, 1325 |  |
| `ListPaint` | 372 |  |  |  |  |  |
| `ListSide` | 552 |  |  |  |  |  |
| `ListTable` | 936 |  |  |  |  |  |
| `PathRuleForm` | 705 | 688 |  |  | 304, 324, 675 |  |
| `SttDialog` | 509 | 106 | 421 |  |  | 108 |

## E3. Dự án > Hỏi đáp

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `QaClientView` | 123 | 55 |  |  |  |  |
| `QaForm` | 818 |  |  |  | 615, 644, 703 |  |
| `QaPage` | 969 |  |  |  |  |  |
| `QaPictures` | 777 | 718 |  | 237 | 520 |  |
| `Thumbs` | 84 |  |  |  |  |  |

## E4. Dự án > Khách hàng

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ClientDialogs` | 125 | 22, 42, 66, 112 |  |  |  |  |
| `ClientPage` | 1302 |  |  | 1011 | 958 | 132 |

## E5. Dự án > Xuất file

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ExportDesk` | 313 |  |  |  |  |  |
| `ExportFiles` | 709 |  |  |  |  |  |
| `ExportForm` | 542 |  | 534 | 284 | 322, 346 |  |
| `ExportPage` | 1092 |  |  |  | 584, 945 |  |
| `FillDialog` | 144 | 44, 104 |  |  |  |  |
| `FillForm` | 809 |  |  | 323 |  |  |
| `HarForm` | 91 | 77 |  |  |  |  |
| `HereSheets` | 228 |  |  |  |  |  |
| `ReviewColumns` | 366 |  |  |  |  |  |
| `ReviewDialog` | 211 | 51 | 133, 139 |  |  |  |
| `ReviewPane` | 776 |  |  |  | 523, 570, 591, 630, 688 |  |
| `ReviewParts` | 531 | 66, 146, 219, 352, 421 |  |  | 294 | 222, 361 |
| `ReviewTable` | 1470 |  |  |  |  |  |
| `RoundSheets` | 194 |  |  |  |  |  |
| `ServerSheets` | 80 |  |  |  |  |  |
| `SetForm` | 399 |  |  | 241 |  | 45 |
| `SheetTabs` | 136 |  |  |  | 35 |  |

## E6. Dự án > Đối chiếu

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `CompareCards` | 282 |  |  |  |  |  |
| `CompareDialogs` | 380 | 86, 204, 290 |  |  |  | 87, 296 |
| `ComparePage` | 1011 |  |  |  | 917 |  |
| `CompareService` | 350 |  |  |  |  |  |
| `CompareSide` | 352 |  |  |  |  |  |
| `CompareTable` | 608 |  |  |  |  | 50 |

## E7. Dự án > Nhóm, tài khoản, workspace, chép sang máy khác

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AccountAbove` | 53 |  |  |  |  |  |
| `AccountDialogs` | 319 | 68, 230 |  |  | 137 | 77 |
| `Carry` | 480 |  |  |  |  |  |
| `CarryDialogs` | 1228 | 247, 322, 338, 378, 456, 510, 560, 637, 652, 701, 719, 793, 815, 858, 980, 1040, 1106 |  | 218 |  | 833, 943, 986, 1046, 1128 |
| `MergeDialog` | 86 | 48 |  |  |  | 50 |
| `NewProjectForm` | 160 | 152 |  | 114 |  |  |
| `OddDialog` | 117 | 50 |  |  |  |  |
| `OldTeam` | 45 | 28 |  |  |  |  |
| `OldTeamForm` | 979 |  |  | 589, 608 | 247, 248, 346, 360, 378, 431 | 76, 88, 93, 97 |
| `SaveHoldDialog` | 229 | 141, 218 |  |  |  |  |
| `SavesDialog` | 257 | 56, 231 |  |  |  | 35, 57 |
| `TeamDesk` | 368 |  |  |  |  |  |
| `TeamForm` | 914 | 892 |  | 454 |  | 106 |
| `TheirsForm` | 469 | 460 |  |  |  | 56 |
| `WorkspacesForm` | 422 | 414 |  | 273 | 190 | 67 |

## S10. Dự án > Server

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ServerDialogs` | 437 | 54, 127, 266, 375 |  |  |  | 55, 128, 267, 352 |
| `ServerEditor` | 215 | 189 |  |  |  |  |
| `ServerFacts` | 337 |  |  |  |  |  |
| `ServerPage` | 1272 |  |  |  | 252, 1169, 1183, 1207 | 167 |
| `ServerSide` | 579 |  |  |  | 272 |  |
| `ServerWrites` | 306 |  |  |  |  |  |
| `TrackingDialog` | 154 | 125 |  |  |  |  |
| `TrackingService` | 853 |  | 668 |  |  |  |

## S11. Dự án > Đẩy lên server

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AutoPushDialog` | 139 | 107 |  |  |  |  |
| `AutoPushService` | 744 |  |  |  |  |  |
| `LoggerExportDialog` | 186 | 157 |  |  |  |  |
| `PushForm` | 296 | 278 |  |  |  | 51 |
| `PushListPage` | 685 |  |  |  | 406, 424 | 83 |
| `PushLook` | 127 |  |  |  |  |  |
| `PushPage` | 51 |  |  |  |  |  |

## S12. Cài đặt

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `Setting` | 219 |  |  |  |  |  |
| `SettingLines` | 297 |  |  |  |  |  |
| `SettingRow` | 398 |  |  |  |  |  |
| `SettingsPage` | 927 |  |  |  | 541 |  |
| `UiDisplayMode` | 93 |  |  |  |  |  |
| `UiPrefs` | 253 |  |  |  |  |  |

## S13. Cài đặt > Nhật ký, tự kiểm tra, báo lỗi

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `CheckPage` | 334 |  |  |  |  |  |
| `Diagnostics` | 113 |  |  |  |  |  |
| `IssueForm` | 72 | 56 |  |  |  |  |
| `LogPage` | 595 |  |  |  | 521, 552 | 74 |
| `LogReport` | 154 |  |  |  |  |  |
| `ReportPage` | 217 | 209 |  |  |  |  |

## S14. Chặn: hàng chờ, thiết lập, luật

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ActionGuideTabBuilder` | 365 |  |  |  |  |  |
| `ActionLedgerTabBuilder` | 976 | 911 | 842, 853, 856, 870, 873, 885, 908 | 837, 862 | 822 | 151, 931 |
| `ActionMenus` | 147 |  |  |  | 31 |  |
| `ActionProtocolAuditTabBuilder` | 419 |  |  |  |  | 135, 284 |
| `ActionWorkbenchDialog` | 1189 | 114 | 442, 709, 711, 723, 725, 941 | 702, 717 |  | 611 |
| `DataProtectionDialog` | 338 |  | 215, 322 |  |  |  |
| `ProxyFlowDiagram` | 183 |  |  |  |  |  |
| `ProxyGateDialog` | 529 | 51 |  |  |  |  |
| `ProxyInterceptDialog` | 943 | 136 |  |  |  | 340 |
| `burp/ProxyGateHandler` | 388 |  |  |  |  |  |

## S15. Hộp thoại về nhánh

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiPick` | 133 | 47 |  |  |  | 48 |
| `BranchDelete` | 114 | 65 |  |  |  |  |
| `BranchForm` | 354 | 309 |  |  | 163 |  |
| `BranchPicker` | 625 | 153 |  |  |  |  |
| `BranchTicks` | 251 |  |  |  |  |  |
| `CopiesForm` | 418 | 400 |  |  | 355 | 48 |
| `IconForm` | 349 |  |  | 315 |  |  |
| `KindsForm` | 457 | 442 |  | 351 | 367 |  |
| `MoveForm` | 250 | 225 |  | 97 |  |  |
| `PathBox` | 92 |  |  |  |  |  |
| `TagForm` | 720 | 702 |  |  | 599, 681 | 96 |

## S16. Gửi và soạn request

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ComposerForm` | 880 | 460, 856 |  |  | 387, 426, 439, 720 | 95 |
| `RestoreOkForm` | 73 | 66 |  |  |  | 23 |
| `SendForm` | 449 | 432 |  |  |  | 59, 224 |
| `SendMenus` | 106 |  |  |  |  |  |
| `SiteSend` | 130 |  |  |  |  |  |
| `SwapIdForm` | 416 | 407 |  |  |  | 57, 89 |

## S17. Chuột phải trong Burp

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `BurpMenu` | 100 |  |  |  | 34 |  |
| `burp/CloneMenuProvider` | 85 |  |  |  |  |  |

## S18. Bản web WCrawl (beta)

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `NameDraft` | 105 |  |  |  |  |  |
| `WebBridge` | 301 |  |  |  |  |  |
| `WebCompare` | 385 |  |  |  |  |  |
| `WebNameDesk` | 383 |  |  |  |  |  |
| `WebReads` | 572 |  |  |  |  |  |
| `WebSheet` | 1291 |  |  |  |  |  |
| `WebSheets` | 228 |  |  |  |  |  |

## K. Linh kiện dùng chung, không phải màn

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `Ask` | 476 | 223 |  |  |  |  |
| `BackSteps` | 69 |  |  |  |  |  |
| `CardStack` | 166 |  |  |  |  |  |
| `CellPaint` | 178 |  |  |  |  |  |
| `ClusterMenu` | 523 |  |  |  |  |  |
| `ColumnMemory` | 477 |  |  |  | 438 |  |
| `DayPicker` | 183 |  |  |  | 30 |  |
| `DialogFrame` | 594 | 90 |  |  |  |  |
| `GroupTable` | 930 |  |  |  |  | 127, 242 |
| `Icons` | 1935 |  |  |  |  |  |
| `Notes` | 50 |  |  |  |  |  |
| `OneEnter` | 52 |  |  |  |  |  |
| `PageRow` | 62 |  |  |  |  |  |
| `RowsModel` | 50 |  |  |  |  |  |
| `SideLine` | 93 |  |  |  |  |  |
| `SidePane` | 278 |  |  |  |  |  |
| `SideSplit` | 120 |  |  |  |  |  |
| `TickLine` | 182 |  |  |  | 41 |  |
| `TickTable` | 589 |  |  |  |  | 90 |
| `Ui` | 800 |  |  |  | 705 |  |
| `UiHost` | 32 |  |  |  |  |  |
| `WindowHabits` | 273 |  |  |  |  |  |
| `WrapLayout` | 102 |  |  |  |  |  |
| `kit/BarButton` | 327 |  |  |  |  |  |
| `kit/BarGroup` | 270 |  |  |  |  |  |
| `kit/Card` | 139 |  |  |  |  |  |
| `kit/Drawn` | 30 |  |  |  |  |  |
| `kit/EdgeCard` | 79 |  |  |  |  |  |
| `kit/EmptyState` | 208 |  |  |  |  |  |
| `kit/FilterChip` | 167 |  |  |  |  |  |
| `kit/LinkButton` | 86 |  |  |  |  |  |
| `kit/MethodChipBar` | 298 |  |  |  |  |  |
| `kit/ModernToggleSwitch` | 293 |  |  |  |  |  |
| `kit/OneRow` | 271 |  |  |  |  |  |
| `kit/PathLine` | 359 |  |  |  |  |  |
| `kit/PickGrid` | 286 |  |  |  |  |  |
| `kit/Pill` | 277 |  |  |  |  |  |
| `kit/RichHoverCard` | 408 |  |  |  |  |  |
| `kit/SearchField` | 143 |  |  |  |  |  |
| `kit/SectionHeader` | 63 |  |  |  |  |  |
| `kit/SegmentedToggle` | 345 |  |  |  |  |  |
| `kit/ThemedTable` | 322 |  |  |  |  |  |
| `kit/ThemedTree` | 436 |  |  |  |  |  |
| `kit/ToastPane` | 266 |  |  |  |  |  |
| `kit/ToolbarGroup` | 83 |  |  |  |  |  |
| `kit/WrappedText` | 171 |  |  |  |  |  |
| `theme/FontManager` | 270 |  |  |  |  |  |
| `theme/Theme` | 671 |  |  |  |  |  |

## Chữ và dấu câu cần sửa

Sinh bằng `docs/mockups/giao_dien/soi/chu.py --list`. Loại nhiều chỗ chỉ ghi số dòng.

11599 chuỗi tiếng Việt trong 333 file

### Lặp từ: 0


### Cách trước dấu câu: 0


### Thiếu cách sau dấu phẩy: 0


### Dấu cộng hay chữ trong nút thay cho icon: 0


### Hai dấu cách liền nhau: 2

- `ui/ActionGuideTabBuilder.java:99` [Trình duyệt]  bạn bấm Lưu / Xóa / Duyệt trên web\n
- `ui/ActionGuideTabBuilder.java:109`          v   (API đã lưu vào Cây)\n

### Dấu chấm than: 1

- `ui/ProxyInterceptDialog.java:245` Xem đầy đủ Nhánh đích, Host, Method và chỉnh Raw HTTP trước khi bấm Gửi tới site. (Mọi request chờ cũng hiện t

### Gạch dài: 0


### Mũi tên gõ bằng chữ: 0


### Viết hoa cả chữ để nhấn: 0


### "Vd", "VD" thay cho "Ví dụ": 0
