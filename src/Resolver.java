package cn.dingxiao.videosaver;

import org.json.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

/** Public playback sources only. No third party parsing service or embedded credentials. */
public final class Resolver {
    public static final String DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36";
    public static final String MOBILE = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1";
    public interface Transport { String get(String url, String agent, String referer) throws Exception; String resolve(String url) throws Exception; }
    public static class Problem extends Exception {
        public final String action, url, platform;
        public Problem(String message, String action, String url, String platform) { super(message); this.action=action;this.url=url;this.platform=platform; }
    }
    private final Transport http;
    public Resolver(Transport transport) { http=transport; }
    private static String match(String pattern, String input) { Matcher m=Pattern.compile(pattern,Pattern.CASE_INSENSITIVE).matcher(input);return m.find()?m.group(1):""; }
    public static boolean allowedPage(String url) {
        try { URI u=new URI(url);String h=u.getHost();return ("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))&&h!=null&&(h.equals("b23.tv")||h.endsWith(".b23.tv")||h.equals("bilibili.com")||h.endsWith(".bilibili.com")||h.equals("douyin.com")||h.endsWith(".douyin.com")||h.equals("iesdouyin.com")||h.endsWith(".iesdouyin.com")); } catch(Exception e){return false;}
    }
    public static String shareUrl(String text) throws Exception {
        LinkedHashSet<String> found=extractUrls(text);if(!found.isEmpty())return found.iterator().next();
        String bv=match("(BV[0-9a-zA-Z]{10})",text);if(!bv.isEmpty())return "https://www.bilibili.com/video/"+bv;
        String av=match("(?:^|\\s)av(\\d+)",text);if(!av.isEmpty())return "https://www.bilibili.com/video/av"+av;
        throw new Exception("没有找到视频链接，请复制完整的分享文字后重试");
    }
    private static LinkedHashSet<String> extractUrls(String text){LinkedHashSet<String> urls=new LinkedHashSet<String>();Matcher m=Pattern.compile("https?://[a-zA-Z0-9_~:/?#\\[\\]@!$&'()*+,;=%.-]+",Pattern.CASE_INSENSITIVE).matcher(text);while(m.find()){String u=m.group().replaceAll("[.,;:!?')]+$","");if(allowedPage(u))urls.add(https(u));}return urls;}
    public static JSONArray shareUrls(String text)throws Exception {
        LinkedHashSet<String> urls=extractUrls(text);
        if(urls.isEmpty()){Matcher b=Pattern.compile("BV[0-9a-zA-Z]{10}").matcher(text);while(b.find())urls.add("https://www.bilibili.com/video/"+b.group());}
        if(urls.isEmpty())throw new Exception("没有找到 B 站或抖音链接，请每行粘贴一条分享链接");
        if(urls.size()>100)throw new Exception("一次最多添加 100 条链接；主页或合集请使用「主页 / 合集」读取全部列表");
        JSONArray out=new JSONArray();for(String u:urls)out.put(u);return out;
    }
    public static String https(String u) {return u.startsWith("http://")?"https://"+u.substring(7):u.startsWith("//")?"https:"+u:u;}
    private static String enc(String s)throws Exception{return URLEncoder.encode(s,"UTF-8");}
    private static JSONObject obj(JSONObject p,String k){JSONObject v=p.optJSONObject(k);return v==null?new JSONObject():v;}
    private static JSONArray arr(JSONObject p,String k){JSONArray v=p.optJSONArray(k);return v==null?new JSONArray():v;}
    public JSONObject parse(String input, int quality, int page) throws Exception {
        String u=shareUrl(input);String h=new URI(u).getHost();
        if(h.endsWith("b23.tv")||h.equals("v.douyin.com")) { u=http.resolve(u);if(!allowedPage(u))throw new Exception("分享链接没有跳转到受支持的视频页面"); }
        h=new URI(u).getHost();return h.endsWith("bilibili.com")?bilibili(u,quality,page):douyin(u);
    }
    private JSONObject biliGet(String url,String ref)throws Exception {
        JSONObject v=new JSONObject(http.get(url,DESKTOP,ref));int code=v.optInt("code",-1);
        if(code!=0) { String message=v.optString("message");if(code==-404||code==62002)throw new Exception("视频不存在，或已被删除");throw new Problem("B 站暂时无法提供该视频（"+code+"）："+message,"login",ref,"bilibili"); }
        return obj(v,"data");
    }
    private JSONObject bilibili(String u,int quality,int selectedPage)throws Exception {
        String bvid=match("(BV[0-9a-zA-Z]{10})",u),aid=match("/av(\\d+)",u);
        if(bvid.isEmpty()&&aid.isEmpty())throw new Problem("这是 B 站主页或列表链接，可切换到「主页 / 合集」批量读取视频。","library",u,"bilibili");
        String key=bvid.isEmpty()?"aid="+aid:"bvid="+bvid;
        JSONObject meta=biliGet("https://api.bilibili.com/x/web-interface/view?"+key,u);
        JSONObject rights=obj(meta,"rights");
        if(rights.optInt("pay")==1||rights.optInt("ugc_pay")==1||meta.optBoolean("is_upower_exclusive"))throw new Exception("此视频属于付费或专享内容，暂不支持下载");
        JSONArray pages=arr(meta,"pages");int p=selectedPage;
        if(p<=0){String q=match("[?&]p=(\\d+)",u);p=q.isEmpty()?1:Integer.parseInt(q);}
        p=Math.max(1,Math.min(p,Math.max(1,pages.length())));
        long cid=pages.length()>0?pages.getJSONObject(p-1).getLong("cid"):meta.getLong("cid");
        String ref="https://www.bilibili.com/video/"+meta.getString("bvid")+"?p="+p;
        String base="https://api.bilibili.com/x/player/playurl?bvid="+meta.getString("bvid")+"&cid="+cid+"&qn="+quality+"&fnval=1&platform=html5&high_quality=1";
        JSONObject play=biliGet(base,ref);JSONArray durl=arr(play,"durl");
        JSONArray sources=new JSONArray();String audio="";long size=0;String type="mp4";
        if(durl.length()==1&&play.optString("format").contains("mp4")) {
            JSONObject d=durl.getJSONObject(0);sources.put(https(d.getString("url")));JSONArray backups=arr(d,"backup_url");for(int i=0;i<backups.length();i++)sources.put(https(backups.getString(i)));size=d.optLong("size");
        } else {
            play=biliGet(base.replace("fnval=1&platform=html5","fnval=4048&fourk=1"),ref);
            JSONObject dash=obj(play,"dash");JSONArray videos=arr(dash,"video"),audios=arr(dash,"audio");JSONObject best=null;
            for(int i=0;i<videos.length();i++){JSONObject v=videos.getJSONObject(i);if(!v.optString("codecs").startsWith("avc"))continue;if(best==null||v.optInt("id")<=quality&&v.optInt("id")>best.optInt("id")||best.optInt("id")>quality&&v.optInt("id")<best.optInt("id"))best=v;}
            if(best==null)throw new Problem("暂时没有可保存的 MP4 视频，请登录 B 站后重试","login",ref,"bilibili");
            sources.put(https(best.optString("baseUrl",best.optString("base_url"))));JSONArray backups=arr(best,"backupUrl");if(backups.length()==0)backups=arr(best,"backup_url");for(int i=0;i<backups.length();i++)sources.put(https(backups.getString(i)));
            JSONObject a=null;for(int i=0;i<audios.length();i++){JSONObject c=audios.getJSONObject(i);if(c.optString("codecs").startsWith("mp4a")&&(a==null||c.optLong("bandwidth")>a.optLong("bandwidth")))a=c;}
            if(a!=null)audio=https(a.optString("baseUrl",a.optString("base_url"))); else throw new Exception("没有找到兼容的音轨，无法保存有声视频");
            type="dash";play.put("quality",best.optInt("id"));
        }
        String title=meta.getString("title");if(pages.length()>1)title+=" - P"+p+" "+pages.getJSONObject(p-1).optString("part");
        return new JSONObject().put("id",meta.getString("bvid")+"_p"+p).put("platform","bilibili").put("title",title).put("creator",obj(meta,"owner").optString("name")).put("cover",https(meta.optString("pic"))).put("url",ref).put("referer",ref).put("sources",sources).put("audio",audio).put("type",type).put("bytes",size).put("quality",qualityName(play.optInt("quality"))).put("duration",play.optLong("timelength")/1000).put("pages",pages).put("page",p).put("agent",DESKTOP);
    }
    public static String qualityName(int q){if(q>=120)return "4K";if(q>=116)return "1080P 60帧";if(q>=112)return "1080P 高码率";if(q>=80)return "1080P";if(q>=64)return "720P";if(q>=32)return "480P";return "360P";}
    private JSONObject douyin(String u)throws Exception {
        String id=match("/(?:video|note|slides)/(\\d+)",u);if(id.isEmpty())id=match("[?&](?:modal_id|vid|aweme_id|item_id)=(\\d+)",u);
        if(id.isEmpty())throw new Problem("这是抖音主页或列表链接，可切换到「主页 / 合集」读取视频。","library",u,"douyin");
        String kind=match("/(video|note|slides)/"+id+"(?:[/?#]|$)",u);if(kind.isEmpty())kind="video";
        String canonical="https://www.douyin.com/"+kind+"/"+id;
        String share="https://www.iesdouyin.com/share/video/"+id+"/?from_ssr=1";
        try {JSONObject found=fromPage(http.get(share,MOBILE,share),id);if(found!=null)return fromDouyinDetail(found,canonical);}catch(Exception ignored){}
        try {JSONObject d=new JSONObject(http.get("https://www.douyin.com/aweme/v1/web/aweme/detail/?aweme_id="+id,DESKTOP,canonical));JSONObject v=d.optJSONObject("aweme_detail");if(v!=null)return fromDouyinDetail(v,canonical);}catch(Exception ignored){}
        throw new Problem("抖音需要网页验证。打开视频，完成验证或登录后，点击「提取此视频」。","verify",canonical,"douyin");
    }
    public static JSONObject fromPage(String html,String wanted) {
        for(String name:new String[]{"_ROUTER_DATA","_SSR_DATA","__NEXT_DATA__","RENDER_DATA"}) {
            try {
                String raw="";
                if(name.equals("RENDER_DATA")||name.equals("__NEXT_DATA__"))raw=match("<script[^>]*id=[\"']"+name+"[\"'][^>]*>([\\s\\S]*?)</script>",html);
                else {int pos=html.indexOf("window."+name);if(pos<0)pos=html.indexOf(name+" =");if(pos>=0){int start=html.indexOf('{',pos);if(start>=0)raw=balanced(html,start);}}
                if(raw.isEmpty())continue;if(name.equals("RENDER_DATA"))raw=URLDecoder.decode(raw,"UTF-8");
                JSONObject found=findDetail(new JSONObject(raw),wanted,0);if(found!=null)return found;
            }catch(Exception ignored){}
        }return null;
    }
    private static String balanced(String s,int start){int depth=0;boolean quote=false,escape=false;for(int i=start;i<s.length();i++){char c=s.charAt(i);if(quote){if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quote=false;}else if(c=='"')quote=true;else if(c=='{')depth++;else if(c=='}'&&--depth==0)return s.substring(start,i+1);}return "";}
    public static JSONObject findDetail(Object node,String wanted,int depth) throws Exception {
        if(depth>24)return null;
        if(node instanceof JSONObject){JSONObject o=(JSONObject)node;
            String id=o.optString("aweme_id",o.optString("awemeId",o.optString("id")));
            if((o.optJSONObject("video")!=null||hasImages(o))&&(!id.isEmpty()&&(wanted.isEmpty()||id.equals(wanted))))return o;
            Iterator<String> it=o.keys();while(it.hasNext()){JSONObject v=findDetail(o.opt(it.next()),wanted,depth+1);if(v!=null)return v;}
        } else if(node instanceof JSONArray){JSONArray a=(JSONArray)node;for(int i=0;i<a.length();i++){JSONObject v=findDetail(a.opt(i),wanted,depth+1);if(v!=null)return v;}}
        return null;
    }
    private static String first(JSONObject o){JSONArray a=arr(o,"url_list");if(a.length()==0)a=arr(o,"urlList");return a.length()>0?https(a.optString(0)):o.optString("url");}
    public static JSONObject fromDouyinDetail(JSONObject d,String canonical)throws Exception {
        String id=d.optString("aweme_id",d.optString("awemeId",d.optString("id")));
        JSONArray imageList=arr(obj(d,"image_post_info"),"images");if(imageList.length()==0)imageList=arr(d,"images");
        if(imageList.length()>0){
            if(imageList.length()>100)throw new Exception("这个图集超过 100 张图片，请分批下载");
            JSONArray images=new JSONArray();LinkedHashSet<String> seen=new LinkedHashSet<String>();
            for(int i=0;i<imageList.length();i++){JSONObject image=imageList.optJSONObject(i);if(image==null)continue;String url=imageUrl(image);if(!url.isEmpty()&&seen.add(url))images.put(new JSONObject().put("url",url).put("index",images.length()+1));}
            if(images.length()>0){JSONObject author=obj(d,"author");String imageId=id.isEmpty()?match("/(?:video|note|slides)/(\\d+)",canonical):id;
                return new JSONObject().put("id",imageId).put("platform","douyin").put("mediaType","images").put("title",d.optString("desc","抖音图集 "+imageId)).put("creator",author.optString("nickname")).put("cover",images.getJSONObject(0).getString("url")).put("url",canonical).put("referer","https://www.douyin.com/").put("images",images).put("sources",new JSONArray()).put("audio","").put("type","images").put("bytes",0).put("quality","原图").put("duration",0).put("pages",new JSONArray()).put("page",1).put("agent",MOBILE);
            }
        }
        JSONObject v=obj(d,"video");if(v.length()==0)throw new Exception("这条内容不是可下载的视频");
        JSONObject addr=obj(v,"play_addr");if(addr.length()==0)addr=obj(v,"playAddr");
        JSONArray rates=arr(v,"bit_rate");JSONObject best=null;
        for(int i=0;i<rates.length();i++){JSONObject r=rates.getJSONObject(i);if(r.optInt("is_h265")==1)continue;JSONObject a=obj(r,"play_addr");if(first(a).isEmpty())continue;if(best==null||r.optInt("bit_rate")>best.optInt("bit_rate"))best=r;}
        if(best!=null)addr=obj(best,"play_addr");
        JSONArray raw=arr(addr,"url_list");if(raw.length()==0)raw=arr(addr,"urlList");if(raw.length()==0&&!first(addr).isEmpty())raw.put(first(addr));
        JSONArray sources=new JSONArray();for(int i=0;i<raw.length();i++){String url=https(raw.getString(i));if(url.contains("/playwm/"))url=url.replace("/playwm/","/play/");if(!url.isEmpty())sources.put(url);}
        if(sources.length()==0)throw new Exception("此视频没有公开播放地址，请在网页中重新播放后提取");
        JSONObject author=obj(d,"author");
        return new JSONObject().put("id",id).put("platform","douyin").put("title",d.optString("desc","抖音视频 "+id)).put("creator",author.optString("nickname")).put("cover",first(obj(v,"cover"))).put("url",canonical).put("referer","https://www.douyin.com/").put("sources",sources).put("audio","").put("type","mp4").put("bytes",addr.optLong("data_size",addr.optLong("dataSize"))).put("quality","原片").put("duration",v.optLong("duration")/1000).put("pages",new JSONArray()).put("page",1).put("agent",MOBILE);
    }
    private static boolean hasImages(JSONObject d){return arr(obj(d,"image_post_info"),"images").length()>0||arr(d,"images").length()>0;}
    private static String imageUrl(JSONObject image){
        String[] keys={"download_url_list","downloadUrlList","origin_image","originImage","image_url","imageUrl","display_image","displayImage","large_image","largeImage","url_list","urlList"};
        for(String key:keys){Object value=image.opt(key);String found=imageCandidate(value);if(!found.isEmpty())return found;}
        return "";
    }
    private static String imageCandidate(Object value){
        if(value instanceof String){String s=(String)value;return s.startsWith("http://")||s.startsWith("https://")||s.startsWith("//")?https(s):"";}
        if(value instanceof JSONArray){JSONArray a=(JSONArray)value;for(int i=0;i<a.length();i++){String s=imageCandidate(a.opt(i));if(!s.isEmpty())return s;}return "";}
        if(value instanceof JSONObject){JSONObject o=(JSONObject)value;String direct=o.optString("url");if(!direct.isEmpty())return imageCandidate(direct);String[] keys={"url_list","urlList","download_url_list","downloadUrlList","uri_list","uriList"};for(String key:keys){String s=imageCandidate(o.opt(key));if(!s.isEmpty())return s;}}
        return "";
    }
}
