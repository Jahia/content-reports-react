package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.Node;
import javax.jcr.NodeIterator;
import javax.jcr.RepositoryException;
import javax.jcr.Value;
import javax.jcr.query.Query;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the access control entries of the two workspaces: a role that was removed and not published still
 * works on the live site.
 *
 * <p>The external entries are left out. Jahia creates them from the entry that gives the role, which is read.
 */
class AccessEntryReader {

    private static final Logger LOGGER = LoggerFactory.getLogger(AccessEntryReader.class);
    private static final List<String> WORKSPACES = Collections.unmodifiableList(Arrays.asList("default", "live"));
    private static final String TYPE_EXTERNAL = "jnt:externalAce";
    private static final String GRANT = "GRANT";

    /** The entries, and the number of entries that could not be read: a review must not hide them. */
    static final class Result {
        private final List<AccessEntry> entries;
        private final int unreadable;
        private final Instant readAt;

        private Result(List<AccessEntry> entries, int unreadable, Instant readAt) {
            this.entries = Collections.unmodifiableList(entries);
            this.unreadable = unreadable;
            this.readAt = readAt;
        }

        Instant getReadAt() {
            return readAt;
        }

        List<AccessEntry> getEntries() {
            return entries;
        }

        int getUnreadable() {
            return unreadable;
        }
    }

    Result read() throws RepositoryException {
        final Instant readAt = Instant.now();
        final Map<List<Object>, Set<String>> workspacesByEntry = new LinkedHashMap<>();
        int unreadable = 0;
        for (String workspace : WORKSPACES) {
            unreadable += JCRTemplate.getInstance().doExecuteWithSystemSession(null, workspace, session ->
                    readWorkspace(session.getWorkspace().getQueryManager()
                            .createQuery("SELECT * FROM [jnt:ace]", Query.JCR_SQL2).execute().getNodes(), workspace, workspacesByEntry));
        }

        final List<AccessEntry> entries = new ArrayList<>(workspacesByEntry.size());
        workspacesByEntry.forEach((key, workspaces) -> entries.add(new AccessEntry(
                (String) key.get(0), (String) key.get(1), (Boolean) key.get(2), (String) key.get(3), workspaces)));
        return new Result(entries, unreadable, readAt);
    }

    private static int readWorkspace(NodeIterator nodes, String workspace, Map<List<Object>, Set<String>> workspacesByEntry) {
        int unreadable = 0;
        while (nodes.hasNext()) {
            final Node ace = nodes.nextNode();
            try {
                if (!ace.isNodeType(TYPE_EXTERNAL)) {
                    readEntry(ace).forEach(key -> workspacesByEntry.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(workspace));
                }
            } catch (RepositoryException e) {
                unreadable++;
                LOGGER.warn("Access review: an entry of the workspace {} cannot be read", workspace, e);
            }
        }
        return unreadable;
    }

    private static List<List<Object>> readEntry(Node ace) throws RepositoryException {
        // The entry is in the j:acl node of the node that it protects
        final String nodePath = ace.getParent().getParent().getPath();
        final String principal = ace.getProperty("j:principal").getString();
        final boolean granted = GRANT.equals(ace.getProperty("j:aceType").getString());
        final List<List<Object>> keys = new ArrayList<>();
        for (Value role : ace.getProperty("j:roles").getValues()) {
            keys.add(Arrays.asList(nodePath, principal, granted, role.getString()));
        }
        return keys;
    }
}
