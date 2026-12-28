package org.jahia.modules.contentreports.graphql;

import graphql.annotations.annotationTypes.GraphQLDescription;
import graphql.annotations.annotationTypes.GraphQLField;
import graphql.annotations.annotationTypes.GraphQLName;
import graphql.annotations.annotationTypes.GraphQLNonNull;
import graphql.annotations.annotationTypes.GraphQLTypeExtension;
import org.jahia.modules.graphql.provider.dxm.admin.GqlAdminQuery;
import org.jahia.modules.graphql.provider.dxm.security.GraphQLRequiresPermission;

import javax.jcr.RepositoryException;

@GraphQLTypeExtension(GqlAdminQuery.class)
@GraphQLDescription("Content report GraphQL entry point for admin tooling")
public class ContentReportsQueryExtension {

    @GraphQLField
    @GraphQLDescription("Access content reports for a given site")
    public static GqlContentReports contentReports(@GraphQLName("siteKey") @GraphQLNonNull String siteKey,
                                                   @GraphQLName("language") @GraphQLDescription("Language/locale to use (e.g. en, en-US)") String language)
            throws RepositoryException {
        return new GqlContentReports(siteKey, language);
    }

    @GraphQLField
    @GraphQLName("contentReportsUsersGroups")
    @GraphQLDescription("Access users and groups report administration")
    // The report lists the users of the platform: server-level user administration only
    @GraphQLRequiresPermission("adminUsers")
    public static GqlContentReportsUsersGroups contentReportsUsersGroups() {
        return new GqlContentReportsUsersGroups();
    }

    @GraphQLField
    @GraphQLName("contentReportsAccessReview")
    @GraphQLDescription("Who has which role, the accounts that nobody uses, and the personal API tokens")
    // It shows the rights of all users, administrators included: more than the users and groups report
    @GraphQLRequiresPermission("admin")
    public static GqlAccessReview contentReportsAccessReview(
            @GraphQLName("refresh") @GraphQLDescription("True to read the data now. By default, the data can be one minute old") Boolean refresh,
            @GraphQLName("siteKey") @GraphQLDescription("The site to review: the roles given on its nodes, its accounts and those with a role on it. By default, the whole server") String siteKey) {
        return GqlAccessReview.create(Boolean.TRUE.equals(refresh), siteKey);
    }
}
