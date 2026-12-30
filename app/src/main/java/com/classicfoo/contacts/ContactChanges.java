package com.classicfoo.contacts;

import android.accounts.Account;
import android.app.AlertDialog;
import android.app.job.*;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.Manifest;
import java.io.InputStream;
import java.security.spec.X509EncodedKeySpec;
import android.content.Context;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.CommonDataKinds.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.MGF1ParameterSpec;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.json.JSONObject;

/** Owner-reviewed proposals only. Network results never modify the address book automatically. */
final class ContactChanges {
    static final String ALIAS="contacts_review_key_v1";
    static final int AUTO_JOB=43673;
    static boolean automatic(Context c){return ContactsBackup.enabled(c)&&ContactsBackup.prefs(c).getBoolean("auto_changes",false);}
    static boolean allowDelete(Context c){return automatic(c)&&ContactsBackup.prefs(c).getBoolean("allow_approved_deletes",false);}
    static KeyStore keys()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias(ALIAS)){
            KeyPairGenerator g=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
            g.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP).build());
            g.generateKeyPair();ks.load(null);
        }
        return ks;
    }
    static JSONObject open(Context context,KeyStore keyStore,JSONObject request)throws Exception{
        JSONObject e=request.getJSONObject("envelope");
        Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.DECRYPT_MODE,keyStore.getKey(ALIAS,null),new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT));
        byte[] aes=rsa.doFinal(ContactsBackup.un64(e.getString("key")));
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(aes,"AES"),new GCMParameterSpec(128,ContactsBackup.un64(e.getString("iv"))));
        cipher.updateAAD("contacts-change-v1".getBytes(StandardCharsets.UTF_8));
        byte[] raw=cipher.doFinal(ContactsBackup.un64(e.getString("ciphertext")));
        byte[] keyBytes;
        try(InputStream in=context.getResources().openRawResource(R.raw.contact_change_verify)){keyBytes=ContactsBackup.readBytes(in);}
        PublicKey signingKey=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(keyBytes));
        Signature signature=Signature.getInstance("SHA256withRSA");signature.initVerify(signingKey);signature.update(raw);
        if(!signature.verify(ContactsBackup.un64(e.getString("signature"))))throw new SecurityException("Invalid proposal signature");
        JSONObject p=new JSONObject(new String(raw,StandardCharsets.UTF_8));
        if(!request.getString("id").equals(p.getString("id"))||request.getLong("expires")!=p.getLong("expires")||p.getLong("expires")<System.currentTimeMillis()/1000)throw new IllegalStateException("Expired or invalid proposal");
        return p;
    }
    static void review(MainActivity a){
        if(!ContactsBackup.enabled(a)){a.message("Enable private contacts backup first.");return;}
        if(!ContactsBackup.prefs(a).getBoolean("change_review",false)){
            new AlertDialog.Builder(a).setTitle("Review VPS contact changes")
                .setMessage("Register this phone to receive encrypted contact change proposals from your private VPS. Nothing will be edited unless you review the exact change and tap Save to Google. This does not give the server Google credentials.")
                .setNegativeButton("Cancel",null).setPositiveButton("Enable review",(d,w)->fetch(a)).show();
        }else fetch(a);
    }
    static void fetch(MainActivity a){
        if(a.busy)return;a.busy=true;
        ContactsBackup.IO.execute(()->{
            JSONObject proposal=null;boolean ok=false;
            try{
                if(!ContactsBackup.enabled(a))throw new SecurityException();
                KeyStore ks=keys();String token=ContactsBackup.token(a);
                ContactsBackup.post("change-register",new JSONObject().put("public",ContactsBackup.b64(ks.getCertificate(ALIAS).getPublicKey().getEncoded())),token);
                ContactsBackup.prefs(a).edit().putBoolean("change_review",true).apply();
                JSONObject result=ContactsBackup.post("change-next",new JSONObject(),token);
                if(!result.isNull("request"))proposal=open(a,ks,result.getJSONObject("request"));
                ok=true;
            }catch(Exception ignored){}
            final boolean ready=ok; final JSONObject p=proposal;
            a.main.post(()->{a.busy=false;if(a.dead)return;
                if(!ready){a.message("Could not review VPS changes. Check connection or pairing.");return;}
                if(p==null){a.message("Ready to review changes. No pending proposals.");return;}
                show(a,p);
            });
        });
    }
    static void show(MainActivity a,JSONObject p){
        String action=p.optString("action"), name=p.optString("name");
        if(name.trim().isEmpty()||!(action.equals("create")||action.equals("add")||action.equals("replace")||action.equals("delete"))){a.message("Unsupported change.");return;}
        String body=action.equals("delete")?"Delete this entire contact from Google:\n"+name+"\nMatch: "+p.optString("match"):action.equals("create")?"Create a new contact:\n"+name+"\n"+p.optString("email")+"\n"+p.optString("phone"):
            name+"\nMatch: "+p.optString("match")+"\n"+(action.equals("replace")?"Replace "+p.optString("old")+" with: ":"Add "+p.optString("field")+": ")+p.optString("value");
        new AlertDialog.Builder(a).setTitle("Review proposed contact change").setMessage(body+"\n\nOnly your chosen Google account will be edited.").setNegativeButton("Later",null)
            .setNeutralButton("Decline",(d,w)->finish(a,p,false))
            .setPositiveButton(action.equals("delete")?"Delete contact":"Save to Google",(d,w)->a.requireWrite(()->{
                if(action.equals("create"))chooseAccount(a,p);else apply(a,p,null);
            })).show();
    }
    static void chooseAccount(MainActivity a,JSONObject p){
        List<Account> google=new ArrayList<>(a.book.google);
        if(google.isEmpty()){a.message("No Google contact account is available. Add or enable it in Android Settings and try again.");return;}
        if(google.size()==1){Account account=google.get(0);new AlertDialog.Builder(a).setTitle("Save to "+account.name+"?").setMessage(p.optString("name")).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->apply(a,p,account)).show();}
        else{String[] labels=new String[google.size()];for(int i=0;i<labels.length;i++)labels[i]=google.get(i).name;new AlertDialog.Builder(a).setTitle("Choose Google account").setItems(labels,(d,i)->apply(a,p,google.get(i))).show();}
    }
    static boolean same(String a,String b){
        if(a==null||b==null)return false;
        if(a.contains("@")||b.contains("@"))return a.trim().equalsIgnoreCase(b.trim());
        String x=ContactCard.phoneKey(a),y=ContactCard.phoneKey(b);
        return !x.isEmpty()&&x.equals(y);
    }
    static void apply(MainActivity a,JSONObject p,Account account){
        if(a.busy)return;a.busy=true;
        ContactsBackup.IO.execute(()->{
            String error=null;
            try{
                applyLocal(a,p,account,false);
            }catch(Exception e){error=e instanceof IllegalStateException?e.getMessage():"Could not apply the change; no successful save was confirmed.";}
            final String failure=error;
            if(error==null){
                boolean acknowledged=false;try{ack(a,p);acknowledged=true;}catch(Exception ignored){}
                ContactsBackup.sync(a.getApplicationContext());final boolean receipt=acknowledged;
                a.main.post(()->{a.busy=false;if(a.dead)return;a.refresh();a.message((p.optString("action").equals("delete")?"Deleted from Android's Google contact account.":"Saved to Android's Google contact account.")+" Google syncing happens through Android."+(receipt?"":"\nThe VPS receipt has not been confirmed."));});
            }else a.main.post(()->{a.busy=false;if(!a.dead)a.message(failure);});
        });
    }
    static void applyLocal(Context a, JSONObject p, Account account, boolean auto)throws Exception{
                if(!ContactsBackup.enabled(a)||(auto&&!automatic(a))||p.getLong("expires")<System.currentTimeMillis()/1000)throw new SecurityException();
                ContactStore.Book book=ContactStore.read(a);
                String name=p.getString("name"), action=p.getString("action");
                List<ContactStore.Person> matches=new ArrayList<>();
                for(ContactStore.Person person:book.people)if(ContactCard.normalizedName(person.name).equals(ContactCard.normalizedName(name)))matches.add(person);
                if(action.equals("create")){
                    if(account==null||!"com.google".equals(account.type)||!book.google.contains(account))throw new IllegalStateException("Google account unavailable");
                    if(!matches.isEmpty())throw new IllegalStateException("A contact with that name already exists; no duplicate was created.");
                    ContactCard card=new ContactCard();card.full=name;
                    String email=p.optString("email"),phone=p.optString("phone");
                    if(!email.isEmpty())card.emails.add(new ContactCard.Value(email,"Other",false));
                    if(!phone.isEmpty())card.phones.add(new ContactCard.Value(phone,"Mobile",false));
                    if(card.emails.isEmpty()&&card.phones.isEmpty())throw new IllegalArgumentException();
                    if(auto&&!automatic(a))throw new SecurityException();
                    ContactStore.insert(a,card,account);
                }else if(action.equals("delete")){
                    if(!"yes".equals(p.optString("approved"))||(auto&&!allowDelete(a)))throw new SecurityException("Deletion not enabled or approved");
                    String match=p.getString("match");
                    if(matches.size()!=1||match.trim().isEmpty())throw new IllegalStateException("Contact name is ambiguous or missing; nothing deleted.");
                    List<ContactEditStore.Source> sources=ContactEditStore.sources(a,matches.get(0));
                    if(sources.size()!=1)throw new IllegalStateException("Contact has multiple linked records; nothing deleted.");
                    ContactEditStore.Source source=sources.get(0);
                    if(!"com.google".equals(source.type)||(auto&&(account==null||!source.account.equals(account.name))))throw new IllegalStateException("Wrong Google account; nothing deleted.");
                    List<ContactEditStore.Entry> rows=ContactEditStore.load(a,source);
                    boolean matched=false;
                    List<String> values=new ArrayList<>();
                    for(ContactEditStore.Entry e:rows){
                        String prefix=e.mime.equals(Phone.CONTENT_ITEM_TYPE)?"p:":e.mime.equals(Email.CONTENT_ITEM_TYPE)?"e:":null;
                        if(prefix!=null){String val=e.get(Data.DATA1);values.add(prefix+val);if(same(val,match))matched=true;}
                    }
                    Collections.sort(values);
                    byte[] hash=MessageDigest.getInstance("SHA-256").digest(String.join("\u001f",values).getBytes(StandardCharsets.UTF_8));
                    StringBuilder hex=new StringBuilder();for(byte x:hash)hex.append(String.format(Locale.ROOT,"%02x",x&255));
                    if(!matched||!hex.toString().equals(p.optString("expected")))throw new IllegalStateException("Contact changed since approval; nothing deleted.");
                    if(auto&&!allowDelete(a))throw new SecurityException("Deletion disabled");
                    ContactEditStore.deleteOne(a,source);
                }else{
                    if(!action.equals("add")&&!action.equals("replace"))throw new IllegalArgumentException();
                    String match=p.getString("match"),field=p.getString("field"),value=p.getString("value");
                    if(matches.isEmpty()||match.isEmpty()||value.isEmpty()||!(field.equals("email")||field.equals("phone")))throw new IllegalArgumentException();
                    ContactEditStore.Source selected=null; List<ContactEditStore.Entry> selectedRows=null;
                    for(ContactStore.Person person:matches)for(ContactEditStore.Source s:ContactEditStore.sources(a,person))if("com.google".equals(s.type)&&(!auto||s.account.equals(account.name))){
                        List<ContactEditStore.Entry> rows=ContactEditStore.load(a,s);boolean found=false;
                        for(ContactEditStore.Entry e:rows)if((e.mime.equals(Phone.CONTENT_ITEM_TYPE)||e.mime.equals(Email.CONTENT_ITEM_TYPE))&&same(e.get(Data.DATA1),match))found=true;
                        if(found){if(selected!=null)throw new IllegalStateException("Multiple matching Google records; no edit applied.");selected=s;selectedRows=rows;}
                    }
                    if(selected==null)throw new IllegalStateException("Matching Google contact not found; no edit applied.");
                    String mime=field.equals("email")?Email.CONTENT_ITEM_TYPE:Phone.CONTENT_ITEM_TYPE;
                    ContactEditStore.Entry old=null;
                    for(ContactEditStore.Entry e:selectedRows)if(mime.equals(e.mime)){
                        if(same(e.get(Data.DATA1),value))throw new IllegalStateException("That value is already present; no duplicate was created.");
                        if(action.equals("replace")&&same(e.get(Data.DATA1),p.getString("old"))){if(old!=null)throw new IllegalStateException("Multiple matching fields.");old=e;}
                    }
                    if(action.equals("replace")){if(old==null)throw new IllegalStateException("Original value changed; no edit applied.");old.set(Data.DATA1,value);}
                    else{ContactEditStore.Entry e=new ContactEditStore.Entry(0,0,mime);e.set(Data.DATA1,value);e.set(Data.DATA2,String.valueOf(field.equals("email")?Email.TYPE_OTHER:Phone.TYPE_MOBILE));selectedRows.add(e);}
                    if(auto&&!automatic(a))throw new SecurityException();
                    ContactEditStore.save(a,selected,selectedRows);
                }
    }
    static void settings(MainActivity a){
        if(!ContactsBackup.enabled(a)){a.message("Enable private contacts backup first.");return;}
        String account=ContactsBackup.prefs(a).getString("auto_account","");
        String status=ContactsBackup.prefs(a).getString("auto_status","");
        if(automatic(a)){
            String title="VPS contact changes";
            String summary="Automatic updates: ON\nGoogle account: "+account+"\n"+status+"\n\nApproved automatic deletion: "+(allowDelete(a)?"ON":"OFF");
            new AlertDialog.Builder(a).setTitle(title).setMessage(summary)
                .setNegativeButton("Close",null)
                .setNeutralButton("Manage permissions",(d,w)->new AlertDialog.Builder(a).setTitle("Contact change permissions")
                    .setItems(new String[]{allowDelete(a)?"Disable deletion":"Enable deletion","Disable automatic updates"},(dd,i)->{
                        if(i==1){disable(a);settings(a);return;}
                        if(allowDelete(a)){ContactsBackup.prefs(a).edit().putBoolean("allow_approved_deletes",false).commit();settings(a);return;}
                        new AlertDialog.Builder(a).setTitle("Allow individually approved deletion?")
                            .setMessage("A signed request may delete one uniquely matched Google contact after you approve that exact contact to your assistant. No bulk deletion. Linked or changed records are rejected. Deletions may sync to Google. Turn this off anytime.")
                            .setNegativeButton("Cancel",null).setPositiveButton("Enable",(ddd,ww)->{if(automatic(a))ContactsBackup.prefs(a).edit().putBoolean("allow_approved_deletes",true).commit();settings(a);}).show();
                    }).setNegativeButton("Close",null).show())
                .setPositiveButton("Check now",(d,w)->{ContactsBackup.IO.execute(()->{autoPoll(a.getApplicationContext());a.main.post(()->{if(!a.dead)settings(a);});});}).show();
        }else{
            new AlertDialog.Builder(a).setTitle("VPS contact changes").setMessage("Automatic updates: OFF. Review individual proposals manually, or choose a Google account to enable automatic updates.")
                .setNegativeButton("Close",null).setNeutralButton("Review manually",(d,w)->review(a)).setPositiveButton("Enable automatic updates",(d,w)->chooseAutomaticAccount(a)).show();
        }
    }
    static void chooseAutomaticAccount(MainActivity a){
        List<Account> accounts=new ArrayList<>(a.book.google);
        if(accounts.isEmpty()){a.message("No Google account found. Enable Google Contacts sync in Settings.");return;}
        if(accounts.size()==1)confirmAutomatic(a,accounts.get(0));
        else{String[] labels=new String[accounts.size()];for(int i=0;i<labels.length;i++)labels[i]=accounts.get(i).name;new AlertDialog.Builder(a).setTitle("Choose Google account").setItems(labels,(d,i)->confirmAutomatic(a,accounts.get(i))).show();}
    }
    static void confirmAutomatic(MainActivity a,Account account){
        new AlertDialog.Builder(a).setTitle("Enable automatic contact changes?")
            .setMessage("Signed VPS requests may create contacts or add/replace a phone number or email in "+account.name+" without asking again. Existing contacts must match uniquely and original fields must still match. Deletion requires separate opt-in. No bulk edits. Turn this off at any time in VPS contact changes. Android controls Google sync and background timing.")
            .setNegativeButton("Cancel",null).setPositiveButton("Enable",(d,w)->a.requireWrite(()->{
                ContactsBackup.IO.execute(()->{
                    boolean ok=false;try{
                        KeyStore ks=keys();ContactsBackup.post("change-register",new JSONObject().put("public",ContactsBackup.b64(ks.getCertificate(ALIAS).getPublicKey().getEncoded())),ContactsBackup.token(a));
                        if(!ContactsBackup.enabled(a))throw new SecurityException();
                        ContactsBackup.prefs(a).edit().putBoolean("change_review",true).putString("auto_account",account.name).putBoolean("auto_changes",true).putString("auto_status","Ready for changes").apply();
                        schedule(a);ok=true;autoPoll(a.getApplicationContext());
                    }catch(Exception ignored){}
                    final boolean ready=ok;a.main.post(()->{if(!a.dead){if(!ready)a.message("Could not enable automatic updates. Check pairing and connection.");else settings(a);}});
                });
            })).show();
    }
    static void disable(Context c){
        ContactsBackup.prefs(c).edit().putBoolean("auto_changes",false).putBoolean("allow_approved_deletes",false).remove("auto_account").apply();
        c.getSystemService(JobScheduler.class).cancel(AUTO_JOB);
    }
    static void schedule(Context c){
        if(!automatic(c))return;
        JobScheduler j=c.getSystemService(JobScheduler.class);
        if(j.getPendingJob(AUTO_JOB)==null)j.schedule(new JobInfo.Builder(AUTO_JOB,new ComponentName(c,ContactsBackupJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(15*60*1000L).build());
    }
    static boolean autoPoll(Context c){
        if(!automatic(c)||c.checkSelfPermission(Manifest.permission.WRITE_CONTACTS)!=PackageManager.PERMISSION_GRANTED)return true;
        try{
            String token=ContactsBackup.token(c);
            KeyStore ks=keys();
            JSONObject response=ContactsBackup.post("change-next",new JSONObject(),token);
            if(response.isNull("request"))return true;
            JSONObject p=open(c,ks,response.getJSONObject("request"));
            if(!automatic(c))return true;
            String id=p.getString("id");
            if(id.equals(ContactsBackup.prefs(c).getString("last_auto_applied",""))){ack(c,p);return true;}
            String account=ContactsBackup.prefs(c).getString("auto_account","");
            if(account.isEmpty())throw new IllegalStateException();
            try{
                applyLocal(c,p,new Account(account,"com.google"),true);
            }catch(Exception conflict){
                ContactsBackup.prefs(c).edit().putString("auto_status","A request could not be applied safely. Disable automatic updates to review it manually.").apply();return true;
            }
            ContactsBackup.prefs(c).edit().putString("last_auto_applied",id).putString("auto_status","Last request saved to Android Google account").commit();
            ack(c,p);
            ContactsBackup.sync(c);return true;
        }catch(Exception e){ContactsBackup.prefs(c).edit().putString("auto_status","Waiting for connection or valid signed proposal").apply();return false;}
    }
    static void ack(Context c,JSONObject p)throws Exception{
        ContactsBackup.post("change-ack",new JSONObject().put("id",p.getString("id")),ContactsBackup.token(c));
    }
    static void finish(MainActivity a,JSONObject p,boolean applied){
        ContactsBackup.IO.execute(()->{boolean ok=false;try{ack(a,p);ok=true;}catch(Exception ignored){}final boolean success=ok;a.main.post(()->{if(!a.dead)a.message(success?"Proposal declined. No contact was changed.":"Couldn't confirm the decline; try again.");});});
    }
}
