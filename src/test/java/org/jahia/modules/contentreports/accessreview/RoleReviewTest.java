package org.jahia.modules.contentreports.accessreview;

import org.jahia.modules.contentreports.accessreview.RoleHolder.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.jcr.RepositoryException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rules are the ones of org.jahia.utils.security.AccessManagerUtils: the review must say what Jahia enforces.
 */
class RoleReviewTest {

    private static final String ALICE = "/users/aa/alice";
    private static final String SITE_ALICE = "/sites/one/users/aa/alice";
    private static final String BOB = "/users/bb/bob";
    private static final String ROOT = "/users/root";
    private static final String EDITORS = "/groups/editors";
    private static final String SITE_EDITORS = "/sites/one/groups/editors";

    private final FakeDirectory directory = new FakeDirectory();
    private final List<AccessEntry> entries = new ArrayList<>();

    @BeforeEach
    void createPrincipals() {
        directory.users.addAll(Arrays.asList(ALICE, SITE_ALICE, BOB, ROOT));
        directory.group("/groups/administrators", ROOT);
        directory.group("/groups/users");
        directory.group("/groups/guest");
        directory.group("/sites/one/groups/site-users");
    }

    @Test
    void findsARoleThatIsGivenDirectly() throws RepositoryException {
        grant("/sites/one/home", "u:bob", "editor");

        assertEquals(Collections.singletonList("GRANT editor /sites/one/home direct"), rolesOf(BOB));
        assertEquals(Collections.singletonList("USER " + BOB), holdersOf("editor"));
    }

