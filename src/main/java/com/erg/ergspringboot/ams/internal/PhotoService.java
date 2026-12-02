package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.PhotoView;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsPhoto;
import com.erg.ergspringboot.ams.persistence.AmsPhotoRepository;
import com.erg.ergspringboot.platform.storage.PrivateObjectStorage;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Asset photos in the private bucket: type from the bytes (JPEG, WebP, PNG), 2 MB, read by 5 minute URLs. */
@Service
public class PhotoService {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final Duration URL_TTL = Duration.ofMinutes(5);
    private static final Pattern SAFE_TENANT = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

    private final PrivateObjectStorage storage;
    private final AmsPhotoRepository photos;
    private final AmsAssetRepository assets;
    private final ActivityLog activity;
    private final Clock clock;

    PhotoService(PrivateObjectStorage storage, AmsPhotoRepository photos, AmsAssetRepository assets, ActivityLog activity,
            Clock clock) {
        this.storage = storage;
        this.photos = photos;
        this.assets = assets;
        this.activity = activity;
        this.clock = clock;
    }

    @Transactional
    public PhotoView store(Actor actor, String assetId, byte[] bytes) {
        assets.findByIdAndTenantId(assetId, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_ASSET_NOT_FOUND", "Không tìm thấy tài sản"));
        String key = putObject(actor.tenantId(), bytes);
        AmsPhoto photo = new AmsPhoto();
        photo.setTenantId(actor.tenantId());
        photo.setAssetId(assetId);
        photo.setStorageKey(key);
        photo.setContentType(contentType(key));
        photo.setSizeBytes(bytes.length);
        photo.setUploadedBy(actor.userId());
        photos.save(photo);
        activity.record(actor, "asset.photo", "asset", assetId, "Thêm ảnh tài sản");
        return view(photo);
    }

    /** Validates the image, stores it in the private bucket and removes it again if the surrounding transaction rolls back. */
    String putObject(String tenantId, byte[] bytes) {
        String key = keyFor(tenantId, bytes);
        storage.put(key, bytes, contentType(key));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) discard(List.of(key));
            }
        });
        return key;
    }

    String presign(String key) {
        return storage.presignGet(key, URL_TTL).toString();
    }

    @Transactional(readOnly = true)
    public List<PhotoView> list(Actor actor, String assetId) {
        assets.findByIdAndTenantId(assetId, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_ASSET_NOT_FOUND", "Không tìm thấy tài sản"));
        return photos.findByTenantIdAndAssetIdOrderByCreatedAtAsc(actor.tenantId(), assetId).stream().map(this::view).toList();
    }

    /** The rows go with the asset (cascade); the objects are deleted once the delete committed. */
    void forgetAsset(Actor actor, String assetId) {
        List<String> keys = photos.findByTenantIdAndAssetIdOrderByCreatedAtAsc(actor.tenantId(), assetId).stream()
                .map(AmsPhoto::getStorageKey).toList();
        if (keys.isEmpty()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                discard(keys);
            }
        });
    }

    /** {@code ams/<tenant>/<yyyy>/<MM>/<uuid>.<ext>}; the extension is chosen from the magic bytes. */
    String keyFor(String tenantId, byte[] bytes) {
        if (bytes == null || bytes.length == 0) throw invalidPhoto();
        if (bytes.length > MAX_BYTES) throw AmsException.invalid("Ảnh tối đa 2 MB");
        String extension = isJpeg(bytes) ? "jpg" : isWebp(bytes) ? "webp" : isPng(bytes) ? "png" : null;
        if (extension == null) throw invalidPhoto();
        if (tenantId == null || !SAFE_TENANT.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("tenant id is not usable in a storage key");
        }
        ZonedDateTime now = clock.instant().atZone(ZoneOffset.UTC);
        return "ams/%s/%04d/%02d/%s.%s".formatted(tenantId, now.getYear(), now.getMonthValue(), UUID.randomUUID(), extension);
    }

    private PhotoView view(AmsPhoto photo) {
        return new PhotoView(photo.getId(), storage.presignGet(photo.getStorageKey(), URL_TTL).toString(), photo.getCreatedAt());
    }

    private void discard(List<String> keys) {
        for (String key : keys) {
            try {
                storage.delete(key);
            } catch (RuntimeException ex) {
                log.warn("Discarding an AMS photo failed: {}", ex.getClass().getSimpleName());
            }
        }
    }

    private static String contentType(String key) {
        return key.endsWith(".jpg") ? "image/jpeg" : key.endsWith(".webp") ? "image/webp" : "image/png";
    }

    private static AmsException invalidPhoto() {
        return AmsException.invalid("Ảnh không hợp lệ (chỉ nhận JPEG, WebP, PNG)");
    }

    private static boolean isJpeg(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private static boolean isWebp(byte[] b) {
        return b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static boolean isPng(byte[] b) {
        return b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
    }
}
