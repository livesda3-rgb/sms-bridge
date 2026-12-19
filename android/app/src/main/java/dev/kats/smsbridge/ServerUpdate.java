package dev.kats.smsbridge;

import android.app.*;
import android.content.Intent;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class ServerUpdate {
    private static final String REPO="livesda3-rgb/sms-bridge";
    private static final Pattern NAME=Pattern.compile("sms-bridge-([1-9][0-9]{0,8})[.]apk");
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private final Activity a;
    ServerUpdate(Activity owner){a=owner;}

    private void ui(Runnable r){
        a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed())r.run();});
    }
    private void info(String message){
        ui(()->new AlertDialog.Builder(a).setTitle("Обновление сервера")
            .setMessage(message).setPositiveButton("Закрыть",null).show());
    }
    private interface Task {void run() throws Exception;}
    private void perform(String message,Task task){
        if(!BUSY.compareAndSet(false,true))return;
        Toast.makeText(a,message,Toast.LENGTH_SHORT).show();
        new Thread(()->{
            try{task.run();}
            catch(Exception e){info("Не удалось получить обновление с GitHub. Повторите позже.");}
            finally{BUSY.set(false);}
        },"server-update").start();
    }
    private static void get(String address,OutputStream out,int max) throws IOException {
        URL url=new URL(address);
        for(int n=0;n<4;n++){
            if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||
                (url.getPort()!=-1&&url.getPort()!=443)||
                !Arrays.asList("api.github.com","github.com","release-assets.githubusercontent.com",
                    "objects.githubusercontent.com").contains(url.getHost()))throw new IOException();
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
            try{
                c.setConnectTimeout(10000);c.setReadTimeout(20000);c.setUseCaches(false);
                c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","SMS-Bridge-Android");
                int code=c.getResponseCode();
                if(code==301||code==302||code==307||code==308){
                    url=new URL(url,c.getHeaderField("Location"));continue;
                }
                if(code!=200||c.getContentLengthLong()>max)throw new IOException();
                try(InputStream in=c.getInputStream()){
                    byte[] buf=new byte[16384];int count;
                    while((count=in.read(buf))!=-1){
                        max-=count;if(max<0)throw new IOException();out.write(buf,0,count);
                    }
                }
                return;
            }finally{c.disconnect();}
        }
        throw new IOException();
    }
    void check(){
        perform("Проверяем обновления…",()->{
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            get("https://api.github.com/repos/"+REPO+"/releases?per_page=30",out,2097152);
            JSONArray releases=new JSONArray(out.toString("UTF-8"));
            long installed=a.getPackageManager().getPackageInfo(a.getPackageName(),0).getLongVersionCode();
            int best=0;String link="";
            for(int i=0;i<releases.length();i++){
                JSONObject r=releases.getJSONObject(i);
                if(r.getBoolean("prerelease")||r.getBoolean("draft"))continue;
                JSONArray assets=r.getJSONArray("assets");
                for(int j=0;j<assets.length();j++){
                    JSONObject item=assets.getJSONObject(j);
                    Matcher m=NAME.matcher(item.getString("name"));
                    if(!m.matches())continue;
                    int code=Integer.parseInt(m.group(1));
                    String url=item.getString("browser_download_url");
                    if(code>best&&url.startsWith("https://github.com/"+REPO+"/releases/download/")){
                        link=url;best=code;
                    }
                }
            }
            if(best<=installed){info(best==0?"На GitHub пока нет опубликованных APK сервера.":"Более новых сборок нет.");return;}
            final String url=link;final int build=best;
            ui(()->new AlertDialog.Builder(a).setTitle("Доступна сборка "+build)
                .setMessage("Установлена сборка "+installed+". Скачать APK с GitHub и проверить подпись?")
                .setPositiveButton("Скачать",(d,w)->download(url,build))
                .setNegativeButton("Отмена",null).show());
        });
    }
    private void download(String url,int build){
        perform("Скачиваем и проверяем APK…",()->{
            File dir=new File(a.getCacheDir(),"server-updates");dir.mkdirs();
            File[] previous=dir.listFiles();
            if(previous!=null)for(File f:previous)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
            File file=File.createTempFile("update-", ".apk",dir);
            boolean valid=false;
            try{
                try(FileOutputStream out=new FileOutputStream(file)){get(url,out,64*1024*1024);}
                PackageManager pm=a.getPackageManager();
                PackageInfo old=pm.getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
                PackageInfo apk=pm.getPackageArchiveInfo(file.getPath(),PackageManager.GET_SIGNING_CERTIFICATES);
                valid=apk!=null&&old.packageName.equals(apk.packageName)&&apk.getLongVersionCode()==build
                    &&build>old.getLongVersionCode()&&apk.signingInfo!=null&&old.signingInfo!=null
                    &&old.signingInfo.getApkContentsSigners().length==1
                    &&Arrays.equals(old.signingInfo.getApkContentsSigners(),apk.signingInfo.getApkContentsSigners())
                    &&apk.applicationInfo!=null&&(apk.applicationInfo.flags&ApplicationInfo.FLAG_DEBUGGABLE)==0;
            }finally{if(!valid)file.delete();}
            if(!valid){info("Пакет, версия или подпись не прошли проверку. Установка отменена.");return;}
            ui(()->install(file));
        });
    }
    private void install(File file){
        try{
            if(!a.getPackageManager().canRequestPackageInstalls()){
                new AlertDialog.Builder(a).setTitle("Разрешение Android")
                    .setMessage("Разрешите установку из SMS Bridge, вернитесь и нажмите «Продолжить».")
                    .setPositiveButton("Настройки",(d,w)->{
                        try{
                            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:"+a.getPackageName())));
                            new AlertDialog.Builder(a).setTitle("Установить проверенный APK?")
                                .setPositiveButton("Продолжить",(x,y)->install(file))
                                .setNegativeButton("Отмена",null).show();
                        }catch(Exception e){info("Не удалось открыть настройки установки.");}
                    }).setNegativeButton("Отмена",null).show();return;
            }
            Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",file);
            a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }catch(Exception e){info("Не удалось открыть установщик Android.");}
    }
}
