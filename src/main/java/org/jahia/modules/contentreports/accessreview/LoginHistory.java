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
     * Counts a login that could not be recorded.
     */
    void noteLostLogin();

    /**
     * @return the number of logins that this server could not record since the module started
     */
    int getLostLogins();

    /**
     * Notes that the recording was active until now.
     */
    void stop(Instant now) throws RepositoryException;

    /**
     * @return the date before which logins can be missing, or empty when the recording never started
     */
    Optional<Instant> getRecordingSince() throws RepositoryException;

    /**
     * @return the time of the first login on the last day with a login, or empty when none is recorded
     */
    Optional<Instant> getLastLogin(String userPath) throws RepositoryException;

    /**
     * @return the last login of each path of a user. The user can be deleted since
     */
    Map<String, Instant> getLastLogins() throws RepositoryException;
}
