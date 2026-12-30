package com.classicfoo.contacts;
import ezvcard.Ezvcard;
import ezvcard.VCard;
import ezvcard.io.ParseWarning;
import ezvcard.property.*;
import java.io.*;
import java.util.*;
import java.time.LocalDate;
final class VcfImport {
    static final int MAX_BYTES=24*1024*1024, MAX_CARDS=5000;
    static final class Result {
        final List<ContactCard> cards=new ArrayList<>();
        int warnings,empty;
        final Set<String> unsupported=new TreeSet<>();
    }
    static String safe(String s){return s==null?"":s;}
    static String join(List<String> a){return String.join(" ",a);}
    static String type(List<?> t){List<String> a=new ArrayList<>();for(Object v:t){String s=v.toString().toLowerCase(Locale.ROOT);if(!s.equals("pref")&&!s.equals("voice")&&!s.equals("internet"))a.add(s);}return String.join(", ",a);}
    static boolean pref(Integer p,List<?> types){return p!=null&&p==1||types.stream().anyMatch(x->x.toString().equalsIgnoreCase("pref"));}
    static String event(DateOrTimeProperty e){if(e==null)return "";if(e.getDate()!=null){try{return LocalDate.from(e.getDate()).toString();}catch(Exception ignored){return e.getDate().toString();}}if(e.getPartialDate()!=null)return e.getPartialDate().toISO8601(true);return safe(e.getText());}
    static Result read(InputStream input)throws Exception{
        if(input==null)throw new IOException("File cannot be opened.");
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[16384];int n,total=0;
        while((n=input.read(buf))!=-1){total+=n;if(total>MAX_BYTES)throw new IOException("VCF exceeds 24 MB. Split it into smaller files.");out.write(buf,0,n);}
        List<List<ParseWarning>> warnings=new ArrayList<>();
        List<VCard> cards=Ezvcard.parse(new ByteArrayInputStream(out.toByteArray())).warnings(warnings).all();
        if(cards.size()>MAX_CARDS)throw new IOException("VCF exceeds 5,000 contacts. Split it into smaller files.");
        Result result=new Result();for(List<ParseWarning> w:warnings)result.warnings+=w.size();
        for(VCard v:cards){ContactCard c=convert(v);if(c.usable())result.cards.add(c);else result.empty++;result.unsupported.addAll(c.extras);}
        return result;
    }
    static ContactCard convert(VCard v){
        ContactCard c=new ContactCard();
        if(v.getFormattedName()!=null)c.full=safe(v.getFormattedName().getValue());
        StructuredName sn=v.getStructuredName();if(sn!=null){c.given=safe(sn.getGiven());c.family=safe(sn.getFamily());c.middle=join(sn.getAdditionalNames());c.prefix=join(sn.getPrefixes());c.suffix=join(sn.getSuffixes());}
        for(Telephone t:v.getTelephoneNumbers()){String num=t.getText();if(t.getUri()!=null){num=t.getUri().getNumber();if(t.getUri().getPhoneContext()!=null&&t.getUri().getPhoneContext().startsWith("+")&&!num.startsWith("+"))num=t.getUri().getPhoneContext()+num;if(t.getUri().getExtension()!=null)num+=";"+t.getUri().getExtension();}if(num!=null&&!num.trim().isEmpty())c.phones.add(new ContactCard.Value(num,type(t.getTypes()),pref(t.getPref(),t.getTypes())));}
        for(Email e:v.getEmails())if(e.getValue()!=null&&!e.getValue().trim().isEmpty())c.emails.add(new ContactCard.Value(e.getValue(),type(e.getTypes()),pref(e.getPref(),e.getTypes())));
        for(Url u:v.getUrls())if(u.getValue()!=null&&!u.getValue().trim().isEmpty())c.websites.add(new ContactCard.Value(u.getValue(),safe(u.getType()),false));
        if(!v.getOrganizations().isEmpty()){List<String> values=v.getOrganizations().get(0).getValues();if(!values.isEmpty()){c.company=values.get(0);if(values.size()>1)c.department=String.join(" / ",values.subList(1,values.size()));}if(v.getOrganizations().size()>1)c.extras.add("additional organisations");}
        if(!v.getTitles().isEmpty()){c.title=safe(v.getTitles().get(0).getValue());if(v.getTitles().size()>1)c.extras.add("additional titles");}
        if(v.getNickname()!=null)c.nickname=String.join(", ",v.getNickname().getValues());
        List<String> notes=new ArrayList<>();for(Note note:v.getNotes())notes.add(safe(note.getValue()));c.note=String.join("\n",notes);
        c.birthday=event(v.getBirthday());c.anniversary=event(v.getAnniversary());
        for(Address adr:v.getAddresses()){ContactCard.Postal p=new ContactCard.Postal();p.label=type(adr.getTypes());p.formatted=safe(adr.getLabel());p.street=adr.getStreetAddressFull();p.poBox=safe(adr.getPoBox());p.neighborhood=adr.getExtendedAddressFull();p.city=safe(adr.getLocality());p.region=safe(adr.getRegion());p.postcode=safe(adr.getPostalCode());p.country=safe(adr.getCountry());c.addresses.add(p);}
        for(Photo p:v.getPhotos()){if(c.photo==null&&p.getData()!=null&&p.getData().length<=2*1024*1024)c.photo=p.getData();else c.extras.add("additional, remote or oversized photo");}
        for(VCardProperty p:v){if(p instanceof FormattedName||p instanceof StructuredName||p instanceof Telephone||p instanceof Email||p instanceof Url||p instanceof Organization||p instanceof Title||p instanceof Nickname||p instanceof Note||p instanceof Birthday||p instanceof Anniversary||p instanceof Address||p instanceof Photo||p instanceof Uid||p instanceof Revision||p instanceof ProductId)continue;c.extras.add(p instanceof RawProperty?((RawProperty)p).getPropertyName():p.getClass().getSimpleName());}
        if(v.getFormattedNames().size()>1||v.getStructuredNames().size()>1)c.extras.add("alternative names");
        if(v.getNicknames().size()>1)c.extras.add("additional nicknames");
        if(v.getBirthdays().size()>1||v.getAnniversaries().size()>1)c.extras.add("additional dates");
        return c;
    }
}
