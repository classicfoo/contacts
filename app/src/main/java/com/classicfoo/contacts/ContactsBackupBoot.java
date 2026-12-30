package com.classicfoo.contacts;
import android.content.*;
public class ContactsBackupBoot extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){if(ContactsBackup.enabled(c))ContactsBackup.schedule(c);}
}
