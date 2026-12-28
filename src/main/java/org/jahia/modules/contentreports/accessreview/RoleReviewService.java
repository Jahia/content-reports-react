package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRTemplate;
import org.osgi.service.component.annotations.Component;

import javax.jcr.RepositoryException;
import java.time.Clock;
import java.time.Duration;

/**
 * Gives a review of the roles of the server. The caller checks the permission of the user.
 */
@Component(service = RoleReviewService.class, immediate = true)
public class RoleReviewService {

    static final Duration MAX_AGE = Duration.ofMinutes(1);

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
     * @param question reads the answer from the review. The review works during this call only
     */
    public <T> T review(Question<T> question) throws RepositoryException {
        final RoleSnapshot snapshot = snapshots.get(RoleReviewService::read);
        return JCRTemplate.getInstance().doExecuteWithSystemSession(session ->
                question.ask(new RoleReview(snapshot, new JahiaPrincipalDirectory(session))));
    }

    private static RoleSnapshot read() throws RepositoryException {
        final AccessEntryReader.Result result = new AccessEntryReader().read();
        return new RoleSnapshot(result.getEntries(), result.getUnreadable(), result.getReadAt());
    }
}
