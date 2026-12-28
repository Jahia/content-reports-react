package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.decorator.JCRGroupNode;
import org.jahia.services.usermanager.JahiaGroupManagerService;
import org.jahia.services.usermanager.JahiaUserManagerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Asks the services that Jahia uses to check the rights, so that both give the same answer.
 */
class JahiaPrincipalDirectory implements PrincipalDirectory {

    private static final Logger LOGGER = LoggerFactory.getLogger(JahiaPrincipalDirectory.class);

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
        return users.lookupUserByPath(userPath, session) != null;
    }

    @Override
    public List<String> getGroupsOf(String userPath) {
        return groups.getMembershipByPath(userPath).stream().distinct().collect(Collectors.toList());
    }

    @Override
    public Optional<List<String>> getMembersOf(String groupPath) {
        final JCRGroupNode group = groups.lookupGroupByPath(groupPath, session);
        if (group == null) {
            LOGGER.warn("Access review: the group {} cannot be read", groupPath);
            return Optional.empty();
        }
        try {
            return Optional.of(group.getMembers().stream().map(JCRNodeWrapper::getPath).collect(Collectors.toList()));
        } catch (RuntimeException e) {
            // Jahia wraps the error of one member. One broken group must not stop the review
            LOGGER.warn("Access review: the members of the group {} cannot be read", groupPath, e);
            return Optional.empty();
        }
    }

    @Override
    public String getRootUserPath() {
        return users.lookupRootUser().getPath();
    }
}
