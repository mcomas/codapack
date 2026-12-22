package coda.update;

import coda.ext.json.*;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class UpdateTest {
    @TempDir Path temp;
    KeyPair keys; String previousHome;
    @BeforeEach void setup() throws Exception {
        keys=KeyPairGenerator.getInstance("Ed25519").generateKeyPair(); previousHome=System.getProperty("codapack.update.home");
        System.setProperty("codapack.update.home",temp.resolve("store").toString());
    }
    @AfterEach void cleanup() { if(previousHome==null)System.clearProperty("codapack.update.home");else System.setProperty("codapack.update.home",previousHome); }
    private UpdateStore store() throws Exception {
        Path base=temp.resolve("base.jar"); if(!Files.exists(base))Files.writeString(base,"original"); return new UpdateStore(base);
    }
    record Fixture(JSONObject json,Path zip) { }
    private Fixture fixture(String version) throws Exception {
        Path dir=Files.createTempDirectory(temp,"fixture"); Path app=dir.resolve("app.jar");
        try(var jar=new JarOutputStream(Files.newOutputStream(app))) { jar.putNextEntry(new JarEntry("coda/gui/CoDaPackMain.class")); jar.write(new byte[]{1,2,3}); jar.closeEntry(); }
        Map<String,byte[]> inputs=new TreeMap<>(); inputs.put("app.jar",Files.readAllBytes(app));
        inputs.put("codapack_structure.yaml","CoDaPack Menu: []\n".getBytes()); inputs.put("Rscripts/.cdp_helper_functions.R","helper <- TRUE\n".getBytes());
        Path zip=dir.resolve("application.zip"); JSONObject files=new JSONObject();
        try(var out=new ZipOutputStream(Files.newOutputStream(zip))) {
            for(var e:inputs.entrySet()) {
                out.putNextEntry(new ZipEntry(e.getKey())); out.write(e.getValue()); out.closeEntry();
                Path file=dir.resolve("hash"); Files.write(file,e.getValue());
                JSONObject meta=new JSONObject();meta.put("size",e.getValue().length);meta.put("sha256",UpdateManifest.sha256(file));files.put(e.getKey(),meta);
            }
        }
        JSONObject j=new JSONObject();j.put("schema",1);j.put("platform",UpdateManifest.currentPlatform());j.put("version",version);j.put("minJava",25);j.put("minR","4.3.1");
        j.put("notes","Test release");j.put("expires",Instant.now().plusSeconds(3600).toString()); j.put("packages",new JSONObject());j.put("files",files);
        j.put("archive","releases/"+version+"/application.zip");j.put("archiveSize",Files.size(zip));j.put("archiveSha256",UpdateManifest.sha256(zip));return new Fixture(j,zip);
    }
    private UpdateClient.Release signed(JSONObject j) throws Exception {
        byte[] json=j.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);var s=Signature.getInstance("Ed25519");s.initSign(keys.getPrivate());s.update(json);byte[] sig=s.sign();
        return new UpdateClient.Release(UpdateManifest.verify(json,sig,keys.getPublic(),true),json,sig);
    }
    @Test void authenticManifestAndNumericVersions() throws Exception {
        var f=fixture("2.04.2");var r=signed(f.json);assertEquals("2.04.2",r.manifest().version());
        assertTrue(UpdateManifest.compare("2.04.10","2.04.9")>0);assertEquals(0,UpdateManifest.compare("2.04.1","2.4.1"));
        assertThrows(IOException.class,()->UpdateManifest.compare("2.4.1 (2027)","2.04.1"));
    }
    @Test void modifiedMetadataAndWrongKeyAreRejected() throws Exception {
        var r=signed(fixture("2.04.2").json); byte[] changed=r.json().clone();changed[0]=' ';
        assertThrows(IOException.class,()->UpdateManifest.verify(changed,r.signature(),keys.getPublic(),true));
        var other=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        assertThrows(IOException.class,()->UpdateManifest.verify(r.json(),r.signature(),other.getPublic(),true));
    }
    @Test void expiredManifestsCannotInstallButInstalledReleasesRemainUsable() throws Exception {
        var f=fixture("2.04.2");var r=signed(f.json); f.json.put("expires",Instant.now().minusSeconds(1).toString());
        byte[] data=f.json.toString().getBytes();var s=Signature.getInstance("Ed25519");s.initSign(keys.getPrivate());s.update(data);byte[] signature=s.sign();
        assertThrows(IOException.class,()->UpdateManifest.verify(data,signature,keys.getPublic(),true));
        assertNotNull(UpdateManifest.verify(data,signature,keys.getPublic(),false));
    }
    @Test void managedPathsExcludeConfigurationUserFilesAndTraversal() {
        for(String name:List.of("../x","/tmp/x","Rscripts/../x.R","Help/x/../../x.yaml",".codapack","user/menu.yaml","Rscripts\\x.R","Help//x.yaml"))
            assertThrows(IOException.class,()->UpdateManifest.checkName(name),name);
    }
    @Test void atomicActivationConfirmationAndRollbackLeaveOriginalFilesAlone() throws Exception {
        var store=store();var installer=new UpdateInstaller(store,keys.getPublic());
        Path config=temp.resolve(".codapack"), user=temp.resolve("my-method.R");Files.writeString(config,"settings");Files.writeString(user,"personal");
        var f=fixture("2.04.2");Path first=installer.prepare(signed(f.json),f.zip);JSONObject record=installer.activate(first,"2.04.1");
        assertTrue(store.active().getBoolean("pending"));installer.confirm(record);assertFalse(store.active().getBoolean("pending"));
        var second=fixture("2.04.3");Path next=installer.prepare(signed(second.json),second.zip);JSONObject updated=installer.activate(next,"2.04.2");
        assertEquals("2.04.3",store.active().getString("version"));installer.rollback(updated);
        assertEquals("2.04.2",store.active().getString("version")); assertEquals(first,store.releasePath(store.active()));
        assertEquals("original",Files.readString(store.baseJar));assertEquals("settings",Files.readString(config));assertEquals("personal",Files.readString(user));
    }
    @Test void firstUpdateCanReturnToTheInstalledBase() throws Exception {
        var store=store();var i=new UpdateInstaller(store,keys.getPublic());var f=fixture("2.04.2");
        JSONObject r=i.activate(i.prepare(signed(f.json),f.zip),"2.04.1");i.rollback(r);assertNull(store.active());
    }
    @Test void olderOrRepeatedReleasesCannotReplaceTheActiveVersion() throws Exception {
        var store=store();var i=new UpdateInstaller(store,keys.getPublic());var f=fixture("2.04.2");Path dir=i.prepare(signed(f.json),f.zip);
        assertThrows(IOException.class,()->i.activate(dir,"2.04.2"));i.activate(dir,"2.04.1");assertThrows(IOException.class,()->i.activate(dir,"2.04.1"));
    }
    @Test void brokenDownloadsNeverActivateOrLeaveExtractedFragments() throws Exception {
        var store=store();var i=new UpdateInstaller(store,keys.getPublic());var f=fixture("2.04.2");var r=signed(f.json);Files.write(f.zip,new byte[]{0});
        assertThrows(IOException.class,()->i.prepare(r,f.zip));assertNull(store.active());
    }
    @Test void archivePathsAndMissingFilesAreValidatedBeforeActivation() throws Exception {
        for(String entry:List.of("../escape","app.jar")) {
            var f=fixture("2.04.2");try(var out=new ZipOutputStream(Files.newOutputStream(f.zip))) {out.putNextEntry(new ZipEntry(entry));out.write(1);out.closeEntry();}
            f.json.put("archiveSize",Files.size(f.zip));f.json.put("archiveSha256",UpdateManifest.sha256(f.zip));
            var store=store();var installer=new UpdateInstaller(store,keys.getPublic());var r=signed(f.json);
            assertThrows(IOException.class,()->installer.prepare(r,f.zip));assertNull(store.active());
            try(var paths=Files.list(store.home.resolve("releases"))) {assertEquals(0,paths.count());}
        }
        assertFalse(Files.exists(temp.resolve("escape")));
    }
    @Test void cachedFilesAreVerifiedAgainBeforeBoot() throws Exception {
        var store=store();var i=new UpdateInstaller(store,keys.getPublic());var f=fixture("2.04.2");Path dir=i.prepare(signed(f.json),f.zip);
        Files.writeString(dir.resolve("codapack_structure.yaml"),"damaged");assertThrows(IOException.class,()->i.verifyDirectory(dir,false));
    }
    @Test void loopbackServerExercisesSignedFetchAndVerifiedDownload() throws Exception {
        var f=fixture("2.04.2");var release=signed(f.json);HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        Map<String,byte[]> content=Map.of("/updates/latest.json",release.json(),"/updates/latest.json.sig",release.signature(),"/updates/"+release.manifest().archive(),Files.readAllBytes(f.zip));
        var status=new java.util.concurrent.atomic.AtomicInteger(200);
        var html=new java.util.concurrent.atomic.AtomicBoolean(false);
        server.createContext("/",request->{byte[] body=html.get()?"<html>Forbidden</html>".getBytes():content.get(request.getRequestURI().getPath());request.sendResponseHeaders(body==null?404:status.get(),body==null?-1:body.length);if(body!=null)request.getResponseBody().write(body);request.close();});server.start();
        try {
            var client=new UpdateClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/updates/"),keys.getPublic());
            for(int responseCode:new int[]{200,203}) {
                status.set(responseCode);var r=client.check();Path downloaded=client.download(r,temp.resolve("download"+responseCode),n->{});assertEquals(Files.size(f.zip),Files.size(downloaded));
            }
            html.set(true);var error=assertThrows(IOException.class,client::check);assertTrue(error.getMessage().contains("web page"));
        } finally {server.stop(0);}
    }
    @Test void nonHttpsRemoteServersAreRejected() {
        assertThrows(IOException.class,()->new UpdateClient(URI.create("http://example.org/updates/"),keys.getPublic()));
    }
    @Test void incompatiblePlatformCannotBecomeActive() throws Exception {
        var f=fixture("2.04.2");f.json.put("platform",UpdateManifest.currentPlatform().equals("windows-x64")?"linux-x64":"windows-x64");
        var store=store();var installer=new UpdateInstaller(store,keys.getPublic());var r=signed(f.json);
        assertThrows(IOException.class,()->installer.prepare(r,f.zip));assertNull(store.active());
    }
    @Test void damagedActiveRecordsAreReportedAsRecoverableIoErrors() throws Exception {
        var store=store();store.create();Files.writeString(store.activeFile(),"{\"wrong\":true}");
        assertThrows(IOException.class,store::active);
    }

    @Test void publicReleaseMetadataHasWebReadablePermissionsAndStaysAtomic() throws Exception {
        Path file=temp.resolve("public/latest.json");ReleaseTool.writePublic(file,"first".getBytes());
        ReleaseTool.writePublic(file,"second".getBytes());assertEquals("second",Files.readString(file));
        if(Files.getFileStore(file).supportsFileAttributeView("posix")) {
            assertEquals(java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"),Files.getPosixFilePermissions(file));
            assertEquals(java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"),Files.getPosixFilePermissions(file.getParent()));
        }
        try(var files=Files.list(file.getParent())){assertEquals(1,files.count());}
    }

}
