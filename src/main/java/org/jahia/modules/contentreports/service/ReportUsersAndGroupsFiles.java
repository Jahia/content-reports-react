package org.jahia.modules.contentreports.service;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.contentreports.util.Csv;
import org.jahia.services.content.JCRContentUtils;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.content.files.FileCacheManager;

import javax.jcr.Binary;
import javax.jcr.NodeIterator;
import javax.jcr.PathNotFoundException;
import javax.jcr.RepositoryException;
import javax.jcr.query.Query;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The files of the users and groups report. Their folder has its own rights.
 * The caller checks the permission of the page.
 */
public final class ReportUsersAndGroupsFiles {

    static final String FOLDER_NAME = "report-users-and-groups";

    private static final String SITES_ROOT = "/sites/";
    /** The dated folders and the file name that {@link ReportUsersAndGroupsGenerator} writes. */
    private static final Pattern REPORT_FILE = Pattern.compile(
            "/" + FOLDER_NAME + "/\\p{Nd}{4}(?:/\\p{Nd}{2}){5}/" + FOLDER_NAME + "-\\p{Nd}{8}-\\p{Nd}{4}(?:\\p{Nd}{2}-\\p{Nd}{3})?\\.csv\\z");
    private static final String TYPE_FILE = "jnt:file";
    private static final String TYPE_ANY_FILE = "nt:file";
    /** An entry that Jahia adds by itself, and that revokeAllRoles keeps. */
    private static final String TYPE_EXTERNAL_ENTRY = "jnt:externalAce";
    private static final String RIGHTS = "j:acl";
    static final String WORKSPACE_DEFAULT = "default";
    static final String WORKSPACE_LIVE = "live";
    private static final List<String> WORKSPACES = Collections.unmodifiableList(Arrays.asList(WORKSPACE_DEFAULT, WORKSPACE_LIVE));

    private ReportUsersAndGroupsFiles() {
    }

    /** A file of a report, without its content. */
    public static final class ReportFile {
        private final String path;
        private final Instant created;

        ReportFile(String path, Instant created) {
            this.path = path;
            this.created = created;
        }

        public String getPath() {
            return path;
        }

        public Instant getCreated() {
            return created;
        }
    }

    /**
     * @return whether the path can only be a file of this report
     */
    public static boolean isReportFile(String path) {
        return StringUtils.startsWith(path, SITES_ROOT)
                && !path.contains("/.")
                && REPORT_FILE.matcher(path).find();
    }

    /**
     * @return the path of the folder of the reports in this folder
     */
    static String folderIn(String rootPath) {
        return rootPath + "/" + FOLDER_NAME;
    }

    /**
     * @param rootPath a path from {@link ReportUsersAndGroupsGenerator#normalizeRootPath(String)}
     * @return the files below the path, the newest first
     */
    public static List<ReportFile> list(String rootPath) throws RepositoryException {
        final String reportFolder = folderIn(rootPath);
        return JCRTemplate.getInstance().doExecuteWithSystemSession(session -> {
            final List<ReportFile> files = new ArrayList<>();
            if (session.nodeExists(reportFolder)) {
                final NodeIterator nodes = query(session, String.format(
                        "SELECT * FROM [jnt:file] AS f WHERE ISDESCENDANTNODE(f, '%s')", JCRContentUtils.sqlEncode(reportFolder)));
                while (nodes.hasNext()) {
                    final JCRNodeWrapper node = (JCRNodeWrapper) nodes.nextNode();
                    if (isReportFile(node.getPath())) {
                        files.add(new ReportFile(node.getPath(), node.getProperty("jcr:created").getDate().toInstant()));
                    }
                }
            }
            files.sort(Comparator.comparing(ReportFile::getCreated).reversed());
            return files;
        });
    }

    /**
     * @return the CSV text, or empty when the path is not a file of this report
     */
    public static Optional<String> read(String path) throws RepositoryException {
        if (!isReportFile(path)) {
            return Optional.empty();
        }
        return JCRTemplate.getInstance().doExecuteWithSystemSession(session -> {
            final Optional<JCRNodeWrapper> file = find(session, path);
            return file.isPresent() ? Optional.of(Csv.markCells(textOf(file.get()))) : Optional.<String>empty();
        });
    }

