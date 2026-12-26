package themythofcrawl.ui;

/** The guides behind the "Hướng dẫn" lines and the info icons. */
public final class Help {
    private Help() {
    }

    public static final String CAPTURE = "JCrawl ghi mọi API đi qua Proxy của Burp vào nhánh đích.\n"
            + "\n"
            + "Bắt: gạt ở thanh trên. Tắt thì request vẫn đi bình thường, chỉ không được ghi lại.\n"
            + "Không gửi, Tự gửi: chỉ ghi lại, hay bắt xong thì gửi luôn tới site bằng mọi vai trò đang bật.\n"
            + "Chờ duyệt: request POST, PUT, PATCH, DELETE dừng ở Burp cho tới khi bạn bấm Gửi.\n"
            + "Đang chờ: số request còn đợi gửi hiện ở thanh dưới, bấm vào để dừng.";
    public static final String DEST = "API mới bắt được sẽ vào nhánh đích, tên nhánh hiện ở thanh trên.\n"
            + "\n"
            + "Bấm vào tên nhánh để chọn nhánh khác, tạo nhánh mới hay lấy nhánh đang chọn trong cây. Xem nhánh khác trong cây không làm đổi nhánh đích.\n"
            + "\n"
            + "API từng bị xóa thì về nhánh cũ của nó, không vào nhánh đích.";
    public static final String TODO = "Hộp việc gom những gì đang đợi bạn quyết định.\n"
            + "\n"
            + "Xếp chỗ: API mới bắt, chờ bạn xác nhận nhánh. Có gợi ý nhánh nên đặt.\n"
            + "Bắt trùng: API gặp lại ở nhánh khác. Giữ thêm ở đó hay chỉ giữ bản gốc.\n"
            + "Giữ chỗ: nhánh JCrawl nhớ cho từng API, kể cả API đã xóa.\n"
            + "Lịch sử chỗ: mọi lần đổi nhánh, ẩn, xóa. Dòng nào cũng hoàn tác được.";
    public static final String COLORS = "Màu của kết quả:\n"
            + "\n"
            + "Xanh lá: gọi được.\n"
            + "Vàng: có vai trò bị chặn, hoặc trả về khác nhau.\n"
            + "Cam đậm: gọi được trong khi đáng ra phải bị chặn, cần xem.\n"
            + "Đỏ: lỗi.\n"
            + "Xanh dương: chuyển hướng, hoặc mới bắt chưa gửi.\n"
            + "Xám: chưa làm, hoặc đang chờ xác nhận nhánh.\n"
            + "Tím: API trùng. \"2/3\" là bản thứ hai trong ba bản, bấm vào để xem các bản.\n"
            + "\n"
            + "Màu của nút:\n"
            + "\n"
            + "Xanh dương là việc chính, không đụng tới site. Cam là gửi thật tới site hoặc đẩy lên server. Đỏ là xóa.";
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
    public static final String COPY = "Ctrl+Shift+C chép số thứ tự và đường dẫn của các API đang bôi, hoặc bấm biểu tượng chép ở đầu dòng.\n"
            + "\n"
            + "Bấm chuột phải vào tiêu đề cột để ẩn, hiện hay đặt lại cột. JCrawl nhớ cho lần sau.\n"
            + "\n"
            + "Bôi nhiều dòng: giữ Ctrl để thêm từng dòng, giữ Shift để lấy cả khoảng.";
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
    public static final String SELECT = "Giữ Ctrl để thêm từng mục, giữ Shift để lấy cả khoảng, trong cây hay trong bảng.\n"
            + "Kéo API sang nhánh khác để chuyển nhánh. Chuyển nhầm thì bấm Hoàn tác hoặc Ctrl+Z.\n"
            + "\n"
            + "Phím tắt:\n"
            + "\n"
            + "Ctrl+K tìm mọi thứ, Ctrl+F tìm trong trang.\n"
            + "Ctrl+1 tới Ctrl+5 đổi phần ở menu trái, Alt+1 tới Alt+0 đổi trang.\n"
            + "Ctrl+Enter gửi, Ctrl+R mở trong Repeater, Ctrl+Shift+C chép, Delete xóa.\n"
            + "Ctrl+Z hoàn tác việc vừa làm.";
    public static final String GATE = "Có hai lúc JCrawl can thiệp được vào API thao tác (POST, PUT, PATCH, DELETE).\n"
            + "\n"
            + "Lúc crawl, request vừa rời trình duyệt:\n"
            + "Chờ duyệt: request dừng ở Burp, xem và sửa ở Hàng chờ, bấm Gửi thì mới đi.\n"
            + "Giữ lại: request không đi, trình duyệt nhận 200 giả, dữ liệu trên site không đổi.\n"
            + "Cho đi thẳng: đi ngay, thắng mọi luật ở dưới. Dùng cho đăng nhập, làm mới token.\n"
            + "\n"
            + "Lúc gửi lại, khi bản ghi cũ đã bị xóa hay đã dùng:\n"
            + "Đổi ID: lấy ID khác cùng loại trong Kho ID.\n"
            + "Tạo trước: gọi API tạo để có bản ghi mới, rồi mới gửi.\n"
            + "Dùng bản 200 cũ: không gửi gì, giữ kết quả lúc crawl.\n"
            + "\n"
            + "Hay dùng:\n"
            + "Muốn xem trước mọi thao tác: bật Chặn ở thanh trên.\n"
            + "Chỉ một nhánh: chuột phải vào nhánh, Vai trò và luật, Chờ duyệt.\n"
            + "Chừa ra một API: chuột phải vào API, Vai trò, chặn, đổi ID, Cho đi thẳng.\n"
            + "Thử xóa bằng nhiều vai trò: Gửi cách khác, Mỗi vai trò 1 bản ghi riêng.\n"
            + "Lỡ bật nhầm: Tắt mọi chặn, đặt lại từ đầu. Hoàn tác được.";
    public static final String WORKSPACE = "Workspace giữ mọi thứ của một tài khoản web: API, kết quả vai trò, cây nhánh, file chuẩn, cài đặt.\n"
            + "\n"
            + "JCrawl tự lưu vào thư mục của dự án. Đóng Burp hay mở project Burp khác, mở lại vẫn còn nguyên.\n"
            + "\n"
            + "Xem workspace đang nằm ở đâu, mở cái khác hay tìm lại cái cũ ở menu Dự án, mục Mở dự án.";
}
