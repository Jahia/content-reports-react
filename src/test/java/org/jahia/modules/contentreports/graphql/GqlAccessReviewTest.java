package org.jahia.modules.contentreports.graphql;

import org.jahia.modules.contentreports.accessreview.AccessEntry;
import org.jahia.modules.contentreports.accessreview.AccessReviewSettings;
import org.jahia.modules.contentreports.accessreview.Account;
import org.jahia.modules.contentreports.accessreview.AccountReview;
import org.jahia.modules.contentreports.accessreview.AccountReviewService;
import org.jahia.modules.contentreports.accessreview.ApiToken;
import org.jahia.modules.contentreports.accessreview.RoleGrant;
import org.jahia.modules.contentreports.accessreview.RoleReview;
import org.jahia.modules.contentreports.accessreview.RoleReviewService;
import org.jahia.modules.graphql.provider.dxm.BaseGqlClientException;
import org.jahia.modules.graphql.provider.dxm.security.GraphQLRequiresPermission;
import org.jahia.osgi.BundleUtils;
import org.jahia.services.content.JCRSessionFactory;
import org.jahia.services.usermanager.JahiaUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import javax.jcr.RepositoryException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The GraphQL fields of the access review: who can use them, their pages and their errors.
 */
class GqlAccessReviewTest {

    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private static final String ALICE = "/users/ab/alice";

    private final RoleReview roles = mock(RoleReview.class);
    private final AccountReview accounts = mock(AccountReview.class);
    private final RoleReviewService roleReviews = mock(RoleReviewService.class);
    private final AccountReviewService accountReviews = mock(AccountReviewService.class);
    private final AccessReviewSettings settings = new AccessReviewSettings();
    private final GqlAccessReview review = new GqlAccessReview(roleReviews, accountReviews, settings, null);

    @BeforeEach
    void setUp() throws RepositoryException {
        when(roleReviews.review(any())).thenAnswer(call -> ((RoleReviewService.Question<?>) call.getArgument(0)).ask(roles));
        when(roles.getWhen()).thenReturn(NOW);
        when(roles.getUnreadableGroups()).thenReturn(new TreeSet<>());
        when(accountReviews.review()).thenReturn(accounts);
        when(accounts.getWhen()).thenReturn(NOW);
        when(accounts.getRecordingSince()).thenReturn(Optional.empty());
        final AccountReview.Gaps gaps = mock(AccountReview.Gaps.class);
        when(gaps.getUnreadableGroups()).thenReturn(new TreeSet<>());
        when(accounts.getGaps()).thenReturn(gaps);
    }

    @Test
    void isForServerAdministratorsOnly() throws NoSuchMethodException {
        assertEquals("admin", ContentReportsQueryExtension.class.getMethod("contentReportsAccessReview", Boolean.class, String.class)
                .getAnnotation(GraphQLRequiresPermission.class).value());
    }

    @Test
    void refreshesOnDemand() {
        try (MockedStatic<BundleUtils> bundles = mockStatic(BundleUtils.class)) {
            bundles.when(() -> BundleUtils.getOsgiService(RoleReviewService.class, null)).thenReturn(roleReviews);
            bundles.when(() -> BundleUtils.getOsgiService(AccountReviewService.class, null)).thenReturn(accountReviews);
            bundles.when(() -> BundleUtils.getOsgiService(AccessReviewSettings.class, null)).thenReturn(settings);

            ContentReportsQueryExtension.contentReportsAccessReview(null, null);
            verify(accountReviews, never()).refresh();
            ContentReportsQueryExtension.contentReportsAccessReview(true, null);
            verify(accountReviews).refresh();
        }
    }

    /** The key of a site page can be missing by mistake: the answer must not be the review of the server. */
    @Test
    void refusesAnUnknownSite() throws RepositoryException {
        when(roleReviews.isSite("one")).thenReturn(true);
        try (MockedStatic<BundleUtils> bundles = mockStatic(BundleUtils.class)) {
            bundles.when(() -> BundleUtils.getOsgiService(RoleReviewService.class, null)).thenReturn(roleReviews);
            bundles.when(() -> BundleUtils.getOsgiService(AccountReviewService.class, null)).thenReturn(accountReviews);
            bundles.when(() -> BundleUtils.getOsgiService(AccessReviewSettings.class, null)).thenReturn(settings);

            assertNotNull(ContentReportsQueryExtension.contentReportsAccessReview(true, "one"));
            for (String key : Arrays.asList("", "gone")) {
                assertThrows(BaseGqlClientException.class, () -> ContentReportsQueryExtension.contentReportsAccessReview(true, key), key);
            }
            verify(accountReviews).refresh();
        }
    }

