// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import java.util.*;

public final class DomainFilterCheck {
    enum Folder { INBOX, SENT, TRASH, ARCHIVE, ALL_MAIL }
    static final class Source {
        Folder b = Folder.INBOX;
        List<String> d = List.of(), e = List.of();
    }
    record Sender(String email) {}
    record Headers(List<Sender> fromList) {}
    record Message(Headers P, boolean F0) {
        Message(String email) { this(new Headers(List.of(new Sender(email))), false); }
    }
    record ThreadRow(List<Message> Q) {}

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        Set<String> rules = DomainFilter.parse("Example.com., @mail.example.com; example.com\nBÜCHER.de");
        check(rules.equals(Set.of("example.com", "mail.example.com", "xn--bcher-kva.de")), "normalize");
        check(DomainFilter.parse(" \n ").isEmpty(), "clear");
        for (String value : List.of("com", "a@x.com", "*.test.com", ".test.com", "10.4.0.1",
                "https://example.com", "x..com", "example.com/invalid", "ok.org @"))
            check(DomainFilter.parse(value) == null, "invalid " + value);
        check(DomainFilter.matches("a+tag@SHOP.ExAmPlE.com", rules), "subdomain");
        check(DomainFilter.matches("a@bücher.de", rules), "IDN");
        for (String value : List.of("x@notexample.com", "x@example.com.ninja", "x@example.org",
                "missing", "@example.com", "x@example.com>", "x@@example.com"))
            check(!DomainFilter.matches(value, rules), "non-match " + value);
        Source inbox = new Source();
        String schema = Message.class.getName() + "," + ThreadRow.class.getName() + ","
                + Sender.class.getName() + ",F0";
        DomainFilter.Model filter = new DomainFilter.Model(Source.class, schema);
        var hidden = new Message("x@example.com");
        var hidden2 = new Message("y@sub.example.com");
        var keep = new Message("x@notexample.com");
        var own = new Message(hidden.P(), true);
        var unknown = new Message(new Headers(List.of()), false);
        var mixedFrom = new Message(new Headers(List.of(new Sender("x@example.com"), new Sender("y@keep.example"))), false);
        var mixedThread = new ThreadRow(List.of(hidden, keep));
        var ownThread = new ThreadRow(List.of(hidden, own));
        var hiddenThread = new ThreadRow(List.of(hidden, hidden2));
        List<?> rows = List.of(keep, hidden, mixedThread, ownThread, hiddenThread, own, unknown,
                mixedFrom, "unknown", hidden2);
        check(filter.filter(rows, inbox, rules).equals(List.of(keep, mixedThread, ownThread, own, unknown,
                mixedFrom, "unknown")), "row filtering or order");
        check(rows.size() == 10, "input changed");
        check(filter.filter(rows, inbox, Set.of()) == rows, "empty rules");
        for (Folder other : Folder.values()) {
            if (other == Folder.INBOX) continue;
            inbox.b = other;
            check(filter.filter(rows, inbox, rules) == rows, "folder " + other);
        }
        inbox.b = Folder.INBOX;
        inbox.d = List.of("search");
        check(filter.filter(rows, inbox, rules) == rows, "search");
        inbox.d = List.of();
        inbox.e = List.of("x@example.com");
        check(filter.filter(rows, inbox, rules) == rows, "sender search");
        System.out.println("Pass: domains, normalization, mixed threads, own/sent mail, unknowns, folders and search");
    }
}
