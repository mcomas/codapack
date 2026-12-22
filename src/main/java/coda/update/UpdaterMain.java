package coda.update;

import coda.ext.json.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Runs from a cached standalone jar after the GUI has shut down. */
public final class UpdaterMain {
    public static void main(String[] args) throws Exception {
        JSONObject job=new JSONObject(Files.readString(Path.of(args[0])));
        Path base=Path.of(job.getString("baseJar"));
        System.setProperty("codapack.update.home",job.getString("updateHome"));
        UpdateStore store=new UpdateStore(base); Exception failure=null;
        try {
            long pid=job.getLong("parentPid"), started=job.getLong("parentStarted");
            long deadline=System.nanoTime()+Duration.ofSeconds(60).toNanos();
            while(ProcessHandle.of(pid).filter(p->p.isAlive() && p.info().startInstant().map(i->i.toEpochMilli()==started).orElse(true)).isPresent()) {
                if(System.nanoTime()>deadline) throw new java.io.IOException("The old CoDaPack process did not close. The update was not activated.");
                Thread.sleep(100);
            }
            var release=new UpdateClient.Release(null,Files.readAllBytes(Path.of(job.getString("manifest"))),Files.readAllBytes(Path.of(job.getString("signature"))));
            var installer=new UpdateInstaller(store,UpdateManifest.publicKey());
            Path ready=installer.prepare(release,Path.of(job.getString("archive")));
            installer.activate(ready,job.getString("runningVersion"));
        } catch(Exception error) {
            failure=error; Files.writeString(store.home.resolve("last-update-error.txt"),Instant.now()+" "+error+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }
        // If the parent is still alive, leave its session alone rather than starting a duplicate.
        if(failure!=null && ProcessHandle.of(job.getLong("parentPid")).filter(ProcessHandle::isAlive).isPresent()) return;
        List<String> command=Launcher.javaCommand();
        command.add("-Dcodapack.update.restore.path="+job.optString("workspace",""));
        command.add("-Dcodapack.update.original.workspace="+job.optString("originalWorkspace",""));
        if(failure!=null) command.add("-Dcodapack.update.rollback.message=The update could not be installed. Your previous version is unchanged. " + failure.getMessage());
        command.add("-jar"); command.add(base.toString());
        String workspace=job.optString("workspace",""); if(!workspace.isBlank()) command.add(workspace);
        new ProcessBuilder(command).directory(Path.of(job.getString("workingDirectory")).toFile())
            .redirectOutput(ProcessBuilder.Redirect.appendTo(store.home.resolve("last-launch.log").toFile()))
            .redirectErrorStream(true).start();
    }
}
