package com.sparrowwallet.sparrow.pwc;

import com.sparrowwallet.drongo.Network;
import com.sparrowwallet.sparrow.EventManager;
import com.sparrowwallet.sparrow.SparrowWallet;
import org.bitcoinpurity.pwc.provider.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** Serves the wallets open in this application over PWC LOCAL and, when requested, REMOTE. */
public class PwcService {
    private static final Logger log = LoggerFactory.getLogger(PwcService.class);

    public enum Status { STOPPED, RUNNING, FAILED, UNAVAILABLE }

    private final PwcHost host;
    private final File dir;
    private final Path endpointDirectory;
    private final String providerId;
    private final BiFunction<PwcService, PwcWalletBackend, PromptHandler> prompts;

    private PwcWalletBackend backend;
    private Provider provider;
    private LocalServer server;
    private RemoteServer remoteServer;
    private List<String> remoteRelays = List.of();
    private Consumer<String> remotePairingCode;
    private PwcEventForwarder forwarder;
    private ScheduledExecutorService executor;
    private Status status = Status.STOPPED;
    private volatile boolean running;
    private String message;

    /** {@code endpointDirectory} null uses the platform's default endpoint. */
    public PwcService(PwcHost host, File dir, Path endpointDirectory, String providerId, BiFunction<PwcService, PwcWalletBackend, PromptHandler> prompts) {
        this.host = host;
        this.dir = dir;
        this.endpointDirectory = endpointDirectory;
        this.providerId = providerId;
        this.prompts = prompts;
    }

    public static String providerId(Network network) {
        return network == Network.MAINNET ? "puritywallet" : "puritywallet-" + network.getName();
    }

    static String platform() {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch");
        return (os.startsWith("mac") ? "macos" : os.startsWith("windows") ? "windows" : os) + "-" + ("amd64".equals(arch) ? "x86_64" : "arm64".equals(arch) ? "aarch64" : arch);
    }

    static String describe(EndpointException.Kind kind, Path path, String detail) {
        return switch(kind) {
            case ALREADY_RUNNING -> "Another PurityWallet instance already serves PWC at " + path + ".";
            case NAME_TAKEN -> "Another program uses the PWC pipe name " + path + ", so PWC stays off.";
            case UNSAFE_DIRECTORY -> "The PWC endpoint directory " + path + " must belong to you and be closed to other users.";
            case PATH_TOO_LONG -> "The PWC socket path " + path + " is too long for this system.";
            case IO -> "PWC could not open its endpoint at " + path + ": " + detail;
        };
    }

