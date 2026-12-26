package coda.update;

import coda.ext.json.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.time.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;
import javax.tools.ToolProvider;

/** Optional real-process restart/rollback checks, using tiny controlled application fixtures. */
public final class UpdateProcessSmoke {
    private static Path work,base,good,bad; private static PrivateKey key; private static PublicKey publicKey;
    private static void require(boolean value,String message) {if(!value)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        base=Path.of(args[0]);work=Path.of(args[1]);Files.createDirectories(work);
        System.setProperty("codapack.update.home",work.resolve("store").toString());
        var keys=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();key=keys.getPrivate();publicKey=keys.getPublic();
        byte[] updater;
        try(var jar=new JarFile(base.toFile());var in=jar.getInputStream(jar.getJarEntry("updater/CoDaPack-"+coda.gui.CoDaPackConf.getVersion()+"-updater.jar"))) {updater=in.readAllBytes();}
        byte[] testUpdater=replaceKey(updater,null);
        base=work.resolve("test-bootstrap.jar");Files.write(base,replaceKey(Files.readAllBytes(Path.of(args[0])),testUpdater));
        good=stub(false);bad=stub(true);UpdateStore store=new UpdateStore(base);var installer=new UpdateInstaller(store,publicKey);
        Path marker=work.resolve("started.txt"),recovery=work.resolve("recovery.cdp");Files.writeString(recovery,"{\"dataframes\":[{\"name\":\"Aigua àcida\",\"variables\":[]}]}\n");
        var first=fixture("2.04.3",good);Path dir=installer.prepare(first,lastArchive);
        installer.activate(dir,"2.04.2");
        Process initial=launch(marker,recovery);require(initial.waitFor()==0,"Initial updated process failed");require(Files.readString(marker).startsWith("2.04.3|"),"Updated app did not launch");
        require(!store.active().getBoolean("pending"),"Healthy startup was not confirmed");
        var failed=fixture("2.04.4",bad);Path broken=installer.prepare(failed,lastArchive);installer.activate(broken,"2.04.3");Files.delete(marker);
        Process rollback=launch(marker,recovery);require(rollback.waitFor()==0,"Rollback process failed");
        require(store.active().getString("version").equals("2.04.3"),"Failed startup did not restore previous version");
        require(Files.readString(marker).contains("Aigua àcida"),"Recovery workspace did not reach restored process");
        System.out.println("PASS: separate application process, health acknowledgement, failed startup rollback and UTF-8 recovery workspace.");
        var next=fixture("2.04.5",good);Path zip=lastArchive;Path job=Files.createTempDirectory(store.home.resolve("jobs"),"process-");
        Path json=job.resolve("manifest.json"),sig=job.resolve("manifest.sig");Files.write(json,next.json());Files.write(sig,next.signature());
        Path updaterJar=job.resolve("updater.jar");Files.write(updaterJar,testUpdater);
        var parent=new ProcessBuilder(java(),"-cp",good.toString(),"coda.gui.CoDaPackMain","wait").start();
        JSONObject request=new JSONObject();request.put("baseJar",base.toString());request.put("updateHome",work.resolve("store").toString());
        request.put("parentPid",parent.pid());request.put("parentStarted",parent.info().startInstant().orElseThrow().toEpochMilli());
        request.put("manifest",json.toString());request.put("signature",sig.toString());request.put("archive",zip.toString());request.put("runningVersion","2.04.3");
        request.put("workingDirectory",work.toString());request.put("workspace",recovery.toString());request.put("originalWorkspace","");
        Files.writeString(job.resolve("job.json"),request.toString());Files.delete(marker);
        // Forward the marker path via a test-only property consumed by the controlled fixture.
        Process updaterProcess=new ProcessBuilder(java(),"-Dsmoke.marker="+marker,"-jar",updaterJar.toString(),job.resolve("job.json").toString()).inheritIO().start();
        require(updaterProcess.waitFor()==0,"Standalone updater failed");
        long deadline=System.nanoTime()+Duration.ofSeconds(15).toNanos();
        while((!Files.exists(marker)||store.active().optBoolean("pending",true))&&System.nanoTime()<deadline)Thread.sleep(100);
        require(Files.readString(marker).startsWith("2.04.5|"),"External updater did not restart the new release");
        require(!store.active().getBoolean("pending"),"External update was not confirmed");
        require(Files.readString(marker).contains("Aigua àcida"),"External update lost its recovery workspace");
        System.out.println("PASS: embedded standalone updater waits for its parent, activates the release and restarts through the stable launcher.");
    }
    private static byte[] replaceKey(byte[] source,byte[] updater) throws Exception {
        var bytes=new ByteArrayOutputStream();
        try(var in=new ZipInputStream(new ByteArrayInputStream(source));var out=new ZipOutputStream(bytes)) {
            ZipEntry entry;while((entry=in.getNextEntry())!=null) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                if(entry.getName().equals("updates/public-key.der")) out.write(publicKey.getEncoded());
                else if(updater!=null && entry.getName().equals("updater/CoDaPack-"+coda.gui.CoDaPackConf.getVersion()+"-updater.jar")) out.write(updater);
                else in.transferTo(out);
                out.closeEntry();in.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    private static Path lastArchive;
    private static String java(){return Path.of(System.getProperty("java.home"),"bin","java").toString();}
    private static Process launch(Path marker,Path recovery)throws Exception {
        return new ProcessBuilder(java(),"-Dcodapack.update.home="+work.resolve("store"),"-Dcodapack.update.ready.timeout.seconds=2","-cp",base.toString(),"coda.update.Launcher",marker.toString(),recovery.toString()).inheritIO().start();
    }
    private static Path stub(boolean fail)throws Exception {
        Path dir=Files.createTempDirectory(work,fail?"bad-":"good-");Path source=dir.resolve("coda/gui/CoDaPackMain.java");Files.createDirectories(source.getParent());
        String body="package coda.gui; import java.nio.file.*; public class CoDaPackMain { public static void main(String[] a)throws Exception {"
            +"if(a.length>0&&a[0].equals(\"wait\")){Thread.sleep(1200);return;}"
            +(fail?"System.exit(7);":"")
            +"String v=System.getProperty(\"codapack.update.expected\");"
            +"Path marker=Path.of(System.getProperty(\"smoke.marker\",a[0]));String text=Files.readString(Path.of(a[a.length-1]));"
            +"Files.writeString(marker,v+\"|\"+text);Files.writeString(Path.of(System.getProperty(\"codapack.update.ready\")),v);}}";
        Files.writeString(source,body);require(ToolProvider.getSystemJavaCompiler().run(null,null,null,"-d",dir.toString(),source.toString())==0,"Unable to compile test application");
        Path jar=dir.resolve("app.jar");try(var out=new JarOutputStream(Files.newOutputStream(jar))){out.putNextEntry(new JarEntry("coda/gui/CoDaPackMain.class"));Files.copy(dir.resolve("coda/gui/CoDaPackMain.class"),out);out.closeEntry();}return jar;
    }
    private static UpdateClient.Release fixture(String version,Path app)throws Exception {
        Path dir=Files.createTempDirectory(work,"release-");Path zip=dir.resolve("application.zip");JSONObject files=new JSONObject();
        Map<String,byte[]> inputs=Map.of("app.jar",Files.readAllBytes(app),"codapack_structure.yaml","CoDaPack Menu: []".getBytes(),"Rscripts/.cdp_helper_functions.R","helper <- TRUE".getBytes());
        try(var out=new ZipOutputStream(Files.newOutputStream(zip))){for(var e:inputs.entrySet()){
            out.putNextEntry(new ZipEntry(e.getKey()));out.write(e.getValue());out.closeEntry();Path hash=dir.resolve("hash");Files.write(hash,e.getValue());JSONObject meta=new JSONObject();meta.put("size",e.getValue().length);meta.put("sha256",UpdateManifest.sha256(hash));files.put(e.getKey(),meta);
        }}
        JSONObject j=new JSONObject();j.put("schema",1);j.put("platform",UpdateManifest.currentPlatform());j.put("version",version);j.put("notes","Process test");j.put("minJava",25);j.put("minR","4.3.1");j.put("packages",new JSONObject());j.put("expires",Instant.now().plusSeconds(3600).toString());j.put("archive","releases/"+version+"/application.zip");j.put("archiveSize",Files.size(zip));j.put("archiveSha256",UpdateManifest.sha256(zip));j.put("files",files);
        byte[] bytes=j.toString().getBytes();Signature s=Signature.getInstance("Ed25519");s.initSign(key);s.update(bytes);byte[] sig=s.sign();lastArchive=zip;
        return new UpdateClient.Release(UpdateManifest.verify(bytes,sig,publicKey,true),bytes,sig);
    }
}
