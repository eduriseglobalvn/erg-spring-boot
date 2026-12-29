# Lịch sử nhắc chấm công (ticket 615) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Admin nhắc được mọi người chưa chấm vào, mỗi lần bấm gửi thật, và luôn thấy đã nhắc ai, mấy lần, bao lâu rồi.

**Architecture:** BE ghi mỗi lần nhắc vào `tk_audit_log` có sẵn và trả thêm dữ liệu trong `GET /admin/today`. FE dùng dữ liệu đó ở ba chỗ: "Cần xử lý ngay", danh sách "Chưa chấm" và khối "Đã nhắc hôm nay". Một hook chung lo việc bấm nhắc.

**Tech Stack:** Java 25, Spring Boot, PostgreSQL 17; React, MUI, TanStack Query, vitest.

**Spec:** `docs/superpowers/specs/2026-12-29-615-lich-su-nhac-cham-cong-design.md` (đã duyệt 29/12/2026)

## Tổng quan ba phần

| | Phần A: BE (Task 1–3) | Phần B: FE (Task 4–6) | Phần C: kiểm tra (Task 7) |
|---|---|---|---|
| Làm gì | Sửa lệnh nhắc, ghi lịch sử, mở rộng người được nhắc, cập nhật contract | Nút Nhắc / Nhắc lại, ghi chú tiết, khối "Đã nhắc hôm nay" | Chạy thật trên Chrome, review ở session mới |
| Vì sao | Lần bấm 2 hiện không gửi gì | Admin không thấy dấu vết đã nhắc | Bằng chứng trước khi merge |
| Kết quả | API trả `reminders`, `canRemind`, `periodNote` | Desktop và điện thoại hiện đúng | Ảnh, DB, kết quả review |
| Cần sẵn | Docker; không migration, không biến môi trường mới | Contract của Phần A | Backend local chạy nhánh BE, FE local `:3001`, tài khoản test 615 |
| Cách thử | `./mvnw verify -Dit.test=TodayDashboardServiceIT` | `bun run test src/features/timekeeping` | Admin bấm Nhắc 2 lần với một người |
| Đạt khi | Test xanh, contract khớp | Test, typecheck, lint xanh | Nhân viên nhận 2 thông báo, admin thấy "Đã nhắc 2 lần", tải lại vẫn còn |

## Global Constraints

