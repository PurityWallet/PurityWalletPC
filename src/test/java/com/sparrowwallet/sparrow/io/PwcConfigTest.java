package com.sparrowwallet.sparrow.io;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PwcConfigTest {
    @Test
    void pwcIsEnabledByDefault() {
        assertTrue(new Config().isPwcEnabled());
        assertTrue(Config.getGson().fromJson("{}", Config.class).isPwcEnabled());
    }

    @Test
    void disabledPwcSurvivesReload() {
        assertFalse(Config.getGson().fromJson("{\"pwcEnabled\":false}", Config.class).isPwcEnabled());
    }

    @Test
    void browserExtensionsAreOffByDefaultOnTheRegisteredPort() {
        for(Config config : new Config[] {new Config(), Config.getGson().fromJson("{}", Config.class)}) {
            assertFalse(config.isPwcBrowserEnabled());
            assertEquals(27180, config.getPwcBrowserPort());
            assertFalse(config.isPwcBrowserConfirmed());
        }
    }

    @Test
    void browserExtensionSettingsSurviveReload() {
        Config config = Config.getGson().fromJson("{\"pwcBrowserEnabled\":true,\"pwcBrowserPort\":27181,\"pwcBrowserConfirmed\":true}", Config.class);
        assertTrue(config.isPwcBrowserEnabled());
        assertEquals(27181, config.getPwcBrowserPort());
        assertTrue(config.isPwcBrowserConfirmed());
    }
}
