package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRTemplate;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

import javax.jcr.RepositoryException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Gives a review of the accounts and of the API tokens. The caller checks the permission of the user.
 */
@Component(service = AccountReviewService.class, immediate = true)
public class AccountReviewService {

    private final RecentValue<Recent> recentReview = new RecentValue<>(RoleReviewService.MAX_AGE, Clock.systemUTC());
    private final LoginHistory loginHistory;
    private final RoleReviewService roleReviews;

    @Activate
    public AccountReviewService(@Reference LoginHistory loginHistory, @Reference RoleReviewService roleReviews) {
        this.loginHistory = loginHistory;
        this.roleReviews = roleReviews;
    }

    /**
     * The next review reads the accounts, the tokens and the entries again. Without this, they can be one minute old.
     */
    public void refresh() {
        roleReviews.refresh();
        recentReview.clear();
    }

    public AccountReview review() throws RepositoryException {
        return recentReview.get(this::read).ofServer;
    }

    /**
     * @return the accounts of the site and those that have a role on it, with their tokens
     */
    public AccountReview reviewSite(String siteKey) throws RepositoryException {
        final Recent recent = recentReview.get(this::read);
        final AccountReview known = recent.bySite.get(siteKey);
        if (known != null) {
            return known;
        }
        // The same entries as for the accounts: newer entries could name a user that the accounts do not have
        final AccountReview review = roleReviews.review(recent.snapshot.ofSite(siteKey), roles -> recent.ofServer.ofSite(siteKey, roles));
        recent.bySite.put(siteKey, review);
        return review;
    }

    /** The review of the server, the entries that it used, and the reviews of the sites that were asked for. */
    private static final class Recent {
        private final AccountReview ofServer;
        private final RoleSnapshot snapshot;
        private final Map<String, AccountReview> bySite = new ConcurrentHashMap<>();

        private Recent(AccountReview ofServer, RoleSnapshot snapshot) {
            this.ofServer = ofServer;
            this.snapshot = snapshot;
        }
    }

    private Recent read() throws RepositoryException {
        final Instant now = Instant.now();
        final Map<String, Instant> lastLogins = loginHistory.getLastLogins();
        final Instant recordingSince = loginHistory.getRecordingSince().orElse(null);
        final Instant lastLostLogin = loginHistory.getLastLostLogin().orElse(null);
        final Set<String> namedUsers = new HashSet<>(lastLogins.keySet());

        return roleReviews.review(roles -> {
            namedUsers.addAll(roles.getUsersWithARole());
            return JCRTemplate.getInstance().doExecuteWithSystemSession(session -> {
                final Optional<ApiTokenReader.Result> result = new ApiTokenReader().read(session);
                final List<ApiToken> tokens = result.map(ApiTokenReader.Result::getTokens).orElse(null);
                final Map<String, Integer> activeTokens = countActive(tokens == null ? Collections.emptyList() : tokens, now);
                namedUsers.addAll(activeTokens.keySet());
                // The entries can be older than the accounts
                final Instant when = roles.getWhen().isBefore(now) ? roles.getWhen() : now;
                return new Recent(new AccountReview(when, recordingSince, lastLostLogin,
                        new AccountReader().read(session, namedUsers, lastLogins, activeTokens).withMissing(roles.getMissingPrincipals()), tokens,
                        new AccountReview.Gaps(roles.getUnreadableEntries(),
                                result.map(ApiTokenReader.Result::getUnreadable).orElse(0), roles.getUnreadableGroups())), roles.getSnapshot());
            });
        });
    }

    private static Map<String, Integer> countActive(List<ApiToken> tokens, Instant now) {
        return tokens.stream().filter(token -> token.getState(now) == ApiToken.State.ACTIVE)
                .collect(Collectors.toMap(ApiToken::getOwnerPath, token -> 1, Integer::sum));
    }
}
