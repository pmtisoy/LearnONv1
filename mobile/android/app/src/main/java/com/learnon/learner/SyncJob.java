package com.learnon.learner;

import android.app.job.*;
import android.content.*;

/** Android persists this constrained job across reboot; force-stop suspends jobs until app launch. */
public final class SyncJob extends JobService {
    private static final int ID=342;
    private volatile boolean stopped;
    static void schedule(Context context){
        JobScheduler jobs=context.getSystemService(JobScheduler.class);
        jobs.schedule(new JobInfo.Builder(ID,new ComponentName(context,SyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                .setBackoffCriteria(30_000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
    }
    static void cancel(Context context){context.getSystemService(JobScheduler.class).cancel(ID);}
    @Override public boolean onStartJob(JobParameters params){
        stopped=false;LearnOnApp app=(LearnOnApp)getApplication();
        app.io.execute(()->{boolean retry=false;try{retry=app.repository.sync();}catch(Exception e){retry=true;}if(!stopped)jobFinished(params,retry);});return true;
    }
    @Override public boolean onStopJob(JobParameters params){stopped=true;return true;}
}
