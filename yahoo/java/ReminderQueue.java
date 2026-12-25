// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;

/** One pending reminder per message and mailbox. Times are UTC epoch milliseconds. */
final class ReminderQueue {
    static final int LIMIT = 40;
    static final long HOUR = 3600000L;
    static final class Entry {
        final String id, mailbox, mid, target;
        long when;
        boolean fired;
        Entry(String id, String mailbox, String mid, String target, long when, boolean fired) {
            this.id = id; this.mailbox = mailbox; this.mid = mid; this.target = target;
            this.when = when; this.fired = fired;
        }
    }

    final ArrayList<Entry> entries = new ArrayList<>();

    static ReminderQueue parse(String raw) throws JSONException {
        ReminderQueue result = new ReminderQueue();
        JSONArray records = new JSONArray(raw);
        for (int i = 0; i < records.length(); i++) {
            JSONObject r = records.getJSONObject(i);
            result.entries.add(new Entry(r.getString("id"), r.getString("box"), r.getString("mid"),
                r.getString("target"), r.getLong("when"), r.getBoolean("fired")));
        }
        return result;
    }

    String encode() throws JSONException {
        JSONArray records = new JSONArray();
        for (Entry e : entries)
            records.put(new JSONObject().put("id", e.id).put("box", e.mailbox).put("mid", e.mid)
                .put("target", e.target).put("when", e.when).put("fired", e.fired));
        return records.toString();
    }

    Entry find(String mailbox, String mid) {
        if (mailbox == null || mailbox.isEmpty() || mid == null || mid.isEmpty()) return null;
        for (Entry e : entries)
            if (mailbox.equals(e.mailbox) && mid.equals(e.mid)) return e;
        return null;
    }

    Entry get(String id) {
        for (Entry e : entries) if (e.id.equals(id)) return e;
        return null;
    }

    Entry set(String mailbox, String mid, String target, long when) {
        if (mailbox == null || mailbox.isEmpty() || mid == null || mid.isEmpty() ||
                target == null || target.isEmpty() || when <= 0) return null;
        Entry previous = find(mailbox, mid);
        if (previous != null) entries.remove(previous);
        if (entries.size() >= LIMIT) return null;
        Entry e = new Entry(UUID.randomUUID().toString(), mailbox, mid, target, when, false);
        entries.add(e);
        entries.sort(Comparator.comparingLong(r -> r.when));
        return e;
    }

    long next() { return nextAfter(Long.MIN_VALUE); }

    long nextAfter(long after) {
        long next = Long.MAX_VALUE;
        for (Entry e : entries) if (!e.fired && e.when > after) next = Math.min(next, e.when);
        return next;
    }
}
