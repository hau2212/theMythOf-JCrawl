# Danh mục giao diện (sinh tự động)

Đi kèm [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md). Sinh bằng `docs/mockups/giao_dien/soi/danh_muc.py` từ code V_16.23_beta, không gõ tay.
File giao diện nào chưa xếp vào màn thì script báo lỗi, nên không sót được màn. Số trong bảng là số dòng trong file.

Tổng: 101 hộp thoại, 15 chỗ hỏi hoặc báo, 20 chỗ chọn file, 121 menu, 69 bảng, trong 254 file giao diện.

## S1. Khung chung: thanh trên, thanh trái, thanh trạng thái, tìm nhanh, menu

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `Commands` | 261 |  |  |  |  |  |
| `CompareLine` | 155 |  |  |  |  |  |
| `CrawlRoleButton` | 59 |  |  |  | 35 |  |
| `Help` | 103 |  |  |  |  |  |
| `LookPanel` | 172 |  |  |  | 34 |  |
| `MainPanel` | 2137 |  | 1014, 1297, 2089, 2101, 2105, 2109 | 955, 2078 | 1994 |  |
| `PageTools` | 107 |  |  |  |  |  |
| `Reachable` | 207 |  |  |  |  |  |
| `Resume` | 121 |  |  |  |  |  |
| `Shell` | 726 |  |  |  | 243 |  |
| `SpotlightDialog` | 520 |  |  |  |  |  |
| `TopBar` | 536 |  |  |  | 104, 470 |  |
| `TopMenus` | 232 |  |  |  | 33, 59, 92, 139, 205 |  |

## S2. Thu thập > Theo nhánh (cây)

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiBlank` | 54 |  |  |  |  |  |
| `ApiMenus` | 258 |  |  |  | 41 |  |
| `BranchColorPainter` | 468 |  |  |  |  |  |
| `BranchHead` | 155 |  |  |  |  |  |
| `BranchSide` | 379 |  |  |  | 337 |  |
| `BranchTree` | 1675 |  |  |  |  |  |
| `CallBar` | 201 |  |  |  | 175 |  |
| `CallPane` | 527 |  |  |  |  | 66 |
| `CallTabs` | 125 |  |  |  |  |  |
| `DiffView` | 911 |  |  |  | 710 |  |
| `HistoryPane` | 542 |  | 466 |  | 78, 423 |  |
| `MarkDialog` | 706 | 105 |  |  |  | 574 |
| `MarkDialogs` | 370 | 65, 195, 214 |  |  |  | 68, 260 |
| `MarkField` | 532 |  |  |  |  |  |
| `MessagePair` | 120 |  |  |  |  |  |
| `Node` | 115 |  |  |  |  |  |
| `ReplaceDialog` | 287 | 115 |  |  |  | 116 |
| `TreeColumns` | 429 |  |  |  |  |  |
| `TreeMenus` | 321 |  |  |  | 45, 188 |  |
| `TreeRenderer` | 921 |  |  |  |  |  |
| `TreeTab` | 834 |  |  |  | 502 |  |
| `VersionsPane` | 121 |  |  |  |  |  |

## S3. Thu thập > Theo thời gian

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `TimePage` | 465 |  |  |  | 89, 302, 362, 432 | 63 |

## S4. Thu thập > Bảng API

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiCells` | 241 |  |  |  |  |  |
| `ApiChips` | 76 |  |  |  |  |  |
| `ApiPane` | 649 |  |  |  |  | 71 |
| `ApiPathLine` | 72 |  |  |  |  |  |
| `ApiTab` | 922 |  |  |  |  | 131 |
| `ApiTabMenus` | 228 |  |  |  | 48, 135, 149, 177, 202 |  |
| `GroupTableModel` | 549 |  |  |  |  |  |
| `RoleStrip` | 40 |  |  |  |  |  |

