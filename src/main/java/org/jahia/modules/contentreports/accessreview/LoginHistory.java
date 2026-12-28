package org.jahia.modules.contentreports.accessreview;

import javax.jcr.RepositoryException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * The last login of each user. Jahia itself does not keep this date.
 *
 * <p>The date comes from the login event of Jahia. The login form sends it, and so does the module
 * jahia-authentication (SAML, OAuth). Recent versions of Jahia also send it for the "remember me" cookie.
 * HTTP Basic, personal API tokens and the CAS and SPNEGO valves do not send it by default, so a user
 * without a date is not always unused.
 */
public interface LoginHistory {

    /**
     * Prepares the storage, and notes the start of the recording: the first time, and again when nothing shows
     * that the recording was active during the last day. The logins of such a time are unknown.
     */
    void start(Instant now) throws RepositoryException;

    /**
     * Keeps the date when it is on a later day (UTC) than the date that is stored.
     */
    void recordLogin(String userPath, Instant when) throws RepositoryException;

    /**
     * Deletes the dates before the limit, also those of deleted users, and notes that nothing older is known.
     */
    void deleteBefore(Instant limit) throws RepositoryException;

    /**
     * Notes that a login could not be recorded. The next login that is recorded stores this date for all the servers.
     */
    void noteLostLogin(Instant when);

    /**
     * @return the last time when a login could not be recorded. The user of this login can look unused
     */
    Optional<Instant> getLastLostLogin() throws RepositoryException;

    /**
     * Notes that the recording was active until now.
     */
    void stop(Instant now) throws RepositoryException;

    /**
     * @return the date before which logins can be missing, or empty when the recording never started
     */
    Optional<Instant> getRecordingSince() throws RepositoryException;

    /**
     * @return the start of the last day (UTC) with a login, for each path of a user. The user can be deleted since
     */
    Map<String, Instant> getLastLogins() throws RepositoryException;
}
