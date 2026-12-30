package com.classicfoo.contacts;
import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.*;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.*;
import android.provider.ContactsContract.CommonDataKinds.*;
import java.io.ByteArrayOutputStream;
import java.util.*;

final class ContactStore {
    static class Person {
        long id; String lookup,name,sort,thumbnail; boolean starred; final Set<Long> groups=new HashSet<>(); final List<String> phones=new ArrayList<>(),emails=new ArrayList<>();
        Uri uri(){return Contacts.getLookupUri(id,lookup);}
        String searchText(){return ContactCard.normalizedName(name+" "+sort+" "+String.join(" ",phones)+" "+String.join(" ",emails));}
        ContactCard card(){ContactCard c=new ContactCard();c.full=name;for(String p:phones)c.phones.add(new ContactCard.Value(p,"",false));for(String e:emails)c.emails.add(new ContactCard.Value(e,"",false));return c;}
    }
    static final class Book {
        final List<Person> people=new ArrayList<>(); final Map<Long,String> groups=new LinkedHashMap<>(); final List<Account> google=new ArrayList<>();
        Set<String> duplicateKeys(){Set<String> keys=new HashSet<>();for(Person p:people)keys.addAll(p.card().keys());return keys;}
    }
    static final class Field {
        final String label,value,mime;
        Field(String l,String v,String m){label=l;value=v;mime=m;}
    }
    static final class Detail {
        final List<Field> fields=new ArrayList<>(); final Set<String> accounts=new LinkedHashSet<>(); final List<Long> rawIds=new ArrayList<>();
    }
    static String str(Cursor c,int i){return c.isNull(i)?"":c.getString(i);}
    static Book read(Context ctx)throws Exception {
        Book b=new Book();ContentResolver r=ctx.getContentResolver();Map<Long,Person> map=new HashMap<>();
        try(Cursor c=r.query(Contacts.CONTENT_URI,new String[]{Contacts._ID,Contacts.LOOKUP_KEY,Contacts.DISPLAY_NAME_PRIMARY,Contacts.SORT_KEY_PRIMARY,Contacts.PHOTO_THUMBNAIL_URI,Contacts.STARRED},null,null,Contacts.SORT_KEY_PRIMARY+" COLLATE LOCALIZED ASC")){
            if(c==null)throw new IllegalStateException("Contacts unavailable");
            while(c.moveToNext()){Person p=new Person();p.id=c.getLong(0);p.lookup=str(c,1);p.name=str(c,2);p.sort=str(c,3);p.thumbnail=str(c,4);p.starred=c.getInt(5)!=0;if(p.name.isEmpty())p.name="Unnamed contact";map.put(p.id,p);b.people.add(p);}
        }
        try(Cursor c=r.query(Data.CONTENT_URI,new String[]{Data.CONTACT_ID,Data.MIMETYPE,Data.DATA1},Data.MIMETYPE+" IN (?,?,?)",new String[]{Phone.CONTENT_ITEM_TYPE,Email.CONTENT_ITEM_TYPE,GroupMembership.CONTENT_ITEM_TYPE},null)){
            if(c!=null)while(c.moveToNext()){Person p=map.get(c.getLong(0));if(p==null)continue;String mime=str(c,1),v=str(c,2);if(v.isEmpty())continue;if(mime.equals(Phone.CONTENT_ITEM_TYPE)){if(!p.phones.contains(v))p.phones.add(v);}else if(mime.equals(Email.CONTENT_ITEM_TYPE)){if(!p.emails.contains(v))p.emails.add(v);}else try{p.groups.add(Long.parseLong(v));}catch(NumberFormatException ignored){}}
        }
        try(Cursor c=r.query(Groups.CONTENT_URI,new String[]{Groups._ID,Groups.TITLE},Groups.DELETED+"=0 AND "+Groups.AUTO_ADD+"=0 AND "+Groups.FAVORITES+"=0",null,Groups.TITLE+" COLLATE LOCALIZED ASC")){
            if(c!=null)while(c.moveToNext())b.groups.put(c.getLong(0),str(c,1));
        }catch(Exception ignored){}
        LinkedHashSet<Account> accounts=new LinkedHashSet<>();
        try{accounts.addAll(Arrays.asList(AccountManager.get(ctx).getAccountsByType("com.google")));}catch(Exception ignored){}
        try(Cursor c=r.query(RawContacts.CONTENT_URI,new String[]{RawContacts.ACCOUNT_NAME,RawContacts.ACCOUNT_TYPE},RawContacts.DELETED+"=0 AND "+RawContacts.ACCOUNT_TYPE+"=?",new String[]{"com.google"},null)){
            if(c!=null)while(c.moveToNext()){String a=str(c,0);if(!a.isEmpty())accounts.add(new Account(a,"com.google"));}
        }catch(Exception ignored){}
        b.google.addAll(accounts);b.google.sort(Comparator.comparing(a->a.name.toLowerCase(Locale.ROOT)));return b;
    }
    static Detail detail(Context ctx,Person p)throws Exception{
        ContentResolver r=ctx.getContentResolver();Detail d=new Detail();
        try(Cursor c=r.query(RawContacts.CONTENT_URI,new String[]{RawContacts._ID,RawContacts.ACCOUNT_NAME,RawContacts.ACCOUNT_TYPE},RawContacts.CONTACT_ID+"=? AND "+RawContacts.DELETED+"=0",new String[]{String.valueOf(p.id)},null)){
            if(c!=null)while(c.moveToNext()){d.rawIds.add(c.getLong(0));String a=str(c,1);d.accounts.add(a.isEmpty()?"Device only":a);}
        }
        String[] cols={Data.MIMETYPE,Data.DATA1,Data.DATA2,Data.DATA3,Data.DATA4,Data.DATA5,Data.DATA6,Data.DATA7,Data.DATA8,Data.DATA9};
        try(Cursor c=r.query(Data.CONTENT_URI,cols,Data.CONTACT_ID+"=?",new String[]{String.valueOf(p.id)},Data.IS_SUPER_PRIMARY+" DESC, "+Data.IS_PRIMARY+" DESC")){
            if(c==null)throw new IllegalStateException("Cannot open contact");
            Set<String> seen=new HashSet<>();
            while(c.moveToNext()){String mime=str(c,0),v=str(c,1),label="";
                if(mime.equals(Phone.CONTENT_ITEM_TYPE))label=Phone.getTypeLabel(ctx.getResources(),c.getInt(2),str(c,3)).toString();
                else if(mime.equals(Email.CONTENT_ITEM_TYPE))label=Email.getTypeLabel(ctx.getResources(),c.getInt(2),str(c,3)).toString();
                else if(mime.equals(StructuredPostal.CONTENT_ITEM_TYPE)){label=StructuredPostal.getTypeLabel(ctx.getResources(),c.getInt(2),str(c,3)).toString();if(v.isEmpty())v=String.join(", ",Arrays.asList(str(c,4),str(c,7),str(c,8),str(c,9))).replaceAll("^(, )+|(, )+$","");}
                else if(mime.equals(Organization.CONTENT_ITEM_TYPE)){label="Organisation";v=(v+"\n"+str(c,4)+" "+str(c,5)).trim();}
                else if(mime.equals(Website.CONTENT_ITEM_TYPE))label="Website";
                else if(mime.equals(Note.CONTENT_ITEM_TYPE))label="Notes";
                else if(mime.equals(Nickname.CONTENT_ITEM_TYPE))label="Nickname";
                else if(mime.equals(Event.CONTENT_ITEM_TYPE))label=Event.getTypeLabel(ctx.getResources(),c.getInt(2),str(c,3)).toString();
                else if(mime.equals(StructuredName.CONTENT_ITEM_TYPE)){label="Name";v=String.join(" ",Arrays.asList(str(c,4),str(c,2),str(c,5),str(c,3),str(c,6))).trim().replaceAll(" +"," ");if(v.isEmpty()||v.equals(p.name))continue;}
                else continue;
                if(!v.isEmpty()&&seen.add(mime+"|"+label+"|"+v))d.fields.add(new Field(label,v,mime));
            }
        }
        return d;
    }
    static void favorite(Context ctx,Person p,boolean starred)throws Exception{ContentValues v=new ContentValues();v.put(Contacts.STARRED,starred?1:0);if(ctx.getContentResolver().update(p.uri(),v,null,null)<1)throw new IllegalStateException("Contact no longer exists");}
    private static ContentValues values(String mime){ContentValues v=new ContentValues();v.put(Data.MIMETYPE,mime);return v;}
    private static void put(ContentValues v,String k,String x){if(x!=null&&!x.trim().isEmpty())v.put(k,x);}
    private static void add(ArrayList<ContentProviderOperation> ops,ContentValues v){ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID,0).withValues(v).build());}
    private static int phoneType(String l){String s=l.toLowerCase(Locale.ROOT);if(s.contains("fax")&&s.contains("work"))return Phone.TYPE_FAX_WORK;if(s.contains("fax")&&s.contains("home"))return Phone.TYPE_FAX_HOME;if(s.contains("fax"))return Phone.TYPE_OTHER_FAX;if(s.contains("cell")||s.contains("mobile"))return Phone.TYPE_MOBILE;if(s.contains("home"))return Phone.TYPE_HOME;if(s.contains("work"))return Phone.TYPE_WORK;if(s.contains("pager"))return Phone.TYPE_PAGER;return s.isEmpty()?Phone.TYPE_OTHER:Phone.TYPE_CUSTOM;}
    private static int mailType(String l){String s=l.toLowerCase(Locale.ROOT);return s.contains("home")?Email.TYPE_HOME:s.contains("work")?Email.TYPE_WORK:s.contains("mobile")?Email.TYPE_MOBILE:s.isEmpty()?Email.TYPE_OTHER:Email.TYPE_CUSTOM;}
    private static int postalType(String l){String s=l.toLowerCase(Locale.ROOT);return s.contains("home")?StructuredPostal.TYPE_HOME:s.contains("work")?StructuredPostal.TYPE_WORK:s.isEmpty()?StructuredPostal.TYPE_OTHER:StructuredPostal.TYPE_CUSTOM;}
    static Uri insert(Context ctx,ContactCard card,Account account)throws Exception{
        if(!card.usable())throw new IllegalArgumentException("Contact has no usable information");
        ArrayList<ContentProviderOperation> ops=new ArrayList<>();ContentValues raw=new ContentValues();
        if(account==null){raw.putNull(RawContacts.ACCOUNT_NAME);raw.putNull(RawContacts.ACCOUNT_TYPE);}else{raw.put(RawContacts.ACCOUNT_NAME,account.name);raw.put(RawContacts.ACCOUNT_TYPE,account.type);}
        ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValues(raw).build());
        ContentValues n=values(StructuredName.CONTENT_ITEM_TYPE);
        put(n,StructuredName.DISPLAY_NAME,card.full.trim().isEmpty()?card.name():card.full);put(n,StructuredName.GIVEN_NAME,card.given);put(n,StructuredName.MIDDLE_NAME,card.middle);put(n,StructuredName.FAMILY_NAME,card.family);put(n,StructuredName.PREFIX,card.prefix);put(n,StructuredName.SUFFIX,card.suffix);add(ops,n);
        for(ContactCard.Value x:card.phones){ContentValues v=values(Phone.CONTENT_ITEM_TYPE);put(v,Phone.NUMBER,x.value);int type=phoneType(x.label);v.put(Phone.TYPE,type);if(type==Phone.TYPE_CUSTOM)put(v,Phone.LABEL,x.label);if(x.preferred)v.put(Data.IS_PRIMARY,1);add(ops,v);}
        for(ContactCard.Value x:card.emails){ContentValues v=values(Email.CONTENT_ITEM_TYPE);put(v,Email.ADDRESS,x.value);int type=mailType(x.label);v.put(Email.TYPE,type);if(type==Email.TYPE_CUSTOM)put(v,Email.LABEL,x.label);if(x.preferred)v.put(Data.IS_PRIMARY,1);add(ops,v);}
        for(ContactCard.Postal p:card.addresses){ContentValues v=values(StructuredPostal.CONTENT_ITEM_TYPE);int t=postalType(p.label);v.put(StructuredPostal.TYPE,t);if(t==StructuredPostal.TYPE_CUSTOM)put(v,StructuredPostal.LABEL,p.label);put(v,StructuredPostal.FORMATTED_ADDRESS,p.formatted);put(v,StructuredPostal.STREET,p.street);put(v,StructuredPostal.POBOX,p.poBox);put(v,StructuredPostal.NEIGHBORHOOD,p.neighborhood);put(v,StructuredPostal.CITY,p.city);put(v,StructuredPostal.REGION,p.region);put(v,StructuredPostal.POSTCODE,p.postcode);put(v,StructuredPostal.COUNTRY,p.country);add(ops,v);}
        if(!card.company.trim().isEmpty()||!card.department.trim().isEmpty()||!card.title.trim().isEmpty()){ContentValues v=values(Organization.CONTENT_ITEM_TYPE);put(v,Organization.COMPANY,card.company);put(v,Organization.DEPARTMENT,card.department);put(v,Organization.TITLE,card.title);add(ops,v);}
        if(!card.nickname.trim().isEmpty()){ContentValues v=values(Nickname.CONTENT_ITEM_TYPE);put(v,Nickname.NAME,card.nickname);add(ops,v);}
        if(!card.note.trim().isEmpty()){ContentValues v=values(Note.CONTENT_ITEM_TYPE);put(v,Note.NOTE,card.note);add(ops,v);}
        for(ContactCard.Value w:card.websites){ContentValues v=values(Website.CONTENT_ITEM_TYPE);put(v,Website.URL,w.value);add(ops,v);}
        for(String[] e:new String[][]{{card.birthday,String.valueOf(Event.TYPE_BIRTHDAY)},{card.anniversary,String.valueOf(Event.TYPE_ANNIVERSARY)}})if(!e[0].trim().isEmpty()){ContentValues v=values(Event.CONTENT_ITEM_TYPE);put(v,Event.START_DATE,e[0]);v.put(Event.TYPE,Integer.parseInt(e[1]));add(ops,v);}
        if(card.photo!=null){byte[] small=thumbnail(card.photo);if(small==null)throw new IllegalArgumentException("Embedded contact photo cannot be decoded");ContentValues v=values(Photo.CONTENT_ITEM_TYPE);v.put(Photo.PHOTO,small);add(ops,v);}
        if(ops.size()>150)throw new IllegalArgumentException("Contact contains too many fields");
        ContentProviderResult[] results=ctx.getContentResolver().applyBatch(ContactsContract.AUTHORITY,ops);
        if(results.length!=ops.size()||results[0].uri==null)throw new IllegalStateException("Contact was not confirmed");
        return results[0].uri;
    }
    static byte[] thumbnail(byte[] image){try{BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(image,0,image.length,o);if(o.outWidth<=0||o.outHeight<=0)return null;int sample=1;while(Math.max(o.outWidth,o.outHeight)/sample>640)sample*=2;o.inJustDecodeBounds=false;o.inSampleSize=sample;Bitmap b=BitmapFactory.decodeByteArray(image,0,image.length,o);if(b==null)return null;ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,85,out);b.recycle();byte[] result=out.toByteArray();return result.length<=256*1024?result:null;}catch(Exception|OutOfMemoryError ex){return null;}}
}
