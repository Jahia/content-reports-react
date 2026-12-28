package org.jahia.modules.contentreports.service;

import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeIteratorWrapper;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.content.JCRWorkspaceWrapper;
import org.jahia.services.content.QueryManagerWrapper;
import org.jahia.services.query.QueryResultWrapper;
import org.jahia.services.query.QueryWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import javax.jcr.Binary;
import javax.jcr.RepositoryException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The path decides which files the report page can use.
 */
class ReportUsersAndGroupsFilesTest {

    private static final String REPORT = "/sites/systemsite/files/report-users-and-groups/2026/12/28/r.csv";

    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class);
    private final JCRSessionWrapper liveSession = mock(JCRSessionWrapper.class);
    private final Map<JCRSessionWrapper, QueryManagerWrapper> queries = new HashMap<>();
    private final JCRNodeWrapper file = mock(JCRNodeWrapper.class);
    private MockedStatic<JCRTemplate> templates;

    @BeforeEach
    void connect() throws RepositoryException {
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSession(any())).thenAnswer(call ->
                ((JCRCallback<?>) call.getArgument(0)).doInJCR(session));
        when(template.doExecuteWithSystemSessionAsUser(isNull(), anyString(), isNull(), any())).thenAnswer(call ->
                ((JCRCallback<?>) call.getArgument(3)).doInJCR("live".equals(call.getArgument(1)) ? liveSession : session));
        templates = mockStatic(JCRTemplate.class);
        templates.when(JCRTemplate::getInstance).thenReturn(template);
        for (JCRSessionWrapper each : Arrays.asList(session, liveSession)) {
            final JCRWorkspaceWrapper workspace = mock(JCRWorkspaceWrapper.class);
            queries.put(each, mock(QueryManagerWrapper.class));
            when(each.getWorkspace()).thenReturn(workspace);
            when(workspace.getQueryManager()).thenReturn(queries.get(each));
        }
        when(session.nodeExists(REPORT)).thenReturn(true);
        when(session.getNode(REPORT)).thenReturn(file);
        when(file.isNodeType("jnt:file")).thenReturn(true);
        when(file.getCanonicalPath()).thenReturn(REPORT);
    }

    @AfterEach
    void close() {
        templates.close();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "/users/root",
            "/sites/a/files/other.csv",
            "/settings/report-users-and-groups/x.csv",
            "/sites/a/files/report-users-and-groups/../../other.csv",
            "/sites/a/files/report-users-and-groups/./x.csv",
            "/sites/a/files/report-users-and-groups/x.txt",
            "/sites/a/files/report-users-and-groups"})
    void usesReportPaths(String path) throws RepositoryException {
        assertFalse(ReportUsersAndGroupsFiles.isReportFile(path));
        assertEquals(Optional.empty(), ReportUsersAndGroupsFiles.read(path));
        assertFalse(ReportUsersAndGroupsFiles.delete(path));
        verify(session, never()).nodeExists(anyString());
    }

    @Test
    void readsAReport() throws RepositoryException {
        final Binary binary = mock(Binary.class);
        when(binary.getStream()).thenReturn(new ByteArrayInputStream("é,b\n".getBytes(StandardCharsets.UTF_8)));
        final JCRPropertyWrapper data = mock(JCRPropertyWrapper.class);
        when(data.getBinary()).thenReturn(binary);
        final JCRNodeWrapper content = mock(JCRNodeWrapper.class);
        when(content.getProperty("jcr:data")).thenReturn(data);
        when(file.getNode("jcr:content")).thenReturn(content);

        assertEquals(Optional.of("é,b\n"), ReportUsersAndGroupsFiles.read(REPORT));
        verify(binary).dispose();
    }

    @Test
    void deletesAReportAndNothingButAFile() throws RepositoryException {
        assertTrue(ReportUsersAndGroupsFiles.delete(REPORT));
        verify(file).remove();
        verify(session).save();

        when(file.isNodeType("jnt:file")).thenReturn(false);
        assertFalse(ReportUsersAndGroupsFiles.delete(REPORT));
        assertEquals(Optional.empty(), ReportUsersAndGroupsFiles.read(REPORT));
    }

    @Test
    void comparesTheOwnPathOfTheFile() throws RepositoryException {
        when(file.getCanonicalPath()).thenReturn("/sites/a/files/r.csv");

        assertEquals(Optional.empty(), ReportUsersAndGroupsFiles.read(REPORT));
        assertFalse(ReportUsersAndGroupsFiles.delete(REPORT));
        verify(file, never()).remove();
    }

    @Test
    void deletesThePublishedFileToo() throws RepositoryException {
        final JCRNodeWrapper published = mock(JCRNodeWrapper.class);
        when(published.isNodeType("jnt:file")).thenReturn(true);
        when(published.getCanonicalPath()).thenReturn(REPORT);
        when(liveSession.nodeExists(REPORT)).thenReturn(true);
        when(liveSession.getNode(REPORT)).thenReturn(published);

        assertTrue(ReportUsersAndGroupsFiles.delete(REPORT));
        verify(file).remove();
        verify(published).remove();
    }

    @Test
    void updatesTheOtherFoldersWhenOneFails() throws RepositoryException {
        final JCRNodeWrapper failing = folder(liveSession);
        when(failing.setAclInheritanceBreak(true)).thenReturn(false);
        final JCRNodeWrapper folder = folder(liveSession);
        found(liveSession, "jnt:folder", failing, folder);
        found(liveSession, "jnt:acl");
        found(session, "jnt:folder");

        assertThrows(RepositoryException.class, ReportUsersAndGroupsFiles::closeAll);
        verify(folder).setAclInheritanceBreak(true);
        verify(liveSession).refresh(false);
        verify(liveSession).save();
    }

    @Test
    void updatesAFolderOnce() throws RepositoryException {
        found(session, "jnt:acl");
        final JCRNodeWrapper folder = folder(session);

        assertTrue(ReportUsersAndGroupsFiles.close(folder));
        verify(folder).setAclInheritanceBreak(true);

        final JCRNodeWrapper closed = folder(session);
        when(closed.getAclInheritanceBreak()).thenReturn(true);
        assertFalse(ReportUsersAndGroupsFiles.close(closed));
        verify(closed, never()).setAclInheritanceBreak(true);
    }

    @Test
    void keepsTheRightsOfTheFolderTheSameForItsContent() throws RepositoryException {
        final JCRNodeWrapper folder = folder(session);
        // Jahia removes the inheritance setting with the last entry
        final AtomicBoolean isBroken = new AtomicBoolean(true);
        when(folder.getAclInheritanceBreak()).thenAnswer(call -> isBroken.get());
        when(folder.revokeAllRoles()).thenAnswer(call -> isBroken.getAndSet(false));
        final JCRNodeWrapper year = folder(session);
        final JCRNodeWrapper withoutEntry = folder(session);
        final JCRNodeWrapper folderRights = rights(folder, true);
        final JCRNodeWrapper yearRights = rights(year, true);
        final JCRNodeWrapper noEntry = rights(withoutEntry, false);
        found(session, "jnt:acl", folderRights, yearRights, noEntry);

        assertTrue(ReportUsersAndGroupsFiles.close(folder));
        final InOrder order = inOrder(folder);
        order.verify(folder).revokeAllRoles();
        order.verify(folder).setAclInheritanceBreak(true);
        verify(year).revokeAllRoles();
        verify(withoutEntry, never()).revokeAllRoles();
    }

    @Test
    void reportsAFailureToSetTheRights() throws RepositoryException {
        found(session, "jnt:acl");
        final JCRNodeWrapper folder = folder(session);
        when(folder.setAclInheritanceBreak(true)).thenReturn(false);

        assertThrows(RepositoryException.class, () -> ReportUsersAndGroupsFiles.close(folder));
    }

    private static JCRNodeWrapper folder(JCRSessionWrapper session) throws RepositoryException {
        final JCRNodeWrapper folder = mock(JCRNodeWrapper.class);
        when(folder.getSession()).thenReturn(session);
        when(folder.getPath()).thenReturn("/sites/a/files/report-users-and-groups");
        when(folder.setAclInheritanceBreak(true)).thenReturn(true);
        when(folder.revokeAllRoles()).thenReturn(true);
        return folder;
    }

    private static JCRNodeWrapper rights(JCRNodeWrapper owner, boolean hasEntries) throws RepositoryException {
        final JCRNodeWrapper rights = mock(JCRNodeWrapper.class);
        when(rights.getParent()).thenReturn(owner);
        when(rights.hasNodes()).thenReturn(hasEntries);
        return rights;
    }

    /** The nodes of a type that the queries of the session find. */
    private void found(JCRSessionWrapper in, String type, JCRNodeWrapper... nodes) throws RepositoryException {
        final QueryManagerWrapper queries = this.queries.get(in);
        final QueryWrapper query = mock(QueryWrapper.class);
        final QueryResultWrapper result = mock(QueryResultWrapper.class);
        when(queries.createQuery(contains("[" + type + "]"), anyString())).thenReturn(query);
        when(query.execute()).thenReturn(result);
        when(result.getNodes()).thenAnswer(call -> {
            final Iterator<JCRNodeWrapper> all = Arrays.asList(nodes).iterator();
            final JCRNodeIteratorWrapper iterator = mock(JCRNodeIteratorWrapper.class);
            when(iterator.hasNext()).thenAnswer(next -> all.hasNext());
            when(iterator.nextNode()).thenAnswer(next -> all.next());
            return iterator;
        });
    }
}
