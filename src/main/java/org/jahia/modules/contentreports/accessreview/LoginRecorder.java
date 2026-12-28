package org.jahia.modules.contentreports.accessreview;

import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.contentreports.util.LogText;
import org.jahia.services.usermanager.JahiaUser;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventConstants;
import org.osgi.service.event.EventHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.RepositoryException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Records the logins that Jahia announces, at most one write for each user and day.
 *
 * <p>The write runs on its own thread: a login never waits for the repository, and never fails because of
 * this module.
 */
@Component(service = EventHandler.class, immediate = true,
        property = EventConstants.EVENT_TOPIC + "=" + LoginRecorder.TOPIC_LOGIN)
public class LoginRecorder implements EventHandler {

    static final String TOPIC_LOGIN = "org/jahia/usersgroups/login/LOGIN";

    private static final Logger LOGGER = LoggerFactory.getLogger(LoginRecorder.class);
    private static final String EVENT_USER = "user";
    private static final String THREAD_NAME = "content-reports-login-recorder";
    private static final int MAX_WAITING_LOGINS = 10_000;
    private static final long STOP_TIMEOUT_SECONDS = 5L;

    private final Clock clock;
    private final Executor executor;
    private LoginHistory history;
    private AccessReviewSettings settings;
    private RecordedDay recordedDay = new RecordedDay(LocalDate.MIN);

    public LoginRecorder() {
        this(Clock.systemUTC(), createExecutor());
    }

    LoginRecorder(Clock clock, Executor executor) {
        this.clock = clock;
        this.executor = executor;
    }

    @Reference
    public void setHistory(LoginHistory history) {
        this.history = history;
    }

    @Reference
    public void setSettings(AccessReviewSettings settings) {
        this.settings = settings;
    }

    @Activate
    public void start() {
        final Instant now = clock.instant();
        executor.execute(() -> {
            try {
                history.start(now);
            } catch (RepositoryException | RuntimeException e) {
                // The first login that is recorded prepares the storage again
                LOGGER.error("Unable to prepare the login history of the access review", e);
            }
        });
    }

    @Deactivate
    public void stop() {
        if (!(executor instanceof ThreadPoolExecutor)) {
            return;
        }
        final ThreadPoolExecutor pool = (ThreadPoolExecutor) executor;
        noteTheStop();
        pool.shutdown();
        try {
            if (!pool.awaitTermination(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                LOGGER.warn("About {} logins were not recorded before the stop", pool.getQueue().size());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            // Never interrupt the write that runs: an interrupt can close the files of the repository
            pool.getQueue().clear();
        }
    }

    private void noteTheStop() {
        final Instant now = clock.instant();
        try {
            executor.execute(() -> {
                try {
                    history.stop(now);
                } catch (RepositoryException | RuntimeException e) {
                    LOGGER.warn("Unable to note the end of the recording. The access review can ask for more time to find unused accounts", e);
                }
            });
        } catch (RejectedExecutionException e) {
            LOGGER.warn("Unable to note the end of the recording: too many logins wait");
        }
    }

    @Override
    public void handleEvent(Event event) {
        final Object user = event.getProperty(EVENT_USER);
        final String userPath = user instanceof JahiaUser ? ((JahiaUser) user).getLocalPath() : null;
        if (StringUtils.isBlank(userPath)) {
            history.noteLostLogin(clock.instant());
            LOGGER.warn("A login event names no user: the access review does not count this login");
            return;
        }

        final Instant now = clock.instant();
        final Set<String> recordedUsers = recordedUsersOf(now);
        if (!recordedUsers.add(userPath)) {
            return;
        }
        try {
            executor.execute(() -> write(userPath, now, recordedUsers));
        } catch (RejectedExecutionException e) {
            recordedUsers.remove(userPath);
            history.noteLostLogin(now);
            LOGGER.warn("Too many logins wait for the repository: the login of {} is not recorded", LogText.of(userPath));
        }
    }

    private void write(String userPath, Instant when, Set<String> recordedUsers) {
        try {
            history.recordLogin(userPath, when);
        } catch (RepositoryException | RuntimeException e) {
            // The next login of the user tries again
            recordedUsers.remove(userPath);
            history.noteLostLogin(when);
            LOGGER.error("Unable to record the login of {}", LogText.of(userPath), e);
        }
    }

    private synchronized Set<String> recordedUsersOf(Instant now) {
        final LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
        if (!today.equals(recordedDay.day)) {
            recordedDay = new RecordedDay(today);
            deleteOldLogins(now);
        }
        return recordedDay.users;
    }

    /** Once a day, at the first login. */
    private void deleteOldLogins(Instant now) {
        final Instant limit = now.minus(settings.getLoginHistoryDays(), ChronoUnit.DAYS);
        try {
            executor.execute(() -> {
                try {
                    history.deleteBefore(limit);
                } catch (RepositoryException | RuntimeException e) {
                    LOGGER.error("Unable to delete the logins before {}. The first login of tomorrow tries again", limit, e);
                }
            });
        } catch (RejectedExecutionException e) {
            LOGGER.warn("Too many logins wait: the old logins are deleted tomorrow");
        }
    }

    private static Executor createExecutor() {
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(MAX_WAITING_LOGINS), task -> {
            final Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
    }

    /** The users that this server already recorded on a day, so that most logins need no write. */
    private static final class RecordedDay {
        private final LocalDate day;
        private final Set<String> users = ConcurrentHashMap.newKeySet();

        private RecordedDay(LocalDate day) {
            this.day = day;
        }
    }
}