- BE cắt nhánh `feat/615-punch-reminder-history` từ `origin/feat/600-today-people` (PR erg-spring-boot#366); FE cùng tên nhánh, cắt từ `origin/feat/600-today-people` (PR erg-system#612). Khi hai PR đó vào `dev` thì rebase lên `origin/dev`. Không đụng `main`.
- Không migration. Contract chỉ thêm field.
- Tenant và phạm vi cơ sở lấy từ principal, không từ request.
- Không giới hạn số lần nhắc hay khoảng cách giữa hai lần.
- Nhắc tự động (`tk-in:`, `tk-out:`) không ghi vào lịch sử này và không đổi.
- Chữ trên giao diện, đúng nguyên văn: "Nhắc", "Nhắc lại", "Đã nhắc hôm nay", "Đã nhắc N lần · gần nhất X", "vừa xong", "N phút trước", "Có tiết trong 30 phút tới", "Hôm nay có tiết", "Hôm nay không có tiết", "chưa chấm công".
- `git add` từng file theo tên, không `git add -A`. Chỉ commit; push và mở PR chờ chủ dự án đồng ý.
- Không chạy `git diff --no-index` ở gốc project.

## Review Focus

- Admin mở trang lâu, người đó đã chấm vào rồi mới bấm Nhắc: không gửi, báo "Chưa nhắc được", dữ liệu tự tải lại (Task 1, 5).
- Nhân viên tắt cả hộp thư lẫn thông báo đẩy: không báo đã nhắc, không ghi lịch sử (Task 1).
- Lỗi đọc lịch dạy: không ghi chú gì về tiết, trang vẫn chạy (Task 2).
- Đồng hồ máy admin lệch: thời gian tính theo giờ máy chủ, không hiện số âm (Task 4).
- FE mới gặp BE cũ (thiếu `reminders`, `canRemind`): vẫn nhắc được từ "Cần xử lý ngay", không lỗi trang (Task 5, 6).

---

### Task 1: Mỗi lần bấm là một lần gửi, có ghi lịch sử (BE)

**Files:**
- Modify: `src/main/java/com/erg/ergspringboot/timekeeping/internal/admin/TodayDashboardService.java` (`remind`)
- Modify: `.../timekeeping/persistence/TkAuditLogRepository.java`, `.../timekeeping/TimekeepingOperations.java`, `.../timekeeping/web/TimekeepingAdminController.java`
- Test: `src/test/java/com/erg/ergspringboot/timekeeping/internal/admin/TodayDashboardServiceIT.java`

**Interfaces — Produces:**
- `RemindResult remind(String tenantId, SchoolScope scope, String actorId, List<String> userIds, String idempotencyKey)`; `TimekeepingOperations.remind(ErgPrincipal, List<String>, String)`; `POST /admin/remind` nhận header `Idempotency-Key` không bắt buộc.
- Dòng audit: action `REMIND_PUNCH`, target_type `PUNCH_REMINDER`, target_id = userId, detail `{"key": <key>}`.
- `List<TkAuditLog> findByTenantIdAndTargetTypeAndTargetIdInAndAtGreaterThanEqualAndAtLessThanOrderByAtDesc(String tenantId, String targetType, Collection<String> targetIds, Instant from, Instant to)`

- [ ] **Step 1: Viết test đỏ.** `notifications` là mock, nên cho `send` trả `new AdminSendResponse("n1", 1, 0)`.
  - `everyPressSendsAndIsRecorded`: gọi hai lần cho `u(115)` với key `k1`, `k2`; `sent()` đều là 1; `send` gọi 2 lần với hai `idempotencyKey` khác nhau; `tk_audit_log` có 2 dòng `REMIND_PUNCH`.
  - `theSamePressIsSentOnce`: hai lần cùng key `k1`; cả hai trả `sent() == 1`; `send` gọi 1 lần; 1 dòng audit.
  - `withoutAKeyEveryRequestIsItsOwnPress`: key `null` hai lần; `send` gọi 2 lần.
  - `aReminderNobodyReceivesIsNotCounted`: `send` trả `(id, 0, 0)`; `sent() == 0`, `skipped() == 1`, không có dòng audit.
  - `theReminderIsPushedLikeTheAutomaticOne`: `data` có đủ ba khoá trên, đúng giá trị; bấm gần giờ đóng thì hết hạn đúng giờ đóng.
  - `aKeyThatIsTooLongIsRefused`: key 65 ký tự, lỗi 400 `INVALID_IDEMPOTENCY_KEY`, không gửi.
- [ ] **Step 2: Chạy, phải đỏ.** `./mvnw verify -Dit.test=TodayDashboardServiceIT -Dtest=NoUnit -Dsurefire.failIfNoSpecifiedTests=false`
- [ ] **Step 3: Sửa `remind`.** Key trống thì sinh UUID, dài hơn 64 thì `AdminSupport.bad(...)`. Khoá gửi là `"tk-remind:" + userId + ":" + day + ":" + key`. Đọc một lần các dòng audit hôm nay của những người cần nhắc: dòng nào có `detail.key` trùng thì tính là đã gửi, không gửi lại. Đã gửi nghĩa là `recipientCount + outboxCount > 0`; chỉ khi đó mới `support.audit(...)`. Controller và facade truyền header xuống. Thông báo giữ nguyên chữ và link, nhưng thêm `data` như nhắc tự động của ticket 584 (`PunchReminderJob.send`): `URGENCY = URGENCY_HIGH`, `OPEN = OPEN_ACTION`, `EXPIRES_AT` = 2 giờ sau lúc bấm hoặc giờ đóng chấm vào, lấy mốc sớm hơn. Hiện lệnh nhắc tay gửi `Map.of()`, nên điện thoại đang ngủ có thể nhận trễ và bấm vào mở hộp thư.
- [ ] **Step 4: Chạy lại, phải xanh**, gồm cả hai test `remind...` cũ.
- [ ] **Step 5: Commit** `feat(timekeeping): every admin reminder is sent and recorded (erg-system#615)`

### Task 2: Ai được nhắc và ghi chú tiết hôm nay (BE)

**Files:**
- Modify: `TimekeepingAdminViews.java`, `TodayDashboardService.java`
- Test: `TodayDashboardServiceIT.java`

**Interfaces — Produces:**
- `enum TodayPeriodNote { SOON, TODAY, NONE }`
- `TodayPerson(..., int lateMinutes, boolean canRemind, TodayPeriodNote periodNote)`: hai field mới ở cuối; `periodNote` null khi không phải hôm nay, không phải `NOT_PUNCHED`, hoặc không đọc được lịch.

- [ ] **Step 1: Viết test đỏ.** Đồng hồ test cố định 08:00 ngày 12/11/2026, ca 07:30–11:30. Mock `teachersWithPeriodStarting` theo khoảng giờ: 30 phút tới trả `u(128)`, cả ngày trả `u(128), u(127)`.
  - `everyoneWithoutAnInCanBeRemindedWithTheirLessonNote`: `u(128)` SOON, `u(127)` TODAY, `u(126)` NONE; cả ba `canRemind == true`; `remind` cho `u(126)` có `sent() == 1`.
  - `peopleWhoNeedNotPunchCannotBeReminded`: người nghỉ phép và công tác có `canRemind == false`, `remind` bỏ qua cả hai.
  - `aPersonWorkingFromHomeCanBeReminded`: đơn WFH đã duyệt, chưa chấm vào; `canRemind == true`, `remind` có `sent() == 1`.
  - `aDayOffHasNobodyToRemind`: có ngày lễ hôm nay thì mọi người `canRemind == false`, `remind` trả `sent() == 0`.
  - `nobodyIsRemindedOnceInIsClosed`: sau giờ đóng chấm vào thì `canRemind == false` và `remind` bỏ qua. Dùng `setClock` trong một lớp IT riêng, theo mẫu ghi ở `AdminITBase`.
  - `aLockedPeriodHasNobodyToRemind`: kỳ đã chốt thì như trên.
  - `aFailedCalendarReadLeavesNoLessonNote`: mock ném lỗi; `periodNote == null`, `canRemind == true`, trang vẫn trả đủ.
- [ ] **Step 2: Chạy, phải đỏ** (lệnh như Task 1).
- [ ] **Step 3: Cài đặt.** Một hàm dùng chung cho `today` và `remind`: `Set<String> remindableSchools(String tenantId, Collection<String> schools, LocalDate day, Instant now)` gồm trường có ca, chưa chốt kỳ (`context.isLocked`), không phải ngày nghỉ (`PunchReminders.dayOff`) và `now` chưa qua `PunchWindow.inCloses()`. Chỉ tính cho trường đang có người chưa chấm, vì `dayOff` đọc DB theo từng trường. `remind` loại thêm người có đơn LEAVE hoặc BUSINESS đã duyệt, đúng luật 8 của spec. Không dùng `PunchReminders.excuses`, vì hàm đó loại cả WFH mà người WFH vẫn phải chấm từ xa. Ghi chú tiết: thêm một lần gọi `teachersWithPeriodStarting` cho cả ngày, không gọi theo từng người. Danh sách "Cần xử lý ngay" giữ nguyên điều kiện.
- [ ] **Step 4: Chạy lại, phải xanh.**
- [ ] **Step 5: Commit** `feat(timekeeping): anyone who has not punched in can be reminded (erg-system#615)`

### Task 3: Trả lịch sử nhắc và cập nhật contract (BE)

**Files:**
- Modify: `TimekeepingAdminViews.java`, `TodayDashboardService.java`, `contracts/openapi/erg-openapi.json`, `contracts/openapi/erg-openapi.sha256`
- Test: `TodayDashboardServiceIT.java`

**Interfaces — Produces:**
- `record PunchReminder(String userId, String name, Instant at, String remindedBy, Instant punchedInAt)`; `remindedBy` là tên admin.
- `TodayDashboard(..., List<TodayPerson> people, List<PunchReminder> reminders)`, mới nhất trước, luôn khác null.

- [ ] **Step 1: Viết test đỏ.**
  - `listsTodaysRemindersNewestFirst`: hai admin nhắc cùng một người; 2 dòng, đúng tên từng admin, giảm dần theo giờ.
  - `aRemindedPersonWhoPunchedInStaysListed`: nhắc rồi chấm vào; dòng còn đó, `punchedInAt` bằng giờ chấm vào.
  - `remindersFollowTheViewersSchoolsAndDay`: admin cơ sở B không thấy lần nhắc của cơ sở A; lần nhắc hôm qua (chèn bằng SQL, 23:59 giờ Việt Nam) không hiện hôm nay.
  - `automaticRemindersAreNotListed`: chưa ai bấm nhắc thì `reminders` rỗng.
- [ ] **Step 2: Chạy, phải đỏ.**
- [ ] **Step 3: Cài đặt** bằng câu truy vấn audit của Task 1, ranh giới ngày theo giờ Việt Nam, người trong phạm vi là `rosterAndPresentIds`. Tên lấy cùng lượt `support.names` đang có.
- [ ] **Step 4: Xuất contract** theo quy trình trong `AGENTS.md`, rồi chạy `node scripts/export-openapi-contract.cjs --file contracts/openapi/erg-openapi.json --check`. Diff chỉ được thêm.
- [ ] **Step 5: Chạy toàn bộ `./mvnw verify`** và `trail check`. Có test đỏ từ trước thì ghi rõ tên và bằng chứng nó đỏ trên nhánh gốc.
- [ ] **Step 6: Commit** `feat(timekeeping): the today board lists the day's reminders (erg-system#615)`

### Task 4: Dữ liệu và hook nhắc dùng chung (FE)

**Files:**
- Modify: `contracts/backend/*`, `src/lib/api/generated/erg-openapi.ts` (sinh bằng `contract:rest:sync`, `contract:rest:generate`), `src/features/timekeeping/api/timekeeping-types.ts`, `timekeeping-admin-api.ts`, `timekeeping-admin-query.ts`
- Create: `src/features/timekeeping/admin/punch-reminders.ts`, `use-punch-remind.ts` và test của từng file

**Interfaces — Produces:**
- `timekeepingAdminApi.remind(userIds: string[], idempotencyKey: string)`, gửi header `Idempotency-Key`.
- `agoLabel(at: string, now: Date): string`; `reminderSummary(reminders: readonly PunchReminder[] | undefined, userId: string, now: Date): string | null`; `periodNoteLabel(note): string | null`
- `usePunchRemind(): { remind(userId: string, name: string): void; isPending(userId: string): boolean }`

- [ ] **Step 1: Viết test đỏ.**
  - `agoLabel`: 30 giây là "vừa xong"; 12 phút là "12 phút trước"; 65 phút là "1 giờ 5 phút trước"; thời điểm ở tương lai là "vừa xong".
  - `reminderSummary`: 0 lần là `null`; 1 lần cách 5 phút là "Đã nhắc 1 lần · 5 phút trước"; 2 lần là "Đã nhắc 2 lần · gần nhất 12 phút trước"; `reminders` undefined là `null`.
  - `usePunchRemind`: hai lần bấm dùng hai key khác nhau; `isPending` chỉ đúng với người đang gửi; bấm đúp khi đang gửi chỉ gọi API một lần; `sent: 1` thì toast "Đã nhắc {tên}"; `sent: 0` thì toast lỗi "Chưa nhắc được {tên}. Người này có thể đã chấm công hoặc không nhận thông báo."; lỗi mạng thì toast lỗi; mọi trường hợp đều làm mới `adminKeys.todayRoot`.
- [ ] **Step 2: Chạy, phải đỏ.** `bun run test src/features/timekeeping/admin`
- [ ] **Step 3: Cài đặt.** Key từ `newIdempotencyKey()`; giờ hiện tại từ `hooks/use-server-now.ts`, cập nhật mỗi phút. Thay `useRemind`, không để hai đường nhắc.
- [ ] **Step 4: Chạy lại, phải xanh**, kèm `bun run typecheck` và `bun run contract:check`.
- [ ] **Step 5: Commit** `feat(timekeeping): one reminder hook with a key per press (#615)`

### Task 5: Nút Nhắc trên các danh sách (FE)

**Files:**
- Modify: `src/features/timekeeping/admin/action-items-card.tsx`, `admin-mobile-cards.tsx` (`MissingCard`), `admin-timekeeping-mobile.tsx`, `today-people-list.tsx`, `today-people-card.tsx`, `admin-today-page.tsx`
- Test: các file test cạnh chúng

**Interfaces — Consumes:** Task 4.

- [ ] **Step 1: Viết test đỏ.**
  - "Cần xử lý ngay" (desktop) và `MissingCard` (điện thoại): chưa nhắc thì nút "Nhắc"; đã nhắc thì "Nhắc lại" kèm dòng tóm tắt; đang gửi cho A thì nút của B vẫn bấm được.
  - Danh sách "Chưa chấm": NONE hiện "Hôm nay không có tiết · chưa chấm công", SOON và TODAY tương tự; `periodNote` null chỉ hiện "Chưa chấm công"; `canRemind: false` thì không có nút.
  - Xem ngày đã qua thì không có nút.
  - Dữ liệu không có `reminders`, `canRemind`: trang không lỗi, "Cần xử lý ngay" vẫn nhắc được.
- [ ] **Step 2: Chạy, phải đỏ.**
- [ ] **Step 3: Cài đặt.** Tên đọc màn hình của nút là "Nhắc {tên}" / "Nhắc lại {tên}", vùng chạm trên điện thoại từ 44 px. Sửa câu "Chỉ hiện người có tiết trong 30 phút tới…" ở tab "Cần nhắc" cho biết người còn lại nhắc được ở danh sách bên trên.
- [ ] **Step 4: Chạy lại, phải xanh.**
- [ ] **Step 5: Commit** `feat(timekeeping): remind anyone who has not punched, with when they were last reminded (#615)`

### Task 6: Khối "Đã nhắc hôm nay" (FE)

**Files:**
- Create: `src/features/timekeeping/admin/reminded-today-card.tsx` và test
- Modify: `admin-today-page.tsx` (dưới `TodayPeopleCard`), `admin-timekeeping-mobile.tsx` (cuối tab "Cần nhắc")

**Interfaces — Produces:** `RemindedTodayCard({ reminders }: { reminders: readonly PunchReminder[] | undefined })`

- [ ] **Step 1: Viết test đỏ.** Hai lần nhắc một người và một lần nhắc người khác: tiêu đề "Đã nhắc hôm nay (2 người)"; dòng "Lần 2 08:30 · 12 phút trước · Admin B" đứng trên "Lần 1"; người đã chấm có "đã chấm vào 08:12"; danh sách rỗng hiện "Hôm nay chưa nhắc ai."; `undefined` thì không hiện khối; ngày đã qua thì không hiện khối.
- [ ] **Step 2: Chạy, phải đỏ.**
- [ ] **Step 3: Cài đặt** bằng `PunchCard`, nhóm theo người, người được nhắc gần nhất trước. Từ 10 người thì có "Xem thêm".
- [ ] **Step 4: Chạy lại, phải xanh**, rồi `bun run test src/features/timekeeping`, `bun run typecheck`, `bun run lint`, `trail check`.
- [ ] **Step 5: Commit** `feat(timekeeping): list who was reminded today (#615)`

### Task 7: Kiểm tra thật và review

- [ ] **Step 1 (BE):** chạy backend local từ nhánh BE ở cổng đang dùng cho 615.
- [ ] **Step 2 (FE):** trên Chrome profile "workplace" của máy Mac, ở desktop và 375 px:

| Làm | Phải thấy |
|---|---|
| Admin nhắc người không có tiết, 2 lần | Nút đổi "Nhắc lại", "Đã nhắc 2 lần"; tải lại vẫn còn |
| Mở tài khoản nhân viên | 2 thông báo |
| Bấm đúp thật nhanh | Chỉ thêm 1 lần |
| Nhân viên chấm vào | Rời danh sách "Chưa chấm", còn trong "Đã nhắc hôm nay" kèm giờ chấm |
| Đang gửi cho A | Nút của B vẫn bấm được |

- [ ] **Step 3 (link public cho chủ dự án tự test trên điện thoại):**
  - BE dùng một database local riêng, chỉ có tài khoản test. Không đưa database local đang dùng ra Internet.
  - **Dữ liệu phải có sẵn trước khi đưa link** (tên giả, 2 cơ sở, khoảng 15 nhân viên), tạo bằng một script chạy lại được để đưa về trạng thái đầu của ngày hôm đó:

    | Người | Trạng thái | Admin phải thấy |
    |---|---|---|
    | 2 admin | Đăng nhập được | Lịch sử ghi đúng tên từng admin |
    | Ít nhất 3 người | Chưa chấm, có tiết trong 30 phút tới | Nút Nhắc, "Có tiết trong 30 phút tới" |
    | Ít nhất 2 người | Chưa chấm, có tiết muộn hơn | Nút Nhắc, "Hôm nay có tiết" |
    | Ít nhất 2 người, trong đó tài khoản để cài app | Chưa chấm, không có tiết | Nút Nhắc, "Hôm nay không có tiết" |
    | 1 người WFH | Chưa chấm | Nút Nhắc |
    | 1 nghỉ phép, 1 công tác | Đơn đã duyệt | Không có nút |
    | 1 đúng giờ, 1 đi muộn | Đã chấm vào | Không có nút, thấy số phút muộn |
    | 1 người | Đã được 2 admin nhắc, cách nhau vài phút | "Đã nhắc 2 lần", có trong lịch sử |
    | 1 người | Được nhắc rồi đã chấm vào | Còn trong lịch sử, kèm giờ chấm |

  - Ca của database test kéo dài tới 23:30, mọi ngày trong tuần, để chủ dự án test buổi tối hay cuối tuần vẫn có nút Nhắc. Chỉ đổi dữ liệu test, không đổi code.
  - Một lệnh ngắn dời giờ tiết về "trong 30 phút tới", vì dữ liệu này tự hết hạn. Chạy lại ngay trước khi đưa link.
  - BE bật đẩy thông báo qua biến môi trường của tiến trình: `NOTIFICATIONS__PUSH__ENABLED=true`, `NOTIFICATIONS__PUSH__PROVIDER=webpush`, cặp khoá VAPID sinh riêng cho lần test, `SUBJECT` là địa chỉ link public. Khoá không ghi vào repo hay tin nhắn.
  - FE chạy bản build thật (cần service worker và manifest để cài app), giao diện và API chung một địa chỉ, mở bằng `cloudflared tunnel --url`. Giữ nguyên một tunnel suốt lần test: đổi địa chỉ là phải cài lại app.
  - Tự kiểm trước khi đưa link: đăng nhập được, manifest và service worker tải được qua HTTPS, đăng ký nhận thông báo thành công, `notification_outbox` có dòng gửi thành công.
  - Chủ dự án thử: cài app, bật thông báo, khoá màn hình, admin bấm Nhắc 2 lần. Phải thấy 2 thông báo trên màn hình khoá, bấm vào mở trang Chấm công.
  - Test xong tắt tunnel và database riêng.
- [ ] **Step 4:** review ở session mới bằng `/code-review`, mỗi repo một session. Sửa xong mới xin chủ dự án push và mở PR vào `dev`, BE trước, FE sau.
