package coda.update;

import coda.ext.json.*;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.security.PublicKey;
import java.util.*;
import java.util.zip.*;

/** Complete immutable releases plus one atomically replaced active-version record. */
public final class UpdateInstaller {
    private final UpdateStore store;
    private final PublicKey key;
    public UpdateInstaller(UpdateStore store,PublicKey key) { this.store=store; this.key=key; }
    public UpdateManifest verifyDirectory(Path dir,boolean fresh) throws IOException {
        Path json=dir.resolve("manifest.json"),sig=dir.resolve("manifest.sig");
        if(Files.size(json)>2*1024*1024 || Files.size(sig)>128) throw new IOException("Invalid cached manifest size.");
        UpdateManifest m=UpdateManifest.verify(Files.readAllBytes(json),Files.readAllBytes(sig),key,fresh);
        if(!m.platform().equals(UpdateManifest.currentPlatform())) throw new IOException("The release is for a different platform.");
        for(var e:m.files().entrySet()) {
            Path file=dir.resolve(e.getKey());
            for(Path p=file;p!=null && !p.equals(dir);p=p.getParent())
                if(Files.isSymbolicLink(p)) throw new IOException("Symbolic links are not allowed in an update.");
            if(!Files.isRegularFile(file) || Files.size(file)!=e.getValue().size() || !UpdateManifest.sha256(file).equals(e.getValue().sha256()))
                throw new IOException("A release file failed verification: "+e.getKey());
        }
        try(var jar=new java.util.jar.JarFile(dir.resolve("app.jar").toFile())) {
            if(jar.getEntry("coda/gui/CoDaPackMain.class")==null) throw new IOException("The update is not a CoDaPack application.");
        }
        return m;
    }
    public Path prepare(UpdateClient.Release release,Path archive) throws IOException {
        store.create(); UpdateManifest m=UpdateManifest.verify(release.json(),release.signature(),key,true);
        if(Files.size(archive)!=m.archiveSize() || !UpdateManifest.sha256(archive).equals(m.archiveHash())) throw new IOException("Update archive verification failed.");
        Path stage=Files.createTempDirectory(store.home.resolve("releases"),".staging-"); boolean complete=false;
        try {
            Set<String> seen=new HashSet<>();
            try(var zip=new ZipInputStream(Files.newInputStream(archive))) {
                ZipEntry entry; byte[] buffer=new byte[65536];
                while((entry=zip.getNextEntry())!=null) {
                    String name=entry.getName(); UpdateManifest.checkName(name);
                    if(entry.isDirectory() || !m.files().containsKey(name) || !seen.add(name)) throw new IOException("Unexpected or duplicate archive entry: "+name);
                    Path file=stage.resolve(name); Files.createDirectories(file.getParent()); long count=0;
                    try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                        int n; while((n=zip.read(buffer))!=-1) {
                            count+=n; if(count>m.files().get(name).size()) throw new IOException("Expanded file exceeds its signed size: "+name);
                            out.write(buffer,0,n);
                        }
                    }
                    zip.closeEntry();
                }
            }
            if(!seen.equals(m.files().keySet())) throw new IOException("The update archive is incomplete.");
            Files.write(stage.resolve("manifest.json"),release.json()); Files.write(stage.resolve("manifest.sig"),release.signature());
            verifyDirectory(stage,true);
            Path destination=store.home.resolve("releases").resolve(m.version()+"-"+UUID.randomUUID());
            Files.move(stage,destination,StandardCopyOption.ATOMIC_MOVE); complete=true; return destination;
        } finally { if(!complete) deleteTree(stage); }
    }
    public JSONObject activate(Path release,String runningVersion) throws IOException {
        UpdateManifest m=verifyDirectory(release,true);
        if(UpdateManifest.compare(m.version(),runningVersion)<=0) throw new IOException("This release is not newer than the running application.");
        return locked(()-> {
            JSONObject previous=store.active();
            try {
                if(previous!=null && previous.optBoolean("pending",false)) throw new IOException("Another release is still completing its startup verification.");
                if(previous!=null && UpdateManifest.compare(m.version(),previous.getString("version"))<=0)
                    throw new IOException("This version is already active. Restart CoDaPack to use it.");
                if(previous!=null) { previous=new JSONObject(previous.toString()); previous.remove("previous"); previous.put("pending",false); }
                JSONObject record=new JSONObject(); record.put("version",m.version()); record.put("directory",release.toString());
                record.put("previous",previous==null?JSONObject.NULL:previous); record.put("pending",true);
                store.setActive(record); return record;
            } catch(JSONException e) { throw new IOException(e); }
        });
    }
    public void confirm(JSONObject record) throws IOException {
        locked(()-> {
            try {
                JSONObject active=store.active();
                if(active!=null && active.getString("directory").equals(record.getString("directory"))) {
                    active.put("pending",false); store.setActive(active);
                }
                return null;
            } catch(JSONException e) { throw new IOException(e); }
        });
    }
    public void rollback(JSONObject record) throws IOException {
        locked(()-> {
            try {
                JSONObject active=store.active();
                if(active!=null && active.getString("directory").equals(record.getString("directory"))) {
                    Object previous=record.opt("previous"); store.setActive(previous instanceof JSONObject p?p:null);
                }
                return null;
            } catch(JSONException e) { throw new IOException(e); }
        });
    }
    private interface IOCall<T> { T run() throws IOException; }
    private <T> T locked(IOCall<T> call) throws IOException {
        store.create();
        try(var channel=FileChannel.open(store.home.resolve("update.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE)) {
            try(FileLock lock=channel.tryLock()) {
                if(lock==null) throw new IOException("Another update is in progress."); return call.run();
            } catch(OverlappingFileLockException e) { throw new IOException("Another update is in progress.",e); }
        }
    }
    private static void deleteTree(Path path) throws IOException {
        if(Files.exists(path)) try(var files=Files.walk(path)) {
            for(Path p:files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
