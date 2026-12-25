// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Explicit private broadcasts, plus Android's protected restart broadcasts. */
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        PendingResult ticket = goAsync();
        Reminders.receive(context.getApplicationContext(), intent, ticket);
    }
}
