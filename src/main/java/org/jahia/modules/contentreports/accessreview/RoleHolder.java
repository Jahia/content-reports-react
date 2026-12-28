package org.jahia.modules.contentreports.accessreview;

import java.util.Optional;

/**
 * Who has a role because of one entry.
 */
public final class RoleHolder {

    /** A holder is one user, a group that is shown as a group, or a principal that is gone. */
    public enum Kind {
        USER,
        /** Everybody, with the visitors who are not logged in. */
        VISITORS,
        /** Every user who is logged in. */
        ALL_USERS,
        /** Every global user, and every user of the site. */
        SITE_USERS,
        /** In the review of a site: every user of the server who has an editing or administration role. */
        ALL_PRIVILEGED,
        /** The group gives the role to nobody now, and to each user that somebody adds later. */
        EMPTY_GROUP,
        /** Nobody can tell who has the role through this group: the review is not complete. */
        UNREADABLE_GROUP,
        /** The entry names a user or a group that does not exist. */
        MISSING
    }

    private final Kind kind;
    private final String path;
    private final AccessEntry entry;
    private final String groupPath;

    RoleHolder(Kind kind, String path, AccessEntry entry, String groupPath) {
        this.kind = kind;
        this.path = path;
        this.entry = entry;
        this.groupPath = groupPath;
    }

    public Kind getKind() {
        return kind;
    }

    /**
     * @return the path of the user or of the group, or null when an entry names a user or a group that does not exist
     */
    public String getPath() {
        return path;
    }

    public AccessEntry getEntry() {
        return entry;
    }

    /**
     * @return the group that the entry names, or empty when the entry names the holder itself
     */
    public Optional<String> getGroupPath() {
        return Optional.ofNullable(groupPath);
    }
}
