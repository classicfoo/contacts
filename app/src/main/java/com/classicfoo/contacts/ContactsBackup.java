package com.classicfoo.contacts;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract.*;
import android.provider.ContactsContract.CommonDataKinds.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.widget.EditText;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;
import javax.crypto.*;
import javax.crypto.spec.*;

final class ContactsBackup {
    static final String URL="https://contacts-backup.classicfoo.com/v1/";
    static final String ALIAS="contacts_backup_token_v1";
    static final int JOB=43671, CHANGE_JOB=43672;
    static final ExecutorService IO=Executors.newSingleThreadExecutor();
    static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("private_contacts_backup",0);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static String b64(byte[] v){return Base64.encodeToString(v,Base64.NO_WRAP);}
    static byte[] un64(String v){return Base64.decode(v,Base64.DEFAULT);}
    static javax.crypto.SecretKey tokenKey() throws Exception{
        KeyStore s=KeyStore.getInstance("AndroidKeyStore");s.load(null);
        if(!s.containsAlias(ALIAS)){
            KeyGenerator k=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            k.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());k.generateKey();
        }
        return (javax.crypto.SecretKey)s.getKey(ALIAS,null);
    }
    static void saveToken(Context c,String t)throws Exception{
        Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.ENCRYPT_MODE,tokenKey());
        ContactChanges.disable(c);
        prefs(c).edit().putString("secret",b64(x.doFinal(t.getBytes(java.nio.charset.StandardCharsets.UTF_8)))).putString("iv",b64(x.getIV())).putBoolean("enabled",true).commit();
    }
    static String token(Context c)throws Exception{
        Cipher x=Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.DECRYPT_MODE,tokenKey(),new GCMParameterSpec(128,un64(prefs(c).getString("iv",""))));
        return new String(x.doFinal(un64(prefs(c).getString("secret",""))),java.nio.charset.StandardCharsets.UTF_8);
    }
    static JSONObject post(String path,JSONObject body,String token)throws Exception{
        javax.net.ssl.HttpsURLConnection h=(javax.net.ssl.HttpsURLConnection)new java.net.URL(URL+path).openConnection();
        h.setConnectTimeout(15000);h.setReadTimeout(45000);h.setInstanceFollowRedirects(false);h.setRequestMethod("POST");h.setDoOutput(true);h.setRequestProperty("Content-Type","application/json");
        if(token!=null)h.setRequestProperty("Authorization","Bearer "+token);
        try{
            byte[] bytes=body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);h.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream o=h.getOutputStream()){o.write(bytes);}
            int status=h.getResponseCode();if(status!=200)throw new IOException("Server response "+status);
            try(InputStream in=h.getInputStream()){return new JSONObject(new String(readBytes(in),java.nio.charset.StandardCharsets.UTF_8));}
        }finally{h.disconnect();}
    }
    static byte[] readBytes(InputStream in)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}
    static String val(Cursor c,int i){return c.isNull(i)?"":c.getString(i);}
    static JSONObject data(Context c)throws Exception{
        if(c.checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED)throw new IOException("Contacts permission needed");
        Map<Long,JSONObject> records=new LinkedHashMap<>();
        try(Cursor r=c.getContentResolver().query(Contacts.CONTENT_URI,new String[]{Contacts._ID,Contacts.DISPLAY_NAME},null,null,Contacts._ID)){
            if(r==null)throw new IOException("Contact provider unavailable");
            while(r.moveToNext()){JSONObject o=new JSONObject();o.put("name",val(r,1));o.put("structured_names",new JSONArray());o.put("phones",new JSONArray());o.put("emails",new JSONArray());records.put(r.getLong(0),o);}
        }
        try(Cursor r=c.getContentResolver().query(Data.CONTENT_URI,new String[]{Data.CONTACT_ID,Data.MIMETYPE,Data.DATA1,Data.DATA2,Data.DATA3,Data.DATA4,Data.DATA5,Data.DATA6},Data.MIMETYPE+" IN (?,?,?)",new String[]{StructuredName.CONTENT_ITEM_TYPE,Phone.CONTENT_ITEM_TYPE,Email.CONTENT_ITEM_TYPE},null)){
            if(r==null)throw new IOException("Contact provider unavailable");
            while(r.moveToNext()){
                JSONObject o=records.get(r.getLong(0));if(o==null)continue;
                String type=val(r,1);
                if(type.equals(StructuredName.CONTENT_ITEM_TYPE)){JSONObject n=new JSONObject();n.put("display",val(r,2));n.put("given",val(r,3));n.put("family",val(r,4));n.put("prefix",val(r,5));n.put("middle",val(r,6));n.put("suffix",val(r,7));o.getJSONArray("structured_names").put(n);}
                // Column indices 2–7 in the name row correspond to DATA1–6.
                else if(type.equals(Phone.CONTENT_ITEM_TYPE))o.getJSONArray("phones").put(val(r,2));
                else if(type.equals(Email.CONTENT_ITEM_TYPE))o.getJSONArray("emails").put(val(r,2));
            }
        }
        JSONArray all=new JSONArray();for(JSONObject o:records.values())all.put(o);
        return new JSONObject().put("contacts",all);
    }
    static JSONObject encrypt(Context c,JSONObject book)throws Exception{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();try(GZIPOutputStream gz=new GZIPOutputStream(buf)){gz.write(book.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        KeyGenerator generator=KeyGenerator.getInstance("AES");generator.init(256);SecretKey aes=generator.generateKey();
        byte[] iv=new byte[12];new SecureRandom().nextBytes(iv);
        Cipher enc=Cipher.getInstance("AES/GCM/NoPadding");enc.init(Cipher.ENCRYPT_MODE,aes,new GCMParameterSpec(128,iv));enc.updateAAD("contacts-backup-v1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        byte[] pub;try(InputStream in=c.getResources().openRawResource(R.raw.contacts_backup_key)){pub=readBytes(in);}
        PublicKey pk=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(pub));
        Cipher wrap=Cipher.getInstance("RSA/ECB/OAEPPadding");wrap.init(Cipher.ENCRYPT_MODE,pk,new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT));
        return new JSONObject().put("v",1).put("key",b64(wrap.doFinal(aes.getEncoded()))).put("iv",b64(iv)).put("ciphertext",b64(enc.doFinal(buf.toByteArray())));
    }
    static void schedule(Context c){
        JobScheduler j=c.getSystemService(JobScheduler.class);if(j.getPendingJob(JOB)==null)j.schedule(new JobInfo.Builder(JOB,new ComponentName(c,ContactsBackupJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(6*60*60*1000L).build());
        watchChanges(c);ContactChanges.schedule(c);
    }
    static void watchChanges(Context c){if(!enabled(c))return;JobScheduler j=c.getSystemService(JobScheduler.class);if(j.getPendingJob(CHANGE_JOB)==null)j.schedule(new JobInfo.Builder(CHANGE_JOB,new ComponentName(c,ContactsBackupJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).addTriggerContentUri(new JobInfo.TriggerContentUri(Contacts.CONTENT_URI,JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS)).addTriggerContentUri(new JobInfo.TriggerContentUri(Data.CONTENT_URI,JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS)).setTriggerContentUpdateDelay(5000).setTriggerContentMaxDelay(30000).build());}
    static boolean sync(Context c){
        if(!enabled(c))return true;
        try{
            JSONObject encrypted=encrypt(c,data(c));if(!enabled(c))return true;
            post("sync",encrypted,token(c));
            prefs(c).edit().putLong("last",System.currentTimeMillis()).putString("status","Backup received").apply();return true;
        }catch(Exception e){prefs(c).edit().putString("status","Backup unsuccessful; check connection or pairing").apply();return false;}
    }
    static void show(Activity a){
        String status=prefs(a).getString("status","No backup yet");long last=prefs(a).getLong("last",0);
        AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle("Private contacts backup");
        if(enabled(a)){
            b.setMessage(status+(last>0?"\nLast received: "+java.text.DateFormat.getDateTimeInstance().format(new Date(last)):"")+"\n\nNames, phone numbers and email addresses only. Your phone encrypts the backup before upload. Android and Google Contacts sync are unchanged.");
            b.setPositiveButton("Back up now",(d,w)->{IO.execute(()->{sync(a.getApplicationContext());a.runOnUiThread(()->show(a));});});
            b.setNeutralButton("Pause",(d,w)->{prefs(a).edit().putBoolean("enabled",false).apply();ContactChanges.disable(a);a.getSystemService(JobScheduler.class).cancel(JOB);a.getSystemService(JobScheduler.class).cancel(CHANGE_JOB);});
        }else{
            b.setMessage("Optional: copy names (including structured names), phone numbers and email addresses to your private VPS. Encrypted on this phone; only local server administration can decrypt. This does not modify contacts or Google sync. No photos, notes or addresses are included. Requires a one-time pairing code. Pausing stops future backups; the previous backup remains on your VPS.");
            if(prefs(a).contains("secret"))b.setNeutralButton("Resume",(d,w)->{prefs(a).edit().putBoolean("enabled",true).apply();schedule(a);IO.execute(()->sync(a.getApplicationContext()));});
            b.setPositiveButton("Pair and enable",(d,w)->{
                EditText input=new EditText(a);input.setSingleLine(true);input.setHint("One-time pairing code");
                new AlertDialog.Builder(a).setTitle("Pair private backup").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Enable",(z,v)->{
                    String code=input.getText().toString().trim();IO.execute(()->{try{JSONObject result=post("pair",new JSONObject().put("code",code),null);saveToken(a,result.getString("token"));schedule(a);sync(a.getApplicationContext());}catch(Exception e){prefs(a).edit().putString("status","Pairing unsuccessful").apply();}a.runOnUiThread(()->{if(!enabled(a))new AlertDialog.Builder(a).setMessage("Pairing failed. Check the code and connection.").setPositiveButton("OK",null).show();else show(a);});});
                }).show();
            });
        }
        b.setNegativeButton("Close",null).show();
    }
}
