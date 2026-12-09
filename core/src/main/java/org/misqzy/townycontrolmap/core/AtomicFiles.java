package org.misqzy.townycontrolmap.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import lombok.experimental.UtilityClass;

/**
 * Utility for writing UTF-8 text files atomically via a temporary file in the target directory.
 */
@UtilityClass
public final class AtomicFiles {
    public void writeString(Path target, CharSequence content, boolean replaceExisting) throws IOException {
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temporary = Files.createTempFile(parent, target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temporary, content, StandardCharsets.UTF_8);
            CopyOption[] atomicOptions = replaceExisting
                    ? new CopyOption[]{StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING}
                    : new CopyOption[]{StandardCopyOption.ATOMIC_MOVE};
            try {
                Files.move(temporary, target, atomicOptions);
            } catch (AtomicMoveNotSupportedException exception) {
                if (replaceExisting) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.move(temporary, target);
                }
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
