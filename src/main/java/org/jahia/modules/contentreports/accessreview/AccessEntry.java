package org.jahia.modules.contentreports.accessreview;

import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * One role that an access control entry gives, or refuses, to a user or a group on a node.
 */
public final class AccessEntry {

    private static final String USER_PREFIX = "u:";
    private static final String GROUP_PREFIX = "g:";
    static final String SITES_ROOT = "/sites/";
    private static final String SYSTEM_SITE = "systemsite";

    private final String nodePath;
    private final String principal;
    private final boolean granted;
    private final String role;
    private final Set<String> workspaces;

    /**
     * @param principal  the user or the group as Jahia stores it: <code>u:name</code> or <code>g:name</code>
     * @param workspaces the workspaces that have the entry. A change that is not published is in one only
     */
    public AccessEntry(String nodePath, String principal, boolean granted, String role, Set<String> workspaces) {
        this.nodePath = nodePath;
        this.principal = principal;
        this.granted = granted;
        this.role = role;
        this.workspaces = Collections.unmodifiableSet(new TreeSet<>(workspaces));
    }

    public String getNodePath() {
        return nodePath;
    }

    public String getPrincipal() {
        return principal;
    }

    public boolean isGranted() {
        return granted;
    }

    /**
     * @return GRANT or DENY, the words of Jahia
     */
    public String getAccess() {
        return granted ? "GRANT" : "DENY";
    }

    public String getRole() {
        return role;
    }

    public Set<String> getWorkspaces() {
        return workspaces;
    }

    boolean isForUser() {
        return principal.startsWith(USER_PREFIX);
    }

    boolean isForGroup() {
        return principal.startsWith(GROUP_PREFIX);
    }

    String getPrincipalName() {
        return principal.substring(USER_PREFIX.length());
    }

    /** Jahia looks up the names of a node outside the sites in the system site. */
    String getSiteKey() {
        return siteKeyOf(nodePath);
    }

    /** A node outside the sites is on no site, not on the system site. */
    static boolean isOnSite(String path, String siteKey) {
        return (path + "/").startsWith(SITES_ROOT + siteKey + "/");
    }

    static String siteKeyOf(String path) {
        return path.startsWith(SITES_ROOT) ? StringUtils.substringBefore(path.substring(SITES_ROOT.length()), "/") : SYSTEM_SITE;
    }
}
