// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import android.content.Context;
import android.content.Intent;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;

/** Minimal local reference to a message. Re-read Yahoo's live navigation stack on demand. */
public final class ReplyTarget {
    private static final String MODULE = "com.yahoo.mail.flux.modules.";
    private static final String READER = MODULE + "messageread.navigationintent.MessageReadNavigationIntent";
    private static volatile WeakReference<Object> store = new WeakReference<>(null);
    public final String account, mailbox, mid, csid, fid, conversation;
    private final String display;

    private ReplyTarget(String account, String mailbox, String mid, String csid, String fid,
                        String conversation, String display) {
        this.account = account;
        this.mailbox = mailbox;
        this.mid = mid;
        this.csid = csid;
        this.fid = fid;
        this.conversation = conversation;
        this.display = display;
    }

    public static void attach(Object value) {
        store = new WeakReference<>(value);
    }

    private static Object read(Object o, String key) throws ReflectiveOperationException {
        if (o == null) return null;
        Field f = o.getClass().getDeclaredField(key);
        f.setAccessible(true);
        return f.get(o);
    }

    private static String string(Object o, String key) throws ReflectiveOperationException {
        Object value = read(o, key);
        return value instanceof String ? (String) value : "";
    }

    private static Object entry(Object o, String field, String key) throws ReflectiveOperationException {
        Object map = read(o, field);
        return map instanceof Map ? ((Map<?,?>) map).get(key) : null;
    }

    private static boolean valid(String account, String mailbox, String mid, String fid) {
        return !account.isEmpty() && !mailbox.isEmpty() && !mid.isEmpty() && !fid.isEmpty()
                && !"UNIFIED_MAILBOX_YID".equals(mailbox) && !"EMPTY_MAILBOX_YID".equals(mailbox)
                && !"UNIFIED_ACCOUNT_YID".equals(account) && !"EMPTY_ACCOUNT_YID".equals(account)
                && !"UNSYNCED_MESSAGE_ID".equals(mid) && !"EMPTY_MESSAGE_ID".equals(mid);
    }

    private static String title(Object data, String id) {
        try {
            Object snippets = entry(data, "messagesSubjectSnippet", id);
            if (snippets instanceof Map) {
                for (Object snippet : ((Map<?,?>) snippets).values()) {
                    String subject = string(snippet, "subject");
                    if (!subject.trim().isEmpty()) return subject;
                }
            }
            Object senders = read(entry(data, "messagesRecipients", id), "fromList");
            if (senders instanceof List && !((List<?>) senders).isEmpty())
                return string(((List<?>) senders).get(0), "email");
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return "";
    }

    /** Only the active reader can supply the IDs. Do not select a background or prior page. */
    public static ReplyTarget current() {
        try {
            Object state = read(store.get(), "h");
            List<?> stack = (List<?>) read(state, "navigationIntentStack");
            if (stack == null || stack.isEmpty()) return null;
            Object intent = read(stack.get(stack.size() - 1), "a");
            if (intent == null || !READER.equals(intent.getClass().getName())) return null;
            String mailbox = string(intent, "a"), account = string(intent, "b");
            Object source = read(intent, "e");
            String mid = string(source, "c"), csid = string(source, "d");
            String conversation = string(source, "b");
            String id = csid.isEmpty() ? mid : csid;
            Object data = entry(entry(state, "mailboxesData", mailbox), "fluxModuleStateMap",
                    MODULE + "coremail.d");
            String folder = (String) entry(data, "messagesFolderId", id);
            if (folder == null) folder = (String) entry(data, "messagesFolderId", mid);
            if (folder == null) folder = string(read(source, "a"), "a");
            if (!valid(account, mailbox, mid, folder)) return null;
            String label = title(data, id);
            if (label.isEmpty() && !mid.equals(id)) label = title(data, mid);
            return new ReplyTarget(account, mailbox, mid, csid, folder, conversation, label);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    public String label() {
        String text = display;
        // Labels are looked up while signed in. Never persist sender or subject.
        if (text.isEmpty()) {
            try {
                Object state = read(store.get(), "h");
                Object data = entry(entry(state, "mailboxesData", mailbox), "fluxModuleStateMap",
                        MODULE + "coremail.d");
                if (!csid.isEmpty()) text = title(data, csid);
                if (text.isEmpty()) text = title(data, mid);
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        String s = text.replaceAll("[\\p{Cntrl}\\u202a-\\u202e\\u2066-\\u2069]", " ").trim();
        if (s.isEmpty()) return "Message …" + mid.substring(Math.max(0, mid.length() - 7));
        return s.length() > 100 ? s.substring(0, 99) + "…" : s;
    }

    // Keep email text and sender addresses out of persistent reminder storage.
    public String encode() {
        return new JSONArray().put(account).put(mailbox).put(mid).put(csid).put(fid)
                .put(conversation).toString();
    }

    public static ReplyTarget decode(String encoded) {
        if (encoded == null) return null;
        try {
            JSONArray a = new JSONArray(encoded);
            if (a.length() != 6) return null;
            for (int i = 0; i < 6; i++) if (!(a.get(i) instanceof String)) return null;
            String account = a.getString(0), mailbox = a.getString(1), mid = a.getString(2);
            String fid = a.getString(4);
            return valid(account, mailbox, mid, fid)
                    ? new ReplyTarget(account, mailbox, mid, a.getString(3), fid, a.getString(5), "")
                    : null;
        } catch (RuntimeException | org.json.JSONException ignored) {
            return null;
        }
    }

    /** Yahoo's normal open-message widget action. No external URI or tracking event. */
    public Intent open(Context context) {
        Intent intent = new Intent("com.yahoo.mail.action.LAUNCH_MAIN")
                .setClassName(context, "com.yahoo.mail.ui.activities.MailPlusPlusActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("key_intent_source", "glance_widget").putExtra("widget_action", "openMsg")
                .putExtra("accountYid", account).putExtra("mailboxYid", mailbox)
                .putExtra("mid", mid).putExtra("fid", fid);
        if (!csid.isEmpty()) intent.putExtra("csid", csid);
        return intent;
    }

    /** Run after Yahoo constructs its final batch result. Failed sends, forwards, drafts,
        unrelated sends, and emoji reactions must keep the reminder. */
    public static void sent(Object props, Object payload) {
        try {
            String mid = string(payload, "e"), mailbox = string(props, "c");
            if (mid.isEmpty() || mailbox.isEmpty() || !Boolean.FALSE.equals(read(payload, "h"))
                    || !Boolean.FALSE.equals(read(payload, "j"))) return;
            Object api = read(payload, "a");
            if (api == null || read(api, "error") != null) return;
            Object requests = read(read(api, "content"), "a");
            if (!(requests instanceof List)) return;
            for (Object block : (List<?>) requests) {
                if (!"SEND_MESSAGE".equals(string(block, "c"))) continue;
                Integer code = (Integer) read(block, "e");
                if (code != null && (code < 200 || code >= 300)) continue;
                Object result = read(block, "d");
                if (code == null && result == null) continue;
                if (result != null) {
                    Object members = read(result, "a");
                    if (!(members instanceof Map) || ((Map<?,?>) members).containsKey("error")) continue;
                }
                Reminders.replied(mailbox, mid);
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // A changed result shape must not affect delivery or cancel pending reminders.
        }
    }
}
