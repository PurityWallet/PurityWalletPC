package com.sparrowwallet.sparrow.settings;

import com.sparrowwallet.sparrow.AppServices;
import com.sparrowwallet.sparrow.control.UnlabeledToggleSwitch;
import com.sparrowwallet.sparrow.io.Config;
import com.sparrowwallet.sparrow.pwc.PwcService;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import org.bitcoinpurity.pwc.provider.AccountInfo;
import org.bitcoinpurity.pwc.provider.Grant;
import org.bitcoinpurity.pwc.provider.PairedClient;
import org.bitcoinpurity.pwc.provider.PeerInfo;
import org.bitcoinpurity.pwc.provider.RemoteException;
import org.bitcoinpurity.pwc.provider.WalletInfo;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Settings for the PWC provider and its paired applications and grants. */
public class PwcSettingsController extends SettingsDetailController {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault());

    @FXML
    private UnlabeledToggleSwitch enabled;

    @FXML
    private Label status;

    @FXML
    private Button pairRemote;

    @FXML
    private Label remoteStatus;

    @FXML
    private TableView<PairedClient> clients;

    @FXML
    private TableView<Grant> grants;

    @FXML
    private Button unpair;

    @FXML
    private Button revoke;

    private Task<Void> remotePairing;

    @Override
    public void initializeView(Config config) {
        clients.setPlaceholder(new Label("No applications paired yet"));
        clients.getColumns().add(column("Name given by app (not verified)", PairedClient::claimedName));
        clients.getColumns().add(column("Application", client -> client.remote() == null ? application(client.peer()) : "Remote application"));
        clients.getColumns().add(column("Paired", client -> date(client.pairedAt())));
        clients.getColumns().add(column("Last connected", client -> date(client.lastConnectedAt())));
        clients.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        grants.setPlaceholder(new Label("No access granted"));
        grants.getColumns().add(column("Allowed", grant -> String.join(", ", grant.scopes())));
        grants.getColumns().add(column("Accounts", this::resources));
        grants.getColumns().add(column("Expires", grant -> grant.expiresAt() == null ? "Until PWC stops" : date(grant.expiresAt())));
        grants.getColumns().add(column("Limit (sat)", grant -> grant.constraints() == null || grant.constraints().maxAmountSatsPerRequest() == null ? "None"
                : String.format(Locale.ROOT, "%,d", grant.constraints().maxAmountSatsPerRequest())));
        grants.getColumns().add(column("Status", grant -> grant.status().name().toLowerCase(Locale.ROOT)));
        grants.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        clients.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, client) -> showGrants(client));
        unpair.disableProperty().bind(clients.getSelectionModel().selectedItemProperty().isNull());
        revoke.disableProperty().bind(grants.getSelectionModel().selectedItemProperty().isNull());

        enabled.setSelected(config.isPwcEnabled());
        enabled.selectedProperty().addListener((observable, oldValue, newValue) -> {
            config.setPwcEnabled(newValue);
            AppServices.get().setPwcEnabled(newValue);
            if(!newValue) {
                remoteStatus.setText("");
            }
            refresh(null);
        });
        refresh(null);
    }

    private static <T> TableColumn<T, String> column(String title, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }

    private static String date(Instant instant) {
        return instant == null ? "" : DATE.format(instant);
    }

    private static String application(PeerInfo peer) {
        return peer == null || peer.executable() == null ? "Unknown" : peer.executable().toString();
    }

    private PwcService service() {
        return AppServices.get().getPwcService();
    }

    private String resources(Grant grant) {
        PwcService service = service();
        List<String> names = new ArrayList<>();
        for(String walletId : grant.walletIds()) {
            names.add(service == null || service.getBackend() == null ? walletId
                    : service.getBackend().wallet(walletId).map(WalletInfo::displayName).orElse("A closed wallet"));
        }
        for(String accountId : grant.accountIds()) {
            names.add(service == null || service.getBackend() == null ? accountId
                    : service.getBackend().account(accountId).map(AccountInfo::displayName).orElse("An account of a closed wallet"));
        }
        return names.isEmpty() ? "None" : String.join(", ", names);
    }

    private void showGrants(PairedClient client) {
        PwcService service = service();
        grants.getItems().setAll(client == null || service == null ? List.of()
                : service.grants().stream().filter(grant -> grant.clientId().equals(client.clientId())).toList());
    }

    @FXML
    public void refresh(ActionEvent event) {
        PwcService service = service();
        PwcService.Status current = service == null ? PwcService.Status.UNAVAILABLE : service.getStatus();
        String text = switch(current) {
            case RUNNING -> "Listening at " + service.getEndpoint();
            case STOPPED -> "Off";
            case FAILED -> "Not running";
            case UNAVAILABLE -> service == null ? "Available in the desktop application only" : "Not available";
        };
        String message = service == null ? null : service.getMessage();
        status.setText(message == null ? text : text + ". " + message);
        enabled.setDisable(current == PwcService.Status.UNAVAILABLE);
        pairRemote.setDisable(current != PwcService.Status.RUNNING || remotePairing != null);

        PairedClient selected = clients.getSelectionModel().getSelectedItem();
        clients.getItems().setAll(service == null ? List.of() : service.pairedClients());
        if(selected != null) {
            clients.getItems().stream().filter(client -> client.clientId().equals(selected.clientId())).findFirst().ifPresent(clients.getSelectionModel()::select);
        }
        showGrants(clients.getSelectionModel().getSelectedItem());
    }

    @FXML
    private void pairRemote() {
        PwcService service = service();
        if(service == null || service.getStatus() != PwcService.Status.RUNNING || remotePairing != null) {
            return;
        }

        List<String> currentRelays = service.getRemoteRelays();
        TextArea relays = new TextArea(String.join("\n", currentRelays));
        relays.setPrefRowCount(3);
        relays.setEditable(currentRelays.isEmpty());
        relays.setPromptText("One wss:// relay URL per line");
        TextField link = new TextField();
        link.setPromptText("pwc-remote://…");

        GridPane fields = new GridPane();
        fields.setHgap(10);
        fields.setVgap(10);
        fields.addRow(0, new Label("Pairing link"), link);
        fields.addRow(1, new Label("Wallet relays"), relays);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(pairRemote.getScene().getWindow());
        dialog.setTitle("Pair Remote Application");
        dialog.setHeaderText(currentRelays.isEmpty() ? "Paste a pairing link from the remote app and enter your relay URLs."
                : "Paste a pairing link from the remote app. Restart PWC to change the wallet relays.");
        dialog.getDialogPane().setContent(fields);
        ButtonType pair = ButtonType.NEXT;
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, pair);
        dialog.getDialogPane().lookupButton(pair).disableProperty().bind(Bindings.createBooleanBinding(
                () -> !link.getText().strip().startsWith("pwc-remote://") || relays.getText().isBlank(), link.textProperty(), relays.textProperty()));
        if(dialog.showAndWait().filter(pair::equals).isEmpty()) {
            return;
        }

        String uri = link.getText().strip();
        link.clear();
        List<String> relayUrls = relays.getText().lines().map(String::strip).filter(line -> !line.isEmpty()).distinct().toList();
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws RemoteException {
                service.pairRemote(relayUrls, uri, this::updateMessage);
                return null;
            }
        };
        remotePairing = task;
        remoteStatus.setText("Pairing in progress…");
        task.messageProperty().addListener((observable, previous, code) ->
                remoteStatus.setText("Compare code " + code + " in the remote application."));
        task.setOnSucceeded(event -> finishRemotePairing("Confirm code " + task.getMessage() + " in the remote application."));
        task.setOnFailed(event -> finishRemotePairing(remotePairingError(task.getException())));
        refresh(null);
        Thread.ofVirtual().name("pwc-remote-pairing").start(task);
    }

    private void finishRemotePairing(String message) {
        remotePairing = null;
        remoteStatus.setText(message);
        refresh(null);
    }

    private static String remotePairingError(Throwable error) {
        if(error instanceof RemoteException remote) {
            return switch(remote.kind()) {
                case INVALID_RELAY -> "Enter one to eight valid relay URLs.";
                case INVALID_URI -> "The remote pairing link is invalid.";
                case REFUSED -> "Remote pairing was declined.";
                case EXPIRED -> "Remote pairing timed out. Open a new pairing link.";
                case RELAY_UNAVAILABLE -> "The remote application's relays could not be reached.";
            };
        }
        return "Remote pairing could not be completed. Check that PWC is running.";
    }

    @FXML
    public void unpair(ActionEvent event) {
        PairedClient client = clients.getSelectionModel().getSelectedItem();
        if(client != null && AppServices.showWarningDialog("Unpair application", "Unpair \"" + client.claimedName()
                + "\"? It loses all access and must pair again to reconnect.", ButtonType.CANCEL, ButtonType.OK).filter(ButtonType.OK::equals).isPresent()) {
            service().unpairClient(client.clientId());
            refresh(null);
        }
    }

    @FXML
    public void revoke(ActionEvent event) {
        Grant grant = grants.getSelectionModel().getSelectedItem();
        if(grant != null) {
            service().revokeGrant(grant.grantId());
            refresh(null);
        }
    }
}
