// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;
class Reminders { static String cancelled; public static void replied(String mailbox,String mid) { cancelled=mailbox+"#"+mid; } }
