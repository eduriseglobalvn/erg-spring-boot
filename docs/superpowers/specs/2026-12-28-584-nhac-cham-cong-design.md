# 584 (phần 1): nhắc chấm công bằng thông báo đẩy và popup

Trạng thái: **đã duyệt 28/12/2026**. Ticket: eduriseglobalvn/erg-system#584, phần còn lại của erg-spring-boot#303.

## Mục đích
Giáo viên quên chấm công được nhắc đúng lúc, kể cả khi không mở ERG. Hiện hệ thống không nhắc chấm vào, và chỉ nhắc chấm ra lúc 16:50, trước giờ tan ca.

## Người dùng thấy gì

| Lúc | Không mở ERG | Đang mở, hoặc mở sau đó |
|---|---|---|
| 9:00, chưa chấm vào | Thông báo trên màn hình, bấm vào mở trang Chấm công | Popup |
| 19:00 (thứ 7: 14:00), chưa chấm ra | Như trên | Popup |

    ERG · bây giờ                          +-------------------------------+
    Bạn chưa chấm vào                      | Bạn chưa chấm vào             |
    Ca hành chính bắt đầu lúc 08:00.       | Ca hành chính, 08:00 – 17:00  |
    Bấm để chấm công.                      |        [Để sau]  [Chấm ngay]  |
                                           +-------------------------------+

## Luật
1. **Ai được nhắc:** người có quyền chấm công, hôm nay có ca, chưa có lượt cần nhắc. Bỏ qua **ngày lễ**, **thứ 7 được đặt là ngày nghỉ**, và người nghỉ phép hoặc đi công tác đã duyệt. Bảng "Chấm công hôm nay" của admin hiện chưa trừ ngày lễ, nên không dùng nguyên cách tính đó.
2. **Nhắc chấm ra** chỉ gửi cho người đã chấm vào mà chưa chấm ra.
3. **Mỗi người mỗi ngày tối đa một thông báo vào và một thông báo ra**, kể cả khi máy chủ khởi động lại.
4. **Hết hạn sau 2 giờ:** máy mất mạng tới chiều thì không nhận lời nhắc 9:00 nữa.
5. **Popup và thông báo dùng chung một luật, do máy chủ tính.** Chấm xong thì popup không hiện nữa.
6. **"Để sau"** ẩn popup trong lần mở app đó. Lời nhắc vào và ra tính riêng.
7. **Popup không hiện** khi đang toàn màn hình, đang làm bài, hoặc đang ở trang Chấm công. Thoát ra thì mới hiện.
8. **Nhắc 16:50 bị bỏ**, thay bằng mốc 19:00. Trường nào đóng chấm ra trước mốc nhắc thì nhắc 30 phút trước giờ đóng, nhưng không sớm hơn giờ tan (nhắc ra) hoặc giờ vào ca (nhắc vào).
9. Admin chỉnh được hai giờ nhắc ở Cấu hình chấm công > Chính sách công (hai ô đang ẩn được mở lại).

## Các cách đã cân nhắc
- **A. Dùng nguyên đường gửi hiện có:** gần như không phải sửa, nhưng Android có thể giao trễ, lời nhắc giữ 24 giờ, bấm vào mở hộp thư.
- **B. Đẩy ưu tiên (đã chọn, 28/12/2026):** ưu tiên cao, hết hạn 2 giờ, bấm vào mở thẳng trang Chấm công. Đổi lại phải sửa thêm phần gửi ở BE.
- **Loại:** để điện thoại tự hẹn giờ. Web chưa làm được ổn định và máy không biết đã chấm ở máy khác chưa.

## Thay đổi
**BE**
- Một job nhắc theo giờ cấu hình, thay `PunchOutReminderJob`; dùng lại khoá chạy một máy và khoá chống trùng đang có.
- Phần gửi thông báo nhận thêm ba tuỳ chọn cho riêng lời nhắc: ưu tiên cao, hạn dùng, địa chỉ mở thẳng. Thông báo loại khác giữ nguyên.
- API "hôm nay" trả thêm trường cho biết cần nhắc vào, ra hay không. Chỉ thêm, không đổi trường cũ.
- Migration V267 đổi giờ nhắc mặc định 30/90 thành 60/120 phút (V265, V266 đã có trên dev).

**FE**
- Popup nhắc chấm công cho giáo viên, dùng hộp thoại và dữ liệu chấm công có sẵn.
- Mở lại hai ô giờ nhắc cho admin.

## Không làm trong phần này
- Chấm thêm theo tiết (phần 2), giải trình ngày đi muộn (ticket 583).
- Nhắc lặp lại nhiều lần, nhắc qua Zalo hoặc email.

## Điều kiện và giới hạn
- Thông báo ngoài màn hình cần máy chủ bản chính **bật thông báo đẩy**; chưa xác nhận. Nếu tắt, popup và hộp thư vẫn chạy.
- Giáo viên phải cho phép thông báo. iPhone phải cài app vào màn hình chính (iOS 16.4 trở lên).
- Không phá được chế độ Không làm phiền hoặc tiết kiệm pin của máy.
- Deploy BE trước, FE sau.

## Kiểm tra
- Test BE: đúng giờ, đủ và đúng người (gồm ngày lễ, thứ 7 nghỉ, nghỉ phép, công tác), không gửi trùng, hết hạn thì không gửi, loại khác không đổi.
- Test FE: hiện và ẩn đúng luật 5–7.
- Chạy thật ở local: đổi giờ nhắc cho gần, xem popup ở 1440 và 375 px trên Chrome "nguye". Thông báo ngoài màn hình thử trên Chrome máy tính, sau đó cần một điện thoại Android và một iPhone thật.
