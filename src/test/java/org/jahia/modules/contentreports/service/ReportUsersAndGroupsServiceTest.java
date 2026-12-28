package org.jahia.modules.contentreports.service;

import org.jahia.modules.contentreports.exception.ContentReportException;
import org.jahia.osgi.BundleUtils;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.sites.JahiaSitesService;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import javax.jcr.RepositoryException;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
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
    void theCommandTellsThatARunWasSkipped() throws ContentReportException {
        final ReportUsersAndGroupsService busy = mock(ReportUsersAndGroupsService.class);
        when(busy.generate(any(), any())).thenReturn(false);

        try (MockedStatic<BundleUtils> bundles = mockStatic(BundleUtils.class)) {
            bundles.when(() -> BundleUtils.getOsgiService(ReportUsersAndGroupsService.class, null)).thenReturn(busy);

            assertThrows(ContentReportException.class, () -> new ReportUsersAndGroupsCommand().execute());
        }
    }
}
