package com.sparrowwallet.sparrow.io;

import com.sparrowwallet.drongo.wallet.Wallet;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public interface WalletExport extends ImportExport {
    void exportWallet(Wallet wallet, OutputStream outputStream, String password) throws ExportException;

    default void exportWalletToFile(Wallet wallet, Path target, String password) throws IOException, ExportException {
        try(OutputStream output = Files.newOutputStream(target)) {
            exportWallet(wallet, output, password);
        }
    }

    String getWalletExportDescription();
    String getExportFileExtension(Wallet wallet);
    boolean isWalletExportScannable();
    boolean walletExportRequiresDecryption();
    default boolean isWalletExportFile() {
        return true;
    }
    default boolean exportsAllWallets() {
        return false;
    }
}