    /**
     * Deletes the file, and its published copy when there is one.
     *
     * @return false when the path is not a file of this report
     */
    public static boolean delete(String path) throws RepositoryException {
        if (!isReportFile(path)) {
            return false;
        }
        boolean isDeleted = false;
        for (String workspace : WORKSPACES) {
            isDeleted |= deleteIn(workspace, path);
        }
        return isDeleted;
    }

    private static boolean deleteIn(String workspace, String path) throws RepositoryException {
        return JCRTemplate.getInstance().doExecuteWithSystemSessionAsUser(null, workspace, null, session -> {
            final Optional<JCRNodeWrapper> file = find(session, path);
            if (!file.isPresent()) {
                return false;
            }
            file.get().remove();
            session.save();
            return true;
        });
    }

    /**
     * Gives the folders that contain a report their own rights, in all the sites and the two workspaces.
     * A folder without report gets its rights with its first report.
     *
     * @return the number of folders that changed
     * @throws RepositoryException when a folder cannot be changed. The other folders are changed
     */
    static int closeAll() throws RepositoryException {
        final List<Exception> failures = new ArrayList<>();
        final Set<String> folders = new LinkedHashSet<>();
        for (String workspace : WORKSPACES) {
            try {
                addFoldersWithReport(workspace, folders, failures);
            } catch (RepositoryException | RuntimeException e) {
                failures.add(e);
            }
        }
        int closed = 0;
        for (String folder : folders) {
            for (String workspace : WORKSPACES) {
                try {
                    closed += closeIn(workspace, folder) ? 1 : 0;
                } catch (RepositoryException | RuntimeException e) {
                    failures.add(e);
                }
            }
        }
        if (!failures.isEmpty()) {
            final RepositoryException failure = new RepositoryException("Unable to set the rights of all report folders: " + failures.size() + " errors");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
        return closed;
    }

    /** Adds the folders of a workspace that contain a report. A folder that cannot be read goes to the failures. */
    private static void addFoldersWithReport(String workspace, Set<String> folders, List<Exception> failures) throws RepositoryException {
        JCRTemplate.getInstance().doExecuteWithSystemSessionAsUser(null, workspace, null, session -> {
            final NodeIterator nodes = query(session, String.format(
                    "SELECT * FROM [nt:folder] AS f WHERE NAME(f) = '%s' AND ISDESCENDANTNODE(f, '/sites')", FOLDER_NAME));
            while (nodes.hasNext()) {
                final JCRNodeWrapper folder = (JCRNodeWrapper) nodes.nextNode();
                try {
                    if (withContent(folder).stream().anyMatch(node -> hasReportName(node.getName()))) {
                        folders.add(folder.getPath());
                    }
                } catch (RepositoryException | RuntimeException e) {
                    failures.add(e);
                }
            }
            return null;
        });
    }

    /** A person can move a report in the folder: its name is enough here. */
    private static boolean hasReportName(String name) {
        return StringUtils.startsWith(name, FOLDER_NAME + "-") && name.endsWith(".csv");
    }

    /**
     * Gives the folder its own rights in one workspace, when it exists there, and saves it.
     *
     * @return false when nothing had to change
     */
    static boolean closeIn(String workspace, String path) throws RepositoryException {
        return JCRTemplate.getInstance().doExecuteWithSystemSessionAsUser(null, workspace, null, session -> {
            final JCRNodeWrapper folder;
            try {
                folder = session.getNode(path);
            } catch (PathNotFoundException e) {
                return false;
            }
            final boolean isChanged = close(folder);
            if (isChanged) {
                session.save();
            }
            clearCache(workspace, folder);
            return isChanged;
        });
    }

    /**
     * Removes the files of the folder from the file cache, so that the next request reads them again.
     * Call it after the save.
     */
    static void clearCache(String workspace, JCRNodeWrapper folder) throws RepositoryException {
        final FileCacheManager cache = FileCacheManager.getInstance();
        // By path: the other servers of a cluster remove them too
        for (JCRNodeWrapper node : withContent(folder)) {
            if (node.isNodeType(TYPE_ANY_FILE)) {
                cache.invalidate(workspace, node.getPath());
            }
        }
        // By key: a version of a file has a key of its own
        final String keyStart = workspace + ":" + folder.getPath() + "/";
        for (String key : new ArrayList<>(cache.getContentCache().getKeys())) {
            if (key.startsWith(keyStart)) {
                cache.getContentCache().remove(key);
            }
        }
    }

    /**
     * Leaves the folder and its content without any right of their own or inherited: the page gives the access.
     * The caller saves the session.
     *
     * @return false when nothing had to change
     */
    static boolean close(JCRNodeWrapper folder) throws RepositoryException {
        final boolean isEntryRemoved = removeEntries(folder);
        // Removing the last entry also removes the inheritance setting: it comes after
        if (folder.getAclInheritanceBreak()) {
            return isEntryRemoved;
        }
        if (!folder.setAclInheritanceBreak(true)) {
            throw new RepositoryException("Unable to set the rights of the report folder");
        }
        return true;
    }

    private static boolean removeEntries(JCRNodeWrapper folder) throws RepositoryException {
        boolean isRemoved = false;
        for (JCRNodeWrapper node : withContent(folder)) {
            if (node.hasNode(RIGHTS) && node.getNode(RIGHTS).hasNodes()) {
                for (JCRNodeWrapper entry : childrenOf(node.getNode(RIGHTS))) {
                    if (entry.isNodeType(TYPE_EXTERNAL_ENTRY)) {
                        entry.remove();
                    }
                }
                if (!node.revokeAllRoles()) {
                    throw new RepositoryException("Unable to set the rights of " + node.getPath());
                }
                isRemoved = true;
            }
        }
        return isRemoved;
    }

    /**
     * The folder and all the nodes in it, without the nodes of the rights.
     * Reads the nodes one by one: a query can miss a node that was saved a moment ago.
     */
    private static List<JCRNodeWrapper> withContent(JCRNodeWrapper folder) throws RepositoryException {
        final List<JCRNodeWrapper> content = new ArrayList<>();
        final Deque<JCRNodeWrapper> toRead = new ArrayDeque<>(Collections.singleton(folder));
        while (!toRead.isEmpty()) {
            final JCRNodeWrapper node = toRead.pop();
            content.add(node);
            for (JCRNodeWrapper child : childrenOf(node)) {
                if (!RIGHTS.equals(child.getName())) {
                    toRead.push(child);
                }
            }
        }
        return content;
    }

    private static List<JCRNodeWrapper> childrenOf(JCRNodeWrapper node) throws RepositoryException {
        final List<JCRNodeWrapper> children = new ArrayList<>();
        final NodeIterator nodes = node.getNodes();
        while (nodes.hasNext()) {
            children.add((JCRNodeWrapper) nodes.nextNode());
        }
        return children;
    }

    private static Optional<JCRNodeWrapper> find(JCRSessionWrapper session, String path) throws RepositoryException {
        if (!session.nodeExists(path)) {
            return Optional.empty();
        }
        final JCRNodeWrapper node = session.getNode(path);
        return node.isNodeType(TYPE_FILE) && isReportFile(node.getCanonicalPath()) ? Optional.of(node) : Optional.empty();
    }

    private static String textOf(JCRNodeWrapper file) throws RepositoryException {
        final Binary binary = file.getNode("jcr:content").getProperty("jcr:data").getBinary();
        try (InputStream stream = binary.getStream()) {
            return IOUtils.toString(stream, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RepositoryException("Unable to read the report " + file.getPath(), e);
        } finally {
            binary.dispose();
        }
    }

    private static NodeIterator query(JCRSessionWrapper session, String statement) throws RepositoryException {
        return session.getWorkspace().getQueryManager().createQuery(statement, Query.JCR_SQL2).execute().getNodes();
    }
}
