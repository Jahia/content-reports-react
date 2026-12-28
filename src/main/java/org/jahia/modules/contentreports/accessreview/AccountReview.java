package org.jahia.modules.contentreports.accessreview;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The accounts and the API tokens at one moment.
 */
public final class AccountReview {

    /**
     * What the review could not read. An external account that only one of these names is not in the list.
     */
    public static final class Gaps {
        private final int unreadableEntries;
        private final int unreadableTokens;
        private final SortedSet<String> unreadableGroups;

        Gaps(int unreadableEntries, int unreadableTokens, Collection<String> unreadableGroups) {
            this.unreadableEntries = unreadableEntries;
            this.unreadableTokens = unreadableTokens;
            this.unreadableGroups = Collections.unmodifiableSortedSet(new TreeSet<>(unreadableGroups));
        }

        public int getUnreadableEntries() {
            return unreadableEntries;
        }

        public int getUnreadableTokens() {
            return unreadableTokens;
        }

        public SortedSet<String> getUnreadableGroups() {
            return unreadableGroups;
        }

        public boolean isEmpty() {
            return unreadableEntries == 0 && unreadableTokens == 0 && unreadableGroups.isEmpty();
        }
    }

    private final Instant when;
    private final Instant recordingSince;
    private final Instant lastLostLogin;
    private final List<Account> accounts;
    private final List<String> missingUsers;
    private final List<ApiToken> tokens;
    private final Gaps gaps;

    AccountReview(Instant when, Instant recordingSince, Instant lastLostLogin, AccountReader.Result accounts, List<ApiToken> tokens, Gaps gaps) {
        this.when = when;
        this.recordingSince = recordingSince;
        this.lastLostLogin = lastLostLogin;
        this.accounts = Collections.unmodifiableList(accounts.getAccounts());
        this.missingUsers = Collections.unmodifiableList(accounts.getMissing());
        this.tokens = tokens == null ? null : Collections.unmodifiableList(tokens);
        this.gaps = gaps;
    }

    public Instant getWhen() {
        return when;
    }

    /**
     * @return the start of the recording of the logins, or empty when it never started
     */
    public Optional<Instant> getRecordingSince() {
        return Optional.ofNullable(recordingSince);
    }

    /**
     * @param limit the time without login after which an account is unused
     * @return the last time when a login could not be recorded, or empty when it cannot change the use of an account
     */
    public Optional<Instant> getLostLogin(Duration limit) {
        return Optional.ofNullable(lastLostLogin).filter(lost -> !lost.isBefore(when.minus(limit)));
    }

    public List<Account> getAccounts() {
        return accounts;
    }

    /**
     * @return the paths of the users that have a role, a token or a login, and that Jahia does not find, with the
     * other names of the entries that Jahia does not find. They are deleted, or their directory does not answer
     */
    public List<String> getMissingUsers() {
        return missingUsers;
    }

    /**
     * @return the API tokens, or empty when the module personal-api-tokens was never installed
     */
    public Optional<List<ApiToken>> getTokens() {
        return Optional.ofNullable(tokens);
    }

    public Gaps getGaps() {
        return gaps;
    }
}
