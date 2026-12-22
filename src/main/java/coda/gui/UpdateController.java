package coda.gui;

import coda.ext.json.*;
import coda.gui.menu.RBasedGenericMenu_jri;
import coda.update.*;
import coda.util.AppLogger;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;

/** GUI consent, compatibility checks, recovery snapshot and updater handoff. */
public final class UpdateController {
    private static final AtomicBoolean checking=new AtomicBoolean();
    private UpdateController() { }
    public static void onStarted(CoDaPackMain main) throws Exception {
        String expected=System.getProperty("codapack.update.expected"),ready=System.getProperty("codapack.update.ready");
        if(expected!=null) {
            if(!expected.equals(CoDaPackConf.getVersion()) || CoDaPackMain.jMenuBar.item_ids.isEmpty() || !CoDaPackMain.R_available)
                System.exit(2); // The stable launcher restores the previous version.
            if(ready!=null) UpdateStore.write(Path.of(ready),expected.getBytes(StandardCharsets.UTF_8));
        }
        if(System.getProperty("codapack.update.restore.path")!=null) {
            String original=System.getProperty("codapack.update.original.workspace","");
            CoDaPackMain.jMenuBar.active_path=original.isBlank()?null:original;
            main.getAllDataFrames().forEach(df->df.setChange(true));
            System.clearProperty("codapack.update.restore.path");System.clearProperty("codapack.update.original.workspace");
        }
        String notice=System.getProperty("codapack.update.rollback.message");System.clearProperty("codapack.update.rollback.message");
        if(notice!=null) SwingUtilities.invokeLater(()->JOptionPane.showMessageDialog(main,notice,"Update restored",JOptionPane.WARNING_MESSAGE));
        if(CoDaPackConf.checkUpdatesAtStartup) {
            var timer=new javax.swing.Timer(15000,event->check(main,false)); timer.setRepeats(false); timer.start();
        }
    }
    public static void check(CoDaPackMain main,boolean manual) {
        try { check(main,manual,new UpdateClient()); }
        catch(Exception e) { report(main,manual,e); }
    }
    static void check(CoDaPackMain main,boolean manual,UpdateClient client) {
        if(!checking.compareAndSet(false,true)) return;
        new SwingWorker<UpdateClient.Release,Void>() {
            protected UpdateClient.Release doInBackground() throws Exception { return client.check(); }
            protected void done() {
                checking.set(false); if(!main.isDisplayable()) return;
                try {
                    var release=get(); String version=release.manifest().version();
                    if(UpdateManifest.compare(version,CoDaPackConf.getVersion())<=0) {
                        if(manual) JOptionPane.showMessageDialog(main,"CoDaPack "+CoDaPackConf.getVersion()+" is up to date.","Software update",JOptionPane.INFORMATION_MESSAGE);
                        return;
                    }
                    if(!manual && version.equals(CoDaPackConf.refusedVersion)) return;
                    JTextArea text=new JTextArea("CoDaPack "+version+" is available. You are using "+CoDaPackConf.getVersion()+".\n\n"+release.manifest().notes()
                        +"\n\nYour tables will be restored after restarting. Output and plot windows will close; save any results you need before continuing.",12,58);
                    text.setEditable(false); text.setLineWrap(true); text.setWrapStyleWord(true); text.setCaretPosition(0);
                    int choice=JOptionPane.showOptionDialog(main,new JScrollPane(text),"Software update",JOptionPane.DEFAULT_OPTION,JOptionPane.INFORMATION_MESSAGE,null,
                        new String[]{"Download and restart","Later","Skip this version"},"Later");
                    if(choice==0) download(main,client,release);
                    else if(choice==2) { CoDaPackConf.refusedVersion=version; CoDaPackConf.saveConfiguration(); }
                } catch(Exception e) { report(main,manual,e); }
            }
        }.execute();
    }
    private static void download(CoDaPackMain main,UpdateClient client,UpdateClient.Release release) throws Exception {
        if(RBasedGenericMenu_jri.isAnalysisRunning()) { JOptionPane.showMessageDialog(main,"Wait for the current R analysis to finish before updating."); return; }
        UpdateStore store;
        try { store=new UpdateStore(UpdateStore.runningJar()); store.create(); }
        catch(Exception e) { installerRequired(main,e.getMessage()); return; }
        Path job=Files.createTempDirectory(store.home.resolve("jobs"),"update-");
        JDialog dialog=new JDialog(main,"Downloading update",Dialog.ModalityType.APPLICATION_MODAL);
        JProgressBar progress=new JProgressBar(0,100); progress.setStringPainted(true);
        JLabel status=new JLabel("Checking Java and R requirements..."); JButton cancel=new JButton("Cancel");
        JPanel content=new JPanel(new BorderLayout(8,8)); content.setBorder(BorderFactory.createEmptyBorder(15,15,15,15));
        content.add(status,BorderLayout.NORTH); content.add(progress,BorderLayout.CENTER); content.add(cancel,BorderLayout.SOUTH);
        dialog.setContentPane(content); dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE); dialog.pack(); dialog.setSize(480,150); dialog.setLocationRelativeTo(main);
        new SwingWorker<Path,Integer>() {
            { cancel.addActionListener(event->cancel(true)); }
            protected Path doInBackground() throws Exception {
                String problem=runtimeProblem(release.manifest());
                if(problem!=null) throw new NeedsInstaller(problem);
                return client.download(release,job,bytes->publish((int)(100*bytes/release.manifest().archiveSize())));
            }
            protected void process(List<Integer> values) { progress.setValue(values.get(values.size()-1)); status.setText("Downloading CoDaPack "+release.manifest().version()+"..."); }
            protected void done() {
                dialog.dispose(); if(isCancelled()) return;
                try { Path archive=get(); handoff(main,store,job,archive,release); }
                catch(Exception e) {
                    Throwable cause=e instanceof ExecutionException?e.getCause():e;
                    if(cause instanceof NeedsInstaller) installerRequired(main,cause.getMessage()); else report(main,true,cause);
                }
            }
        }.execute();
        dialog.setVisible(true);
    }
    static String runtimeProblem(UpdateManifest m) {
        if(Runtime.version().feature()<m.minJava()) return "This release needs Java "+m.minJava()+" or newer.";
        if(!CoDaPackMain.R_available || CoDaPackMain.re==null) return "This release needs a working R/JRI installation.";
        String names=String.join(",",m.packages().keySet().stream().map(s->"'"+s+"'").toList());
        String versions=String.join(",",m.packages().values().stream().map(s->"'"+s+"'").toList());
        var result=CoDaPackMain.re.eval("local({p<-c("+names+");v<-c("+versions+"); problems<-character();"
            +"if(getRversion()<package_version('"+m.minR()+"')) problems<-c(problems,'R "+m.minR()+" or newer is required');"
            +"for(i in seq_along(p)) {if(!nzchar(system.file(package=p[i]))) problems<-c(problems,paste(p[i],'is missing')) "
            +"else if(utils::packageVersion(p[i])<package_version(v[i])) problems<-c(problems,paste(p[i],v[i],'or newer is required'))};problems})");
        if(result==null) return "The R requirements could not be verified.";
        String[] errors=result.asStringArray(); return errors==null || errors.length==0?null:String.join("\n",errors);
    }
    private static void handoff(CoDaPackMain main,UpdateStore store,Path job,Path archive,UpdateClient.Release release) throws Exception {
        if(RBasedGenericMenu_jri.isAnalysisRunning()) throw new java.io.IOException("An R analysis is running. Please retry after it finishes.");
        Path manifest=job.resolve("manifest.json"),sig=job.resolve("manifest.sig"),updater=job.resolve("updater.jar");
        Files.write(manifest,release.json()); Files.write(sig,release.signature());
        try(var in=UpdateController.class.getResourceAsStream("/updater/CoDaPack-"+CoDaPackConf.getVersion()+"-updater.jar")) {
            if(in==null) throw new java.io.IOException("The standalone updater is missing. Build or install a packaged release.");
            Files.copy(in,updater);
        }
        // Snapshot every table, including newly imported ones whose change flag is false.
        JSONObject snapshot=new JSONObject(); JSONArray tables=new JSONArray();
        for(var df:main.getAllDataFrames()) tables.put(df.toJSON()); snapshot.put("dataframes",tables);
        Path recovery=job.resolve("recovery.cdp"); UpdateStore.write(recovery,snapshot.toString().getBytes(StandardCharsets.UTF_8));
        JSONObject record=new JSONObject();
        record.put("baseJar",store.baseJar.toString()); record.put("updateHome",store.home.getParent().toString());
        record.put("parentPid",ProcessHandle.current().pid()); record.put("parentStarted",ProcessHandle.current().info().startInstant().orElseThrow().toEpochMilli());
        record.put("runningVersion",CoDaPackConf.getVersion()); record.put("archive",archive.toString()); record.put("manifest",manifest.toString()); record.put("signature",sig.toString());
        record.put("workspace",recovery.toString()); record.put("originalWorkspace",CoDaPackMain.jMenuBar.active_path==null?"":CoDaPackMain.jMenuBar.active_path);
        record.put("workingDirectory",System.getProperty("user.dir"));
        Path jobFile=job.resolve("job.json"); UpdateStore.write(jobFile,record.toString().getBytes(StandardCharsets.UTF_8));
        CoDaPackMain.jMenuBar.copyRecentFiles(); CoDaPackConf.saveConfiguration();
        List<String> command=Launcher.javaCommand(); command.add("-jar"); command.add(updater.toString()); command.add(jobFile.toString());
        new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.appendTo(job.resolve("updater.log").toFile())).redirectErrorStream(true).start();
        main.dispose(); System.exit(0);
    }
    private static void installerRequired(CoDaPackMain main,String reason) {
        int choice=JOptionPane.showOptionDialog(main,reason+"\n\nUse the full installer for your platform. Your current installation has not been changed.",
            "Full installer required",JOptionPane.DEFAULT_OPTION,JOptionPane.INFORMATION_MESSAGE,null,new String[]{"Open download page","Close"},"Close");
        if(choice==0) try { Desktop.getDesktop().browse(UpdateManifest.DOWNLOAD_PAGE); } catch(Exception e) { report(main,true,e); }
    }
    private static void report(CoDaPackMain main,boolean manual,Throwable error) {
        Throwable cause=error instanceof ExecutionException?error.getCause():error;
        AppLogger.warning(UpdateController.class,"Software update: "+cause.getMessage());
        if(manual) JOptionPane.showMessageDialog(main,"Unable to check or install the update.\n"+cause.getMessage(),"Software update",JOptionPane.ERROR_MESSAGE);
    }
    private static final class NeedsInstaller extends Exception { NeedsInstaller(String message) { super(message); } }
}
