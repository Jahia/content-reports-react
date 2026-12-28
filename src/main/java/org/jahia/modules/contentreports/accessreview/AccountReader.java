package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.decorator.JCRUserNode;
import org.jahia.services.usermanager.JahiaUserManagerService;

import javax.jcr.Node;
import javax.jcr.NodeIterator;
import javax.jcr.RepositoryException;
import javax.jcr.query.Query;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Lists the accounts of Jahia, and the external accounts that something in Jahia names.
 *
 * <p>It does not search an external directory: LDAP can hold many thousands of people who never use Jahia, and
 * limits the size of its answers. An external group that has a role is read as a whole.
 */
class AccountReader {

    private static final String LOCKED = "j:accountLocked";
    private static final String CREATED = "jcr:created";

    /** The accounts, and the named users that Jahia does not find: deleted, or in a directory that does not answer. */
    static final class Result {
        private final List<Account> accounts;
        private final List<String> missing;

        private Result(List<Account> accounts, List<String> missing) {
            this.accounts = accounts;
            this.missing = missing;
        }

        List<Account> getAccounts() {
            return accounts;
        }

        List<String> getMissing() {
            return missing;
        }

        Result withMissing(Collection<String> others) {
            return new Result(accounts, Stream.concat(missing.stream(), others.stream()).distinct().collect(Collectors.toList()));
        }
    }

    /**
     * @param session      a system session
     * @param namedUsers   the users that have a role, a token or a login. They can be external or deleted
     * @param lastLogins   the last login of each user path
     * @param activeTokens the number of active tokens, for each user path
     */
    Result read(JCRSessionWrapper session, Collection<String> namedUsers, Map<String, Instant> lastLogins,
                       Map<String, Integer> activeTokens) throws RepositoryException {
        final Map<String, JCRUserNode> found = readLocalUsers(session);
        final List<String> missing = new ArrayList<>();
        for (String path : namedUsers) {
            if (!found.containsKey(path)) {
                final JCRUserNode user = JahiaUserManagerService.getInstance().lookupUserByPath(path, session);
                if (user == null) {
                    missing.add(path);
                } else {
                    found.put(path, user);
                }
            }
        }
        found.remove(JahiaUserManagerService.GUEST_USERPATH);

        final List<Account> accounts = new ArrayList<>(found.size());
        for (Map.Entry<String, JCRUserNode> entry : found.entrySet()) {
            final JCRNodeWrapper user = entry.getValue();
            final Instant created = user.hasProperty(CREATED) ? user.getProperty(CREATED).getDate().toInstant() : null;
            accounts.add(new Account(entry.getKey(), created, isLocked(user), !user.getProvider().isDefault(),
                    loginOf(lastLogins.get(entry.getKey()), created), activeTokens.getOrDefault(entry.getKey(), 0)));
        }
        return new Result(accounts, missing);
    }

    /** An older login is the login of a deleted account that had the same path. */
    private static Instant loginOf(Instant lastLogin, Instant created) {
        return lastLogin == null || created != null && lastLogin.isBefore(created.truncatedTo(ChronoUnit.DAYS)) ? null : lastLogin;
    }

    /**
     * JCRUserNode.isAccountLocked answers false when the property cannot be read: a review must fail instead.
     * Like Jahia, this ignores the lock of the root user.
     */
    static boolean isLocked(Node user) throws RepositoryException {
        return !JCRUserNode.ROOT_USER_UUID.equals(user.getIdentifier()) && user.hasProperty(LOCKED) && user.getProperty(LOCKED).getBoolean();
    }

    /** JahiaUserManagerService.searchUsers gives an empty list when the query fails: this one throws. */
    private static Map<String, JCRUserNode> readLocalUsers(JCRSessionWrapper session) throws RepositoryException {
        final NodeIterator nodes = session.getWorkspace().getQueryManager()
                .createQuery("SELECT * FROM [jnt:user] AS u WHERE u.[j:external] = false", Query.JCR_SQL2).execute().getNodes();
        final Map<String, JCRUserNode> users = new LinkedHashMap<>();
        while (nodes.hasNext()) {
            final JCRUserNode user = (JCRUserNode) nodes.nextNode();
            users.put(user.getPath(), user);
        }
        return users;
    }
}
