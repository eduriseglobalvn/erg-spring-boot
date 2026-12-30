---
title: "Vượt Bãi Mìn (DIG): đua nhân vật qua bãi mìn tới rương, thay hai bản giải đố bị chê chán và khó hiểu"
author: Vuong
date: 2026-12-30
branch: claude/mine-remake
cost: { minutes: 134, tokens: 1133743 }
id: l-6b82845c
scope: repo
status: active
replaces: l-f1197046
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/DigEngine.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameRoomManager.java
---

## Decided
- Trò DIG giờ là "Vượt Bãi Mìn": một cuộc đua qua bãi mìn. Mỗi bạn điều khiển một nhân vật đi từng ô từ bờ tới rương kho báu; mìn giấu dưới cỏ; ô đã đứng hiện số mìn ở 8 ô quanh nó; đạp mìn thì nổ và văng về trại gần nhất (hàng không có mìn). Chủ dự án chọn trò này ngày 30/12/2026 trong bốn phương án, sau khi chê cả hai bản giải đố trước.
- Vì sao bỏ giải đố: bản dời cua (PR #313) và bản "Dò Mìn Ngược" đúng luật game tham khảo đều bị chê "không hiểu luật, chán, không thu hút". Cái thiếu là nhân vật để điều khiển, sự hồi hộp (có thể nổ) và thấy bạn cùng lớp đang đua, chứ không phải hình vẽ.
- Bãi chỉ mở dần theo bước chân: ô số 0 mở thêm đúng 8 ô quanh nó, không lan tiếp như dò mìn thường. Lan hết thì bãi đầu lộ gần trọn và hết hồi hộp.
- Câu hỏi gắn với hậu quả: sau mỗi lần nổ có một câu, và lúc nào cũng xin được một câu; trả lời đúng được 1 máy dò soi mọi ô trong 2 bước quanh mình. Không trừ điểm, không ai bị loại.
- Điểm: mỗi hàng mới 5, mở rương 100, về thứ nhất/nhì/ba thêm 50/30/20 (sau đó 10), không nổ lần nào thêm 30 (mỗi lần nổ bớt 10).
- Cả phòng chạy cùng một dãy bãi (hạt giống theo phòng). Vị trí mọi người gửi chung một tin `dig.crowd` cho cả phòng, nhiều nhất mỗi 300 ms, thay vì gửi cho từng người sau mỗi bước: 50 bạn mà gửi theo bước là hàng nghìn tin mỗi giây.

## Tried and ruled out
- Giải đố dời quân (hai bản): bị chủ dự án chê, kể cả khi làm đúng luật của game trong video.
- Rải mìn theo xác suất từng ô: có bãi ra 0 quả mìn. Giờ lấy đúng một tỉ lệ số ô ngoài đường an toàn và ngoài trại.

## Watch out
- Luôn có một đường không mìn từ bờ tới rương (đi lên từng hàng, lượn ngang), nhưng không bảo đảm suy luận được hết bằng số: máy dò và việc văng về trại là lối thoát.
- Chỗ có mìn (`mines`) không bao giờ rời máy chủ; view chỉ có ô đã biết.
- Loại vòng câu hỏi là SCAN và tin `dig` có dạng mới: backend và frontend phải lên cùng nhau.
- `GameRoomManager.java` đang 599 dòng, cổng `ClassSizeRatchetTest` chặn ở 600 (và chặn dòng dài quá 160 ký tự): code mới của một trò đặt trong engine của trò đó, manager chỉ gọi một dòng. Lần đầu thêm thẳng vào manager làm `verify` hỏng.

In the code: DigEngine (make, step, scan, next, open, crowd, view), bảng FIELDS, CAMP_EVERY, GameRoomManager (dig.step, dig.scan, dig.crowd qua DigEngine.crowdDue, mỗi CROWD_EVERY_MS), DIG.json.
