package org.jahia.modules.contentreports.accessreview;

import org.jahia.modules.contentreports.util.LogText;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.content.JCRValueWrapper;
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
 * <p>Jahia creates external entries from the entry that gives the role. These are left out, because their source
 * is read. An external entry without such a source gives a right too, so it is in the review: somebody can have
 * written it by hand.
 */
class AccessEntryReader {

    private static final Logger LOGGER = LoggerFactory.getLogger(AccessEntryReader.class);
    private static final List<String> WORKSPACES = Collections.unmodifiableList(Arrays.asList("default", "live"));
    private static final String TYPE_EXTERNAL = "jnt:externalAce";
    private static final String DENY = "DENY";
    private static final String ROLES = "j:roles";
    private static final String SOURCES = "j:sourceAce";
    private static final int PREFIX_LENGTH = 2;

    /** The entries, and the paths of the entries that could not be read: a review must not hide them. */
    static final class Result {
        private final List<AccessEntry> entries;
        private final List<String> unreadable;
        private final Instant readAt;

        private Result(List<AccessEntry> entries, List<String> unreadable, Instant readAt) {
            this.entries = Collections.unmodifiableList(entries);
            this.unreadable = Collections.unmodifiableList(unreadable);
            this.readAt = readAt;
        }

        Instant getReadAt() {
            return readAt;
        }

        List<AccessEntry> getEntries() {
            return entries;
        }

        /** The path is empty when it could not be read either. */
        List<String> getUnreadable() {
            return unreadable;
        }
    }

    Result read() throws RepositoryException {
        final Instant readAt = Instant.now();
        final Map<List<Object>, Set<String>> workspacesByEntry = new LinkedHashMap<>();
        final List<String> unreadable = new ArrayList<>();
        for (String workspace : WORKSPACES) {
            unreadable.addAll(JCRTemplate.getInstance().doExecuteWithSystemSessionAsUser(null, workspace, null, session ->
                    readWorkspace(session.getWorkspace().getQueryManager()
                            .createQuery("SELECT * FROM [jnt:ace]", Query.JCR_SQL2).execute().getNodes(), workspace, workspacesByEntry)));
        }

        final List<AccessEntry> entries = new ArrayList<>(workspacesByEntry.size());
        workspacesByEntry.forEach((key, workspaces) -> entries.add(new AccessEntry(
                (String) key.get(0), (String) key.get(1), (Boolean) key.get(2), (String) key.get(3), workspaces)));
        return new Result(entries, unreadable, readAt);
    }

    private static List<String> readWorkspace(NodeIterator nodes, String workspace, Map<List<Object>, Set<String>> workspacesByEntry) {
        final List<String> unreadable = new ArrayList<>();
        while (nodes.hasNext()) {
            final Node ace = nodes.nextNode();
            try {
                readEntry(ace).forEach(key -> workspacesByEntry.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(workspace));
            } catch (RepositoryException | RuntimeException e) {
                // One broken entry must not stop the review
                final String path = pathOf(ace);
                unreadable.add(path);
                LOGGER.warn("Access review: the entry '{}' of the workspace {} cannot be read", LogText.of(path), workspace, e);
            }
        }
        return unreadable;
    }

    private static List<List<Object>> readEntry(Node ace) throws RepositoryException {
        // The entry is in the j:acl node of the node that it protects
        final String nodePath = ace.getParent().getParent().getPath();
        final String principal = readPrincipal(ace);
        final boolean isExternal = ace.isNodeType(TYPE_EXTERNAL);
        final boolean granted = !DENY.equals(ace.getProperty("j:aceType").getString());
        final List<List<Object>> keys = new ArrayList<>();
        for (Value role : ace.getProperty(ROLES).getValues()) {
            final String name = role.getString();
            if (!isExternal) {
                keys.add(Arrays.asList(nodePath, principal, granted, name));
            } else if (!hasSource(ace, nodePath, principal, name)) {
                // Jahia names these permissions in the same way
                keys.add(Arrays.asList(nodePath, principal, granted, name + "/" + ace.getProperty("j:externalPermissionsName").getString()));
            }
        }
        return keys;
    }

    /** Jahia reads the first character and the text after the second one, whatever the second one is. */
    private static String readPrincipal(Node ace) throws RepositoryException {
        final String principal = ace.getProperty("j:principal").getString();
        if (principal.length() <= PREFIX_LENGTH || principal.charAt(0) != 'u' && principal.charAt(0) != 'g') {
            throw new RepositoryException("The entry names no user and no group");
        }
        return principal.charAt(0) + ":" + principal.substring(PREFIX_LENGTH);
    }

    /** The source gives the same role to the same principal, on the same site when the external entry is on a site. */
    private static boolean hasSource(Node external, String nodePath, String principal, String role) throws RepositoryException {
        if (!external.hasProperty(SOURCES)) {
            return false;
        }
        for (Value value : external.getProperty(SOURCES).getValues()) {
            final Node source = ((JCRValueWrapper) value).getNode();
            if (source != null && gives(source, principal, role) && isOnSite(source.getPath(), nodePath)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOnSite(String sourcePath, String nodePath) {
        return !nodePath.startsWith(AccessEntry.SITES_ROOT) || AccessEntry.siteKeyOf(nodePath).equals(AccessEntry.siteKeyOf(sourcePath));
    }

    private static boolean gives(Node ace, String principal, String role) throws RepositoryException {
        if (ace.isNodeType(TYPE_EXTERNAL) || DENY.equals(ace.getProperty("j:aceType").getString()) || !principal.equals(readPrincipal(ace))) {
            return false;
        }
        for (Value value : ace.getProperty(ROLES).getValues()) {
            if (role.equals(value.getString())) {
                return true;
            }
        }
        return false;
    }

    private static String pathOf(Node node) {
        try {
            return node.getPath();
        } catch (RepositoryException e) {
            LOGGER.debug("No path", e);
            return "";
        }
    }
}
