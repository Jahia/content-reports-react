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

    private final Duration maxAge;
    private final Clock clock;
    private SoftReference<T> value = new SoftReference<>(null);
    private Instant readAt = Instant.MIN;

    RecentValue(Duration maxAge, Clock clock) {
        this.maxAge = maxAge;
        this.clock = clock;
    }

    synchronized T get(Reader<T> reader) throws RepositoryException {
        final T recent = value.get();
        if (recent != null && clock.instant().isBefore(readAt.plus(maxAge))) {
            return recent;
        }
        final T read = reader.read();
        value = new SoftReference<>(read);
        // After the read: a read that takes longer than the maximum age still serves the threads that wait
        readAt = clock.instant();
        return read;
    }

    synchronized void clear() {
        value = new SoftReference<>(null);
    }
}
