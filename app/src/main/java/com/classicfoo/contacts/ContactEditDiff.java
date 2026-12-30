package com.classicfoo.contacts;
import java.util.*;
/** Minimal field-level patch; unchanged values are never rewritten. */
final class ContactEditDiff {
    static Map<String,String> changed(Map<String,String> original,Map<String,String> current){
        Map<String,String> result=new LinkedHashMap<>();
        for(Map.Entry<String,String> p:current.entrySet())if(!Objects.equals(original.getOrDefault(p.getKey(),""),p.getValue()))result.put(p.getKey(),p.getValue());
        return result;
    }
}
