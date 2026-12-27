package cn.dingxiao.videosaver;
import org.json.*;
import java.nio.file.*;

public final class LibraryCheck {
    private static JSONObject video(int i)throws Exception{return new JSONObject().put("bvid",String.format("BV%010d",i)).put("title","视频 "+i).put("author","测试作者");}
    private static Resolver.Transport fake(final boolean failSecond){return new Resolver.Transport(){public String resolve(String u){return u;}public String get(String url,String a,String ref)throws Exception{
        if(url.contains("/nav"))return new JSONObject().put("code",-101).put("data",new JSONObject().put("wbi_img",new JSONObject().put("img_url","https://i.test/0123456789abcdef0123456789abcdef.png").put("sub_url","https://i.test/abcdef0123456789abcdef0123456789.png"))).toString();
        boolean second=url.contains("pn=2");if(second&&failSecond)throw new Exception("network interrupted on second page");JSONArray v=new JSONArray();for(int i=second?30:0;i<(second?31:30);i++)v.put(video(i));return new JSONObject().put("code",0).put("data",new JSONObject().put("page",new JSONObject().put("count",31)).put("list",new JSONObject().put("vlist",v))).toString();
    }};}
    public static void main(String[] args)throws Exception{
        JSONObject full=new Library(fake(false)).load("https://space.bilibili.com/99",null);if(!full.getBoolean("complete")||full.getJSONArray("items").length()!=31)throw new Exception("Pagination failed");System.out.println("PASS all 31 items across two pages");
        JSONObject partial=new Library(fake(true)).load("https://space.bilibili.com/99",null);if(partial.getBoolean("complete")||partial.getJSONArray("items").length()!=30)throw new Exception("Partial falsely marked complete");System.out.println("PASS partial enumeration is explicitly incomplete");
        JSONObject report=new JSONObject().put("paginationFixturePassed",true).put("partialFailureFixturePassed",true);Files.createDirectories(Paths.get("qa"));
        if(args.length>0&&args[0].equals("live")){try{JSONObject live=new Library(new Http(null)).load("https://b23.tv/pAfdDuL",null);if(!live.getBoolean("complete")||live.getJSONArray("items").length()!=live.getInt("total"))throw new Exception("Live profile incomplete");Files.write(Paths.get("qa/bilibili-profile-live.json"),live.toString(2).getBytes("UTF-8"));report.put("liveBilibiliProfile",true).put("liveCount",live.getJSONArray("items").length());System.out.println("PASS LIVE Bilibili profile full count="+live.getJSONArray("items").length());}catch(Resolver.Problem e){report.put("liveBilibiliProfile",false).put("profileNeedsVerification",true).put("profileMessage",e.getMessage());System.out.println("LIVE profile requires official verification");}
            JSONObject collection=new Library(new Http(null)).load("https://space.bilibili.com/546195/lists/1903592?type=season",null);if(!collection.getBoolean("complete")||collection.getJSONArray("items").length()!=collection.getInt("total"))throw new Exception("Collection enumeration incomplete");Files.write(Paths.get("qa/bilibili-collection-live.json"),collection.toString(2).getBytes("UTF-8"));report.put("liveBilibiliCollection",true).put("liveCollectionCount",collection.getJSONArray("items").length());System.out.println("PASS LIVE collection count="+collection.getJSONArray("items").length());}
        report.put("douyinFullProfileLiveVerified",false);Files.write(Paths.get("qa/library-validation.json"),report.toString(2).getBytes("UTF-8"));
    }
}
