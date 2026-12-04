package com.learnon.learner;

import android.content.*;
import android.os.SystemClock;
import android.provider.Settings;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.UUID;

/** Network methods are called on LearnOnApp.io, never on the UI thread. */
final class Repository {
    private final Context context;
    private final SharedPreferences prefs;
    private final LocalStore db;
    private final Api api;
    Repository(Context context)throws Exception{this.context=context; prefs=context.getSharedPreferences("learner",0);db=new LocalStore(context);api=new Api(context);}
    long account(){return prefs.getLong("account",0);}
    boolean needsLogin(){return prefs.getBoolean("needsLogin",false);}
    JSONObject user(){return account()==0?null:db.get(account(),"user",0);}
    JSONArray queue(){return db.queue(account());}
    JSONObject course(long id){return db.get(account(),"course",id);}
    JSONObject quiz(long id){return db.get(account(),"quiz",id);}
    JSONArray courses(){JSONObject list=db.get(account(),"library",0);return list==null?new JSONArray():list.optJSONArray("items");}
    long now(){return DeadlinePolicy.trustedNow(prefs.getLong("serverAt",0),prefs.getLong("elapsedAt",0),prefs.getInt("bootAt",-1),prefs.getLong("wallAt",0),SystemClock.elapsedRealtime(),boot(),System.currentTimeMillis());}
    private int boot(){return Settings.Global.getInt(context.getContentResolver(),Settings.Global.BOOT_COUNT,-2);}
    private void anchor(){if(api.serverTime>0)prefs.edit().putLong("serverAt",api.serverTime).putLong("elapsedAt",SystemClock.elapsedRealtime()).putLong("wallAt",System.currentTimeMillis()).putInt("bootAt",boot()).commit();}
    JSONObject login(String email,String password)throws Exception{
        JSONObject u=api.login(email.trim(),password);
        if(!"LEARNER".equals(u.optString("role"))){api.clear();throw new IOException("This app is for learner mode. Switch to learner mode on the website, then sign in here.");}
        long old=account(),id=u.getLong("id");
        if(old!=0&&old!=id){api.clear();throw new IOException("Sign in with the same learner to preserve account isolation. Sign out first to switch accounts.");}
        db.put(id,"user",0,u);prefs.edit().putLong("account",id).putBoolean("needsLogin",false).commit();anchor();
        SyncJob.schedule(context);return u;
    }
    void logout(){
        try{api.json("POST","/api/auth/logout",new JSONObject());}catch(Exception ignored){/* Discard the local credential even when the server is unreachable. */}
        api.clear();prefs.edit().remove("account").putBoolean("needsLogin",false).commit();SyncJob.cancel(context);
    }
    private void verify()throws Exception{
        JSONObject u=(JSONObject)api.json("GET","/api/auth/me",null);anchor();
        if(u.getLong("id")!=account()||!"LEARNER".equals(u.optString("role")))throw new Api.Failure(401,"Sign in to the same learner account before syncing.");
        prefs.edit().putBoolean("needsLogin",false).commit();
    }
    void refreshLibrary()throws Exception{
        verify();JSONArray enrollments=(JSONArray)api.json("GET","/api/enrollments/user/"+account(),null);anchor();
        JSONArray items=new JSONArray();for(int i=0;i<enrollments.length();i++)items.put(enrollments.getJSONObject(i).getJSONObject("course"));
        db.put(account(),"library",0,new JSONObject().put("items",items));
    }
    void download(long courseId)throws Exception{
        verify();JSONObject info=(JSONObject)api.json("GET","/api/courses/"+courseId,null);
        JSONArray modules=(JSONArray)api.json("GET","/api/courses/"+courseId+"/modules",null);
        JSONArray quizzes=(JSONArray)api.json("GET","/api/courses/"+courseId+"/quizzes",null);anchor();
        File folder=new File(context.getFilesDir(),"courses/"+account()+"/"+courseId+"/"+UUID.randomUUID());
        if(!folder.mkdirs())throw new IOException("Could not create download storage.");
        boolean committed=false;
        try{
            for(int i=0;i<modules.length();i++){
                JSONObject module=modules.getJSONObject(i);long id=module.getLong("id");
                if("PDF".equals(module.optString("type"))){
                    byte[] bytes=api.pdf(id);
                    if(bytes.length<5||bytes[0]!='%'||bytes[1]!='P'||bytes[2]!='D'||bytes[3]!='F'||bytes[4]!='-')throw new IOException("A PDF download was incomplete or invalid.");
                    File file=new File(folder,id+".pdf");try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);out.getFD().sync();}
                    module.put("localPdf",file.getAbsolutePath());
                }
                // Preserve a completion recorded on this device while its write is pending.
                JSONObject local=db.get(account(),"completion",id);if(local!=null)module.put("completed",local.optBoolean("completed"));
            }
            JSONObject snapshot=new JSONObject().put("info",info).put("modules",modules).put("quizzes",quizzes).put("downloadedAt",Instant.now().toString());
            db.put(account(),"course",courseId,snapshot);committed=true;
            File[] oldVersions=folder.getParentFile().listFiles();
            if(oldVersions!=null)for(File old:oldVersions)if(!old.equals(folder))deleteFolder(old);
        }finally{if(!committed)deleteFolder(folder);}
    }
    void complete(long courseId,long moduleId)throws Exception{
        JSONObject snapshot=course(courseId);if(snapshot==null)throw new IOException("Download this course first.");
        if(snapshot.getJSONObject("info").optBoolean("archived"))throw new IOException("This course is archived and cannot be updated.");
        JSONArray modules=snapshot.getJSONArray("modules");boolean found=false;
        for(int i=0;i<modules.length();i++)if(modules.getJSONObject(i).getLong("id")==moduleId){modules.getJSONObject(i).put("completed",true);found=true;}
        if(!found)throw new IOException("This lesson is not part of the downloaded course.");
        JSONObject payload=new JSONObject().put("completed",true);
        db.transaction(()->{db.put(account(),"course",courseId,snapshot);db.put(account(),"completion",moduleId,payload);db.enqueue(account(),"module",moduleId,payload);});
        SyncJob.schedule(context);
    }
    void prepareQuiz(long courseId,long quizId)throws Exception{
        verify();JSONObject existing=quiz(quizId);
        // A prepared local attempt must never be overwritten by a download/refresh.
        if(existing!=null)return;
        JSONObject attempt;
        try {attempt=(JSONObject)api.json("GET","/api/quizzes/"+quizId+"/attempt",null);}
        catch(Api.Failure e){if(e.status!=404)throw e;attempt=(JSONObject)api.json("POST","/api/quizzes/"+quizId+"/attempt",new JSONObject());}
        anchor();
        JSONObject record=new JSONObject().put("attempt",attempt).put("courseId",courseId).put("answers",new JSONObject())
                .put("locked",attempt.optBoolean("submitted")||attempt.optBoolean("graded")).put("synced",attempt.optBoolean("submitted")).put("rejection","");
        JSONArray questions=attempt.getJSONArray("questions");
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.getJSONObject(i);if(!q.isNull("selectedChoice"))record.getJSONObject("answers").put(""+q.getLong("id"),q.getInt("selectedChoice"));
            // Only server-returned graded results may contain an answer key.
            if(!attempt.optBoolean("graded")){q.remove("correctChoice");q.remove("correct");}
        }
        db.put(account(),"quiz",quizId,record);
    }
    void answer(long quizId,long questionId,int choice)throws Exception{
        JSONObject record=quiz(quizId);if(record==null)throw new IOException("Prepare this quiz while online first.");
        long due=Instant.parse(record.getJSONObject("attempt").getString("dueAt")).toEpochMilli();
        if(!DeadlinePolicy.canEdit(now(),due,record.optBoolean("locked")))throw new IOException("Quiz editing is locked. Check the deadline or reconnect to validate the time.");
        if(choice<1||choice>4)throw new IOException("Choose one of the four answers.");
        record.getJSONObject("answers").put(""+questionId,choice);db.put(account(),"quiz",quizId,record);
    }
    void submit(long quizId)throws Exception{
        JSONObject record=quiz(quizId);if(record==null)throw new IOException("No local attempt is available.");
        long due=Instant.parse(record.getJSONObject("attempt").getString("dueAt")).toEpochMilli();
        if(!DeadlinePolicy.canEdit(now(),due,record.optBoolean("locked")))throw new IOException("The attempt is locked or the deadline passed. Local answers remain saved.");
        JSONArray answers=new JSONArray();JSONObject selected=record.getJSONObject("answers");
        for(var keys=selected.keys();keys.hasNext();){String key=keys.next();answers.put(new JSONObject().put("questionId",Long.parseLong(key)).put("selectedChoice",selected.getInt(key)));}
        JSONObject payload=new JSONObject().put("answers",answers);record.put("locked",true);
        db.transaction(()->{db.put(account(),"quiz",quizId,record);db.enqueue(account(),"quiz",quizId,payload,due);});SyncJob.schedule(context);
    }
    boolean sync()throws Exception{
        if(account()==0)return false;
        try{verify();}catch(Api.Failure e){if(e.status==401||e.status==403){prefs.edit().putBoolean("needsLogin",true).commit();return false;}throw e;}
        for(LocalStore.Operation op:db.pending(account())){
            try{
                if(op.kind().equals("quiz")){
                    JSONObject result=(JSONObject)api.json("POST","/api/quizzes/"+op.id()+"/attempt/submit",new JSONObject(op.payload()));anchor();
                    JSONObject record=quiz(op.id());record.put("attempt",result).put("synced",true).put("rejection","");
                    db.transaction(()->{db.put(account(),"quiz",op.id(),record);db.acknowledge(account(),op);});
                }else{
                    api.json("PUT","/api/modules/"+op.id()+"/completion",new JSONObject(op.payload()));anchor();
                    db.acknowledge(account(),op);
                }
            }catch(Api.Failure e){
                if(e.status==401){prefs.edit().putBoolean("needsLogin",true).commit();return false;}
                if(e.status>=500||e.status==429)throw e;
                if(e.status==403){try{verify();}catch(Exception expired){prefs.edit().putBoolean("needsLogin",true).commit();return false;}}
                String reason=e.status==410?"The server deadline passed before submission arrived. Your local answers are retained.":e.getMessage();
                if(op.kind().equals("quiz")){JSONObject record=quiz(op.id());record.put("rejection",reason);db.put(account(),"quiz",op.id(),record);}
                db.reject(account(),op,reason);
            }
        }
        return !db.pending(account()).isEmpty();
    }
    void refreshResult(long quizId)throws Exception{
        verify();JSONObject record=quiz(quizId);JSONObject result=(JSONObject)api.json("GET","/api/quizzes/"+quizId+"/attempt",null);anchor();
        // Do not replace offline drafts with the server's empty pre-submission answers.
        if(record!=null){record.put("attempt",result);db.put(account(),"quiz",quizId,record);}
    }
    private static void deleteFolder(File folder){File[] files=folder.listFiles();if(files!=null)for(File f:files){if(f.isDirectory())deleteFolder(f);else f.delete();}folder.delete();}
}
