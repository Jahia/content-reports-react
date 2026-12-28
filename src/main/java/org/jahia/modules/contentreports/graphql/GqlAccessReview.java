package org.jahia.modules.contentreports.graphql;

import graphql.annotations.annotationTypes.GraphQLDescription;
import graphql.annotations.annotationTypes.GraphQLField;
import graphql.annotations.annotationTypes.GraphQLName;
import graphql.annotations.annotationTypes.GraphQLNonNull;
import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.contentreports.accessreview.AccessReviewCsv;
import org.jahia.modules.contentreports.accessreview.AccessReviewSettings;
import org.jahia.modules.contentreports.accessreview.Account;
import org.jahia.modules.contentreports.accessreview.AccountReview;
import org.jahia.modules.contentreports.accessreview.AccountReviewService;
import org.jahia.modules.contentreports.accessreview.ApiToken;
import org.jahia.modules.contentreports.accessreview.RoleGrant;
import org.jahia.modules.contentreports.accessreview.RoleHolder;
import org.jahia.modules.contentreports.accessreview.RoleReviewService;
import org.jahia.modules.graphql.provider.dxm.BaseGqlClientException;
import org.jahia.osgi.BundleUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.RepositoryException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@GraphQLName("ContentReportsAccessReview")
@GraphQLDescription("Access review of the server. It changes nothing")
public class GqlAccessReview {

    private static final Logger LOGGER = LoggerFactory.getLogger(GqlAccessReview.class);
    private static final int MAX_FOUND_USERS = 20;

    private final RoleReviewService roleReviews;
    private final AccountReviewService accountReviews;
    private final AccessReviewSettings settings;
    private final String siteKey;

    /**
     * @param siteKey the site to review, or null for the whole server
     */
    GqlAccessReview(RoleReviewService roleReviews, AccountReviewService accountReviews, AccessReviewSettings settings, String siteKey) {
        this.siteKey = siteKey;
        this.roleReviews = roleReviews;
        this.accountReviews = accountReviews;
        this.settings = settings;
    }

    static GqlAccessReview create(boolean isRefresh, String siteKey) {
        final RoleReviewService roleReviews = BundleUtils.getOsgiService(RoleReviewService.class, null);
        final AccountReviewService accountReviews = BundleUtils.getOsgiService(AccountReviewService.class, null);
        final AccessReviewSettings settings = BundleUtils.getOsgiService(AccessReviewSettings.class, null);
        if (roleReviews == null || accountReviews == null || settings == null) {
            throw clientError("The access review is not available: see the log of the server");
        }
        // An empty key is an error too: it must not give the data of the whole server
        if (siteKey != null && !Boolean.TRUE.equals(read(() -> roleReviews.isSite(siteKey)))) {
            throw clientError("There is no site with this key");
        }
        if (isRefresh) {
            accountReviews.refresh();
        }
        return new GqlAccessReview(roleReviews, accountReviews, settings, siteKey);
    }

    private <T> T roles(RoleReviewService.Question<T> question) throws RepositoryException {
        return siteKey == null ? roleReviews.review(question) : roleReviews.reviewSite(siteKey, question);
    }

    private AccountReview accounts() throws RepositoryException {
        return siteKey == null ? accountReviews.review() : accountReviews.reviewSite(siteKey);
    }

    /** One view. */
    @FunctionalInterface
    interface View<T> {
        T read() throws RepositoryException;
    }

    @GraphQLField
    @GraphQLName("unusedAfterDays")
    @GraphQLDescription("The default number of days without login after which an account is unused")
    public Integer getUnusedAfterDays() {
        return settings.getUnusedAfterDays();
    }

    @GraphQLField
    @GraphQLName("tokenMaxAgeDays")
    @GraphQLDescription("The default age in days after which an API token is old")
    public Integer getTokenMaxAgeDays() {
        return settings.getTokenMaxAgeDays();
    }

    @GraphQLField
    @GraphQLName("roles")
    @GraphQLDescription("The names of the roles that somebody has. #full-administrator stands for the members of the group administrators, who have all the rights: it is there for the whole server only")
    public List<String> getRoles() {
        return read(() -> roles(review -> new ArrayList<>(review.getRoles())));
    }

