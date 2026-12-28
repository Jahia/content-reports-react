package org.jahia.modules.contentreports.graphql;

import graphql.annotations.annotationTypes.GraphQLDescription;
import graphql.annotations.annotationTypes.GraphQLField;
import graphql.annotations.annotationTypes.GraphQLName;
import org.jahia.modules.contentreports.accessreview.Account;
import org.jahia.modules.contentreports.accessreview.AccountReview;
import org.jahia.modules.contentreports.accessreview.ApiToken;
import org.jahia.modules.contentreports.accessreview.RoleGrant;
import org.jahia.modules.contentreports.accessreview.RoleHolder;
import org.jahia.modules.contentreports.accessreview.RoleReview;
import org.jahia.modules.contentreports.util.LogText;
import org.jahia.services.content.JCRSessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * One page of a view of the access review. The CSV has all the lines of the view.
 */
public abstract class GqlAccessReviewPage {

    private static final Logger LOGGER = LoggerFactory.getLogger(GqlAccessReviewPage.class);

    private final int total;
    private final Instant when;
    private final Gaps gaps;
    private final Supplier<String> csv;

    GqlAccessReviewPage(int total, Instant when, Gaps gaps, Supplier<String> csv) {
        this.total = total;
        this.when = when;
        this.gaps = gaps;
        this.csv = csv;
    }

    @GraphQLField
    @GraphQLName("total")
    @GraphQLDescription("The number of lines in all the pages")
    public Integer getTotal() {
        return total;
    }

    @GraphQLField
    @GraphQLName("readAt")
    @GraphQLDescription("When the data was read, in ISO-8601")
    public String getReadAt() {
        return when.toString();
    }

    @GraphQLField
    @GraphQLName("gaps")
    @GraphQLDescription("What could not be read. The view is not complete when complete is false")
    public Gaps getGaps() {
        return gaps;
    }

    @GraphQLField
    @GraphQLName("csv")
    @GraphQLDescription("All the lines as CSV")
    public String getCsv() {
        final String userName = LogText.of(JCRSessionFactory.getInstance().getCurrentUser().getUsername());
        LOGGER.info("Access review: export of {} lines ({}) by {}", total, getClass().getSimpleName(), userName);
        return GqlAccessReview.read(csv::get);
    }

    private static <T, R> List<R> rows(List<T> lines, Range range, Function<T, R> row) {
        return lines.stream().skip(range.offset).limit(range.limit).map(row).collect(Collectors.toList());
    }

    private static String text(Optional<?> when) {
        return when.map(Object::toString).orElse(null);
    }

    /** The lines of a page. */
    static final class Range {
        static final int DEFAULT_LIMIT = 50;
        static final int MAX_LIMIT = 500;

        private final int offset;
        private final int limit;

        private Range(int offset, int limit) {
            this.offset = offset;
            this.limit = limit;
        }

        static Range of(Integer offset, Integer limit) {
            final Range range = new Range(offset == null ? 0 : offset, limit == null ? DEFAULT_LIMIT : limit);
            if (range.offset < 0 || range.limit < 1 || range.limit > MAX_LIMIT) {
                throw GqlAccessReview.clientError("The offset must be 0 or more, and the limit from 1 to " + MAX_LIMIT);
            }
            return range;
        }
    }

    @GraphQLName("ContentReportsAccessReviewGaps")
    @GraphQLDescription("What an access review could not read. The log of the server has the details")
    public static final class Gaps {
        private final int unreadableEntries;
        private final int unreadableTokens;
        private final Instant lostLogin;
        private final List<String> unreadableGroups;

        private Gaps(int unreadableEntries, int unreadableTokens, Collection<String> unreadableGroups, Instant lostLogin) {
            this.lostLogin = lostLogin;
            this.unreadableEntries = unreadableEntries;
            this.unreadableTokens = unreadableTokens;
            this.unreadableGroups = new ArrayList<>(unreadableGroups);
        }

