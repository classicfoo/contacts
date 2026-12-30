package com.classicfoo.contacts;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class ContactEditDiffTest {
    @Test public void smallEditDoesNotRewriteUnchangedFields(){
        Map<String,String> original=new LinkedHashMap<>();
        original.put("number","123");original.put("type","9");original.put("customLabel","Office fax");original.put("phonetic","陳");
        Map<String,String> next=new LinkedHashMap<>(original);next.put("number","456");
        assertEquals(Collections.singletonMap("number","456"),ContactEditDiff.changed(original,next));
    }
    @Test public void explicitClearIsRetained(){
        assertEquals(Collections.singletonMap("note",""),ContactEditDiff.changed(Collections.singletonMap("note","Old"),Collections.singletonMap("note","")));
    }
    @Test public void unopenedFieldsAreNotRemoved(){
        assertTrue(ContactEditDiff.changed(Collections.singletonMap("photo","unchanged"),Collections.emptyMap()).isEmpty());
    }
    @Test public void unchangedBlankDoesNotWrite(){
        assertTrue(ContactEditDiff.changed(Collections.emptyMap(),Collections.singletonMap("note","")).isEmpty());
    }
}
