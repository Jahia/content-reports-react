package org.jahia.modules.contentreports.accessreview;

import javax.jcr.RepositoryException;
import java.lang.ref.SoftReference;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Keeps a value that is slow to read, for the pages of one table. One thread reads, the others wait for it.
 */
class RecentValue<T> {

    @FunctionalInterface
    interface Reader<T> {
        T read() throws RepositoryException;
    }

    static final Duration MIN_AGE = Duration.ofSeconds(5);

    private final Duration maxAge;
    private final Clock clock;
    private SoftReference<T> value = new SoftReference<>(null);
    private Instant startedAt = Instant.EPOCH;
    private Instant readAt = Instant.EPOCH;

    RecentValue(Duration maxAge, Clock clock) {
        this.maxAge = maxAge;
        this.clock = clock;
    }

    synchronized T get(Reader<T> reader) throws RepositoryException {
        final T recent = value.get();
        if (recent != null && clock.instant().isBefore(readAt.plus(maxAge))) {
            return recent;
        }
        startedAt = clock.instant();
        final T read = reader.read();
        value = new SoftReference<>(read);
        // After the read: a read that takes longer than the maximum age still serves the threads that wait
        readAt = clock.instant();
        return read;
    }

    /**
     * The next get reads again, unless the last read started a moment ago: a request can ask for this many times.
     * The start counts, because the read does not see a change that comes after it.
     */
    synchronized void clear() {
        if (!clock.instant().isBefore(startedAt.plus(MIN_AGE))) {
            value = new SoftReference<>(null);
        }
    }
}
