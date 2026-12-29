# ERG Spring — Backend (Java 25, Spring Boot, Spring Modulith, PostgreSQL 17)

> Đọc `AGENTS.md` trước: luật contract, migration, bảo mật đầy đủ ở đó. File này là bản tóm tắt bắt buộc cho Claude.
> Hướng dẫn cho dev mới (cả FE lẫn BE): `../erg-system/docs/HUONG_DAN_DEV.md`.

## Module (Spring Modulith)

- Mỗi module là `src/main/java/com/erg/ergspringboot/<module>/` với `package-info.java` khai `@ApplicationModule(displayName=..., allowedDependencies={...})`.
- Bố cục mẫu (chép theo `ams/`): public API ở gốc package, `authorization/`, `internal/` (module khác không import), `persistence/` (entity + repository), `web/` (controller mỏng + DTO).
- Gọi module khác: khai trong `allowedDependencies`, chỉ dùng public API. Import vào `internal` của module khác → test Modulith fail.
- `lms.persistence` và `users.persistence` là lõi (100+ file ngoài dùng): đổi entity ở đây phải có Lead review.

## Luật code

- Tenant lấy từ security context, không bao giờ từ request của client. Cache key có tenant.
- Controller mỏng; DTO tách entity; không trả entity JPA ra API.
- Lệnh retry được phải có idempotency key hoặc optimistic lock.
- Không log token, mật khẩu, PII. Giữ envelope lỗi ổn định.

## Flyway

- `src/main/resources/db/migration/postgres/V{n}__snake_case.sql`. Xin số version với Lead trước khi tạo.
- Migration đã merge không sửa; sửa bằng migration mới (gate `FlywayMigrationAppendOnly`).
- Index trên bảng lớn: `CREATE INDEX CONCURRENTLY`. Bảng có `tenant_id` phải có policy RLS.
- App chạy bằng role `erg_app` (NOBYPASSRLS); Flyway chạy bằng `erg`.

## Contract API

- REST: `contracts/openapi/erg-openapi.json` (+ `.sha256`). GraphQL: `src/main/resources/graphql/schema.graphqls` (+ `contracts/graphql/schema.graphqls.sha256`).
- Đổi API: add → publish → FE sync → migrate → deprecate → remove. Không xóa/đổi kiểu field ngay.

## Kiểm tra trước khi commit

| Lệnh | Khi nào |
|---|---|
| `./mvnw.cmd verify` | Luôn (cần Docker cho integration test) |
| `node scripts/export-openapi-contract.cjs --file contracts/openapi/erg-openapi.json --check` | Đổi REST |
| `node scripts/check-graphql-schema.cjs` | Đổi GraphQL |
| `node --test scripts/openapi-contract-lib.test.cjs scripts/graphql-schema-contract-lib.test.cjs` | Đổi contract |
| `trail check` | Trước commit/PR |

Test: `*Test` chạy Surefire (`mvn test`); `*IT`, `*ITCase`, `*IntegrationTest` chạy Failsafe ở `verify`. Test riêng một module: `@ApplicationModuleTest`.

## Quy trình

- Không push thẳng `main`; mở PR, CI xanh mới merge. Code game vào nhánh `claude/game`.
- Luồng nhánh (chốt 24/12/2026): mọi PR nhắm `dev`, cắt nhánh từ `origin/dev`. PR vào `dev` chỉ biên dịch + quét secret + ops-bot (không chạy test), merge vào `dev` không deploy; tự chạy test phần mình sửa trước khi mở PR. Chỉ khi chủ dự án yêu cầu deploy main mới mở một PR `dev` → `main` (đủ bộ CI, merge commit, không squash).
- Thay đổi giáo viên cần biết (sửa lỗi họ báo, đổi luật điểm/XP/trứng): PR `dev` → `main` của frontend (bản chỉ có backend thì ghi ở PR backend) có mục `## Tin cho giáo viên` gộp mọi thay đổi của bản đó, viết dễ hiểu, kèm câu để nói lại với học sinh. BOT tự gửi mục này vào nhóm Zalo giáo viên khi bản đó đã chạy trên trang thật, không chờ duyệt (chủ dự án chốt 29/12/2026), nên phải đúng trước khi gộp. Muốn báo riêng ngoài bản phát hành: chủ dự án duyệt nội dung rồi gắn nhãn `bao-giao-vien`; đừng gắn khi bản phát hành đã có cùng nội dung. Chi tiết: `ops/bot/README.md`.
- Không ssh vào production, không chạy SQL vào DB prod, không deploy. Chỉ Lead.
- Glob/grep tránh `.claude/worktrees/` (worktree cũ của agent).
