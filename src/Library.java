package cn.dingxiao.videosaver;

import org.json.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;

/** Enumerates public lists. A partial enumeration is never marked complete. */
public final class Library {
    public interface Progress {void update(JSONObject status);}
    private final Resolver.Transport http;
    private final LinkedHashMap<String,JSONObject> items=new LinkedHashMap<String,JSONObject>();
    private String source="",title="视频列表",platform="bilibili",mixin="";
    private int total=0;
    private volatile boolean canceled=false;
    private static final int[] MIX={46,47,18,2,53,8,23,32,15,50,10,31,58,3,45,35,27,43,5,49,33,9,42,19,29,28,14,39,12,38,41,13,37,48,7,16,24,55,40,61,26,17,0,1,60,51,30,4,22,25,54,21,56,59,6,63,57,62,11,36,20,34,44,52};
    public Library(Resolver.Transport h){http=h;}
    public void cancel(){canceled=true;}
    private void check()throws Exception{if(canceled||Thread.currentThread().isInterrupted())throw new Exception("已停止读取列表");}
    private static String match(String p,String s){Matcher m=Pattern.compile(p,Pattern.CASE_INSENSITIVE).matcher(s);return m.find()?m.group(1):"";}
    private static JSONObject obj(JSONObject p,String k){JSONObject o=p.optJSONObject(k);return o==null?new JSONObject():o;}
    private static JSONArray arr(JSONObject p,String k){JSONArray a=p.optJSONArray(k);return a==null?new JSONArray():a;}
    private static Map<String,String> query(String u)throws Exception{Map<String,String> q=new HashMap<String,String>();String raw=new URI(u).getRawQuery();if(raw!=null)for(String pair:raw.split("&")){String[] x=pair.split("=",2);q.put(URLDecoder.decode(x[0],"UTF-8"),x.length>1?URLDecoder.decode(x[1],"UTF-8"):"");}return q;}
    private JSONObject api(String path)throws Exception{check();JSONObject r=new JSONObject(http.get("https://api.bilibili.com"+path,Resolver.DESKTOP,source));if(r.optInt("code",-1)!=0)throw new Resolver.Problem("B 站列表读取受限（"+r.optInt("code")+"），请登录后重试。","login",source,"bilibili");return obj(r,"data");}
    private String sign(Map<String,String> params)throws Exception {
        if(mixin.isEmpty()){JSONObject nav=obj(new JSONObject(http.get("https://api.bilibili.com/x/web-interface/nav",Resolver.DESKTOP,source)),"data"),wbi=obj(nav,"wbi_img");String a=wbi.getString("img_url"),b=wbi.getString("sub_url");String raw=a.substring(a.lastIndexOf('/')+1,a.lastIndexOf('.'))+b.substring(b.lastIndexOf('/')+1,b.lastIndexOf('.'));StringBuilder k=new StringBuilder();for(int i:MIX)k.append(raw.charAt(i));mixin=k.substring(0,32);}
        TreeMap<String,String> sorted=new TreeMap<String,String>(params);sorted.put("wts",String.valueOf(System.currentTimeMillis()/1000));StringBuilder out=new StringBuilder();
        for(Map.Entry<String,String> e:sorted.entrySet()){if(out.length()>0)out.append('&');out.append(URLEncoder.encode(e.getKey(),"UTF-8")).append('=').append(URLEncoder.encode(e.getValue().replaceAll("[!'()*]",""),"UTF-8").replace("+","%20"));}
        byte[] digest=MessageDigest.getInstance("MD5").digest((out.toString()+mixin).getBytes("UTF-8"));StringBuilder hex=new StringBuilder();for(byte b:digest)hex.append(String.format(Locale.US,"%02x",b&255));return out+"&w_rid="+hex;
    }
    private void addBili(JSONObject v)throws Exception{String id=v.optString("bvid");if(id.isEmpty())id=obj(v,"arc").optString("bvid");if(id.isEmpty())return;JSONObject owner=obj(v,"owner");String cover=v.optString("pic",v.optString("cover"));items.put(id,new JSONObject().put("id",id).put("title",v.optString("title",id)).put("url","https://www.bilibili.com/video/"+id).put("cover",Resolver.https(cover)).put("creator",v.optString("author",owner.optString("name"))).put("platform","bilibili"));}
    private void progress(Progress p,int page)throws Exception{if(p!=null)p.update(new JSONObject().put("count",items.size()).put("total",total).put("page",page).put("title",title));}
    private JSONObject result(boolean complete,String message)throws Exception {JSONArray a=new JSONArray();for(JSONObject i:items.values())a.put(i);return new JSONObject().put("title",title).put("source",source).put("platform",platform).put("items",a).put("total",total).put("complete",complete).put("message",message);}
    public JSONObject load(String input,Progress callback)throws Exception {
        source=Resolver.shareUrl(input);String host=new URI(source).getHost();if(host.endsWith("b23.tv")||host.equals("v.douyin.com"))source=http.resolve(source);
        if(!Resolver.allowedPage(source))throw new Exception("分享链接没有指向支持的平台");host=new URI(source).getHost();
        String mobileMid=match("^/space/(\\d+)",new URI(source).getPath());if(host.endsWith("bilibili.com")&&!mobileMid.isEmpty()){source="https://space.bilibili.com/"+mobileMid;host="space.bilibili.com";}
        if(host.endsWith("douyin.com")){platform="douyin";Map<String,String> dq=query(source);String mix=dq.get("mix_id");if(mix!=null&&mix.matches("\\d+"))source="https://www.douyin.com/collection/"+mix;throw new Resolver.Problem("抖音主页和合集需要在官方网页读取。完成验证后点击「读取全部」。","library",source,"douyin");}
        Map<String,String> q=query(source);String path=new URI(source).getPath();String mid=match("^/(\\d+)",path),sid=match("/lists/(\\d+)",path);String type=q.get("type");
        if(sid.isEmpty()&&path.contains("collectiondetail")){sid=q.get("sid");type="season";}
        if(sid.isEmpty()&&path.contains("seriesdetail")){sid=q.get("sid");type="series";}
        if(q.containsKey("business_id")){sid=q.get("business_id");type="space_collection".equals(q.get("business"))?"season":"series";}
        if(path.contains("/list/")&&q.containsKey("sid")){sid=q.get("sid");type="season";}
        if(sid==null)sid="";
        if(sid.isEmpty()&&path.contains("/video/")){
            String bv=match("(BV[0-9a-zA-Z]{10})",source);if(bv.isEmpty())throw new Exception("请使用合集页面或 BV 视频链接");
            JSONObject v=api("/x/web-interface/view?bvid="+bv),season=obj(v,"ugc_season");if(season.length()==0)throw new Exception("此视频没有公开合集，请粘贴 UP 主主页或具体合集链接");
            sid=String.valueOf(season.getLong("id"));mid=String.valueOf(season.optLong("mid",obj(v,"owner").optLong("mid")));type="season";title=season.optString("title","B 站合集");
        }
        try {
            if(!sid.isEmpty()) {
                if("series".equals(type))series(mid,sid,callback);else season(mid,sid,callback);
            }else if(!mid.isEmpty()&&host.startsWith("space.")&&!path.contains("/lists")&&!path.contains("favlist")){uploader(mid,callback);}
            else throw new Exception("请粘贴 UP 主主页、具体合集链接，或合集中的一个 BV 视频链接");
            return result(true,items.isEmpty()?"当前列表没有公开可读取的视频":"列表已读取完成");
        } catch(Exception e) {if(items.isEmpty())throw e;return result(false,"读取尚未完成："+e.getMessage());}
    }
    private void uploader(String mid,Progress cb)throws Exception {
        title="UP 主 "+mid+" 的投稿";int pn=1;
        while(true){check();Map<String,String> q=new HashMap<String,String>();q.put("mid",mid);q.put("pn",String.valueOf(pn));q.put("ps","30");q.put("order","pubdate");q.put("platform","web");q.put("web_location","1550101");
            JSONObject data=api("/x/space/wbi/arc/search?"+sign(q));JSONObject page=obj(data,"page");total=page.optInt("count",total);JSONArray a=arr(obj(data,"list"),"vlist");int before=items.size();
            for(int i=0;i<a.length();i++){JSONObject v=a.getJSONObject(i);addBili(v);if(pn==1&&i==0&&!v.optString("author").isEmpty())title=v.optString("author")+" 的投稿";}
            progress(cb,pn);if(a.length()==0){if(total>items.size())throw new Exception("平台在列表结束前返回空页");break;}
            if(total>0&&items.size()>=total)break;if(items.size()==before)throw new Exception("分页没有返回新视频，请稍后重新读取");if(pn++>=10000)throw new Exception("列表过大，已保留读取的条目");
        }
    }
    private void season(String mid,String sid,Progress cb)throws Exception {
        if(mid.isEmpty())throw new Exception("此合集链接缺少 UP 主编号，请使用空间中的完整合集链接");int pn=1;title="B 站合集 "+sid;
        while(true){JSONObject d=api("/x/polymer/web-space/seasons_archives_list?mid="+mid+"&season_id="+sid+"&sort_reverse=false&page_num="+pn+"&page_size=30");JSONObject meta=obj(d,"meta");if(!meta.optString("name").isEmpty())title=meta.optString("name");total=obj(d,"page").optInt("total",meta.optInt("total",total));JSONArray a=arr(d,"archives");int before=items.size();for(int i=0;i<a.length();i++)addBili(a.getJSONObject(i));progress(cb,pn);
            if(total>0&&items.size()>=total)break;if(a.length()<30){if(total>items.size())throw new Exception("合集返回的条目少于公布总数");break;}if(before==items.size())throw new Exception("合集分页没有返回新内容");if(pn++>=10000)throw new Exception("列表过大");}
    }
    private void series(String mid,String sid,Progress cb)throws Exception {
        JSONObject meta=obj(api("/x/series/series?series_id="+sid),"meta");if(mid.isEmpty())mid=String.valueOf(meta.getLong("mid"));title=meta.optString("name","B 站列表 "+sid);total=meta.optInt("total");int pn=1;
        while(true){JSONObject d=api("/x/series/archives?mid="+mid+"&series_id="+sid+"&only_normal=true&sort=desc&pn="+pn+"&ps=30");total=obj(d,"page").optInt("total",total);JSONArray a=arr(d,"archives");int before=items.size();for(int i=0;i<a.length();i++)addBili(a.getJSONObject(i));progress(cb,pn);if(total>0&&items.size()>=total)break;if(a.length()<30){if(total>items.size())throw new Exception("列表返回条目不足");break;}if(before==items.size())throw new Exception("列表分页没有新内容");if(pn++>=10000)throw new Exception("列表过大");}
    }
    public static JSONArray douyinItems(JSONObject response,String source)throws Exception {
        JSONArray out=new JSONArray(),list=arr(response,"aweme_list");if(list.length()==0)list=arr(obj(response,"data"),"aweme_list");
        for(int i=0;i<list.length();i++){JSONObject d=list.optJSONObject(i);if(d==null||obj(d,"video").length()==0)continue;String id=d.optString("aweme_id");if(id.isEmpty())continue;JSONObject r;try{r=Resolver.fromDouyinDetail(d,"https://www.douyin.com/video/"+id);}catch(Exception e){continue;}
            out.put(new JSONObject().put("id",id).put("title",r.optString("title")).put("url",r.optString("url")).put("cover",r.optString("cover")).put("creator",r.optString("creator")).put("platform","douyin").put("resolved",r));}
        return out;
    }
}
