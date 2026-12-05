# V_15.11_beta: WCrawl, bản giao diện web (beta)

Nền: V_14.11. Đổi kiến trúc (thêm một máy chủ web nội bộ bên trong extension), nên theo `VERSIONING.md` tăng MAJOR,
giữ MINOR: **V_15.11_beta** (kênh `beta`, GitHub đánh dấu pre-release). Bản Swing trong Burp vẫn giữ nguyên, bản web
chạy song song và chỉ dành cho kênh beta.

## Mục tiêu

- Mở cùng dữ liệu của Burp trong trình duyệt, giao diện kiểu trang quản trị (WCrawl) theo bản thiết kế đã duyệt:
  thanh bên nhóm theo việc, thanh trên có Ghi API / Chặn / Tài khoản / sáng-tối, bảng dày, một màu nhấn.
- Bộ tên mới, ngắn (Ghi API, Test quyền, Nghi lỗi, Lỗi quyền, Chờ xử lý, Chưa xếp nhánh, Cho qua, Để sau...).
- Các trang: Tổng quan, API (+ chi tiết), Nhánh, Phân quyền, Lỗi, Vai trò, Chờ xử lý, Excel, Server, Nhật ký, Cài đặt.
- Việc làm được trên web (bản beta): bật / tắt Ghi API; quyết định request đang chặn (Cho qua, Cho qua không lưu, Để sau,
  Hủy request); Đẩy / Bỏ qua ở hàng Chờ đẩy. Những việc khác (Test quyền, sửa vai trò, ghi server...) vẫn làm trong Burp.

## Kiến trúc

```
Trình duyệt  <-- http://127.0.0.1:<cổng ngẫu nhiên> -->  web/WebServer (JDK HttpServer, luồng JCrawl-web-N)
                                                          |  web/WebGuard (kiểm tra Host / cookie / Origin)
                                                          v
                                                      web/WebModel (interface)
                                                          ^
                                                      ui/WebBridge (đọc Engine + dịch vụ của MainPanel trên EDT,
                                                                    chờ tối đa 3 giây, rồi trả JSON)
```

- `web/` không biết Swing, không biết Burp: test với một `WebModel` giả.
- `ui/WebBridge` nằm trong gói `ui` vì cần `AutoPushService` / `TrackingService` (package-private). Mọi đọc / ghi chạy trên EDT
  (cùng luồng với giao diện Swing nên không có tranh chấp dữ liệu), luồng web chỉ chờ kết quả tối đa 3 giây.
- Tài nguyên tĩnh trong `src/main/resources/web/` (index.html, app.css, app.js), JavaScript thuần, không bước build,
  không tải gì từ Internet (không font ngoài, không CDN).
- Máy chủ chỉ chạy khi bấm "Mở bản web (beta)" (nút trên thanh trạng thái + lệnh Ctrl+K), dừng khi gỡ extension.

## An toàn

- Chỉ nghe `127.0.0.1`, cổng ngẫu nhiên.
- Khóa bí mật ngẫu nhiên 32 byte: URL mở lần đầu có `?k=<khóa>`, máy chủ đặt cookie `HttpOnly; SameSite=Strict` rồi chuyển
  hướng bỏ khóa khỏi thanh địa chỉ. Không có cookie đúng: 401.
- Kiểm tra `Host` (chỉ `127.0.0.1:<cổng>` / `localhost:<cổng>`): chặn DNS rebinding.
- POST: bắt buộc header `X-WCrawl: 1` và `Origin` trùng máy chủ; thân tối đa 64 KB; không CORS.
- Header: CSP `default-src 'self'` (không inline script / style), `X-Frame-Options: DENY`, `nosniff`, `no-store`,
  `Referrer-Policy: no-referrer`.
- Không bao giờ đưa ra web: token tracking, mật khẩu Elastic, giá trị header của vai trò (chỉ tên header), giá trị
  Authorization / Cookie trong request (che bằng `ActivityLog.redact`).
- Web không gửi thêm gì tới web đang test: các nút chỉ gọi đúng đường xử lý sẵn có của Swing
  (`Engine.releaseHeld`, `AutoPushService.approve/reject`, `Config.captureEnabled`).
- Mọi chuỗi từ web đang test (path, tên nhánh...) được hiển thị bằng `textContent`, không bao giờ `innerHTML`.

## Phiên bản

`version.properties`: major=15, minor=11, channel=beta, releaseTag=V_15.11_beta, versionName=15.11-beta,
jarName=theMythOf-JCrawl_V_15.11_beta.jar. `Extension.VERSION`, `Diagnostics.VERSION`, HAR creator, README,
workflow (ghi chú phát hành) cùng đổi. Tiền tố jar `theMythOf-JCrawl_` và tiền tố luồng `JCrawl-` giữ nguyên (CI và test
dựa vào chúng); thương hiệu WCrawl chỉ dùng trong giao diện web.

## Test (V1511...)

- `V1511WebGuardTest`: Host, cookie, Origin / X-WCrawl, so sánh khóa.
- `V1511WebServerTest`: máy chủ thật trên 127.0.0.1 với model giả: 401 khi thiếu khóa, `?k=` đặt cookie, JSON đọc được,
  POST thiếu header bị chặn, Host lạ bị chặn, header bảo mật có mặt, luồng `JCrawl-web` dừng sau `stop()`.
- `V1511WebNamesTest`: bộ tên mới cho mọi kết luận Phân quyền và mọi kiểu xử lý request chặn.
- `V1511WebAssetsTest`: tài nguyên web có mặt, không tải từ ngoài, không dùng `innerHTML` với dữ liệu, không inline script.
- Test phiên bản cũ (V36...) cập nhật sang 15.11-beta.
