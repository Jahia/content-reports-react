package org.jahia.modules.contentreports.service;

import org.jahia.settings.SettingsBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * The scheduler keeps its triggers in the database, so the trigger of an earlier version can still
 * fire after an upgrade. The job itself must respect the setting.
 */
class ReportUsersAndGroupsBackgroundJobTest {

    @Test
    void doesNothingByDefault() throws Exception {
        assertEquals(0, runsWith(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", " TRUE ", "", "no"})
    void doesNothingUnlessTheSettingIsFalse(String disabled) throws Exception {
        assertEquals(0, runsWith(disabled));
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", " False "})
    void runsWhenAnAdministratorTurnsItOn(String disabled) throws Exception {
        assertEquals(1, runsWith(disabled));
    }

    @Test
    void theSchedulerReadsTheSameSettingWithTheSameDefault() throws Exception {
        final String context = new String(getClass().getResourceAsStream(
                "/META-INF/spring/content-reports-users-groups.xml").readAllBytes(), "UTF-8");

        assertTrue(context.contains("name=\"disabled\" value=\"${" + ReportUsersAndGroupsBackgroundJob.DISABLED_SETTING + ":true}\""));
    }

    private static int runsWith(String disabled) throws Exception {
        final SettingsBean settings = mock(SettingsBean.class);
        when(settings.getPropertyValue(ReportUsersAndGroupsBackgroundJob.DISABLED_SETTING)).thenReturn(disabled);
        final JobDetail detail = mock(JobDetail.class);
        when(detail.getJobDataMap()).thenReturn(new JobDataMap());
        final JobExecutionContext context = mock(JobExecutionContext.class);
        when(context.getJobDetail()).thenReturn(detail);
        final int[] runs = {0};

        try (MockedStatic<SettingsBean> beans = mockStatic(SettingsBean.class)) {
            beans.when(SettingsBean::getInstance).thenReturn(settings);
            new ReportUsersAndGroupsBackgroundJob() {
                @Override
                void generate(String csvRootPath, java.util.List<String> userPropertiesToExport) {
                    runs[0]++;
                }
            }.executeJahiaJob(context);
        }
        return runs[0];
    }
}
