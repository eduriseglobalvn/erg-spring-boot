# #603 (backend): nhập vị trí trường ngay khi tạo trường

Ticket: eduriseglobalvn/erg-system#603. Nhánh `feat/603-school-location` cắt từ `origin/dev` (906bc059). Chưa commit, chưa viết code.

## Vấn đề
Quản trị tạo trường xong phải sang Cấu hình chấm công nhập lại vị trí thì mới gán người chấm công tại trường được.

## Giải pháp
Form tạo/sửa trường có địa chỉ, vĩ độ, kinh độ, bán kính. Lưu một lần là có trường và địa điểm chấm công. Vẫn là **một dữ liệu duy nhất** (`tk_sites`), Cấu hình chấm công đọc và sửa đúng địa điểm đó.

## Câu chuyện người dùng
1. Quản trị tạo trường kèm vị trí, để gán người chấm công được ngay.
2. Quản trị nhập thiếu hoặc sai thì không lưu được và biết sai gì, không có trường "nửa vời".
3. Quản trị nhập ngược vĩ độ và kinh độ thì được nhắc đúng lỗi đó.
4. Quản trị sửa vị trí ở form trường hoặc ở Cấu hình chấm công thì nơi kia thấy cùng dữ liệu, cùng địa chỉ.
5. Quản trị nhìn danh sách trường biết trường nào "Chưa có vị trí".
6. Trường cũ chưa có vị trí vẫn dùng và sửa bình thường.
7. Trường có nhiều địa điểm: form trường chỉ sửa địa điểm chính, các địa điểm khác giữ nguyên.
8. Người chỉ quản lý một số trường chỉ đặt được vị trí cho trường trong phạm vi của mình.

## Hiện có
- `POST/PUT/PATCH /api/v1/lcms/schools`: có `address` (không bắt buộc, lưu ở hồ sơ trường), không có toạ độ.
- `POST/PUT /api/v1/timekeeping/admin/sites`: lưu `tk_sites` (tên, địa chỉ tuỳ chọn, lat, lng, bán kính 50–500, mặc định 150), có kiểm tra, ghi audit, xoá cache.
- Danh sách trường và hồ sơ trường đọc qua GraphQL (`schoolDirectory`, `schoolOperations`).
- Quyền tạo/sửa trường: theo seed chỉ vai trò `pdt_operator` (và super admin).
- Module `school` và `timekeeping` chưa gọi được nhau.

## Còn thiếu
- Form trường không gửi được toạ độ; trường và địa điểm không lưu chung một giao dịch.
- Địa chỉ hồ sơ trường và địa chỉ địa điểm là hai cột độc lập.
- Danh sách trường không biết trường nào có vị trí.
- Chưa có thông báo "nhập ngược vĩ độ và kinh độ".

## Thay đổi

### Luật
- **Địa điểm chính** = địa điểm **đang bật, tạo sớm nhất** của trường (trùng giờ thì theo id). "Có vị trí" = có ít nhất một địa điểm đang bật.
- Gửi `location` khi tạo: tạo địa điểm, tên lấy theo tên trường.
- Gửi `location` khi sửa: sửa địa điểm chính (giữ tên, giữ trạng thái); chưa có địa điểm đang bật thì tạo mới. Không gửi `location`: không đụng toạ độ.
- Địa chỉ chỉ có **một ô** `address` như hiện nay. Gửi `location` thì `address` (gửi kèm, hoặc đã có trong hồ sơ) phải có.
- Sửa trường chỉ gửi `address` (client cũ) mà trường có địa điểm chính: chép sang địa điểm. Địa chỉ rỗng thì bỏ qua, không xoá địa chỉ đang có.
- Lưu, tắt, xoá địa điểm ở Cấu hình chấm công làm đổi địa điểm chính: chép địa chỉ (nếu có) sang hồ sơ trường và **tăng version của trường**, để form trường đang mở không ghi đè toạ độ mới (nhận 409 như xung đột hiện nay).
- Tạo/sửa trường và lưu vị trí nằm **một giao dịch**; lỗi ở đâu thì không còn gì.
- Quyền: ai tạo/sửa được trường thì đặt được vị trí của trường đó, trong phạm vi trường của họ. Không mở thêm quyền `timekeeping.manage` nào.

### Hợp đồng API (chỉ thêm)

REST, `POST /api/v1/lcms/schools`, `PUT` và `PATCH /api/v1/lcms/schools/{schoolId}`: thêm field tuỳ chọn

```json
{
  "address": "12 Đường A, Phường B",
  "location": { "lat": 10.73687, "lng": 106.627142, "radiusM": 100 }
}
```

- `location` vắng hoặc `null`: như cũ.
- `location.lat`, `location.lng`: bắt buộc khi có `location`. `radiusM`: bỏ trống là 100.

Phản hồi trường (tạo, sửa) thêm:

```json
"location": { "siteId": "…", "lat": 10.73687, "lng": 106.627142, "radiusM": 100 }
```

`null` khi trường chưa có vị trí. Địa chỉ đọc ở `address`.

GraphQL:

