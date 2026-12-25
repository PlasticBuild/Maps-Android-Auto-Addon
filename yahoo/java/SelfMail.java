// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.Set;
import java.util.regex.Pattern;

public final class SelfMail {
    private SelfMail() {}
    private static final String PREFIX = "selfmail:";
    private static final String SAVED = "self_address";
    // Limit the address to ordinary email syntax, without query operators or wildcards.
    private static final String LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?";
    private static final Pattern ADDRESS = Pattern.compile(
        "[A-Za-z0-9_+%-]+(?:[.][A-Za-z0-9_+%-]+)*@" + LABEL + "(?:[.]" + LABEL + ")+");

    static boolean valid(String email) {
        return email != null && email.length() <= 254 && email.indexOf('@') <= 64
            && ADDRESS.matcher(email).matches();
    }

    // Called before either variant of Yahoo's keyword escaping. Only the single
    // dedicated keyword gets expanded. An ordinary search never loses its filters.
    public static String query(Set<?> terms) {
        if (terms == null || terms.size() != 1) return null;
        Object first = terms.iterator().next();
        if (!(first instanceof String)) return null;
        String term = (String) first;
        if (!term.startsWith(PREFIX)) return null;
        String email = term.substring(PREFIX.length());
        if (!valid(email)) return null;
        return "(fromEmail:(" + email + ") AND toEmail:" + email + ")";
    }

    public static void open(Activity activity) {
        SharedPreferences prefs = activity.getSharedPreferences("local_mail_tools", Context.MODE_PRIVATE);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(22 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setHint("Your email address");
        input.setText(prefs.getString(SAVED, ""));
        input.setSelectAllOnFocus(true);
        form.addView(input);
        CheckBox remember = new CheckBox(activity);
        remember.setText("Remember this address on this device");
        remember.setChecked(true);
        form.addView(remember);
        AlertDialog dialog = new AlertDialog.Builder(activity)
            .setTitle("Emails to Myself")
            .setMessage("Yahoo will search the current mailbox for messages sent from this address to itself.")
            .setView(form)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Search", null)
            .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String email = input.getText().toString().trim();
            if (!valid(email)) {
                input.setError("Enter a single email address");
                return;
            }
            // On both 26.49.3 builds, the ordinary search action treats query as a
            // contact. This in-app route puts the query in the keyword list instead.
            Uri uri = new Uri.Builder().scheme("ymail").authority("mail")
                .appendPath("search").appendPath("yahoomailappactions")
                .appendQueryParameter("query", PREFIX + email).build();
            Intent intent = new Intent(Intent.ACTION_VIEW, uri)
                .setClassName(activity, "com.yahoo.mail.ui.activities.MailPlusPlusActivity")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                activity.startActivity(intent);
            } catch (RuntimeException unavailable) {
                input.setError("Could not open Yahoo Mail search");
                return;
            }
            prefs.edit().putString(SAVED, remember.isChecked() ? email : null).apply();
            dialog.dismiss();
        });
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
    }
}