    @Test
    void findsARoleThroughNestedGroups() throws RepositoryException {
        directory.group(EDITORS, "/groups/writers");
        directory.group("/groups/writers", BOB);
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Collections.singletonList("GRANT editor /sites/one via " + EDITORS), rolesOf(BOB));
        assertEquals(Collections.singletonList("USER " + BOB + " via " + EDITORS), holdersOf("editor"));
    }

    @Test
    void aNameOnASiteMeansTheSitePrincipalAndTheGlobalOne() {
        directory.group(EDITORS, BOB);
        directory.group(SITE_EDITORS, SITE_ALICE);
        grant("/sites/one", "g:editors", "editor");
        grant("/sites/one", "u:alice", "reviewer");

        assertEquals(1, rolesOf(BOB).size());
        assertEquals(2, rolesOf(SITE_ALICE).size());
        assertEquals(Collections.singletonList("GRANT reviewer /sites/one direct"), rolesOf(ALICE));
    }

    @Test
    void aSitePrincipalHasNoRoleOutsideItsSite() {
        directory.group(SITE_EDITORS, SITE_ALICE);
        grant("/sites/two", "g:editors", "editor");
        grant("/", "u:alice", "web-designer");

        assertTrue(rolesOf(SITE_ALICE).isEmpty());
        assertEquals(1, rolesOf(ALICE).size());
    }

    @Test
    void showsAGroupOfAllUsersOnceAndNotEachUser() throws RepositoryException {
        grant("/", "g:users", "reader");
        grant("/", "g:guest", "reader");
        grant("/sites/one", "g:site-users", "reader");

        assertEquals(Arrays.asList("ALL_USERS /groups/users", "VISITORS /groups/guest", "SITE_USERS /sites/one/groups/site-users"),
                holdersOf("reader"));
        assertEquals(3, rolesOf(BOB).size());
        assertEquals(2, rolesOf("/sites/two/users/carl").size());
    }

    @Test
    void aVisitorIsNotAUserWhoIsLoggedIn() {
        grant("/", "g:users", "reader");
        grant("/sites/one", "g:site-users", "reader");
        grant("/sites/one", "g:guest", "reader");

        assertEquals(Collections.singletonList("GRANT reader /sites/one via /groups/guest"), rolesOf("/users/guest"));
    }

    @Test
    void namesTheFullAdministratorsThatNoEntryNames() throws RepositoryException {
        assertEquals(Collections.singletonList("GRANT " + RoleReview.FULL_ADMINISTRATOR + " / via /groups/administrators"), rolesOf(ROOT));
        assertEquals(Collections.singletonList("USER " + ROOT + " via /groups/administrators"), holdersOf(RoleReview.FULL_ADMINISTRATOR));
    }

    @Test
    void rootIsAFullAdministratorWithoutTheGroup() throws RepositoryException {
        directory.group("/groups/administrators");

        assertEquals(Collections.singletonList("GRANT " + RoleReview.FULL_ADMINISTRATOR + " / direct"), rolesOf(ROOT));
        assertEquals(Arrays.asList("EMPTY_GROUP /groups/administrators via /groups/administrators", "USER " + ROOT),
                holdersOf(RoleReview.FULL_ADMINISTRATOR));
    }

    /** Jahia compares the name only. */
    @Test
    void namesEachUserWithTheNameOfTheRootUser() throws RepositoryException {
        directory.users.add("/sites/one/users/root");

        assertEquals(Arrays.asList("USER " + ROOT + " via /groups/administrators", "USER /sites/one/users/root"), holdersOf(RoleReview.FULL_ADMINISTRATOR));
        assertEquals(1, rolesOf("/sites/one/users/root").size());
        assertTrue(review().getUsersWithARole().contains("/sites/one/users/root"));
    }

    @Test
    void showsAnEntryWhosePrincipalIsGone() throws RepositoryException {
        grant("/sites/one", "u:gone", "editor");
        grant("/sites/one", "g:gone", "editor");

        assertEquals(Arrays.asList("MISSING u:gone", "MISSING g:gone"), holdersOf("editor"));
    }

    @Test
    void leavesOutTheOwnerOfAHomeFolderOnly() throws RepositoryException {
        grant(BOB, "u:bob", "owner");
        grant(BOB + "/files/private", "u:bob", "owner");
        grant("/sites/one/home", "u:bob", "owner");
        grant(ALICE, "u:bob", "owner");

        assertEquals(Arrays.asList("GRANT owner /sites/one/home direct", "GRANT owner " + ALICE + " direct"), rolesOf(BOB));
        assertEquals(2, holdersOf("owner").size());
    }

    @Test
    void keepsARefusalApartFromAGrant() {
        entries.add(new AccessEntry("/sites/one/home", "u:bob", false, "editor", Collections.singleton("default")));

        assertEquals(Collections.singletonList("DENY editor /sites/one/home direct"), rolesOf(BOB));
    }

    @Test
    void survivesGroupsThatContainEachOther() throws RepositoryException {
        directory.group(EDITORS, "/groups/writers", BOB);
        directory.group("/groups/writers", EDITORS, ALICE);
        grant("/sites/one", "g:editors", "editor");

        assertEquals(2, holdersOf("editor").size());
    }

    @Test
    void readsGroupsThatAreNestedVeryDeep() throws RepositoryException {
        final int depth = 20_000;
        for (int i = 0; i < depth; i++) {
            directory.group("/groups/g" + i, "/groups/g" + (i + 1));
        }
        directory.group("/groups/g" + depth, BOB);
        grant("/sites/one", "g:g0", "editor");

        assertEquals(Collections.singletonList("USER " + BOB + " via /groups/g0"), holdersOf("editor"));
    }

    /** A group that was deleted and created again: the old reference is broken, the new one is not. */
    @Test
    void readsAGroupThatAnotherGroupRefersToWithABrokenReference() throws RepositoryException {
        directory.group(EDITORS, "/groups/old", "/groups/new");
        directory.group("/groups/old", "/groups/writers");
        directory.group("/groups/new", "/groups/between");
        directory.group("/groups/between", "/groups/writers");
        directory.group("/groups/writers", BOB);
        directory.missing.add("/groups/old > /groups/writers");
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Arrays.asList("MISSING /groups/writers via " + EDITORS, "USER " + BOB + " via " + EDITORS), holdersOf("editor"));
    }

    @Test
    void showsAGroupOfAllUsersInsideAnotherGroup() throws RepositoryException {
        directory.group(EDITORS, "/sites/one/groups/site-users");
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Collections.singletonList("SITE_USERS /sites/one/groups/site-users via " + EDITORS), holdersOf("editor"));
    }

    @Test
    void listsTheRolesThatAreInUse() {
        grant("/sites/one", "u:bob", "reviewer");
        grant("/sites/one", "u:bob", "editor");

        assertEquals(Arrays.asList(RoleReview.FULL_ADMINISTRATOR, "editor", "reviewer"), new ArrayList<>(review().getRoles()));
    }

    @Test
    void showsAGroupThatGivesARoleToNobody() throws RepositoryException {
        directory.group(EDITORS, "/groups/writers");
        directory.group("/groups/writers");
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Collections.singletonList("EMPTY_GROUP " + EDITORS + " via " + EDITORS), holdersOf("editor"));
    }

    @Test
    void showsAGroupWhoseMembersCannotBeRead() throws RepositoryException {
        directory.group(EDITORS, "/groups/writers", BOB);
        directory.group("/groups/writers");
        directory.unreadable.add("/groups/writers");
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Arrays.asList("USER " + BOB + " via " + EDITORS, "UNREADABLE_GROUP /groups/writers via " + EDITORS), holdersOf("editor"));
        final RoleReview review = review();
        review.getUsersWithARole();
        assertEquals(Collections.singleton("/groups/writers"), review.getUnreadableGroups());
    }

    @Test
    void showsTheOtherMembersOfAGroupWithABrokenMember() throws RepositoryException {
        directory.group(EDITORS, BOB, "/users/cc/gone");
        directory.missing.add("/users/cc/gone");
        directory.unreadable.add(EDITORS);
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Arrays.asList("UNREADABLE_GROUP " + EDITORS + " via " + EDITORS, "MISSING /users/cc/gone via " + EDITORS,
                "USER " + BOB + " via " + EDITORS), holdersOf("editor"));
        assertTrue(review().getUsersWithARole().containsAll(Arrays.asList(BOB, "/users/cc/gone")));
    }

    @Test
    void reportsAMemberThatIsNoUserAndNoGroup() throws RepositoryException {
        directory.group(EDITORS, "/sites/one/home", BOB);
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Arrays.asList("UNREADABLE_GROUP " + EDITORS + " via " + EDITORS, "USER " + BOB + " via " + EDITORS), holdersOf("editor"));
    }

    /** Nobody knows the members of such a group: the review of the accounts names the group. */
    @Test
    void namesTheGroupsThatJahiaDoesNotFind() throws RepositoryException {
        directory.group(EDITORS, "/groups/providers/ldap/lost", BOB);
        directory.missing.add("/groups/providers/ldap/lost");
        grant("/sites/one", "g:editors", "editor");
        grant("/sites/one", "g:gone", "editor");
        grant("/sites/one", "u:gone", "editor");
        final RoleReview review = review();

        assertEquals(new java.util.TreeSet<>(Arrays.asList(BOB, ROOT)), review.getUsersWithARole());
        assertEquals(new java.util.TreeSet<>(Arrays.asList("/groups/providers/ldap/lost", "g:gone", "u:gone")), review.getMissingPrincipals());
    }

    /** The pages of a table share the members, and each answer still names the groups that it could not read. */
    @Test
    void sharesTheMembersBetweenReviews() throws RepositoryException {
        directory.group(EDITORS, BOB);
        directory.unreadable.add(EDITORS);
        grant("/sites/one", "g:editors", "editor");
        grant("/sites/one", "u:bob", "reviewer");
        final RoleSnapshot snapshot = new RoleSnapshot(entries, Collections.emptyList(), Instant.EPOCH);

        new RoleReview(snapshot, directory).getHoldersOf("editor");
        final RoleReview secondPage = new RoleReview(snapshot, directory);
        secondPage.getHoldersOf("editor");
        final RoleReview otherRole = new RoleReview(snapshot, directory);
        otherRole.getHoldersOf("reviewer");

        assertEquals(1, directory.reads.size());
        assertEquals(Collections.singleton(EDITORS), secondPage.getUnreadableGroups());
        assertTrue(otherRole.getUnreadableGroups().isEmpty());
    }

    /** A server with 50,000 users has 50,000 of these entries. */
    @Test
    void doesNotSearchTheOwnerOfEachHomeFolder() throws RepositoryException {
        grant(BOB, "u:bob", "owner");
        grant(ALICE + "/bob", "u:bob", "owner");

        assertEquals(Collections.singletonList("USER " + BOB), holdersOf("owner"));
        assertEquals(Collections.singleton("bob"), new java.util.HashSet<>(directory.searches));
        assertEquals(2, directory.searches.size());
    }

    @Test
    void anExternalGroupCanHaveTheNameOfAGroupOfAllUsers() throws RepositoryException {
        directory.group(EDITORS, "/groups/providers/ldap/users");
        directory.group("/groups/providers/ldap/users", BOB);
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Collections.singletonList("USER " + BOB + " via " + EDITORS), holdersOf("editor"));
    }

    /** Jahia finds one global group for a name, so the other one gives nothing. */
    @Test
    void usesTheGroupThatJahiaFindsForTheName() {
        directory.group(EDITORS, ALICE);
        directory.group("/groups/providers/ldap/editors", BOB);
        grant("/sites/one", "g:editors", "editor");

        assertEquals(1, rolesOf(ALICE).size());
        assertTrue(rolesOf(BOB).isEmpty());
    }

    @Test
    void readsTheMembersOfAGroupOnce() throws RepositoryException {
        directory.group(EDITORS, BOB);
        for (int i = 0; i < 50; i++) {
            grant("/sites/one/page" + i, "g:editors", "editor");
        }

        assertEquals(50, holdersOf("editor").size());
        assertEquals(1, directory.reads.stream().filter(EDITORS::equals).count());
    }

    @Test
    void aVisitorGetsNothingFromAnotherGroup() {
        directory.group(EDITORS, "/users/guest");
        grant("/sites/one", "g:editors", "editor");

        assertTrue(rolesOf("/users/guest").isEmpty());
    }

    @Test
    void listsTheUsersThatHaveARole() throws RepositoryException {
        directory.group(EDITORS, BOB);
        grant("/sites/one", "g:editors", "editor");
        grant("/sites/one", "u:gone", "editor");
        grant("/", "g:users", "reader");
        grant(ALICE, "u:alice", "owner");

        assertEquals(new java.util.TreeSet<>(Arrays.asList(BOB, ROOT)), review().getUsersWithARole());
    }

    @Test
    void knowsThePathsOfTheUsers() throws RepositoryException {
        directory.users.add(BOB);

        assertTrue(review().isUser(BOB));
        for (String path : Arrays.asList("/users/gone", EDITORS, "/sites/one/home", "bob", "", null)) {
            assertFalse(review().isUser(path), path);
        }
    }

    @Test
    void theReviewOfASiteHasTheEntriesOfThisSiteOnly() throws RepositoryException {
        directory.group("/groups/administrators", ROOT, BOB);
        directory.group(EDITORS, BOB);
        grant("/", "u:bob", "web-designer");
        grant("/sites/one", "g:editors", "editor");
        grant("/sites/one/home", "u:gone", "reviewer");
        grant("/sites/oneMore", "u:bob", "reviewer");
        grant("/sites/two", "u:alice", "editor");
        final RoleReview site = siteReview(Collections.emptyList());

        assertEquals(new java.util.TreeSet<>(Arrays.asList("editor", "reviewer")), site.getRoles());
        assertEquals(Collections.singletonList("/sites/one"), site.getRolesOf(BOB).stream()
                .map(grant -> grant.getEntry().getNodePath()).collect(Collectors.toList()));
        assertEquals(Collections.singletonList(BOB), site.getHoldersOf("editor").stream().map(RoleHolder::getPath).collect(Collectors.toList()));
        assertTrue(site.getHoldersOf(RoleReview.FULL_ADMINISTRATOR).isEmpty());
        assertEquals(Collections.singleton(BOB), site.getUsersWithARole());
        assertEquals(Collections.singleton("u:gone"), site.getMissingPrincipals());
    }

    /** Jahia gives the group a role on each site: its members would bring the users of all sites. */
    @Test
    void theReviewOfASiteShowsTheGroupOfAllPrivilegedUsersOnce() throws RepositoryException {
        directory.group("/groups/privileged", BOB);
        grant("/sites/one", "g:privileged", "privileged");
        final RoleReview site = siteReview(Collections.emptyList());

        final List<RoleHolder> holders = site.getHoldersOf("privileged");
        assertEquals(1, holders.size());
        assertEquals(Kind.ALL_PRIVILEGED, holders.get(0).getKind());
        assertEquals("/groups/privileged", holders.get(0).getPath());
        assertTrue(site.getUsersWithARole().isEmpty());
        assertEquals(1, site.getRolesOf(BOB).size());
        assertEquals(Collections.singletonList("USER " + BOB + " via /groups/privileged"), holdersOf("privileged"));
    }

    @Test
    void theReviewOfASiteDoesNotExpandThisGroupInsideAnotherOneAndTheServerDoes() throws RepositoryException {
        directory.group("/groups/privileged", BOB);
        directory.group(EDITORS, "/groups/privileged", ALICE);
        grant("/sites/one", "g:editors", "editor");
        final RoleSnapshot server = new RoleSnapshot(entries, Collections.emptyList(), Instant.EPOCH);

        // The two reviews share the snapshot, whatever the order
        for (int i = 0; i < 2; i++) {
            assertEquals(Collections.singleton(ALICE), new RoleReview(server.ofSite("one"), directory).getUsersWithARole());
            assertEquals(new java.util.TreeSet<>(Arrays.asList(ALICE, BOB, ROOT)), new RoleReview(server, directory).getUsersWithARole());
        }
    }

    @Test
    void theReviewOfASiteKnowsAUserOfAnotherSiteOnlyWithARoleOnIt() throws RepositoryException {
        directory.users.add("/sites/two/users/aa/carol");
        final RoleReview site = siteReview(Collections.emptyList());

        assertTrue(site.isUser(SITE_ALICE));
        assertTrue(site.isUser(ALICE));
        assertFalse(site.isUser("/sites/two/users/aa/carol"));
        assertTrue(review().isUser("/sites/two/users/aa/carol"));
        directory.group(EDITORS, "/sites/two/users/aa/carol");
        grant("/sites/one", "g:editors", "editor");
        assertTrue(siteReview(Collections.emptyList()).isUser("/sites/two/users/aa/carol"));
    }

    @Test
    void theReviewOfASiteCountsTheEntriesThatCanBeOnThisSite() {
        assertEquals(2, siteReview(Arrays.asList("/sites/one/home/j:acl/a", "", "/sites/two/j:acl/b", "/j:acl/c")).getUnreadableEntries());
    }

    private RoleReview siteReview(List<String> unreadable) {
        return new RoleReview(new RoleSnapshot(entries, unreadable, Instant.EPOCH).ofSite("one"), directory);
    }

    private void grant(String nodePath, String principal, String role) {
        entries.add(new AccessEntry(nodePath, principal, true, role, Collections.singleton("default")));
    }

    private RoleReview review() {
        return new RoleReview(new RoleSnapshot(entries, Collections.emptyList(), Instant.EPOCH), directory);
    }

    private List<String> rolesOf(String userPath) {
        return review().getRolesOf(userPath).stream()
                .map(grant -> (grant.getEntry().isGranted() ? "GRANT " : "DENY ") + grant.getEntry().getRole() + " "
                        + grant.getEntry().getNodePath() + grant.getGroupPath().map(path -> " via " + path).orElse(" direct"))
                .collect(Collectors.toList());
    }

    private List<String> holdersOf(String role) throws RepositoryException {
        return review().getHoldersOf(role).stream()
                .map(holder -> holder.getKind() + " " + (holder.getPath() == null ? holder.getEntry().getPrincipal() : holder.getPath())
                        + holder.getGroupPath().map(path -> " via " + path).orElse(""))
                .collect(Collectors.toList());
    }

    /** Follows the memberships like JahiaGroupManagerService. */
    private static final class FakeDirectory implements PrincipalDirectory {
        private final List<String> users = new ArrayList<>();
        private final Map<String, List<String>> groups = new HashMap<>();
        private final List<String> unreadable = new ArrayList<>();
        private final List<String> missing = new ArrayList<>();
        private final List<String> reads = new ArrayList<>();
        private final List<String> searches = new ArrayList<>();

        private void group(String path, String... members) {
            groups.put(path, Arrays.asList(members));
        }

        @Override
        public Optional<String> findUser(String name, String siteKey) {
            searches.add(name);
            final String start = siteKey == null ? "/users/" : "/sites/" + siteKey + "/users/";
            return users.stream().filter(path -> path.startsWith(start) && path.endsWith("/" + name)).findFirst();
        }

        @Override
        public Optional<String> findGroup(String name, String siteKey) {
            final String path = (siteKey == null ? "" : "/sites/" + siteKey) + "/groups/" + name;
            return groups.containsKey(path) ? Optional.of(path) : Optional.empty();
        }

        @Override
        public boolean isUser(String userPath) {
            return users.contains(userPath);
        }

        @Override
        public List<String> getGroupsOf(String userPath) {
            final List<String> found = new ArrayList<>();
            collect(userPath, found);
            return found;
        }

        private void collect(String member, List<String> found) {
            groups.forEach((group, members) -> {
                if (members.contains(member) && !found.contains(group)) {
                    found.add(group);
                    collect(group, found);
                }
            });
        }

        @Override
        public Members getMembersOf(String groupPath) {
            reads.add(groupPath);
            final List<String> members = groups.getOrDefault(groupPath, Collections.emptyList());
            // A reference can be broken in one group only
            final Predicate<String> isMissing = path -> missing.contains(path) || missing.contains(groupPath + " > " + path);
            return new Members(members.stream().filter(isMissing.negate()).collect(Collectors.toList()),
                    members.stream().filter(isMissing).collect(Collectors.toList()),
                    groups.containsKey(groupPath) && !unreadable.contains(groupPath));
        }

        @Override
        public Set<String> getUsersNamed(String name) {
            return users.stream().filter(path -> path.endsWith("/" + name)).collect(Collectors.toSet());
        }

        @Override
        public String getRootUserPath() {
            return ROOT;
        }
    }
}
