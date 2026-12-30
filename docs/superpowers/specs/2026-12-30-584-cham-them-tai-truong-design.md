# 584 (phần 2): chấm thêm vào/ra tại trường

Trạng thái: **chờ duyệt**. Ticket: eduriseglobalvn/erg-system#584 (mục 2–8). Nhánh gốc: `dev`.

Admin gán **người + trường + các tiết hằng tuần + từ ngày – đến ngày**. Người đó chấm thêm một cặp vào/ra tại trường
mỗi ngày có tiết được gán. Không cộng, không trừ công; thiếu hoặc trễ chỉ để admin xem.

## 1. Đã đối chiếu với `origin/dev` (0a01de6e)
- `PunchValidator.check` kiểm tra bán kính và GPS tối đa 100 m, code chính không còn gọi: dùng lại.
- `PunchService` gộp "chấm vào lần hai" thành lượt đầu; `tk_punches` được `DayAggregationService` đọc hết: **lưu riêng**.
- Lịch dạy là các sự kiện theo ngày cụ thể (`teaching_schedule_events`), đăng lại lịch thì sinh id mới: **không gán theo id sự kiện**.
- Sau #615: `PunchReminders.push(Instant)` và `excuses` là chung; `excuses` tính cả WFH, còn nhắc tay chỉ tính nghỉ phép và công tác.
- Phần giải trình đi muộn/về sớm mới gộp sửa đơn `EXPLANATION` và cách tính công ngày; cả hai chỉ đọc `tk_punches`,
  không liên quan lượt tại trường.

## 2. Dữ liệu
Một migration mới `V<n>__timekeeping_school_punches.sql` (**xin Lead cấp số**; mới nhất trên `dev` là V273). Chỉ thêm bảng.

**`tk_school_assignments`**: `id`, `tenant_id`, `school_id`, `user_id`, `slots jsonb`, `starts_on date`, `ends_on date`
(`ends_on >= starts_on`), `stopped_at timestamptz`, `stopped_by`, `created_by`, `created_at`, `updated_at`.
Index `(tenant_id, user_id)`, `(tenant_id, school_id)`.

`slots` = `[{"weekday":1..7,"part":"AM"|"PM","periodNo":1..12}]`. `part` theo đúng luật có sẵn của nghỉ nửa ngày
(`AffectedPeriodsService.inPart`: bắt đầu trước 12:00 là AM). Giờ **không lưu**, lấy theo lịch đã công bố.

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
ngày `yyyy-MM-dd`, `weekday` 1 = thứ 2.

### 3.1 Admin (`/api/v1/timekeeping/admin`)
Đọc: `timekeeping.read` hoặc `manage` (như các API đọc hiện có). Ghi: `timekeeping.manage`. Chỉ trường trong phạm vi
(`SchoolScope`); mọi lần ghi có `tk_audit_log` (`CREATE_/UPDATE_/STOP_SCHOOL_ASSIGNMENT`).

| Method, path | Request | Trả về |
|---|---|---|
| `GET /school-assignments` | query `schoolId?`, `userId?`, `status?` | `Assignment[]` |
| `POST /school-assignments` | `AssignmentCommand` | `Assignment` |
| `PUT /school-assignments/{id}` | `AssignmentCommand` | `Assignment` |
| `POST /school-assignments/{id}/stop` | không | `Assignment` |
| `GET /school-assignments/period-options` | `userId`, `schoolId`, `from`, `to` (tối đa 31 ngày) | `PeriodOption[]` |
| `GET /school-punches` | `from`, `to` (tối đa 31 ngày), `schoolId?`, `userId?`, `filter?` | `SchoolPunchRow[]` |

`AssignmentCommand`: `{userId, schoolId, slots, startDate, endDate}`, đều bắt buộc; `endDate` cách `startDate` tối đa 366 ngày.

```json
{"id":"a1","userId":"u1","userName":"Nguyễn Văn A","schoolId":"s1","schoolName":"THCS A",
 "slots":[{"weekday":3,"part":"PM","periodNo":6}],"startDate":"2027-01-04","endDate":"2027-05-31",
 "status":"ACTIVE","createdByName":"Admin B","createdAt":"2026-12-30T02:00:00Z","stoppedAt":null,"warnings":[]}
```
- `status`: `UPCOMING` | `ACTIVE` | `ENDED` | `STOPPED`.
- `warnings`: `NO_ACTIVE_SITE`, `SLOT_NOT_IN_TIMETABLE` (tiết đã gán không còn trong lịch 14 ngày tới).
- **Sửa** lượt gán đã bắt đầu: dòng cũ kết thúc hôm qua, tạo dòng mới từ hôm nay (trả `id` mới), để lịch sử không bị
  tính lại. Đã bắt đầu thì không đổi được người và trường. Hôm nay đã chấm vào thì lượt đó vẫn giữ.
