package coda.update;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.security.PublicKey;
import java.time.Duration;
import java.util.function.LongConsumer;

/** HTTPS production transport; plain HTTP is accepted only for loopback tests. */
public final class UpdateClient {
    public record Release(UpdateManifest manifest,byte[] json,byte[] signature) { }
    private static final java.util.concurrent.ScheduledExecutorService deadlines=java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"CoDaPack update timeout");t.setDaemon(true);return t;});
    private final URI base;
    private final PublicKey key;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NEVER).build();
    public UpdateClient() throws IOException { this(UpdateManifest.SERVER.resolve(UpdateManifest.currentPlatform()+"/"),UpdateManifest.publicKey()); }
    public UpdateClient(URI base,PublicKey key) throws IOException {
        boolean loopback=base.getHost()!=null && (base.getHost().equals("127.0.0.1")||base.getHost().equals("localhost")||base.getHost().equals("[::1]"));
        if(!base.getScheme().equals("https") && !(base.getScheme().equals("http")&&loopback)) throw new IOException("Updates require HTTPS.");
        if(base.getUserInfo()!=null || base.getQuery()!=null || base.getFragment()!=null || !base.getPath().endsWith("/")) throw new IOException("Invalid update server.");
        this.base=base; this.key=key;
    }
    private InputStream request(String relative,Duration timeout) throws IOException {
        URI url=base.resolve(relative);
        if(!url.getScheme().equals(base.getScheme()) || !url.getAuthority().equals(base.getAuthority()) || !url.getPath().startsWith(base.getPath()))
            throw new IOException("Update address is outside the release server.");
        try {
            var response=http.send(HttpRequest.newBuilder(url).timeout(timeout).GET().build(),HttpResponse.BodyHandlers.ofInputStream());
            if(response.statusCode()!=200 && response.statusCode()!=203) { response.body().close(); throw new IOException("Update server returned HTTP "+response.statusCode()+"."); }
            InputStream body=response.body();
            var deadline=deadlines.schedule(()->{try {body.close();}catch(IOException ignored){}},timeout.toMillis(),java.util.concurrent.TimeUnit.MILLISECONDS);
            return new FilterInputStream(body) { public void close() throws IOException { deadline.cancel(false); super.close(); } };
        } catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("Update download was interrupted.",e); }
    }
    private byte[] read(String file,int limit) throws IOException {
        try(var in=request(file,Duration.ofSeconds(20))) {
            byte[] data=in.readNBytes(limit+1); if(data.length>limit) throw new IOException("Update metadata is too large."); return data;
        }
    }
    public Release check() throws IOException {
        byte[] json=read("latest.json",2*1024*1024);
        if(new String(json,java.nio.charset.StandardCharsets.UTF_8).stripLeading().startsWith("<"))
            throw new IOException("The update server returned a web page instead of latest.json. Check public read permissions and web-server rules for updates/.");
        byte[] signature=read("latest.json.sig",128);
        UpdateManifest manifest=UpdateManifest.verify(json,signature,key,true);
        if(!manifest.platform().equals(UpdateManifest.currentPlatform())) throw new IOException("The release is for a different platform.");
        return new Release(manifest,json,signature);
    }
    public Path download(Release release,Path directory,LongConsumer progress) throws IOException {
        Files.createDirectories(directory); Path file=directory.resolve("application.zip.part");
        try(var in=request(release.manifest.archive(),Duration.ofMinutes(10));var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
            long count=0; byte[] buffer=new byte[65536]; int n;
            while((n=in.read(buffer))!=-1) {
                if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Update cancelled.");
                count+=n; if(count>release.manifest.archiveSize()) throw new IOException("The download exceeds its signed size.");
                out.write(buffer,0,n); progress.accept(count);
            }
            if(count!=release.manifest.archiveSize()) throw new IOException("The update download is incomplete.");
        } catch(IOException|RuntimeException e) { Files.deleteIfExists(file); throw e; }
        if(!UpdateManifest.sha256(file).equals(release.manifest.archiveHash())) { Files.delete(file); throw new IOException("The update download failed its integrity check."); }
        Path target=directory.resolve("application.zip"); Files.move(file,target); return target;
    }
}
