package com.classicfoo.contacts;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public class VcfImportTest {
 static VcfImport.Result parse(String text)throws Exception{return VcfImport.read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));}
 @Test public void structuredAndBulkImport()throws Exception{
  String v="BEGIN:VCARD\r\nVERSION:3.0\r\nFN:陳大文\r\nN:陳;大文;;;\r\nTEL;TYPE=CELL:+61 491 570 006\r\nEMAIL;TYPE=HOME:demo@example.com\r\nORG:Example;Team\r\nTITLE:Engineer\r\nADR;TYPE=HOME:;;1 Sample St;Sydney;NSW;2000;Australia\r\nBDAY:2000-01-02\r\nNOTE:First\\nSecond\r\nURL:https://example.com\r\nEND:VCARD\r\nBEGIN:VCARD\r\nVERSION:4.0\r\nFN:Sample Person\r\nN:Person;Sample;Middle;;\r\nTEL;VALUE=uri;TYPE=cell:tel:+61491570007\r\nEND:VCARD\r\n";
  VcfImport.Result result=parse(v);assertEquals(2,result.cards.size());ContactCard c=result.cards.get(0);
  assertEquals("陳大文",c.name());assertEquals("陳",c.family);assertEquals("大文",c.given);assertEquals("0491570006",ContactCard.phoneKey(c.phones.get(0).value));assertEquals("demo@example.com",c.emails.get(0).value);assertEquals("Example",c.company);assertEquals("Team",c.department);assertEquals("Engineer",c.title);assertEquals("Sydney",c.addresses.get(0).city);assertEquals("2000-01-02",c.birthday);assertEquals("First\nSecond",c.note);assertEquals("https://example.com",c.websites.get(0).value);
  assertEquals("Middle",result.cards.get(1).middle);
 }
 @Test public void quotedPrintableV21AndUnknown()throws Exception{
  VcfImport.Result result=parse("BEGIN:VCARD\r\nVERSION:2.1\r\nN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=E9=99=B3;=E5=A4=A7=E6=96=87;;;\r\nFN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=E9=99=B3=E5=A4=A7=E6=96=87\r\nTEL;CELL:0491570006\r\nX-CUSTOM:hello\r\nEND:VCARD\r\n");
  assertEquals("陳大文",result.cards.get(0).name());assertTrue(result.unsupported.contains("X-CUSTOM"));
 }
 @Test public void possibleDuplicatesCheckedWithoutMutatingSource(){ContactCard c=new ContactCard();c.full="Joe Sample";c.phones.add(new ContactCard.Value("+61 491 570 006","mobile",false));Set<String> keys=new HashSet<>(Set.of("p:0491570006"));assertTrue(ContactCard.duplicate(keys,c));assertEquals(1,keys.size());assertFalse(ContactCard.duplicate(Set.of("n:another"),c));}
 @Test public void fullNameDoesNotGuessSurname(){ContactCard c=new ContactCard();c.full="陳大文";assertEquals("陳大文",c.name());assertEquals("",c.family);}
 @Test public void invalidFileHasNoCards()throws Exception{assertTrue(parse("not a contact").cards.isEmpty());}
}
