# 584 (phần 2): chấm thêm vào/ra tại trường

Trạng thái: **lead đã duyệt 30/12/2026**, mục 8 chủ dự án đã chốt 30/12/2026 (bản 3, đã đối chiếu thiết kế FE `2026-12-30-584-cham-them-tai-truong-fe-design.md`). Ticket: eduriseglobalvn/erg-system#584 (mục 2–8). Nhánh gốc: `dev`.

Admin gán **người + trường + các tiết hằng tuần + từ ngày – đến ngày**. Người đó chấm thêm một cặp vào/ra tại trường
mỗi ngày có tiết được gán. Không cộng, không trừ công; thiếu hoặc trễ chỉ để admin xem.

## 1. Đã đối chiếu với `origin/dev` (0a01de6e)
- `PunchValidator.check` kiểm tra bán kính và GPS tối đa 100 m, code chính không còn gọi: dùng lại.
- `PunchService` gộp "chấm vào lần hai" thành lượt đầu; `tk_punches` được `DayAggregationService` đọc hết: **lưu riêng**.
- Lịch dạy là các sự kiện theo ngày cụ thể (`teaching_schedule_events`), đăng lại lịch thì sinh id mới: **không gán theo id sự kiện**.
- Sau #615: `PunchReminders.push(Instant)` và `excuses` là chung; `excuses` tính cả WFH, còn nhắc tay chỉ tính nghỉ phép và công tác.
- Phần giải trình đi muộn/về sớm mới gộp sửa đơn `EXPLANATION` và cách tính công ngày; cả hai chỉ đọc `tk_punches`,
  không liên quan lượt tại trường.

- `GET admin/teaching/periods` trả từng buổi theo ngày (có `weekday`, `periodNo`, không có buổi hay khoá tiết tuần), cần
  quyền `timekeeping.approve`: **FE nói đúng, cần API mới**.
- Danh sách người của `person-picker` là `GET /api/v1/admin/users`: cần `users.read`/`users.manage`, chỉ lọc theo tenant,
  **không lọc theo trường** quản lý.