## S5. Phân quyền > Ma trận

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ComparePane` | 252 |  |  |  |  |  |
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
| `RuleRows` | 417 |  |  |  | 136 |  |
| `ScopeForm` | 429 | 421 |  |  |  | 50, 51, 52 |

## S7. Hộp việc > Đang chờ

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `AutoPushQueue` | 141 |  |  |  | 50 | 33 |
| `HeldBar` | 68 |  |  |  |  |  |
| `Inbox` | 372 |  |  |  |  |  |
| `InboxRow` | 189 |  |  |  |  |  |

## S8. Hộp việc > Cần xử lý

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ApiChoose` | 117 | 48 |  |  |  |  |
| `AuditRenderer` | 910 |  |  |  |  |  |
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
| `ListPaint` | 346 |  |  |  |  |  |
| `ListSide` | 552 |  |  |  |  |  |
| `ListTable` | 929 |  |  |  |  |  |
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
| `ClientPage` | 1319 |  |  | 1028 | 975 | 132 |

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
| `ReviewTable` | 1469 |  |  |  |  |  |
| `RoundSheets` | 194 |  |  |  |  |  |
| `ServerSheets` | 80 |  |  |  |  |  |
| `SetForm` | 418 |  |  | 246 |  | 45 |
| `SheetTabs` | 136 |  |  |  | 35 |  |

## E6. Dự án > Đối chiếu

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `CompareCards` | 282 |  |  |  |  |  |
| `CompareDialogs` | 380 | 86, 204, 290 |  |  |  | 87, 296 |
| `ComparePage` | 1011 |  |  |  | 917 |  |
| `CompareService` | 350 |  |  |  |  |  |
| `CompareSide` | 352 |  |  |  |  |  |
| `CompareTable` | 596 |  |  |  |  | 50 |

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
| `TrackingDialog` | 184 | 155 |  |  |  |  |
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
| `Setting` | 277 |  |  |  |  |  |
| `SettingLines` | 382 |  |  |  |  |  |
| `SettingRow` | 435 |  |  |  |  |  |
| `SettingsPage` | 978 |  |  |  | 576 |  |
| `UiDisplayMode` | 93 |  |  |  |  |  |
| `UiPrefs` | 217 |  |  |  |  |  |

## S13. Cài đặt > Nhật ký, tự kiểm tra, báo lỗi

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `CheckPage` | 334 |  |  |  |  |  |
| `Diagnostics` | 113 |  |  |  |  |  |
| `IssueForm` | 72 | 56 |  |  |  |  |
| `LogPage` | 595 |  |  |  | 521, 552 | 74 |
| `LogReport` | 155 |  |  |  |  |  |
| `ReportPage` | 217 | 209 |  |  |  |  |

## S14. Chặn: hàng chờ, thiết lập, luật

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `ActionMenus` | 176 |  |  |  | 31 |  |
| `GateBoard` | 292 | 280 |  |  | 76, 210 | 97 |
| `GateLines` | 764 |  |  |  | 699 |  |
| `GateList` | 393 |  | 361 | 348 | 272, 294 |  |
| `GateLogForm` | 99 |  |  |  |  |  |
| `GateRuleForm` | 486 | 477 |  |  |  |  |
| `GateTryForm` | 132 |  |  |  | 42 |  |
| `GateWords` | 101 |  |  |  |  |  |
| `HeldSend` | 135 |  |  |  |  |  |
| `IdsForm` | 507 | 123 |  | 489 | 344, 454 | 94 |
| `ListLine` | 172 |  |  |  |  | 46 |
| `QueueList` | 300 |  |  |  |  |  |
| `QueuePane` | 485 |  |  |  | 458 |  |
| `QueueWindow` | 142 | 80 |  |  |  |  |
| `ResendForm` | 372 | 100 |  |  | 302 |  |
| `ResendList` | 275 |  |  |  | 194, 205, 231 |  |
| `TypedViewer` | 38 |  |  |  |  |  |
| `burp/ProxyGateHandler` | 404 |  |  |  |  |  |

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
| `ComposerForm` | 876 | 460, 852 |  |  | 387, 426, 439, 716 | 95 |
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
| `WebReads` | 575 |  |  |  |  |  |
| `WebSheet` | 1291 |  |  |  |  |  |
| `WebSheets` | 228 |  |  |  |  |  |

## K. Linh kiện dùng chung, không phải màn

