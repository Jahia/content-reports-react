package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.usermanager.JahiaUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.service.event.Event;

import javax.jcr.RepositoryException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoginRecorderTest {

    private static final String ALICE = "/users/aa/bb/cc/alice";

    private final FakeHistory history = new FakeHistory();
    private final MovingClock clock = new MovingClock("2026-12-28T10:00:00Z");
    private LoginRecorder recorder;

    @BeforeEach
    void createRecorder() {
        recorder = recorderWith(Runnable::run);
    }

    @Test
    void recordsTheUserAndTheTimeOfALogin() {
        recorder.handleEvent(loginOf(ALICE));

        assertEquals(Collections.singletonList(ALICE + " 2026-12-28T10:00:00Z"), history.records);
    }

    @Test
    void writesOnceForEachUserAndDay() {
        recorder.handleEvent(loginOf(ALICE));
        clock.now = Instant.parse("2026-12-28T23:59:59Z");
        recorder.handleEvent(loginOf(ALICE));
        recorder.handleEvent(loginOf("/sites/a/users/aa/bb/cc/alice"));
        clock.now = Instant.parse("2026-12-29T00:00:01Z");
        recorder.handleEvent(loginOf(ALICE));

        assertEquals(3, history.records.size());
    }

    @Test
    void triesAgainAtTheNextLoginWhenTheWriteFailed() {
        history.failure = new RepositoryException("down");
        assertDoesNotThrow(() -> recorder.handleEvent(loginOf(ALICE)));
        assertEquals(1, history.lost);
        history.failure = null;
        recorder.handleEvent(loginOf(ALICE));

        assertEquals(1, history.records.size());
    }

    @Test
    void neverBreaksALoginWhenTheQueueIsFull() {
        final boolean[] full = {true};
        recorder = recorderWith(task -> {
            if (full[0]) {
                throw new RejectedExecutionException("full");
            }
            task.run();
        });
        assertDoesNotThrow(() -> recorder.handleEvent(loginOf(ALICE)));
        assertEquals(1, history.lost);
        full[0] = false;
        recorder.handleEvent(loginOf(ALICE));

        assertEquals(1, history.records.size());
    }

    @Test
    void deletesTheOldLoginsOnceADay() {
        recorder.handleEvent(loginOf(ALICE));
        recorder.handleEvent(loginOf("/users/bob"));
        clock.now = Instant.parse("2026-12-29T00:00:01Z");
        recorder.handleEvent(loginOf(ALICE));

        assertEquals(Arrays.asList("2024-12-28T10:00:00Z", "2024-12-29T00:00:01Z"), history.deletions);
    }

    /** 730 days are one day short of two years with a 29 February. */
    @Test
    void keepsALoginForTwoCalendarYears() {
        clock.now = Instant.parse("2029-03-01T10:00:00Z");
        recorder.handleEvent(loginOf(ALICE));

        assertEquals(Collections.singletonList("2027-03-01T10:00:00Z"), history.deletions);
    }

    @Test
    void ignoresAnEventThatNamesNoUser() {
        recorder.handleEvent(new Event(LoginRecorder.TOPIC_LOGIN, Collections.emptyMap()));
        recorder.handleEvent(loginOf(null));

        assertTrue(history.records.isEmpty());
    }

    @Test
    void writesOnAnotherThreadThanTheLogin() throws InterruptedException {
        final BlockingQueue<String> threads = new LinkedBlockingQueue<>();
        final LoginRecorder real = new LoginRecorder();
        real.setHistory(new FakeHistory() {
            @Override
            public void recordLogin(String userPath, Instant when) {
                threads.add(Thread.currentThread().getName());
            }
        });
        real.setSettings(new AccessReviewSettings());

        real.handleEvent(loginOf(ALICE));

        final String thread = threads.poll(5, TimeUnit.SECONDS);
        real.stop();
        assertNotNull(thread);
        assertNotEquals(Thread.currentThread().getName(), thread);
    }

    @Test
    void writesTheWaitingLoginsBeforeItStops() {
        final CountDownLatch allWait = new CountDownLatch(1);
        final FakeHistory slow = new FakeHistory() {
            @Override
            public void recordLogin(String userPath, Instant when) throws RepositoryException {
                try {
                    assertTrue(allWait.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    throw new RepositoryException(e);
                }
                super.recordLogin(userPath, when);
            }
        };
        final LoginRecorder real = new LoginRecorder();
        real.setHistory(slow);
        real.setSettings(new AccessReviewSettings());
        for (int i = 0; i < 20; i++) {
            real.handleEvent(loginOf("/users/u" + i));
        }
        allWait.countDown();

        real.stop();

        assertEquals(21, slow.records.size());
        assertTrue(slow.records.get(20).startsWith("stop "));
    }

    @Test
    void preparesTheHistoryWhenItStarts() {
        recorder.start();

        assertEquals(Collections.singletonList("start 2026-12-28T10:00:00Z"), history.records);
    }

    private LoginRecorder recorderWith(Executor executor) {
        final LoginRecorder created = new LoginRecorder(clock, executor);
        created.setHistory(history);
        created.setSettings(new AccessReviewSettings());
        return created;
    }

    private static Event loginOf(String userPath) {
        final JahiaUser user = mock(JahiaUser.class);
        when(user.getLocalPath()).thenReturn(userPath);
        return new Event(LoginRecorder.TOPIC_LOGIN, Collections.singletonMap("user", user));
    }

    private static class FakeHistory implements LoginHistory {
        private final List<String> records = Collections.synchronizedList(new ArrayList<>());
        private RepositoryException failure;
        private final List<String> deletions = new ArrayList<>();
        private int lost;

        @Override
        public void deleteBefore(Instant limit) {
            deletions.add(limit.toString());
        }

        @Override
        public void noteLostLogin(Instant when) {
            lost++;
        }

        @Override
        public Optional<Instant> getLastLostLogin() {
            return Optional.empty();
        }

        @Override
        public void start(Instant now) {
            records.add("start " + now);
        }

        @Override
        public void stop(Instant now) {
            records.add("stop " + now);
        }

        @Override
        public void recordLogin(String userPath, Instant when) throws RepositoryException {
            if (failure != null) {
                throw failure;
            }
            records.add(userPath + " " + when);
        }

        @Override
        public Optional<Instant> getRecordingSince() {
            return Optional.empty();
        }

        @Override
        public Map<String, Instant> getLastLogins() {
            return Collections.emptyMap();
        }
    }

    private static final class MovingClock extends Clock {
        private Instant now;

        private MovingClock(String now) {
            this.now = Instant.parse(now);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
