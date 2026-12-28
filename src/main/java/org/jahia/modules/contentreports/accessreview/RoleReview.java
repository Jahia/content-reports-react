package org.jahia.modules.contentreports.accessreview;

import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.contentreports.accessreview.RoleHolder.Kind;
import org.jahia.services.usermanager.JahiaGroupManagerService;
import org.jahia.services.usermanager.JahiaUserManagerService;

import javax.jcr.RepositoryException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Answers two questions of an access review: which roles a user has, and who has a role.
 *
 * <p>The names of the entries are matched like org.jahia.utils.security.AccessManagerUtils does: on a site, a
 * name means the user or the group of the site, and the global one. The review lists the entries as they
 * are. It does not compute the rights on each page, where an entry of a parent can be stopped.
 *
 * <p>Two directories can have a user with the same name. Jahia gives both the role of an entry with this name:
 * the roles of a user show it, but the holders of a role name the user that Jahia finds first.
 *
 * <p>The review of one site has the entries on the nodes of this site only. What somebody gets from a node above
 * the site, and the full administrators, are in the review of the server.
 */
public final class RoleReview {

    /**
     * Not a role of Jahia: the members of the group administrators have all the rights, and no access control
     * entry says so. The character # cannot be confused with the name of a role.
     */
    public static final String FULL_ADMINISTRATOR = "#full-administrator";

    private static final String ROLE_OWNER = "owner";
    private static final String ROOT_PATH = "/";
    private static final String USER_PREFIX = "u:";
    private static final String GROUP_PREFIX = "g:";
    private static final String GROUPS_ROOT = "/groups/";
    private static final String ADMINISTRATORS_PATH = GROUPS_ROOT + JahiaGroupManagerService.ADMINISTRATORS_GROUPNAME;
    /** The users who have an editing or administration role on any site. Jahia adds entries for this group to each site. */
    private static final String PRIVILEGED_PATH = GROUPS_ROOT + JahiaGroupManagerService.PRIVILEGED_GROUPNAME;
    private static final Pattern PRINCIPAL_PATH = Pattern.compile("^(?:/sites/([^/]+))?/(users|groups)/(?:.*/)?([^/]+)$");

    private static final Pattern SITE_USERS_PATH = Pattern.compile("^/sites/[^/]+/groups/" + JahiaGroupManagerService.SITE_USERS_GROUPNAME + "$");
    private static final Pattern HOME_PATH = Pattern.compile("^(?:/sites/[^/]+)?/users/");

    /** The home folder itself: Jahia spreads the users over folders with names of two letters. */
    private static final Pattern GLOBAL_HOME_PATH = Pattern.compile("^/users/(?:[a-z]{2}/)*([^/]+)$");

    private final PrincipalDirectory directory;
    private final RoleSnapshot snapshot;
    private final AccessEntry fullAdministrator;
    private final SortedSet<String> unreadableGroups = new TreeSet<>();
    private final SortedSet<String> missingPrincipals = new TreeSet<>();

    RoleReview(RoleSnapshot snapshot, PrincipalDirectory directory) {
        this.snapshot = snapshot;
        this.directory = directory;
        this.fullAdministrator = new AccessEntry(ROOT_PATH, GROUP_PREFIX + JahiaGroupManagerService.ADMINISTRATORS_GROUPNAME,
                true, FULL_ADMINISTRATOR, new LinkedHashSet<>(Arrays.asList("default", "live")));
    }

    /**
     * @return the time when the entries were read
     */
    public Instant getWhen() {
        return snapshot.getWhen();
    }

    RoleSnapshot getSnapshot() {
        return snapshot;
    }

    /**
     * @return true when the path is the path of a user that Jahia finds. In the review of a site, a user of another
     * site needs a role on this site, for example through a global group
     */
    public boolean isUser(String path) throws RepositoryException {
        final Matcher matcher = PRINCIPAL_PATH.matcher(StringUtils.defaultString(path));
        return matcher.matches() && "users".equals(matcher.group(2)) && directory.isUser(path)
                && (!isOfOtherSite(matcher.group(1)) || getUsersWithARole().contains(path));
    }

    private boolean isOfOtherSite(String userSiteKey) {
        return userSiteKey != null && snapshot.getSiteKey().filter(key -> !key.equals(userSiteKey)).isPresent();
    }

    private boolean isOfServer() {
        return !snapshot.getSiteKey().isPresent();
    }

    /**
     * @return the number of entries that could not be read. The review is not complete when it is not 0
     */
    public int getUnreadableEntries() {
        return snapshot.getUnreadableEntries();
    }

    /**
     * @return the groups whose members could not be read, among those that the questions needed until now
     */
    public SortedSet<String> getUnreadableGroups() {
        return Collections.unmodifiableSortedSet(unreadableGroups);
    }

