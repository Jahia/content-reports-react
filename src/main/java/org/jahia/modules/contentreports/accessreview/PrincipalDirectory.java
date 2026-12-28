package org.jahia.modules.contentreports.accessreview;

import javax.jcr.RepositoryException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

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
     * @return the users and the groups that are directly in the group
     */
    Members getMembersOf(String groupPath);

    String getRootUserPath();

    /**
     * @return the paths of all the users with this name: global, of each site and of each provider
     */
    Set<String> getUsersNamed(String name) throws RepositoryException;

    /** What is known about the members of a group. */
    final class Members {
        private final List<String> paths;
        private final List<String> missing;
        private final boolean complete;

        public Members(List<String> paths, List<String> missing, boolean complete) {
            this.paths = Collections.unmodifiableList(new ArrayList<>(paths));
            this.missing = Collections.unmodifiableList(new ArrayList<>(missing));
            this.complete = complete;
        }

        public List<String> getPaths() {
            return paths;
        }

        /**
         * @return the paths of the members that Jahia does not find: deleted, or in a directory that does not answer
         */
        public List<String> getMissing() {
            return missing;
        }

        /**
         * @return false when the group, or one of its members, could not be read
         */
        public boolean isComplete() {
            return complete;
        }
    }
}