    @GraphQLField
    @GraphQLName("users")
    @GraphQLDescription("The paths of the first 20 users whose name contains the text. A user of an external directory is found when the user has a role, a token or a login")
    public List<String> getUsers(@GraphQLName("search") @GraphQLNonNull final String search) {
        final String text = search.trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            return Collections.emptyList();
        }
        return read(() -> accounts().getAccounts().stream().map(Account::getPath)
                .filter(path -> nameOf(path).contains(text))
                // The exact name comes first, then the names that start with the text
                .sorted(Comparator.comparing((String path) -> !nameOf(path).equals(text))
                        .thenComparing(path -> !nameOf(path).startsWith(text)).thenComparing(path -> path))
                .limit(MAX_FOUND_USERS).collect(Collectors.toList()));
    }

    @GraphQLField
    @GraphQLName("rolesOfUser")
    @GraphQLDescription("The entries that give or refuse a role to a user, directly or through a group")
    public GqlAccessReviewPage.Grants getRolesOfUser(@GraphQLName("userPath") @GraphQLNonNull final String userPath,
                                                     @GraphQLName("offset") final Integer offset, @GraphQLName("limit") final Integer limit) {
        final GqlAccessReviewPage.Range range = GqlAccessReviewPage.Range.of(offset, limit);
        return read(() -> roles(review -> {
            if (!review.isUser(userPath)) {
                throw clientError("There is no user with this path");
            }
            final List<RoleGrant> grants = review.getRolesOf(userPath);
            return new GqlAccessReviewPage.Grants(grants, range, review.getWhen(), GqlAccessReviewPage.Gaps.of(review),
                    () -> AccessReviewCsv.ofGrants(grants));
        }));
    }

    @GraphQLField
    @GraphQLName("holdersOfRole")
    @GraphQLDescription("Who has a role, with the members of the groups")
    public GqlAccessReviewPage.Holders getHoldersOfRole(@GraphQLName("role") @GraphQLNonNull final String role,
                                                        @GraphQLName("offset") final Integer offset, @GraphQLName("limit") final Integer limit) {
        final GqlAccessReviewPage.Range range = GqlAccessReviewPage.Range.of(offset, limit);
        return read(() -> roles(review -> {
            final List<RoleHolder> holders = review.getHoldersOf(role);
            return new GqlAccessReviewPage.Holders(holders, range, review.getWhen(), GqlAccessReviewPage.Gaps.of(review),
                    () -> AccessReviewCsv.ofHolders(holders));
        }));
    }

    @GraphQLField
    @GraphQLName("accounts")
    @GraphQLDescription("The accounts and their last login. The accounts of an external directory are there when they have a role, a token or a login")
    public GqlAccessReviewPage.Accounts getAccounts(
            @GraphQLName("unusedAfterDays") @GraphQLDescription("From 1 to 36500. The configuration gives the default") final Integer unusedAfterDays,
            @GraphQLName("onlyUnused") @GraphQLDescription("True to leave out the accounts that are used, and those that are too recent to tell") final Boolean onlyUnused,
            @GraphQLName("offset") final Integer offset, @GraphQLName("limit") final Integer limit) {
        final GqlAccessReviewPage.Range range = GqlAccessReviewPage.Range.of(offset, limit);
        final Duration unusedAfter = days(unusedAfterDays, settings.getUnusedAfterDays());
        return read(() -> {
            final AccountReview review = accounts();
            final Instant recordingSince = review.getRecordingSince().orElse(null);
            final List<Account> accounts = review.getAccounts().stream()
                    .filter(account -> !Boolean.TRUE.equals(onlyUnused)
                            || account.getUse(recordingSince, review.getWhen(), unusedAfter) == Account.Use.UNUSED)
                    .sorted(Comparator.comparing(Account::getPath)).collect(Collectors.toList());
            return new GqlAccessReviewPage.Accounts(accounts, range, review, unusedAfter,
                    () -> AccessReviewCsv.ofAccounts(accounts, review.getMissingUsers(), recordingSince, review.getWhen(), unusedAfter));
        });
    }

    @GraphQLField
    @GraphQLName("apiTokens")
    @GraphQLDescription("The personal API tokens, without their keys. Null when the module personal-api-tokens was never installed")
    public GqlAccessReviewPage.Tokens getApiTokens(
            @GraphQLName("maxAgeDays") @GraphQLDescription("From 1 to 36500. The configuration gives the default") final Integer maxAgeDays,
            @GraphQLName("onlyToReview") @GraphQLDescription("True to leave out the tokens that have nothing to review") final Boolean onlyToReview,
            @GraphQLName("offset") final Integer offset, @GraphQLName("limit") final Integer limit) {
        final GqlAccessReviewPage.Range range = GqlAccessReviewPage.Range.of(offset, limit);
        final Duration maxAge = days(maxAgeDays, settings.getTokenMaxAgeDays());
        return read(() -> {
            final AccountReview review = accounts();
            if (!review.getTokens().isPresent()) {
                return null;
            }
            final List<ApiToken> tokens = review.getTokens().get().stream()
                    .filter(token -> !Boolean.TRUE.equals(onlyToReview) || !token.getIssues(review.getWhen(), maxAge).isEmpty())
                    .sorted(Comparator.comparing(ApiToken::getOwnerPath).thenComparing(ApiToken::getName)).collect(Collectors.toList());
            return new GqlAccessReviewPage.Tokens(tokens, range, review, maxAge,
                    () -> AccessReviewCsv.ofTokens(tokens, review.getWhen(), maxAge));
        });
    }

    /** The folders of the path have names too: they are not what the administrator looks for. */
    private static String nameOf(String path) {
        return path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
    }

    private static Duration days(Integer days, int defaultDays) {
        if (days != null && !AccessReviewSettings.isValidDays(days)) {
            throw clientError("The number of days must be from 1 to " + AccessReviewSettings.MAX_DAYS);
        }
        return Duration.ofDays(days == null ? defaultDays : days);
    }

    static <T> T read(View<T> view) {
        try {
            return view.read();
        } catch (BaseGqlClientException e) {
            throw e;
        } catch (RepositoryException | RuntimeException e) {
            LOGGER.error("The access review failed", e);
            throw clientError("The access review failed: see the log of the server");
        }
    }

    static BaseGqlClientException clientError(String message) {
        return new BaseGqlClientException(message, null, Collections.emptyMap());
    }
}
