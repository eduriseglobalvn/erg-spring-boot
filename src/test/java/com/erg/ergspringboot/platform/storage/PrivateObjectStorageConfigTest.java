package com.erg.ergspringboot.platform.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class PrivateObjectStorageConfigTest {

    private static final String SECRET = "test-only-timekeeping-photo-secret-0123456789";

    @TempDir Path root;

    @Test
    void localDiskStorageIsRefusedUnderProdProfile() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> new PrivateObjectStorageConfig()
                .timekeepingLocalPhotoStorage(root.toString(), SECRET, false, Clock.systemUTC(), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TK_PHOTOS_R2__ENABLED");
        assertThat(new PrivateObjectStorageConfig()
                .timekeepingLocalPhotoStorage(root.toString(), SECRET, false, Clock.systemUTC(), new MockEnvironment()))
                .isNotNull();
    }

    @Test
    void temporaryOptInAllowsLocalDiskUnderProdProfile() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThat(new PrivateObjectStorageConfig()
                .timekeepingLocalPhotoStorage(root.toString(), SECRET, true, Clock.systemUTC(), prod)).isNotNull();
    }

    @Test
    void prodOptInRefusesTheRelativeDefaultRootThatLivesInTheContainerLayer() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> new PrivateObjectStorageConfig()
                .timekeepingLocalPhotoStorage(".erg-private", SECRET, true, Clock.systemUTC(), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ERG_TK_PHOTOS_LOCAL_ROOT");
    }

    @Test
    void prodRefusesBlankSigningSecret() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> new PrivateObjectStorageConfig()
                .timekeepingLocalPhotoStorage(root.toString(), " ", true, Clock.systemUTC(), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SECRET_TK_PHOTO_URL_SIGNING_KEY");
    }

    @Test
    void devKeepsRelativeRootAndRandomSecret() {
        assertThat(new PrivateObjectStorageConfig()
                .timekeepingLocalPhotoStorage(".erg-private", "", false, Clock.systemUTC(), new MockEnvironment()))
                .isNotNull();
    }

    @Test
    void privateBucketMustNotBeThePublicMediaBucket() {
        assertThatThrownBy(() -> PrivateObjectStorageConfig.rejectPublicBucket("erg-media", "ERG-media "))
                .isInstanceOf(IllegalStateException.class);
        assertThatCode(() -> PrivateObjectStorageConfig.rejectPublicBucket("erg-private", "erg-media"))
                .doesNotThrowAnyException();
        assertThatCode(() -> PrivateObjectStorageConfig.rejectPublicBucket("erg-private", ""))
                .doesNotThrowAnyException();
    }
}
