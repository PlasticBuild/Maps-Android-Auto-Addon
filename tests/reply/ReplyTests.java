// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;
import java.util.*;
import com.yahoo.mail.flux.modules.messageread.navigationintent.MessageReadNavigationIntent;
public class ReplyTests {
 static class State { List<Object> navigationIntentStack=new ArrayList<>(); Map<String,Object> mailboxesData=Map.of("primary",new Data()); }
 static class Data { Map<String,Object> fluxModuleStateMap=Map.of("com.yahoo.mail.flux.modules.coremail.d",new Module()); }
 static class Module { Map<String,Object> messagesFolderId=Map.of("csid1","7"); Map<String,Object> messagesSubjectSnippet=Map.of("csid1",Map.of("inbox",new Subject())); }
 static class Subject { String subject="Check\nthese"; }
 static class Nav { Object a=new MessageReadNavigationIntent(); }
 static class Store { State h = new State(); }
 static class Props { String c="primary"; }
 static class Payload { String e="message-001";boolean h=false, j=false; Api a=new Api(); }
 static class Api { Exception error; Batch content=new Batch(); }
 static class Batch { List<Block> a=List.of(new Block()); }
 static class Block { String c="SEND_MESSAGE";int e=200; Details d=new Details(); }
 static class Details { Map<Object,Object> a = new HashMap<>(); }
 public static void main(String[] args) {
  Store s=new Store(); ReplyTarget.attach(s); assert ReplyTarget.current()==null;
  Nav n=new Nav(); s.h.navigationIntentStack.add(n);
  ReplyTarget r=ReplyTarget.current();assert r.mailbox.equals("primary");assert r.mid.equals("message-001");assert r.fid.equals("7");assert r.label().equals("Check these"):r.label();
  String encoded=r.encode();assert !encoded.contains("Check");
  assert ReplyTarget.decode(encoded).mid.equals(r.mid);assert ReplyTarget.decode("[1,2,3,4,5,6]")==null;
  assert ReplyTarget.decode("")==null;assert ReplyTarget.decode(null)==null;
  Nav other=new Nav();other.a=new Object();s.h.navigationIntentStack.add(other);assert ReplyTarget.current()==null;s.h.navigationIntentStack.clear();assert ReplyTarget.current()==null;
  Props p=new Props(); Payload b=new Payload(); Block block=b.a.content.a.get(0);
  b.h=true;ReplyTarget.sent(p,b);assert Reminders.cancelled==null;
  b.h=false;b.j=true; ReplyTarget.sent(p,b);assert Reminders.cancelled==null;
  b.j=false;b.a.error=new Exception();ReplyTarget.sent(p,b);assert Reminders.cancelled==null;
  b.a.error=null;block.e=500;ReplyTarget.sent(p,b);assert Reminders.cancelled==null;
  block.e=200;block.c="SAVE_MESSAGE";ReplyTarget.sent(p,b);assert Reminders.cancelled==null;
  block.c="SEND_MESSAGE";block.d.a.put("error",100);ReplyTarget.sent(p,b);assert Reminders.cancelled==null;
  block.d.a.clear();ReplyTarget.sent(p,b);assert "primary#message-001".equals(Reminders.cancelled);
  System.out.println("ReplyTarget state, subject, folder, serialization, privacy, stale screen and successful reply filtering passed");
 }
}
