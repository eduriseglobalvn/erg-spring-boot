# Quản lý truy cập: danh mục quyền, vai trò, phạm vi

Quyền thật của một người = hợp của mọi lượt cấp còn hiệu lực, cấp thẳng hoặc qua nhóm. Chỉ có cộng thêm, không có
"cấm". Một lượt cấp = ai (người hoặc nhóm) + vai trò + phạm vi (toàn tổ chức, trung tâm, trường, lớp) + hạn dùng nếu có.

## Các danh mục, đều nằm ở backend (`authorization/catalog`)

| Lớp | Chứa gì |
|---|---|
| `PermissionCatalog` | Tên quyền mà backend kiểm tra, mỗi tên thuộc loại xem, sửa hoặc cổng làm việc. |
| `ResourceCatalog` | Cách nhìn nghiệp vụ: sản phẩm (`Product`) → đối tượng → việc được làm. Mỗi việc là một công tắc, viết là `lms.grade:view`, ứng với một hay vài tên quyền. |
| `PermissionUmbrellas` | Tên quyền rộng đời cũ (`lms.manage`, `ams.read`…) và những tên nhỏ nó đang mở. |
| `BusinessRoleCatalog` | Vai trò có từ trước. Không đổi quyền ở đây; `role-permissions.snapshot.txt` canh. |
| `JobRoleCatalog` | Chức danh của công ty, gồm các vai trò mới viết bằng danh sách quyền tường minh; `console-role-permissions.snapshot.txt` canh. |
| `ScreenCatalog` | Màn hình, nút và biểu đồ của từng cổng, mỗi thứ cần quyền nào. |

Frontend không giữ tên vai trò, nhãn hay danh sách quyền nào: tất cả lấy từ `/api/v1/iam/**`.

## Vai trò

- **Khoá** (`LOCKED`): Quản trị, giữ `*`, không ai sửa.
- **Có sẵn** (`BUILT_IN`): mã nguồn định nghĩa. Người có `rbac.role.manage` bật tắt từng công tắc cho tổ chức mình; phần
  bật tắt nằm ở `iam_role_adjustments`, "Khôi phục mặc định" xoá phần đó. `BusinessRoleSynchronizer` không đụng tới.
- **Tự tạo** (`CUSTOM`, mã bắt đầu bằng `role_c_`): tạo trống hoặc nhân bản từ vai trò khác.

`EffectiveGrants` (`platform/security`) là nơi duy nhất cộng các lượt cấp và phần bật tắt; đăng nhập, phiên và bộ kiểm
tra quyền đều đọc từ đó. Viết đường đọc quyền thứ hai là tạo ra hai câu trả lời khác nhau cho cùng một người.

Tắt một công tắc mà vai trò đang có nhờ tên rộng: hệ thống thay tên rộng bằng những tên nhỏ còn lại. Nếu không, công
tắc hiện "tắt" mà cửa vẫn mở.

Tên hiện ra (`label`) luôn là chức danh trong `JobRoleCatalog`: «Quản lý đào tạo», không phải «Phòng đào tạo». Tên ngắn
đời cũ nằm ở `shortLabel`; API cũ `/api/v1/roles` vẫn dùng tên đó.

## Các cổng tự khoá trang bằng gì

`GET /api/v1/iam/me/access` chỉ cần đăng nhập và trả `routes`:

- `allowed`: các màn hình người này mở được, mỗi dòng có `code`, `portal`, `path`.
- `known`: mọi đường dẫn mà `ScreenCatalog` quyết định, của mọi cổng.

Đường dẫn có trong `known` thì chỉ mở khi có trong `allowed`. Đường dẫn không có trong `known` thì cổng dùng luật cũ của
nó. Trang của cổng khác mà màn hình mượn dùng (`/student` khi giáo viên xem như học sinh) không nằm trong `known`, vì học
sinh không có dòng nào trong danh mục và sẽ mất trang chủ. `ScreenCatalogTest.knownPathsAreTheFrontendRoutes` ghim danh
sách này; đổi đường dẫn ở frontend thì đổi cả hai bên cùng lúc.

## Màn hình đã mở thì phải tải được

Mỗi màn hình có `open` (quyền vào) và `reads` (`ScreenRead`): các lệnh đọc mà thiếu một lệnh là trang báo «Thử lại», kèm
đúng quyền endpoint đó kiểm tra. Màn hình chỉ mở khi có cổng, có `open` và đủ mọi `reads`. `GET /iam/screens` trả thêm
`requires` (phải có một tên trong mỗi danh sách) và `also` ở nút (một lần bấm ghi hai thứ, ví dụ lưu điểm danh cũng ghi sổ
đầu bài). Lệnh mà trang vẫn chạy được khi bị từ chối thì không ghi vào `reads`.

