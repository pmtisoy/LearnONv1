package com.learnon.learner;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.util.*;

final class LocalStore extends SQLiteOpenHelper {
    record Operation(String kind,long id,String payload,String version) {}
    LocalStore(Context c){super(c,"learning.db",null,1);setWriteAheadLoggingEnabled(true);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE records(account INTEGER NOT NULL,kind TEXT NOT NULL,id INTEGER NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(account,kind,id))");
        db.execSQL("CREATE TABLE outbox(account INTEGER NOT NULL,kind TEXT NOT NULL,id INTEGER NOT NULL,payload TEXT NOT NULL,version TEXT NOT NULL,status TEXT NOT NULL DEFAULT 'PENDING',error TEXT NOT NULL DEFAULT '',deadline INTEGER NOT NULL DEFAULT 9223372036854775807,PRIMARY KEY(account,kind,id))");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){throw new IllegalStateException("A non-destructive database migration is required.");}
    JSONObject get(long account,String kind,long id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM records WHERE account=? AND kind=? AND id=?",args(account,kind,id))){
            return c.moveToFirst()?new JSONObject(c.getString(0)):null;
        }catch(JSONException e){throw new IllegalStateException("The local record could not be read.",e);}
    }
    void put(long account,String kind,long id,JSONObject json){
        ContentValues v=new ContentValues();v.put("account",account);v.put("kind",kind);v.put("id",id);v.put("payload",json.toString());
        if(getWritableDatabase().insertWithOnConflict("records",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)
            throw new SQLiteException("Could not save offline data. Check available device storage.");
    }
    void enqueue(long account,String kind,long id,JSONObject payload){
        enqueue(account,kind,id,payload,Long.MAX_VALUE);
    }
    void enqueue(long account,String kind,long id,JSONObject payload,long deadline){
        ContentValues v=new ContentValues();v.put("account",account);v.put("kind",kind);v.put("id",id);v.put("payload",payload.toString());
        v.put("version",UUID.randomUUID().toString());v.put("status","PENDING");v.put("error","");v.put("deadline",deadline);
        if(getWritableDatabase().insertWithOnConflict("outbox",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)
            throw new SQLiteException("Could not save the sync queue. Check available device storage.");
    }
    List<Operation> pending(long account){
        List<Operation> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT kind,id,payload,version FROM outbox WHERE account=? AND status='PENDING' ORDER BY deadline,kind,id",new String[]{""+account})){
            while(c.moveToNext())result.add(new Operation(c.getString(0),c.getLong(1),c.getString(2),c.getString(3)));
        }return result;
    }
    JSONArray queue(long account){
        JSONArray result=new JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT kind,id,status,error FROM outbox WHERE account=? ORDER BY kind,id",new String[]{""+account})){
            while(c.moveToNext())try {result.put(new JSONObject().put("kind",c.getString(0)).put("id",c.getLong(1)).put("status",c.getString(2)).put("error",c.getString(3)));}catch(JSONException impossible){throw new IllegalStateException(impossible);}
        }return result;
    }
    void reject(long account,Operation op,String message){
        ContentValues v=new ContentValues();v.put("status","REJECTED");v.put("error",message);
        getWritableDatabase().update("outbox",v,"account=? AND kind=? AND id=? AND version=?",new String[]{""+account,op.kind(),""+op.id(),op.version()});
    }
    void acknowledge(long account,Operation op){getWritableDatabase().delete("outbox","account=? AND kind=? AND id=? AND version=?",new String[]{""+account,op.kind(),""+op.id(),op.version()});}
    void transaction(Runnable operation){SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{operation.run();db.setTransactionSuccessful();}finally{db.endTransaction();}}
    private static String[] args(long account,String kind,long id){return new String[]{""+account,kind,""+id};}
}
