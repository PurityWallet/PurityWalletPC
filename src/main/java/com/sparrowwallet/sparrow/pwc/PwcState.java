package com.sparrowwallet.sparrow.pwc;

import com.sparrowwallet.sparrow.io.OwnerOnlyFiles;
import com.sparrowwallet.sparrow.io.Storage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** On-disk files for the LOCAL Provider. */
public class PwcState {
    static final String DIRECTORY = "pwc";
    static final String LEGACY_SNAPSHOT = "provider-state";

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
}
