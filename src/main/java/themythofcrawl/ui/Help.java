package themythofcrawl.ui;

/** Texts of the info icons: first line = hover summary, the whole text = click popover. */
public final class Help {
    private Help() {
    }

    public static final String CAPTURE = "Bắt request từ Proxy.\n\n"
            + "• Dừng / Capture: bật / tắt bắt (chấm đỏ nhấp nháy nhẹ khi đang bật).\n"
            + "• Chỉ crawl / gửi: chỉ ghi lại API, hoặc bắt xong tự gửi ngay các vai trò qua hàng đợi chống 429.\n"
            + "• Hàng đợi: số request đang chờ gửi kèm thanh tiến độ mảnh; bấm để hủy hàng đợi.";
    public static final String DEST = "Đích (Breadcrumb): mọi request mới sẽ vào đường dẫn này.\n\n"
            + "Mỗi cấp hiển thị thành 1 chip màu; bấm vào một cấp để chuyển nhanh tới cấp đó, hoặc bấm mũi tên để "
            + "mở menu (chọn từ danh sách, lấy nhánh đang chọn trong cây, tạo nhánh mới, đổi tên). Chọn xem nhánh khác "
            + "trong cây / bảng không làm đổi Đích.\n\n"
            + "API đã từng xóa sẽ quay về chỗ cũ thay vì vào Đích (xem Hộp việc, Cần xử lý, Giữ chỗ).";
    public static final String TODO = "Việc cần bạn quyết định:\n\n"
            + "• API mới chờ xác nhận vị trí (màu xám).\n"
            + "• API đã xóa quay lại chỗ cũ (kể cả khi path cũ đã bị xóa).\n"
            + "• API trùng gặp ở chỗ mới (chấm / nhãn tím): giữ thêm ở chỗ mới hay ẩn đi.\n\n"
            + "Chi tiết, thẻ giải thích và các nút xử lý nằm ở tab Cần xử lý.";
    public static final String COLORS = "Màu ngữ nghĩa & chip lọc của API:\n\n"
            + "• Xanh lá: OK (mọi vai trò đều hợp lệ / 2xx)\n"
            + "• Vàng / hổ phách: có vai trò bị chặn 401/403 hoặc lệch trạng thái\n"
            + "• Cam: nghi bypass (Guest / vai trò thấp vẫn được 2xx)\n"
            + "• Đỏ: lỗi 5xx / mất kết nối\n"
            + "• Xanh dương: chuyển hướng 3xx hoặc đã bắt chưa gửi\n"
            + "• Xám: chờ xác nhận vị trí\n"
            + "• Nhãn tím [#2/3]: API trùng (bản số 2 trong 3 bản) - bấm nhãn để xem nhanh các bản.\n\n"
            + "Ở Bảng API có dải chip lọc bật/tắt nhiều trạng thái cùng lúc.";
    public static final String DECIDE = "Mỗi dòng là một API vừa bắt, đang chờ bạn xác nhận nhánh. Cột Gợi ý nói API nên nằm ở đâu.\n\n"
            + "Enter nhận gợi ý và sang API kế. Mũi tên xuống để qua. F2 chọn nhánh khác. Delete để xóa.\n\n"
            + "Bôi nhiều dòng thì nút xanh nhận gợi ý cho cả nhóm. Việc nào cũng hoàn tác được ở thông báo vừa hiện.";
    public static final String PLACES = "JCrawl nhớ nhánh của mỗi API, kể cả khi API đã xóa hay Burp đã đóng. Lần sau bắt lại, API về đúng nhánh này.\n\n"
            + "Đổi nhánh giữ: chọn nhánh khác cho lần bắt sau.\n"
            + "Quên chỗ: lần sau API vào nhánh đích lúc đó.\n"
            + "Cho bắt lại: lần sau gặp thì bắt mới, không bỏ qua vì trùng.";
    public static final String DUPS = "Một API gặp ở nhiều nhánh. Lần đầu là bản gốc, các lần sau so với bản gốc.\n\n"
            + "Giữ thêm: lần này cũng ở lại Thu thập.\n"
            + "Chỉ giữ bản gốc: ẩn các lần khác. Lần đang ẩn vẫn lưu, bấm Hiện lại để đưa ra.";
    public static final String LOG = "Mọi lần API đổi nhánh, bị ẩn, bị xóa hay được hoàn tác, mới nhất ở trên.\n\n"
            + "Bôi một dòng rồi bấm Hoàn tác dòng này để đưa API về như trước dòng đó.";
    public static final String COPY = "Chép & cấu hình cột bảng:\n\n"
            + "• Bấm biểu tượng chép ở đầu dòng hoặc Ctrl+Shift+C để chép 'STT. path'.\n"
            + "• Chuột phải lên tiêu đề cột bảng bất kỳ để ẩn / hiện cột hoặc Đặt lại mặc định (tự nhớ vào workspace).";
    public static final String EXCEL = "STT của API. Có biểu tượng Excel là số của dòng trong file, kèm số lần đã gặp; không có là thứ tự tìm thấy, +1, +2 là API ngoài file. Bấm nhãn có biểu tượng để nhảy thẳng tới đúng dòng và "
            + "các lần đã gặp ở Dự án > Danh sách API.";
    public static final String SERVER = "Trang này đọc round trên server theo dõi. Trên server có bao nhiêu API thì tính bấy nhiêu.\n\n"
            + "Cần làm: API có trong extension mà round chưa có, dòng chưa có tên, dòng bị người khác đổi trước khi bạn ghi, dòng khác mã trả về, dòng server báo lỗ hổng.\n"
            + "Danh sách: mọi dòng của round. Gom được theo host, nhánh, người làm, người đẩy.\n"
            + "Thay đổi: server khác gì so với lần lấy trước, cộng dồn tới khi bạn bấm Đã xem hết.\n"
            + "Lịch sử ghi: mỗi lần bạn ghi, từng dòng đổi từ gì thành gì. Hoàn tác được cả lần, kể cả sau khi mở lại Burp.\n\n"
            + "JCrawl chỉ sửa tên, ghi chú và người làm, và luôn hỏi trước. Trước khi ghi mỗi dòng, JCrawl đọc lại dòng đó: nếu người khác vừa đổi thì bỏ qua để bạn chọn giữ bản nào.\n"
            + "Đẩy API lên round là ở trang Đối chiếu, bằng đúng bản đã lưu, không gửi lại tới site.\n\n"
            + "Phím: Enter xem trong Cây, F2 sửa tên, Ctrl+Enter ghi dòng đang sửa, Ctrl+F tìm.";