    @Test
    void readsOneSiteOnly() throws RepositoryException {
        final Account carol = account("/sites/one/users/carol", Account.Use.USED);
        when(roleReviews.reviewSite(eq("one"), any())).thenAnswer(call -> ((RoleReviewService.Question<?>) call.getArgument(1)).ask(roles));
        when(roles.getRoles()).thenReturn(new TreeSet<>(Collections.singleton("editor")));
        when(accountReviews.reviewSite("one")).thenReturn(accounts);
        when(accounts.getAccounts()).thenReturn(Collections.singletonList(carol));
        when(accounts.getTokens()).thenReturn(Optional.of(Collections.emptyList()));
        final GqlAccessReview site = new GqlAccessReview(roleReviews, accountReviews, settings, "one");

        assertEquals(Collections.singletonList("editor"), site.getRoles());
        assertEquals(Collections.singletonList("/sites/one/users/carol"), site.getUsers("carol"));
        assertEquals(1, site.getAccounts(null, null, null, null).getTotal());
        assertEquals(0, site.getApiTokens(null, null, null, null).getTotal());
        assertEquals(0, site.getHoldersOfRole("editor", null, null).getTotal());
        when(roles.isUser(ALICE)).thenReturn(true);
        assertEquals(0, site.getRolesOfUser(ALICE, null, null).getTotal());
        verify(roleReviews, never()).review(any());
        verify(accountReviews, never()).review();
    }

    @Test
    void saysThatTheServiceIsMissing() {
        try (MockedStatic<BundleUtils> bundles = mockStatic(BundleUtils.class)) {
            assertThrows(BaseGqlClientException.class, () -> ContentReportsQueryExtension.contentReportsAccessReview(false, null));
        }
    }

    @Test
    void givesOnePageAndAllTheLinesAsCsv() throws RepositoryException {
        when(roles.isUser(ALICE)).thenReturn(true);
        final List<RoleGrant> grants = IntStream.range(0, 5).mapToObj(i -> grant("role" + i)).collect(Collectors.toList());
        when(roles.getRolesOf(ALICE)).thenReturn(grants);

        final GqlAccessReviewPage.Grants page = review.getRolesOfUser(ALICE, 3, 10);

        assertEquals(5, page.getTotal());
        assertEquals(Arrays.asList("role3", "role4"), page.getRows().stream().map(GqlAccessReviewPage.Grant::getRole).collect(Collectors.toList()));
        assertEquals("2027-01-01T00:00:00Z", page.getReadAt());
        assertTrue(page.getGaps().getComplete());
        try (MockedStatic<JCRSessionFactory> sessions = mockStatic(JCRSessionFactory.class)) {
            final JCRSessionFactory factory = mock(JCRSessionFactory.class);
            final JahiaUser user = mock(JahiaUser.class);
            when(factory.getCurrentUser()).thenReturn(user);
            sessions.when(JCRSessionFactory::getInstance).thenReturn(factory);
            assertEquals(6, page.getCsv().split("\n").length);
        }
    }

    @Test
    void saysThatAReviewIsNotComplete() throws RepositoryException {
        when(roles.getHoldersOf("editor")).thenReturn(Collections.emptyList());
        when(roles.getUnreadableGroups()).thenReturn(new TreeSet<>(Collections.singleton("/groups/ldap")));

        final GqlAccessReviewPage.Gaps gaps = review.getHoldersOfRole("editor", null, null).getGaps();

        assertFalse(gaps.getComplete());
        assertEquals(Collections.singletonList("/groups/ldap"), gaps.getUnreadableGroups());
    }

    @ParameterizedTest
    @CsvSource({"-1,10", "0,0", "0,501"})
    void refusesAWrongPage(int offset, int limit) throws RepositoryException {
        assertThrows(BaseGqlClientException.class, () -> review.getHoldersOfRole("editor", offset, limit));
        verify(roleReviews, never()).review(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 36501})
    void refusesAWrongNumberOfDays(int days) {
        assertThrows(BaseGqlClientException.class, () -> review.getAccounts(days, null, null, null));
        assertThrows(BaseGqlClientException.class, () -> review.getApiTokens(days, null, null, null));
    }