        static Gaps of(RoleReview review) {
            return new Gaps(review.getUnreadableEntries(), 0, review.getUnreadableGroups(), null);
        }

        static Gaps of(AccountReview review) {
            return of(review, null);
        }

        static Gaps of(AccountReview review, Instant lostLogin) {
            final AccountReview.Gaps gaps = review.getGaps();
            return new Gaps(gaps.getUnreadableEntries(), gaps.getUnreadableTokens(), gaps.getUnreadableGroups(), lostLogin);
        }

        @GraphQLField
        @GraphQLName("complete")
        @GraphQLDescription("True when everything was read")
        public Boolean getComplete() {
            return unreadableEntries == 0 && unreadableTokens == 0 && lostLogin == null && unreadableGroups.isEmpty();
        }

        @GraphQLField
        @GraphQLName("unreadableEntries")
        @GraphQLDescription("The number of access control entries that could not be read")
        public Integer getUnreadableEntries() {
            return unreadableEntries;
        }

        @GraphQLField
        @GraphQLName("unreadableTokens")
        @GraphQLDescription("The number of API tokens that could not be read")
        public Integer getUnreadableTokens() {
            return unreadableTokens;
        }

        @GraphQLField
        @GraphQLName("lostLogin")
        @GraphQLDescription("The last time when a login could not be recorded, in ISO-8601, or null. The account can look unused")
        public String getLostLogin() {
            return text(Optional.ofNullable(lostLogin));
        }

        @GraphQLField
        @GraphQLName("unreadableGroups")
        @GraphQLDescription("The groups whose members could not be read")
        public List<String> getUnreadableGroups() {
            return unreadableGroups;
        }
    }

    @GraphQLName("ContentReportsAccessReviewGrants")
    @GraphQLDescription("A page of the roles of a user")
    public static final class Grants extends GqlAccessReviewPage {
        private final List<Grant> rows;

        Grants(List<RoleGrant> grants, Range range, Instant when, Gaps gaps, Supplier<String> csv) {
            super(grants.size(), when, gaps, csv);
            this.rows = rows(grants, range, Grant::new);
        }

        @GraphQLField
        @GraphQLName("rows")
        @GraphQLDescription("The lines of this page")
        public List<Grant> getRows() {
            return rows;
        }
    }

    @GraphQLName("ContentReportsAccessReviewGrant")
    @GraphQLDescription("A role of a user, and how the user gets it")
    public static final class Grant {
        private final RoleGrant source;

        Grant(RoleGrant source) {
            this.source = source;
        }

        @GraphQLField
        @GraphQLName("role")
        @GraphQLDescription("The name of the role")
        public String getRole() {
            return source.getEntry().getRole();
        }

        @GraphQLField
        @GraphQLName("access")
        @GraphQLDescription("GRANT or DENY")
        public String getAccess() {
            return source.getEntry().getAccess();
        }

        @GraphQLField
        @GraphQLName("nodePath")
        @GraphQLDescription("Where the role is set. It applies below this path too")
        public String getNodePath() {
            return source.getEntry().getNodePath();
        }

        @GraphQLField
        @GraphQLName("groupPath")
        @GraphQLDescription("The group that has the role, or null when the user has it directly")
        public String getGroupPath() {
            return source.getGroupPath().orElse(null);
        }

        @GraphQLField
        @GraphQLName("workspaces")
        @GraphQLDescription("default, live or both")
        public List<String> getWorkspaces() {
            return new ArrayList<>(source.getEntry().getWorkspaces());
        }
    }

    @GraphQLName("ContentReportsAccessReviewHolders")
    @GraphQLDescription("A page of the holders of a role")
    public static final class Holders extends GqlAccessReviewPage {
        private final List<Holder> rows;

        Holders(List<RoleHolder> holders, Range range, Instant when, Gaps gaps, Supplier<String> csv) {
            super(holders.size(), when, gaps, csv);
            this.rows = rows(holders, range, Holder::new);
        }

