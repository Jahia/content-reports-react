package org.jahia.modules.contentreports.accessreview;

import org.junit.jupiter.api.Test;

import javax.jcr.RepositoryException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A value is read again when it is too old, or when somebody asks for it.
 */
class RecentValueTest {

    private final AtomicInteger reads = new AtomicInteger();
    private Instant now = Instant.parse("2027-01-01T00:00:00Z");
    private final RecentValue<Integer> value = new RecentValue<>(Duration.ofSeconds(60), new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    @Test
    void readsOnceDuringTheMaximumAge() throws RepositoryException {
        assertEquals(1, value.get(reads::incrementAndGet));
        now = now.plusSeconds(59);
        assertEquals(1, value.get(reads::incrementAndGet));
        now = now.plusSeconds(1);
        assertEquals(2, value.get(reads::incrementAndGet));
    }

    /** A big server can need more than the maximum age for one read. */
    @Test
    void keepsAValueThatTookLongToRead() throws RepositoryException {
        value.get(() -> {
            now = now.plusSeconds(300);
            return reads.incrementAndGet();
        });
        now = now.plusSeconds(59);

        assertEquals(1, value.get(reads::incrementAndGet));
    }

    @Test
    void readsAgainAfterAClear() throws RepositoryException {
        value.get(reads::incrementAndGet);
        value.clear();
        assertEquals(1, value.get(reads::incrementAndGet), "it was read a moment ago");
        now = now.plus(RecentValue.MIN_AGE);
        value.clear();

        assertEquals(2, value.get(reads::incrementAndGet));
    }

    /** A change during a long read is not in its result. */
    @Test
    void readsAgainAfterAClearThatFollowsALongRead() throws RepositoryException {
        value.get(() -> {
            now = now.plusSeconds(30);
            return reads.incrementAndGet();
        });
        value.clear();

        assertEquals(2, value.get(reads::incrementAndGet));
    }

    @Test
    void doesNotKeepAnError() throws RepositoryException {
        assertThrows(RepositoryException.class, () -> value.get(() -> {
            throw new RepositoryException("test");
        }));

        assertEquals(1, value.get(reads::incrementAndGet));
    }
}