    public static final String LIST = "Mỗi dòng là một API của dự án: có trong file chuẩn, hoặc bắt được mà file không có.\n\n"
            + "• Tiến độ: mỗi tài khoản web một cột, API nào ai đã gọi, ai chưa.\n"
            + "• So với file: từng dòng của file chuẩn, đã gặp chưa, gặp mấy lần, sai chỗ nào.\n"
            + "• Phân quyền: tài khoản nào gọi được, tài khoản nào bị chặn, chỗ hai bên khác nhau.\n\n"
            + "Path trong file viết {id}, [id], (id), <id>, :id hay * đều là chỗ nhận giá trị bất kỳ. Khai báo thêm và kiểm thử khớp "
            + "ở Thao tác > Cách ghép path.\n\n"
            + "Bôi nhiều dòng để đặt trạng thái, giao người, ghi chú một lần. Sai thì bấm Hoàn tác.";
    public static final String SELECT = "Chọn nhiều, kéo thả & phím tắt:\n\n"
            + "• Chọn nhiều: Ctrl + click (từng mục) hoặc Shift + click (một khoảng) trong cây hoặc bảng.\n"
            + "• Kéo thả: kéo API trong cây sang nhánh khác để chuyển nhanh (hiện nút Hoàn tác trên thông báo nổi).\n"
            + "• Phím tắt: Ctrl+K tìm toàn cục · Ctrl+F lọc tab hiện tại · Ctrl+Shift+C chép STT · "
            + "Ctrl+Enter gửi · Ctrl+R mở trong Repeater · Delete xóa · Alt+1..9, Alt+0 chuyển trang.";
    public static final String WORKSPACE = "Workspace: toàn bộ API, kết quả vai trò, cây nhánh, giữ chỗ, file Excel, bộ đếm và cấu hình cột "
            + "bảng được lưu tự động vào thư mục theMythOfCrawl_workspace (mặc định cạnh file jar). Đóng Burp hay đổi project rồi "
            + "quay lại vẫn còn nguyên. Xem màu theme / cỡ chữ / thông tin chẩn đoán ở tab Cấu hình (mục 8).";
}
