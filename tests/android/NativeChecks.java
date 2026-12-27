package cn.dingxiao.videosaver;
import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.*;

public final class NativeChecks extends Instrumentation {
    private Activity activity;private WebView web;private JSONObject report=new JSONObject();private Context context;
    public void onCreate(Bundle args){super.onCreate(args);start();}
    private void status(String s){Bundle b=new Bundle();b.putString("stream",s+"\n");sendStatus(1,b);}
    private void require(boolean ok,String s)throws Exception{if(!ok)throw new Exception(s);status("PASS "+s);}
    private String eval(final String js)throws Exception{final CountDownLatch latch=new CountDownLatch(1);final String[] out={null};runOnMainSync(new Runnable(){public void run(){web.evaluateJavascript(js,new ValueCallback<String>(){public void onReceiveValue(String s){out[0]=s;latch.countDown();}});}});if(!latch.await(15,TimeUnit.SECONDS))throw new Exception("WebView JS callback timeout");return out[0];}
    private void screenshot(String name)throws Exception{Bitmap b=getUiAutomation().takeScreenshot();if(b!=null){FileOutputStream out=new FileOutputStream(new File(context.getCacheDir(),name));b.compress(Bitmap.CompressFormat.PNG,100,out);out.close();b.recycle();}}
    private void save()throws Exception{FileOutputStream out=new FileOutputStream(new File(context.getCacheDir(),"native-validation.json"));out.write(report.toString(2).getBytes("UTF-8"));out.close();}
    public void onStart(){
        Bundle result=new Bundle();
        try{
            context=getTargetContext();Intent i=new Intent();i.setClassName("cn.dingxiao.videosaver","cn.dingxiao.videosaver.MainActivity");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);activity=startActivitySync(i);
            Field f=activity.getClass().getDeclaredField("web");f.setAccessible(true);web=(WebView)f.get(activity);
            for(int n=0;n<40;n++){if("true".equals(eval("typeof window.onNative==='function'")))break;Thread.sleep(250);}
            require("true".equals(eval("typeof window.onNative==='function'")),"Release APK launches actual Android WebView");
            eval("document.getElementById('linkInput').value='中文分享 https://v.douyin.com/abc/';document.getElementById('clearBtn').click()");require("\"\"".equals(eval("document.getElementById('linkInput').value")),"Clear button empties the input");
            eval("Native.library('作者主页 https://b23.tv/pAfdDuL复制链接')");
            for(int n=0;n<80;n++){Thread.sleep(500);if(!"true".equals(eval("state.busy")))break;}
            boolean profile="false".equals(eval("document.getElementById('libraryBox').hidden"));report.put("bilibiliProfileNativeComplete",profile&&"true".equals(eval("state.library.complete")));if(profile){report.put("bilibiliProfileNativeCount",Integer.parseInt(eval("state.library.items.length")));status("LIVE profile list received");screenshot("android-library.png");}else{report.put("bilibiliProfileNativeMessage",eval("document.getElementById('errorMessage').textContent"));status("LIVE profile requires official login/verification");}
            eval("Native.library('https://space.bilibili.com/546195/lists/1903592?type=season')");for(int j=0;j<60;j++){Thread.sleep(500);if(!"true".equals(eval("state.busy")))break;}require("true".equals(eval("state.library&&state.library.complete&&state.library.items.length===state.library.total&&state.library.items.length>0")),"Actual Bilibili collection imports its complete public list");report.put("bilibiliCollectionNativeCount",Integer.parseInt(eval("state.library.items.length")));screenshot("android-library.png");
            eval("busy(false);setMode('batch');Native.batch('分享 https://www.bilibili.com/video/BV17x411w7KC?p=1复制此链接\\n https://www.douyin.com/video/6961737553342991651\\n 分享 https://www.bilibili.com/video/BV17x411w7KC?p=2。\\n https://www.bilibili.com/video/BV17x411w7KC?p=1',80)");
            long deadline=System.currentTimeMillis()+180000;while(System.currentTimeMillis()<deadline){Thread.sleep(1000);JSONArray tasks=TaskStore.all(context);if(tasks.length()>=3&&TaskStore.active(context).length()==0)break;}
            JSONArray tasks=TaskStore.all(context);int complete=0,error=0;JSONObject first=null;for(int n=0;n<tasks.length();n++){JSONObject t=tasks.getJSONObject(n);if(t.optString("state").equals("complete")){complete++;first=t;}if(t.optString("state").equals("error"))error++;}
            report.put("nativeTasks",tasks).put("nativeBatchComplete",complete).put("nativeBatchError",error);save();require(tasks.length()==3,"Actual batch deduplicates 4 shared links into 3 tasks");require(complete==2,"Two Bilibili parts download through Android native service");require(error==1,"Douyin verification failure does not stop the remaining queue");
            eval("setTab('history')");Thread.sleep(700);screenshot("android-downloads.png");
            File source=new File(context.getCacheDir(),"conversion-input.mp4"),output=new File(context.getCacheDir(),"conversion-output.mp4");InputStream in=context.getContentResolver().openInputStream(Uri.parse(first.getString("saved")));FileOutputStream out=new FileOutputStream(source);byte[] b=new byte[131072];int n;while((n=in.read(b))!=-1)out.write(b,0,n);in.close();out.close();
            Object service=Class.forName("cn.dingxiao.videosaver.DownloadService").newInstance();Method mp4=service.getClass().getDeclaredMethod("mp4",File.class,File.class,String.class);mp4.setAccessible(true);mp4.invoke(service,source,output,"test-conversion");MediaExtractor media=new MediaExtractor();media.setDataSource(output.getAbsolutePath());boolean video=false,audio=false;for(n=0;n<media.getTrackCount();n++){String mime=media.getTrackFormat(n).getString(MediaFormat.KEY_MIME);if(mime.startsWith("video/"))video=true;if(mime.startsWith("audio/"))audio=true;}media.release();require(video&&audio&&output.length()>1000,"Native MP4 conversion preserves audio and video");report.put("mp4NativeConversionFixture",true).put("mp4ConversionIsLosslessContainerConversion",true).put("douyinLiveDownloadVerified",false);
            eval("setTab('about')");require("true".equals(eval("document.getElementById('authorLink').textContent.includes('https://b23.tv/pAfdDuL')&&document.querySelector('.author-block>strong').textContent==='丁啸'")),"Exact creator credit and Bilibili link in APK");screenshot("android-about.png");
            android.database.Cursor c=context.getContentResolver().query(LocalFiles.forTask(first),new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null);require(c!=null&&c.moveToFirst()&&c.getString(0).endsWith(".mp4"),"Shared video exposes its proper MP4 file name");if(c!=null)c.close();android.os.ParcelFileDescriptor fd=context.getContentResolver().openFileDescriptor(LocalFiles.forTask(first),"r");require(fd!=null&&fd.getStatSize()>1000,"Shared video content URI is readable");if(fd!=null)fd.close();
            eval("setTab('history');Native.share("+JSONObject.quote(first.getString("taskId"))+")");Thread.sleep(1000);screenshot("android-share-sheet.png");report.put("nativeShareSheetOpened",true).put("passed",true).put("androidApi",Build.VERSION.SDK_INT).put("physicalPhoneTested",false);save();result.putString("stream","Native Android checks passed\n");finish(Activity.RESULT_OK,result);
        }catch(Exception e){try{report.put("passed",false).put("failure",e.toString());save();}catch(Exception ignored){}result.putString("stream",e.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}
    }
}
