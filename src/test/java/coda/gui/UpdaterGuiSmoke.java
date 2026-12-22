package coda.gui;

import coda.*;
import coda.ext.json.*;
import coda.service.RIntegrationService;
import coda.update.*;
import com.sun.net.httpserver.HttpServer;
import java.awt.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;

/** Optional real GUI/JRI check against a local release server. */
public final class UpdaterGuiSmoke {
    private static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        try { execute(Path.of(args[0]),Path.of(args[1]));System.exit(0); }
        catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
    private static void execute(Path install,Path work)throws Exception {
        Files.createDirectories(work);
        CoDaPackConf.codapack_menu_yaml=install.resolve("codapack_structure.yaml").toString();
        CoDaPackConf.rScriptPath=install.resolve("Rscripts").toString();CoDaPackConf.helpPath=install.resolve("Help").toString();
        CoDaPackConf.configurationFile=work.resolve(".codapack").toString();CoDaPackConf.userExtensionsFolder="";CoDaPackConf.checkUpdatesAtStartup=false;
        CoDaPackMain.R_available=RIntegrationService.isRAvailable();require(CoDaPackMain.R_available,"R unavailable");
        CoDaPackMain.re=RIntegrationService.initializeEngine(new String[]{"--vanilla","--no-save"});
        Path web=install.resolve("imae_server/updates").resolve(UpdateManifest.currentPlatform());
        byte[] manifest=Files.readAllBytes(web.resolve("latest.json")),signature=Files.readAllBytes(web.resolve("latest.json.sig"));
        var release=UpdateManifest.verify(manifest,signature,UpdateManifest.publicKey(),true);
        require(UpdateController.runtimeProblem(release)==null,"Installed Java/R do not meet the generated release requirements");
        var unavailable=new UpdateManifest(release.version(),release.platform(),release.notes(),99,release.minR(),release.packages(),release.archive(),release.archiveSize(),release.archiveHash(),release.files(),release.expires());
        require(UpdateController.runtimeProblem(unavailable).contains("Java 99"),"A newer Java requirement was ignored");
        AtomicReference<byte[]> current=new AtomicReference<>(manifest);HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/updates/",request->{byte[] data=request.getRequestURI().getPath().endsWith(".sig")?signature:current.get();request.sendResponseHeaders(200,data.length);request.getResponseBody().write(data);request.close();});server.start();
        AtomicReference<CoDaPackMain> app=new AtomicReference<>();
        try {
            var client=new UpdateClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/updates/"),UpdateManifest.publicKey());
            SwingUtilities.invokeAndWait(()->{
                try{
                    var main=new CoDaPackMain();main.setSize(1000,700);main.setVisible(true);app.set(main);
                    DataFrame data=new DataFrame("Keep this table");Variable variable=new Variable("A",new double[]{1,0});variable.set(1,new Zero(.25));data.add(variable);main.addDataFrame(data);
                    require(CoDaPackMain.jMenuBar.itemCheckUpdates!=null,"Update menu absent");
                    System.setProperty("codapack.update.restore.path","fixture");System.setProperty("codapack.update.original.workspace",work.resolve("original.cdp").toString());
                    UpdateController.onStarted(main);System.clearProperty("codapack.update.restore.path");System.clearProperty("codapack.update.original.workspace");
                    require(main.hasUnsavedChanges()&&CoDaPackMain.jMenuBar.active_path.endsWith("original.cdp"),"Recovery did not retain save state");
                    JSONObject snapshot=new JSONObject();JSONArray tables=new JSONArray();tables.put(data.toJSON());snapshot.put("dataframes",tables);Files.writeString(work.resolve("recovery.cdp"),snapshot.toString());
                }catch(Exception e){throw new RuntimeException(e);}
            });
            String result=check(app.get(),client,work.resolve("updates-dialog.png"));require(result.contains("up to date"),"Unexpected update result: "+result);
            byte[] broken=manifest.clone();broken[0]=' ';current.set(broken);
            result=check(app.get(),client,null);require(result.contains("signature"),"Invalid manifest was accepted: "+result);
            require(app.get().getActiveDataFrame().name.equals("Keep this table"),"Checking updates lost the table");
            require(((Zero)app.get().getActiveDataFrame().get("A").get(1)).detection==.25,"Checking updates lost limits");
            System.out.println("PASS: manual GUI check, Java/R compatibility, signature rejection, recovery save state and session preservation.");
        }finally{server.stop(0);SwingUtilities.invokeAndWait(()->{for(Window window:Window.getWindows())window.dispose();});}
    }
    private static String check(CoDaPackMain app,UpdateClient client,Path screenshot)throws Exception {
        AtomicReference<String> message=new AtomicReference<>();AtomicReference<javax.swing.Timer> timer=new AtomicReference<>();
        SwingUtilities.invokeAndWait(()->{
            var t=new javax.swing.Timer(75,event->{for(Window window:Window.getWindows())if(window instanceof JDialog dialog&&dialog.isVisible()){
                JOptionPane pane=find(dialog);if(pane!=null){message.set(String.valueOf(pane.getMessage()));
                    try{if(screenshot!=null){var image=new java.awt.image.BufferedImage(dialog.getWidth(),dialog.getHeight(),java.awt.image.BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();dialog.paint(g);g.dispose();javax.imageio.ImageIO.write(image,"png",screenshot.toFile());}}catch(Exception e){throw new RuntimeException(e);}
                    dialog.dispose();((javax.swing.Timer)event.getSource()).stop();
                }
            }});timer.set(t);t.start();UpdateController.check(app,true,client);
        });
        long deadline=System.nanoTime()+10_000_000_000L;while(message.get()==null&&System.nanoTime()<deadline)Thread.sleep(100);
        SwingUtilities.invokeAndWait(()->timer.get().stop());require(message.get()!=null,"No update result dialog");return message.get();
    }
    private static JOptionPane find(Container parent){for(Component c:parent.getComponents()){if(c instanceof JOptionPane p)return p;if(c instanceof Container nested){var p=find(nested);if(p!=null)return p;}}return null;}
}
