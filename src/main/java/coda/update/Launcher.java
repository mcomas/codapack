package coda.update;

import coda.ext.json.*;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

/** Stable bootstrap: newer jars and resources live outside the installed bundle. */
public final class Launcher {
    public static void main(String[] args) throws Exception {
        UpdateStore store;
        try { store=new UpdateStore(UpdateStore.runningJar()); store.create(); }
        catch(IOException error) { startBase(args); return; }
        var installer=new UpdateInstaller(store,UpdateManifest.publicKey());
        for(int attempt=0;attempt<2;attempt++) {
            JSONObject active;
            try { active=store.active(); } catch(IOException e) { log(store,e); startBase(args); return; }
            if(active==null) { startBase(args); return; }
            // A newer full installer at the same path supersedes older cached releases.
            try(var jar=new java.util.jar.JarFile(store.baseJar.toFile())) {
                var entry=jar.getJarEntry("META-INF/maven/EADC/CoDaPack/pom.properties");
                if(entry!=null) {
                    var metadata=new Properties();try(var in=jar.getInputStream(entry)){metadata.load(in);}
                    if(UpdateManifest.compare(active.getString("version"),metadata.getProperty("version"))<=0) {
                        store.setActive(null);startBase(args);return;
                    }
                }
            }

            Process child=null;
            try {
                Path dir=store.releasePath(active); UpdateManifest m=installer.verifyDirectory(dir,false);
                if(!m.version().equals(active.getString("version"))) throw new IOException("Active release version mismatch.");
                Path ready=store.home.resolve("jobs").resolve(UUID.randomUUID()+".ready");
                List<String> command=javaCommand();
                command.add("-Dcodapack.base.jar="+store.baseJar);
                command.add("-Dcodapack.resource.dir="+dir);
                command.add("-Dcodapack.menu.file="+dir.resolve("codapack_structure.yaml"));
                command.add("-Dcodapack.r.scripts="+dir.resolve("Rscripts"));
                command.add("-Dcodapack.update.ready="+ready);
                command.add("-Dcodapack.update.expected="+m.version());
                command.add("-cp"); command.add(dir.resolve("app.jar").toString()); command.add("coda.gui.CoDaPackMain");
                command.addAll(List.of(args));
                child=new ProcessBuilder(command).inheritIO().start();
                if(!awaitReady(child,ready,m.version(),Duration.ofSeconds(Long.getLong("codapack.update.ready.timeout.seconds",90L))))
                    throw new IOException("CoDaPack "+m.version()+" did not complete startup. The previous version will be restored.");
                installer.confirm(active); Files.deleteIfExists(ready); child.waitFor(); return;
            } catch(Exception error) {
                if(child!=null && child.isAlive()) { child.destroyForcibly(); child.waitFor(); }
                log(store,error); installer.rollback(active);
                System.setProperty("codapack.update.rollback.message","The new version did not start correctly. The previous version has been restored.");
            }
        }
        startBase(args);
    }
    private static void startBase(String[] args) throws Exception {
        Path base=UpdateStore.runningJar(); Path root=base.getParent();
        if (root.getFileName().toString().equals("target")) root=root.getParent();
        System.setProperty("codapack.resource.dir",root.toString());
        System.setProperty("codapack.menu.file",root.resolve("codapack_structure.yaml").toString());
        System.setProperty("codapack.r.scripts",root.resolve(Files.isDirectory(root.resolve("Rscripts"))?"Rscripts":"RScripts").toString());
        try { Class.forName("coda.gui.CoDaPackMain").getMethod("main",String[].class).invoke(null,(Object)args); }
        catch(java.lang.reflect.InvocationTargetException e) {
            if(e.getCause() instanceof Exception cause) throw cause; throw e;
        }
    }
    public static boolean awaitReady(Process process,Path file,String version,Duration timeout) throws IOException,InterruptedException {
        long deadline=System.nanoTime()+timeout.toNanos();
        while(System.nanoTime()<deadline) {
            if(Files.isRegularFile(file) && Files.readString(file).equals(version)) return true;
            if(!process.isAlive()) return false;
            Thread.sleep(100);
        }
        return false;
    }
    public static List<String> javaCommand() {
        List<String> result=new ArrayList<>();
        result.add(Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString());
        for(String arg:ManagementFactory.getRuntimeMXBean().getInputArguments())
            if(!arg.startsWith("-Dcodapack.") && !arg.startsWith("-agentlib:") && !arg.startsWith("-javaagent:")) result.add(arg);
        result.add("--enable-native-access=ALL-UNNAMED");
        result.add("-Djava.library.path="+System.getProperty("java.library.path"));
        for(String property:List.of("codapack.update.home","codapack.update.ready.timeout.seconds","codapack.update.restore.path","codapack.update.original.workspace","codapack.update.rollback.message"))
            if(System.getProperty(property)!=null) result.add("-D"+property+"="+System.getProperty(property));
        return result;
    }
    private static void log(UpdateStore store,Exception error) {
        error.printStackTrace();
        try { Files.writeString(store.home.resolve("last-update-error.txt"),java.time.Instant.now()+" "+error+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND); }
        catch(IOException ignored) { }
    }
}
