// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

public final class ReminderQueueCheck {
    private static void check(boolean valid, String what) {
        if (!valid) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        ReminderQueue q = new ReminderQueue();
        check(q.next() == Long.MAX_VALUE, "empty");
        check(q.set(null, "1", "bad", 3L) == null && q.set("a", "", "bad", 2L) == null, "missing keys");
        var a = q.set("a", "msg", "A", 5000);
        var b = q.set("b", "msg", "B", 3000);
        check(q.next() == 3000 && q.find("a","msg") == a && q.find("b","msg") == b, "mailbox scope");
        var c = q.set("a", "msg", "subject\"\\\n🚲", 1000);
        check(q.get(a.id) == null && q.entries.size() == 2 && q.next() == 1000, "replace");
        check(q.nextAfter(1000)==3000 && q.nextAfter(3000)==Long.MAX_VALUE, "overdue does not block future alarms");
        c.fired = true;
        check(q.next() == 3000, "already notified");
        q = ReminderQueue.parse(q.encode());
        check(q.get(c.id).target.equals(c.target) && q.get(c.id).fired && q.next()==3000, "restore after reboot");
        q.get(c.id).fired = false;
        q.get(c.id).when = 2000;
        check(q.next()==2000, "snooze");
        q.entries.remove(q.find("a","msg"));
        check(q.next()==3000 && q.find("b","msg") != null && q.find("a","msg")==null, "cancel one");
        for (int i=1; i<ReminderQueue.LIMIT; i++) check(q.set("a", "k"+i, "data", 4500)!=null, "capacity");
        check(q.set("a","new","over",6000)==null, "bounded");
        check(q.set("a","k1","replacement",2000)!=null && q.next()==2000, "update at capacity");
        System.out.println("Pass: reminder keys, ordering, duplicate replacement, snooze, storage, reply cancellation and limit");
    }
}
