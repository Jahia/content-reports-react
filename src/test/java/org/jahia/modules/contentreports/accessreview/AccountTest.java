package org.jahia.modules.contentreports.accessreview;

import org.jahia.modules.contentreports.accessreview.Account.Use;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AccountTest {

    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
    private static final Duration LIMIT = Duration.ofDays(90);
    private static final Instant LONG_AGO = NOW.minus(Duration.ofDays(400));
    private static final Instant YESTERDAY = NOW.minus(Duration.ofDays(1));

    @Test
    void comparesTheLastLoginWithTheLimit() {
        assertEquals(Use.USED, account(LONG_AGO, YESTERDAY).getUse(LONG_AGO, NOW, LIMIT));
        assertEquals(Use.USED, account(LONG_AGO, NOW.minus(LIMIT)).getUse(LONG_AGO, NOW, LIMIT));
        assertEquals(Use.UNUSED, account(LONG_AGO, NOW.minus(LIMIT).truncatedTo(ChronoUnit.DAYS).minusSeconds(1)).getUse(LONG_AGO, NOW, LIMIT));
    }

    @Test
    void anAccountWithoutLoginIsUnusedWhenTheRecordingIsLongEnough() {
        assertEquals(Use.UNUSED, account(LONG_AGO, null).getUse(LONG_AGO, NOW, LIMIT));
    }

    /** The first days after the installation, the module knows nothing: it must not name all the accounts. */
    @Test
    void anAccountWithoutLoginIsUnknownWhenTheRecordingIsRecent() {
        assertEquals(Use.UNKNOWN, account(LONG_AGO, null).getUse(YESTERDAY, NOW, LIMIT));
        assertEquals(Use.UNKNOWN, account(LONG_AGO, null).getUse(null, NOW, LIMIT));
    }

    /** The module can be stopped for months: the user can have logged in every day since the last known login. */
    @Test
    void anOldLoginIsNoProofWhenTheRecordingStartedAgainSince() {
        assertEquals(Use.UNKNOWN, account(LONG_AGO, LONG_AGO).getUse(YESTERDAY, NOW, LIMIT));
        assertEquals(Use.USED, account(LONG_AGO, YESTERDAY).getUse(YESTERDAY, NOW, LIMIT));
    }

    @Test
    void aNewAccountWithoutLoginIsUnknown() {
        assertEquals(Use.UNKNOWN, account(YESTERDAY, null).getUse(LONG_AGO, NOW, LIMIT));
    }

    @Test
    void anAccountWithoutCreationDateUsesTheRecordingOnly() {
        assertEquals(Use.UNUSED, account(null, null).getUse(LONG_AGO, NOW, LIMIT));
    }

    private static Account account(Instant created, Instant lastLogin) {
        return new Account("/users/aa/alice", created, false, false, lastLogin, 0);
    }
}
