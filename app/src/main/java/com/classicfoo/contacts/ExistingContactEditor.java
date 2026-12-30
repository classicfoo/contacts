package com.classicfoo.contacts;

import android.app.AlertDialog;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.CommonDataKinds.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class ExistingContactEditor {
    final MainActivity a;
    final ContactStore.Person person;
    final ContactEditStore.Source source;
    final List<ContactEditStore.Entry> entries;
    final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS;
    final int MULTI=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    ExistingContactEditor(MainActivity a,ContactStore.Person p,ContactEditStore.Source s,List<ContactEditStore.Entry> e){this.a=a;person=p;source=s;entries=e;}
    void show(){
        a.screen="edit_existing";a.base();
        LinearLayout header=a.header("Edit contact",true);header.addView(a.action("Save",this::save));
        LinearLayout content=a.scroll();a.pad(content,20,6);
        TextView account=a.txt("Saved to: "+source.label(),14,MainActivity.MUTED,false);a.pad(account,12,12);account.setBackground(a.bg(MainActivity.PALE,10));content.addView(account);
        for(String mime:ContactEditStore.KINDS){
            TextView section=a.txt(title(mime),15,MainActivity.INK,true);a.pad(section,0,15);content.addView(section);
            LinearLayout container=a.col();content.addView(container);
            boolean found=false;
            for(ContactEditStore.Entry e:entries)if(!e.removed&&mime.equals(e.mime)){render(container,e);found=true;}
            if(mime.equals(StructuredName.CONTENT_ITEM_TYPE)){
                if(!found){ContactEditStore.Entry e=create(mime);entries.add(e);render(container,e);}
            }else{
                content.addView(a.action("+ Add "+title(mime).toLowerCase(Locale.ROOT),()->{ContactEditStore.Entry e=create(mime);entries.add(e);render(container,e);}));
            }
            a.line(content);
        }
        TextView footer=a.txt("Other contact information, photos and groups are preserved.",13,MainActivity.MUTED,false);a.pad(footer,0,15);content.addView(footer);
        content.addView(a.action("Cancel",this::cancel));
    }
    String title(String mime){
        if(mime.equals(StructuredName.CONTENT_ITEM_TYPE))return "Name";
        if(mime.equals(Phone.CONTENT_ITEM_TYPE))return "Phone";
        if(mime.equals(Email.CONTENT_ITEM_TYPE))return "Email";
        if(mime.equals(Organization.CONTENT_ITEM_TYPE))return "Organisation";
        if(mime.equals(Nickname.CONTENT_ITEM_TYPE))return "Nickname";
        if(mime.equals(Note.CONTENT_ITEM_TYPE))return "Notes";
        if(mime.equals(Website.CONTENT_ITEM_TYPE))return "Website";
        if(mime.equals(StructuredPostal.CONTENT_ITEM_TYPE))return "Address";
        return "Date";
    }
    ContactEditStore.Entry create(String mime){
        ContactEditStore.Entry e=new ContactEditStore.Entry(0,0,mime);
        if(mime.equals(Phone.CONTENT_ITEM_TYPE))e.set(Data.DATA2,String.valueOf(Phone.TYPE_MOBILE));
        else if(mime.equals(Email.CONTENT_ITEM_TYPE))e.set(Data.DATA2,String.valueOf(Email.TYPE_HOME));
        else if(mime.equals(Website.CONTENT_ITEM_TYPE))e.set(Data.DATA2,String.valueOf(Website.TYPE_OTHER));
        else if(mime.equals(StructuredPostal.CONTENT_ITEM_TYPE))e.set(Data.DATA2,String.valueOf(StructuredPostal.TYPE_HOME));
        else if(mime.equals(Event.CONTENT_ITEM_TYPE))e.set(Data.DATA2,String.valueOf(Event.TYPE_BIRTHDAY));
        else if(mime.equals(Nickname.CONTENT_ITEM_TYPE))e.set(Data.DATA2,String.valueOf(Nickname.TYPE_DEFAULT));
        else if(mime.equals(Organization.CONTENT_ITEM_TYPE))e.set(Data.DATA2,String.valueOf(Organization.TYPE_WORK));
        return e;
    }
    EditText field(LinearLayout parent,ContactEditStore.Entry e,String key,String label,int input){
        EditText view=a.field(parent,null,label,e.get(key),input);
        view.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){e.set(key,s.toString());}
            public void afterTextChanged(Editable s){}
        });return view;
    }
    void render(LinearLayout container,ContactEditStore.Entry e){
        LinearLayout box=a.col();a.pad(box,0,6);container.addView(box);
        String m=e.mime;
        if(m.equals(StructuredName.CONTENT_ITEM_TYPE)){
            field(box,e,StructuredName.DISPLAY_NAME,"Full name",TEXT);
            LinearLayout structured=a.col();
            TextView toggle=a.action("Name details  ▾",()->{boolean showing=structured.getVisibility()==View.VISIBLE;structured.setVisibility(showing?View.GONE:View.VISIBLE);});toggle.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);box.addView(toggle);
            box.addView(structured);structured.setVisibility(View.GONE);
            field(structured,e,StructuredName.PREFIX,"Prefix",TEXT);
            field(structured,e,StructuredName.GIVEN_NAME,"Given name",TEXT);
            field(structured,e,StructuredName.MIDDLE_NAME,"Middle name",TEXT);
            field(structured,e,StructuredName.FAMILY_NAME,"Family name",TEXT);
            field(structured,e,StructuredName.SUFFIX,"Suffix",TEXT);
            return;
        }
        LinearLayout top=a.row();box.addView(top);
        if(m.equals(Phone.CONTENT_ITEM_TYPE)||m.equals(Email.CONTENT_ITEM_TYPE)||m.equals(Website.CONTENT_ITEM_TYPE)||m.equals(StructuredPostal.CONTENT_ITEM_TYPE)||m.equals(Event.CONTENT_ITEM_TYPE)){
            TextView label=a.action(typeLabel(e)+"  ▾",()->chooseType(e,top));label.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);top.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        }else{top.addView(a.txt(title(m),13,MainActivity.MUTED,false),new LinearLayout.LayoutParams(0,-2,1));}
        a.addIcon(top,R.drawable.ic_x,"Remove "+title(m).toLowerCase(Locale.ROOT),()->{e.removed=true;container.removeView(box);});
        if(m.equals(Phone.CONTENT_ITEM_TYPE))field(box,e,Phone.NUMBER,"Phone number",InputType.TYPE_CLASS_PHONE);
        else if(m.equals(Email.CONTENT_ITEM_TYPE))field(box,e,Email.ADDRESS,"Email address",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        else if(m.equals(Organization.CONTENT_ITEM_TYPE)){
            field(box,e,Organization.COMPANY,"Organisation",TEXT);
            field(box,e,Organization.TITLE,"Job title",TEXT);
            field(box,e,Organization.DEPARTMENT,"Department",TEXT);
        }else if(m.equals(Nickname.CONTENT_ITEM_TYPE))field(box,e,Nickname.NAME,"Nickname",TEXT);
        else if(m.equals(Note.CONTENT_ITEM_TYPE))field(box,e,Note.NOTE,"Notes",MULTI);
        else if(m.equals(Website.CONTENT_ITEM_TYPE))field(box,e,Website.URL,"Website URL",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        else if(m.equals(Event.CONTENT_ITEM_TYPE))field(box,e,Event.START_DATE,"Date (YYYY-MM-DD or --MM-DD)",InputType.TYPE_CLASS_TEXT);
        else{
            field(box,e,StructuredPostal.FORMATTED_ADDRESS,"Address",MULTI);
            LinearLayout parts=a.col();TextView toggle=a.action("Address details  ▾",()->parts.setVisibility(parts.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));box.addView(toggle);box.addView(parts);parts.setVisibility(View.GONE);
            field(parts,e,StructuredPostal.STREET,"Street",TEXT);field(parts,e,StructuredPostal.POBOX,"PO box",TEXT);
            field(parts,e,StructuredPostal.NEIGHBORHOOD,"Neighbourhood",TEXT);field(parts,e,StructuredPostal.CITY,"City",TEXT);
            field(parts,e,StructuredPostal.REGION,"State / region",TEXT);field(parts,e,StructuredPostal.POSTCODE,"Postcode",TEXT);field(parts,e,StructuredPostal.COUNTRY,"Country",TEXT);
        }
    }
    String typeLabel(ContactEditStore.Entry e){
        int t;try{t=Integer.parseInt(e.get(Data.DATA2));}catch(Exception ex){t=0;}
        String m=e.mime,l=e.get(Data.DATA3);
        if(m.equals(Phone.CONTENT_ITEM_TYPE))return Phone.getTypeLabel(a.getResources(),t,l).toString();
        if(m.equals(Email.CONTENT_ITEM_TYPE))return Email.getTypeLabel(a.getResources(),t,l).toString();
        if(m.equals(StructuredPostal.CONTENT_ITEM_TYPE))return StructuredPostal.getTypeLabel(a.getResources(),t,l).toString();
        if(m.equals(Event.CONTENT_ITEM_TYPE))return Event.getTypeLabel(a.getResources(),t,l).toString();
        if(t==Website.TYPE_CUSTOM&&!l.isEmpty())return l;
        switch(t){case Website.TYPE_HOMEPAGE:return "Homepage";case Website.TYPE_BLOG:return "Blog";case Website.TYPE_PROFILE:return "Profile";case Website.TYPE_HOME:return "Home";case Website.TYPE_WORK:return "Work";case Website.TYPE_FTP:return "FTP";default:return "Other";}
    }
    void chooseType(ContactEditStore.Entry e,LinearLayout top){
        String m=e.mime;int[] types;
        if(m.equals(Phone.CONTENT_ITEM_TYPE))types=new int[]{Phone.TYPE_MOBILE,Phone.TYPE_HOME,Phone.TYPE_WORK,Phone.TYPE_MAIN,Phone.TYPE_FAX_WORK,Phone.TYPE_FAX_HOME,Phone.TYPE_PAGER,Phone.TYPE_OTHER,Phone.TYPE_CUSTOM};
        else if(m.equals(Email.CONTENT_ITEM_TYPE))types=new int[]{Email.TYPE_HOME,Email.TYPE_WORK,Email.TYPE_MOBILE,Email.TYPE_OTHER,Email.TYPE_CUSTOM};
        else if(m.equals(StructuredPostal.CONTENT_ITEM_TYPE))types=new int[]{StructuredPostal.TYPE_HOME,StructuredPostal.TYPE_WORK,StructuredPostal.TYPE_OTHER,StructuredPostal.TYPE_CUSTOM};
        else if(m.equals(Event.CONTENT_ITEM_TYPE))types=new int[]{Event.TYPE_BIRTHDAY,Event.TYPE_ANNIVERSARY,Event.TYPE_OTHER,Event.TYPE_CUSTOM};
        else types=new int[]{Website.TYPE_HOMEPAGE,Website.TYPE_HOME,Website.TYPE_WORK,Website.TYPE_BLOG,Website.TYPE_PROFILE,Website.TYPE_FTP,Website.TYPE_OTHER,Website.TYPE_CUSTOM};
        String[] labels=new String[types.length];
        for(int i=0;i<types.length;i++){ContactEditStore.Entry fake=new ContactEditStore.Entry(0,0,m);fake.set(Data.DATA2,String.valueOf(types[i]));labels[i]=types[i]==0?"Custom…":typeLabel(fake);}
        new AlertDialog.Builder(a).setTitle("Label").setItems(labels,(d,i)->{
            if(types[i]==0){EditText custom=new EditText(a);custom.setSingleLine(true);custom.setText(e.get(Data.DATA3));
                new AlertDialog.Builder(a).setTitle("Custom label").setView(custom).setNegativeButton("Cancel",null).setPositiveButton("Save",(dlg,w)->{e.set(Data.DATA2,"0");e.set(Data.DATA3,custom.getText().toString());((TextView)top.getChildAt(0)).setText(typeLabel(e)+"  ▾");}).show();
            }else{e.set(Data.DATA2,String.valueOf(types[i]));e.set(Data.DATA3,"");((TextView)top.getChildAt(0)).setText(typeLabel(e)+"  ▾");}
        }).show();
    }
    void cancel(){
        if(a.busy)return;
        if(ContactEditStore.dirty(entries))new AlertDialog.Builder(a).setTitle("Discard changes?").setNegativeButton("Keep editing",null).setPositiveButton("Discard",(d,i)->close()).show();
        else close();
    }
    void close(){a.hideKeyboard();a.existingEditor=null;a.open(person);}
    void save(){
        if(a.busy)return;
        if(!ContactEditStore.dirty(entries)){close();return;}
        a.hideKeyboard();a.requireWrite(()->{
            if(a.busy)return;a.busy=true;
            a.base();a.header("Saving contact",false);LinearLayout progress=a.scroll();a.pad(progress,20,20);progress.addView(a.txt("Saving changes…",16,MainActivity.INK,false));
            a.io.execute(()->{
                boolean success=false;ContactStore.Book latest=null;
                try{ContactEditStore.save(a,source,entries);success=true;latest=ContactStore.read(a);}catch(Exception ex){}
                final boolean saved=success;final ContactStore.Book book=latest;
                a.main.post(()->{
                    a.busy=false;if(a.dead)return;
                    if(!saved){show();a.message("Could not save. Contact may have changed or be read-only. Your edits have not been applied. Reopen it and try again.");return;}
                    if(ContactsBackup.enabled(a))ContactsBackup.schedule(a);
                    a.existingEditor=null;if(book!=null){a.book=book;a.loaded=true;}
                    ContactStore.Person next=null;
                    if(book!=null)for(ContactStore.Person p:book.people)if(p.id==source.contactId||p.lookup.equals(person.lookup)){next=p;break;}
                    if(next!=null)a.open(next);else{a.showList(true);a.refresh();}
                    a.toast("Contact saved");
                });
            });
        });
    }
}
