package coda.update;

import coda.ext.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

/** Signed release metadata. The signature covers the exact UTF-8 bytes served. */
public record UpdateManifest(String version, String platform, String notes, int minJava, String minR,
        Map<String,String> packages, String archive, long archiveSize, String archiveHash,
        Map<String,Entry> files, Instant expires) {
    public record Entry(long size, String sha256) { }
    public static final long MAX_ARCHIVE = 512L*1024*1024, MAX_EXPANDED = 1024L*1024*1024;
    public static final URI SERVER = URI.create("https://imae.udg.edu/codapack/updates/");
    public static final URI DOWNLOAD_PAGE = URI.create("https://imae.udg.edu/codapack/");
    public static String currentPlatform() throws IOException {
        String os=System.getProperty("os.name").toLowerCase(Locale.ROOT), arch=System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        String cpu=Set.of("amd64","x86_64").contains(arch)?"x64":Set.of("aarch64","arm64").contains(arch)?"aarch64":null;
        String family=os.contains("win")?"windows":os.contains("mac")?"macos":os.contains("linux")?"linux":null;
        if(cpu==null || family==null || (family.equals("windows")&&!cpu.equals("x64"))) throw new IOException("Use the full installer for this platform.");
        return family+"-"+cpu;
    }
    public static PublicKey publicKey() throws IOException {
        try (var in=UpdateManifest.class.getResourceAsStream("/updates/public-key.der")) {
            if(in==null) throw new IOException("Update verification key is missing.");
            return KeyFactory.getInstance("Ed25519").generatePublic(new java.security.spec.X509EncodedKeySpec(in.readAllBytes()));
        } catch(GeneralSecurityException e) { throw new IOException(e); }
    }
    public static UpdateManifest verify(byte[] bytes, byte[] signed, PublicKey key, boolean fresh) throws IOException {
        try {
            var signature=Signature.getInstance("Ed25519"); signature.initVerify(key); signature.update(bytes);
            if(!signature.verify(signed)) throw new IOException("The update signature is invalid.");
            JSONObject j=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            if(j.getInt("schema")!=1) throw new IOException("Unsupported update format; use the full installer.");
            String version=j.getString("version"); versionParts(version);
            String platform=j.getString("platform");
            if(!Set.of("linux-x64","linux-aarch64","windows-x64","macos-x64","macos-aarch64").contains(platform)) throw new IOException("Unsupported release platform.");
            int minJava=j.getInt("minJava"); if(minJava<1) throw new IOException("Invalid Java requirement.");
            String minR=j.getString("minR"); versionParts(minR);
            Instant expires=Instant.parse(j.getString("expires"));
            if(fresh && !expires.isAfter(Instant.now())) throw new IOException("The update manifest has expired.");
            long archiveSize=j.getLong("archiveSize");
            if(archiveSize<1 || archiveSize>MAX_ARCHIVE) throw new IOException("Invalid update download size.");
            String archive=j.getString("archive");
            if(!archive.equals("releases/"+version+"/application.zip")) throw new IOException("Invalid update archive path.");
            Map<String,String> packages=new TreeMap<>(); JSONObject p=j.getJSONObject("packages");
            for(var it=p.keys();it.hasNext();) {
                String name=(String)it.next(), v=p.getString(name);
                if(!name.matches("[A-Za-z][A-Za-z0-9.]*") || !v.matches("[0-9]+(?:[.][0-9]+){1,3}"))
                    throw new IOException("Invalid R package requirement.");
                packages.put(name,v);
            }
            Map<String,Entry> files=new TreeMap<>(); JSONObject fs=j.getJSONObject("files"); long total=0;
            if(fs.length()>10000) throw new IOException("Too many update files.");
            for(var it=fs.keys();it.hasNext();) {
                String name=(String)it.next(); checkName(name); JSONObject entry=fs.getJSONObject(name);
                long size=entry.getLong("size");
                if(size<0 || size>MAX_ARCHIVE || total>MAX_EXPANDED-size) throw new IOException("Invalid expanded update size.");
                total+=size; files.put(name,new Entry(size,hash(entry.getString("sha256"))));
            }
            if(!files.containsKey("app.jar") || !files.containsKey("codapack_structure.yaml") ||
               !files.containsKey("Rscripts/.cdp_helper_functions.R")) throw new IOException("The update is incomplete.");
            return new UpdateManifest(version,platform,j.getString("notes"),minJava,minR,Map.copyOf(packages),archive,
                archiveSize,hash(j.getString("archiveSha256")),Map.copyOf(files),expires);
        } catch(GeneralSecurityException|JSONException|java.time.DateTimeException|IllegalArgumentException e) {
            throw new IOException("Unable to verify update metadata: "+e.getMessage(),e);
        }
    }
    public static void checkName(String name) throws IOException {
        if(name.contains("\\") || name.startsWith("/") || Arrays.stream(name.split("/",-1)).anyMatch(s->s.isEmpty()||s.equals(".")||s.equals("..")))
            throw new IOException("Invalid update file path: "+name);
        if(!name.equals("app.jar") && !name.equals("codapack_structure.yaml") && !name.equals("install_packages.R") &&
           !(name.startsWith("Rscripts/")&&name.endsWith(".R")) && !(name.startsWith("Help/")&&name.endsWith(".yaml")))
            throw new IOException("File is outside the managed application resources: "+name);
    }
    private static String hash(String value) throws IOException {
        if(!value.matches("[a-f0-9]{64}")) throw new IOException("Invalid file digest."); return value;
    }
    public static int[] versionParts(String value) throws IOException {
        if(!value.matches("[0-9]{1,6}[.][0-9]{1,6}[.][0-9]{1,6}")) throw new IOException("Invalid version: "+value);
        return Arrays.stream(value.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }
    public static int compare(String a,String b) throws IOException {
        int[] x=versionParts(a), y=versionParts(b);
        for(int i=0;i<3;i++) if(x[i]!=y[i]) return Integer.compare(x[i],y[i]); return 0;
    }
    public static String sha256(java.nio.file.Path file) throws IOException {
        try {
            var digest=MessageDigest.getInstance("SHA-256");
            try(var in=java.nio.file.Files.newInputStream(file)) {
                byte[] buffer=new byte[65536]; int n; while((n=in.read(buffer))!=-1) digest.update(buffer,0,n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch(GeneralSecurityException e) { throw new IOException(e); }
    }
}
