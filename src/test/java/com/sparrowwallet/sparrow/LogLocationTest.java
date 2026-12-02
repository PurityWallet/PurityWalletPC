package com.sparrowwallet.sparrow;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

public class LogLocationTest {
    @Test
    public void logLevelWithHomeWritesToConfiguredHome(@TempDir Path temp) throws Exception {
        Path home = temp.resolve("home");
        Path userHome = temp.resolve("user");
        //Logback initializes once per JVM, so the launch runs in its own. Testnet is unsupported, so it exits once the home and level are applied.
        ProcessBuilder builder = new ProcessBuilder(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java",
                "-Duser.home=" + userHome, "-cp", System.getProperty("java.class.path"), SparrowWallet.class.getName(),
                "-l", "INFO", "-d", home.toString(), "-n", "testnet");
        builder.environment().put("XDG_STATE_HOME", temp.resolve("xdg-state").toString());
        builder.redirectErrorStream(true);
        builder.redirectOutput(temp.resolve("output.txt").toFile());
        Process process = builder.start();
        Assertions.assertTrue(process.waitFor(60, TimeUnit.SECONDS));
        Assertions.assertEquals(1, process.exitValue(), Files.readString(temp.resolve("output.txt")));

        Path log = home.resolve("puritywallet.log");
        Assertions.assertTrue(Files.exists(log), "no log in the configured home");
        Assertions.assertTrue(Files.readString(log, StandardCharsets.UTF_8).contains("Using configured PurityWallet home folder of " + home));
        Assertions.assertFalse(Files.exists(userHome.resolve(".puritywallet").resolve("puritywallet.log")), "log written to the default home");
    }
}
