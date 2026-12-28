package org.jahia.modules.contentreports.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportUsersAndGroupsGeneratorTest {

    @Test
    void keepsThePropertyNamesOnce() {
        assertEquals(Arrays.asList("j:firstName", "my property"), ReportUsersAndGroupsGenerator.normalizeProperties(
                Arrays.asList(" j:firstName ", "j:firstName", "my property", "", null, "j:password")));
        assertEquals(Collections.emptyList(), ReportUsersAndGroupsGenerator.normalizeProperties(null));
    }

    @Test
    void keepsPropertyNamesOfOneShortLine() {
        assertEquals(Collections.singletonList("j:lastName"), ReportUsersAndGroupsGenerator.normalizeProperties(
                Arrays.asList("a\nb", "a".repeat(5000), "j:lastName")));
    }

    @Test
    void writesTheRootPathInOneWay() {
        assertEquals("/sites/a/files", ReportUsersAndGroupsGenerator.normalizeRootPath(" /sites/a//files// "));
        assertEquals("/sites/systemsite/files", ReportUsersAndGroupsGenerator.normalizeRootPath("/sites/a/../b"));
        assertEquals("/sites/systemsite/files", ReportUsersAndGroupsGenerator.normalizeRootPath("/settings"));
    }
}
