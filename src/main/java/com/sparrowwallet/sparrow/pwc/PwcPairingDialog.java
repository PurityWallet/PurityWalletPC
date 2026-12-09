package com.sparrowwallet.sparrow.pwc;

import javafx.scene.control.Label;
import org.bitcoinpurity.pwc.provider.PairingRequest;
import org.bitcoinpurity.pwc.provider.RemotePairingRequest;

import java.util.function.BooleanSupplier;

/** Approval prompt for LOCAL and REMOTE pairing. */
class PwcPairingDialog extends PwcPromptDialog {
    PwcPairingDialog(PairingRequest request, BooleanSupplier isWithdrawn) {
        super("Pair Application", "An application on this computer wants to pair with PurityWallet", isWithdrawn);
        addRequester(request.claimedName(), request.peer());
        if(request.claimedDescription() != null) {
            addDetail("Description by app", request.claimedDescription());
        }
        note("Check that the application shows exactly this code:");
        addCode(request.pairingCode());
        note("Pairing shares no wallet data. The application must ask separately for access and pair again when PWC restarts.");
    }

    PwcPairingDialog(RemotePairingRequest request, BooleanSupplier isWithdrawn) {
        super("Pair Remote Application", "Pair an application on another device", isWithdrawn);
        addClaimedName(request.claimedName());
        addDetail("Application relays", String.join("\n", request.relays()));
        addCode(request.sas());
        note("After approving here, confirm the same code in the remote application. If the codes differ, unpair the application in PWC settings.");
    }

    static String formatCode(String code) {
        return code.length() == 6 ? code.substring(0, 3) + " " + code.substring(3) : code;
    }

    private void addCode(String code) {
        Label codeLabel = new Label(formatCode(code));
        codeLabel.setStyle("-fx-font-size: 32px; -fx-font-family: monospace; -fx-font-weight: bold");
        add(codeLabel);
    }
}
