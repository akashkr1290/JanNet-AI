package com.jannetai.backend.society;

import java.util.regex.Pattern;

/**
 * Naming rules for society databases and MySQL users.
 *
 * <p>A society's database name and its MySQL user name are the same string:
 * {@code jn_soc_<slug>}. The slug is 3-24 characters of lower-case letters,
 * digits and underscores, starting with a letter, so the name always fits
 * MySQL's 32-character user-name limit and is safe to place in DDL (CREATE
 * DATABASE, CREATE USER, GRANT), where JDBC placeholders cannot be used.
 * Every DDL statement checks the name with {@link #requireSocietyDbName}
 * first.
 */
public final class SocietyNames {

    public static final String DB_PREFIX = "jn_soc_";

    private static final Pattern SLUG = Pattern.compile("^[a-z][a-z0-9_]{2,23}$");
    private static final Pattern DB_NAME = Pattern.compile("^jn_soc_[a-z][a-z0-9_]{2,23}$");

    private SocietyNames() {
    }

    /** Returns the slug unchanged, or throws IllegalArgumentException (HTTP 400). */
    public static String requireValidSlug(String slug) {
        if (slug == null || !SLUG.matcher(slug).matches()) {
            throw new IllegalArgumentException(
                    "Society code must be 3-24 characters: lower-case letters, digits or _, starting with a letter");
        }
        return slug;
    }

    /** The database name (and MySQL user name) for a society slug. */
    public static String dbNameFor(String slug) {
        return DB_PREFIX + requireValidSlug(slug);
    }

    public static boolean isSocietyDbName(String name) {
        return name != null && DB_NAME.matcher(name).matches();
    }

    /** Returns the name unchanged, or throws if it is not a society database name. */
    public static String requireSocietyDbName(String name) {
        if (!isSocietyDbName(name)) {
            throw new IllegalArgumentException("Not a society database name: " + name);
        }
        return name;
    }
}
