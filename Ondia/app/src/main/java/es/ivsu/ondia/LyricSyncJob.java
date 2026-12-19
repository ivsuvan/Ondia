package es.ivsu.ondia;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Trabajo periódico del sistema. El escaneo y la base siempre van fuera de la UI. */
public final class LyricSyncJob extends JobService {
    private Runnable completion;
    @Override public boolean onStartJob(JobParameters params){
        Runnable finish=new Runnable(){
            @Override public void run(){
                if(this!=completion)return;
                completion=null;
                jobFinished(params,false);
            }
        };
        completion=finish;
        LyricSync.shared(this).start(finish);
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Runnable finish=completion;
        completion=null;
        if(finish!=null)LyricSync.shared(this).stop(finish);
        return false;
    }
}

