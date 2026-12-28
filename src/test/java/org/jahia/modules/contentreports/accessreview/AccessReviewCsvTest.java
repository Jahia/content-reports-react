package org.jahia.modules.contentreports.accessreview;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The exports have the columns of the views.
 */
class AccessReviewCsvTest {

    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private final AccessEntry entry = new AccessEntry("/sites/a", "g:editors", true, "editor", new LinkedHashSet<>(Arrays.asList("default", "live")));

    @Test
    void writesTheRolesOfAUser() {
        final AccessEntry refused = new AccessEntry("/sites/a/home", "u:alice", false, "reviewer", Collections.singleton("default"));

        assertEquals("role,access,node,group,workspaces\n"
                        + "editor,GRANT,/sites/a,/sites/a/groups/editors,default live\n"
                        + "reviewer,DENY,/sites/a/home,,default\n",
                AccessReviewCsv.ofGrants(Arrays.asList(new RoleGrant(entry, "/sites/a/groups/editors"), new RoleGrant(refused, null))));
    }

    @Test
    void writesTheHoldersOfARole() {
        assertEquals("holder,path,access,node,named by the entry,group,workspaces\n"
                        + "USER,/users/=alice,GRANT,/sites/a,g:editors,/sites/a/groups/editors,default live\n"
                        + "MISSING,,GRANT,/sites/a,g:editors,,default live\n",
                AccessReviewCsv.ofHolders(Arrays.asList(
                        new RoleHolder(RoleHolder.Kind.USER, "/users/=alice", entry, "/sites/a/groups/editors"),
                        new RoleHolder(RoleHolder.Kind.MISSING, null, entry, null))));
    }

    @Test
    void writesTheAccounts() {
        final Account used = new Account("/users/alice", NOW.minusSeconds(60), false, false, NOW, 2);
        final Account external = new Account("/users/bob", null, true, true, null, 0);

        assertEquals("user,use,last login,created,locked,external,active API tokens\n"
                        + "/users/alice,USED,2027-01-01T00:00:00Z,2026-12-31T23:59:00Z,false,false,2\n"
                        + "/users/bob,UNKNOWN,,,true,true,0\n"
                        + "/users/cc/gone,NOT_FOUND,,,,,\n",
                AccessReviewCsv.ofAccounts(Arrays.asList(used, external), Collections.singletonList("/users/cc/gone"), null, NOW, Duration.ofDays(90)));
    }

    @Test
    void writesTheTokens() {
        final ApiToken old = new ApiToken("/users/alice", "ci", NOW.minus(Duration.ofDays(400)), null, true, Arrays.asList("graphql", "rest"), false);

        assertEquals("owner,name,state,to review,created,expires,scopes,owner locked\n"
                        + "/users/alice,ci,ACTIVE,NO_EXPIRATION OLD,2025-11-27T00:00:00Z,,graphql rest,false\n",
                AccessReviewCsv.ofTokens(Collections.singletonList(old), NOW, Duration.ofDays(365)));
    }
}
