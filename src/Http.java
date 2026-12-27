package cn.dingxiao.videosaver;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

public final class Http implements Resolver.Transport {
    public interface Cookies { String get(String url); void set(String url,String value); }
    private final Cookies cookies;
    public Http(Cookies c){cookies=c;}
    public HttpURLConnection open(String address,String agent,String referer,long offset)throws Exception {
        return open(address,agent,referer,offset,null);
    }
    public HttpURLConnection open(String address,String agent,String referer,long offset,Map<String,String> extra)throws Exception {
        String current=Resolver.https(address);
        for(int i=0;i<8;i++){
            URL u=new URL(current);
            if(!"https".equals(u.getProtocol()))throw new IOException("不支持非 HTTPS 下载地址");
            HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(25000);
            c.setRequestProperty("User-Agent",agent);c.setRequestProperty("Accept","*/*");c.setRequestProperty("Accept-Encoding","identity");
            if(extra!=null)for(Map.Entry<String,String> e:extra.entrySet()){String key=e.getKey();if(!key.equalsIgnoreCase("Host")&&!key.equalsIgnoreCase("Connection")&&!key.equalsIgnoreCase("Accept-Encoding")&&!key.equalsIgnoreCase("Content-Length")&&!key.equalsIgnoreCase("Cookie"))c.setRequestProperty(key,e.getValue());}
            if(referer!=null&&!referer.isEmpty())c.setRequestProperty("Referer",referer);
            String cookie=cookies==null?null:cookies.get(current);if(cookie!=null&&!cookie.isEmpty())c.setRequestProperty("Cookie",cookie);
            if(offset>0)c.setRequestProperty("Range","bytes="+offset+"-");
            int status=c.getResponseCode();
            if(cookies!=null){for(Map.Entry<String,List<String>> e:c.getHeaderFields().entrySet())if(e.getKey()!=null&&e.getKey().equalsIgnoreCase("Set-Cookie"))for(String v:e.getValue())cookies.set(current,v);}
            if(status==301||status==302||status==303||status==307||status==308){String loc=c.getHeaderField("Location");if(loc==null){c.disconnect();throw new IOException("跳转地址为空");}current=new URL(u,loc).toString();c.disconnect();continue;}
            return c;
        }throw new IOException("网页跳转次数过多，请重新复制分享链接");
    }
    public String resolve(String url)throws Exception { HttpURLConnection c=open(url,Resolver.MOBILE,"",0);try{if(c.getResponseCode()>=400)throw new IOException("分享链接访问失败（"+c.getResponseCode()+"）");return c.getURL().toString();}finally{c.disconnect();} }
    public String get(String url,String agent,String referer)throws Exception {
        return get(url,agent,referer,null);
    }
    public String get(String url,String agent,String referer,Map<String,String> extra)throws Exception {
        HttpURLConnection c=open(url,agent,referer,0,extra);
        try{
            int status=c.getResponseCode();if(status<200||status>=300)throw new IOException("平台返回 HTTP "+status+"，请稍后重试或完成网页验证");
            InputStream raw=c.getInputStream();InputStream in="gzip".equalsIgnoreCase(c.getContentEncoding())?new GZIPInputStream(raw):raw;
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[16384];int n;
            try {while((n=in.read(buf))!=-1){out.write(buf,0,n);if(out.size()>12*1024*1024)throw new IOException("页面内容超出解析上限");}}finally{in.close();}
            return out.toString("UTF-8");
        }finally{c.disconnect();}
    }
}
