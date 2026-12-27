package cn.dingxiao.videosaver;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.media.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class DownloadService extends Service {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicInteger pending=new AtomicInteger();
    private static final Set<String> canceled=Collections.synchronizedSet(new HashSet<String>());
    private static volatile String active="";
    private static volatile HttpURLConnection connection;
    private static volatile boolean alive=false;
    private long lastUpdate;
    private Http http;
    public static boolean isAlive(){return alive;}
    public static void cancel(String id){canceled.add(id);if(active.equals(id)&&connection!=null)connection.disconnect();}
    public void onCreate(){super.onCreate();alive=true;http=MainActivity.http();NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);nm.createNotificationChannel(new NotificationChannel("downloads","视频下载",NotificationManager.IMPORTANCE_LOW));}
    public android.os.IBinder onBind(Intent i){return null;}
    private Notification notice(String title,String text,int progress,boolean indeterminate){Intent i=new Intent(this,MainActivity.class);PendingIntent pi=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);return new Notification.Builder(this,"downloads").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(title).setContentText(text).setContentIntent(pi).setOngoing(true).setOnlyAlertOnce(true).setProgress(100,progress,indeterminate).build();}
    public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        startForeground(7,notice("音存","准备下载…",0,true));
        final String raw=intent.getStringExtra("task"),batch=intent.getStringExtra("batchId");if(raw==null&&batch==null){stopSelf();return START_NOT_STICKY;}
        try{JSONArray tasks=batch==null?new JSONArray().put(new JSONObject(raw)):TaskStore.batch(this,batch);for(int i=tasks.length()-1;i>=0;i--)enqueue(tasks.getJSONObject(i));}catch(Exception e){if(pending.get()==0){stopForeground(true);stopSelf();}}
        return START_NOT_STICKY;
    }
    private void enqueue(final JSONObject t)throws Exception{TaskStore.save(this,t);pending.incrementAndGet();worker.submit(new Runnable(){public void run(){try{download(t);}finally{pending.decrementAndGet();new Handler(Looper.getMainLooper()).post(new Runnable(){public void run(){if(pending.get()==0){stopForeground(true);stopSelf();}}});}}});}
    public void onTimeout(int startId,int fgsType){if(!active.isEmpty())cancel(active);stopForeground(true);stopSelf();}
    public void onDestroy(){alive=false;worker.shutdownNow();super.onDestroy();}
    private void check(String id)throws IOException{if(canceled.contains(id)||Thread.currentThread().isInterrupted())throw new IOException("已取消下载");}
    private void update(JSONObject t,String state,String message,int percent)throws Exception{t.put("state",state).put("message",message).put("progress",percent);TaskStore.save(this,t);((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(7,notice(t.optString("title"),message,Math.max(0,percent),percent<0));}
    private void progress(JSONObject t,long done,long total,int start,int span)throws Exception{long now=System.currentTimeMillis();if(now-lastUpdate<650)return;lastUpdate=now;int p=total>0?start+(int)Math.min(span,done*span/total):-1;String msg=String.format(java.util.Locale.US,"已下载 %.1f MB",done/1048576.0);if(total>0)msg+=String.format(java.util.Locale.US," / %.1f MB",total/1048576.0);update(t,"downloading",msg,p);}
    private long transfer(JSONObject t,JSONArray urls,File dst,int start,int span)throws Exception{
        Exception failure=null;String id=t.getString("taskId");
        for(int u=0;u<urls.length();u++){
            for(int attempt=0;attempt<2;attempt++){
                check(id);long offset=dst.exists()?dst.length():0;
                try{
                    connection=http.open(urls.getString(u),t.optString("agent",Resolver.DESKTOP),t.optString("referer"),offset);
                    int code=connection.getResponseCode();if(code!=200&&code!=206)throw new IOException("媒体服务器返回 "+code+"，请重新解析获取最新地址");
                    String ct=connection.getContentType();if(ct!=null&&(ct.contains("text/")||ct.contains("json")))throw new IOException("平台返回了验证页面，请完成网页验证后重新解析");
                    boolean append=offset>0&&code==206;
                    if(append){String range=connection.getHeaderField("Content-Range");if(range==null||!range.startsWith("bytes "+offset+"-"))throw new IOException("服务器返回的续传位置无效");}
                    if(!append)offset=0;
                    long length=connection.getContentLengthLong(),total=length>0?offset+length:0,done=offset;
                    InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(dst,append);
                    try{byte[] b=new byte[131072];int n;while((n=in.read(b))!=-1){check(id);out.write(b,0,n);done+=n;progress(t,done,total,start,span);}out.getFD().sync();}finally{try{in.close();}finally{out.close();}}
                    if(total>0&&done!=total)throw new IOException("文件下载不完整，请重试");if(done<16)throw new IOException("没有下载到有效文件");return done;
                }catch(Exception e){failure=e;check(id);}finally{if(connection!=null)connection.disconnect();connection=null;}
            }
            // A backup may encode a different object. Never append bytes from a different URL.
            if(dst.exists())dst.delete();
        }throw failure==null?new IOException("没有可用下载地址"):failure;
    }
    private void mux(File video,File audio,File target,String id)throws Exception{
        MediaExtractor ve=new MediaExtractor(),ae=new MediaExtractor();MediaMuxer m=null;boolean started=false;
        try{ve.setDataSource(video.getAbsolutePath());ae.setDataSource(audio.getAbsolutePath());int vi=track(ve,"video/"),ai=track(ae,"audio/");if(vi<0||ai<0)throw new IOException("音视频轨道不完整");m=new MediaMuxer(target.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);int vo=m.addTrack(ve.getTrackFormat(vi)),ao=m.addTrack(ae.getTrackFormat(ai));ve.selectTrack(vi);ae.selectTrack(ai);m.start();started=true;
            long max=Math.max(video.length(),audio.length());int buffer=(int)Math.min(32*1024*1024,Math.max(2*1024*1024,Math.min(max,16*1024*1024)));ByteBuffer b=ByteBuffer.allocate(buffer);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();copyTrack(ve,m,vo,b,info,id);copyTrack(ae,m,ao,b,info,id);m.stop();started=false;
        }finally{ve.release();ae.release();if(m!=null){if(started)try{m.stop();}catch(Exception ignored){}m.release();}}
    }
    private int track(MediaExtractor e,String mime){for(int i=0;i<e.getTrackCount();i++)if(e.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(mime))return i;return -1;}
    private void mp4(File source,File target,String id)throws Exception{
        MediaExtractor e=new MediaExtractor();MediaMuxer m=null;boolean started=false;
        try{e.setDataSource(source.getAbsolutePath());m=new MediaMuxer(target.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);Map<Integer,Integer> tracks=new LinkedHashMap<Integer,Integer>();for(int i=0;i<e.getTrackCount();i++){MediaFormat f=e.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);if(mime.startsWith("video/")||mime.startsWith("audio/")){tracks.put(i,m.addTrack(f));e.selectTrack(i);}}if(tracks.isEmpty())throw new IOException("视频中没有可转换的音画轨道");
            MediaMetadataRetriever meta=new MediaMetadataRetriever();try{meta.setDataSource(source.getAbsolutePath());String rotation=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);if(rotation!=null)m.setOrientationHint(Integer.parseInt(rotation));}finally{meta.release();}
            m.start();started=true;ByteBuffer buffer=ByteBuffer.allocate(16*1024*1024);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();while(true){check(id);int track=e.getSampleTrackIndex();if(track<0)break;buffer.clear();int n=e.readSampleData(buffer,0);if(n<0)break;Integer destination=tracks.get(track);if(destination!=null){info.set(0,n,e.getSampleTime(),e.getSampleFlags());m.writeSampleData(destination,buffer,info);}e.advance();}m.stop();started=false;
        }finally{e.release();if(m!=null){if(started)try{m.stop();}catch(Exception ignored){}m.release();}}
    }
    private void copyTrack(MediaExtractor e,MediaMuxer m,int track,ByteBuffer b,MediaCodec.BufferInfo info,String id)throws Exception{while(true){check(id);b.clear();int n=e.readSampleData(b,0);if(n<0)break;info.set(0,n,e.getSampleTime(),e.getSampleFlags());m.writeSampleData(track,b,info);e.advance();}}
    private void validate(File f)throws Exception{MediaExtractor e=new MediaExtractor();try{e.setDataSource(f.getAbsolutePath());if(track(e,"video/")<0)throw new IOException("下载结果不是可播放的视频，请重新解析");}finally{e.release();}}
    private String imageMime(File f)throws Exception{
        byte[] b=new byte[16];FileInputStream in=new FileInputStream(f);int n;try{n=in.read(b);}finally{in.close();}
        if(n>=8&&(b[0]&255)==137&&b[1]==80&&b[2]==78&&b[3]==71)return "image/png";
        if(n>=3&&(b[0]&255)==255&&(b[1]&255)==216&&(b[2]&255)==255)return "image/jpeg";
        if(n>=6&&b[0]=='G'&&b[1]=='I'&&b[2]=='F')return "image/gif";
        if(n>=12&&b[0]=='R'&&b[1]=='I'&&b[2]=='F'&&b[3]=='F'&&b[8]=='W'&&b[9]=='E'&&b[10]=='B'&&b[11]=='P')return "image/webp";
        if(n>=12&&b[4]=='f'&&b[5]=='t'&&b[6]=='y'&&b[7]=='p')return "image/avif";
        throw new IOException("下载内容不是受支持的图片，请重新解析图集");
    }
    private String imageExtension(String mime){if(mime.equals("image/png"))return "png";if(mime.equals("image/gif"))return "gif";if(mime.equals("image/webp"))return "webp";if(mime.equals("image/avif"))return "avif";return "jpg";}
    private void saveImageAlbum(JSONObject t,File dir,String id)throws Exception{
        JSONArray images=t.optJSONArray("images");if(images==null||images.length()==0)throw new IOException("没有找到可下载的图集图片");
        ArrayList<Uri> published=new ArrayList<Uri>();ArrayList<File> localFiles=new ArrayList<File>();JSONArray saved=new JSONArray();long totalBytes=0;String base=t.optString("title","抖音图集").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_").trim();if(base.length()>55)base=base.substring(0,55);if(base.isEmpty())base="抖音图集";
        String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());
        try{
            for(int i=0;i<images.length();i++){
                check(id);JSONObject item=images.optJSONObject(i);if(item==null)throw new IOException("图集图片信息无效");String url=item.optString("url");if(url.isEmpty())throw new IOException("图集第 "+(i+1)+" 张图片没有下载地址");
                update(t,"downloading","正在下载图片 "+(i+1)+" / "+images.length(),Math.max(1,(i*92)/images.length()));File temp=new File(dir,"image.tmp");if(temp.exists())temp.delete();long bytes=transfer(t,new JSONArray().put(url),temp,Math.max(1,(i*92)/images.length()),Math.max(1,92/images.length()));String mime=imageMime(temp),name=base+"_"+stamp+"_"+String.format(Locale.US,"%02d",i+1)+"."+imageExtension(mime);Uri uri;
                if(Build.VERSION.SDK_INT>=29){ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,name);values.put(MediaStore.Images.Media.MIME_TYPE,mime);values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/音存");values.put(MediaStore.Images.Media.IS_PENDING,1);uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);if(uri==null)throw new IOException("无法写入图片相册，请检查手机剩余空间");published.add(uri);OutputStream out=getContentResolver().openOutputStream(uri);if(out==null)throw new IOException("无法打开图片保存位置");copy(temp,out,id);values.clear();values.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,values,null,null);}
                else{File pictures=getExternalFilesDir(Environment.DIRECTORY_PICTURES);if(pictures==null)throw new IOException("手机图片存储暂时不可用");pictures.mkdirs();File dst=new File(pictures,name);copy(temp,new FileOutputStream(dst),id);localFiles.add(dst);uri=LocalFiles.uri(dst,true);}
                saved.put(uri.toString());totalBytes+=bytes;t.put("savedUris",saved).put("imageCount",saved.length()).put("fileName",name).put("bytes",totalBytes).put("saved",saved.getString(0)).put("location",Build.VERSION.SDK_INT>=29?"图片 / Pictures/音存":"应用图片目录");TaskStore.save(this,t);temp.delete();
            }
            t.put("finishedAt",System.currentTimeMillis());update(t,"complete","已保存 "+images.length()+" 张图片 · "+t.optString("location"),100);
        }catch(Exception e){for(Uri uri:published)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}for(File f:localFiles)try{f.delete();}catch(Exception ignored){}throw e;}
    }
    private void download(JSONObject t){
        String id=t.optString("taskId");active=id;File dir=new File(getCacheDir(),"download-"+id);dir.mkdirs();File video=new File(dir,"video.mp4"),audio=new File(dir,"audio.m4a"),merged=new File(dir,"merged.mp4");Uri published=null;
        try{
            check(id);
            if(t.optBoolean("needsResolve")){
                update(t,"resolving","正在解析分享链接…",-1);
                JSONObject r=new Resolver(http).parse(t.getString("input"),t.optInt("requestedQuality",80),0);check(id);
                Iterator<String> keys=r.keys();while(keys.hasNext()){String key=keys.next();t.put(key,r.get(key));}t.put("needsResolve",false);
                if(!t.optString("batchId").isEmpty()){
                    if(TaskStore.duplicate(this,t.optString("batchId"),t.optString("id"),id)){update(t,"skipped","同批次已有此视频，已跳过重复项",100);return;}
                }
                TaskStore.save(this,t);
                JSONArray pages=t.optJSONArray("pages");if(t.optBoolean("expandParts")&&pages!=null&&pages.length()>1){for(int i=0;i<pages.length();i++){int page=i+1;if(page==t.optInt("page"))continue;JSONObject child=MainActivity.queued(t.getString("url").replaceAll("[?&]p=\\d+","")+"?p="+page,t.optInt("requestedQuality",80),t.optString("batchId"));child.put("title",t.optString("title")+" / P"+page);enqueue(child);}}
            }
            check(id);if("images".equals(t.optString("mediaType"))||"images".equals(t.optString("type"))){saveImageAlbum(t,dir,id);return;}update(t,"downloading","正在连接视频服务器…",0);
            boolean dash=t.optString("type").equals("dash");transfer(t,t.getJSONArray("sources"),video,0,dash?82:94);File finalFile=video;
            if(dash){transfer(t,new JSONArray().put(t.getString("audio")),audio,82,12);check(id);update(t,"publishing","正在合并声音和画面…",95);mux(video,audio,merged,id);finalFile=merged;}
            else if(t.optString("platform").equals("douyin")){check(id);update(t,"publishing","正在转换为 MP4，保留声音和画面…",95);mp4(video,merged,id);finalFile=merged;}
            check(id);validate(finalFile);update(t,"publishing","正在保存到手机…",97);
            String name=t.optString("title","视频").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_").trim();if(name.length()>70)name=name.substring(0,70);if(name.isEmpty())name="视频";name+="_"+new SimpleDateFormat("MMdd_HHmmss",Locale.US).format(new Date())+"_"+id.substring(0,4)+".mp4";
            if(Build.VERSION.SDK_INT>=29){
                ContentValues values=new ContentValues();values.put(MediaStore.Video.Media.DISPLAY_NAME,name);values.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");values.put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/音存");values.put(MediaStore.Video.Media.IS_PENDING,1);published=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values);if(published==null)throw new IOException("无法写入相册，请检查手机剩余空间");
                OutputStream out=getContentResolver().openOutputStream(published);if(out==null)throw new IOException("无法打开保存位置");copy(finalFile,out,id);values.clear();values.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(published,values,null,null);t.put("saved",published.toString()).put("location","相册 / Movies/音存");
            }else{File movie=getExternalFilesDir(Environment.DIRECTORY_MOVIES);if(movie==null)throw new IOException("手机存储暂时不可用");File dst=new File(movie,name);try{copy(finalFile,new FileOutputStream(dst),id);}catch(Exception e){dst.delete();throw e;}t.put("saved",LocalFiles.uri(dst).toString()).put("location","应用视频目录，可另存或分享");}
            t.put("fileName",name).put("bytes",finalFile.length()).put("finishedAt",System.currentTimeMillis());update(t,"complete","已保存 · "+t.optString("location"),100);
        }catch(Exception e){if(published!=null)try{getContentResolver().delete(published,null,null);}catch(Exception ignored){}try{if(e instanceof Resolver.Problem){Resolver.Problem p=(Resolver.Problem)e;t.put("action",p.action).put("actionUrl",p.url).put("platform",p.platform);}boolean cancel=canceled.contains(id);update(t,cancel?"canceled":"error",cancel?"已取消下载":(e.getMessage()==null?"下载失败，请重新解析后重试":e.getMessage()),0);}catch(Exception ignored){}
        }finally{video.delete();audio.delete();merged.delete();new File(dir,"image.tmp").delete();dir.delete();active="";canceled.remove(id);}
    }
    private void copy(File f,OutputStream out,String id)throws Exception{try{InputStream in=new FileInputStream(f);try{byte[] b=new byte[131072];int n;while((n=in.read(b))!=-1){check(id);out.write(b,0,n);}}finally{in.close();}}finally{out.close();}}
}