        @GraphQLField
        @GraphQLName("rows")
        @GraphQLDescription("The lines of this page")
        public List<Holder> getRows() {
            return rows;
        }
    }

    @GraphQLName("ContentReportsAccessReviewHolder")
    @GraphQLDescription("Who has a role because of one access control entry")
    public static final class Holder {
        private final RoleHolder source;

        Holder(RoleHolder source) {
            this.source = source;
        }

        @GraphQLField
        @GraphQLName("kind")
        @GraphQLDescription("USER, VISITORS (everybody), ALL_USERS (all who are logged in), SITE_USERS, ALL_PRIVILEGED (for a site: all users of the server who have an editing or administration role), EMPTY_GROUP, UNREADABLE_GROUP or MISSING (the entry names a user or a group that does not exist)")
        public String getKind() {
            return source.getKind().name();
        }

        @GraphQLField
        @GraphQLName("path")
        @GraphQLDescription("The path of the user or of the group, or null when it is missing")
        public String getPath() {
            return source.getPath();
        }

        @GraphQLField
        @GraphQLName("principal")
        @GraphQLDescription("The name in the entry: u:name for a user, g:name for a group")
        public String getPrincipal() {
            return source.getEntry().getPrincipal();
        }

        @GraphQLField
        @GraphQLName("access")
        @GraphQLDescription("GRANT or DENY")
        public String getAccess() {
            return source.getEntry().getAccess();
        }

        @GraphQLField
        @GraphQLName("nodePath")
        @GraphQLDescription("Where the role is set. It applies below this path too")
        public String getNodePath() {
            return source.getEntry().getNodePath();
        }

        @GraphQLField
        @GraphQLName("groupPath")
        @GraphQLDescription("The group that has the role, or null when the entry names the holder")
        public String getGroupPath() {
            return source.getGroupPath().orElse(null);
        }

        @GraphQLField
        @GraphQLName("workspaces")
        @GraphQLDescription("default, live or both")
        public List<String> getWorkspaces() {
            return new ArrayList<>(source.getEntry().getWorkspaces());
        }
    }

    @GraphQLName("ContentReportsAccessReviewAccounts")
    @GraphQLDescription("A page of the accounts")
    public static final class Accounts extends GqlAccessReviewPage {
        private final List<AccountRow> rows;
        private final AccountReview review;

        Accounts(List<Account> accounts, Range range, AccountReview review, Duration unusedAfter, Supplier<String> csv) {
            super(accounts.size(), review.getWhen(), Gaps.of(review, review.getLostLogin(unusedAfter).orElse(null)), csv);
            this.review = review;
            final Instant recordingSince = review.getRecordingSince().orElse(null);
            this.rows = rows(accounts, range, account -> new AccountRow(account, account.getUse(recordingSince, review.getWhen(), unusedAfter)));
        }

        @GraphQLField
        @GraphQLName("rows")
        @GraphQLDescription("The lines of this page")
        public List<AccountRow> getRows() {
            return rows;
        }

        @GraphQLField
        @GraphQLName("recordingSince")
        @GraphQLDescription("When the module started to record the logins, in ISO-8601, or null when it did not start")
        public String getRecordingSince() {
            return text(review.getRecordingSince());
        }

        @GraphQLField
        @GraphQLName("missingUsers")
        @GraphQLDescription("The users that have a role, a token or a login, and that Jahia does not find: deleted, or in a directory that does not answer")
        public List<String> getMissingUsers() {
            return review.getMissingUsers().stream().sorted().collect(Collectors.toList());
        }
    }

    @GraphQLName("ContentReportsAccessReviewAccount")
    @GraphQLDescription("An account, and what is known about its use")
    public static final class AccountRow {
        private final Account account;
        private final Account.Use use;

        AccountRow(Account account, Account.Use use) {
            this.account = account;
            this.use = use;
        }

