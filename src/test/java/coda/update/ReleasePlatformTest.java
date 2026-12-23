package coda.update;

import coda.gui.CoDaPackConf;
import java.io.IOException;
import java.nio.file.*;
import java.security.KeyPairGenerator;
import java.util.jar.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ReleasePlatformTest {
    @TempDir Path temp;

    private IOException prepareWindows(String nativeName) throws Exception {
        Path project=Files.createDirectories(temp.resolve("project"));
        Files.createDirectories(project.resolve("tools"));
        Files.writeString(project.resolve("tools/server-README.md"),"Test scaffold");
        Path key=temp.resolve("private.pk8");
        Files.write(key,KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPrivate().getEncoded());
        Files.createDirectories(project.resolve("target"));
        String version=CoDaPackConf.getVersion();
        try(var jar=new JarOutputStream(Files.newOutputStream(project.resolve("target/CoDaPack-"+version+"-jar-with-dependencies.jar")))) {
            jar.putNextEntry(new JarEntry("coda/gui/CoDaPackMain.class"));
            jar.write(new byte[]{(byte)0xca,(byte)0xfe,(byte)0xba,(byte)0xbe,0,0,0,69}); jar.closeEntry();
            jar.putNextEntry(new JarEntry(nativeName)); jar.write(0); jar.closeEntry();
            jar.putNextEntry(new JarEntry("META-INF/maven/EADC/CoDaPack/pom.properties"));
            jar.write("version=0.0.0\n".getBytes()); jar.closeEntry();
        }
        return assertThrows(IOException.class,()->ReleaseTool.prepare(project,temp.resolve("server"),key,version,"windows-x64"));
    }
    @Test void linuxJarCannotBeLabelledAsAWindowsUpdate() throws Exception {
        assertTrue(prepareWindows("libglass.so").getMessage().contains("target platform"));
        assertFalse(Files.exists(temp.resolve("server/updates/windows-x64/releases")));
    }
    @Test void targetPlatformRatherThanMaintainerHostSelectsNativeLibrary() throws Exception {
        // A Windows JAR passes the native check even when this test runs on Linux.
        assertTrue(prepareWindows("glass.dll").getMessage().contains("different version"));
    }
    @Test void unknownTargetsAreRejectedBeforeCreatingPublicFiles() {
        assertThrows(IllegalArgumentException.class,()->ReleaseTool.prepare(temp,temp.resolve("server"),temp.resolve("unused"),CoDaPackConf.getVersion(),"windows-unknown"));
        assertFalse(Files.exists(temp.resolve("server")));
    }
}
