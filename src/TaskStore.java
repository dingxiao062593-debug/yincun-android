package cn.dingxiao.videosaver;
import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import org.json.*;

/** Store each task separately so large batches do not rewrite every task on progress updates. */
public final class TaskStore {
    private static SQLiteDatabase database;
    private static SQLiteDatabase db(Context c){if(database==null){SQLiteOpenHelper h=new SQLiteOpenHelper(c.getApplicationContext(),"downloads.db",null,1){public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE tasks (id TEXT PRIMARY KEY, data TEXT NOT NULL, created INTEGER, phase TEXT, batch_id TEXT, video_id TEXT)");d.execSQL("CREATE INDEX queue_batch ON tasks(batch_id)");}public void onUpgrade(SQLiteDatabase d,int old,int next){}};database=h.getWritableDatabase();}return database;}
    private static JSONArray query(Context c,String where,String[] args,String limit){JSONArray out=new JSONArray();Cursor cur=db(c).query("tasks",new String[]{"data"},where,args,null,null,"created DESC, rowid DESC",limit);try{while(cur.moveToNext())try{out.put(new JSONObject(cur.getString(0)));}catch(Exception ignored){}}finally{cur.close();}return out;}
    public static synchronized JSONArray all(Context c){return query(c,null,null,null);}
    public static synchronized JSONArray batch(Context c,String batch){return query(c,"batch_id=? AND phase='queued'",new String[]{batch},null);}
    public static synchronized JSONArray active(Context c){return query(c,"phase IN ('queued','resolving','downloading','publishing')",null,null);}
    public static synchronized JSONObject history(Context c){JSONObject o=new JSONObject();try{o.put("tasks",query(c,null,null,"200"));JSONObject counts=new JSONObject();Cursor cur=db(c).rawQuery("SELECT phase,COUNT(*) FROM tasks GROUP BY phase",null);try{while(cur.moveToNext())counts.put(cur.getString(0),cur.getInt(1));}finally{cur.close();}o.put("counts",counts);}catch(Exception ignored){}return o;}
    public static synchronized boolean duplicate(Context c,String batch,String video,String except){Cursor cur=db(c).rawQuery("SELECT 1 FROM tasks WHERE batch_id=? AND video_id=? AND id<>? AND phase NOT IN ('error','canceled','skipped') LIMIT 1",new String[]{batch,video,except});try{return cur.moveToFirst();}finally{cur.close();}}
    public static synchronized JSONObject find(Context c,String id){JSONArray a=query(c,"id=?",new String[]{id},"1");return a.optJSONObject(0);}
    public static synchronized void save(Context c,JSONObject t){ContentValues v=new ContentValues();v.put("id",t.optString("taskId"));v.put("data",t.toString());v.put("created",t.optLong("createdAt"));v.put("phase",t.optString("state"));v.put("batch_id",t.optString("batchId"));v.put("video_id",t.optString("id"));db(c).insertWithOnConflict("tasks",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
    public static synchronized void saveBatch(Context c,JSONArray tasks){SQLiteDatabase d=db(c);d.beginTransaction();try{for(int i=0;i<tasks.length();i++){JSONObject t=tasks.optJSONObject(i);if(t!=null)save(c,t);}d.setTransactionSuccessful();}finally{d.endTransaction();}}
    public static synchronized void recover(Context c){JSONArray a=active(c);for(int i=0;i<a.length();i++){JSONObject t=a.optJSONObject(i);try{t.put("state","error").put("message","下载被系统中断，可重新加入队列");save(c,t);}catch(Exception ignored){}}}
}
