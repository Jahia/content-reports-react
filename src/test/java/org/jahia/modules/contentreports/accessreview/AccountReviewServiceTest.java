package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeIteratorWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRStoreProvider;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.query.QueryWrapper;
import org.jahia.services.content.decorator.JCRUserNode;
import org.jahia.services.usermanager.JahiaUserManagerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import javax.jcr.Node;
import javax.jcr.RepositoryException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class AccountReviewServiceTest {

    private static final String ALICE = "/users/aa/alice";
    private static final String LDAP_BOB = "/users/providers/ldap/bob";
    private static final String GONE = "/users/cc/gone";
    private static final Instant ENTRIES_READ = Instant.parse("2026-12-02T08:00:00Z");
    private static final Instant LOGIN = Instant.parse("2026-12-01T08:00:00Z");

    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class, Mockito.RETURNS_DEEP_STUBS);
    private final JahiaUserManagerService users = mock(JahiaUserManagerService.class);
    private final LoginHistory history = mock(LoginHistory.class);
    private final RoleReview roles = mock(RoleReview.class);
    private MockedStatic<JCRTemplate> templates;
    private MockedStatic<JahiaUserManagerService> userManagers;

    @BeforeEach
    void connect() throws RepositoryException {
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSession(any())).thenAnswer(call -> ((JCRCallback<?>) call.getArgument(0)).doInJCR(session));
        templates = mockStatic(JCRTemplate.class);
        templates.when(JCRTemplate::getInstance).thenReturn(template);
        userManagers = mockStatic(JahiaUserManagerService.class);
        userManagers.when(JahiaUserManagerService::getInstance).thenReturn(users);
        when(session.getWorkspace().getNodeTypeManager().hasNodeType("patnt:token")).thenReturn(false);
        when(roles.getUsersWithARole()).thenReturn(new TreeSet<>(Collections.singleton(LDAP_BOB)));
        when(roles.getUnreadableGroups()).thenReturn(new TreeSet<>());
        when(roles.getWhen()).thenReturn(ENTRIES_READ);
        when(roles.getMissingPrincipals()).thenReturn(new TreeSet<>());
        when(history.getLastLostLogin()).thenReturn(Optional.empty());
        when(history.getLastLogins()).thenReturn(Collections.singletonMap(ALICE, LOGIN));
        when(history.getRecordingSince()).thenReturn(Optional.of(LOGIN));
        final JCRUserNode bob = user(LDAP_BOB, false);
        when(users.lookupUserByPath(LDAP_BOB, session)).thenReturn(bob);
        localUsers(user(ALICE, true), user("/users/guest", true));
    }

    @AfterEach
    void close() {
        templates.close();
        userManagers.close();
    }

    @Test
    void listsTheLocalUsersAndTheExternalUsersWithARole() throws RepositoryException {
        final AccountReview review = review();

        assertEquals(Arrays.asList(ALICE + " false 2026-12-01", LDAP_BOB + " true -"), review.getAccounts().stream()
                .map(account -> account.getPath() + " " + account.isExternal() + " " + account.getLastLogin().map(LocalDate::toString).orElse("-"))
                .collect(Collectors.toList()));
        assertFalse(review.getTokens().isPresent());
        assertTrue(review.getMissingUsers().isEmpty());
        assertTrue(review.getGaps().isEmpty());
        assertEquals(ENTRIES_READ, review.getWhen(), "the time of the oldest data");
    }

    @Test
    void namesTheUsersThatJahiaDoesNotFind() throws RepositoryException {
        when(roles.getUsersWithARole()).thenReturn(new TreeSet<>(Collections.singleton(GONE)));

        when(roles.getMissingPrincipals()).thenReturn(new TreeSet<>(Collections.singleton("g:gone")));

        assertEquals(Arrays.asList(GONE, "g:gone"), review().getMissingUsers());
    }

    @Test
    void warnsAboutALostLoginThatCanChangeTheUseOfAnAccount() throws RepositoryException {
        final Instant lost = ENTRIES_READ.minus(Duration.ofDays(30));
        when(history.getLastLostLogin()).thenReturn(Optional.of(lost));

        assertEquals(Optional.of(lost), review().getLostLogin(Duration.ofDays(90)));
        localUsers();
        assertFalse(review().getLostLogin(Duration.ofDays(10)).isPresent());
    }

    @Test
    void saysWhatTheReviewOfTheRolesCouldNotRead() throws RepositoryException {
        when(roles.getUnreadableEntries()).thenReturn(2);
        when(roles.getUnreadableGroups()).thenReturn(new TreeSet<>(Collections.singleton("/groups/ldap")));

        final AccountReview.Gaps gaps = review().getGaps();
        assertFalse(gaps.isEmpty());
        assertEquals(2, gaps.getUnreadableEntries());
        assertEquals(Collections.singleton("/groups/ldap"), gaps.getUnreadableGroups());
    }

    @Test
    void countsTheActiveTokensOfEachUser() throws RepositoryException {
        final Node active = apiToken(true);
        final Node stopped = apiToken(false);
        final Node broken = mock(Node.class);
        when(broken.getParent()).thenThrow(new RepositoryException("test"));
        when(session.getWorkspace().getNodeTypeManager().hasNodeType("patnt:token")).thenReturn(true);
        final JCRNodeIteratorWrapper found = iterator(Arrays.asList(active, stopped, broken));
        final QueryWrapper tokenQuery = mock(QueryWrapper.class, Mockito.RETURNS_DEEP_STUBS);
        when(tokenQuery.execute().getNodes()).thenReturn(found);
        when(session.getWorkspace().getQueryManager().createQuery(contains("patnt:token"), anyString())).thenReturn(tokenQuery);

        final AccountReview review = review();

        assertEquals(Arrays.asList(1, 0), review.getAccounts().stream().map(Account::getActiveTokens).collect(Collectors.toList()));
        assertEquals(2, review.getTokens().orElseThrow(AssertionError::new).size());
        assertEquals(1, review.getGaps().getUnreadableTokens());
    }

    @Test
    void failsWhenTheUsersCannotBeListed() throws RepositoryException {
        when(session.getWorkspace().getQueryManager().createQuery(anyString(), anyString()).execute())
                .thenThrow(new RepositoryException("no index"));

        assertThrows(RepositoryException.class, this::review);
    }

    @Test
    void theReviewOfASiteHasItsAccountsAndThoseWithARoleOnIt() throws RepositoryException {
        final String siteUser = "/sites/one/users/aa/carol";
        localUsers(user(ALICE, true), user(siteUser, true), user("/sites/two/users/aa/dave", true));
        when(roles.getUsersWithARole()).thenReturn(new TreeSet<>(Arrays.asList(LDAP_BOB, GONE, "/sites/two/users/aa/gone")));
        when(roles.getMissingPrincipals()).thenReturn(new TreeSet<>(Arrays.asList("g:gone", "g:gone-elsewhere")));
        when(roles.getSnapshot()).thenReturn(new RoleSnapshot(Collections.emptyList(), Collections.emptyList(), ENTRIES_READ));
        final RoleReview site = mock(RoleReview.class);
        // The last two changed after the accounts were read
        when(site.getUsersWithARole()).thenReturn(new TreeSet<>(Arrays.asList(LDAP_BOB, GONE, "/users/guest", "/users/new")));
        when(site.getMissingPrincipals()).thenReturn(new TreeSet<>(Arrays.asList("g:gone", "u:deleted")));
        when(site.getUnreadableEntries()).thenReturn(3);
        when(site.getUnreadableGroups()).thenReturn(new TreeSet<>());
        final AtomicInteger siteReads = new AtomicInteger();
        final AccountReviewService service = new AccountReviewService(history, new RoleReviewService() {
            @Override
            public <T> T review(Question<T> question) throws RepositoryException {
                return question.ask(roles);
            }

            @Override
            <T> T review(RoleSnapshot snapshot, Question<T> question) throws RepositoryException {
                assertEquals(Optional.of("one"), snapshot.getSiteKey());
                siteReads.incrementAndGet();
                return question.ask(site);
            }
        });

        final AccountReview review = service.reviewSite("one");

        assertEquals(new TreeSet<>(Arrays.asList(LDAP_BOB, siteUser)), review.getAccounts().stream().map(Account::getPath).collect(Collectors.toCollection(TreeSet::new)));
        assertEquals(Arrays.asList(GONE, "g:gone", "u:deleted", "/users/new"), review.getMissingUsers());
        assertEquals(3, review.getGaps().getUnreadableEntries());
        assertFalse(review.getTokens().isPresent());
        assertSame(review, service.reviewSite("one"));
        assertEquals(1, siteReads.get());
        assertEquals(4, service.review().getAccounts().size());
    }

    private AccountReview review() throws RepositoryException {
        final RoleReviewService roleReviews = new RoleReviewService() {
            @Override
            public <T> T review(Question<T> question) throws RepositoryException {
                return question.ask(roles);
            }
        };
        return new AccountReviewService(history, roleReviews).review();
    }

    private void localUsers(JCRUserNode... nodes) throws RepositoryException {
        final JCRNodeIteratorWrapper result = iterator(Arrays.asList(nodes));
        when(session.getWorkspace().getQueryManager().createQuery(anyString(), anyString()).execute().getNodes()).thenReturn(result);
    }

    private static JCRNodeIteratorWrapper iterator(List<? extends Node> nodes) {
        final Iterator<? extends Node> iterator = nodes.iterator();
        final JCRNodeIteratorWrapper result = mock(JCRNodeIteratorWrapper.class);
        when(result.hasNext()).thenAnswer(call -> iterator.hasNext());
        when(result.nextNode()).thenAnswer(call -> iterator.next());
        return result;
    }

    private static Node apiToken(boolean isActive) throws RepositoryException {
        final Node owner = mock(Node.class);
        when(owner.getPath()).thenReturn(ALICE);
        when(owner.getIdentifier()).thenReturn(ALICE);
        when(owner.isNodeType("jnt:user")).thenReturn(true);
        final Node node = mock(Node.class, Mockito.RETURNS_DEEP_STUBS);
        when(node.getParent().getParent()).thenReturn(owner);
        when(node.getProperty("jcr:created").getDate()).thenReturn(Calendar.getInstance());
        when(node.getProperty("active").getBoolean()).thenReturn(isActive);
        return node;
    }

    private static JCRUserNode user(String path, boolean isLocal) throws RepositoryException {
        final JCRStoreProvider provider = mock(JCRStoreProvider.class);
        when(provider.isDefault()).thenReturn(isLocal);
        final JCRUserNode user = mock(JCRUserNode.class);
        when(user.getPath()).thenReturn(path);
        when(user.getIdentifier()).thenReturn(path);
        when(user.getProvider()).thenReturn(provider);
        return user;
    }
}
