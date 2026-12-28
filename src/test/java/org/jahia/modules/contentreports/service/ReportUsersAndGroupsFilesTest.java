package org.jahia.modules.contentreports.service;

import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import javax.jcr.Binary;
import javax.jcr.RepositoryException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The path decides which files the report page can use.
 */
class ReportUsersAndGroupsFilesTest {

    private static final String REPORT = "/sites/systemsite/files/report-users-and-groups/2026/12/28/r.csv";

    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class);
    private final JCRNodeWrapper file = mock(JCRNodeWrapper.class);
    private MockedStatic<JCRTemplate> templates;

    @BeforeEach
    void connect() throws RepositoryException {
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSession(any())).thenAnswer(call ->
                ((JCRCallback<?>) call.getArgument(0)).doInJCR(session));
        templates = mockStatic(JCRTemplate.class);
        templates.when(JCRTemplate::getInstance).thenReturn(template);
        when(session.nodeExists(REPORT)).thenReturn(true);
        when(session.getNode(REPORT)).thenReturn(file);
        when(file.isNodeType("jnt:file")).thenReturn(true);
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
        verifyNoInteractions(session);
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
    void updatesAFolderOnce() throws RepositoryException {
        final JCRNodeWrapper folder = mock(JCRNodeWrapper.class);
        when(folder.setAclInheritanceBreak(true)).thenReturn(true);

        assertTrue(ReportUsersAndGroupsFiles.close(folder));
        verify(folder).setAclInheritanceBreak(true);

        final JCRNodeWrapper closed = mock(JCRNodeWrapper.class);
        when(closed.getAclInheritanceBreak()).thenReturn(true);
        assertFalse(ReportUsersAndGroupsFiles.close(closed));
        verify(closed, never()).setAclInheritanceBreak(true);
    }

    @Test
    void reportsAFailureToSetTheRights() {
        assertThrows(RepositoryException.class, () -> ReportUsersAndGroupsFiles.close(mock(JCRNodeWrapper.class)));
    }
}
