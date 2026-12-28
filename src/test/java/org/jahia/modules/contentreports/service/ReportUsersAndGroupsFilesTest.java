package org.jahia.modules.contentreports.service;

import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeIteratorWrapper;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.content.JCRWorkspaceWrapper;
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
import java.util.Iterator;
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
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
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

    private static final String REPORT = "/sites/systemsite/files/report-users-and-groups/2026/12/28/17/05/09/report-users-and-groups-20261228-1705.csv";

    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class);
    private final JCRSessionWrapper liveSession = mock(JCRSessionWrapper.class);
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
    @ValueSource(strings = {
            REPORT,
            "/sites/a/files/report-users-and-groups/2026/12/28/17/05/09/report-users-and-groups-20261228-1705.csv",
            "/sites/a/files/report-users-and-groups/2026/12/28/17/05/09/report-users-and-groups-20261228-170509-123.csv"
    })
    void knowsTheFilesOfTheReport(String path) {
        assertTrue(ReportUsersAndGroupsFiles.isReportFile(path));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "/users/root",
            "/sites/a/files/other.csv",
            "/settings/report-users-and-groups/x.csv",
            "/sites/a/files/report-users-and-groups/../../other.csv",
            "/sites/a/files/report-users-and-groups/./x.csv",
            "/sites/a/files/report-users-and-groups/x.csv",
            "/sites/a/files/report-users-and-groups/2026/12/28/17/05/09/other.csv",
            "/sites/a/files/report-users-and-groups/2026/12/28/17/05/09/report-users-and-groups-20261228-1705.csv\n",
            "/sites/a/files/report-users-and-groups/2026/12/28/report-users-and-groups-20261228-1705.csv",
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
        when(binary.getStream()).thenReturn(new ByteArrayInputStream("é,=b\n".getBytes(StandardCharsets.UTF_8)));
        final JCRPropertyWrapper data = mock(JCRPropertyWrapper.class);
        when(data.getBinary()).thenReturn(binary);
        final JCRNodeWrapper content = mock(JCRNodeWrapper.class);
        when(content.getProperty("jcr:data")).thenReturn(data);
        when(file.getNode("jcr:content")).thenReturn(content);

        assertEquals(Optional.of("é,'=b\n"), ReportUsersAndGroupsFiles.read(REPORT));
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
        final JCRNodeWrapper failing = folder();
        when(failing.setAclInheritanceBreak(true)).thenReturn(false);
        final JCRNodeWrapper folder = folder();
        final JCRNodeWrapper report = folder();
        when(report.getPath()).thenReturn(REPORT);
        children(failing, report);
        children(folder, report);
        found(liveSession, failing, folder);
        found(session);

        assertThrows(RepositoryException.class, ReportUsersAndGroupsFiles::closeAll);
        verify(folder).setAclInheritanceBreak(true);
        verify(liveSession).refresh(false);
        verify(liveSession).save();
    }

    @Test
    void keepsAFolderWithoutReportAsItIs() throws RepositoryException {
        final JCRNodeWrapper folder = folder();
        final JCRNodeWrapper other = folder();
        when(other.getPath()).thenReturn("/sites/a/files/report-users-and-groups/other.csv");
        children(folder, other);
        rights(folder, true);
        found(session, folder);
        found(liveSession);

        assertEquals(0, ReportUsersAndGroupsFiles.closeAll());
        verify(folder, never()).revokeAllRoles();
        verify(folder, never()).setAclInheritanceBreak(true);
        verify(session, never()).save();
    }

    @Test
    void updatesAFolderOnce() throws RepositoryException {
        final JCRNodeWrapper folder = folder();

        assertTrue(ReportUsersAndGroupsFiles.close(folder));
        verify(folder).setAclInheritanceBreak(true);

        final JCRNodeWrapper closed = folder();
        when(closed.getAclInheritanceBreak()).thenReturn(true);
        assertFalse(ReportUsersAndGroupsFiles.close(closed));
        verify(closed, never()).setAclInheritanceBreak(true);
    }

    @Test
    void keepsTheRightsOfTheFolderTheSameForItsContent() throws RepositoryException {
        final JCRNodeWrapper folder = folder();
        // Jahia removes the inheritance setting with the last entry
        final AtomicBoolean isBroken = new AtomicBoolean(true);
        when(folder.getAclInheritanceBreak()).thenAnswer(call -> isBroken.get());
        when(folder.revokeAllRoles()).thenAnswer(call -> isBroken.getAndSet(false));
        final JCRNodeWrapper year = folder();
        final JCRNodeWrapper month = folder();
        final JCRNodeWrapper report = folder();
        final JCRNodeWrapper content = folder();
        children(folder, year);
        children(year, month);
        children(month, report);
        children(report, content);
        rights(folder, true);
        rights(year, true);
        rights(month, false);
        rights(report, true);
        rights(content, true);

        assertTrue(ReportUsersAndGroupsFiles.close(folder));
        final InOrder order = inOrder(folder);
        order.verify(folder).revokeAllRoles();
        order.verify(folder).setAclInheritanceBreak(true);
        verify(year).revokeAllRoles();
        verify(month, never()).revokeAllRoles();
        verify(report).revokeAllRoles();
        verify(content).revokeAllRoles();
    }

    @Test
    void removesTheEntriesOfEveryType() throws RepositoryException {
        final JCRNodeWrapper folder = folder();
        final JCRNodeWrapper entry = mock(JCRNodeWrapper.class);
        final JCRNodeWrapper externalEntry = mock(JCRNodeWrapper.class);
        when(externalEntry.isNodeType("jnt:externalAce")).thenReturn(true);
        final JCRNodeWrapper rights = rights(folder, true);
        when(rights.getName()).thenReturn("j:acl");
        children(rights, entry, externalEntry);
        children(folder, rights);

        assertTrue(ReportUsersAndGroupsFiles.close(folder));
        final InOrder order = inOrder(externalEntry, folder);
        order.verify(externalEntry).remove();
        order.verify(folder).revokeAllRoles();
        order.verify(folder).setAclInheritanceBreak(true);
        verify(entry, never()).remove();
        verify(rights, never()).hasNode("j:acl");
    }

    @Test
    void setsTheRightsOfThePublishedFolder() throws RepositoryException {
        final String path = "/sites/a/files/report-users-and-groups";
        final JCRNodeWrapper folder = folder();
        when(liveSession.nodeExists(path)).thenReturn(true);
        when(liveSession.getNode(path)).thenReturn(folder);

        ReportUsersAndGroupsFiles.closePublished(path);
        final InOrder order = inOrder(folder, liveSession);
        order.verify(folder).setAclInheritanceBreak(true);
        order.verify(liveSession).save();
        verify(session, never()).save();

        ReportUsersAndGroupsFiles.closePublished("/sites/b/files/report-users-and-groups");
        verify(liveSession, never()).getNode("/sites/b/files/report-users-and-groups");
    }

    @Test
    void reportsAFailureToSetTheRights() throws RepositoryException {
        final JCRNodeWrapper folder = folder();
        when(folder.setAclInheritanceBreak(true)).thenReturn(false);

        assertThrows(RepositoryException.class, () -> ReportUsersAndGroupsFiles.close(folder));
    }

    private static JCRNodeWrapper folder() throws RepositoryException {
        final JCRNodeWrapper folder = mock(JCRNodeWrapper.class);
        when(folder.setAclInheritanceBreak(true)).thenReturn(true);
        when(folder.revokeAllRoles()).thenReturn(true);
        children(folder);
        return folder;
    }

    private static JCRNodeWrapper rights(JCRNodeWrapper owner, boolean hasEntries) throws RepositoryException {
        final JCRNodeWrapper rights = mock(JCRNodeWrapper.class);
        when(rights.hasNodes()).thenReturn(hasEntries);
        when(owner.hasNode("j:acl")).thenReturn(true);
        when(owner.getNode("j:acl")).thenReturn(rights);
        children(rights);
        return rights;
    }

    private static void children(JCRNodeWrapper folder, JCRNodeWrapper... children) throws RepositoryException {
        when(folder.getNodes()).thenAnswer(call -> iterator(children));
    }

    private static JCRNodeIteratorWrapper iterator(JCRNodeWrapper... nodes) {
        final Iterator<JCRNodeWrapper> all = Arrays.asList(nodes).iterator();
        final JCRNodeIteratorWrapper iterator = mock(JCRNodeIteratorWrapper.class);
        when(iterator.hasNext()).thenAnswer(next -> all.hasNext());
        when(iterator.nextNode()).thenAnswer(next -> all.next());
        return iterator;
    }

    /** The folders that the query of the session finds. */
    private static void found(JCRSessionWrapper in, JCRNodeWrapper... folders) throws RepositoryException {
        final JCRWorkspaceWrapper workspace = mock(JCRWorkspaceWrapper.class, RETURNS_DEEP_STUBS);
        when(in.getWorkspace()).thenReturn(workspace);
        final JCRNodeIteratorWrapper nodes = iterator(folders);
        when(workspace.getQueryManager().createQuery(contains("[nt:folder]"), anyString()).execute().getNodes()).thenReturn(nodes);
    }
}
