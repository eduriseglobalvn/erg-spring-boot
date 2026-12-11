package com.erg.ergspringboot.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.platform.security.AccountActionGuard;
import com.erg.ergspringboot.platform.storage.PrivateObjectStorage;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class UserAvatarsTest {

    private final PrivateObjectStorage storage = mock(PrivateObjectStorage.class);
    private final UserRepository users = mock(UserRepository.class);
    private final UserAvatars avatars = new UserAvatars(storage, users, mock(AccountActionGuard.class));

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void reencodesToA256SquareJpegAndDropsTrailingBytes() throws Exception {
        byte[] png = image("png", 600, 300);
        byte[] smuggled = concat(png, "<script>alert(1)</script>".getBytes(StandardCharsets.US_ASCII));

        byte[] out = AvatarImage.normalize(smuggled);

        assertThat(out[0] & 0xFF).isEqualTo(0xFF);
        assertThat(out[1] & 0xFF).isEqualTo(0xD8);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(out));
        assertThat(decoded.getWidth()).isEqualTo(256);
        assertThat(decoded.getHeight()).isEqualTo(256);
        assertThat(new String(out, StandardCharsets.ISO_8859_1)).doesNotContain("<script>");
    }

    @Test
    void refusesWhatIsNotAnAllowedImage() {
        assertThatThrownBy(() -> AvatarImage.normalize("GIF89a....".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(BadRequestException.class);
        // JPEG magic bytes, but not a JPEG
        assertThatThrownBy(() -> AvatarImage.normalize(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3}))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> AvatarImage.normalize(new byte[AvatarImage.MAX_BYTES + 1]))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void uploadPointsTheUserAtANewFileAndDeletesTheOldOneAfterCommit() throws Exception {
        User user = new User();
        user.setId("u1");
        user.setAvatarUrl(UserAvatars.URL_PREFIX + "11111111-2222-3333-4444-555555555555.jpg");
        when(users.findByIdAndTenantId("u1", "erg")).thenReturn(Optional.of(user));
        TransactionSynchronizationManager.initSynchronization();

        String url = avatars.replaceOwn("u1", "erg", image("jpg", 100, 100));

        assertThat(url).startsWith(UserAvatars.URL_PREFIX).endsWith(".jpg").isEqualTo(user.getAvatarUrl());
        verify(storage).put(startsWith("avatars/"), any(), eq("image/jpeg"));
        verify(storage, never()).delete(any());
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
        verify(storage).delete("avatars/11111111-2222-3333-4444-555555555555.jpg");
    }

    @Test
    void servesOnlyNamesItIssues() {
        assertThat(avatars.read("../private/timekeeping/x.jpg")).isEmpty();
        assertThat(avatars.read("x.png")).isEmpty();
        verify(storage, never()).get(any());
    }

    private static byte[] image(String format, int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
