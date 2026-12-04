package com.learnon.learner;

import android.app.Application;
import java.util.concurrent.*;

public final class LearnOnApp extends Application {
    // Foreground requests and background sync share one serial queue and one cookie jar.
    public final ExecutorService io=Executors.newSingleThreadExecutor();
    Repository repository;
    @Override public void onCreate(){super.onCreate();try{repository=new Repository(this);}catch(Exception e){throw new IllegalStateException("Could not initialize app storage.",e);}}
}
