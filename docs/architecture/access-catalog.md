# Danh mục quyền cho màn hình Quản lý truy cập (đợt 1)

Đợt 1 của việc làm lại phân quyền chỉ thêm phần **đọc**. Không có migration, không đổi entity, không đổi quyền
của tài khoản nào đang chạy: `BusinessRoleCatalog` và snapshot `role-permissions.snapshot.txt` giữ nguyên.

## Ba danh mục, đều nằm ở backend

| Lớp (`authorization/catalog`) | Chứa gì |
|---|---|
| `PermissionCatalog` (có sẵn) | Tên quyền mà backend kiểm tra. |
| `ResourceCatalog` (mới) | Cách nhìn nghiệp vụ: sản phẩm (`Product`) → đối tượng → việc được làm. Mỗi việc là một công tắc trên màn hình và ứng với một hay vài tên quyền. |
| `JobRoleCatalog` (mới) | Chức danh của công ty và vai trò đứng sau. Vai trò đang chạy trỏ về `BusinessRoleCatalog`; vai trò mới ở trạng thái `PROPOSED`. |

Frontend không giữ tên vai trò, nhãn hay danh sách quyền nào: tất cả lấy từ API bên dưới.

## Vai trò `PROPOSED`

Kế toán, Quản lý trung tâm, SEO, Quản lý SEO, IT phần mềm. Chúng được định nghĩa bằng danh sách quyền tường
minh và ghim bằng `proposed-role-permissions.snapshot.txt`, hiện trên màn hình để chủ dự án xem, nhưng
**không được ghi vào bảng `roles` và không gán được** (`BusinessRoleSynchronizer` chỉ đồng bộ
`BusinessRoleCatalog.all()`; `AccessCatalogApiIntegrationTest` kiểm tra điều này). Chuyển sang chạy thật là
việc của đợt sau, cần chủ dự án duyệt.

## API (chỉ đọc, cần `rbac.role.read`)

- `GET /api/v1/iam/catalog`: sản phẩm, đối tượng, công tắc và các loại phạm vi.
- `GET /api/v1/iam/roles`: mọi chức danh theo thứ tự hiển thị, kèm số công tắc đang bật.
- `GET /api/v1/iam/roles/{roleId}`: một vai trò dưới dạng công tắc bật/tắt theo từng sản phẩm.

Mọi phương thức khác dưới `/api/v1/iam/**` bị chặn trong `SecurityConfig` cho tới khi có phần ghi.

## Khi thêm quyền, đối tượng hoặc sản phẩm

1. Thêm tên quyền vào `PermissionCatalog` như trước.
2. Đặt quyền đó sau đúng một công tắc trong `ResourceCatalog` (hoặc ghi vào `HIDDEN` kèm lý do). Bỏ bước này thì
   `ResourceCatalogTest` đỏ, nên quyền mới không thể ra bản phát hành mà không có chỗ trên màn hình.
3. Sản phẩm mới: thêm một giá trị vào `Product`; mã đối tượng bắt đầu bằng tên sản phẩm viết thường
   (`crm.lead`, `ams.asset`).
4. Quyền mới không tự vào vai trò `PROPOSED` nào: phải thêm tay vào danh sách và cập nhật snapshot.
