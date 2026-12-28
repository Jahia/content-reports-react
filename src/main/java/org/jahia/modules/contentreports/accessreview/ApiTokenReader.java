package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRSessionWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.Node;
import javax.jcr.NodeIterator;
import javax.jcr.RepositoryException;
import javax.jcr.Value;
import javax.jcr.query.Query;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Reads the tokens of the module personal-api-tokens from the JCR.
 *
 * <p>The service of that module also loads the digest of each token. This class reads the nodes, so that the
 * digest never leaves the repository, and so that this module starts without the other one.
 */
class ApiTokenReader {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiTokenReader.class);
    private static final String TYPE_TOKEN = "patnt:token";
    private static final String TYPE_USER = "jnt:user";
    private static final String EXPIRATION = "expirationDate";
    private static final String SCOPES = "scopes";

    /** The tokens, and the number of tokens that could not be read: a review must not hide them. */
    static final class Result {
        private final List<ApiToken> tokens;
        private final int unreadable;

        private Result(List<ApiToken> tokens, int unreadable) {
            this.tokens = Collections.unmodifiableList(tokens);
            this.unreadable = unreadable;
        }

        List<ApiToken> getTokens() {
            return tokens;
        }

        int getUnreadable() {
            return unreadable;
        }
    }

    /**
     * @param session a system session on the default workspace, the only one that has tokens
     * @return the tokens, or empty when the token module was never installed
     */
    Optional<Result> read(JCRSessionWrapper session) throws RepositoryException {
        if (!session.getWorkspace().getNodeTypeManager().hasNodeType(TYPE_TOKEN)) {
            return Optional.empty();
        }
        final NodeIterator nodes = session.getWorkspace().getQueryManager()
                .createQuery("SELECT * FROM [" + TYPE_TOKEN + "]", Query.JCR_SQL2).execute().getNodes();
        final List<ApiToken> tokens = new ArrayList<>();
        int unreadable = 0;
        while (nodes.hasNext()) {
            try {
                final Node token = nodes.nextNode();
                // The token is in the tokens node of its user. Jahia does not accept a token in another place
                final Node owner = token.getParent().getParent();
                if (owner.isNodeType(TYPE_USER)) {
                    tokens.add(readToken(token, owner));
                }
            } catch (RepositoryException e) {
                unreadable++;
                LOGGER.warn("Access review: an API token cannot be read", e);
            }
        }
        return Optional.of(new Result(tokens, unreadable));
    }

    private static ApiToken readToken(Node token, Node owner) throws RepositoryException {
        final List<String> scopes = new ArrayList<>();
        if (token.hasProperty(SCOPES)) {
            for (Value scope : token.getProperty(SCOPES).getValues()) {
                scopes.add(scope.getString());
            }
        }
        final Instant expiration = token.hasProperty(EXPIRATION) ? token.getProperty(EXPIRATION).getDate().toInstant() : null;
        return new ApiToken(owner.getPath(), token.getName(), token.getProperty("jcr:created").getDate().toInstant(),
                expiration, token.getProperty("active").getBoolean(), scopes, AccountReader.isLocked(owner));
    }
}
