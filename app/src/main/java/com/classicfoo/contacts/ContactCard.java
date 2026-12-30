package com.classicfoo.contacts;
import java.text.Normalizer;
import java.util.*;
final class ContactCard {
    static final class Value {
        final String value, label; final boolean preferred;
        Value(String v,String l,boolean p){value=v==null?"":v;label=l==null?"":l;preferred=p;}
    }
    static final class Postal {
        String label="",formatted="",street="",poBox="",neighborhood="",city="",region="",postcode="",country="";
    }
    String full="",given="",middle="",family="",prefix="",suffix="",company="",department="",title="",nickname="",note="",birthday="",anniversary="";
    final List<Value> phones=new ArrayList<>(),emails=new ArrayList<>(),websites=new ArrayList<>();
    final List<Postal> addresses=new ArrayList<>(); final Set<String> extras=new TreeSet<>();
    byte[] photo;
    String name(){if(!full.trim().isEmpty())return full.trim();String n=String.join(" ",Arrays.asList(prefix,given,middle,family,suffix)).trim().replaceAll(" +"," ");if(!n.isEmpty())return n;if(!company.isEmpty())return company;if(!phones.isEmpty())return phones.get(0).value;if(!emails.isEmpty())return emails.get(0).value;return "";}
    boolean usable(){return !name().isEmpty();}
    static String normalizedName(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFKC).trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);}
    static String phoneKey(String s){String digits=s==null?"":s.replaceAll("[^0-9]","");if(digits.startsWith("0061"))digits="0"+digits.substring(4);else if(digits.startsWith("61")&&digits.length()==11)digits="0"+digits.substring(2);return digits.length()<5?"":digits;}
    static String emailKey(String s){return s==null?"":s.trim().toLowerCase(Locale.ROOT);}
    Set<String> keys(){Set<String> k=new HashSet<>();for(Value p:phones){String n=phoneKey(p.value);if(!n.isEmpty())k.add("p:"+n);}for(Value e:emails){String n=emailKey(e.value);if(!n.isEmpty())k.add("e:"+n);}if(!normalizedName(name()).isEmpty())k.add("n:"+normalizedName(name()));return k;}
    static boolean duplicate(Set<String> existing,ContactCard c){for(String key:c.keys())if(existing.contains(key))return true;return false;}
}