| File | Số dòng | Hộp thoại | Hỏi, báo | Chọn file | Menu | Bảng |
|---|---|---|---|---|---|---|
| `Ask` | 472 | 223 |  |  |  |  |
| `BackSteps` | 69 |  |  |  |  |  |
| `CardStack` | 166 |  |  |  |  |  |
| `CellPaint` | 211 |  |  |  |  |  |
| `ClusterMenu` | 523 |  |  |  |  |  |
| `ColumnMemory` | 477 |  |  |  | 438 |  |
| `DayPicker` | 183 |  |  |  | 30 |  |
| `DialogFrame` | 594 | 90 |  |  |  |  |
| `Glyphs` | 220 |  |  |  |  |  |
| `GroupTable` | 1022 |  |  |  |  | 158, 360 |
| `HeadPaint` | 140 |  |  |  |  |  |
| `Icons` | 1490 |  |  |  |  |  |
| `Notes` | 50 |  |  |  |  |  |
| `OneEnter` | 52 |  |  |  |  |  |
| `PathPaint` | 160 |  |  |  |  |  |
| `RowSize` | 168 |  |  |  |  |  |
| `RowsModel` | 50 |  |  |  |  |  |
| `SideLine` | 93 |  |  |  |  |  |
| `SidePane` | 278 |  |  |  |  |  |
| `SideSplit` | 120 |  |  |  |  |  |
| `TickLine` | 182 |  |  |  | 41 |  |
| `TickTable` | 640 |  |  |  |  | 117 |
| `Ui` | 792 |  |  |  | 697 |  |
| `UiHost` | 32 |  |  |  |  |  |
| `WindowHabits` | 273 |  |  |  |  |  |
| `WrapLayout` | 102 |  |  |  |  |  |
| `kit/BarButton` | 344 |  |  |  |  |  |
| `kit/BarGroup` | 323 |  |  |  |  |  |
| `kit/Card` | 139 |  |  |  |  |  |
| `kit/Drawn` | 30 |  |  |  |  |  |
| `kit/EdgeCard` | 79 |  |  |  |  |  |
| `kit/EmptyState` | 208 |  |  |  |  |  |
| `kit/FilterChip` | 168 |  |  |  |  |  |
| `kit/FocusRing` | 49 |  |  |  |  |  |
| `kit/KeepRow` | 62 |  |  |  |  |  |
| `kit/LinkButton` | 87 |  |  |  |  |  |
| `kit/ModernToggleSwitch` | 293 |  |  |  |  |  |
| `kit/OneRow` | 271 |  |  |  |  |  |
| `kit/PathLine` | 396 |  |  |  |  |  |
| `kit/PickGrid` | 286 |  |  |  |  |  |
| `kit/Pill` | 269 |  |  |  |  |  |
| `kit/RichHoverCard` | 408 |  |  |  |  |  |
| `kit/SearchField` | 150 |  |  |  |  |  |
| `kit/SectionHeader` | 63 |  |  |  |  |  |
| `kit/SegmentedToggle` | 354 |  |  |  |  |  |
| `kit/Sentence` | 192 |  |  |  |  |  |
| `kit/Slide` | 106 |  |  |  |  |  |
| `kit/ThemedTable` | 382 |  |  |  |  |  |
| `kit/ThemedTree` | 534 |  |  |  |  |  |
| `kit/ToastPane` | 266 |  |  |  |  |  |
| `kit/ToolbarGroup` | 83 |  |  |  |  |  |
| `kit/WrappedText` | 171 |  |  |  |  |  |
| `theme/FontManager` | 270 |  |  |  |  |  |
| `theme/Theme` | 678 |  |  |  |  |  |

## Chữ và dấu câu cần sửa

Sinh bằng `docs/mockups/giao_dien/soi/chu.py --list`. Loại nhiều chỗ chỉ ghi số dòng.

11689 chuỗi tiếng Việt trong 354 file

### Lặp từ: 0


### Cách trước dấu câu: 0


### Thiếu cách sau dấu phẩy: 0


### Dấu cộng hay chữ trong nút thay cho icon: 0


### Hai dấu cách liền nhau: 0


### Dấu chấm than: 0


### Gạch dài: 0


### Mũi tên gõ bằng chữ: 0


### Viết hoa cả chữ để nhấn: 0


### "Vd", "VD" thay cho "Ví dụ": 0
