package com.learnon.learner;

import android.app.Instrumentation;
import android.os.Bundle;
import org.json.JSONObject;

/** Device tests use only private local storage, never hosted learner records. */
public final class OfflineInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    @Override public void onStart(){
        Bundle result=new Bundle();LocalStore store=null;
        Bundle status=new Bundle();status.putString("id","LearnOnOffline");status.putInt("numtests",1);status.putInt("current",1);
        status.putString("class",getClass().getName());status.putString("test","offlinePersistenceAndIsolation");sendStatus(1,status);
        try{
            store=new LocalStore(getContext());final LocalStore db=store;
            long alice=101,bob=102;
            JSONObject body=new JSONObject().put("completed",true);
            db.transaction(()->{db.put(alice,"completion",7,body);db.enqueue(alice,"module",7,body);});
            check(db.get(alice,"completion",7).getBoolean("completed"),"Completion not saved");
            check(db.get(bob,"completion",7)==null&&db.pending(bob).isEmpty(),"Account isolation failed");
            LocalStore.Operation first=db.pending(alice).get(0);
            db.enqueue(alice,"module",7,new JSONObject().put("completed",false));
            db.acknowledge(alice,first);
            check(db.pending(alice).size()==1,"Stale acknowledgement deleted newer queued work");
            db.enqueue(alice,"quiz",99,new JSONObject().put("answers",new org.json.JSONArray()),1000);
            check(db.pending(alice).get(0).kind().equals("quiz"),"Urgent quiz did not precede progress sync");
            db.acknowledge(alice,db.pending(alice).get(0));
            try{db.transaction(()->{db.put(alice,"completion",8,body);throw new IllegalStateException("interrupt");});}catch(IllegalStateException expected){}
            check(db.get(alice,"completion",8)==null,"Interrupted transaction committed partial progress");
            store.close();store=new LocalStore(getContext());
            check(store.pending(alice).size()==1,"Outbox did not survive reopening database");
            check(store.get(alice,"completion",7).getBoolean("completed"),"Progress did not survive reopening database");
            LocalStore.Operation pending=store.pending(alice).get(0);store.reject(alice,pending,"Deadline passed");
            check(store.pending(alice).isEmpty()&&store.queue(alice).length()==1,"Rejected work was lost or still auto-retrying");
            Vault vault=new Vault(getContext());vault.put("private-session-test");check(vault.get().equals("private-session-test"),"Keystore roundtrip failed");vault.clear();
            check(DeadlinePolicy.canEdit(999,1000,false)&&!DeadlinePolicy.canEdit(1000,1000,false),"Deadline boundary failed");
            result.putString("stream","PASS: account isolation, atomic local writes, stale acknowledgements, durable outbox, rejection retention, Keystore encryption, strict deadline\n");
            sendStatus(0,status);finish(android.app.Activity.RESULT_OK,result);
        }catch(Throwable e){status.putString("stack",e.toString());sendStatus(-2,status);result.putString("stream","FAIL: "+e+"\n");finish(android.app.Activity.RESULT_CANCELED,result);}
        finally{if(store!=null)store.close();}
    }
}
