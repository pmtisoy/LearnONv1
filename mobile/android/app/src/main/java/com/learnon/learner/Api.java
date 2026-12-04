package com.learnon.learner;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

final class Api {
    static final class Failure extends IOException {
        final int status;
        Failure(int status, String message) { super(message); this.status = status; }
    }
    private final Vault vault;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
    private final URI origin = URI.create(BuildConfig.API_BASE);
    long serverTime;
    Api(Context context) throws Exception {
        vault = new Vault(context);
        JSONArray saved = new JSONArray(vault.get().isEmpty() ? "[]" : vault.get());
        for (int i=0; i<saved.length(); i++) {
            JSONObject item=saved.getJSONObject(i);
            HttpCookie c=new HttpCookie(item.getString("name"),item.getString("value"));
            c.setPath("/"); c.setSecure(true); c.setVersion(0); cookies.getCookieStore().add(origin,c);
        }
    }
    void clear() { cookies.getCookieStore().removeAll(); vault.clear(); }
    private void saveCookies() throws Exception {
        JSONArray saved=new JSONArray();
        for (HttpCookie c:cookies.getCookieStore().getCookies()) if (!c.hasExpired())
            saved.put(new JSONObject().put("name",c.getName()).put("value",c.getValue()));
        vault.put(saved.toString());
    }
    Object json(String method, String path, JSONObject body) throws Exception {
        byte[] bytes=raw(method,path,body==null?null:body.toString().getBytes(StandardCharsets.UTF_8),"application/json",true);
        if(bytes.length==0) return new JSONObject();
        return new JSONTokener(new String(bytes,StandardCharsets.UTF_8)).nextValue();
    }
    JSONObject login(String email, String password) throws Exception {
        clear();
        byte[] body=("email="+URLEncoder.encode(email,"UTF-8")+"&password="+URLEncoder.encode(password,"UTF-8")).getBytes(StandardCharsets.UTF_8);
        raw("POST","/api/auth/login",body,"application/x-www-form-urlencoded",true);
        return (JSONObject)json("GET","/api/auth/me",null);
    }
    byte[] pdf(long id) throws Exception { return raw("GET","/api/modules/"+id+"/file",null,null,false); }
    private byte[] raw(String method,String path,byte[] body,String type,boolean expectJson) throws Exception {
        if(!path.startsWith("/api/"))throw new IOException("Invalid API route.");
        JSONObject csrf=null;
        if(!method.equals("GET")) csrf=(JSONObject)json("GET","/api/auth/csrf",null);
        URL url=origin.resolve(path).toURL();
        HttpsURLConnection conn=(HttpsURLConnection)url.openConnection();
        try {
            conn.setConnectTimeout(20_000);conn.setReadTimeout(180_000);conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod(method); conn.setRequestProperty("Accept",expectJson?"application/json":"application/pdf");
            for(var entry:cookies.get(origin,Collections.emptyMap()).entrySet()) conn.setRequestProperty(entry.getKey(),String.join("; ",entry.getValue()));
            if(csrf!=null)conn.setRequestProperty(csrf.getString("headerName"),csrf.getString("token"));
            if(body!=null){conn.setDoOutput(true);conn.setRequestProperty("Content-Type",type);try(var out=conn.getOutputStream()){out.write(body);}}
            int code=conn.getResponseCode();cookies.put(origin,conn.getHeaderFields());saveCookies();
            long date=conn.getHeaderFieldDate("Date",-1); if(date>0)serverTime=date;
            InputStream stream=code>=400?conn.getErrorStream():conn.getInputStream();
            byte[] bytes=stream==null?new byte[0]:readBounded(stream,expectJson?8_000_000:21_000_000);
            if(code<200||code>=300){
                String message="Request failed ("+code+").";
                if(code==401)message="Sign in again to sync. Your offline work is still saved.";
                else try {JSONObject error=new JSONObject(new String(bytes,StandardCharsets.UTF_8)); message=error.optString("detail",error.optString("message",message));}catch(JSONException ignored){}
                throw new Failure(code,message);
            }
            String ct=conn.getContentType();
            if(expectJson && bytes.length>0 && (ct==null||!ct.contains("application/json")))
                throw new IOException("The API returned an unexpected response. Try again when the backend is ready.");
            return bytes;
        } finally {conn.disconnect();}
    }
    private static byte[] readBounded(InputStream input,int max) throws IOException {
        try(input;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int count;
            while((count=input.read(buffer))!=-1){if(out.size()+count>max)throw new IOException("Download exceeds the supported size.");out.write(buffer,0,count);}
            return out.toByteArray();
        }
    }
}
