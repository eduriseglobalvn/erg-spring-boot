# CI nhanh hơn: bỏ chạy lại, chia shard, và hướng đi tiếp (self-hosted runner, image trên GHCR)

## 1. Đang chạy (PR ci/faster-deploy)

### Bỏ lần CI chạy lại khi push vào staging/main

- Job đầu tiên của `ci.yml` là `tested-before`. Với `push` và `pull_request`, nó lấy tree SHA của commit
  đang chạy, rồi tìm artifact `ci-passed-tree-<tree>` của một lần `erg-spring-ci` thành công **trong chính repo này**
  (bỏ qua fork, bỏ qua artifact hết hạn, bỏ qua run chưa xong hoặc không thành công).
- Tìm thấy → mọi job kiểm tra bị skip, run xanh sau chưa tới 1 phút, `deploy.yml` (vẫn đi theo `workflow_run`) chạy ngay.
- Không thấy, hoặc gọi API lỗi → chạy đủ như cũ.
- Job cuối `record-tree` chỉ chạy khi mọi job kiểm tra đều xanh, và ghi artifact cho tree đó (giữ 30 ngày).
- `schedule` (2:30 UTC hằng đêm) và `workflow_dispatch` luôn chạy đủ.
- Vì sao theo tree mà không theo commit: commit merge trên staging/main là commit mới, nhưng nếu nhánh PR đã cập nhật theo nhánh đích
  thì tree của nó trùng tree của commit thử ghép (`refs/pull/N/merge`) mà CI của PR đã test. PR staging→main cũng trùng tree
  của staging khi main không có gì riêng, nên cũng skip.
- Khi nào vẫn chạy đủ: nhánh PR cũ hơn nhánh đích lúc merge (tree khác), hoặc staging/main có commit đẩy thẳng.

### Chia job chậm nhất thành 4 shard

- `verify` là matrix `shard: [1, 2, 3, 4]`. Mỗi shard lấy danh sách file trong `src/test/java` (sắp xếp), giữ file thứ
  `i` khi `i % 4 == shard - 1`, và đưa các file còn lại vào `-Dsurefire.excludesFile` / `-Dfailsafe.excludesFile`.
  Mỗi file đúng một shard; test mới tự vào một shard.
- Mỗi shard có runner và Postgres service riêng, nên không có test nào dùng chung DB hay cổng với shard khác.
- `docker build --target jvm-runtime` và `postgres-target-guard.test.ps1` ở job riêng `image`, chạy cho mọi PR
  (trước chỉ chạy khi push main).

### Hoàn tác

| Muốn bỏ | Làm |
|---|---|
| Tất cả | `git revert <commit merge của PR này>` rồi PR vào staging như thường. |
| Chỉ phần skip | Xoá job `tested-before` và `record-tree`, xoá hai dòng `needs: tested-before` / `if: needs.tested-before...` ở mỗi job, bỏ `actions: read`. |
| Chỉ phần shard | Ở job `verify` bỏ `strategy`, bước "Pick this shard's test classes" và hai cờ `-D...excludesFile`. |
| Buộc chạy đủ một lần | Actions → erg-spring-ci → Run workflow (dispatch không bao giờ skip). |

Artifact `ci-passed-tree-*` cũ không gây hại; muốn xoá thì Actions → run → Artifacts.

## 2. Chưa làm: self-hosted runner trên máy nhiều core

> KHÔNG cài runner lên production `erg@ssh.erg.edu.vn` (i5-7500, 4 core, đang chạy cả production lẫn staging,
> mỗi lần deploy đã chiếm hết 4 core). Runner chỉ đặt trên máy mới.

### Vì sao

Runner GitHub (`ubuntu-latest`, 4 vCPU) phải dựng lại Postgres, tải cache Maven và biên dịch ở mỗi job. Trên máy riêng
nhiều core, Maven repo và Docker layer cache nằm sẵn trên đĩa, nên 4 shard chạy song song trên một máy mà không mất phần khởi động.

### Cách gắn (khi có máy)

1. Máy Linux (Ubuntu 24.04), tối thiểu 16 core / 32 GB / SSD. Cài Docker, thêm user `gha` vào nhóm `docker`.
   Không đặt chung máy với dữ liệu thật; không mở cổng vào (runner tự gọi ra GitHub).
2. GitHub → repo `erg-spring-boot` → Settings → Actions → Runners → New self-hosted runner → Linux x64. Chạy các lệnh
   GitHub đưa dưới user `gha`, khi `config.sh` hỏi thì đặt label `erg-ci`. Cài service: `sudo ./svc.sh install gha && sudo ./svc.sh start`.
   Muốn 4 shard chạy cùng lúc thì cài 4 runner (4 thư mục, cùng label `erg-ci`).
3. Bảo mật:
   - Repo private → chỉ người có quyền ghi mới chạy được workflow. Nếu repo thành public, KHÔNG để PR từ fork chạy trên runner này
     (Settings → Actions → "Require approval for all outside collaborators"), vì code PR chạy thẳng trên máy.
   - Mỗi job tự dọn: thêm `ACTIONS_RUNNER_HOOK_JOB_STARTED` trỏ tới script xoá `_work/*/target` và `docker compose down -v` của job trước.
   - Runner không giữ secret deploy. Job `deploy` vẫn chạy trên `ubuntu-latest`.
4. Đổi workflow từng bước: chỉ job `verify` trước: `runs-on: [self-hosted, erg-ci]`. Service container `postgres` chạy được
   trên self-hosted Linux có Docker. So thời gian 1 tuần rồi mới chuyển các job khác.
5. Hoàn tác: trả `runs-on` về `ubuntu-latest`; gỡ runner bằng `./config.sh remove`.

### Phương án đi kèm: build image trong CI, đẩy lên GHCR, server chỉ pull

Hiện tại server tự `docker build` mỗi lần deploy (`ops/docker/deploy.sh`), chiếm 4 core của production trong lúc build.

1. Trong `ci.yml`, job `image` (khi push staging/main và các test xanh) build và push:
   `ghcr.io/eduriseglobalvn/erg-spring:<sha>`, label `org.opencontainers.image.revision=<sha>`.
   Cần `permissions: packages: write`, đăng nhập bằng `docker/login-action` (ghim SHA) với `GITHUB_TOKEN`.
   Dùng `docker/build-push-action` với `cache-from/cache-to: type=gha` để lần sau nhanh.
2. Trên server: tạo PAT (fine-grained, chỉ `read:packages`) cho user `erg`, `docker login ghcr.io` một lần (ghi vào nhật ký server).
3. `deploy.sh`: thay bước `docker build` bằng `docker pull ghcr.io/eduriseglobalvn/erg-spring:$SHA`, so label revision với `$SHA`
   trước khi dùng. Giữ đường build tại chỗ làm dự phòng khi pull lỗi.
4. `deploy.yml` không đổi: vẫn gửi `deploy <target> <sha>` qua `ci-entry.sh`.
5. Lợi: server không còn build (bớt 1 phút và hết tranh core với production), image chạy đúng là image CI đã build.
   Rủi ro: thêm một PAT trên server cần xoay vòng; GHCR lỗi thì phải dùng đường build dự phòng.
6. Hoàn tác: trả `deploy.sh` về bước build; `docker logout ghcr.io`; thu hồi PAT.
