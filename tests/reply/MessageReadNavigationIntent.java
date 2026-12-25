// SPDX-License-Identifier: GPL-3.0
package com.yahoo.mail.flux.modules.messageread.navigationintent;
public class MessageReadNavigationIntent {
 public String a="primary", b="account";
 public Source e = new Source();
 public static class Source { public Folder a=new Folder(); public String b="conversation", c="message-001", d="csid1"; }
 public static class Folder { public String a="1"; }
}
