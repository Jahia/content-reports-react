package org.jahia.modules.contentreports.accessreview;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * The entries of the server at one time, and the groups that the reviews of these entries have read. The pages
 * of a table share it: a group with many members is read once. Several threads can use it.
 */
class RoleSnapshot {

    private final Map<String, List<AccessEntry>> entriesByPrincipal;
    private final Map<String, List<AccessEntry>> entriesByRole;
    private final int unreadableEntries;
    private final Instant when;
    private final Map<String, Set<RoleReview.Member>> membersByGroup = new ConcurrentHashMap<>();
    private final Map<List<String>, List<String>> groupPathsByName = new ConcurrentHashMap<>();

    /**
     * @param unreadableEntries the number of entries that are missing in the list
     * @param when              the time when the entries were read
     */
    RoleSnapshot(Collection<AccessEntry> entries, int unreadableEntries, Instant when) {
        this.entriesByPrincipal = entries.stream().collect(Collectors.groupingBy(AccessEntry::getPrincipal));
        this.entriesByRole = entries.stream().collect(Collectors.groupingBy(AccessEntry::getRole));
        this.unreadableEntries = unreadableEntries;
        this.when = when;
    }

    Map<String, List<AccessEntry>> getEntriesByPrincipal() {
        return entriesByPrincipal;
    }

    Map<String, List<AccessEntry>> getEntriesByRole() {
        return entriesByRole;
    }

    int getUnreadableEntries() {
        return unreadableEntries;
    }

    Instant getWhen() {
        return when;
    }

    Map<String, Set<RoleReview.Member>> getMembersByGroup() {
        return membersByGroup;
    }

    Map<List<String>, List<String>> getGroupPathsByName() {
        return groupPathsByName;
    }
}
