package com.sparrowwallet.sparrow.io;

import com.sparrowwallet.drongo.wallet.Keystore;
import com.sparrowwallet.drongo.wallet.KeystoreSource;
import com.sparrowwallet.drongo.wallet.Wallet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WalletExportPermissionsTest {
    @TempDir Path dir;

    @Test
    void permissionsArePrivateBeforeWritingAndAfterReplacement() throws Exception {
        Path target = Files.writeString(dir.resolve("export.json"), "original");
        if(target.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-r--r--"));
        }
        Wallet wallet = new Wallet();
        Keystore keystore = new Keystore();
        keystore.setSource(KeystoreSource.SW_SEED);
        wallet.getKeystores().add(keystore);
        var exporter = new Electrum() {
            @Override
            public void exportWallet(Wallet wallet, OutputStream out, String password) throws ExportException {
                try(var files = Files.list(dir)) {
                    Path pending = files.filter(path -> !path.equals(target)).findFirst().orElseThrow();
                    assertPrivate(pending);
                    assertEquals("original", Files.readString(target));
                    out.write(42);
                    if("fail".equals(password)) throw new ExportException("interrupted export");
                } catch(IOException e) {
                    throw new ExportException(e);
                }
            }
        };
        assertThrows(ExportException.class, () -> exporter.exportWalletToFile(wallet, target, "fail"));
        assertEquals("original", Files.readString(target));
        try(var files = Files.list(dir)) {
            assertEquals(List.of(target), files.toList());
        }
        exporter.exportWalletToFile(wallet, target, null);
        assertPrivate(target);
        assertArrayEquals(new byte[]{42}, Files.readAllBytes(target));
    }

    private void assertPrivate(Path path) throws IOException {
        if(path.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(path));
        } else {
            var acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
            assertEquals(1, acl.getAcl().size());
            assertEquals(AclEntryType.ALLOW, acl.getAcl().getFirst().type());
            assertEquals(acl.getOwner(), acl.getAcl().getFirst().principal());
        }
    }
}