    @Test
    void refusesAPathThatIsNotAUser() {
        assertThrows(BaseGqlClientException.class, () -> review.getRolesOfUser("/sites/a/home", null, null));
    }

    @Test
    void hidesTheDetailsOfAnError() throws RepositoryException {
        when(accountReviews.review()).thenThrow(new RepositoryException("secret detail"));

        final BaseGqlClientException e = assertThrows(BaseGqlClientException.class, () -> review.getAccounts(null, null, null, null));
        assertFalse(e.getMessage().contains("secret detail"));
    }

    @Test
    void keepsTheAccountsThatAreNotUsed() {
        final Account unused = account("/users/unused", Account.Use.UNUSED);
        final Account used = account("/users/a-used", Account.Use.USED);
        when(accounts.getAccounts()).thenReturn(Arrays.asList(unused, used));
        when(accounts.getMissingUsers()).thenReturn(Arrays.asList("/users/z", "/users/y"));

        assertEquals(Arrays.asList("/users/a-used", "/users/unused"), paths(review.getAccounts(null, null, null, null)));
        final GqlAccessReviewPage.Accounts page = review.getAccounts(30, true, null, null);
        assertEquals(Collections.singletonList("/users/unused"), paths(page));
        assertEquals("UNUSED", page.getRows().get(0).getUse());
        assertEquals(Arrays.asList("/users/y", "/users/z"), page.getMissingUsers());
        assertNull(page.getRecordingSince());
    }

    @Test
    void keepsTheTokensToReview() {
        final ApiToken old = token("old", EnumSet.of(ApiToken.Issue.OLD));
        final ApiToken fine = token("fine", EnumSet.noneOf(ApiToken.Issue.class));
        when(accounts.getTokens()).thenReturn(Optional.of(Arrays.asList(old, fine)));

        assertEquals(2, review.getApiTokens(null, false, null, null).getTotal());
        final GqlAccessReviewPage.Tokens page = review.getApiTokens(null, true, null, null);
        assertEquals(1, page.getTotal());
        assertEquals(Collections.singletonList("OLD"), page.getRows().get(0).getIssues());
        assertNull(page.getRows().get(0).getExpiration());
    }

    @Test
    void hasNoTokensWithoutTheirModule() {
        when(accounts.getTokens()).thenReturn(Optional.empty());

        assertNull(review.getApiTokens(null, null, null, null));
    }

    @Test
    void findsUsersByAPartOfTheName() {
        final List<Account> found = Arrays.asList(account("/users/aa/malice", Account.Use.USED), account(ALICE, Account.Use.USED),
                account("/users/aa/alice2", Account.Use.USED), account("/users/alice/bob", Account.Use.USED));
        when(accounts.getAccounts()).thenReturn(found);

        assertEquals(Arrays.asList(ALICE, "/users/aa/alice2", "/users/aa/malice"), review.getUsers(" ALICE "));
        assertTrue(review.getUsers(" ").isEmpty());
    }

    private static RoleGrant grant(String role) {
        final RoleGrant grant = mock(RoleGrant.class);
        when(grant.getEntry()).thenReturn(new AccessEntry("/sites/a", "u:alice", true, role, Collections.singleton("live")));
        when(grant.getGroupPath()).thenReturn(Optional.empty());
        return grant;
    }

    private static Account account(String path, Account.Use use) {
        final Account account = mock(Account.class);
        when(account.getPath()).thenReturn(path);
        when(account.getUse(any(), eq(NOW), any(Duration.class))).thenReturn(use);
        return account;
    }

    private static ApiToken token(String name, EnumSet<ApiToken.Issue> issues) {
        final ApiToken token = mock(ApiToken.class);
        when(token.getOwnerPath()).thenReturn(ALICE);
        when(token.getName()).thenReturn(name);
        when(token.getIssues(eq(NOW), any(Duration.class))).thenReturn(issues);
        when(token.getExpiration()).thenReturn(Optional.empty());
        return token;
    }

    private static List<String> paths(GqlAccessReviewPage.Accounts page) {
        return page.getRows().stream().map(GqlAccessReviewPage.AccountRow::getPath).collect(Collectors.toList());
    }
}
