package org.jahia.modules.contentreports.service;

import org.jahia.modules.contentreports.exception.ContentReportException;
import org.jahia.osgi.BundleUtils;
import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.sites.JahiaSitesService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import javax.jcr.RepositoryException;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * An auditor reads this report: a run that failed must never look like a run that worked.
 */
class ReportUsersAndGroupsServiceTest {

    @Test
    void reportsARepositoryFailureAndAcceptsTheNextRun() throws RepositoryException {
        final ReportUsersAndGroupsService service = new ReportUsersAndGroupsService();
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSession(any())).thenThrow(new RepositoryException("down"));

        try (MockedStatic<JCRTemplate> templates = mockStatic(JCRTemplate.class)) {
            templates.when(JCRTemplate::getInstance).thenReturn(template);

            assertThrows(ContentReportException.class, () -> service.generate(null, Collections.emptyList()));
        }

        assertFalse(service.isGenerating());
    }

    @Test
    void reportsAFailureToStoreTheFile() throws RepositoryException {
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSession(any()))
                .thenReturn(Collections.emptyList())
                .thenThrow(new RepositoryException("disk full"));
        when(template.doExecuteWithSystemSessionAsUser(any(), any(), any(), any())).thenReturn(false);
        final JahiaSitesService sites = mock(JahiaSitesService.class);
        when(sites.getSitesNames()).thenReturn(Collections.emptyList());

        try (MockedStatic<JCRTemplate> templates = mockStatic(JCRTemplate.class);
             MockedStatic<JahiaSitesService> services = mockStatic(JahiaSitesService.class)) {
            templates.when(JCRTemplate::getInstance).thenReturn(template);
            services.when(JahiaSitesService::getInstance).thenReturn(sites);

            final ContentReportException e = assertThrows(ContentReportException.class,
                    () -> new ReportUsersAndGroupsService().generate(null, Collections.emptyList()));
            assertEquals("disk full", e.getCause().getMessage());
        }
    }

    @Test
    void setsTheRightsBeforeItSavesTheReport() throws RepositoryException, ContentReportException {
        final String path = "/sites/a/files/report-users-and-groups";
        final JCRNodeWrapper folder = mock(JCRNodeWrapper.class);
        when(folder.hasNode(anyString())).thenReturn(true);
        when(folder.getNode(anyString())).thenReturn(folder);
        final JCRSessionWrapper session = mock(JCRSessionWrapper.class);
        when(session.getRootNode()).thenReturn(folder);
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSession(any()))
                .thenReturn(Collections.emptyList())
                .thenAnswer(call -> ((JCRCallback<?>) call.getArgument(0)).doInJCR(session));
        final JahiaSitesService sites = mock(JahiaSitesService.class);
        when(sites.getSitesNames()).thenReturn(Collections.emptyList());

        try (MockedStatic<JCRTemplate> templates = mockStatic(JCRTemplate.class);
             MockedStatic<JahiaSitesService> services = mockStatic(JahiaSitesService.class);
             MockedStatic<ReportUsersAndGroupsFiles> files = mockStatic(ReportUsersAndGroupsFiles.class)) {
            templates.when(JCRTemplate::getInstance).thenReturn(template);
            services.when(JahiaSitesService::getInstance).thenReturn(sites);
            files.when(() -> ReportUsersAndGroupsFiles.folderIn(anyString())).thenCallRealMethod();

            assertTrue(new ReportUsersAndGroupsService().generate("/sites/a/files", Collections.emptyList()));
            final InOrder order = inOrder(ReportUsersAndGroupsFiles.class, folder);
            order.verify(files, () -> ReportUsersAndGroupsFiles.closeIn("live", path));
            order.verify(files, () -> ReportUsersAndGroupsFiles.close(folder));
            order.verify(folder).uploadFile(anyString(), any(), eq("text/csv"));
            order.verify(folder).saveSession();
            order.verify(files, () -> ReportUsersAndGroupsFiles.clearCache("default", folder));
        }
    }

    @Test
    void theCommandTellsThatARunWasSkipped() throws ContentReportException {
        final ReportUsersAndGroupsService busy = mock(ReportUsersAndGroupsService.class);
        when(busy.generate(any(), any())).thenReturn(false);

        try (MockedStatic<BundleUtils> bundles = mockStatic(BundleUtils.class)) {
            bundles.when(() -> BundleUtils.getOsgiService(ReportUsersAndGroupsService.class, null)).thenReturn(busy);

            assertThrows(ContentReportException.class, () -> new ReportUsersAndGroupsCommand().execute());
        }
    }
}