- **Dừng**: từ lúc đó không còn lượt tại trường, kể cả hôm nay; lượt đã chấm vẫn giữ và vẫn hiện cho admin.

`PeriodOption` (gộp các tiết đã công bố của người đó tại trường đó):
```json
{"weekday":3,"part":"PM","periodNo":6,"start":"14:00","end":"15:30","className":"6A1","subject":"Tin học"}
```

`SchoolPunchRow`: một dòng cho mỗi người, trường, ngày phải chấm (hoặc đã có lượt chấm).
```json
{"assignmentId":"a1","userId":"u1","userName":"Nguyễn Văn A","schoolId":"s1","schoolName":"THCS A",
 "date":"2027-01-06","firstPeriodStart":"2027-01-06T07:00:00Z","lastPeriodEnd":"2027-01-06T08:30:00Z",
 "inState":"LATE","outState":"PENDING","lateMinutes":5,
 "in":{"id":"p1","direction":"IN","serverTime":"2027-01-06T07:05:00Z","siteName":"Cổng chính","distanceM":40,"lateMinutes":5},
 "out":null}
```
- `inState`: `ON_TIME` | `LATE` | `MISSING` | `PENDING`. `outState`: `DONE` | `MISSING` | `PENDING` (còn trong giờ nhận).
- `filter`: `COMPLETE` | `MISSING_IN` | `MISSING_OUT` | `LATE`. Một dòng vừa trễ vừa thiếu ra khớp cả hai bộ lọc.
- Ngày được miễn (mục 5) không có dòng. Dòng đã có lượt chấm dùng khung giờ đã chụp; dòng chưa chấm tính theo lịch hiện tại.

Lỗi admin:

| HTTP | code | Khi nào |
|---|---|---|
| 400 | `INVALID_USERS`, `SCHOOL_REQUIRED` | Thiếu người hoặc trường |
| 400 | `INVALID_SLOTS` | Rỗng, quá 30, trùng, ngoài miền giá trị, hoặc không có trong lịch dạy của người đó |
| 400 | `INVALID_DATE_RANGE` | Thiếu ngày, ngược, quá dài, hoặc `endDate` đã qua |
| 403 | `SCHOOL_SCOPE_FORBIDDEN` | Trường ngoài phạm vi |
| 404 | `NOT_FOUND` | Trường hoặc lượt gán không thuộc tenant |
| 409 | `ASSIGNMENT_OVERLAP` | Đã có lượt gán cùng người, trường, trùng ngày |
| 409 | `ASSIGNMENT_STOPPED` | Sửa lượt đã dừng hoặc đã hết hạn |
| 422 | `SCHOOL_HAS_NO_SITE` | Trường chưa có địa điểm chấm đang bật |
| 422 | `USER_CANNOT_PUNCH` | Người không có `timekeeping.self` |
| 503 | `SCHEDULE_UNAVAILABLE` | Không đọc được lịch dạy |

### 3.2 Người chấm (`/api/v1/timekeeping/me`, quyền `timekeeping.self`)

**`GET /today`** thêm một field `schoolPunches` (mảng, rỗng nếu không phải chấm). Field cũ giữ nguyên.

```json
{"schoolPunches":[{
  "assignmentId":"a1","schoolId":"s1","schoolName":"THCS A",
  "sites":[{"id":"st1","name":"Cổng chính","lat":10.7,"lng":106.6,"radiusM":150}],
  "periods":[{"start":"2027-01-06T07:00:00Z","end":"2027-01-06T08:30:00Z","className":"6A1","subject":"Tin học","room":null}],
  "inOpensAt":"2027-01-06T06:30:00Z","firstPeriodStart":"2027-01-06T07:00:00Z",
  "lastPeriodEnd":"2027-01-06T08:30:00Z","outClosesAt":"2027-01-06T09:00:00Z",
  "in":null,"out":null,"nextDirection":"IN","blockCode":null,"blockReason":null,"reminder":"IN"}]}
```
- `nextDirection`: `IN` | `OUT` | `null`. `reminder`: `IN` | `OUT` | `null`.
- `blockCode`: `NOT_OPEN_YET` | `WINDOW_CLOSED` | `PERIOD_LOCKED` | `ALREADY_OUT` | `NO_SITE` | `null`, kèm `blockReason`.

