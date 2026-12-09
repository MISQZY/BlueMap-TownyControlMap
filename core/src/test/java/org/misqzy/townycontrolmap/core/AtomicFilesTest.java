package org.misqzy.townycontrolmap.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AtomicFilesTest {
    @Test
    void createsParentDirectoriesAndWritesFile(@TempDir Path tempDir) throws IOException {
        Path target = tempDir.resolve("nested/dir/config.yaml");
        AtomicFiles.writeString(target, "hello: world\n", false);

        assertEquals("hello: world\n", Files.readString(target));
        try (var files = Files.list(target.getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void overwritesExistingFileOnlyWhenReplaceExistingIsTrue(@TempDir Path tempDir) throws IOException {
        Path target = tempDir.resolve("settings.txt");
        AtomicFiles.writeString(target, "v1", false);

        assertThrows(FileAlreadyExistsException.class, () -> AtomicFiles.writeString(target, "v2", false));
        assertEquals("v1", Files.readString(target));

        AtomicFiles.writeString(target, "v2", true);
        assertEquals("v2", Files.readString(target));
        try (var files = Files.list(tempDir)) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }
}
