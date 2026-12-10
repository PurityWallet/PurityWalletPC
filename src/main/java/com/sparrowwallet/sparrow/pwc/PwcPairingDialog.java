package com.sparrowwallet.sparrow.pwc;

import javafx.scene.control.Label;
import org.bitcoinpurity.pwc.provider.PairingRequest;
import org.bitcoinpurity.pwc.provider.RemotePairingRequest;

import java.util.List;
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

    /** A delegator (REMOTE §4.6) acts for websites: the prompt states what that means, with the wording of PWC-UX-001 §7. */
    PwcPairingDialog(RemotePairingRequest request, boolean delegator, BooleanSupplier isWithdrawn) {
        super(delegator ? "Pair Browser Extension" : "Pair Remote Application",
                delegator ? "An application asks to act for websites" : "Pair an application on another device", isWithdrawn);
        addClaimedName(request.claimedName());
        addDetail("Application relays", String.join("\n", request.relays()));
        if(delegator) {
            for(String statement : List.of("This application will act for websites.", "The wallet will trust the website addresses it reports.",
                    "Each website will still ask for its own permission.")) {
                note(statement).setStyle("-fx-font-weight: bold");
            }
        }
        addCode(request.sas());
        String application = delegator ? "browser extension" : "remote application";
        note("After approving here, confirm the same code in the " + application + ". If the codes differ, unpair the " + application + " in PWC settings.");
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