**`POST /school-punches`**: JSON, header `Idempotency-Key` bắt buộc (tối đa 100 ký tự).
```json
{"schoolId":"s1","direction":"IN","lat":10.7001,"lng":106.6001,"accuracyM":20,"mockReported":false}
```
```json
{"alreadyPunched":false,"punch":{"id":"p1","direction":"IN","serverTime":"2027-01-06T07:05:00Z",
 "siteName":"Cổng chính","distanceM":40,"lateMinutes":5},"messageVi":"Đã chấm vào, trễ 5 phút"}
```
Cùng key: trả lại lượt cũ. Key khác nhưng đã có lượt cùng chiều: trả lượt đó, `alreadyPunched: true`.

| HTTP | code | Khi nào |
|---|---|---|
| 400 | `IDEMPOTENCY_KEY_REQUIRED`, `INVALID_PUNCH` | Như chấm công ngày |
| 409 | `PERIOD_LOCKED` | Kỳ của trường đó đã chốt |
| 422 | `NOT_ASSIGNED` | Hôm nay không phải chấm tại trường này (gồm lễ, nghỉ, tiết huỷ, đã dừng) |
| 422 | `OUTSIDE_PUNCH_WINDOW` | Chưa mở hoặc đã đóng |
| 422 | `NO_SITE` | Trường không còn địa điểm đang bật |
| 422 | `LOCATION_REQUIRED` | Không có toạ độ |
| 422 | `MOCK_LOCATION` | Vị trí nghi giả lập |
| 422 | `POOR_GPS_ACCURACY` | Thiếu độ chính xác hoặc kém hơn 100 m |
| 422 | `OUTSIDE_ZONE` | Ngoài bán kính; thông báo ghi số mét |
| 503 | `SCHEDULE_UNAVAILABLE` | Không đọc được lịch dạy |

Bị từ chối thì không lưu gì. Nhiều địa điểm: nhận nếu nằm trong bán kính của bất kỳ địa điểm nào (lấy gần nhất).
Không nhận chấm tại trường khi offline: giờ luôn là giờ máy chủ lúc nhận.

## 4. Luật giờ
`S` = giờ bắt đầu tiết được gán đầu tiên, `E` = giờ hết tiết được gán cuối, tại **một trường trong một ngày**.
Một tiết khớp khi cùng trường, cùng thứ, cùng buổi và `periodNo` nằm trong khối tiết đã công bố. Vai trò dạy chính hay
trợ giảng đều tính.

Ví dụ tiết 14:00–15:30:

| Bấm lúc | Lượt | Kết quả |
|---|---|---|
| 13:29:59 | vào | Từ chối, mở lúc 13:30 |
| 13:30:00 | vào | Nhận, đúng giờ |
| 14:00:59 | vào | Nhận, đúng giờ (tính phút tròn) |
| 14:01:00 | vào | Nhận, trễ 1 phút |
| 14:05:00 | vào | Nhận, trễ 5 phút |
| 15:30:00 | vào | Nhận, trễ 90 phút |
| 15:30:01 | vào | Từ chối, đã hết giờ chấm vào (*đề xuất*) |
| 15:29:59 | ra | Từ chối, mở lúc 15:30 |
| 15:30:00 – 16:00:00 | ra | Nhận |
| 16:00:01 | ra | Từ chối |

- Nhiều tiết cùng trường (8:00–8:45 và 14:00–15:30): vào 7:30–15:30, ra 15:30–16:00.
- Hai trường một ngày: hai cặp độc lập, khung giờ có thể chồng nhau.
- Chưa chấm vào vẫn chấm ra được; admin thấy "thiếu vào".

**Lịch đổi:** đổi giờ cùng thứ, buổi, số tiết thì khung giờ đi theo; huỷ thì không phải chấm; dời sang thứ hoặc số tiết
khác thì tiết cũ coi như huỷ, admin thấy cảnh báo `SLOT_NOT_IN_TIMETABLE` để gán lại. Đổi lịch sau khi đã chấm vào:
`late_minutes` giữ như lúc chấm, khung chấm ra theo lịch mới.

## 5. Trường hợp đặc biệt
| Tình huống | Chấm và nhắc | Admin thấy |
|---|---|---|
| Ngày lễ (chung hoặc của trường đó) | Không phải chấm | Không có dòng |
| Thứ 7 đặt là nghỉ nhưng lịch vẫn công bố tiết | Vẫn phải chấm (lịch dạy quyết định) | Theo lượt chấm |
| Nghỉ phép hoặc công tác đã duyệt, cả ngày | Không phải chấm | Không có dòng |
| Nghỉ nửa ngày | Bỏ các tiết thuộc buổi nghỉ, tính `S`/`E` từ tiết còn lại | Theo tiết còn lại |
| WFH đã duyệt | Vẫn phải chấm (có tiết tại trường) | Theo lượt chấm |
| Kỳ của trường đã chốt | `PERIOD_LOCKED`, không nhắc | Vẫn xem được |
| Lượt gán đã dừng | Không còn từ lúc dừng | Giữ lượt đã chấm |
| Trường mất hết địa điểm | `NO_SITE`, không nhắc | Cảnh báo `NO_ACTIVE_SITE` |
| Ngoài vùng, GPS yếu, vị trí giả | Từ chối kèm lý do, thử lại được | Chưa chấm thì "thiếu" |

