package org.jahia.modules.contentreports.accessreview;

import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.contentreports.util.LogText;
import org.jahia.services.content.JCRContentUtils;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.decorator.JCRGroupNode;
import org.jahia.services.content.decorator.JCRUserNode;
import org.jahia.services.usermanager.JahiaGroupManagerService;
import org.jahia.services.usermanager.JahiaUserManagerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.NodeIterator;
import javax.jcr.RepositoryException;
import javax.jcr.query.Query;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Asks the services that Jahia uses to check the rights, so that both give the same answer.
 */
class JahiaPrincipalDirectory implements PrincipalDirectory {

    private static final Logger LOGGER = LoggerFactory.getLogger(JahiaPrincipalDirectory.class);

    private static final String MEMBERS = "j:members";
    private static final String MEMBER = "j:member";

    private final JahiaUserManagerService users = JahiaUserManagerService.getInstance();
    private final JahiaGroupManagerService groups = JahiaGroupManagerService.getInstance();
    private final JCRSessionWrapper session;

    /**
     * @param session a system session, which must stay open while the directory is used
     */
    JahiaPrincipalDirectory(JCRSessionWrapper session) {
        this.session = session;
    }

    @Override
    public Optional<String> findUser(String name, String siteKey) {
        return Optional.ofNullable(users.getUserPath(name, siteKey));
    }

    @Override
    public Optional<String> findGroup(String name, String siteKey) {
        return Optional.ofNullable(groups.getGroupPath(siteKey, name));
    }

    @Override
    public boolean isUser(String userPath) {
        final JCRUserNode user = users.lookupUserByPath(userPath, session);
        // A path such as /users/x/../root finds a user too, but the entries do not name it
        return user != null && userPath.equals(user.getPath());
    }

    @Override
    public List<String> getGroupsOf(String userPath) {
        return groups.getMembershipByPath(userPath).stream().distinct().collect(Collectors.toList());
    }

    /**
     * JCRGroupNode.getMembers gives an empty list when it cannot open the group, and no member at all when one
     * of them is broken. A review must show the other members, and say that something is missing.
     */
    @Override
    public Members getMembersOf(String groupPath) {
        final List<String> paths = new ArrayList<>();
        final List<String> missing = new ArrayList<>();
        final String groupName = LogText.of(groupPath);
        boolean isComplete = false;
        try {
            final JCRGroupNode group = groups.lookupGroupByPath(groupPath, session);
            if (group == null) {
                LOGGER.warn("Access review: the group {} cannot be read", groupName);
            } else {
                isComplete = readMembers(group.getNode(MEMBERS), paths, missing);
            }
        } catch (RepositoryException | RuntimeException e) {
            // One broken group must not stop the review
            LOGGER.warn("Access review: the members of the group {} cannot be read", groupName, e);
        }
        return new Members(paths, missing, isComplete);
    }

    @Override
    public String getRootUserPath() {
        return users.lookupRootUser().getPath();
    }

    @Override
    public Set<String> getUsersNamed(String name) throws RepositoryException {
        final Set<String> paths = new TreeSet<>();
        final NodeIterator nodes = session.getWorkspace().getQueryManager().createQuery(
                "SELECT * FROM [jnt:user] AS u WHERE u.[j:nodename] = '" + JCRContentUtils.sqlEncode(name) + "'", Query.JCR_SQL2).execute().getNodes();
        while (nodes.hasNext()) {
            paths.add(nodes.nextNode().getPath());
        }
        return paths;
    }

    /**
     * @return false when a member could not be read
     */
    private static boolean readMembers(JCRNodeWrapper folder, List<String> paths, List<String> missing) throws RepositoryException {
        boolean isComplete = true;
        final NodeIterator nodes = folder.getNodes();
        while (nodes.hasNext()) {
            final JCRNodeWrapper node = (JCRNodeWrapper) nodes.nextNode();
            if (node.isNodeType("jnt:members")) {
                isComplete &= readMembers(node, paths, missing);
            } else if (node.isNodeType("jnt:member") && node.hasProperty(MEMBER)) {
                isComplete &= readMember(node, paths, missing);
            }
        }
        return isComplete;
    }

    private static boolean readMember(JCRNodeWrapper node, List<String> paths, List<String> missing) {
        try {
            final JCRNodeWrapper member = node.getProperty(MEMBER).getValue().getNode();
            if (member == null) {
                // The place of the node in the group is the path of the member
                missing.add(StringUtils.substringAfter(node.getPath(), "/" + MEMBERS));
            } else {
                paths.add(member.getPath());
            }
            return true;
        } catch (RepositoryException | RuntimeException e) {
            LOGGER.warn("Access review: the member {} of a group cannot be read", LogText.of(node.getPath()), e);
            return false;
        }
    }
}