## 2. Dữ liệu
Một migration mới `V275__timekeeping_school_punches.sql` (V274 đã do erg-spring-boot#402 giữ). Chỉ thêm bảng; ba cột cài đặt ở mục 4 là `V276`. Ngay trước khi mở PR kiểm lại mọi nhánh remote, nhánh khác đã merge V274 thì đổi sang số trống kế tiếp.

**`tk_school_assignments`**: `id`, `tenant_id`, `school_id`, `user_id`, `slots jsonb`, `starts_on date`, `ends_on date`
(`ends_on >= starts_on`), `stopped_at timestamptz`, `stopped_by`, `continues_id` (dòng đã đổi tiết), `created_by`, `created_at`, `updated_at`.
Index `(tenant_id, user_id)`, `(tenant_id, school_id)`.

`slots` = `[{"slotId":"3-PM-6","weekday":3,"periodNo":6,"periodCount":2,"start":"14:00","end":"15:30","className":"6A1","subjectName":"Tin học"}]`.

**Khoá của một tiết hằng tuần** là `slotId` = `{thứ}-{AM|PM}-{số tiết}` trong một trường của một người. Nó không phụ thuộc
id sự kiện nên giữ nguyên khi đăng lại lịch. AM/PM theo luật có sẵn của nghỉ nửa ngày (`AffectedPeriodsService.inPart`:
bắt đầu trước 12:00 là AM). `start`, `end`, lớp, môn trong `slots` **chỉ để hiển thị** (chụp lúc lưu, dùng khi tiết không
còn trong lịch); khung giờ chấm và nhắc luôn tính theo lịch đã công bố.

**`tk_school_punches`**: `id`, `tenant_id`, `assignment_id` (FK), `school_id`, `user_id`, `work_date`,
`direction` (`IN`|`OUT`), `server_time`, `site_id` (FK `tk_sites`), `lat`, `lng`, `accuracy_m`, `distance_m`,
`first_start`, `last_end` (chụp khung giờ lúc chấm), `late_minutes` (chỉ IN), `idempotency_key varchar(100)`,
`created_at`, `updated_at`.

| Khoá | Cột | Chặn gì |
|---|---|---|
| `uq_tk_school_punches_key` | `tenant_id, user_id, idempotency_key` | Mạng gửi lại cùng một lần bấm |
| `uq_tk_school_punches_day` | `tenant_id, user_id, school_id, work_date, direction` | Bấm đúp, hai máy: một cặp mỗi trường mỗi ngày |

Index thêm: `(tenant_id, school_id, work_date)`, `(site_id)`, `(assignment_id)`.

**Tenant và RLS:** mọi truy vấn repository có `tenantId` (lấy từ security context). Cả hai bảng `ENABLE` + `FORCE ROW
LEVEL SECURITY` với policy `<bảng>_tenant_isolation` chép nguyên mẫu V132 (`app.tenant_id` hoặc `app.maintenance_mode`,
cả `USING` và `WITH CHECK`).

**Một người, một trường, một khoảng ngày chỉ có một lượt gán** (kiểm tra trong service, khoá
`advisoryLock("tk-school:{tenant}:{user}:{school}")`). Nhiều trường thì mỗi trường một lượt gán.

## 3. API
Vỏ trả về là `ApiResponse` như cũ; dưới đây là phần `data`. Thời điểm là ISO-8601 UTC (`07:00:00Z` = 14:00 giờ VN),
ngày `yyyy-MM-dd`, `weekday` 1 = thứ 2. Field không có giá trị trả `null`.

### 3.1 Admin (`/api/v1/timekeeping/admin`)
Đọc: `timekeeping.read` hoặc `manage`. Ghi: `timekeeping.manage`. Mọi lần ghi có `tk_audit_log`
(`CREATE_/UPDATE_/STOP_SCHOOL_ASSIGNMENT`). Các GET giữ quyền đọc **hoặc** quản lý.

**Phạm vi (máy chủ tự chặn, không tin FE):** trường phải trong `SchoolScope` của admin, người phải có
`timekeeping.self` và **có tiết đã công bố tại chính trường đó**. Người chỉ dạy ở trường khác thì bị từ chối.

| Method, path | Request | Trả về |
|---|---|---|
| `GET /school-assignments` | query `schoolId?`, `userId?`, `status?` | `Assignment[]` |
| `POST /school-assignments` | `{userId, schoolId, slotIds[], from, to}` | `Assignment` |
| `PUT /school-assignments/{id}` | như trên | `Assignment` |
| `POST /school-assignments/{id}/stop` | không | `Assignment` |
| `GET /school-assignments/candidates` | `schoolId` | `[{userId, userName}]` |
| `GET /school-assignments/period-options` | `userId`, `schoolId`, `from?` | `{hasSite, slots[]}` |
| `GET /school-punches` | `date`, `schoolId?` (bỏ = mọi trường trong quyền) | `{rows[]}` |

`candidates` là danh sách người **đang dạy ở trường đó** (28 ngày tới). Đề xuất FE dùng nó thay `GET /admin/users`: API
kia trả cả tenant và đòi `users.read`, mà seed chỉ cấp `timekeeping.manage` cho admin hệ thống và admin LMS, chưa có
vai trò quản lý một trường; quản lý một trường có đọc được danh sách kia hay không tuỳ vai trò được cấp tay.

`Assignment`:
```json
{"id":"a1","userId":"u1","userName":"Nguyễn Văn A","schoolId":"s1","from":"2027-01-04","to":"2027-05-31",
 "status":"ACTIVE","slots":[{"slotId":"3-PM-6","weekday":3,"start":"14:00","end":"15:30",
 "className":"6A1","subjectName":"Tin học","missing":false}]}
```
- `status`: `ACTIVE` | `UPCOMING` | `ENDED` | `STOPPED`.
- `period-options.slots[]` cùng hình dạng, `missing` luôn `false`. Cửa sổ tìm: 28 ngày từ `from` (không sớm hơn hôm
  nay); giờ lấy ở buổi gần nhất.
- `from`–`to` tối đa 366 ngày; khi tạo, hoặc sửa lượt chưa bắt đầu, `from` phải từ hôm nay (`INVALID_DATE_RANGE`).
- Mã lỗi nằm ở field `errors` của envelope.

**Tiết dời, huỷ, bỏ:**

| Lịch đổi | `missing` | Người chấm |
|---|---|---|
| Đổi giờ, cùng thứ/buổi/số tiết | `false` | Khung giờ đi theo |
| Huỷ một buổi (lễ, admin huỷ) | `false` nếu các tuần khác còn | Ngày đó không phải chấm |
| Bỏ hẳn, dời sang thứ hoặc số tiết khác, đổi qua mốc 12:00 | `true` | Không phải chấm cho đến khi admin gán lại |

`missing` = không còn buổi công bố nào khớp trong 28 ngày kể từ ngày muộn hơn giữa hôm nay và `from` (không cắt theo `to`). Lượt `ENDED`/`STOPPED` luôn `false`.

- **Sửa** lượt đã bắt đầu (`from` ≤ hôm nay):
  - Chỉ đổi `to` (≥ hôm nay): sửa ngay trên dòng đó.
  - Đổi tiết: **áp dụng từ ngày mai**. Dòng cũ `to` = hôm nay, dòng mới `from` = ngày mai, `id` mới, trả về `UPCOMING`.
    Hôm nay vẫn theo dòng cũ, kể cả khi đã chấm: một dòng theo dõi, lượt chấm vẫn gắn đúng lượt gán. Không bao giờ có
    `to < from`. `to` mới phải từ ngày mai.
  - Không đổi người, trường; `from` gửi lên phải bằng `from` cũ. Được giữ tiết đang `missing`.
  - Cần sửa ngay hôm nay thì dừng rồi tạo mới.
- **Sửa** lượt chưa bắt đầu: sửa tại chỗ, `from` mới phải từ hôm nay.
- **Dừng**: hiệu lực ngay, gồm cả dòng do đổi tiết mở ra (dòng «từ ngày mai», nối bằng `continues_id`). Lượt gán tạo
  riêng cho thời gian sau không bị dừng theo. Dừng dòng mới cũng dừng dòng nó nối tiếp nếu dòng đó vẫn kết thúc đúng hôm nay (ngày đổi tiết); dòng cũ đã được dời ngày kết thúc thì giữ nguyên. Sửa và dừng cùng một dòng khoá dòng đó, nên sửa không thể huỷ việc dừng.

`GET /school-punches` (người đã nghỉ việc hoặc hết quyền chấm công không có dòng nào chưa chấm; dòng đã chấm vẫn giữ, chiều chưa chấm trả state `null`):
```json
{"rows":[{"date":"2027-01-06","userId":"u1","name":"Nguyễn Văn A","schoolId":"s1","schoolName":"THCS A",
 "periodStart":"2027-01-06T07:00:00Z","periodEnd":"2027-01-06T08:30:00Z","inAt":"2027-01-06T07:05:00Z","outAt":null,
 "lateMinutes":5,"inState":"LATE","outState":"NOT_OPEN","onLeave":false}]}
```
- `inState`: `NOT_OPEN` | `PENDING` | `ON_TIME` | `LATE` | `MISSING`. `outState`: `NOT_OPEN` | `PENDING` | `DONE` |
  `MISSING`. `MISSING` chỉ khi đã quá giờ nhận.
- Nghỉ phép/công tác đã duyệt cả các tiết: có dòng, `onLeave: true`, `inState`/`outState` = `null`. Ngày lễ: không có dòng.
- Dòng đã có lượt chấm dùng khung giờ đã chụp; dòng chưa chấm tính theo lịch hiện tại.
- Một dòng cho mỗi (người, trường, ngày), dù ngày đó đụng hai lượt gán (dừng rồi tạo lại). Giới hạn đã nhận: khi đó chỉ khung giờ của lượt còn
  đang đòi chấm được hiện; khung của lượt đã dừng không có dòng riêng.

**Một lượt (vào hoặc ra) chỉ bắt buộc** khi giờ đóng của nó nằm sau lúc tạo lượt gán và trước lúc dừng (nếu có dừng).
Lượt không bắt buộc và chưa chấm có state `null`, không bao giờ `MISSING`. Cả hai không bắt buộc và không có lượt chấm
thì không có dòng.

| Dừng lúc (tiết 14:00–15:30) | Chưa chấm gì | Đã chấm vào |
|---|---|---|
| Trước 15:30 | Không có dòng | Vào: theo lượt chấm; ra: `null` |
| 15:30 – 16:30 | Vào `MISSING`, ra `null` | Vào: theo lượt chấm; ra: `null` |
| Sau 16:30 | Vào `MISSING`, ra `MISSING` | Ra `MISSING` như ngày thường |

**Giới hạn đã biết:** dòng chưa chấm tính theo lịch **hiện tại**, nên ai sửa hoặc huỷ buổi trong quá khứ thì kết quả
"thiếu" của ngày đó đổi theo. Cách sửa nhỏ nhất nếu cần: thêm bảng ghi lại khung giờ bắt buộc của mỗi ngày, do job
nhắc ghi (một bảng, một migration, làm sau được, chỉ đúng từ ngày bật). Đợt này chấp nhận giới hạn.

**Hai giới hạn nữa, không làm đợt này:** khung giờ chấm ra chạm nửa đêm thì bị cắt ở 23:59:59;
dừng riêng một dòng nối tiếp còn `UPCOMING` không đụng dòng của hôm nay.

**Hai admin cùng sửa một lượt gán chưa bắt đầu:** lần lưu sau cùng thắng; nhật ký thao tác giữ cả hai. Chấp nhận, hiếm gặp.

**Trường không còn địa điểm đang bật:** không ai chấm được, nên chiều chưa chấm trả state `null` (không «Thiếu»); lượt
đã chấm giữ nguyên, bật lại địa điểm thì state tính lại. Giới hạn đã nhận: không lưu địa điểm tắt từ lúc nào, nên ngày cũ
chưa chấm của trường đó cũng hiện `null`.

**Thêm khoảng ngày (nếu chủ dự án muốn ngay):** cùng API nhận `from`, `to` (tối đa 31 ngày) thay `date`; phải thêm
phân trang, gom lễ và nghỉ theo từng ngày, test biên khoảng; FE thêm chọn khoảng ngày và cột ngày. Bảng dữ liệu không
đổi và `date` đã có trong dòng, nên làm sau chỉ là thêm. Xuất file là việc riêng nữa. Đề xuất: chưa làm.

Lỗi admin:

| HTTP | code | Khi nào |
|---|---|---|
| 400 | `INVALID_USERS`, `SCHOOL_REQUIRED` | Thiếu người hoặc trường |
| 400 | `INVALID_SLOTS` | Rỗng, quá 30, trùng, hoặc không có trong lịch dạy |
| 400 | `INVALID_DATE_RANGE` | Thiếu ngày, ngược, quá dài, hoặc `to` đã qua |
| 403 | `SCHOOL_SCOPE_FORBIDDEN` | Trường ngoài phạm vi |
| 404 | `NOT_FOUND` | Trường hoặc lượt gán không thuộc tenant |
| 409 | `ASSIGNMENT_OVERLAP` | Đã có lượt gán cùng người, trường, trùng ngày |
| 409 | `ASSIGNMENT_STOPPED` | Sửa lượt đã dừng hoặc đã hết hạn |
| 422 | `SCHOOL_HAS_NO_SITE` | Trường chưa có địa điểm chấm đang bật |
| 422 | `USER_CANNOT_PUNCH` | Người không có `timekeeping.self` |
| 422 | `NO_PERIODS_AT_SCHOOL` | Người không có tiết tại trường này |
| 503 | `SCHEDULE_UNAVAILABLE` | Không đọc được lịch dạy |

### 3.2 Người chấm (`/api/v1/timekeeping/me`, quyền `timekeeping.self`)

**`GET /today`** thêm `schoolPunches[]` (rỗng nếu không phải chấm: không được gán, lễ, nghỉ, tiết huỷ). Field cũ giữ
nguyên. **`today.reminder` chỉ nói về công ngày**; nhắc tại trường nằm trong `schoolPunches[].reminder`, nên FE bản cũ
không hiện nhầm.

```json
{"schoolPunches":[{
  "schoolId":"s1","schoolName":"THCS A",
  "sites":[{"id":"st1","name":"Cổng chính","lat":10.7,"lng":106.6,"radiusM":150}],
  "periodStart":"2027-01-06T07:00:00Z","periodEnd":"2027-01-06T08:30:00Z",
  "inOpensAt":"2027-01-06T06:00:00Z","inClosesAt":"2027-01-06T08:30:00Z",
  "outOpensAt":"2027-01-06T08:30:00Z","outClosesAt":"2027-01-06T09:30:00Z",
  "in":null,"out":null,"nextDirection":"IN","blockCode":null,"blockReason":null,
  "lateMinutesIfNow":0,"reminder":"IN"}]}
```
- `in`: `{serverTime, lateMinutes}`; `out`: `{serverTime}`.
- `nextDirection`: `IN` | `OUT` | `null`. `reminder`: `IN` | `OUT` | `null`.
- `blockCode`: `NOT_OPEN_YET` | `WINDOW_CLOSED` | `PERIOD_LOCKED` | `ALREADY_OUT` | `NO_SITE` | `null`, kèm `blockReason`.
  Có nút bấm khi `nextDirection` khác `null` và `blockCode` là `null`.
- `lateMinutesIfNow`: số phút trễ nếu chấm vào ngay bây giờ (cho dòng «lượt này sẽ ghi trễ»). FE không tự tính giờ;
  chỉ cần tải lại `today` khi tới một trong các mốc trên.
- `maxAccuracyM` dùng field sẵn có của `today`.

**`POST /school-punches`**: JSON, header `Idempotency-Key` bắt buộc (tối đa 100 ký tự).
```json
{"schoolId":"s1","direction":"IN","lat":10.7001,"lng":106.6001,"accuracyM":20,"mockReported":false}
```
```json
{"direction":"IN","serverTime":"2027-01-06T07:05:00Z","lateMinutes":5,"siteName":"Cổng chính","distanceM":40,
 "alreadyPunched":false,"messageVi":"Đã chấm vào, trễ 5 phút"}
```
Cùng key: trả lại lượt cũ. Key khác nhưng đã có lượt cùng chiều: trả lượt đó, `alreadyPunched: true`.

| HTTP | code | Khi nào |
|---|---|---|
| 400 | `IDEMPOTENCY_KEY_REQUIRED`, `INVALID_PUNCH` | Như chấm công ngày |
| 409 | `PERIOD_LOCKED` | Kỳ của trường đó đã chốt |
| 422 | `ASSIGNMENT_NOT_FOUND` | Hôm nay không phải chấm tại trường này |
| 422 | `OUTSIDE_PUNCH_WINDOW` | Chưa mở hoặc đã đóng |
| 422 | `NO_SITE` | Trường không còn địa điểm đang bật |
| 422 | `LOCATION_REQUIRED` | Không có toạ độ |
| 422 | `MOCK_LOCATION` | Vị trí nghi giả lập |
| 422 | `GPS_TOO_WEAK` | Thiếu độ chính xác hoặc kém hơn 100 m |
| 422 | `OUTSIDE_PUNCH_ZONE` | Ngoài bán kính; câu báo ghi số mét |
| 503 | `SCHEDULE_UNAVAILABLE` | Không đọc được lịch dạy |

Bị từ chối thì không lưu gì. Nhiều địa điểm: nhận nếu nằm trong bán kính của bất kỳ địa điểm nào (lấy gần nhất).
Không nhận chấm tại trường khi offline: giờ luôn là giờ máy chủ lúc nhận.

## 4. Luật giờ
`S` = giờ bắt đầu tiết được gán đầu tiên, `E` = giờ hết tiết được gán cuối, tại **một trường trong một ngày**.
Một tiết khớp khi cùng trường, cùng thứ, cùng buổi và khoảng số tiết của nó **giao** với khối tiết đã công bố
(tiết 6–7 dời sang 7–8 cùng buổi vẫn đi theo: người đó vẫn dạy ở trường buổi ấy, và khối tách đôi cần luật này).
`slots` giữ thêm `periodCount`: khối 6–7 bị tách thành 6 và 7 thì cả hai vẫn bắt buộc; hai khối gộp lại thì một khối
khớp cả hai. `slotId` = số tiết đầu khối, không trùng nhau trong một lượt gán; hai sự kiện cùng tiết đầu gộp làm một
lựa chọn. Số tiết đánh lại theo buổi (nhập hàng loạt) có thể làm tiết chiều 1 và tối 1 trùng khoá: chấp nhận. Vai trò dạy chính hay
trợ giảng đều tính.

**Ba mốc cài đặt chung** (chủ dự án chốt 31/12/2026; màn cài đặt chấm công, API `company-settings`, cột trên dòng
chính sách công ty của `tk_policies`, `V276`). Trường riêng không có giá trị riêng.

| Field | Mặc định | Khoảng |
|---|---|---|
| `schoolInOpensBeforeMin`: mở chấm vào trước tiết đầu | 60 | 5 – 240 |
| `schoolInRemindBeforeMin`: nhắc chấm vào trước tiết đầu | 30 | 0 – giá trị mở |
| `schoolOutClosesAfterMin`: đóng chấm ra sau tiết cuối | 60 | 5 – 240 |

Field không gửi thì giữ giá trị đã lưu; nhắc sớm hơn mở bị từ chối (`OUT_OF_RANGE`). Mỗi ngày dùng dòng chính sách
đang hiệu lực **của ngày đó**, nên đổi cài đặt không đổi kết quả ngày đã qua. Khung giờ không vượt ra ngoài ngày:
mở từ 00:00, đóng muộn nhất 23:59:59. Chỉ `SchoolDay` tính khung giờ, nên nút, trang theo dõi, popup và job như nhau.

Ví dụ tiết 14:00–15:30, giá trị mặc định:

| Bấm lúc | Lượt | Kết quả |
|---|---|---|
| 12:59:59 | vào | Từ chối, mở lúc 13:00 |
| 13:00:00 | vào | Nhận, đúng giờ (chưa nhắc) |
| 13:30:00 | vào | Nhận, đúng giờ; bắt đầu nhắc nếu chưa chấm |
| 14:00:59 | vào | Nhận, đúng giờ (tính phút tròn) |
| 14:01:00 | vào | Nhận, trễ 1 phút |
| 14:05:00 | vào | Nhận, trễ 5 phút |
| 15:30:00 | vào | Nhận, trễ 90 phút |
| 15:30:01 | vào | Từ chối, đã hết giờ chấm vào |
| 15:29:59 | ra | Từ chối, mở lúc 15:30 |
| 15:30:00 – 16:30:00 | ra | Nhận |
| 16:30:01 | ra | Từ chối |

- Nhiều tiết cùng trường (8:00–8:45 và 14:00–15:30): vào 7:00–15:30, ra 15:30–16:30.
- Hai trường một ngày: hai cặp độc lập, khung giờ có thể chồng nhau.
- Chưa chấm vào vẫn chấm ra được; admin thấy "thiếu vào".

**Lịch đổi:** đổi giờ cùng thứ, buổi, số tiết thì khung giờ đi theo; huỷ thì không phải chấm; dời sang thứ hoặc số tiết
khác thì tiết cũ coi như huỷ, admin thấy `missing: true` để gán lại. Đổi lịch sau khi đã chấm vào:
`late_minutes` giữ như lúc chấm, khung chấm ra theo lịch mới.

## 5. Trường hợp đặc biệt
| Tình huống | Chấm và nhắc | Admin thấy |
|---|---|---|
| Ngày lễ (chung hoặc của trường đó) | Không phải chấm | Không có dòng |
| Chưa chấm vào | Vẫn chấm ra được trong giờ ra | `inState: MISSING`, «Thiếu vào» |
| Thứ 7 đặt là nghỉ nhưng lịch vẫn công bố tiết | Vẫn phải chấm (lịch dạy quyết định) | Theo lượt chấm |
| Nghỉ phép hoặc công tác đã duyệt, cả ngày | Không phải chấm | `onLeave: true` |
| Nghỉ nửa ngày | Bỏ các tiết thuộc buổi nghỉ, tính `S`/`E` từ tiết còn lại | Theo tiết còn lại |
| WFH đã duyệt | Vẫn phải chấm (có tiết tại trường) | Theo lượt chấm |
| Kỳ của trường đã chốt | `PERIOD_LOCKED`, không nhắc | Vẫn xem được |
| Lượt gán đã dừng | Không còn từ lúc dừng | Giữ lượt đã chấm |
| Trường mất hết địa điểm | `NO_SITE`, không nhắc | `hasSite: false` khi sửa |
| Ngoài vùng, GPS yếu, vị trí giả | Từ chối kèm lý do, thử lại được | Chưa chấm thì "thiếu" |

`SiteShiftConfigService.deleteSite`: địa điểm đã có lượt tại trường thì tắt chứ không xoá (như với `tk_punches`).

## 6. Nhắc
Một job mới `SchoolPunchReminderJob` (`PunchReminderJob` giữ nguyên, không đổi một dòng hành vi): cùng cron 5 phút,
`ClusterJobLock` riêng `timekeeping-school-punch-reminder`, chỉ người đang hoạt động có `timekeeping.self` và có lượt gán.
Job không đọc lịch dạy khi hôm nay không tiết nào đã gán bắt đầu (theo giờ lưu lúc gán) trong vòng
`schoolInOpensBeforeMin` + 2 giờ tới (2 giờ chừa cho tiết bị đổi giờ trong cùng ô). Tiết dời sớm hơn thế thì lời nhắc
vào đến trễ.

| | Nhắc vào | Nhắc ra |
|---|---|---|
| Khi nào | Từ `S − nhắc` nếu chưa chấm vào | Từ `E` nếu **đã chấm vào** và chưa chấm ra (như `PunchReminders.due`) |
| Hết hạn | Sớm hơn trong hai mốc: `S + 90'`, `E` | `E + đóng` |
| Khoá chống trùng | `tk-school-in:{userId}:{schoolId}:{date}` | `tk-school-out:{userId}:{schoolId}:{date}` |
| Tiêu đề | Bạn chưa chấm vào tại trường | Bạn chưa chấm ra tại trường |

Loại sự kiện dùng lại `TIMEKEEPING_PUNCH_REMINDER` / `TIMEKEEPING_PUNCH_OUT_REMINDER`, `sourceType`
`timekeeping_school_assignment`, mở `/teacher/timekeeping#tai-truong-<schoolId>` (nhiều trường một ngày thì màn dừng đúng thẻ của trường được nhắc; FE vẫn nhận `#tai-truong` trơn; FE đề xuất `/timekeeping#tai-truong`; đường đó
chỉ là chuyển hướng, trỏ thẳng để không mất `#`). Đã kiểm: `PunchReminderJob` hiện gửi `/teacher/timekeeping` cho
**mọi** người, kể cả nhân sự dùng cổng AMS, không tách theo cổng; lời nhắc tại trường làm y như vậy. Đẩy bằng `PunchReminders.push(hạn)`. Popup đọc
`schoolPunches[].reminder`, tính bằng cùng một hàm với job. Ngày lễ: tách `PunchReminders.holiday(...)` từ `dayOff` để
dùng chung, `dayOff` giữ nguyên kết quả. Nút nhắc tay của #615 không nhắc lượt tại trường (ngoài phạm vi).

## 7. Công ngày không đổi
Code mới nằm trong `timekeeping/internal/school/` và hai repository mới. Thêm luật ArchUnit: chỉ package đó và
`SchoolAssignmentService`, `SiteShiftConfigService` được phụ thuộc `TkSchool*`. Vì vậy **không** đọc dữ liệu mới: `DayAggregationService`,
`DailyCloseJob`, `TimesheetService`, `PeriodLockService`, `DayCorrectionService`, `PunchReviewService`, `PunchService`,
`PunchReminderJob`, `AdminReminderService`, `TodayDashboardService`, và xuất file. `SelfViewService.today` chỉ gọi
service mới để điền `schoolPunches`; `month` và `day` không đổi.

## 8. Đã chốt (30/12/2026)
| # | Câu hỏi | Chốt |
|---|---|---|
| 1 | Lượt vào trễ nhận tới lúc nào? | Tới hết tiết được gán cuối, ghi số phút trễ |
| 2 | Quên chấm vào | Vẫn chấm ra được; admin thấy «Thiếu vào», không bao giờ là «Đủ». **Chỉ nhắc ra cho người đã chấm vào** (job, popup, `schoolPunches[].reminder`) |
| 3 | Tiết dời sang ngày khác | Không tự đi theo; admin thấy `missing: true` rồi gán lại. Đổi giờ cùng thứ, buổi, số tiết thì đi theo |
| 4 | Nghỉ phép nửa ngày | Chỉ miễn tiết của buổi nghỉ |
| 5 | Thứ 7 công ty đặt là nghỉ | Vẫn chấm nếu lịch đã công bố có tiết được gán |
| 6 | Theo dõi | Đợt này xem theo từng ngày |
| 7 | Giờ nhắc (lead chốt) | Vào: trước tiết đầu đúng số phút cài đặt (`schoolInRemindBeforeMin`, mặc định 30), hết hạn 90 phút sau khi tiết đầu bắt đầu hoặc khi hết tiết cuối; ra: lúc hết tiết cuối. Mỗi trường, mỗi loại một lần/ngày |
| 8 | Ảnh khuôn mặt (lead chốt) | Không, chỉ vị trí |

## 9. Kiểm tra (giai đoạn 2, viết test trước)
Đúng từng mốc ở mục 4; bán kính bằng đúng `radiusM` và hơn 1 m; GPS 100 và 101 m; bấm đúp và cùng key; không được gán;
khác trường, khác tenant (RLS); kỳ chốt; lễ, nghỉ, nửa ngày; đủ bốn lượt mà công ngày vẫn 1 và đi muộn không đổi; nhắc
đúng người, đúng một lần; dừng và sửa lượt gán giữ lịch sử; ArchUnit mục 7; contract chỉ thêm.

## 10. Khác với thiết kế FE
FE giữ nguyên tên trường, mã lỗi và `slotId`/`from`/`to`. Các điểm khác hoặc thêm:

| # | Khác | Lý do |
|---|---|---|
| 1 | Thêm `GET /school-assignments/candidates` thay cho danh sách nhân sự chung trong hộp thoại gán | API chung trả cả tenant, đòi quyền khác |
| 2 | `period-options` nhận thêm `from` (không bắt buộc) | Gán cho tương lai phải đọc lịch của lúc đó |
| 3 | `slotId` là chuỗi `thứ-AM/PM-số tiết`, FE coi như chuỗi mờ | Khoá giữ được khi đăng lại lịch |
| 4 | `blockCode` thêm `NO_SITE`; lỗi chấm thêm `LOCATION_REQUIRED`, `MOCK_LOCATION`, `NO_SITE`, `SCHEDULE_UNAVAILABLE` | Trường hợp FE chưa liệt kê; FE hiện câu của máy chủ |
| 5 | Thêm `lateMinutesIfNow` | Dòng «sẽ ghi trễ» mà FE không tự so giờ |
| 6 | `POST` trả thêm `siteName`, `distanceM`, `alreadyPunched`, `messageVi` | Thông báo sau khi bấm |
| 7 | `inState`/`outState` thêm `NOT_OPEN` | FE không phải so giờ để chọn «Chưa tới giờ» hay «Đang chờ» |
| 8 | Dòng theo dõi thêm `date`; `onLeave: true` thì hai state là `null` | Sau này thêm khoảng ngày không phải đổi |
| 9 | Đổi tiết của lượt đã bắt đầu áp dụng từ ngày mai, trả `id` mới (`UPCOMING`); dừng thì dừng cả dòng nối tiếp | Giữ lịch sử, hôm nay không lẫn; FE tải lại danh sách và nên ghi «áp dụng từ ngày mai» |
| 10 | Thông báo đẩy mở `/teacher/timekeeping#tai-truong-<schoolId>` | Không qua chuyển hướng |
