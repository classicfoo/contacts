package com.classicfoo.contacts;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.*;
import android.provider.ContactsContract.CommonDataKinds.*;
import java.util.*;

/** Edits individual Data rows on one original RawContact. Never replaces a contact. */
final class ContactEditStore {
    static final class Source {
        long id, version, contactId;
        String account, type;
        String label(){return account.isEmpty()?"Device only":account;}
    }
    static final class Entry {
        final long id, version;
        final String mime;
        final Map<String,String> original = new LinkedHashMap<>(), edited = new LinkedHashMap<>();
        boolean removed;
        Entry(long id,long version,String mime){this.id=id;this.version=version;this.mime=mime;}
        String get(String key){return edited.getOrDefault(key,"");}
        void set(String key,String value){edited.put(key,value==null?"":value);}
        Map<String,String> changes(){return ContactEditDiff.changed(original,edited);}
        boolean hasContent(){
            for(Map.Entry<String,String> e:edited.entrySet()){
                String k=e.getKey();
                if((mime.equals(Phone.CONTENT_ITEM_TYPE)||mime.equals(Email.CONTENT_ITEM_TYPE)||mime.equals(Website.CONTENT_ITEM_TYPE)||mime.equals(Event.CONTENT_ITEM_TYPE)||mime.equals(Nickname.CONTENT_ITEM_TYPE)||mime.equals(StructuredPostal.CONTENT_ITEM_TYPE))&&(k.equals(Data.DATA2)||k.equals(Data.DATA3)))continue;
                if(mime.equals(Organization.CONTENT_ITEM_TYPE)&&(k.equals(Data.DATA2)||k.equals(Data.DATA3)))continue;
                if(!e.getValue().trim().isEmpty())return true;
            }
            return false;
        }
        boolean dirty(){return id==0?!removed&&hasContent():removed||!changes().isEmpty();}
    }
    static final String[] KINDS={StructuredName.CONTENT_ITEM_TYPE,Phone.CONTENT_ITEM_TYPE,Email.CONTENT_ITEM_TYPE,Organization.CONTENT_ITEM_TYPE,Nickname.CONTENT_ITEM_TYPE,Note.CONTENT_ITEM_TYPE,Website.CONTENT_ITEM_TYPE,StructuredPostal.CONTENT_ITEM_TYPE,Event.CONTENT_ITEM_TYPE};
    static final String[] COLS={Data.DATA1,Data.DATA2,Data.DATA3,Data.DATA4,Data.DATA5,Data.DATA6,Data.DATA7,Data.DATA8,Data.DATA9,Data.DATA10};
    static List<Source> sources(Context context,ContactStore.Person person)throws Exception{
        Uri resolved=Contacts.lookupContact(context.getContentResolver(),person.uri());
        if(resolved==null)throw new IllegalStateException("Contact no longer exists");
        long id=ContentUris.parseId(resolved);
        List<Source> result=new ArrayList<>();
        try(Cursor c=context.getContentResolver().query(RawContacts.CONTENT_URI,new String[]{RawContacts._ID,RawContacts.VERSION,RawContacts.ACCOUNT_NAME,RawContacts.ACCOUNT_TYPE},RawContacts.CONTACT_ID+"=? AND "+RawContacts.DELETED+"=0",new String[]{String.valueOf(id)},RawContacts._ID+" ASC")){
            if(c==null)throw new IllegalStateException("Cannot load contact");
            while(c.moveToNext()){Source s=new Source();s.id=c.getLong(0);s.version=c.getLong(1);s.contactId=id;s.account=ContactStore.str(c,2);s.type=ContactStore.str(c,3);result.add(s);}
        }
        return result;
    }
    static List<Entry> load(Context context, Source source)throws Exception{
        List<Entry> result=new ArrayList<>();
        List<String> projection=new ArrayList<>(Arrays.asList(Data._ID,Data.DATA_VERSION,Data.MIMETYPE));projection.addAll(Arrays.asList(COLS));
        String in=String.join(",",Collections.nCopies(KINDS.length,"?"));
        List<String> args=new ArrayList<>();args.add(String.valueOf(source.id));args.addAll(Arrays.asList(KINDS));
        try(Cursor c=context.getContentResolver().query(Data.CONTENT_URI,projection.toArray(new String[0]),Data.RAW_CONTACT_ID+"=? AND "+Data.MIMETYPE+" IN ("+in+")",args.toArray(new String[0]),Data._ID+" ASC")){
            if(c==null)throw new IllegalStateException("Cannot read fields");
            while(c.moveToNext()){
                Entry e=new Entry(c.getLong(0),c.getLong(1),ContactStore.str(c,2));
                for(int i=0;i<COLS.length;i++)e.original.put(COLS[i],ContactStore.str(c,i+3));
                e.edited.putAll(e.original);result.add(e);
            }
        }
        return result;
    }
    // Delete a single original Google raw record only after exact version and account assertions.
    static void deleteOne(Context context,Source source)throws Exception{
        if(!"com.google".equals(source.type)||source.account.isEmpty())throw new SecurityException("Not an editable Google contact");
        ArrayList<ContentProviderOperation> ops=new ArrayList<>();
        String rawWhere=RawContacts._ID+"=? AND "+RawContacts.VERSION+"=? AND "+RawContacts.CONTACT_ID+"=? AND "+RawContacts.ACCOUNT_NAME+"=? AND "+RawContacts.ACCOUNT_TYPE+"=? AND "+RawContacts.DELETED+"=0";
        String[] args={String.valueOf(source.id),String.valueOf(source.version),String.valueOf(source.contactId),source.account,source.type};
        ops.add(ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI).withSelection(RawContacts.CONTACT_ID+"=? AND "+RawContacts.DELETED+"=0",new String[]{String.valueOf(source.contactId)}).withExpectedCount(1).build());
        ops.add(ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI).withSelection(rawWhere,args).withExpectedCount(1).build());
        ops.add(ContentProviderOperation.newDelete(RawContacts.CONTENT_URI).withSelection(rawWhere,args).withExpectedCount(1).build());
        context.getContentResolver().applyBatch(ContactsContract.AUTHORITY,ops);
    }
    static boolean dirty(List<Entry> rows){for(Entry e:rows)if(e.dirty())return true;return false;}
    static void save(Context context,Source source,List<Entry> rows)throws Exception{
        if(!dirty(rows))return;
        ArrayList<ContentProviderOperation> ops=new ArrayList<>();
        // Abort if the selected raw contact has been edited, merged or removed since opening.
        ops.add(ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI)
            .withSelection(RawContacts._ID+"=? AND "+RawContacts.VERSION+"=? AND "+RawContacts.CONTACT_ID+"=? AND "+RawContacts.DELETED+"=0",new String[]{String.valueOf(source.id),String.valueOf(source.version),String.valueOf(source.contactId)})
            .withExpectedCount(1).build());
        for(Entry e:rows){
            if(!e.dirty())continue;
            if(e.id==0){
                ContentValues v=new ContentValues();v.put(Data.RAW_CONTACT_ID,source.id);v.put(Data.MIMETYPE,e.mime);
                for(Map.Entry<String,String> p:e.edited.entrySet())if(!p.getValue().isEmpty())v.put(p.getKey(),p.getValue());
                ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValues(v).build());
            }else{
                String where=Data._ID+"=? AND "+Data.RAW_CONTACT_ID+"=? AND "+Data.DATA_VERSION+"=?";
                String[] args={String.valueOf(e.id),String.valueOf(source.id),String.valueOf(e.version)};
                if(e.removed)ops.add(ContentProviderOperation.newDelete(Data.CONTENT_URI).withSelection(where,args).withExpectedCount(1).build());
                else{
                    ContentValues v=new ContentValues();
                    for(Map.Entry<String,String> p:e.changes().entrySet()){
                        // Only touched fields; leave type, primary flags, phonetics and custom metadata intact.
                        if(p.getValue().isEmpty())v.putNull(p.getKey());else v.put(p.getKey(),p.getValue());
                    }
                    ops.add(ContentProviderOperation.newUpdate(Data.CONTENT_URI).withSelection(where,args).withValues(v).withExpectedCount(1).build());
                }
            }
        }
        if(ops.size()>151)throw new IllegalArgumentException("Too many changes");
        context.getContentResolver().applyBatch(ContactsContract.AUTHORITY,ops);
    }
}
