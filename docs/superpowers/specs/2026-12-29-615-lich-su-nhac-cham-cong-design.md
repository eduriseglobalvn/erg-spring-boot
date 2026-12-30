# 615: admin thấy đã nhắc ai, mấy lần, bao lâu rồi

Trạng thái: **đã duyệt 29/12/2026**. Ticket: eduriseglobalvn/erg-system#615. Nhánh gốc: `dev`.

## Mục đích
Admin bấm "Nhắc" thì biết ngay mình hoặc admin khác đã nhắc người đó mấy lần, lần gần nhất cách đây bao lâu, để tự quyết có nhắc tiếp hay không.

## Hiện trạng
- Bấm lần 2 trong ngày: hệ thống không gửi gì nhưng vẫn báo "Đã nhắc 1 người".
- Màn hình không ghi lại đã nhắc ai. Tải lại trang là mất dấu.
- Đang gửi cho một người thì nút của mọi người đều bị khóa.
- Chỉ người có tiết trong 30 phút tới mới có nút "Nhắc". Người có tiết muộn hơn hoặc không có tiết thì admin không nhắc được.

## Người dùng thấy gì

    Cần xử lý ngay
    K' Vảng: Chưa chấm công, có tiết trong 30 phút tới
    Đã nhắc 2 lần · gần nhất 12 phút trước              [Nhắc lại] [Xem]

    Danh sách chấm công hôm nay · Chưa chấm (3)
    Cô A     Có tiết trong 30 phút tới · chưa chấm công               [Nhắc]
    Thầy B   Hôm nay có tiết · chưa chấm công                         [Nhắc]
    Chị C    Hôm nay không có tiết · chưa chấm công
             Đã nhắc 1 lần · 5 phút trước                         [Nhắc lại]

    Đã nhắc hôm nay (2 người)
    K' Vảng    Lần 2  08:30 · 12 phút trước · Admin B
               Lần 1  08:10 · 32 phút trước · Admin A
    Trần C     Lần 1  08:05 · 37 phút trước · Admin A · đã chấm vào 08:12

## Luật
1. **Không giới hạn** số lần nhắc hay khoảng cách giữa hai lần. Admin tự quyết (chủ dự án chốt 29/12/2026).
2. Mỗi lần bấm gửi một thông báo mới thật sự tới nhân viên.
   Thông báo hiện trên màn hình điện thoại **kể cả khi khoá máy hoặc không mở ERG**, gửi ưu tiên cao như nhắc tự động của ticket 584, bấm vào mở trang Chấm công, quá 2 giờ thì bỏ (chủ dự án yêu cầu 29/12/2026).
3. Bấm đúp hoặc mạng gửi lại cùng một lần bấm thì chỉ tính một lần.
4. Chưa nhắc: nút "Nhắc". Đã nhắc: nút "Nhắc lại", kèm số lần và thời gian. Dưới 1 phút ghi "vừa xong".
5. Chỉ khóa nút của người đang được gửi.
6. Chỉ báo "Đã nhắc" khi thông báo được tạo. Không tạo được thì báo rõ là chưa nhắc được và không ghi vào lịch sử.
7. Lịch sử tính theo ngày (giờ Việt Nam), gồm lần nhắc của mọi admin, trong phạm vi cơ sở người xem được thấy. Người đã chấm hoặc đã vào tiết vẫn còn trong lịch sử.
8. **Mọi người chưa chấm vào đều có nút Nhắc**, có tiết hay không (chủ dự án chốt 29/12/2026). Không có nút: người nghỉ phép hoặc công tác đã duyệt, không có ca, ngày lễ, thứ 7 nghỉ, và sau giờ đóng chấm vào (17:00) vì lúc đó không chấm vào được nữa.
9. **Mỗi người chưa chấm có một ghi chú về tiết hôm nay:** "Có tiết trong 30 phút tới", "Hôm nay có tiết" hoặc "Hôm nay không có tiết", kèm "chưa chấm công". Tính theo lịch đã công bố. Không đọc được lịch thì không ghi gì về tiết, không được ghi "không có tiết".
10. Nhắc tự động của hệ thống (9:00, 19:00) là việc riêng, không tính vào số lần này.

