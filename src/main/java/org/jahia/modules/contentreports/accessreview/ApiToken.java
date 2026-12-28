package org.jahia.modules.contentreports.accessreview;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A personal API token, without its key and its digest: a review needs neither.
 */
public final class ApiToken {

    /** The token module accepts a token that is active and not expired. */
    public enum State {
        ACTIVE, EXPIRED, DISABLED
    }

    public enum Issue {
        NO_EXPIRATION,
        OLD,
        /** Jahia refuses the token while the account is locked, and accepts it again when the account is unlocked. */
        LOCKED_OWNER
    }

    private final String ownerPath;
    private final String name;
    private final Instant created;
    private final Instant expiration;
    private final boolean active;
    private final List<String> scopes;
    private final boolean ownerLocked;

    ApiToken(String ownerPath, String name, Instant created, Instant expiration, boolean active, List<String> scopes, boolean ownerLocked) {
        this.ownerPath = ownerPath;
        this.name = name;
        this.created = created;
        this.expiration = expiration;
        this.active = active;
        this.scopes = Collections.unmodifiableList(new ArrayList<>(scopes));
        this.ownerLocked = ownerLocked;
    }

    public String getOwnerPath() {
        return ownerPath;
    }

    public String getName() {
        return name;
    }

    public Instant getCreated() {
        return created;
    }

    public Optional<Instant> getExpiration() {
        return Optional.ofNullable(expiration);
    }

    public List<String> getScopes() {
        return scopes;
    }

    public boolean isOwnerLocked() {
        return ownerLocked;
    }

    public State getState(Instant now) {
        if (!active) {
            return State.DISABLED;
        }
        return expiration == null || now.isBefore(expiration) ? State.ACTIVE : State.EXPIRED;
    }

    /**
     * @param maxAge the age after which a token is old
     * @return what to look at. A token that cannot be used has no issue
     */
    public Set<Issue> getIssues(Instant now, Duration maxAge) {
        final Set<Issue> issues = EnumSet.noneOf(Issue.class);
        if (getState(now) != State.ACTIVE) {
            return issues;
        }
        if (expiration == null) {
            issues.add(Issue.NO_EXPIRATION);
        }
        if (created.isBefore(now.minus(maxAge))) {
            issues.add(Issue.OLD);
        }
        if (ownerLocked) {
            issues.add(Issue.LOCKED_OWNER);
        }
        return issues;
    }
}
