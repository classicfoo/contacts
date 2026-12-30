package com.classicfoo.contacts;
import android.app.job.*;
public class ContactsBackupJob extends JobService {
    @Override public boolean onStartJob(JobParameters p){ContactsBackup.IO.execute(()->{boolean ok=p.getJobId()==ContactChanges.AUTO_JOB?ContactChanges.autoPoll(this):ContactsBackup.sync(this);jobFinished(p,!ok);if(ok&&p.getJobId()==ContactsBackup.CHANGE_JOB)new android.os.Handler(getMainLooper()).postDelayed(()->ContactsBackup.watchChanges(this),1000);});return true;}
    @Override public boolean onStopJob(JobParameters p){return p.getJobId()==ContactChanges.AUTO_JOB?ContactChanges.automatic(this):ContactsBackup.enabled(this);}
}
