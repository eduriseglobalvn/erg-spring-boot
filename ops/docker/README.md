# Docker: local dev và production

Lệnh chạy tại thư mục gốc của repo. Production chỉ có MỘT backend (`erg-backend-1`) chạy image JVM (`--target jvm-runtime` của `Dockerfile`).

## Các file

| File | Vai trò |
| --- | --- |
| `compose.yml` | PostgreSQL, hai Redis (state, cache), Nginx cơ sở |
| `compose.native.yml` | Override production: service `backend` chạy image JVM (tên file là tên cũ), Nginx, volume ảnh chấm công |
| `compose.monitor.yml` | Prometheus, Grafana, Loki, Alertmanager, node-exporter |
| `compose.dev.yml` | Chỉ cho local dev: mở port PostgreSQL/Redis và đưa Nginx tới Spring Boot trong IDE |
| `compose.benchmark.yml` | Môi trường đo tải cô lập (`load/`) |
| `.env.production.example` | Mẫu env production; bản thật `.env.production` chỉ nằm trên server |
| `.env.dev.example` | Mẫu env local dev |

## Local dev

Docker chỉ chạy hạ tầng; Spring Boot chạy trong IDE ở port `1606`.

```powershell
Copy-Item ops/docker/.env.dev.example ops/docker/.env.dev   # lần đầu, không ghi đè file có sẵn
docker compose --project-directory ops/docker --env-file ops/docker/.env.dev `
  -f ops/docker/compose.yml -f ops/docker/compose.dev.yml up -d
```

Đặt các biến trong `ops/docker/.env.dev` vào Run Configuration của IDE (hoặc `.env` ở root, dự án tự đọc file này), rồi chạy `ErgSpringApplication`.

| Dịch vụ | Địa chỉ |
| --- | --- |
| API qua Nginx | `http://localhost:8080` (`/ready` để kiểm tra) |
| Spring Boot trong IDE | `http://localhost:1606` |
| PostgreSQL | `localhost:5432`, database/user `erg` |
| Redis state / cache | `localhost:6379` / `localhost:6380` |

## Staging

Stack thứ hai trên cùng server, để thử trước khi lên production. Luồng: PR vào nhánh `staging` -> CI xanh -> tự deploy lên staging; PR `staging` -> `main` -> CI xanh -> tự deploy lên production.

| | Production | Staging |
|---|---|---|
| Thư mục | `/opt/erg` | `/opt/erg-stg` |
| Compose project | `erg` (+ `erg-fe`) | `erg-stg` (+ `erg-fe-stg`), volume và network riêng |
| File env | `ops/docker/.env.production` | `ops/docker/.env.staging` |
| Cổng trên host | API 8080, frontend 8081 | API 8180, frontend 8181 |
| Target của `ci-entry.sh` | `backend`, `frontend` | `backend-stg`, `frontend-stg` |
| Giám sát | Prometheus, Grafana, Loki | không có riêng |

`deploy.sh` chạy cùng các bước cho cả hai, chọn bằng `ERG_ENV=staging` (do `ci-entry.sh` đặt). Khoá deploy của nhánh `staging` ghi `ci-entry.sh staging` trong `authorized_keys` nên không chạm được production.

`.env.staging` cùng các tên biến với `.env.production`, khác ở: `ERG_HTTP_PORT=8180`, `POSTGRES_CONTAINER_MEMORY=2g`, `BACKEND_CONTAINER_MEMORY=1g` kèm `JAVA_TOOL_OPTIONS=-Xmx576m -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=64m -Xss512k` và `MALLOC_ARENA_MAX=2` (heap 75% mặc định cộng phần ngoài heap sẽ vượt 1g; heap 448m thì không khởi động nổi; cấu hình này đứng ở ~85%), CORS trỏ về host `-stg`, và mật khẩu/khoá riêng. Không có `GRAFANA_PASSWORD`. Postgres staging vẫn chạy `shared_buffers=3GB` của `compose.yml` (test `PostgresPerformanceDockerConfigTest` giữ cố định các tham số này); bộ nhớ chỉ bị chiếm khi dữ liệu được đọc vào, nên giới hạn 2 GB đủ chừng nào database staging còn nhỏ hơn 2 GB. Khi nó lớn hơn thì thêm file compose ghi đè `command` của Postgres cho staging.

## Production

Merge vào `main` -> workflow `erg-spring-ci` xanh -> `.github/workflows/deploy.yml` gửi source của commit qua SSH (Cloudflare tunnel) tới `ops/docker/ci-entry.sh`, và script này chạy `ops/docker/deploy.sh <sha>` trên server:

1. giải nén source, tải image JVM do GitHub Actions build (`ghcr.io/eduriseglobalvn/erg-spring-boot:<sha>-jvm`, chỉ dùng khi nhãn revision đúng commit đó) và đặt tên `erg-spring:<sha>-jvm`; không tải được thì build ngay trên server như trước (package phải để public, hoặc server đã `docker login ghcr.io` bằng token `read:packages`);
2. sao lưu PostgreSQL (`pg_dump`);
3. chạy thử migration và khởi động trên bản restore cô lập (worker tắt);
4. chuyển backend và Nginx sang image mới, chờ healthy; nếu lỗi thì tự quay lại image trước (migration chỉ đi tới, không rollback).

Deploy chạy ngay sau khi CI xanh, giờ nào cũng được. Lúc đổi bản không rớt request: một backend thứ hai (`erg-backend-next`, tắt worker) chạy image mới và cùng nhận request trong lúc `erg-backend-1` được thay, xong thì bị dừng. Hai bản dùng chung database khoảng hai phút, nên migration phải tương thích ngược (thêm trước, xoá/đổi tên ở lần release sau); commit có migration `DROP`/`RENAME`/`SET NOT NULL`/đổi kiểu cột tự chuyển về cách cũ (backend ngắt khoảng một phút, có báo Telegram). Trong hai phút đó client `/ws` có thể lỡ sự kiện cho tới khi tự nối lại. Nginx chỉ bị tạo lại khi config của nó đổi. Lịch 21:35 mỗi ngày bù commit bị bỏ qua vì đang có deploy khác. Chạy tay `workflow_dispatch` với một sha phải là commit của `main` đã có CI xanh.

Trước khi chạm production, `deploy.sh` dừng nếu `POSTGRES_PASSWORD`, `POSTGRES_RUNTIME_PASSWORD`, `REDIS_STATE_PASSWORD`, `REDIS_CACHE_PASSWORD`, `GRAFANA_PASSWORD` hoặc `ERG_BOOTSTRAP_ADMIN_PASSWORD` trong `.env.production` trống hoặc còn giá trị mẫu cũ (`bash scripts/deploy-secret-check.test.sh` kiểm phần này). Tạo mỗi giá trị bằng `openssl rand -hex 32`. Xoay mật khẩu: `docs/runbooks/credential-rotation-p0-2.md`.

Xem trạng thái trên server:

```bash
docker compose --env-file ops/docker/.env.production \
  -f ops/docker/compose.yml -f ops/docker/compose.native.yml -f ops/docker/compose.monitor.yml ps
```

Quay lại bản trước: `ERG_ROLLBACK_IMAGE` trong `.env.production` giữ image đang chạy trước lần deploy gần nhất (bot Telegram cũng có lệnh `/rollback`).
