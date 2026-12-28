package org.jahia.modules.contentreports.accessreview;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * A user account, and what is known about its use.
 */
public final class Account {

    public enum Use {
        USED,
        UNUSED,
        /** No recent login is recorded, and it is too early to say that the account is unused. */
        UNKNOWN
    }

    private final String path;
    private final Instant created;
    private final boolean locked;
    private final boolean external;
    private final Instant lastLogin;
    private final int activeTokens;

    Account(String path, Instant created, boolean locked, boolean external, Instant lastLogin, int activeTokens) {
        this.path = path;
        this.created = created;
        this.locked = locked;
        this.external = external;
        this.lastLogin = lastLogin;
        this.activeTokens = activeTokens;
    }

    public String getPath() {
        return path;
    }

    /**
     * @return the creation date, which an external account may not have
     */
    public Optional<Instant> getCreated() {
        return Optional.ofNullable(created);
    }

    public boolean isLocked() {
        return locked;
    }

    /**
     * @return true when the account comes from another directory, such as LDAP
     */
    public boolean isExternal() {
        return external;
    }

    /**
     * @return the last day (UTC) with a recorded login
     */
    public Optional<LocalDate> getLastLogin() {
        return Optional.ofNullable(lastLogin).map(when -> when.atZone(ZoneOffset.UTC).toLocalDate());
    }

    /**
     * @return the number of API tokens that are active and not expired. The use of a token is not recorded as a login
     */
    public int getActiveTokens() {
        return activeTokens;
    }

    /**
     * @param recordingSince the start of the recording of the logins, or null when it never started
     * @param limit          the time without login after which an account is unused
     */
    public Use getUse(Instant recordingSince, Instant now, Duration limit) {
        // The history keeps days
        final Instant oldest = now.minus(limit).truncatedTo(ChronoUnit.DAYS);
        if (lastLogin != null && !lastLogin.isBefore(oldest)) {
            return Use.USED;
        }
        // An older login is no proof either, when the recording stopped since
        final boolean isRecordedLongEnough = recordingSince != null && recordingSince.isBefore(oldest);
        final boolean isOldEnough = created == null || created.isBefore(oldest);
        return isRecordedLongEnough && isOldEnough ? Use.UNUSED : Use.UNKNOWN;
    }
}
