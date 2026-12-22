package coda.update;

import coda.ext.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Per-user, per-installation state; the installed application is never overwritten. */
public final class UpdateStore {
    public final Path baseJar,home;
    public UpdateStore(Path baseJar) throws IOException {
        this.baseJar=baseJar.toRealPath();
        Path root;
        if(System.getProperty("codapack.update.home")!=null) root=Path.of(System.getProperty("codapack.update.home"));
        else if(System.getProperty("os.name").startsWith("Windows") && System.getenv("LOCALAPPDATA")!=null)
            root=Path.of(System.getenv("LOCALAPPDATA"),"CoDaPack","updates");
        else if(System.getProperty("os.name").startsWith("Mac")) root=Path.of(System.getProperty("user.home"),"Library","Application Support","CoDaPack","updates");
        else root=Path.of(System.getenv().getOrDefault("XDG_DATA_HOME",Path.of(System.getProperty("user.home"),".local","share").toString()),"codapack","updates");
        try {
            String id=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(this.baseJar.toString().getBytes(StandardCharsets.UTF_8))).substring(0,20);
            home=root.toAbsolutePath().normalize().resolve(id);
        } catch(GeneralSecurityException e) { throw new IOException(e); }
    }
    public void create() throws IOException {
        Files.createDirectories(home.resolve("releases")); Files.createDirectories(home.resolve("jobs"));
        try { Files.setPosixFilePermissions(home,java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")); }
        catch(UnsupportedOperationException ignored) { }
    }
    public Path activeFile() { return home.resolve("active.json"); }
    public JSONObject active() throws IOException {
        if(!Files.exists(activeFile())) return null;
        if(Files.size(activeFile())>65536) throw new IOException("Invalid active-version record size.");
        try {
            JSONObject record=new JSONObject(Files.readString(activeFile(),StandardCharsets.UTF_8));
            UpdateManifest.versionParts(record.getString("version"));record.getString("directory");return record;
        }
        catch(JSONException e) { throw new IOException("Invalid active-version record.",e); }
    }
    public void setActive(JSONObject record) throws IOException {
        if(record==null) Files.deleteIfExists(activeFile()); else write(activeFile(),record.toString().getBytes(StandardCharsets.UTF_8));
    }
    public Path releasePath(JSONObject record) throws IOException {
        try {
            Path dir=Path.of(record.getString("directory")).toAbsolutePath().normalize();
            if(!dir.startsWith(home.resolve("releases")) || !Files.isDirectory(dir) || Files.isSymbolicLink(dir)) throw new IOException("Invalid release directory.");
            return dir;
        } catch(JSONException|IllegalArgumentException e) { throw new IOException(e); }
    }
    public static void write(Path file,byte[] bytes) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp=Files.createTempFile(file.toAbsolutePath().getParent(),".codapack-",".tmp");
        try {
            Files.write(tmp,bytes);
            try(var ch=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)) { ch.force(true); }
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } catch(AtomicMoveNotSupportedException e) { throw new IOException("This filesystem cannot activate updates atomically.",e); }
        finally { Files.deleteIfExists(tmp); }
    }
    public static Path runningJar() throws IOException {
        String base=System.getProperty("codapack.base.jar"); if(base!=null) return Path.of(base);
        try {
            Path file=Path.of(UpdateStore.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if(!Files.isRegularFile(file) || !file.toString().endsWith(".jar")) throw new IOException("Automatic installation is available in packaged CoDaPack, not in a source checkout.");
            return file;
        } catch(java.net.URISyntaxException e) { throw new IOException(e); }
    }
}