`ScreenAccessIntegrationTest` đăng nhập từng vai trò chức danh và vài vai trò tự tạo, gọi mọi `reads`: màn hình đang mở mà
API từ chối là fail, và quyền catalog nói «không» mà API vẫn trả lời cũng là fail.

Ba quyền chỉ xem, chỉ cấp cho vai trò mới: `lms.class_teacher.read` (giáo viên phụ trách), `lms.class_log.report.read`
(tổng hợp sổ đầu bài), `timekeeping.teaching.read` (công tiết dạy). Chúng không mở nút nhắc, duyệt, phân công hay chốt tháng.

## Số liệu nhật ký ở trang tổng quan

`activity` và `denied14Days` lấy từ nhật ký hệ thống, nên người không có `audit.read` nhận danh sách rỗng và `null`.

## Luật khi ghi

Mọi lệnh ghi khoá theo tổ chức rồi mới kiểm tra, nên hai người thao tác cùng lúc không lách được luật "quản trị cuối
cùng". Người cấp không trao được quyền mình không có, cũng không cấp ra ngoài phạm vi của mình. Tài khoản bên ngoài
phải có hạn dùng và chỉ nhận vai trò chỉ xem, trừ khi người giữ `*` xác nhận riêng (`confirmExternalWrite`). Mỗi lệnh ghi một dòng nhật ký có `before` và `after`.

Sửa vai trò là đổi quyền của mọi người đang giữ nó, tắt cũng như bật: người sửa phải giữ mọi quyền vai trò đang có lẫn sẽ
có, và quyền của họ phải trùm cả tổ chức (người chỉ quản vài trường không tạo, sửa, xoá vai trò). Đổi tên nhóm theo
cùng luật với cấp vai trò của nhóm. Vai trò chỉ xem đang có tài khoản bên ngoài giữ thì không bật được quyền ghi
(`ROLE_HELD_BY_EXTERNAL`); thu hồi của họ trước. Người là Admin hệ thống qua nhóm cũng được tính khi xét "quản trị cuối
cùng". Lượt cấp có hạn hết hiệu lực đúng giờ với cả người đang đăng nhập: principal trong cache không sống quá hạn của
lượt cấp hết sớm nhất.

## Thêm mới thì làm gì

**Quyền.** Thêm tên vào `PermissionCatalog` đúng loại (tên kết thúc `.export` là loại xem và không được tự mở đường
ghi). Đặt nó sau đúng một công tắc trong `ResourceCatalog`, hoặc ghi vào `HIDDEN` kèm lý do; thiếu bước này
`ResourceCatalogTest` đỏ. Vai trò "tất cả trừ…" trong `BusinessRoleCatalog` lấy quyền theo quy tắc, nên thêm tên mới
vào `NEVER_BY_RULE` nếu không muốn vai trò đang chạy tự có nó.

**Tách một quyền rộng.** Thêm các tên nhỏ, cho đường API nhận tên nhỏ HOẶC tên cũ, khai tên cũ trong
`PermissionUmbrellas`, rồi đưa tên cũ vào `HIDDEN`. `PermissionUmbrellasTest` đọc mã nguồn và báo tên nào còn sót.
AMS là ví dụ: 12 mảng, 29 việc, tên cũ `ams.read|manage|delete|finance|admin` vẫn chạy.

**Công tắc, đối tượng, sản phẩm.** Sản phẩm mới là một giá trị trong `Product`; mã đối tượng bắt đầu bằng tên sản
phẩm viết thường (`crm.lead`). Mã công tắc đã phát hành không đổi: `iam_role_adjustments` và vai trò tự tạo dựa vào quyền sau nó.

**Vai trò.** Thêm vào `JobRoleCatalog` với danh sách quyền tường minh và các loại phạm vi được cấp, rồi cập nhật
`console-role-permissions.snapshot.txt`. Quyền mới không tự vào vai trò nào ở đây.

**Màn hình, nút, biểu đồ.** Ghi đủ `reads`, và với lệnh đọc mới thì viết cách gọi trong `ScreenAccessIntegrationTest`. Thêm một dòng vào `ScreenCatalog`, `path` đúng từng chữ với đường dẫn của frontend; mã biểu đồ bắt đầu bằng mã màn hình
(`ams.home.remaining_value`). Danh mục chỉ để hiển thị: API trả số liệu của biểu đồ phải tự kiểm tra đúng quyền đó.

**Dữ liệu tiền hoặc cá nhân.** Thêm tên quyền vào `MONEY` hoặc `PERSONAL` trong `ResourceCatalog` để màn hình gắn nhãn.
