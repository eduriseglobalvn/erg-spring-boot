package com.erg.ergspringboot.platform.security;

import java.util.Locale;
import java.util.Set;

/** The one rule for which accounts belong to people outside the company (partner schools): {@code users.account_type}. */
public final class ExternalAccounts {

    /** The value an account of a partner is created with. */
    public static final String EXTERNAL = "external";

    /** Values written for staff and students today; blank is read as {@code erg} everywhere. Anything else is external. */
    private static final Set<String> INTERNAL = Set.of("", "erg", "lms", "student", "system", "seed");

    private ExternalAccounts() {
    }

    /** For a query over many accounts; the empty string stands for a blank type. */
    public static Set<String> internalTypes() {
        return INTERNAL;
    }

    /** Created on purpose for a partner, as opposed to an old value nobody recognises. */
    public static boolean isDeclaredExternal(String accountType) {
        return accountType != null && EXTERNAL.equalsIgnoreCase(accountType.trim());
    }

    public static boolean isExternal(String accountType) {
        return !INTERNAL.contains(accountType == null ? "" : accountType.trim().toLowerCase(Locale.ROOT));
    }
}
