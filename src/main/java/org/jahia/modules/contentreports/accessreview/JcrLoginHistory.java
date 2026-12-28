package org.jahia.modules.contentreports.accessreview;

import org.apache.commons.codec.digest.DigestUtils;
import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.osgi.service.component.annotations.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.InvalidItemStateException;
import javax.jcr.ItemExistsException;
import javax.jcr.NodeIterator;
import javax.jcr.RepositoryException;
import javax.jcr.query.Query;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stores the logins in the JCR, which all the nodes of a cluster share.
 *
 * <p>The dates are not on the user nodes, because an external provider such as LDAP can be read-only. The
 * name of a record is the hash of the path of the user: it is always a valid name, and the records spread
 * evenly over the buckets.
 */
@Component(service = LoginHistory.class, immediate = true)
public class JcrLoginHistory implements LoginHistory {

    private static final String PARENT_PATH = "/settings";
    private static final String ROOT_NAME = "contentReportsLoginHistory";
    private static final String TYPE_ROOT = "crnt:loginHistory";
    private static final String TYPE_BUCKET = "crnt:loginBucket";
    private static final String TYPE_RECORD = "crnt:loginRecord";
    private static final String RECORDING_SINCE = "recordingSince";
    private static final String ACTIVE_UNTIL = "activeUntil";
    private static final String USER_PATH = "userPath";
    private static final String LAST_LOGIN = "lastLogin";
    private static final String RIGHTS = "j:acl";
    private static final int BUCKET_NAME_LENGTH = 2;
    private static final DateTimeFormatter JCR_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneOffset.UTC);
    private static final int DELETED_AT_ONCE = 500;
    /** After a crash, the last login can be the only sign of activity. A shorter time would forget too much. */
    private static final Duration MAX_GAP = Duration.ofDays(1);
    private static final Logger LOGGER = LoggerFactory.getLogger(JcrLoginHistory.class);

    private final AtomicInteger lostLogins = new AtomicInteger();

    @Override
    public void start(Instant now) throws RepositoryException {
        write(session -> {
            final JCRNodeWrapper root = openRoot(session, now);
            removeAddedRights(root);
            final Instant activeUntil = date(root, ACTIVE_UNTIL).orElse(now);
            if (activeUntil.isBefore(now.minus(MAX_GAP))) {
                LOGGER.warn("Access review: no login was recorded from {} to {}. The recording starts again", activeUntil, now);
                root.setProperty(RECORDING_SINCE, toCalendar(now));
            }
            root.setProperty(ACTIVE_UNTIL, toCalendar(now));
            session.save();
            return null;
        });
    }

    @Override
    public void stop(Instant now) throws RepositoryException {
        write(session -> {
            openRoot(session, now).setProperty(ACTIVE_UNTIL, toCalendar(now));
            session.save();
            return null;
        });
    }

    @Override
    public void recordLogin(String userPath, Instant when) throws RepositoryException {
        write(session -> {
            final String name = recordName(userPath);
            final JCRNodeWrapper root = openRoot(session, when);
            final JCRNodeWrapper bucket = child(root, bucketName(name), TYPE_BUCKET);
            final JCRNodeWrapper login = child(bucket, name, TYPE_RECORD);
            // Another node of the cluster can have written the login of today
            if (!login.hasProperty(LAST_LOGIN) || dayOf(when).isAfter(dayOf(readDate(login, LAST_LOGIN)))) {
                login.setProperty(USER_PATH, userPath);
                // The day is enough for a review, and says less about the user
                login.setProperty(LAST_LOGIN, toCalendar(when.truncatedTo(ChronoUnit.DAYS)));
                // One write each day, whatever the number of logins
                if (!root.hasProperty(ACTIVE_UNTIL) || dayOf(when).isAfter(dayOf(readDate(root, ACTIVE_UNTIL)))) {
                    root.setProperty(ACTIVE_UNTIL, toCalendar(when));
                }
                session.save();
            }
            return null;
        });
    }

    @Override
    public void deleteBefore(Instant limit) throws RepositoryException {
        while (deleteSomeBefore(limit)) {
            LOGGER.debug("Access review: more logins to delete");
        }
    }

    private static boolean deleteSomeBefore(Instant limit) throws RepositoryException {
        final AtomicInteger deleted = new AtomicInteger();
        write(session -> {
            deleted.set(0);
            final Query query = session.getWorkspace().getQueryManager().createQuery(
                    "SELECT * FROM [" + TYPE_RECORD + "] AS login WHERE login.[" + LAST_LOGIN + "] < CAST('" + JCR_DATE.format(limit) + "' AS DATE)", Query.JCR_SQL2);
            query.setLimit(DELETED_AT_ONCE);
            final NodeIterator records = query.execute().getNodes();
            while (records.hasNext()) {
                ((JCRNodeWrapper) records.nextNode()).remove();
                deleted.incrementAndGet();
            }
            if (deleted.get() > 0) {
                final JCRNodeWrapper root = openRoot(session, limit);
                if (readDate(root, RECORDING_SINCE).isBefore(limit)) {
                    root.setProperty(RECORDING_SINCE, toCalendar(limit));
                }
                session.save();
            }
            return null;
        });
        return deleted.get() == DELETED_AT_ONCE;
    }

    @Override
    public void noteLostLogin() {
        lostLogins.incrementAndGet();
    }

    @Override
    public int getLostLogins() {
        return lostLogins.get();
    }

    @Override
    public Optional<Instant> getRecordingSince() throws RepositoryException {
        return JCRTemplate.getInstance().doExecuteWithSystemSession(session -> {
            final JCRNodeWrapper parent = session.getNode(PARENT_PATH);
            return parent.hasNode(ROOT_NAME) ? date(parent.getNode(ROOT_NAME), RECORDING_SINCE) : Optional.<Instant>empty();
        });
    }

    @Override
    public Map<String, Instant> getLastLogins() throws RepositoryException {
        return JCRTemplate.getInstance().doExecuteWithSystemSession(session -> {
            final NodeIterator records = session.getWorkspace().getQueryManager()
                    .createQuery("SELECT * FROM [" + TYPE_RECORD + "]", Query.JCR_SQL2).execute().getNodes();
            final Map<String, Instant> logins = new HashMap<>();
            while (records.hasNext()) {
                final JCRNodeWrapper login = (JCRNodeWrapper) records.nextNode();
                logins.put(login.getProperty(USER_PATH).getString(), readDate(login, LAST_LOGIN));
            }
            return logins;
        });
    }

    /** Two nodes of a cluster can create the same node at the same time: the second one then finds it. */
    private static void write(JCRCallback<Void> change) throws RepositoryException {
        try {
            JCRTemplate.getInstance().doExecuteWithSystemSession(change);
        } catch (ItemExistsException | InvalidItemStateException e) {
            JCRTemplate.getInstance().doExecuteWithSystemSession(change);
        }
    }

    private static JCRNodeWrapper openRoot(JCRSessionWrapper session, Instant now) throws RepositoryException {
        final JCRNodeWrapper root = child(session.getNode(PARENT_PATH), ROOT_NAME, TYPE_ROOT);
        // The root of the repository lets every user read, so the folder must not inherit
        // Jahia logs an error of this change and returns false: save nothing that others could read
        if (!root.getAclInheritanceBreak() && !root.setAclInheritanceBreak(true)) {
            throw new RepositoryException("Unable to close the login history to other users");
        }
        if (!root.hasProperty(RECORDING_SINCE)) {
            root.setProperty(RECORDING_SINCE, toCalendar(now));
        }
        return root;
    }

    /** Only server administrators read the history: an entry on this folder would give it to others. */
    private static void removeAddedRights(JCRNodeWrapper root) throws RepositoryException {
        if (!root.hasNode(RIGHTS) || !root.getNode(RIGHTS).hasNodes()) {
            return;
        }
        LOGGER.warn("Access review: the rights that were added to the login history are removed");
        final NodeIterator entries = root.getNode(RIGHTS).getNodes();
        while (entries.hasNext()) {
            final JCRNodeWrapper entry = (JCRNodeWrapper) entries.nextNode();
            // Jahia does not remove these with the roles
            if (entry.isNodeType("jnt:externalAce")) {
                entry.remove();
            }
        }
        if (!root.revokeAllRoles()) {
            throw new RepositoryException("Unable to remove the rights that were added to the login history");
        }
    }

    private static JCRNodeWrapper child(JCRNodeWrapper parent, String name, String type) throws RepositoryException {
        return parent.hasNode(name) ? parent.getNode(name) : parent.addNode(name, type);
    }

    private static Optional<Instant> date(JCRNodeWrapper node, String property) throws RepositoryException {
        return node.hasProperty(property) ? Optional.of(readDate(node, property)) : Optional.empty();
    }

    private static Instant readDate(JCRNodeWrapper node, String property) throws RepositoryException {
        return node.getProperty(property).getDate().toInstant();
    }

    private static Calendar toCalendar(Instant when) {
        final Calendar date = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
        date.setTimeInMillis(when.toEpochMilli());
        return date;
    }

    private static LocalDate dayOf(Instant when) {
        return when.atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static String recordName(String userPath) {
        return DigestUtils.sha256Hex(userPath);
    }

    private static String bucketName(String recordName) {
        return recordName.substring(0, BUCKET_NAME_LENGTH);
    }
}
