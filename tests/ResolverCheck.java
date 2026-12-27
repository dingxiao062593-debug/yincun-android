package cn.dingxiao.videosaver;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class ResolverCheck {
    static Path root=Paths.get(System.getProperty("user.dir"));
    static int count;
    static void check(boolean ok,String note)throws Exception{if(!ok)throw new Exception(note);count++;System.out.println("PASS "+note);}
    static JSONObject fixture(String name)throws Exception{return new JSONObject(new String(Files.readAllBytes(root.resolve("research/"+name)),"UTF-8"));}
    public static void main(String[] args)throws Exception{
        check(Resolver.shareUrl("1.23 打开抖音 https://v.douyin.com/abc123/ 复制此链接").equals("https://v.douyin.com/abc123/"),"Chinese share text");
        check(Resolver.shareUrl("BV17x411w7KC").endsWith("BV17x411w7KC"),"Bare BVID");
        check(!Resolver.allowedPage("https://www.douyin.com.evil.test/video/1"),"Reject impersonating host");
        check(!Resolver.allowedPage("file:///etc/passwd"),"Reject local files");
        check(Resolver.shareUrl("https://b23.tv/pAfdDuL。 ").equals("https://b23.tv/pAfdDuL"),"Strip punctuation");
        check(Resolver.shareUrl("0.32 长按复制 https://other.test/link 看这里 https://v.douyin.com/abc123/复制此链接打开App").equals("https://v.douyin.com/abc123/"),"Ignore unrelated URL and directly adjacent Chinese text");
        check(Resolver.shareUrls("看这里https://b23.tv/abc/，描述https://b23.tv/abc/\n分享 https://www.bilibili.com/video/BV17x411w7KC。").length()==2,"Batch extraction with deduplication");
        JSONObject detail=new JSONObject().put("aweme_id","1234567890123456789").put("desc","有引号 } 的标题").put("author",new JSONObject().put("nickname","测试作者")).put("video",new JSONObject().put("play_addr",new JSONObject().put("url_list",new JSONArray().put("https://aweme.snssdk.com/aweme/v1/playwm/?video_id=abc"))).put("download_addr",new JSONObject().put("url_list",new JSONArray().put("https://bad.test/watermark.mp4"))));
        String html="<script>window._ROUTER_DATA = "+new JSONObject().put("loaderData",new JSONObject().put("video_(id)/page",new JSONObject().put("videoInfoRes",new JSONObject().put("item_list",new JSONArray().put(detail)))))+";</script>";
        JSONObject found=Resolver.fromPage(html,"1234567890123456789");check(found!=null,"Nested Douyin share data, braces in string");
        check(Resolver.fromPage(html,"9999999999999999999")==null,"Never extract a different video");
        JSONObject dy=Resolver.fromDouyinDetail(found,"https://www.douyin.com/video/1234567890123456789");check(dy.getJSONArray("sources").getString(0).contains("/play/?"),"Use playback source instead of watermarked download source");
        JSONObject gallery=new JSONObject().put("aweme_id","9876543210987654321").put("desc","周末照片").put("author",new JSONObject().put("nickname","图集作者")).put("image_post_info",new JSONObject().put("images",new JSONArray().put(new JSONObject().put("display_image",new JSONObject().put("url_list",new JSONArray().put("https://image.test/preview.jpg"))).put("download_url_list",new JSONArray().put("https://image.test/original-1.jpg"))).put(new JSONObject().put("origin_image",new JSONObject().put("url_list",new JSONArray().put("//image.test/original-2.png"))))));
        String galleryHtml="<script>window._ROUTER_DATA = "+new JSONObject().put("page",new JSONObject().put("aweme_detail",gallery))+";</script>";JSONObject galleryFound=Resolver.fromPage(galleryHtml,"9876543210987654321");check(galleryFound!=null,"Find image-only Douyin detail in SSR page data");JSONObject imageResult=Resolver.fromDouyinDetail(galleryFound,"https://www.douyin.com/note/9876543210987654321");check(imageResult.optString("mediaType").equals("images")&&imageResult.getJSONArray("images").length()==2,"Parse all images in a Douyin gallery");check(imageResult.getJSONArray("images").getJSONObject(0).getString("url").equals("https://image.test/original-1.jpg"),"Prefer original gallery download URL over preview");check(imageResult.optString("url").contains("/note/9876543210987654321"),"Preserve Douyin gallery note URL");
        final JSONObject meta=fixture("bili-test.txt"),play=fixture("bili-play.txt");
        Resolver offline=new Resolver(new Resolver.Transport(){public String resolve(String u){return "https://www.bilibili.com/video/BV17x411w7KC?p=2";}public String get(String u,String a,String r){return (u.contains("/view?")?meta:play).toString();}});
        JSONObject p=offline.parse("https://b23.tv/example",80,0);check(p.getInt("page")==2,"Short link preserves selected Bilibili part");check(p.getString("quality").equals("720P"),"Display returned quality, not requested 1080P");
        try{offline.parse("https://space.bilibili.com/392649119",80,0);throw new Exception("Profile accepted as video");}catch(Exception e){check(e.getMessage().contains("主页"),"Profile link produces useful error");}
        JSONObject report=new JSONObject().put("fixtureChecks",count).put("fixturesAreLiveNetworkEvidence",false);
        if(args.length>0&&args[0].equals("live")){
            Resolver live=new Resolver(new Http(null));
            JSONObject r=live.parse("https://www.bilibili.com/video/BV17x411w7KC",80,1);check(r.getJSONArray("sources").length()>0,"LIVE Bilibili Java parser returned stream");Files.write(root.resolve("qa/bilibili-live-result.json"),r.toString(2).getBytes("UTF-8"));report.put("bilibiliLive",true);
            try{JSONObject d=live.parse("https://www.douyin.com/video/6961737553342991651",80,0);report.put("douyinLive",true);Files.write(root.resolve("qa/douyin-live-result.json"),d.toString(2).getBytes("UTF-8"));}catch(Resolver.Problem e){report.put("douyinLive",false).put("douyinRequiresVerification",true).put("douyinMessage",e.getMessage());check(e.action.equals("verify"),"LIVE Douyin verification returned actionable flow");}
        }
        report.put("passed",true);Files.write(root.resolve("qa/resolver-validation.json"),report.toString(2).getBytes("UTF-8"));
    }
}
