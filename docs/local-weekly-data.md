# Bổ sung dữ liệu tuần hiện tại vào PostgreSQL local

File: `database/05_add_current_week_existing_parties.sql`.

Script dùng các shop/supplier/product/offering đã tồn tại. Chỉ bổ sung:

- Supply còn thiếu cho tuần hiện tại: sao chép initial quantity và unit price từ
  lần khai báo gần nhất ở tuần trước của cùng offering đang active. Đây là khai
  báo demo mới; không chuyển remaining quantity cũ sang tuần mới.
- Demand còn thiếu: mỗi active shop chưa có demand nào trong tuần hiện tại sẽ
  nhận một demand OPEN, sao chép product quantities từ demand quá khứ gần nhất
  còn product active. Dòng trùng sản phẩm trong demand nguồn được giữ nguyên.

Giữ nguyên mọi record hiện có. Không tạo thêm shop, supplier, product, offering,
allocation, order, review hoặc score; không đổi active flags/giá/lượng cũ. Một
shop đã có bất kỳ demand nào của tuần hiện tại được bỏ qua. Offering đã có supply
của tuần hiện tại cũng được bỏ qua. Nếu không có lịch sử phù hợp, script không
tự đoán giá/lượng. Chạy lại không nhân đôi phần đã bổ sung.

## Chạy trên pgAdmin

1. Mở server local `localhost:5432`, tài khoản PostgreSQL `postgres`. Nhập mật khẩu
   trực tiếp trong pgAdmin nếu được hỏi; không đưa mật khẩu vào file SQL hoặc chat.
2. Trong Databases, chọn database cà phê **đang có** các bảng và supplier/shop.
3. Mở Query Tool cho đúng database. Có thể kiểm tra trước:

```sql
SELECT current_database();
SELECT 'shops' AS entity, count(*) FROM coffee_shops
UNION ALL SELECT 'suppliers', count(*) FROM suppliers;
```

4. Dùng Open File để mở `05_add_current_week_existing_parties.sql` trong thư mục
   `database` của project, rồi chạy toàn bộ file bằng F5.
5. Messages báo số dòng thêm và số supplier/shop giữ nguyên. Data Output cuối
   script có supply theo từng product/unit và demand theo shop/status.

Tuần được tính từ database clock theo `Asia/Ho_Chi_Minh` tại thời điểm chạy.
Ngày 26/11/2026 tương ứng tuần ISO 48/2026. Nếu chạy vào tuần khác, script tạo
cho tuần đó, không sửa hay dịch chuyển các records đã lưu trước đây.

Script chỉ chấp nhận local server loopback, từ chối database không có supplier/
shop và không phải initial seed/reset. Với database hoàn toàn mới, dùng hướng
dẫn `01_schema.sql` và một trong hai seed `02`/`04` ở database README.

## Xem trong ứng dụng

pgAdmin là công cụ quản lý; dữ liệu được lưu trong PostgreSQL local. Để JavaFX
đọc đúng dữ liệu này, cần cấu hình JDBC local và các test-account IDs trước khi
launch. File `.env.local` hiện có của dự án có thể vẫn trỏ Neon: script SQL này
không sửa file đó. Xem `docs/javafx-launcher.md` để chọn đúng database và account.

## Kiểm chứng

Đã thử ngày 26/11/2026 trên PostgreSQL 18 ở cổng test riêng 55494, bằng schema
và historical seed của project. Fixture có thêm một supply và một demand tuần
hiện tại để kiểm tra bảo toàn dữ liệu đã có. Kết quả:

- Giữ nguyên 5 shops, 8 suppliers và nội dung mọi record có trước trong 13 bảng.
- Chỉ thêm 9 supply rows, 4 demands và 5 demand items còn thiếu trong fixture đó.
- Không thêm orders, reviews, allocations, scores hay master records.
- Chạy lần hai không thay đổi supply/demand/item nào.
- Database có schema nhưng chưa có shop/supplier bị từ chối, số rows vẫn bằng 0.

Đây là kết quả test fixture, không phải số liệu được xác nhận trên database local
của người dùng. Việc ghi vào database người dùng cần kết nối local đã xác thực.
