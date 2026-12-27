# Chuẩn mà JCrawl theo (từ V_12.8)

Nguồn: 3 repo đã đọc (chỉ đọc, không chạy code trong đó):

- `PortSwigger/extension-template-project`: `CLAUDE.md`, `docs/bapp-store-requirements.md` (12 tiêu chí BApp Store),
  `docs/development-best-practices.md`;
- `PortSwigger/burp-extensions-montoya-api-examples`: cách viết handler Proxy / HTTP, menu chuột phải, lưu trữ;
- `helGayhub233/burp-expansion-skills` (repo cộng đồng, chỉ tham khảo): luồng EDT, test Montoya bằng "seam" và
  `java.lang.reflect.Proxy`, không dùng `burp.api.montoya.internal`.

Mỗi dòng dưới đây có test giữ nó (chạy trong `./gradlew build`), để lần sửa sau không lỡ phá.

## 1. Đối chiếu 12 tiêu chí BApp Store

| # | Tiêu chí | JCrawl làm thế nào | Test giữ nó |
|---|---|---|---|
| 3 | An toàn | Nội dung HTTP là dữ liệu không tin cậy; token server tracking không ghi ra file / log / export; test chỉ dùng dữ liệu giả | `V117ServerTest` |
| 4 | Đủ thư viện | Jar tự chứa mọi thứ trừ Montoya (Burp cung cấp) | `verifyJar` (Gradle), `V128StandardsTest` |
| 5 | Dùng luồng riêng | Không gửi HTTP / ghi đĩa / dựng Excel trên EDT hay trong handler Proxy; gửi "Gửi lên Server" chạy ở `JCrawl-held-send`, luồng Proxy chờ tối đa 60 giây; xuất Excel round và "Mở Excel tại dòng" chạy nền (V_12.8). Lỗi ở luồng nền được bắt và ghi vào Nhật ký / Errors của Burp | `V128GateTest` |
| 6 | Gỡ sạch | `registerUnloadingHandler`: thả mọi request đang chờ, đóng `ProxyGateHandler`, `MainPanel`, `Engine`. Mọi luồng tên `JCrawl-...` | `ExtensionLoadTest` (không còn luồng JCrawl sau khi gỡ), `V128StandardsTest` (mọi luồng có tên) |
| 7 | Dùng mạng của Burp | Mọi lần gửi tới web đang test đi qua `MontoyaBridge` (`api.http().sendRequest`), trừ 3 ngoại lệ ở mục 2 | `V128StandardsTest.burpNetworkingGoesThroughOnePlace` |
| 9 | Dự án lớn | Không giữ đối tượng Montoya lâu dài: chỉ giữ byte của request / response, lưu ra đĩa theo workspace | (thiết kế) |
| 10 | Cửa sổ con thuộc Burp | Hộp thoại lấy chủ là cửa sổ chứa tab JCrawl (`Ui.ownerWindow(root)`), menu chuột phải dùng `swingUtils().suiteFrame()` | (thiết kế) |
| 11 | Dùng artifact Montoya | `compileOnly 'net.portswigger.burp.extensions:montoya-api:2026.7'` qua Gradle | `V128StandardsTest` |

Tiêu chí 1, 2, 8, 12: chức năng riêng, tên rõ, không cần mạng ngoài để chạy, không có chức năng AI.

## 2. Ngoại lệ có chủ đích

| Ngoại lệ | Vì sao | Giới hạn |
|---|---|---|
| "Hỏi tôi trước": luồng Proxy **đứng chờ** người dùng bấm Gửi / Hủy | Đây chính là chức năng: request hành động không được tới server khi chưa duyệt | Chờ tối đa `Cài đặt > Chặn > Chờ duyệt tối đa` (mặc định 10 phút). Hết giờ: **không gửi**, request được giữ trên cây (V_12.8, trước đây bị hủy không báo) |
| "Gửi riêng" (`DirectHttp`) đi thẳng, không qua Burp | Người dùng chọn để Logger / Logger++ **không** ghi lần gửi đó | Chỉ khi bật "Gửi riêng" hoặc bấm nút "Gửi riêng"; Nhật ký ghi rõ "gửi riêng (Logger++ KHÔNG thấy)" |
| Gọi server tracking (`TrackingClient`) và Google Sheet không qua Burp | Không để Logger++ ghi lại token; không trộn request quản lý vào dữ liệu đang test | Token chỉ gửi tới đúng host đã cấu hình, không theo chuyển hướng; có ô proxy riêng nếu mạng công ty bắt buộc |

## 3. Cách viết code (rút từ repo kỹ năng)

- `Extension.initialize()` chỉ **lắp ráp**: tạo Engine, dựng UI trên EDT, đăng ký từng handler là một class riêng.
- Các hàm tĩnh của Montoya (`ProxyRequestReceivedAction.drop()`, `HttpRequest.httpRequest(...)`) cần Burp đang chạy,
  nên đi qua một "seam" (`ProxyGateHandler.Actions`); test dùng bản giả bằng `java.lang.reflect.Proxy`.
- Không bao giờ dùng `burp.api.montoya.internal` (kể cả trong test).
- 4 tầng test: luật thuần (`core`, ví dụ `BranchColors`), hợp đồng adapter (`V128GateTest`), khói lắp ráp
  (`ExtensionLoadTest` nạp `Extension` với MontoyaApi giả), khói trong Burp thật (làm tay trước khi phát hành).
- Test có giới hạn thời gian mang dấu `@Speed`: `./gradlew build` chạy chúng sau cùng, một mình, lần lượt (`speedTest`). Đo khi 3 JVM khác
  đang chạy là đo cả những JVM đó: máy của GitHub từng báo lỗi 3 test như vậy (V_16.22).
- UI: chỉ dùng token màu của `Theme`, không ký hiệu / emoji trong mã nguồn, chữ tiếng Việt theo `Terms`.
- Độ cao dòng, độ thụt, đường kẻ của cây và bảng đặt qua `RowSize`, `ThemedTree.rowHeight`, `ThemedTable.rowHeight`, `gridLines`. Các hàm `set...` của Swing là
  của bên ngoài (giao diện Burp) và bị bỏ qua: V_16.22 vỡ cây trong Burp thật vì hai bên dùng chung một hàm. `V1623ForeignThemeTest` ép mọi thứ một giao diện lạ
  làm được lên mọi cây và mọi bảng.
- Hai trang có cùng một phần thì dùng cùng một class (`BranchSide`, `BranchHead`, `CallBar`, `HeldBar`, `MessagePair`, `ComparePane`, `HeadPaint`), không chép lại.

## 4. Kiểm tra trong Burp thật trước khi phát hành

1. Nạp jar, xem dòng "loaded" trong Output, tab JCrawl hiện ra.
2. Bật "Hỏi tôi trước" cho 1 API POST, thao tác trên web: request hiện trên cây và trong Hàng chờ.
3. Bấm "Gửi": Nhật ký có "Đang gửi ..." rồi "Đã gửi tới site ... qua Burp ...: HTTP xxx";
   Logger++ có dòng tool Extensions; trình duyệt nhận đúng response.
4. Đặt "Chờ duyệt tối đa" = 1 phút, để 1 request chờ quá giờ: Nhật ký có "Hết giờ chờ", request nằm trên cây
   (chưa gửi); bấm Gửi trong Hàng chờ còn mở: "gửi muộn", Logger++ thấy.
5. Gỡ extension (bỏ tích Loaded): không còn luồng `JCrawl-...` (Burp > Extensions > Output không báo lỗi).
