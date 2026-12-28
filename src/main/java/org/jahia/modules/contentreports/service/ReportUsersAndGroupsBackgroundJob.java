package org.jahia.modules.contentreports.service;

import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.contentreports.exception.ContentReportException;
import org.jahia.osgi.BundleUtils;
import org.jahia.services.scheduler.BackgroundJob;
import org.jahia.settings.SettingsBean;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ReportUsersAndGroupsBackgroundJob extends BackgroundJob {

    static final String DISABLED_SETTING = "jahia.contentReports.usersGroups.job.disabled";

    private static final Logger LOGGER = LoggerFactory.getLogger(ReportUsersAndGroupsBackgroundJob.class);

    @Override
    public void executeJahiaJob(JobExecutionContext jobExecutionContext) throws ContentReportException {
        // The scheduler keeps its triggers in the database: the trigger of a version that ran every
        // night by default can still fire, so the setting of the scheduler bean is not enough
        if (!isEnabled()) {
            LOGGER.info("The users and groups report job is off: set {}=false to run it", DISABLED_SETTING);
            return;
        }

        final JobDataMap jobDataMap = jobExecutionContext.getJobDetail().getJobDataMap();
        generate(jobDataMap.getString("csvRootPath"), splitProperties(jobDataMap.getString("userPropertiesToExport")));
    }

    void generate(String csvRootPath, List<String> userPropertiesToExport) throws ContentReportException {
        final ReportUsersAndGroupsService service = BundleUtils.getOsgiService(ReportUsersAndGroupsService.class, null);
        if (service == null) {
            ReportUsersAndGroupsGenerator.generate(csvRootPath, userPropertiesToExport);
        } else if (!service.generate(csvRootPath, userPropertiesToExport)) {
            LOGGER.warn("A users and groups report is already being generated: this run is skipped");
        }
    }

    private static boolean isEnabled() {
        return "false".equalsIgnoreCase(StringUtils.trim(SettingsBean.getInstance().getPropertyValue(DISABLED_SETTING)));
    }

    private static List<String> splitProperties(String userPropertiesToExport) {
        if (StringUtils.isBlank(userPropertiesToExport)) {
            return Collections.emptyList();
        }

        return Arrays.asList(userPropertiesToExport.split(","));
    }
}
