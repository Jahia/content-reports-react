package org.jahia.modules.contentreports.service;

import org.jahia.modules.contentreports.exception.ContentReportException;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.RepositoryException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Component(service = ReportUsersAndGroupsService.class, immediate = true)
public class ReportUsersAndGroupsService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReportUsersAndGroupsService.class);

    private final AtomicBoolean generating = new AtomicBoolean(false);

    /** Aligns the folders that already exist with the ones that a new report creates. */
    @Activate
    public void closeReportFolders() {
        try {
            final int closed = ReportUsersAndGroupsFiles.closeAll();
            if (closed > 0) {
                LOGGER.info("Rights updated on {} folders of users and groups reports", closed);
            }
        } catch (RepositoryException | RuntimeException e) {
            // The module must start: a new report also updates its folder
            LOGGER.error("Unable to check the rights of the folders of the users and groups reports", e);
        }
    }

    public boolean isGenerating() {
        return generating.get();
    }

    /**
     * @return false when another report is being generated
     * @throws ContentReportException when the report is not complete and stored
     */
    public boolean generate(String csvRootPath, List<String> userPropertiesToExport) throws ContentReportException {
        if (!generating.compareAndSet(false, true)) {
            return false;
        }

        try {
            ReportUsersAndGroupsGenerator.generate(csvRootPath, userPropertiesToExport);
            return true;
        } finally {
            generating.set(false);
        }
    }
}
