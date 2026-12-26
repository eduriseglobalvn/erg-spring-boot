---
title: "Đảo Ẩn Số (DIG) là trò dời cua cho khớp số, không phải dò mìn đào ô úp"
author: Vuong
date: 2026-12-25
branch: claude/mine-sweep-game-13027f
cost: { minutes: 1, tokens: 1876 }
id: l-f1197046
scope: repo
status: active
replaces: l-c4c57295
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/DigEngine.java
---

## Decided
- Chủ dự án muốn lối chơi như video tham khảo: quân nằm lộ trên lưới, người chơi dời quân cho các con số ra đúng. Bản đầu làm dò mìn cổ điển (đào ô úp, cắm cờ) bị chê là khác hẳn, nên đã thay.
- Luật riêng của ERG: mỗi ô số muốn đúng bấy nhiêu con cua ở 8 ô kề; cua dời tới ô cát trống bất kỳ, mỗi lần tốn 1 lượt; trả lời đúng được 3 lượt; mỗi số khớp 10 điểm, khớp hết thưởng 100 × số bãi rồi sang bãi rộng hơn. Không có gì bị trừ điểm, không ai bị loại.
- Bãi được sinh từ một cách xếp khớp mọi số, nên luôn giải được; cách xếp nào khớp hết cũng thắng. Bãi mới bắt đầu với nhiều nhất một nửa số khớp.

## Tried and ruled out
- Dò mìn cổ điển: đúng thể loại nhưng không phải trò chủ dự án chỉ.
- Chép nguyên trò trong video (mọi ô phải ra số 1, màn làm tay): không làm, ERG phải có luật và màn của riêng mình; màn ở đây do server sinh ngẫu nhiên.

## Watch out
- Trước khi làm game theo video tham khảo, xem được hình trong video rồi mới chốt luật; chỉ đọc tên video là không đủ.

In the code: DigEngine (move, fresh, report), tin nhắn dig.move {from,to} và dig.next, view không bao giờ có `home`.