    /**
     * @return the names of the roles that an entry gives or refuses, and {@link #FULL_ADMINISTRATOR} for the whole server
     */
    public SortedSet<String> getRoles() {
        final SortedSet<String> roles = new TreeSet<>(snapshot.getEntriesByRole().keySet());
        if (isOfServer()) {
            roles.add(FULL_ADMINISTRATOR);
        }
        return roles;
    }

    /**
     * @return the entries that apply to the user, without the owner entries of the home folder of the user
     */
    public List<RoleGrant> getRolesOf(String userPath) {
        final Principal user = Principal.of(userPath);
        final boolean isLoggedIn = !JahiaUserManagerService.GUEST_USERPATH.equals(userPath);
        // Jahia does not look at the other groups of the visitor
        final List<String> groupPaths = isLoggedIn ? directory.getGroupsOf(userPath) : Collections.emptyList();
        return Stream.of(
                isOfServer() ? administratorGrant(userPath, groupPaths) : Stream.<RoleGrant>empty(),
                entriesOf(USER_PREFIX + user.name)
                        .filter(entry -> user.isKnownIn(entry.getSiteKey()) && !isOwnHome(entry, userPath))
                        .map(entry -> new RoleGrant(entry, null)),
                groupPaths.stream().flatMap(this::grantsOfGroup),
                entriesOf(GROUP_PREFIX + JahiaGroupManagerService.USERS_GROUPNAME)
                        .filter(entry -> isLoggedIn)
                        .map(entry -> new RoleGrant(entry, JahiaGroupManagerService.USERS_GROUPPATH)),
                entriesOf(GROUP_PREFIX + JahiaGroupManagerService.GUEST_GROUPNAME)
                        .map(entry -> new RoleGrant(entry, JahiaGroupManagerService.GUEST_GROUPPATH)),
                entriesOf(GROUP_PREFIX + JahiaGroupManagerService.SITE_USERS_GROUPNAME)
                        .filter(entry -> isLoggedIn && user.isKnownIn(entry.getSiteKey()))
                        .map(entry -> new RoleGrant(entry, siteUsersPath(entry.getSiteKey())))
        ).flatMap(grants -> grants).collect(Collectors.toList());
    }

    /**
     * @return who the entries of the role name, with the members of the groups
     */
    public List<RoleHolder> getHoldersOf(String role) throws RepositoryException {
        if (isOfServer() && FULL_ADMINISTRATOR.equals(role)) {
            return administrators();
        }
        return snapshot.getEntriesByRole().getOrDefault(role, Collections.emptyList()).stream()
                .filter(entry -> !isGlobalOwnHome(entry))
                .flatMap(entry -> entry.isForUser() ? usersOf(entry) : groupHoldersOf(entry))
                .collect(Collectors.toList());
    }

