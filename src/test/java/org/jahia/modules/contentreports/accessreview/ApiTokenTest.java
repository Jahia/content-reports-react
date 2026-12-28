package org.jahia.modules.contentreports.accessreview;

import org.jahia.modules.contentreports.accessreview.ApiToken.Issue;
import org.jahia.modules.contentreports.accessreview.ApiToken.State;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiTokenTest {

    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
    private static final Duration YEAR = Duration.ofDays(365);
    private static final Instant TOMORROW = NOW.plus(Duration.ofDays(1));

    @Test
    void aRecentTokenWithAnExpirationHasNoIssue() {
        assertEquals(EnumSet.noneOf(Issue.class), token(NOW.minus(YEAR), TOMORROW, true, false).getIssues(NOW, YEAR));
    }

    @Test
    void reportsEachIssueOfAUsableToken() {
        assertEquals(EnumSet.allOf(Issue.class),
                token(NOW.minus(YEAR).minusSeconds(1), null, true, true).getIssues(NOW, YEAR));
    }

    @Test
    void aTokenThatCannotBeUsedHasNoIssue() {
        final Instant old = NOW.minus(YEAR).minusSeconds(1);

        assertEquals(EnumSet.noneOf(Issue.class), token(old, NOW, true, true).getIssues(NOW, YEAR));
        assertEquals(EnumSet.noneOf(Issue.class), token(old, null, false, true).getIssues(NOW, YEAR));
    }

    @Test
    void givesTheStateLikeTheTokenModule() {
        assertEquals(State.ACTIVE, token(NOW, TOMORROW, true, false).getState(NOW));
        assertEquals(State.ACTIVE, token(NOW, null, true, false).getState(NOW));
        assertEquals(State.EXPIRED, token(NOW, NOW, true, false).getState(NOW));
        assertEquals(State.DISABLED, token(NOW, NOW, false, false).getState(NOW));
    }

    private static ApiToken token(Instant created, Instant expiration, boolean active, boolean ownerLocked) {
        return new ApiToken("/users/aa/alice", "ci", created, expiration, active, Collections.emptyList(), ownerLocked);
    }
}
