package coda.update;

import coda.ext.json.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.time.*;
import java.util.*;
import java.util.jar.JarFile;
import java.util.zip.*;

/** Maintainer command. Private keys must stay outside the project and web tree. */
public final class ReleaseTool {
    public static void main(String[] args) throws Exception {
        if(args.length==3 && args[0].equals("keygen")) {
            var pair=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            Path privateFile=Path.of(args[1]),publicFile=Path.of(args[2]);
            Files.createDirectories(privateFile.toAbsolutePath().getParent());
            Files.write(privateFile,pair.getPrivate().getEncoded(),StandardOpenOption.CREATE_NEW);
            try { Files.setPosixFilePermissions(privateFile,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")); }
            catch(UnsupportedOperationException ignored) { }
            Files.write(publicFile,pair.getPublic().getEncoded(),StandardOpenOption.CREATE_NEW); return;
        }
        if(args.length==3 && args[0].equals("refresh")) { refresh(Path.of(args[1]),Path.of(args[2])); return; }
        if(args.length==6 && args[0].equals("prepare-platform")) {
            prepare(Path.of(args[1]),Path.of(args[2]),Path.of(args[3]),args[4],args[5]); return;
        }
        if(args.length!=5 || !args[0].equals("prepare")) throw new IllegalArgumentException("Usage: prepare PROJECT SERVER PRIVATE_KEY VERSION | prepare-platform PROJECT SERVER PRIVATE_KEY VERSION PLATFORM | refresh SERVER PRIVATE_KEY | keygen PRIVATE_KEY PUBLIC_KEY");
        prepare(Path.of(args[1]),Path.of(args[2]),Path.of(args[3]),args[4]);
    }
    public static void prepare(Path project,Path server,Path privateFile,String version) throws Exception {
        prepare(project,server,privateFile,version,UpdateManifest.currentPlatform());
    }
    public static void prepare(Path project,Path server,Path privateFile,String version,String platform) throws Exception {
        if(!List.of("linux-x64","linux-aarch64","windows-x64","macos-x64","macos-aarch64").contains(platform))
            throw new IllegalArgumentException("Unsupported target platform: "+platform);
        UpdateManifest.versionParts(version);
        if(!coda.gui.CoDaPackConf.getVersion().equals(version)) throw new IOException("pom.xml and CoDaPackConf have different versions.");
        publicDirectory(server);
        publicDirectory(server.resolve("updates"));
        if(!Files.exists(server.resolve("README_DEPLOY.md"))) writePublic(server.resolve("README_DEPLOY.md"),Files.readAllBytes(project.resolve("tools/server-README.md")));
        for(String target:List.of("linux-x64","linux-aarch64","windows-x64","macos-x64","macos-aarch64")) {
            Path dir=server.resolve("updates").resolve(target);publicDirectory(dir);
            if(!Files.exists(dir.resolve("README.txt"))) writePublic(dir.resolve("README.txt"),"Prepare this platform's release on the matching OS/architecture with tools/prepare-imae-server. No signed manifest is supplied until a compatible build exists.\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        if(privateFile.toRealPath().startsWith(server.toRealPath()) || privateFile.toRealPath().startsWith(project.toRealPath()))
            throw new IOException("Keep the private signing key outside both the source project and the published server tree.");
        PrivateKey key=KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(privateFile)));
        Path jar=project.resolve("target/CoDaPack-"+version+"-jar-with-dependencies.jar");
        int minimumJava;
        try(var archive=new JarFile(jar.toFile())) {
            try(var in=archive.getInputStream(archive.getJarEntry("coda/gui/CoDaPackMain.class"))) {
                byte[] header=in.readNBytes(8); minimumJava=((header[6]&255)<<8 | (header[7]&255))-44;
            }
            String nativeLibrary=platform.startsWith("windows-")?"glass.dll":platform.startsWith("macos-")?"libglass.dylib":"libglass.so";
            if(archive.getJarEntry(nativeLibrary)==null) throw new IOException("Build the application on the target platform before preparing its update.");
            var p=new Properties(); try(var in=archive.getInputStream(archive.getJarEntry("META-INF/maven/EADC/CoDaPack/pom.properties"))) { p.load(in); }
            if(!version.equals(p.getProperty("version"))) throw new IOException("The built jar has a different version.");
            try(var in=archive.getInputStream(archive.getJarEntry("updates/public-key.der"))) {
                if(!Arrays.equals(in.readAllBytes(),UpdateManifest.publicKey().getEncoded())) throw new IOException("The jar trusts a different release key.");
            }
        }
        Path updates=server.resolve("updates").resolve(platform),release=updates.resolve("releases").resolve(version);
        // Never overwrite immutable release archives. Reusing a version could strand cached clients.
        if(Files.exists(release)) throw new IOException("Release "+version+" already exists. Use a new version or remove an unpublished staging tree explicitly.");
        publicDirectory(release.getParent()); publicDirectory(release); Path zipFile=release.resolve("application.zip");
        Map<String,Path> inputs=new TreeMap<>(); inputs.put("app.jar",jar);
        inputs.put("codapack_structure.yaml",project.resolve("codapack_structure.yaml"));
        inputs.put("install_packages.R",project.resolve("install_packages.R"));
        for(String directory:List.of("Rscripts","Help")) try(var files=Files.walk(project.resolve(directory))) {
            for(Path file:files.filter(Files::isRegularFile).toList()) {
                String name=project.relativize(file).toString().replace('\\','/');
                if((directory.equals("Rscripts") && name.endsWith(".R")) || (directory.equals("Help") && name.endsWith(".yaml"))) inputs.put(name,file);
            }
        }
        JSONObject manifest=new JSONObject(),files=new JSONObject();
        try(var zip=new ZipOutputStream(Files.newOutputStream(zipFile,StandardOpenOption.CREATE_NEW))) {
            for(var input:inputs.entrySet()) {
                UpdateManifest.checkName(input.getKey());
                var entry=new ZipEntry(input.getKey()); entry.setTime(0); zip.putNextEntry(entry); Files.copy(input.getValue(),zip); zip.closeEntry();
                JSONObject meta=new JSONObject(); meta.put("size",Files.size(input.getValue())); meta.put("sha256",UpdateManifest.sha256(input.getValue())); files.put(input.getKey(),meta);
            }
        }
        publicPermissions(zipFile,false);
        manifest.put("schema",1); manifest.put("platform",platform); manifest.put("version",version); manifest.put("published",Instant.now().toString());
        manifest.put("expires",Instant.now().plus(Duration.ofDays(180)).toString()); manifest.put("minJava",minimumJava);
        JSONObject requirements=new JSONObject(Files.readString(project.resolve("update-requirements.json")));
        manifest.put("minR",requirements.getString("minR")); manifest.put("packages",requirements.getJSONObject("packages"));
        manifest.put("notes","CoDaPack "+version+". User extensions, R package datasets and signed updates. See the project release notes for details.");
        Path notes=project.resolve("update-release-notes.txt"); if(Files.isRegularFile(notes)) manifest.put("notes",Files.readString(notes));
        manifest.put("archive","releases/"+version+"/application.zip"); manifest.put("archiveSize",Files.size(zipFile));
        manifest.put("archiveSha256",UpdateManifest.sha256(zipFile)); manifest.put("files",files);
        byte[] bytes=manifest.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Signature signer=Signature.getInstance("Ed25519"); signer.initSign(key); signer.update(bytes); byte[] signature=signer.sign();
        UpdateManifest.verify(bytes,signature,UpdateManifest.publicKey(),true);
        writePublic(release.resolve("manifest.json"),bytes); writePublic(release.resolve("manifest.sig"),signature);
        // Publish the detached signature before the manifest. Clients fail closed during a mismatched pair.
        writePublic(updates.resolve("latest.json.sig"),signature); writePublic(updates.resolve("latest.json"),bytes);
        System.out.println("Prepared signed release "+version+" with "+inputs.size()+" files in "+server);
    }
    private static void refresh(Path server,Path privateFile) throws Exception {
        if(privateFile.toRealPath().startsWith(server.toRealPath())) throw new IOException("The signing key must not be in the public server tree.");
        PrivateKey key=KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(privateFile)));
        publicDirectory(server); publicDirectory(server.resolve("updates"));
        try(var paths=Files.list(server.resolve("updates"))) {
            for(Path platform:paths.filter(Files::isDirectory).toList()) {
                Path file=platform.resolve("latest.json"),sigFile=platform.resolve("latest.json.sig");
                if(!Files.isRegularFile(file)) continue;
                UpdateManifest m=UpdateManifest.verify(Files.readAllBytes(file),Files.readAllBytes(sigFile),UpdateManifest.publicKey(),false);
                JSONObject j=new JSONObject(Files.readString(file));j.put("expires",Instant.now().plus(Duration.ofDays(180)).toString());
                byte[] bytes=j.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                Signature signer=Signature.getInstance("Ed25519");signer.initSign(key);signer.update(bytes);byte[] sig=signer.sign();
                UpdateManifest.verify(bytes,sig,UpdateManifest.publicKey(),true);
                publicDirectory(platform); publicDirectory(platform.resolve("releases"));
                Path release=platform.resolve("releases").resolve(m.version()); publicDirectory(release);
                publicPermissions(release.resolve("application.zip"),false);
                writePublic(release.resolve("manifest.sig"),sig);writePublic(release.resolve("manifest.json"),bytes);
                writePublic(sigFile,sig);writePublic(file,bytes);
            }
        }
    }
    private static void publicDirectory(Path directory) throws IOException {
        Files.createDirectories(directory);publicPermissions(directory,true);
    }
    private static void publicPermissions(Path path,boolean directory) throws IOException {
        try { Files.setPosixFilePermissions(path,java.nio.file.attribute.PosixFilePermissions.fromString(directory?"rwxr-xr-x":"rw-r--r--")); }
        catch(UnsupportedOperationException ignored) { /* Configure equivalent public-read permissions on the web host. */ }
    }
    /** Public release metadata must not inherit the private runtime store's 0600 mode. */
    static void writePublic(Path file,byte[] bytes) throws IOException {
        publicDirectory(file.toAbsolutePath().getParent());
        Path temporary=Files.createTempFile(file.toAbsolutePath().getParent(),".release-",".tmp");
        try {
            Files.write(temporary,bytes);publicPermissions(temporary,false);
            try(var ch=java.nio.channels.FileChannel.open(temporary,StandardOpenOption.WRITE)){ch.force(true);}
            Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(temporary);}
    }

}