    /**
     * @return the paths of the users that an entry names, directly or through a group, with the members that
     * Jahia does not find. The groups of all users are not expanded, and an entry inside a home folder does not count
     */
    public SortedSet<String> getUsersWithARole() throws RepositoryException {
        final Collection<AccessEntry> onePerPrincipalAndSite = snapshot.getEntriesByRole().values().stream().flatMap(List::stream)
                .filter(entry -> !ROLE_OWNER.equals(entry.getRole()) || !HOME_PATH.matcher(entry.getNodePath()).find())
                .collect(Collectors.toMap(entry -> Arrays.asList(entry.getPrincipal(), entry.getSiteKey()), entry -> entry, (first, other) -> first))
                .values();
        final List<RoleHolder> holders = Stream.concat(isOfServer() ? administrators().stream() : Stream.empty(),
                onePerPrincipalAndSite.stream().flatMap(entry -> entry.isForUser() ? usersOf(entry) : groupHoldersOf(entry))).collect(Collectors.toList());
        holders.stream().filter(holder -> holder.getKind() == Kind.MISSING && !isUserPath(holder.getPath()))
                .forEach(holder -> missingPrincipals.add(holder.getPath() == null ? holder.getEntry().getPrincipal() : holder.getPath()));
        return holders.stream().map(RoleHolder::getPath).filter(RoleReview::isUserPath).collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * @return the users and the groups that Jahia does not find, among those that {@link #getUsersWithARole()} needed:
     * the names of the entries, such as <code>g:editors</code>, and the paths of groups in other groups. The members
     * of such a group are unknown
     */
    public SortedSet<String> getMissingPrincipals() {
        return Collections.unmodifiableSortedSet(missingPrincipals);
    }

    private static boolean isUserPath(String path) {
        return path != null && HOME_PATH.matcher(path).find();
    }

    private Stream<RoleGrant> administratorGrant(String userPath, List<String> groupPaths) {
        if (groupPaths.contains(ADMINISTRATORS_PATH)) {
            return Stream.of(new RoleGrant(fullAdministrator, ADMINISTRATORS_PATH));
        }
        // Jahia compares the name only
        return Principal.of(userPath).name.equals(Principal.of(directory.getRootUserPath()).name) ? Stream.of(new RoleGrant(fullAdministrator, null)) : Stream.empty();
    }

    private Stream<RoleGrant> grantsOfGroup(String groupPath) {
        final Principal group = Principal.of(groupPath);
        // These groups have no list of members: getRolesOf matches them by name, like Jahia
        if (kindOfName(group.name).isPresent()) {
            return Stream.empty();
        }
        return entriesOf(GROUP_PREFIX + group.name)
                .filter(entry -> groupPathsOf(entry).contains(groupPath))
                .map(entry -> new RoleGrant(entry, groupPath));
    }

    private List<RoleHolder> administrators() throws RepositoryException {
        final List<RoleHolder> holders = membersOf(fullAdministrator, ADMINISTRATORS_PATH).collect(Collectors.toList());
        final Set<String> memberPaths = holders.stream().map(RoleHolder::getPath).collect(Collectors.toSet());
        final String rootPath = directory.getRootUserPath();
        // Jahia compares the name only: a user of a site or of another provider with this name has all the rights too
        final SortedSet<String> rootUsers = new TreeSet<>(directory.getUsersNamed(Principal.of(rootPath).name));
        rootUsers.add(rootPath);
        rootUsers.stream().filter(path -> !memberPaths.contains(path))
                .forEach(path -> holders.add(new RoleHolder(Kind.USER, path, fullAdministrator, null)));
        return holders;
    }

    private Stream<RoleHolder> usersOf(AccessEntry entry) {
        final List<String> paths = present(directory.findUser(entry.getPrincipalName(), entry.getSiteKey()),
                directory.findUser(entry.getPrincipalName(), null));
        if (paths.isEmpty()) {
            return Stream.of(new RoleHolder(Kind.MISSING, null, entry, null));
        }
        return paths.stream()
                .filter(path -> !isOwnHome(entry, path))
                .map(path -> new RoleHolder(Kind.USER, path, entry, null));
    }

    private Stream<RoleHolder> groupHoldersOf(AccessEntry entry) {
        final String name = entry.getPrincipalName();
        final Optional<Kind> kind = kindOfName(name);
        if (kind.isPresent()) {
            final String path = kind.get() == Kind.SITE_USERS ? siteUsersPath(entry.getSiteKey()) : GROUPS_ROOT + name;
            return Stream.of(new RoleHolder(kind.get(), path, entry, null));
        }
        final List<String> paths = entry.isForGroup() ? groupPathsOf(entry) : Collections.emptyList();
        if (paths.isEmpty()) {
            return Stream.of(new RoleHolder(Kind.MISSING, null, entry, null));
        }
        return paths.stream().flatMap(path -> membersOf(entry, path));
    }

    private Stream<RoleHolder> membersOf(AccessEntry entry, String groupPath) {
        final Set<Member> members = snapshot.getMembersByGroup().computeIfAbsent(groupPath, this::readMembers);
        members.stream().filter(member -> member.kind == Kind.UNREADABLE_GROUP).forEach(member -> unreadableGroups.add(member.path));
        return members.stream().map(member -> new RoleHolder(member.kind, member.path, entry, groupPath));
    }

    private Set<Member> readMembers(String groupPath) {
        final Set<Member> members = new LinkedHashSet<>();
        final Set<String> visited = new LinkedHashSet<>();
        final Set<String> missing = new LinkedHashSet<>();
        final Deque<String> groups = new ArrayDeque<>(Collections.singleton(groupPath));
        // A loop and not a recursion: groups can be nested very deep
        while (!groups.isEmpty()) {
            collectMembers(groups.remove(), visited, missing, members, groups);
        }
        return members.isEmpty() ? Collections.singleton(new Member(Kind.EMPTY_GROUP, groupPath)) : members;
    }

    /**
     * Two groups can contain each other, so this visits a group once.
     *
     * @param missing the members with a broken reference. Another group can have a good reference to the same path
     * @param groups receives the groups that are members of this group
     */
    private void collectMembers(String groupPath, Set<String> visited, Set<String> missing, Set<Member> members, Deque<String> groups) {
        if (!visited.add(groupPath)) {
            return;
        }
        if (!isOfServer() && PRIVILEGED_PATH.equals(groupPath)) {
            // Its members are the users of the other sites too
            members.add(new Member(Kind.ALL_PRIVILEGED, groupPath));
            return;
        }
        final PrincipalDirectory.Members found = directory.getMembersOf(groupPath);
        if (!found.isComplete()) {
            members.add(new Member(Kind.UNREADABLE_GROUP, groupPath));
        }
        found.getMissing().stream().filter(missing::add).forEach(path -> members.add(new Member(Kind.MISSING, path)));
        for (String path : found.getPaths()) {
            final Optional<Kind> kind = kindOfPath(path);
            if (kind.isPresent()) {
                members.add(new Member(kind.get(), path));
            } else if (!PRINCIPAL_PATH.matcher(path).matches()) {
                // Not a user and not a group: the review cannot say who gets the role
                members.add(new Member(Kind.UNREADABLE_GROUP, groupPath));
            } else if (Principal.of(path).isGroup) {
                groups.add(path);
            } else if (visited.add(path)) {
                members.add(new Member(Kind.USER, path));
            }
        }
    }

    private Stream<AccessEntry> entriesOf(String principal) {
        return snapshot.getEntriesByPrincipal().getOrDefault(principal, Collections.emptyList()).stream();
    }

    private List<String> groupPathsOf(AccessEntry entry) {
        final String name = entry.getPrincipalName();
        return snapshot.getGroupPathsByName().computeIfAbsent(Arrays.asList(name, entry.getSiteKey()), key ->
                present(directory.findGroup(name, entry.getSiteKey()), directory.findGroup(name, null)));
    }

    /** An external directory can have a group with one of these names: such a group has a list of members. */
    private static Optional<Kind> kindOfPath(String groupPath) {
        final boolean isBuiltIn = JahiaGroupManagerService.USERS_GROUPPATH.equals(groupPath)
                || JahiaGroupManagerService.GUEST_GROUPPATH.equals(groupPath) || SITE_USERS_PATH.matcher(groupPath).matches();
        return isBuiltIn ? kindOfName(Principal.of(groupPath).name) : Optional.empty();
    }

    private static Optional<Kind> kindOfName(String groupName) {
        switch (groupName) {
            case JahiaGroupManagerService.GUEST_GROUPNAME:
                return Optional.of(Kind.VISITORS);
            case JahiaGroupManagerService.USERS_GROUPNAME:
                return Optional.of(Kind.ALL_USERS);
            case JahiaGroupManagerService.SITE_USERS_GROUPNAME:
                return Optional.of(Kind.SITE_USERS);
            default:
                return Optional.empty();
        }
    }

    /** Jahia makes each user the owner of the home folder: thousands of entries that a review does not need. */
    private static boolean isOwnHome(AccessEntry entry, String userPath) {
        return ROLE_OWNER.equals(entry.getRole())
                && (entry.getNodePath().equals(userPath) || entry.getNodePath().startsWith(userPath + "/"));
    }

    /**
     * The same for a global user, without a search for the user: a server with 50,000 users has 50,000 of these
     * entries. Such a user is the only one with this name that Jahia finds outside the sites.
     */
    private static boolean isGlobalOwnHome(AccessEntry entry) {
        final Matcher matcher = GLOBAL_HOME_PATH.matcher(entry.getNodePath());
        return ROLE_OWNER.equals(entry.getRole()) && entry.isForUser() && matcher.matches() && matcher.group(1).equals(entry.getPrincipalName());
    }

    private static String siteUsersPath(String siteKey) {
        return AccessEntry.SITES_ROOT + siteKey + GROUPS_ROOT + JahiaGroupManagerService.SITE_USERS_GROUPNAME;
    }

    @SafeVarargs
    private static List<String> present(Optional<String>... paths) {
        return Stream.of(paths).filter(Optional::isPresent).map(Optional::get).distinct().collect(Collectors.toList());
    }

    /** One line for each user, and for each group that has no list of members. */
    static final class Member {
        private final Kind kind;
        private final String path;

        private Member(Kind kind, String path) {
            this.kind = kind;
            this.path = path;
        }
    }

    /** The parts of the path of a user or of a group. */
    private static final class Principal {
        private final String siteKey;
        private final boolean isGroup;
        private final String name;

        private Principal(String siteKey, boolean isGroup, String name) {
            this.siteKey = siteKey;
            this.isGroup = isGroup;
            this.name = name;
        }

        private static Principal of(String path) {
            final Matcher matcher = PRINCIPAL_PATH.matcher(StringUtils.defaultString(path));
            if (!matcher.matches()) {
                throw new IllegalArgumentException("Not the path of a user or of a group: " + path);
            }
            return new Principal(matcher.group(1), "groups".equals(matcher.group(2)), matcher.group(3));
        }

        /** A global user or group is known on every site, the one of a site on this site only. */
        private boolean isKnownIn(String entrySiteKey) {
            return siteKey == null || siteKey.equals(entrySiteKey);
        }
    }
}