## Các cách đã cân nhắc
- **1. Chỉ hiện trên từng dòng:** gọn nhất, nhưng mất dấu khi người đó rời danh sách.
- **2. Trên từng dòng và lịch sử hôm nay (đã chọn, 29/12/2026):** luôn xem lại được. Đổi lại thêm một danh sách trên màn hình.
- **3. Trang lịch sử nhiều ngày:** loại, vượt yêu cầu.

## Thay đổi (đề xuất kỹ thuật)
**BE**
- `TodayDashboardService.remind`: khóa chống trùng theo từng lần bấm (header `Idempotency-Key`), thay cho khóa theo ngày. Client cũ không gửi header thì mỗi request là một lần.
- Chỉ đếm là đã gửi khi thông báo có người nhận.
- Ghi mỗi lần nhắc vào `tk_audit_log` (ai nhắc, nhắc ai, lúc nào). Bảng này thuộc module chấm công và đã có index theo người, nên **không cần migration** và không phải đọc bảng của module thông báo.
- `GET /api/v1/timekeeping/admin/today` trả thêm `reminders`: người được nhắc, thời điểm, tên admin, giờ chấm vào nếu có. Chỉ thêm field. Cập nhật OpenAPI và checksum.

- Trong `people` (PR #366), người chưa chấm có thêm: được nhắc hay không và ghi chú tiết hôm nay. Dùng lại `teachersWithPeriodStarting` cho cả ngày (một câu truy vấn) và `PunchReminders.dayOff` cho ngày lễ, thứ 7 nghỉ. `remind` kiểm tra cùng luật với nút.

**FE**
- `today-people-list.tsx` (PR #612): nút Nhắc và ghi chú tiết cho người chưa chấm, trên bảng và trên thẻ điện thoại.
- `action-items-card.tsx` và `admin-timekeeping-mobile.tsx`: số lần, thời gian, nút "Nhắc lại", khóa riêng từng dòng.
- Thêm khối "Đã nhắc hôm nay" trên desktop và điện thoại.
- Nhắc xong thì tải lại dữ liệu hôm nay. Thời gian tương đối tự cập nhật mỗi phút.

## Không làm
- Danh sách "Cần xử lý ngay" vẫn chỉ gồm người sắp có tiết, vì đó là việc gấp. Người còn lại nhắc ở danh sách "Chưa chấm".
- Không đổi cách tính đi muộn và công ngày.
- Không nhắc chấm ra bằng tay. Không làm lượt chấm thêm tại trường (ticket 584).

## Điều kiện và giới hạn
- PR BE erg-spring-boot#366 và FE erg-system#612 đang mở, sửa cùng màn hình và cùng API. Làm sau khi hai PR đó vào `dev`, hoặc cắt nhánh từ chúng.
- Merge và deploy BE trước, FE sau.
- Thông báo ngoài màn hình cần nhân viên bật thông báo một lần; iPhone phải cài app vào màn hình chính. Người chỉ có vai trò AMS chưa có chỗ bật, giống giới hạn đã ghi ở ticket 584.
- Các lần nhắc trước khi có bản này không hiện trong lịch sử.

## Kiểm tra
- BE: bấm 2 lần tạo 2 thông báo và 2 dòng lịch sử; cùng `Idempotency-Key` chỉ tạo 1; không có người nhận thì không báo đã nhắc; admin một cơ sở không thấy lịch sử cơ sở khác; sang ngày mới thì lịch sử trống; người không có tiết nhắc được; nghỉ phép, công tác, ngày lễ, thứ 7 nghỉ, sau 17:00 thì không; đọc lịch lỗi thì không ghi "không có tiết".
- FE: chưa nhắc, đã nhắc, nhiều lần, nhiều admin; khóa đúng một dòng; tải lại trang vẫn còn.
- Trên Chrome, bản local: admin nhắc 2 lần, nhân viên nhận 2 thông báo, desktop và điện thoại đều hiện đúng.
