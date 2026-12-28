// Each view gives one page, or all its lines as CSV: both with the same filters
const viewQuery = ({name, parameters, field, rows, more = ''}) => `
    query ${name}(${parameters}$offset: Int, $limit: Int, $refresh: Boolean, $withCsv: Boolean!) {
        admin {
            contentReportsAccessReview(refresh: $refresh) {
                view: ${field} {
                    total
                    readAt
                    gaps {
                        complete
                        unreadableEntries
                        unreadableTokens
                        lostLogin
                        unreadableGroups
                    }
                    ${more}
                    rows @skip(if: $withCsv) {
                        ${rows}
                    }
                    csv @include(if: $withCsv)
                }
            }
        }
    }
`;

export const ACCESS_REVIEW_SETTINGS_QUERY = `
    query ContentReportsAccessReviewSettings {
        admin {
            contentReportsAccessReview {
                unusedAfterDays
                tokenMaxAgeDays
                roles
            }
        }
    }
`;

export const ACCESS_REVIEW_USERS_QUERY = `
    query ContentReportsAccessReviewUsers($search: String!, $refresh: Boolean) {
        admin {
            contentReportsAccessReview(refresh: $refresh) {
                users(search: $search)
            }
        }
    }
`;

export const ACCESS_REVIEW_USER_QUERY = viewQuery({
    name: 'ContentReportsAccessReviewUser',
    parameters: '$userPath: String!, ',
    field: 'rolesOfUser(userPath: $userPath, offset: $offset, limit: $limit)',
    rows: 'role access nodePath groupPath workspaces'
});

export const ACCESS_REVIEW_ROLE_QUERY = viewQuery({
    name: 'ContentReportsAccessReviewRole',
    parameters: '$role: String!, ',
    field: 'holdersOfRole(role: $role, offset: $offset, limit: $limit)',
    rows: 'kind path principal access nodePath groupPath workspaces'
});

export const ACCESS_REVIEW_TOKENS_QUERY = viewQuery({
    name: 'ContentReportsAccessReviewTokens',
    parameters: '$days: Int, $onlyToReview: Boolean, ',
    field: 'apiTokens(maxAgeDays: $days, onlyToReview: $onlyToReview, offset: $offset, limit: $limit)',
    rows: 'ownerPath name state issues created expiration scopes'
});

export const ACCESS_REVIEW_ACCOUNTS_QUERY = viewQuery({
    name: 'ContentReportsAccessReviewAccounts',
    parameters: '$days: Int, $onlyUnused: Boolean, ',
    field: 'accounts(unusedAfterDays: $days, onlyUnused: $onlyUnused, offset: $offset, limit: $limit)',
    rows: 'path use lastLogin created locked external activeTokens',
    more: 'recordingSince missingUsers'
});
