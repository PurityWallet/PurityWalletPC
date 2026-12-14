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
import org.bitcoinpurity.pwc.provider.DelegatedPrincipal;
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
import java.util.Optional;
import java.util.function.Function;

/** Settings for the PWC provider, browser extensions, and the paired applications with their websites and grants (PWC-UX-001 §9). */
public class PwcSettingsController extends SettingsDetailController {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault());

    @FXML
    private UnlabeledToggleSwitch enabled;

    @FXML
    private Label status;

    @FXML
    private UnlabeledToggleSwitch browserEnabled;

    @FXML
    private Label browserStatus;

    @FXML
    private Button changePort;

    @FXML
    private Button pairRemote;

    @FXML
    private Label remoteStatus;

    @FXML
    private Label remoteCode;

    @FXML
    private TableView<PairedClient> clients;

    @FXML
    private TableView<DelegatedPrincipal> websites;

    @FXML
    private TableView<Grant> grants;

    @FXML
    private Button unpair;

    @FXML
    private Button revokeWebsite;

    @FXML
    private Button revoke;

    private Task<Void> remotePairing;
    private boolean revertingBrowserSwitch;
    private boolean grantsOutlastPwc;

    @Override
    public void initializeView(Config config) {
        clients.setPlaceholder(new Label("No applications paired yet"));
        clients.getColumns().add(column("Name given by app (not verified)", PairedClient::claimedName));
        clients.getColumns().add(column("Application", PwcSettingsController::kind));
        clients.getColumns().add(column("Paired", client -> date(client.pairedAt())));
        clients.getColumns().add(column("Last connected", client -> date(client.lastConnectedAt())));
        clients.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        grants.setPlaceholder(new Label("No access granted"));
        grants.getColumns().add(column("Allowed", grant -> String.join(", ", grant.scopes())));
        grants.getColumns().add(column("Accounts", this::resources));
        grants.getColumns().add(column("Expires", grant -> grant.expiresAt() != null ? date(grant.expiresAt()) : grantsOutlastPwc ? "No expiry" : "Until PWC stops"));
        grants.getColumns().add(column("Limit (sat)", grant -> grant.constraints() == null || grant.constraints().maxAmountSatsPerRequest() == null ? "None"
                : String.format(Locale.ROOT, "%,d", grant.constraints().maxAmountSatsPerRequest())));
        grants.getColumns().add(column("Status", grant -> grant.status().name().toLowerCase(Locale.ROOT)));
        grants.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        websites.getColumns().add(column("Website", DelegatedPrincipal::origin));
        websites.getColumns().add(column("Window", website -> website.isPrivate() ? "Private" : "Normal"));
        websites.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        clients.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, client) -> {
            showWebsites(client);
            showGrants();
        });
        websites.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, website) -> showGrants());
        unpair.disableProperty().bind(clients.getSelectionModel().selectedItemProperty().isNull());
        revokeWebsite.disableProperty().bind(websites.getSelectionModel().selectedItemProperty().isNull());
        revoke.disableProperty().bind(grants.getSelectionModel().selectedItemProperty().isNull());

        enabled.setSelected(config.isPwcEnabled());
        enabled.selectedProperty().addListener((observable, oldValue, newValue) -> {
            config.setPwcEnabled(newValue);
            AppServices.get().setPwcEnabled(newValue);
            if(!newValue) {
                remoteStatus.setText("");
                remoteCode.setText("");
            }
            refresh(null);
        });
        browserEnabled.setSelected(config.isPwcBrowserEnabled());
        browserEnabled.selectedProperty().addListener((observable, oldValue, newValue) -> {
            if(revertingBrowserSwitch) {
                return;
            }
            if(newValue && !config.isPwcBrowserConfirmed()) {
                if(!confirmBrowserExtensions(config.getPwcBrowserPort())) {
                    revertingBrowserSwitch = true;
                    browserEnabled.setSelected(false);
                    revertingBrowserSwitch = false;
                    return;
                }
                config.setPwcBrowserConfirmed(true);
            }
            config.setPwcBrowserEnabled(newValue);
            AppServices.get().restartPwc();
            refresh(null);
        });
        refresh(null);
    }

    /** D-1: asked the first time browser extensions are allowed. */
    private static boolean confirmBrowserExtensions(int port) {
        return AppServices.showWarningDialog("Allow Browser Extensions", "PurityWallet will listen on 127.0.0.1 port " + port
                + " so that a PWC browser extension on this computer can pair with it through Pair Remote App.\n\n"
                + "A paired extension acts for websites: the wallet trusts the website addresses it reports, and each website still asks for its own permission.\n\n"
                + "PWC restarts now, so applications on this computer must pair again.", ButtonType.CANCEL, ButtonType.OK).filter(ButtonType.OK::equals).isPresent();
    }

    private static String kind(PairedClient client) {
        if(client.isDelegator()) {
            return "Browser extension, acts for websites" + (Config.get().isPwcBrowserEnabled() ? "" : " (browser extensions are off)");
        }
        return client.remote() == null ? application(client.peer()) : "Remote application";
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

    private void showWebsites(PairedClient client) {
        PwcService service = service();
        boolean delegator = client != null && client.isDelegator();
        websites.setPlaceholder(new Label(delegator ? "No websites yet" : "Select a browser extension to see its websites"));
        DelegatedPrincipal selected = websites.getSelectionModel().getSelectedItem();
        websites.getItems().setAll(!delegator || service == null ? List.of() : service.delegatedPrincipals(client.clientId()));
        if(selected != null) {
            websites.getItems().stream().filter(website -> website.clientId().equals(selected.clientId())).findFirst().ifPresent(websites.getSelectionModel()::select);
        }
    }

    /** The grants of the selected website, or else of the selected application. */
    private void showGrants() {
        PwcService service = service();
        PairedClient client = clients.getSelectionModel().getSelectedItem();
        DelegatedPrincipal website = websites.getSelectionModel().getSelectedItem();
        String clientId = website != null ? website.clientId() : client == null ? null : client.clientId();
        grantsOutlastPwc = website != null ? !website.isPrivate() : client != null && client.isDelegator();
        grants.getItems().setAll(clientId == null || service == null ? List.of()
                : service.grants().stream().filter(grant -> grant.clientId().equals(clientId)).toList());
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
        showWebsites(clients.getSelectionModel().getSelectedItem());
        showGrants();

        Config config = Config.get();
        int port = config.getPwcBrowserPort();
        boolean delegators = clients.getItems().stream().anyMatch(PairedClient::isDelegator);
        if(!config.isPwcBrowserEnabled()) {
            browserStatus.setText("Off (port " + port + ")" + (delegators ? ". Paired browser extensions stay paired but cannot act for websites until this is on again." : ""));
        } else if(current != PwcService.Status.RUNNING) {
            browserStatus.setText("Starts with PWC on port " + port);
        } else if(service.getRelayUrl() != null) {
            browserStatus.setText("Listening at " + service.getRelayUrl());
        } else {
            browserStatus.setText(service.getBrowserMessage());
        }
        browserEnabled.setDisable(current == PwcService.Status.UNAVAILABLE || !config.isPwcEnabled());
        changePort.setDisable(current == PwcService.Status.UNAVAILABLE);
    }

    static boolean validPort(String text) {
        try {
            int port = Integer.parseInt(text.strip());
            return port >= 1024 && port <= 65535;
        } catch(NumberFormatException e) {
            return false;
        }
    }

    /** S-2: the SDK keeps each pairing on the relay it was made through, so extensions paired on the old port must pair again. */
    @FXML
    public void changePort(ActionEvent event) {
        Config config = Config.get();
        TextInputDialog dialog = new TextInputDialog(String.valueOf(config.getPwcBrowserPort()));
        dialog.initOwner(changePort.getScene().getWindow());
        dialog.setTitle("Extension Relay Port");
        dialog.setHeaderText("The port of the relay for browser extensions on 127.0.0.1, from 1024 to 65535. Browser extensions must use the same port.");
        dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty().bind(Bindings.createBooleanBinding(
                () -> !validPort(dialog.getEditor().getText()), dialog.getEditor().textProperty()));
        Optional<Integer> port = dialog.showAndWait().map(text -> Integer.parseInt(text.strip()));
        if(port.isEmpty() || port.get() == config.getPwcBrowserPort()) {
            return;
        }
        boolean delegators = clients.getItems().stream().anyMatch(PairedClient::isDelegator);
        if(delegators && AppServices.showWarningDialog("Change Extension Relay Port", "Browser extensions paired through port " + config.getPwcBrowserPort()
                + " cannot reach PurityWallet on port " + port.get() + " and must pair again. Change the port?", ButtonType.CANCEL, ButtonType.OK)
                .filter(ButtonType.OK::equals).isEmpty()) {
            return;
        }
        config.setPwcBrowserPort(port.get());
        if(config.isPwcBrowserEnabled()) {
            AppServices.get().restartPwc();
        }
        refresh(null);
    }

    @FXML
    private void pairRemote() {
        PwcService service = service();
        if(service == null || service.getStatus() != PwcService.Status.RUNNING || remotePairing != null) {
            return;
        }

        List<String> currentRelays = service.getRemoteRelays();
        boolean browser = service.getRelayUrl() != null;
        TextArea relays = new TextArea(String.join("\n", service.getPairingRelays()));
        relays.setPrefRowCount(3);
        relays.setEditable(currentRelays.isEmpty() || browser);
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
        dialog.setHeaderText(browser ? "Paste a pairing link from the browser extension or remote app. The relay for browser extensions on this computer is always included; you can change the other relays."
                : currentRelays.isEmpty() ? "Paste a pairing link from the remote app. You can change the wallet relays."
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
        remoteCode.setText("");
        task.messageProperty().addListener((observable, previous, code) -> {
            remoteStatus.setText("Compare code " + code + " in the browser extension or remote application.");
            remoteCode.setText(code);
        });
        task.setOnSucceeded(event -> finishRemotePairing("Confirm code " + task.getMessage()
                + " in the browser extension or remote application. If it shows another code, unpair it below."));
        task.setOnFailed(event -> {
            remoteCode.setText("");
            finishRemotePairing(remotePairingError(task.getException()));
        });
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
                case DELEGATION_DISABLED -> "This link is from a browser extension. Turn on \"Allow browser extensions\" first, then pair again.";
            };
        }
        return "Remote pairing could not be completed. Check that PWC is running.";
    }

    @FXML
    public void unpair(ActionEvent event) {
        PairedClient client = clients.getSelectionModel().getSelectedItem();
        if(client != null && AppServices.showWarningDialog("Unpair application", unpairWarning(client), ButtonType.CANCEL, ButtonType.OK).filter(ButtonType.OK::equals).isPresent()) {
            service().unpairClient(client.clientId());
            refresh(null);
        }
    }

    /** REMOTE §6.2: unpairing a browser extension also removes every website it acts for. */
    private String unpairWarning(PairedClient client) {
        String warning = "Unpair \"" + client.claimedName() + "\"? It loses all access and must pair again to reconnect.";
        if(client.isDelegator()) {
            int count = service().delegatedPrincipals(client.clientId()).size();
            warning += " Every website it acts for (" + count + ") is removed too, with all of its access.";
        }
        return warning;
    }

    @FXML
    public void revokeWebsite(ActionEvent event) {
        DelegatedPrincipal website = websites.getSelectionModel().getSelectedItem();
        if(website != null) {
            service().revokeDelegated(website.clientId());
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
