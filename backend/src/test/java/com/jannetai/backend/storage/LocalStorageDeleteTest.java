package com.jannetai.backend.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** JanNet Society gate: stored photos are deleted at the end of the retention period. */
class LocalStorageDeleteTest {

    @TempDir
    Path root;

    @Test
    void deletesAStoredFileAndIgnoresOneAlreadyGone() {
        LocalStorageService storage = new LocalStorageService(root.toString(), "test-secret");
        StoredObject stored = storage.store(new MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[]{1, 2, 3}),
                "society/abc/gate/entry");
        assertThat(Files.exists(root.resolve(stored.storageKey()))).isTrue();

        storage.delete(stored.storageKey());
        assertThat(Files.exists(root.resolve(stored.storageKey()))).isFalse();
        storage.delete(stored.storageKey()); // already gone: no error
    }

    @Test
    void refusesPathsOutsideTheStorageRoot() {
        LocalStorageService storage = new LocalStorageService(root.toString(), "test-secret");
        assertThatThrownBy(() -> storage.delete("../outside.jpg")).isInstanceOf(StorageException.class);
        assertThatThrownBy(() -> storage.delete(".")).isInstanceOf(StorageException.class);
    }
}
