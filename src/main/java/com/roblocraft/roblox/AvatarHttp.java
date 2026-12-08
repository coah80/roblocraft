package com.roblocraft.roblox;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.GZIPInputStream;

public class AvatarHttp {
    public static final int MAX_BYTES=8*1024*1024;
    public static class HttpError extends IOException {
        public final int status;
        public final String endpoint;
        public String reason;
        public HttpError(int status) {this(status, null);}
        public HttpError(int status, URI endpoint) {super("HTTP "+status);this.status=status;this.endpoint=endpoint==null?"":endpoint.getScheme()+"://"+endpoint.getHost()+endpoint.getRawPath();}
    }
    private final URI fixture;
    public AvatarHttp() {this(null);}
    public AvatarHttp(URI fixture) {
        if(fixture!=null&&!("http".equals(fixture.getScheme())&&("127.0.0.1".equals(fixture.getHost())||"localhost".equals(fixture.getHost()))))throw new IllegalArgumentException("Fixture must be loopback");
        this.fixture=fixture;
    }
    public byte[] request(URI url,String method,String body,String key) throws IOException {return request(url,method,body,key,java.util.Map.of());}
    /** Same as the plain request with extra headers for the asset delivery API (for example Roblox-AssetFormat). */
    public byte[] request(URI url,String method,String body,String key,java.util.Map<String,String> headers) throws IOException {
        URI current=url;boolean post="POST".equals(method);
        for(int redirects=0,retry=0;redirects<=5;) {
            if(fixture==null&&(!"https".equals(current.getScheme())||!allowed(current.getHost())))throw new IOException("Untrusted asset location");
            URI actual=fixture==null?current:fixture.resolve(current.getHost()+current.getRawPath()+(current.getRawQuery()==null?"":"?"+current.getRawQuery()));
            var conn=(HttpURLConnection)actual.toURL().openConnection();
            conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(5000);conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent","Roblocraft/1.0.0");conn.setRequestProperty("Accept-Encoding","gzip");
            if(key!=null&&!key.isEmpty()&&"https".equals(current.getScheme())&&"apis.roblox.com".equals(current.getHost())&&current.getPath().startsWith("/asset-delivery-api/"))conn.setRequestProperty("x-api-key",key);
            if("apis.roblox.com".equals(current.getHost()))for(var header:headers.entrySet())conn.setRequestProperty(header.getKey(),header.getValue());
            conn.setRequestMethod(post?"POST":"GET");
            try {
                if(post) {conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json");try(var out=conn.getOutputStream()){out.write(body.getBytes(StandardCharsets.UTF_8));}}
                int code=conn.getResponseCode();
                if(code!=200)com.roblocraft.Roblocraft.LOGGER.debug("Asset HTTP {} {}://{}{}",code,current.getScheme(),current.getHost(),current.getRawPath());
                if(code==429&&retry<3) {long delay=backoff(conn.getHeaderField("Retry-After"),retry++,System.currentTimeMillis(),ThreadLocalRandom.current().nextInt(251));if(delay>60000)throw new HttpError(429,current);try{Thread.sleep(delay);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Cancelled");}continue;}
                if(code>=300&&code<400) {String location=conn.getHeaderField("Location");if(location==null)throw new IOException("Missing asset redirect");current=current.resolve(location);post=false;redirects++;continue;}
                if(code!=200){HttpError failure=new HttpError(code,current);try(var in=conn.getErrorStream()){if(in!=null)failure.reason=errorReason(new String(bounded(in),StandardCharsets.UTF_8));}catch(IOException ignored){}throw failure;}
                if(conn.getContentLengthLong()>MAX_BYTES)throw new IOException("Response exceeds 8 MB");
                try(InputStream raw=conn.getInputStream();InputStream in="gzip".equalsIgnoreCase(conn.getContentEncoding())?new GZIPInputStream(raw):raw) {
                    byte[] bytes=bounded(in);
                    if(!post&&bytes.length>0&&bytes[0]=='{') {
                        JsonObject json;
                        try {json=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();}catch(RuntimeException e){throw new IOException("Invalid asset JSON");}
                        if(json.has("errors")&&json.getAsJsonArray("errors").size()>0){int error=json.getAsJsonArray("errors").get(0).getAsJsonObject().get("code").getAsInt();int status=error==401||error==403||error==404?error:400;com.roblocraft.Roblocraft.LOGGER.debug("Asset HTTP {} {}://{}{}",status,current.getScheme(),current.getHost(),current.getRawPath());HttpError failure=new HttpError(status,current);failure.reason=errorReason(json.toString());throw failure;}
                        String location=json.has("location")?json.get("location").getAsString():null;
                        if(location==null&&json.has("locations")&&!json.getAsJsonArray("locations").isEmpty())location=json.getAsJsonArray("locations").get(0).getAsJsonObject().get("location").getAsString();
                        if(location!=null){current=current.resolve(location);redirects++;continue;}
                    }
                    return bytes;
                }
            } catch(IOException failure) {com.roblocraft.Roblocraft.LOGGER.debug("Asset request failed at {}://{}{} ({})",current.getScheme(),current.getHost(),current.getRawPath(),failure.getClass().getSimpleName());throw failure;} finally {conn.disconnect();}
        }
        throw new IOException("Too many asset redirects");
    }
    public String testKey(String key) {
        HttpURLConnection connection=null;
        try {
            URI url=URI.create("https://apis.roblox.com/asset-delivery-api/v1/assetId/12224218");
            URI actual=fixture==null?url:fixture.resolve(url.getHost()+url.getPath());
            connection=(HttpURLConnection)actual.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(5000);connection.setReadTimeout(15000);
            connection.setRequestProperty("x-api-key",key);
            int code=connection.getResponseCode();
            if(code>=300&&code<400)return "OK";
            String body="";var stream=code==200?connection.getInputStream():connection.getErrorStream();
            if(stream!=null)try(var in=stream){body=new String(bounded(in),StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT);}
            if(code==200&&!body.contains("\"errors\""))return "OK";
            if(body.contains("scope")||body.contains("permission"))return "Missing scope: legacy-asset:manage";
            if(code==401||code==403||body.contains("authentication")||body.contains("401"))return "Invalid key or missing legacy-asset:manage scope";
            return "Could not test key: HTTP "+code;
        } catch(IOException e){return "Could not reach Roblox";} finally {if(connection!=null)connection.disconnect();}
    }
    private static String errorReason(String body){
        String lower=body.toLowerCase(java.util.Locale.ROOT);
        if(lower.contains("asset_type_mismatch")||lower.contains("asset type does not match"))return "Asset type does not match requested type";
        if(lower.contains("unauthorized")||lower.contains("not authorized"))return "User is not authorized to access Asset.";
        if(lower.contains("asset_not_found")||lower.contains("asset does not exist"))return "Asset does not exist";
        return null;
    }
    private static boolean allowed(String host) {return host!=null&&(host.equals("roblox.com")||host.endsWith(".roblox.com")||host.equals("rbxcdn.com")||host.endsWith(".rbxcdn.com"));}
    public static byte[] bounded(InputStream in) throws IOException {var out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];for(int n;(n=in.read(buffer))!=-1;){if(out.size()+n>MAX_BYTES)throw new IOException("Response exceeds 8 MB");out.write(buffer,0,n);}return out.toByteArray();}
    public static long backoff(String header,int attempt,long now,int jitter) {
        long minimum=1000L<<Math.min(6,attempt);
        if(header!=null)try {minimum=Math.max(minimum,Math.multiplyExact(Long.parseLong(header.trim()),1000));}
        catch(RuntimeException e){try{minimum=Math.max(minimum,ZonedDateTime.parse(header,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-now);}catch(RuntimeException ignored){}}
        return minimum+Math.clamp(jitter,0,250);
    }
}