        @GraphQLField
        @GraphQLName("path")
        @GraphQLDescription("The path of the user")
        public String getPath() {
            return account.getPath();
        }

        @GraphQLField
        @GraphQLName("use")
        @GraphQLDescription("USED, UNUSED, or UNKNOWN when it is too early to tell")
        public String getUse() {
            return use.name();
        }

        @GraphQLField
        @GraphQLName("lastLogin")
        @GraphQLDescription("The last day (UTC) with a recorded login, such as 2027-01-31, or null")
        public String getLastLogin() {
            return text(account.getLastLogin());
        }

        @GraphQLField
        @GraphQLName("created")
        @GraphQLDescription("The creation date in ISO-8601. An external account may have none")
        public String getCreated() {
            return text(account.getCreated());
        }

        @GraphQLField
        @GraphQLName("locked")
        @GraphQLDescription("True when the account is locked")
        public Boolean getLocked() {
            return account.isLocked();
        }

        @GraphQLField
        @GraphQLName("external")
        @GraphQLDescription("True when the account comes from another directory, such as LDAP")
        public Boolean getExternal() {
            return account.isExternal();
        }

        @GraphQLField
        @GraphQLName("activeTokens")
        @GraphQLDescription("The number of API tokens that work. The use of a token is not a login")
        public Integer getActiveTokens() {
            return account.getActiveTokens();
        }
    }

    @GraphQLName("ContentReportsAccessReviewTokens")
    @GraphQLDescription("A page of the personal API tokens")
    public static final class Tokens extends GqlAccessReviewPage {
        private final List<TokenRow> rows;

        Tokens(List<ApiToken> tokens, Range range, AccountReview review, Duration maxAge, Supplier<String> csv) {
            super(tokens.size(), review.getWhen(), Gaps.of(review), csv);
            this.rows = rows(tokens, range, token -> new TokenRow(token, review.getWhen(), maxAge));
        }

        @GraphQLField
        @GraphQLName("rows")
        @GraphQLDescription("The lines of this page")
        public List<TokenRow> getRows() {
            return rows;
        }
    }

    @GraphQLName("ContentReportsAccessReviewToken")
    @GraphQLDescription("A personal API token, without its key")
    public static final class TokenRow {
        private final ApiToken token;
        private final Instant when;
        private final Duration maxAge;

        TokenRow(ApiToken token, Instant when, Duration maxAge) {
            this.token = token;
            this.when = when;
            this.maxAge = maxAge;
        }

        @GraphQLField
        @GraphQLName("ownerPath")
        @GraphQLDescription("The path of the user")
        public String getOwnerPath() {
            return token.getOwnerPath();
        }

        @GraphQLField
        @GraphQLName("name")
        @GraphQLDescription("The name that the user gave to the token")
        public String getName() {
            return token.getName();
        }

        @GraphQLField
        @GraphQLName("state")
        @GraphQLDescription("ACTIVE, EXPIRED or DISABLED")
        public String getState() {
            return token.getState(when).name();
        }

        @GraphQLField
        @GraphQLName("issues")
        @GraphQLDescription("What to review: NO_EXPIRATION, OLD, LOCKED_OWNER. Empty for a token that does not work")
        public List<String> getIssues() {
            return token.getIssues(when, maxAge).stream().map(Enum::name).collect(Collectors.toList());
        }

        @GraphQLField
        @GraphQLName("created")
        @GraphQLDescription("The creation date in ISO-8601")
        public String getCreated() {
            return token.getCreated().toString();
        }

        @GraphQLField
        @GraphQLName("expiration")
        @GraphQLDescription("The expiration date in ISO-8601, or null when the token never expires")
        public String getExpiration() {
            return text(token.getExpiration());
        }

        @GraphQLField
        @GraphQLName("scopes")
        @GraphQLDescription("The API scopes of the token")
        public List<String> getScopes() {
            return token.getScopes();
        }
    }
}
