package org.jahia.modules.contentreports.accessreview;

import java.util.List;
import java.util.Optional;

/**
 * The users and the groups of the server, with those of the external providers.
 */
public interface PrincipalDirectory {

    /**
     * @param siteKey the site of the user, or null for a global user
     * @return the path of the user, or empty when there is none
     */
    Optional<String> findUser(String name, String siteKey);

    /**
     * @param siteKey the site of the group, or null for a global group
     * @return the path of the group, or empty when there is none
     */
    Optional<String> findGroup(String name, String siteKey);

    /**
     * @return true when there is a user with this path
     */
    boolean isUser(String userPath);

    /**
     * @return the paths of the groups of the user, with the groups that contain these groups
     */
    List<String> getGroupsOf(String userPath);

    /**
     * @return the paths of the users and of the groups that are directly in the group, or empty when they
     * cannot be read
     */
    Optional<List<String>> getMembersOf(String groupPath);

    String getRootUserPath();
}
