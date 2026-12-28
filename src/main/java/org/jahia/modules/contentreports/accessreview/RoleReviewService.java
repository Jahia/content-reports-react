package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRTemplate;
import org.osgi.service.component.annotations.Component;

import javax.jcr.RepositoryException;
import java.time.Clock;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Gives a review of the roles of the server. The caller checks the permission of the user.
 */
@Component(service = RoleReviewService.class, immediate = true)
public class RoleReviewService {

    static final Duration MAX_AGE = Duration.ofMinutes(1);

    private static final Pattern SITE_KEY = Pattern.compile("\\w[\\w.-]*");

    private final RecentValue<RoleSnapshot> snapshots = new RecentValue<>(MAX_AGE, Clock.systemUTC());

    /** Reads an answer from a review. */
    @FunctionalInterface
    public interface Question<T> {
        T ask(RoleReview review) throws RepositoryException;
    }

    /**
     * The next review reads the entries again. Without this, a review can use entries that are one minute old.
     */
    public void refresh() {
        snapshots.clear();
    }

    /**
     * @param siteKey any text, also from a request
     */
    public boolean isSite(String siteKey) throws RepositoryException {
        return SITE_KEY.matcher(siteKey).matches()
                && JCRTemplate.getInstance().doExecuteWithSystemSession(session -> session.nodeExists(AccessEntry.SITES_ROOT + siteKey));
    }

    /**
     * Reviews the whole server.
     *
     * @param question reads the answer from the review. The review works during this call only
     */
    public <T> T review(Question<T> question) throws RepositoryException {
        return review(snapshots.get(RoleReviewService::read), question);
    }

    /**
     * Reviews the entries on the nodes of one site.
     *
     * @param question reads the answer from the review. The review works during this call only
     */
    public <T> T reviewSite(String siteKey, Question<T> question) throws RepositoryException {
        return review(snapshots.get(RoleReviewService::read).ofSite(siteKey), question);
    }

    /** Asks about entries that are already read. */
    <T> T review(RoleSnapshot snapshot, Question<T> question) throws RepositoryException {
        return JCRTemplate.getInstance().doExecuteWithSystemSession(session ->
                question.ask(new RoleReview(snapshot, new JahiaPrincipalDirectory(session))));
    }

    private static RoleSnapshot read() throws RepositoryException {
        final AccessEntryReader.Result result = new AccessEntryReader().read();
        return new RoleSnapshot(result.getEntries(), result.getUnreadable(), result.getReadAt());
    }
}
