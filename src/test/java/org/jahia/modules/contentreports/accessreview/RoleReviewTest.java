package org.jahia.modules.contentreports.accessreview;

import org.jahia.modules.contentreports.accessreview.RoleHolder.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    void findsARoleThatIsGivenDirectly() {
        grant("/sites/one/home", "u:bob", "editor");

        assertEquals(Collections.singletonList("GRANT editor /sites/one/home direct"), rolesOf(BOB));
        assertEquals(Collections.singletonList("USER " + BOB), holdersOf("editor"));
    }

    @Test
    void findsARoleThroughNestedGroups() {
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
    void showsAGroupOfAllUsersOnceAndNotEachUser() {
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
    void namesTheFullAdministratorsThatNoEntryNames() {
        assertEquals(Collections.singletonList("GRANT " + RoleReview.FULL_ADMINISTRATOR + " / via /groups/administrators"), rolesOf(ROOT));
        assertEquals(Collections.singletonList("USER " + ROOT + " via /groups/administrators"), holdersOf(RoleReview.FULL_ADMINISTRATOR));
    }

    @Test
    void rootIsAFullAdministratorWithoutTheGroup() {
        directory.group("/groups/administrators");

        assertEquals(Collections.singletonList("GRANT " + RoleReview.FULL_ADMINISTRATOR + " / direct"), rolesOf(ROOT));
        assertEquals(Arrays.asList("EMPTY_GROUP /groups/administrators via /groups/administrators", "USER " + ROOT),
                holdersOf(RoleReview.FULL_ADMINISTRATOR));
    }

    @Test
    void showsAnEntryWhosePrincipalIsGone() {
        grant("/sites/one", "u:gone", "editor");
        grant("/sites/one", "g:gone", "editor");

        assertEquals(Arrays.asList("MISSING u:gone", "MISSING g:gone"), holdersOf("editor"));
    }

    @Test
    void leavesOutTheOwnerOfAHomeFolderOnly() {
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
    void survivesGroupsThatContainEachOther() {
        directory.group(EDITORS, "/groups/writers", BOB);
        directory.group("/groups/writers", EDITORS, ALICE);
        grant("/sites/one", "g:editors", "editor");

        assertEquals(2, holdersOf("editor").size());
    }

    @Test
    void showsAGroupOfAllUsersInsideAnotherGroup() {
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
    void showsAGroupThatGivesARoleToNobody() {
        directory.group(EDITORS, "/groups/writers");
        directory.group("/groups/writers");
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Collections.singletonList("EMPTY_GROUP " + EDITORS + " via " + EDITORS), holdersOf("editor"));
    }

    @Test
    void showsAGroupWhoseMembersCannotBeRead() {
        directory.group(EDITORS, "/groups/writers", BOB);
        directory.group("/groups/writers");
        directory.unreadable.add("/groups/writers");
        grant("/sites/one", "g:editors", "editor");

        assertEquals(Arrays.asList("UNREADABLE_GROUP /groups/writers via " + EDITORS, "USER " + BOB + " via " + EDITORS), holdersOf("editor"));
        final RoleReview review = review();
        review.getUsersWithARole();
        assertEquals(Collections.singleton("/groups/writers"), review.getUnreadableGroups());
    }

    @Test
    void anExternalGroupCanHaveTheNameOfAGroupOfAllUsers() {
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
    void readsTheMembersOfAGroupOnce() {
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
    void listsTheUsersThatHaveARole() {
        directory.group(EDITORS, BOB);
        grant("/sites/one", "g:editors", "editor");
        grant("/sites/one", "u:gone", "editor");
        grant("/", "g:users", "reader");
        grant(ALICE, "u:alice", "owner");

        assertEquals(new java.util.TreeSet<>(Arrays.asList(BOB, ROOT)), review().getUsersWithARole());
    }

    @Test
    void knowsThePathsOfTheUsers() {
        directory.users.add(BOB);

        assertTrue(review().isUser(BOB));
        for (String path : Arrays.asList("/users/gone", EDITORS, "/sites/one/home", "bob", "", null)) {
            assertFalse(review().isUser(path), path);
        }
    }

    private void grant(String nodePath, String principal, String role) {
        entries.add(new AccessEntry(nodePath, principal, true, role, Collections.singleton("default")));
    }

    private RoleReview review() {
        return new RoleReview(entries, 0, Instant.EPOCH, directory);
    }

    private List<String> rolesOf(String userPath) {
        return review().getRolesOf(userPath).stream()
                .map(grant -> (grant.getEntry().isGranted() ? "GRANT " : "DENY ") + grant.getEntry().getRole() + " "
                        + grant.getEntry().getNodePath() + grant.getGroupPath().map(path -> " via " + path).orElse(" direct"))
                .collect(Collectors.toList());
    }

    private List<String> holdersOf(String role) {
        return review().getHoldersOf(role).stream()
                .map(holder -> holder.getKind() + " " + (holder.getKind() == Kind.MISSING ? holder.getEntry().getPrincipal() : holder.getPath())
                        + holder.getGroupPath().map(path -> " via " + path).orElse(""))
                .collect(Collectors.toList());
    }

    /** Follows the memberships like JahiaGroupManagerService. */
    private static final class FakeDirectory implements PrincipalDirectory {
        private final List<String> users = new ArrayList<>();
        private final Map<String, List<String>> groups = new HashMap<>();
        private final List<String> unreadable = new ArrayList<>();
        private final List<String> reads = new ArrayList<>();

        private void group(String path, String... members) {
            groups.put(path, Arrays.asList(members));
        }

        @Override
        public Optional<String> findUser(String name, String siteKey) {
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
        public Optional<List<String>> getMembersOf(String groupPath) {
            reads.add(groupPath);
            return unreadable.contains(groupPath) ? Optional.empty() : Optional.ofNullable(groups.get(groupPath));
        }

        @Override
        public String getRootUserPath() {
            return ROOT;
        }
    }
}
