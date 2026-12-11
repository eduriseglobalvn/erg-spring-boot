package com.erg.ergspringboot.users;

import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.security.AccountActionGuard;
import com.erg.ergspringboot.platform.security.AccountActionGuard.AccountAction;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.storage.LocalPrivateObjectStorage;
import com.erg.ergspringboot.platform.storage.PrivateObjectStorage;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Own-avatar upload/removal. Images live in the private object store under {@code avatars/<uuid>.jpg} and are
 * served by {@link #URL_PREFIX}; every upload gets a new name, so the served file never changes and caches forever.
 */
@Service
public class UserAvatars {

    public static final String URL_PREFIX = "/api/v1/users/avatars/";
    private static final String DEFAULT_TENANT = "erg";
    private static final Pattern FILE = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg");
    private static final Logger log = LoggerFactory.getLogger(UserAvatars.class);

    private final PrivateObjectStorage storage;
    private final UserRepository users;
    private final AccountActionGuard guard;

    UserAvatars(PrivateObjectStorage storage, UserRepository users, AccountActionGuard guard) {
        this.storage = storage;
        this.users = users;
        this.guard = guard;
    }

    /** Validates and re-encodes the upload, stores it and points the caller's avatar at it; returns the new URL. */
    @Transactional
    public String replaceOwn(String userId, String tenantId, byte[] upload) {
        byte[] jpeg = AvatarImage.normalize(upload);
        User user = find(userId, tenantId);
        String file = UUID.randomUUID() + ".jpg";
        String key = LocalPrivateObjectStorage.AVATAR_PREFIX + file;
        storage.put(key, jpeg, "image/jpeg");
        String previous = user.getAvatarUrl();
        user.setAvatarUrl(URL_PREFIX + file);
        users.save(user);
        afterCompletion(key, previous);
        return user.getAvatarUrl();
    }

    @Transactional
    public void removeOwn(String userId, String tenantId) {
        clear(find(userId, tenantId));
    }

    /** Moderation: someone who may lock the account may also take its picture down. */
    @Transactional
    public void removeFor(ErgPrincipal actor, String targetUserId) {
        guard.assertCanActOn(actor, targetUserId, AccountAction.LOCK);
        clear(find(targetUserId, actor.tenantId()));
    }

    /** Bytes of a served avatar; empty for names this service never issues. */
    public Optional<byte[]> read(String file) {
        if (file == null || !FILE.matcher(file).matches()) return Optional.empty();
        return storage.get(LocalPrivateObjectStorage.AVATAR_PREFIX + file);
    }

    private void clear(User user) {
        String previous = user.getAvatarUrl();
        if (previous == null) return;
        user.setAvatarUrl(null);
        users.save(user);
        afterCompletion(null, previous);
    }

    /** Rollback drops the new object; commit drops the replaced one (only if it is ours, not an old external URL). */
    private void afterCompletion(String created, String previousUrl) {
        String previousKey = previousUrl != null && previousUrl.startsWith(URL_PREFIX)
                && FILE.matcher(previousUrl.substring(URL_PREFIX.length())).matches()
                ? LocalPrivateObjectStorage.AVATAR_PREFIX + previousUrl.substring(URL_PREFIX.length()) : null;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK && created != null) discard(created);
                if (status == STATUS_COMMITTED && previousKey != null) discard(previousKey);
            }
        });
    }

    private void discard(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException ex) {
            log.warn("Discarding an avatar failed: {}", ex.getClass().getSimpleName());
        }
    }

    private User find(String userId, String tenantId) {
        String tenant = tenantId == null || tenantId.isBlank() ? DEFAULT_TENANT : tenantId.trim();
        return users.findByIdAndTenantId(userId, tenant).orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }
}
