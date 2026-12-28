package org.jahia.modules.contentreports.accessreview;

import org.jahia.modules.contentreports.util.Csv;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Writes the views of the access review as CSV, with all their lines.
 */
public final class AccessReviewCsv {

    private static final String SEPARATOR = " ";

    private AccessReviewCsv() {
    }

    public static String ofGrants(List<RoleGrant> grants) {
        return write(Arrays.asList("role", "access", "node", "group", "workspaces"), grants, grant -> Arrays.asList(
                grant.getEntry().getRole(), grant.getEntry().getAccess(), grant.getEntry().getNodePath(),
                grant.getGroupPath().orElse(null), join(grant.getEntry().getWorkspaces())));
    }

    public static String ofHolders(List<RoleHolder> holders) {
        return write(Arrays.asList("holder", "path", "access", "node", "named by the entry", "group", "workspaces"), holders, holder -> Arrays.asList(
                holder.getKind().name(), holder.getPath(), holder.getEntry().getAccess(), holder.getEntry().getNodePath(),
                holder.getEntry().getPrincipal(), holder.getGroupPath().orElse(null), join(holder.getEntry().getWorkspaces())));
    }

    /**
     * @param missingUsers   the users that Jahia does not find. A file without them would look complete
     * @param recordingSince the start of the recording of the logins, or null when it never started
     */
    public static String ofAccounts(List<Account> accounts, List<String> missingUsers, Instant recordingSince, Instant now, Duration limit) {
        return write(Arrays.asList("user", "use", "last login", "created", "locked", "external", "active API tokens"), accounts, account -> Arrays.asList(
                account.getPath(), account.getUse(recordingSince, now, limit).name(), text(account.getLastLogin()), text(account.getCreated()),
                String.valueOf(account.isLocked()), String.valueOf(account.isExternal()), String.valueOf(account.getActiveTokens())))
                + missingUsers.stream().map(path -> Csv.row(Arrays.asList(path, "NOT_FOUND", null, null, null, null, null))).collect(Collectors.joining());
    }

    public static String ofTokens(List<ApiToken> tokens, Instant now, Duration maxAge) {
        return write(Arrays.asList("owner", "name", "state", "to review", "created", "expires", "scopes", "owner locked"), tokens, token -> Arrays.asList(
                token.getOwnerPath(), token.getName(), token.getState(now).name(),
                join(token.getIssues(now, maxAge).stream().map(Enum::name).collect(Collectors.toList())),
                token.getCreated().toString(), text(token.getExpiration()), join(token.getScopes()), String.valueOf(token.isOwnerLocked())));
    }

    private static <T> String write(List<String> headers, List<T> lines, Function<T, List<String>> cells) {
        return Csv.row(headers) + lines.stream().map(line -> Csv.row(cells.apply(line))).collect(Collectors.joining());
    }

    private static String text(Optional<Instant> when) {
        return when.map(Instant::toString).orElse(null);
    }

    private static String join(Collection<String> values) {
        return String.join(SEPARATOR, values);
    }
}
