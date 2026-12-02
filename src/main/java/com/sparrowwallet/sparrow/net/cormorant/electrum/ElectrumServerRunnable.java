package com.sparrowwallet.sparrow.net.cormorant.electrum;

import com.google.common.net.HostAndPort;
import com.sparrowwallet.sparrow.net.ElectrumServer;
import com.sparrowwallet.sparrow.net.TcpTransport;
import com.sparrowwallet.sparrow.net.cormorant.bitcoind.BitcoindClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ElectrumServerRunnable implements Runnable {
    private static final Logger log = LoggerFactory.getLogger(ElectrumServerRunnable.class);

    private final BitcoindClient bitcoindClient;

    private final byte[] sessionKey = new byte[32];
    private final Set<Socket> clients = new HashSet<>();

    protected ServerSocket serverSocket = null;
    protected boolean stopped = false;
    protected Thread runningThread = null;
    protected ExecutorService threadPool = Executors.newFixedThreadPool(10, r -> {
        Thread t = Executors.defaultThreadFactory().newThread(r);
        t.setDaemon(true);
        return t;
    });

    public ElectrumServerRunnable(BitcoindClient bitcoindClient) {
        this.bitcoindClient = bitcoindClient;
        new SecureRandom().nextBytes(sessionKey);
        openServerSocket();
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    public TcpTransport createTransport() {
        return new TcpTransport(HostAndPort.fromParts(ElectrumServer.CORE_ELECTRUM_HOST, getPort())) {
            @Override
            protected void createSocket() throws IOException {
                socket = connectLocalClient();
            }
        };
    }

    private synchronized Socket connectLocalClient() throws IOException {
        if(stopped) {
            throw new IOException("Cormorant has stopped");
        }
        Socket socket = new Socket(Proxy.NO_PROXY);
        try {
            socket.connect(new InetSocketAddress(serverSocket.getInetAddress(), getPort()), 3000);
            socket.getOutputStream().write(sessionKey);
            return socket;
        } catch(IOException e) {
            socket.close();
            throw e;
        }
    }

    public void run() {
        synchronized(this) {
            this.runningThread = Thread.currentThread();
        }
        while(!isStopped()) {
            Socket clientSocket;
            try {
                clientSocket = this.serverSocket.accept();
            } catch(IOException e) {
                if(isStopped()) {
                    break;
                }
                throw new RuntimeException("Error accepting client connection", e);
            }
            synchronized(this) {
                if(!stopped) {
                    clients.add(clientSocket);
                    threadPool.execute(() -> serve(clientSocket));
                    continue;
                }
            }
            closeClient(clientSocket);
        }

        this.threadPool.shutdown();
    }

    private void serve(Socket client) {
        try {
            client.setSoTimeout(3000);
            if(MessageDigest.isEqual(sessionKey, client.getInputStream().readNBytes(sessionKey.length))) {
                client.setSoTimeout(0);
                new RequestHandler(client, bitcoindClient, getPort()).run();
            }
        } catch(IOException e) {
            log.debug("Cormorant client disconnected before authentication");
        } finally {
            closeClient(client);
            synchronized(this) {
                clients.remove(client);
            }
        }
    }

    private void closeClient(Socket client) {
        try {
            client.close();
        } catch(IOException e) {
            log.debug("Error closing Cormorant client", e);
        }
    }

    private synchronized boolean isStopped() {
        return stopped;
    }

    public synchronized void stop() {
        stopped = true;
        try {
            serverSocket.close();
            clients.forEach(this::closeClient);
        } catch(IOException e) {
            throw new RuntimeException("Error closing server", e);
        }
    }

    private void openServerSocket() {
        try {
            serverSocket = new ServerSocket(0, 50, InetAddress.getByName(ElectrumServer.CORE_ELECTRUM_HOST));
        } catch(IOException e) {
            throw new RuntimeException("Cannot open electrum server port", e);
        }
    }
}
