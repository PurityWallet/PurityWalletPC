package com.sparrowwallet.sparrow.pwc;

import com.sparrowwallet.sparrow.io.OwnerOnlyFiles;
import com.sparrowwallet.sparrow.io.Storage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/** On-disk files for the Provider. */
public class PwcState {
    static final String DIRECTORY = "pwc";
    static final String LEGACY_SNAPSHOT = "provider-state";
    /** The SDK snapshot: it holds pairing secrets and transport private keys, so it is owner-only like the ID salt. */
    static final String SNAPSHOT = "provider-snapshot";

    public static File getDirectory() {
        return new File(Storage.getDataDir(), DIRECTORY);
    }

    static void retireLegacySnapshot(File dir) throws IOException {
        Path path = dir.toPath().resolve(LEGACY_SNAPSHOT);
        if(Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        OwnerOnlyFiles.restrictFile(path);
        Files.move(path, path.resolveSibling(LEGACY_SNAPSHOT + ".retired-" + UUID.randomUUID()), StandardCopyOption.ATOMIC_MOVE);
    }

    /** The saved snapshot, or null if there is none. */
    static byte[] loadSnapshot(File dir) throws IOException {
        Path path = dir.toPath().resolve(SNAPSHOT);
        if(Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        OwnerOnlyFiles.restrictFile(path);
        return Files.readAllBytes(path);
    }

    /** Replaces the snapshot in one step, so that a crash leaves the previous one or the new one. */
    static void saveSnapshot(File dir, byte[] snapshot) throws IOException {
        Path path = dir.toPath().resolve(SNAPSHOT);
        Path temporary = path.resolveSibling(SNAPSHOT + ".new-" + UUID.randomUUID());
        try {
            OwnerOnlyFiles.createFile(temporary);
            Files.write(temporary, snapshot, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.SYNC);
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** Keeps a snapshot the SDK cannot read beside the new one, for diagnosis. */
    static void setAsideSnapshot(File dir) throws IOException {
        Path path = dir.toPath().resolve(SNAPSHOT);
        Files.move(path, path.resolveSibling(SNAPSHOT + ".unreadable-" + UUID.randomUUID()), StandardCopyOption.ATOMIC_MOVE);
    }
}