`SiteShiftConfigService.deleteSite`: địa điểm đã có lượt tại trường thì tắt chứ không xoá (như với `tk_punches`).

## 6. Nhắc
Một job mới `SchoolPunchReminderJob` (`PunchReminderJob` giữ nguyên, không đổi một dòng hành vi): cùng cron 5 phút,
`ClusterJobLock` riêng `timekeeping-school-punch-reminder`, chỉ người đang hoạt động có `timekeeping.self` và có lượt gán.

| | Nhắc vào | Nhắc ra |
|---|---|---|
| Khi nào | Từ `S − 30'` nếu chưa chấm vào | Từ `E` nếu chưa chấm ra (kể cả chưa chấm vào) |
| Hết hạn | Sớm hơn trong hai mốc: `S − 30' + 2 giờ`, `E` | `E + 30'` |
| Khoá chống trùng | `tk-school-in:{userId}:{schoolId}:{date}` | `tk-school-out:{userId}:{schoolId}:{date}` |
| Tiêu đề | Bạn chưa chấm vào tại trường | Bạn chưa chấm ra tại trường |

Loại sự kiện dùng lại `TIMEKEEPING_PUNCH_REMINDER` / `TIMEKEEPING_PUNCH_OUT_REMINDER`, `sourceType`
`timekeeping_school_assignment`, mở `/teacher/timekeeping`. Đẩy bằng `PunchReminders.push(hạn)`. Popup đọc
`schoolPunches[].reminder`, tính bằng cùng một hàm với job. Ngày lễ: tách `PunchReminders.holiday(...)` từ `dayOff` để
dùng chung, `dayOff` giữ nguyên kết quả. Nút nhắc tay của #615 không nhắc lượt tại trường (ngoài phạm vi).

## 7. Công ngày không đổi
Code mới nằm trong `timekeeping/internal/school/` và hai repository mới. Thêm luật ArchUnit: chỉ package đó và
`SiteShiftConfigService` được phụ thuộc `TkSchool*`. Vì vậy **không** đọc dữ liệu mới: `DayAggregationService`,
`DailyCloseJob`, `TimesheetService`, `PeriodLockService`, `DayCorrectionService`, `PunchReviewService`, `PunchService`,
`PunchReminderJob`, `AdminReminderService`, `TodayDashboardService`, và xuất file. `SelfViewService.today` chỉ gọi
service mới để điền `schoolPunches`; `month` và `day` không đổi.

## 8. Cần chủ dự án quyết
| # | Câu hỏi | Ví dụ | Đề xuất |
|---|---|---|---|
| 1 | Lượt vào trễ nhận tới lúc nào? | Tiết 14:00–15:30, 15:20 mới tới | Tới hết tiết (15:30), ghi trễ 80 phút |
| 2 | Nhắc chấm vào lúc nào? | Mở chấm 13:30, tiết 14:00 | Lúc mở (13:30): còn kịp đến đúng giờ |
| 3 | Tiết bị dời sang hôm khác có tự đi theo không? | Thứ 4 tiết 6 dời sang thứ 5 | Không; admin được cảnh báo và gán lại |
| 4 | Nghỉ phép nửa ngày thì sao? | Nghỉ sáng, chiều vẫn dạy | Chỉ miễn tiết buổi nghỉ, chiều vẫn chấm |
| 5 | Quên chấm vào thì có nhận và nhắc chấm ra không? | Tới dạy nhưng quên bấm | Có |
| 6 | Thứ 7 "nghỉ" của công ty mà vẫn có tiết ở trường? | Lớp bù sáng thứ 7 | Vẫn chấm, vì lịch dạy đã công bố |

## 9. Kiểm tra (giai đoạn 2, viết test trước)
Đúng từng mốc ở mục 4; bán kính bằng đúng `radiusM` và hơn 1 m; GPS 100 và 101 m; bấm đúp và cùng key; không được gán;
khác trường, khác tenant (RLS); kỳ chốt; lễ, nghỉ, nửa ngày; đủ bốn lượt mà công ngày vẫn 1 và đi muộn không đổi; nhắc
đúng người, đúng một lần; dừng và sửa lượt gán giữ lịch sử; ArchUnit mục 7; contract chỉ thêm.