```graphql
type SchoolDirectoryItem { hasLocation: Boolean! }          # thêm
type SchoolOperationsProfile { location: SchoolLocation }   # thêm
type SchoolLocation { siteId: ID!, lat: Float!, lng: Float!, radiusM: Int! }
```

Lỗi (HTTP 400, mã ở `errors`, câu tiếng Việt ở `message`):

| Mã | Khi nào |
|---|---|
| `ADDRESS_REQUIRED` (mới) | có `location` mà không có địa chỉ |
| `LOCATION_SWAPPED` (mới) | vĩ độ ngoài ±90 còn kinh độ trong ±90: "Có thể bạn nhập ngược vĩ độ và kinh độ." |
| `INVALID_LOCATION` | thiếu toạ độ hoặc ngoài khoảng |
| `INVALID_RADIUS` | bán kính ngoài 50–500 |
| `ADDRESS_TOO_LONG` | địa chỉ quá 500 ký tự |

Vị trí trả về có thêm `revision` (chuỗi, đổi mỗi khi toạ độ, bán kính, địa chỉ hay địa điểm chính đổi). Khi sửa trường mà gửi `location`, form gửi lại `location.revision` đã nhận; trường chưa có vị trí thì bỏ trống. Không khớp: HTTP 409, mã `SCHOOL_LOCATION_CHANGED`, kiểm trước version. Các xung đột khác giữ `CONFLICT` / `STALE_WRITE`.

API địa điểm chấm công: `GET /api/v1/timekeeping/admin/sites` thêm `main: boolean` cho mỗi địa điểm (địa điểm chính của trường đó); thêm mã `LOCATION_SWAPPED`. Còn lại giữ nguyên.

### Module
`timekeeping` được phép gọi `school` (một chiều). `school` khai một giao diện "kho vị trí trường" (đọc địa điểm chính, hỏi một lượt trường nào có vị trí, lưu địa điểm chính) và `timekeeping` cài đặt nó, dùng lại đúng hàm lưu địa điểm hiện có (kiểm tra, audit, xoá cache). `school` cũng mở một hàm để `timekeeping` báo "địa điểm chính đã đổi" (chép địa chỉ, tăng version, xoá cache danh sách trường).

### Dữ liệu
Không migration. Địa điểm và lượt chấm đã có giữ nguyên.

## Kiểm thử
Viết test trước, chỉ kiểm hành vi nhìn thấy được, ở mức service thật với database (mẫu: các IT của timekeeping và của school):
- tạo trường có vị trí → thấy ở API địa điểm; vị trí sai → không còn trường, không còn địa điểm;
- tạo/sửa không có `location` như cũ;
- địa điểm chính khi có nhiều địa điểm; địa điểm khác không đổi;
- đồng bộ địa chỉ hai chiều, version trường tăng;
- ngoài phạm vi trường bị 403; người chỉ có quyền trường vẫn không gọi được API chấm công;
- `hasLocation` cho cả danh sách bằng một truy vấn;
- Modulith, contract REST/GraphQL.

## Ngoài phạm vi
Dấu "?" hướng dẫn, ô nhập dùng chung, link từ Cấu hình chấm công sang trang trường, giá trị điền sẵn (đều là FE). Đơn vị tạo từ màn tổ chức (không phải form trường).

## Điểm mở và đề xuất
1. **Địa điểm chính**: đang bật và tạo sớm nhất. Đề xuất như trên, không thêm cột "chính".
2. **Địa chỉ ở API địa điểm chấm công**: giữ tuỳ chọn ở backend (địa điểm cũ không có địa chỉ, client cũ), FE bắt buộc nhập.
3. **Tên địa điểm** tạo từ form trường = tên trường; đổi tên trường sau đó không đổi tên địa điểm.
4. **Bán kính mặc định**: 100 ở API trường (theo ticket); API địa điểm giữ 150 cho client cũ.
5. **Dữ liệu cũ lệch địa chỉ** giữa hồ sơ và địa điểm: không sửa hàng loạt. Hai bên chỉ khớp lại khi ai đó đổi địa chỉ (hoặc đổi địa điểm chính); địa chỉ không ai chạm vào thì không được chép đè.
6. **`lms.class.manage` cũng sửa được trường** (quyền hiện có của API sửa trường), nên đổi được vị trí chấm công. Theo seed chỉ `pdt_operator` có quyền này nên đề xuất giữ.
7. Giữ nguyên tên cache (`ERG_REDIS_CACHE_L2_NAMES` của server liệt kê tên; tên lạ làm app không khởi động). Bản cũ thiếu field không làm hỏng danh sách hay hồ sơ; tối đa hiện nhãn cũ đến khi hết hạn.


## Bổ sung sau review 1

- Địa điểm chấm công có `revision`; gửi kèm khi lưu mà đã lệch thì 409 `SCHOOL_LOCATION_CHANGED`. Không gửi thì như trước.
- Lưu vị trí chính (từ màn nào cũng vậy) luôn tăng version của trường. Không thêm khoá dòng.
- Địa chỉ chỉ được chép sang bên kia khi chính nó đổi; địa chỉ không ai chạm vào không đè địa chỉ bên kia.
- Toạ độ có số mũ cực lớn: `INVALID_LOCATION` ngay.
