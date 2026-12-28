package org.jahia.modules.contentreports.accessreview;

import java.util.Optional;

/**
 * A role of one user, and how the user gets it.
 */
public final class RoleGrant {

    private final AccessEntry entry;
    private final String groupPath;

    RoleGrant(AccessEntry entry, String groupPath) {
        this.entry = entry;
        this.groupPath = groupPath;
    }

    public AccessEntry getEntry() {
        return entry;
    }

    /**
     * @return the group that the entry names, or empty when the entry names the user
     */
    public Optional<String> getGroupPath() {
        return Optional.ofNullable(groupPath);
    }
}
