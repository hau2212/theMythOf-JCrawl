# Thử nghiệm: nhận diện API

Bản chạy thử của thuật toán trong [NHAN_DIEN_API_PLAN.md](../../NHAN_DIEN_API_PLAN.md). **Chưa nằm trong extension.** Dữ liệu giả hoàn toàn.

| File | Nội dung |
|---|---|
| `ApiMatch.java` | Thuật toán, chỉ dùng JDK và `themythofcrawl.core.Json` |
| `truong_hop_kho.txt` | 122 ca khó, sửa và thêm bằng tay được; cách viết ở đầu file |
| `TrangGia.java` | Sinh trang giả biết trước đáp án |
| `Thu.java` | Bộ kiểm |

Chạy từ thư mục gốc của dự án, lần lượt:

```bash
./gradlew classes
```

```bash
javac -encoding UTF-8 -cp build/classes/java/main -d build/thu docs/thu_nghiem/nhan_dien_api/*.java
```

```bash
java -cp build/thu:build/classes/java/main Thu docs/thu_nghiem/nhan_dien_api
```

Thêm tên phần để chạy riêng: `bang`, `trang [số trang] [hạt giống]`, `luat [số trang] [hạt giống]`, `nhanh`. Có lỗi thì thoát với mã 1.
Trên Windows thay dấu `:` trong `-cp` bằng `;`.
