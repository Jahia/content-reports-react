package org.jahia.modules.contentreports.accessreview;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * The entries of the server at one time, and the groups that the reviews of these entries have read. The pages
 * of a table share it: a group with many members is read once. Several threads can use it. A snapshot can hold
 * the entries of one site only.
 */
class RoleSnapshot {

    private final String siteKey;
    private final Map<String, List<AccessEntry>> entriesByPrincipal;
    private final Map<String, List<AccessEntry>> entriesByRole;
    private final List<String> unreadableEntries;
    private final Instant when;
    private final Map<String, Set<RoleReview.Member>> membersByGroup;
    /** Shared by the sites: the review of a site leaves some groups unexpanded. */
    private final Map<String, Set<RoleReview.Member>> siteMembersByGroup;
    private final Map<List<String>, List<String>> groupPathsByName;

    /**
     * @param unreadableEntries the paths of the entries that are missing in the list, empty when a path is unknown
     * @param when              the time when the entries were read
     */
    RoleSnapshot(Collection<AccessEntry> entries, List<String> unreadableEntries, Instant when) {
        this(null, entries, unreadableEntries, when, new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>());
    }

    private RoleSnapshot(String siteKey, Collection<AccessEntry> entries, List<String> unreadableEntries, Instant when,
                         Map<String, Set<RoleReview.Member>> membersByGroup, Map<String, Set<RoleReview.Member>> siteMembersByGroup,
                         Map<List<String>, List<String>> groupPathsByName) {
        this.siteKey = siteKey;
        this.membersByGroup = membersByGroup;
        this.siteMembersByGroup = siteMembersByGroup;
        this.groupPathsByName = groupPathsByName;
        this.entriesByPrincipal = entries.stream().collect(Collectors.groupingBy(AccessEntry::getPrincipal));
        this.entriesByRole = entries.stream().collect(Collectors.groupingBy(AccessEntry::getRole));
        this.unreadableEntries = unreadableEntries;
        this.when = when;
    }

    /**
     * @return the entries on the nodes of the site. The groups that are already read are shared. An entry without a
     * known path can be on the site, so it counts as unreadable
     */
    RoleSnapshot ofSite(String key) {
        return new RoleSnapshot(key,
                entriesByRole.values().stream().flatMap(List::stream)
                        .filter(entry -> AccessEntry.isOnSite(entry.getNodePath(), key)).collect(Collectors.toList()),
                unreadableEntries.stream().filter(path -> path.isEmpty() || AccessEntry.isOnSite(path, key)).collect(Collectors.toList()),
                when, siteMembersByGroup, siteMembersByGroup, groupPathsByName);
    }

    /**
     * @return the site of the entries, or empty when they are the ones of the whole server
     */
    Optional<String> getSiteKey() {
        return Optional.ofNullable(siteKey);
    }

    Map<String, List<AccessEntry>> getEntriesByPrincipal() {
        return entriesByPrincipal;
    }

    Map<String, List<AccessEntry>> getEntriesByRole() {
        return entriesByRole;
    }

    int getUnreadableEntries() {
        return unreadableEntries.size();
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
