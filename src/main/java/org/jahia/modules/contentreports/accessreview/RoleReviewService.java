package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRTemplate;
import org.osgi.service.component.annotations.Component;

import javax.jcr.RepositoryException;

/**
 * Gives a review of the roles of the server. The caller checks the permission of the user.
 */
@Component(service = RoleReviewService.class, immediate = true)
public class RoleReviewService {

    /** Reads an answer from a review. */
    @FunctionalInterface
    public interface Question<T> {
        T ask(RoleReview review) throws RepositoryException;
    }

    /**
     * @param question reads the answer from the review. The review works during this call only
     */
    public <T> T review(Question<T> question) throws RepositoryException {
        final AccessEntryReader.Result result = new AccessEntryReader().read();
        return JCRTemplate.getInstance().doExecuteWithSystemSession(session -> question.ask(
                new RoleReview(result.getEntries(), result.getUnreadable(), new JahiaPrincipalDirectory(session))));
    }
}
