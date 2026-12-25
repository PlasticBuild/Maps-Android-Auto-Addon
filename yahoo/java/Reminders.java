// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.AtomicFile;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.ungoogled.addon.yahoo.ReminderQueue.*;

/** Local inbox reminders. No exact alarm permission, background service or network client. */
public final class Reminders {
    private static final String CHANNEL = "mail_tools_reply";
    private static final String TICK = "org.ungoogled.addon.yahoo.TICK";
    private static final String DONE = "org.ungoogled.addon.yahoo.DONE";
    private static final String LATER = "org.ungoogled.addon.yahoo.LATER";
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static void tell(Context c, String message) {
        MAIN.post(() -> Toast.makeText(c, message, Toast.LENGTH_LONG).show());
    }

    private static AtomicFile storage(Context c) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), "mail-tools-replies.json"));
    }

    private static ReminderQueue read(Context c) throws Exception {
        AtomicFile file = storage(c);
        try { return ReminderQueue.parse(new String(file.readFully(), StandardCharsets.UTF_8)); }
        catch (java.io.FileNotFoundException ex) {
            if (file.getBaseFile().exists()) throw ex;
            return new ReminderQueue();
        }
    }

    private static void save(Context c, ReminderQueue q) throws Exception {
        AtomicFile file = storage(c);
        if (q.entries.isEmpty()) { file.delete(); return; }
        byte[] data = q.encode().getBytes(StandardCharsets.UTF_8);
        FileOutputStream out = file.startWrite();
        try {
            out.write(data);
            file.finishWrite(out);
        } catch (Exception e) {
            file.failWrite(out);
            throw e;
        }
    }

    private static boolean notifications(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !nm.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Reply reminders",
                NotificationManager.IMPORTANCE_DEFAULT));
            NotificationChannel channel = nm.getNotificationChannel(CHANNEL);
            if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        }
        return true;
    }

    public static void create(Activity a) {
        ReplyTarget target = ReplyTarget.current();
        if (target == null || target.mailbox == null || target.mailbox.isEmpty() ||
                target.mid == null || target.mid.isEmpty()) {
            tell(a.getApplicationContext(), "Open an email first, then choose Remind me to reply.");
            return;
        }
        if (!notifications(a)) {
            new AlertDialog.Builder(a).setTitle("Allow reply reminders")
                .setMessage("Enable Yahoo Mail notifications and the Reply reminders channel, then set your reminder.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Settings", (d,w) -> {
                    Intent settings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()));
                    if (Build.VERSION.SDK_INT >= 26) {
                        settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName());
                    }
                    try { a.startActivity(settings); } catch (RuntimeException ignored) {}
                }).show();
            return;
        }
        long[] delays = { 5 * 60000L, HOUR, 3*HOUR, 24*HOUR, 48*HOUR, 7*24*HOUR };
        String[] choices = {"In 5 minutes", "In 1 hour", "In 3 hours", "In 1 day", "In 2 days", "In 1 week"};
        new AlertDialog.Builder(a).setTitle("Reply to " + target.label())
            .setItems(choices, (dialog, n) -> set(a.getApplicationContext(), target, delays[n]))
            .setNegativeButton("Cancel", null).show();
    }

    private static String date(long when) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(when));
    }

    private static void set(Context c, ReplyTarget target, long delay) {
        WORK.execute(() -> {
            try {
                ReminderQueue q = read(c);
                Entry old = q.find(target.mailbox, target.mid);
                Entry e = q.set(target.mailbox, target.mid, target.encode(), System.currentTimeMillis() + delay);
                if (e == null) { tell(c, "Remove an old reminder first. You can keep up to " + LIMIT + "."); return; }
                save(c, q);
                if (old != null) dismiss(c, old);
                arm(c, q);
                tell(c, "Reply reminder set for " + date(e.when));
            } catch (Exception ex) { tell(c, "Could not schedule a notification. Check Manage reminders."); }
        });
    }

    public static void manage(Activity a) {
        Context c = a.getApplicationContext();
        WORK.execute(() -> {
            try {
                ReminderQueue q = read(c);
                MAIN.post(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (q.entries.isEmpty()) {
                        tell(c, "No reminders. Open an email and choose Remind me to reply.");
                        return;
                    }
                    String[] rows = new String[q.entries.size()];
                    for (int i=0; i<rows.length; i++) {
                        Entry e = q.entries.get(i);
                        ReplyTarget t = ReplyTarget.decode(e.target);
                        rows[i] = (t == null ? "Email" : t.label()) + "\n" +
                            (e.fired ? "Reminded " : "") + date(e.when);
                    }
                    new AlertDialog.Builder(a).setTitle("Reply reminders").setItems(rows, (d,n) -> {
                        Entry entry = q.entries.get(n);
                        ReplyTarget target = ReplyTarget.decode(entry.target);
                        new AlertDialog.Builder(a).setTitle(rows[n])
                            .setPositiveButton("Open email", (dialog,which) -> {
                                try { a.startActivity(target.open(a)); }
                                catch (RuntimeException ex) { tell(c, "This message is no longer available."); }
                            })
                            .setNeutralButton("Remove", (dialog,which) -> WORK.execute(() -> change(c, entry.id, false)))
                            .setNegativeButton("Close", null).show();
                    }).setNegativeButton("Close", null).show();
                });
            } catch (Exception ex) { tell(c, "Could not read the local reminder list."); }
        });
    }

    /** Called on an observed reply, never when the composer merely opens. */
    public static void replied(String mailbox, String mid) {
        Context c = MailTools.context();
        if (c == null || mailbox == null || mid == null) return;
        WORK.execute(() -> {
            try {
                Entry e = read(c).find(mailbox, mid);
                if (e != null) change(c, e.id, false);
            } catch (Exception ignored) {}
        });
    }

    private static void change(Context c, String id, boolean snooze) {
        try {
            ReminderQueue q = read(c);
            Entry e = q.get(id);
            if (e == null) return;
            if (snooze) {
                e.when = System.currentTimeMillis() + HOUR;
                e.fired = false;
            } else q.entries.remove(e);
            save(c, q);
            dismiss(c, e);
            arm(c, q);
        } catch (Exception ex) { tell(c, "Could not update this reminder."); }
    }

    private static void dismiss(Context c, Entry e) {
        c.getSystemService(NotificationManager.class).cancel(e.id, 1);
    }

    private static PendingIntent action(Context c, String type, String id) {
        Intent intent = new Intent(c, ReminderReceiver.class).setAction(type);
        if (id != null) intent.setData(Uri.fromParts("mail-reminder", id, null));
        return PendingIntent.getBroadcast(c, 0, intent, FLAGS);
    }

    private static void arm(Context c, ReminderQueue q) { arm(c, q.next()); }

    private static void arm(Context c, long next) {
        AlarmManager alarm = c.getSystemService(AlarmManager.class);
        PendingIntent tick = action(c, TICK, null);
        if (next == Long.MAX_VALUE) alarm.cancel(tick);
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, tick);
    }

    private static boolean notifyDue(Context c, Entry e) {
        ReplyTarget t = ReplyTarget.decode(e.target);
        if (t == null) return false;
        Intent open = t.open(c);
        if (open == null || (!c.getPackageName().equals(open.getPackage()) &&
                (open.getComponent() == null || !c.getPackageName().equals(open.getComponent().getPackageName())))) return false;
        PendingIntent tap = PendingIntent.getActivity(c, e.id.hashCode(), open, FLAGS);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        Notification n = b.setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Reply reminder").setContentText("Tap to open the email you marked for a reply.")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true).setContentIntent(tap)
            .addAction(0, "In 1 hour", action(c, LATER, e.id))
            .addAction(0, "Done", action(c, DONE, e.id)).build();
        c.getSystemService(NotificationManager.class).notify(e.id, 1, n);
        return true;
    }

    private static void tick(Context c) {
        try {
            ReminderQueue q = read(c);
            if (q.entries.isEmpty()) return;
            long now = System.currentTimeMillis();
            boolean dirty = false;
            boolean enabled = q.next() <= now && notifications(c);
            for (Entry e : new ArrayList<>(q.entries)) {
                if (e.when > now) continue;
                if (now - e.when > 7*24*HOUR) {
                    dismiss(c,e);
                    q.entries.remove(e);
                    dirty = true;
                } else if (!e.fired && enabled) {
                    try {
                        if (notifyDue(c, e)) {
                            e.fired = true;
                            dirty = true;
                        }
                    } catch (RuntimeException ignored) {
                        // This entry stays pending. Continue with the other mailboxes.
                    }
                }
            }
            if (dirty) save(c, q);
            // If notifications are off, avoid rescheduling a past-due alarm in a loop.
            arm(c, q.nextAfter(now));
        } catch (Exception ignored) {
            // Retain any saved reminders for the next launch.
        }
    }

    static void restore(Context c) { WORK.execute(() -> tick(c)); }

    static void receive(Context c, Intent intent, BroadcastReceiver.PendingResult result) {
        WORK.execute(() -> {
            try {
                String action = intent.getAction();
                if (TICK.equals(action) || Intent.ACTION_BOOT_COMPLETED.equals(action) ||
                        Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) tick(c);
                else if ((DONE.equals(action) || LATER.equals(action)) && intent.getData() != null)
                    change(c, intent.getData().getSchemeSpecificPart(), LATER.equals(action));
            } finally { result.finish(); }
        });
    }
}
