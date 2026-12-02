package com.sparrowwallet.sparrow.net;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.common.net.HostAndPort;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class PrivateDiagnosticsTest {
    @Test
    void protocolAndAuthenticationDiagnosticsOmitPayloadsEvenAtTrace() throws Exception {
        List<Logger> loggers = List.of((Logger)LoggerFactory.getLogger(TcpTransport.class), (Logger)LoggerFactory.getLogger("electrum.wire"),
                (Logger)LoggerFactory.getLogger(Auth47.class), (Logger)LoggerFactory.getLogger(LnurlAuth.class));
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        Map<Logger, Level> levels = new HashMap<>();
        for(Logger logger : loggers) {
            levels.put(logger, logger.getLevel());
            logger.setLevel(Level.TRACE);
            logger.addAppender(appender);
        }
        try {
            String marker = "private-fixture-marker";
            var sink = new ByteArrayOutputStream();
            var transport = new TcpTransport(HostAndPort.fromParts("localhost", 50001));
            transport.socket = new Socket() {
                public OutputStream getOutputStream() { return sink; }
            };
            transport.writeRequest("[{\"id\":1,\"method\":\"blockchain.silentpayments.subscribe\",\"params\":[\"" + marker + "\"]}]");
            assertTrue(sink.toString().contains(marker));

            var http = new HttpClientService(null) {
                public String postString(String url, Map<String, String> headers, String type, String body) {
                    assertTrue(body.contains(marker));
                    return marker;
                }
                public <T> T requestJson(String url, Class<T> type, Map<String, String> headers) {
                    assertTrue(url.contains(marker));
                    return type.cast(Map.of("status", "OK", "extra", marker));
                }
            };
            var callback = URI.create("https://example.test/" + marker + "?sig=" + marker).toURL();
            new Auth47(URI.create("auth47://nonce?c=https://example.test/" + marker)).send(marker, http);
            LnurlAuth.send(callback, http);
            assertTrue(appender.list.stream().anyMatch(event -> event.getLoggerName().equals("electrum.wire")
                    && event.getFormattedMessage().contains("blockchain.silentpayments.subscribe (id 1)")));
            assertFalse(appender.list.stream().anyMatch(event -> event.getFormattedMessage().contains(marker)));
            for(String category : List.of("JettyHttpClient", "JacksonHttpClient")) {
                assertFalse(LoggerFactory.getLogger("com.sparrowwallet.tern.http.client." + category).isErrorEnabled());
            }
        } finally {
            for(Logger logger : loggers) {
                logger.detachAppender(appender);
                logger.setLevel(levels.get(logger));
            }
            appender.stop();
        }
    }
}
