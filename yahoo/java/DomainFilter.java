// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.net.IDN;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A local, reversible inbox display filter. No addresses are stored or sent. */
public final class DomainFilter {
    private DomainFilter() {}
    private static final String KEY = "hidden_sender_domains";
    private static volatile Model model;

    private static SharedPreferences preferences(Context c) {
        return c.getSharedPreferences("local_mail_tools", Context.MODE_PRIVATE);
    }

    public static void open(Activity activity) {
        SharedPreferences prefs = preferences(activity);
        EditText editor = new EditText(activity);
        editor.setHint("example.com\nnews.example.org");
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setMinLines(3);
        editor.setMaxLines(6);
        List<String> saved = new ArrayList<>(prefs.getStringSet(KEY, Collections.emptySet()));
        Collections.sort(saved);
        editor.setText(android.text.TextUtils.join("\n", saved));
        editor.setSelection(editor.length());
        FrameLayout frame = new FrameLayout(activity);
        int inset = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        frame.setPadding(inset, 0, inset, 0);
        frame.addView(editor, new FrameLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Hide sender domains")
                .setMessage("Enter domains separated by commas or new lines. This hides matching inbox rows and subdomains across accounts on this device. Delivery, notifications and search stay available. Clear the list to undo.")
                .setView(frame)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Save", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(button -> {
                    Set<String> values = parse(editor.getText().toString());
                    if (values == null) {
                        editor.setError("Use domains such as example.com. Remove email addresses, links and wildcards.");
                        return;
                    }
                    prefs.edit().putStringSet(KEY, values).apply();
                    dialog.dismiss();
                    Toast.makeText(activity, "Saved. Reopen the inbox to refresh.", Toast.LENGTH_LONG).show();
                }));
        dialog.show();
    }

    private static String normalize(String input) {
        if (input.isEmpty() || input.length() > 254) return null;
        String domain;
        try {
            domain = IDN.toASCII(input, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException badName) {
            return null;
        }
        if (domain.endsWith(".")) domain = domain.substring(0, domain.length() - 1);
        int dot = domain.lastIndexOf('.');
        if (dot < 1 || dot >= domain.length() - 2 || domain.length() > 253) return null;
        boolean hasLetter = false;
        for (int i = dot + 1; i < domain.length(); i++) {
            char c = domain.charAt(i);
            if (c >= 'a' && c <= 'z') hasLetter = true;
        }
        return hasLetter ? domain : null;
    }

    static Set<String> parse(String input) {
        Set<String> values = new LinkedHashSet<>();
        for (String token : input.split("[,;\\s]+")) {
            if (token.isEmpty()) continue;
            String domain = normalize(token.startsWith("@") ? token.substring(1) : token);
            if (domain == null) return null;
            values.add(domain);
        }
        return values;
    }

    static boolean matches(String address, Set<String> rules) {
        if (address == null) return false;
        String email = address.trim();
        int at = email.indexOf('@');
        if (at < 1 || at != email.lastIndexOf('@')) return false;
        String domain = normalize(email.substring(at + 1));
        while (domain != null) {
            if (rules.contains(domain)) return true;
            int dot = domain.indexOf('.');
            if (dot < 0) break;
            domain = domain.substring(dot + 1);
        }
        return false;
    }

    public static List<?> filter(List<?> rows, Object source, String schema) {
        try {
            if (source == null || rows == null || rows.isEmpty() || !MailTools.domainsEnabled()) return rows;
            Context context = MailTools.context();
            if (context == null) return rows;
            Set<String> rules = preferences(context).getStringSet(KEY, Collections.emptySet());
            if (rules.isEmpty()) return rows;
            Model m = model;
            if (m == null) model = m = new Model(source.getClass(), schema);
            return m.filter(rows, source, rules);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // If Yahoo changes its model, preserve every row.
            return rows;
        }
    }

    // Only the verified model fields are read. Keep class metadata, never rows.
    static final class Model {
        private final Class<?> message, thread;
        private final Field folder, keywords, emails, items, recipients, from, email, own;

        private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        }

        Model(Class<?> source, String schema) throws ReflectiveOperationException {
            String[] names = schema.split(",");
            ClassLoader loader = source.getClassLoader();
            message = Class.forName(names[0], false, loader);
            thread = Class.forName(names[1], false, loader);
            Class<?> contact = Class.forName(names[2], false, loader);
            own = field(message, names[3]);
            folder = field(source, "b");
            keywords = field(source, "d");
            emails = field(source, "e");
            items = field(thread, "Q");
            recipients = field(message, "P");
            from = field(recipients.getType(), "fromList");
            email = field(contact, "email");
        }

        private boolean hiddenMessage(Object item, Set<String> rules) throws IllegalAccessException {
            if (!message.isInstance(item) || own.getBoolean(item)) return false;
            Object addresses = recipients.get(item);
            if (addresses == null) return false;
            List<?> senders = (List<?>) from.get(addresses);
            if (senders == null || senders.isEmpty()) return false;
            for (Object sender : senders) {
                if (sender == null || !matches((String) email.get(sender), rules)) return false;
            }
            return true;
        }

        private boolean hidden(Object item, Set<String> rules) throws IllegalAccessException {
            if (!thread.isInstance(item)) return hiddenMessage(item, rules);
            List<?> messages = (List<?>) items.get(item);
            if (messages == null || messages.isEmpty()) return false;
            for (Object part : messages) {
                if (!hiddenMessage(part, rules)) return false;
            }
            return true;
        }

        List<?> filter(List<?> rows, Object source, Set<String> rules) throws IllegalAccessException {
            Object type = folder.get(source);
            if (!(type instanceof Enum<?>) || !"INBOX".equals(((Enum<?>) type).name())
                    || !((List<?>) keywords.get(source)).isEmpty()
                    || !((List<?>) emails.get(source)).isEmpty()) return rows;
            ArrayList<Object> visible = null;
            int index = 0;
            for (Object item : rows) {
                if (hidden(item, rules)) {
                    if (visible == null) {
                        visible = new ArrayList<>(rows.size());
                        visible.addAll(rows.subList(0, index));
                    }
                } else if (visible != null) visible.add(item);
                index++;
            }
            return visible == null ? rows : visible;
        }
    }
}
