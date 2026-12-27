package cn.dingxiao.videosaver;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import java.io.*;

/** Read-only provider for the app's downloaded videos on Android 8/9. */
public final class LocalFiles extends ContentProvider {
    public boolean onCreate(){return true;}
    public static Uri uri(File f){return uri(f,false);}
    public static Uri uri(File f,boolean image){Uri.Builder b=new Uri.Builder().scheme("content").authority("cn.dingxiao.videosaver.files");if(image)b.appendPath("images");return b.appendPath(f.getName()).build();}
    public static Uri forTask(org.json.JSONObject t){return new Uri.Builder().scheme("content").authority("cn.dingxiao.videosaver.files").appendPath("saved").appendPath(t.optString("taskId")).appendPath(t.optString("fileName","视频.mp4")).build();}
    private org.json.JSONObject task(Uri u){java.util.List<String> p=u.getPathSegments();return p.size()>=2&&p.get(0).equals("saved")?TaskStore.find(getContext(),p.get(1)):null;}
    private File file(Uri uri)throws FileNotFoundException{try{java.util.List<String> parts=uri.getPathSegments();boolean image=parts.size()>1&&parts.get(0).equals("images");String name=uri.getLastPathSegment();File dir=getContext().getExternalFilesDir(image?Environment.DIRECTORY_PICTURES:Environment.DIRECTORY_MOVIES);if(dir==null||name==null)throw new IOException();File f=new File(dir,name);if(!f.getCanonicalFile().getParentFile().equals(dir.getCanonicalFile()))throw new IOException();return f;}catch(Exception e){throw new FileNotFoundException();}}
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new FileNotFoundException("只读文件");org.json.JSONObject t=task(uri);if(t!=null){if(!t.optString("state").equals("complete"))throw new FileNotFoundException();long token=Binder.clearCallingIdentity();try{ParcelFileDescriptor d=getContext().getContentResolver().openFileDescriptor(Uri.parse(t.optString("saved")),"r");if(d==null)throw new FileNotFoundException();return d;}finally{Binder.restoreCallingIdentity(token);}}return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY);}
    public Cursor query(Uri u,String[] projection,String selection,String[] args,String order){try{org.json.JSONObject t=task(u);File f=t==null?file(u):null;String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor c=new MatrixCursor(cols);Object[] row=new Object[cols.length];for(int i=0;i<cols.length;i++){if(cols[i].equals(OpenableColumns.DISPLAY_NAME))row[i]=t==null?f.getName():t.optString("fileName");else if(cols[i].equals(OpenableColumns.SIZE))row[i]=t==null?f.length():t.optLong("bytes");}c.addRow(row);return c;}catch(Exception e){return null;}}
    public String getType(Uri uri){org.json.JSONObject t=task(uri);if(t!=null&&"images".equals(t.optString("mediaType"))){String n=t.optString("fileName").toLowerCase(java.util.Locale.US);if(n.endsWith(".png"))return "image/png";if(n.endsWith(".webp"))return "image/webp";if(n.endsWith(".gif"))return "image/gif";if(n.endsWith(".avif"))return "image/avif";return "image/jpeg";}if(uri.getPathSegments().size()>1&&uri.getPathSegments().get(0).equals("images")){String n=uri.getLastPathSegment().toLowerCase(java.util.Locale.US);if(n.endsWith(".png"))return "image/png";if(n.endsWith(".webp"))return "image/webp";if(n.endsWith(".gif"))return "image/gif";if(n.endsWith(".avif"))return "image/avif";return "image/jpeg";}return "video/mp4";}
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
