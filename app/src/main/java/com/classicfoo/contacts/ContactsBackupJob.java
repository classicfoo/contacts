package com.classicfoo.contacts;
import android.app.job.*;
public class ContactsBackupJob extends JobService {
    @Override public boolean onStartJob(JobParameters p){ContactsBackup.IO.execute(()->{boolean ok=ContactsBackup.sync(this);jobFinished(p,!ok);if(ok&&p.getJobId()==ContactsBackup.CHANGE_JOB)new android.os.Handler(getMainLooper()).postDelayed(()->ContactsBackup.watchChanges(this),1000);});return true;}
    @Override public boolean onStopJob(JobParameters p){return ContactsBackup.enabled(this);}
}
