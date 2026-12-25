// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import java.util.Set;

public class SelfMailCheck {
    public static void main(String[] args) {
        String email = "alias.test+work@example.co.uk";
        String marker = "selfmail:" + email;
        if (!("(fromEmail:(" + email + ") AND toEmail:" + email + ")").equals(SelfMail.query(Set.of(marker))))
            throw new AssertionError("Self search");
        for (String other : new String[] {"", email, "subject:hello", "selfmail:", "selfmail:user@host",
                "selfmail:a@b..com", "selfmail:a@b.c) OR (foo", "selfmail:a@b.c d@e.f",
                "selfmail:a*@b.c", "selfmail:a@b.c\n", "selfmail:a@b@c.d",
                "selfmail:a@-host.com", "selfmail:" + "x".repeat(65) + "@example.org"})
            if (SelfMail.query(Set.of(other)) != null) throw new AssertionError("Unrelated or invalid term");
        if (SelfMail.query(null) != null || SelfMail.query(Set.of()) != null ||
            SelfMail.query(Set.of(42)) != null || SelfMail.query(Set.of(marker,"has:attachment")) != null)
            throw new AssertionError("Other searches must keep Yahoo's original processing");
        System.out.println("Self search expression, input validation and normal-search fallthrough passed");
    }
}