    public synchronized void start() {
        if(status == Status.RUNNING || status == Status.UNAVAILABLE) {
            return;
        }
        if("macos-x86_64".equals(platform())) {
            status = Status.UNAVAILABLE;
            message = "PWC is not available on this platform (Intel Mac).";
            return;
        }
        message = null;
        try {
            backend = new PwcWalletBackend(host, PwcIds.load(dir));
            Config config = Config.defaults().toBuilder().providerName(SparrowWallet.APP_NAME).providerVersion(SparrowWallet.APP_VERSION).build();
            provider = Provider.create(backend, config, prompts.apply(this, backend));
            server = endpointDirectory == null ? LocalServer.start(provider, providerId) : LocalServer.start(provider, endpointDirectory, providerId);
            PwcState.retireLegacySnapshot(dir);
            executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "pwc-events");
                thread.setDaemon(true);
                return thread;
            });
            executor.scheduleWithFixedDelay(backend::expireApprovals, 1, 1, TimeUnit.SECONDS);
            Provider notified = provider;
            ScheduledExecutorService events = executor;
            forwarder = new PwcEventForwarder(backend.getIds(), host::openWalletForms, event -> {
                try {
                    events.execute(() -> notifyIfRunning(notified, event));
                } catch(RejectedExecutionException e) {
                    // The service is stopping.
                }
            });
            EventManager.get().register(forwarder);
            status = Status.RUNNING;
            running = true;
            log.info("PWC provider listening on " + server.path());
        } catch(LinkageError e) {
            status = Status.UNAVAILABLE;
            message = "PWC is not available on this platform: the PWC SDK has no native library for " + platform() + ".";
            log.info(message, e);
            closeResources();
        } catch(EndpointException e) {
            status = Status.FAILED;
            message = describe(e.kind(), e.path(), e.getMessage());
            log.warn(message);
            closeResources();
        } catch(IOException | RuntimeException e) {
            status = Status.FAILED;
            message = "PWC could not start: " + e.getMessage();
            log.error(message, e);
            closeResources();
        }
    }

    public synchronized void stop() {
        if(status != Status.RUNNING) {
            return;
        }
        running = false;
        EventManager.get().unregister(forwarder);
        backend.close();
        server.close();
        server = null;
        closeRemote();

        // Closing the listeners leaves the pairings in the Provider's state.
        for(PairedClient client : provider.pairedClients()) {
            provider.unpairClient(client.clientId());
        }
        closeResources();
        status = Status.STOPPED;
    }

    private synchronized void notifyIfRunning(Provider notified, BackendEvent event) {
        if(running && provider == notified) {
            notified.notify(event);
        }
    }

    private void closeResources() {
        if(executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if(server != null) {
            server.close();
            server = null;
        }
        closeRemote();
        if(backend != null) {
            backend.close();
            backend = null;
        }
        if(provider != null) {
            provider.close();
            provider = null;
        }
    }

    /** Blocks while the user approves and the SDK delivers the pairing. Call off the JavaFX thread. */
    public void pairRemote(List<String> relays, String uri, Consumer<String> onCode) throws RemoteException {
        List<String> requestedRelays = List.copyOf(relays);
        Objects.requireNonNull(onCode);
        RemoteServer remote;
        boolean newServer;
        synchronized(this) {
            if(!running || remotePairingCode != null) {
                throw new IllegalStateException("PWC is stopped or a remote pairing is already in progress.");
            }
            newServer = remoteServer == null;
            if(newServer) {
                remoteServer = RemoteServer.start(provider, providerId, requestedRelays);
                remoteRelays = requestedRelays;
            } else if(!remoteRelays.equals(requestedRelays)) {
                throw new IllegalStateException("Restart PWC to change the relay list.");
            }
            remote = remoteServer;
            remotePairingCode = onCode;
        }

        boolean paired = false;
        try {
            remote.pair(uri);
            paired = true;
        } finally {
            synchronized(this) {
                if(remoteServer == remote) {
                    remotePairingCode = null;
                    if(newServer && !paired) {
                        closeRemote();
                    }
                } else {
                    remote.close();
                }
            }
        }
    }

    synchronized void showRemotePairingCode(String code) {
        if(remotePairingCode != null) {
            remotePairingCode.accept(code);
        }
    }

    public synchronized List<String> getRemoteRelays() {
        return remoteRelays;
    }

    private void closeRemote() {
        // If pair() is entering JNI, its worker closes the detached server after the call returns.
        if(remoteServer != null && remotePairingCode == null) {
            remoteServer.close();
        }
        remoteServer = null;
        remoteRelays = List.of();
        remotePairingCode = null;
    }

    public synchronized List<PairedClient> pairedClients() {
        return provider == null ? List.of() : provider.pairedClients();
    }

    public synchronized List<Grant> grants() {
        return provider == null ? List.of() : provider.grants();
    }

    public synchronized void revokeGrant(String grantId) {
        if(provider != null) {
            provider.revokeGrant(grantId);
        }
    }

    public synchronized void unpairClient(String clientId) {
        if(provider != null) {
            provider.unpairClient(clientId);
        }
    }

    /** Read without the service lock, by threads that wait on the user. */
    boolean isRunning() {
        return running;
    }

    public synchronized Status getStatus() {
        return status;
    }

    public synchronized String getMessage() {
        return message;
    }

    public synchronized Path getEndpoint() {
        return server == null ? null : server.path();
    }

    public PwcWalletBackend getBackend() {
        return backend;
    }
}
