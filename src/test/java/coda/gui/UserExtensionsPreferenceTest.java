package coda.gui;

import static org.junit.jupiter.api.Assertions.*;
import coda.ext.json.JSONObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UserExtensionsPreferenceTest {
    @TempDir Path temp;
    private String previousFile;
    private String previousFolder;
    private boolean previousTesting;

    @BeforeEach void isolate() {
        previousFile = CoDaPackConf.configurationFile;
        previousFolder = CoDaPackConf.userExtensionsFolder;
        previousTesting = CoDaPackConf.testing;
        CoDaPackConf.configurationFile = temp.resolve(".codapack").toString();
        CoDaPackConf.userExtensionsFolder = "";
    }
    @AfterEach void restore() {
        CoDaPackConf.configurationFile = previousFile;
        CoDaPackConf.userExtensionsFolder = previousFolder;
        CoDaPackConf.testing = previousTesting;
    }

    @Test void newPreferenceRoundTripsAndOldConfigurationsDefaultToNoExtensions() throws Exception {
        String folder = temp.resolve("user's mètodes").toString();
        CoDaPackConf.saveUserExtensionsPreference(folder);
        CoDaPackConf.userExtensionsFolder = "";
        CoDaPackConf.loadConfiguration();
        assertEquals(folder, CoDaPackConf.userExtensionsFolder);
        Path file = Path.of(CoDaPackConf.configurationFile);
        JSONObject values = new JSONObject(Files.readString(file));
        values.remove("user-extensions-folder");
        Files.writeString(file, values.toString());
        CoDaPackConf.loadConfiguration();
        assertEquals("", CoDaPackConf.userExtensionsFolder);
    }

    @Test void settingFolderPreservesOtherPreferencesAndDisablingPersists() throws Exception {
        CoDaPackConf.saveConfiguration();
        Path file = Path.of(CoDaPackConf.configurationFile);
        JSONObject values = new JSONObject(Files.readString(file));
        values.put("future-key", "keep me");
        values.put("decimal-output", "0.000000");
        Files.writeString(file, values.toString());
        CoDaPackConf.saveUserExtensionsPreference(temp.resolve("methods").toString());
        CoDaPackConf.testing = true;
        CoDaPackConf.saveTestingPreference();
        values = new JSONObject(Files.readString(file));
        assertEquals("keep me", values.getString("future-key"));
        assertEquals("0.000000", values.getString("decimal-output"));
        assertEquals(CoDaPackConf.userExtensionsFolder, values.getString("user-extensions-folder"));
        CoDaPackConf.saveUserExtensionsPreference("");
        assertEquals("", new JSONObject(Files.readString(file)).getString("user-extensions-folder"));
    }

    @Test void failedWriteDoesNotActivateAnUnsavedFolder() {
        CoDaPackConf.userExtensionsFolder = "previous";
        CoDaPackConf.configurationFile = temp.toString();
        assertThrows(IOException.class, () -> CoDaPackConf.saveUserExtensionsPreference("new"));
        assertEquals("previous", CoDaPackConf.userExtensionsFolder);
    }
    @org.junit.jupiter.api.Test void updatePreferencePreservesExtensionFolderAndUnknownKeys() throws Exception {
        boolean previous = CoDaPackConf.checkUpdatesAtStartup;
        try {
            CoDaPackConf.saveUserExtensionsPreference("/tmp/user methods");
            Path file = Path.of(CoDaPackConf.configurationFile);
            var json = new coda.ext.json.JSONObject(java.nio.file.Files.readString(file));
            json.put("future-key", "keep"); java.nio.file.Files.writeString(file, json.toString());
            CoDaPackConf.saveUpdatePreference(false);
            var saved = new coda.ext.json.JSONObject(java.nio.file.Files.readString(file));
            org.junit.jupiter.api.Assertions.assertFalse(saved.getBoolean("check-updates-at-startup"));
            org.junit.jupiter.api.Assertions.assertEquals("/tmp/user methods", saved.getString("user-extensions-folder"));
            org.junit.jupiter.api.Assertions.assertEquals("keep", saved.getString("future-key"));
        } finally { CoDaPackConf.checkUpdatesAtStartup = previous; }
    }

}
