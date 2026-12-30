---
title: "Dò Mìn Ngược (DIG): một luật duy nhất là dời mìn cho mọi con số đều là 1, thay bản dời cua bị chê khó hiểu"
author: Vuong
date: 2026-12-30
branch: claude/mine-remake
cost: { minutes: 69, tokens: 638027 }
id: l-e55f9d0f
scope: repo
status: active
replaces: l-f1197046
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/DigEngine.java
  - src/main/resources/games/DIG.json
---

## Decided
- Trò DIG giờ là "Dò Mìn Ngược": mìn nằm lộ trên bàn, mỗi ô ghi số mìn ở 8 ô quanh nó, và chỉ có MỘT luật: dời mìn để mọi con số đều là 1. Chủ dự án chê bản dời cua ("Đảo Ẩn Số") là không hiểu được luật và chơi chán, nên bỏ hẳn bản đó. Lý do bản cũ khó hiểu: mỗi ô có hai con số (số đích riêng và dòng "có N"), cứ 3 lượt lại bị câu hỏi cắt ngang, bàn sinh ngẫu nhiên không có độ khó tăng dần.
- Dời mìn không tốn gì và không giới hạn, để học sinh thử thoải mái và thấy số đổi ngay. Câu hỏi không còn chen vào giữa lúc chơi: trả lời đúng 1 câu được 1 chìa khoá, chìa khoá mở màn kế hoặc mua 1 gợi ý.
- Cả phòng chơi cùng một dãy màn (hạt giống lấy từ phòng), màn 1 luôn có gợi ý miễn phí để dạy cách chơi. Màn sau to dần, có ô trống và mìn khoá không dời được.
- Điểm: xong một màn 100, thưởng tới 50 nếu dời ít bước (mỗi bước quá số bước mẫu trừ 10 điểm thưởng). Không trừ điểm, không ai bị loại.
- Khi chủ dự án đưa một game tham khảo, ông ấy muốn đúng chủ đề và cảm giác chơi của game đó; chỉ tên, màn, nhân vật và hình vẽ phải là của ERG. Đổi sang cua và bãi biển với luật riêng là sai hướng.

## Tried and ruled out
- Bản "mỗi ô có số đích riêng, dời cua cho khớp, mỗi lần dời tốn lượt, trả lời để có lượt": đã chạy trên dev (PR #313) và bị chủ dự án chê.
- Sinh bàn ngẫu nhiên hoàn toàn: bàn đầu có khi quá dễ hoặc rối. Giờ sinh từ một cách xếp đã đúng rồi dời đi vài quả, có bảng độ khó theo màn.

## Watch out
- Loại câu hỏi của vòng đổi tên từ SPADE thành UNLOCK và tin nhắn `dig` đổi dạng: backend và frontend phải lên cùng nhau.
- Cách xếp mẫu (`home`) không bao giờ được gửi cho máy học sinh; gợi ý chỉ lộ một bước.

In the code: DigEngine (make, shuffle, move, hint, next, view), bảng BOARDS, DIG.json, tin nhắn dig.move {from,to}, dig.hint, dig.next.
