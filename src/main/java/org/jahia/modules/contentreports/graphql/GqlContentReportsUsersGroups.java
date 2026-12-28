package org.jahia.modules.contentreports.graphql;

import graphql.annotations.annotationTypes.GraphQLDescription;
import graphql.annotations.annotationTypes.GraphQLField;
import graphql.annotations.annotationTypes.GraphQLName;
import graphql.annotations.annotationTypes.GraphQLNonNull;
import org.jahia.api.Constants;
import org.jahia.modules.contentreports.service.ReportUsersAndGroupsFiles;
import org.jahia.modules.contentreports.service.ReportUsersAndGroupsGenerator;
import org.jahia.modules.contentreports.service.ReportUsersAndGroupsService;
import org.jahia.modules.contentreports.util.LogText;
import org.jahia.modules.graphql.provider.dxm.BaseGqlClientException;
import org.jahia.osgi.BundleUtils;
import org.jahia.services.content.JCRSessionFactory;
import org.jahia.services.content.nodetypes.ExtendedNodeType;
import org.jahia.services.content.nodetypes.ExtendedPropertyDefinition;
import org.jahia.services.content.nodetypes.NodeTypeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.RepositoryException;
import javax.jcr.nodetype.NoSuchNodeTypeException;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@GraphQLName("ContentReportsUsersGroups")
@GraphQLDescription("Users and groups report administration")
public class GqlContentReportsUsersGroups {

    private static final Logger LOGGER = LoggerFactory.getLogger(GqlContentReportsUsersGroups.class);

    @GraphQLField
    @GraphQLName("userProperties")
    @GraphQLDescription("Returns all property names defined on the jnt:user node type, sorted alphabetically")
    public List<String> getUserProperties() {
        try {
            final ExtendedNodeType userType = NodeTypeRegistry.getInstance().getNodeType("jnt:user");
            return Arrays.stream(userType.getPropertyDefinitions())
                    .map(ExtendedPropertyDefinition::getName)
                    .filter(name -> !name.startsWith("jcr:"))
                    .filter(name -> !name.startsWith("nt:"))
                    .filter(name -> !name.startsWith("rep:"))
                    .filter(name -> !name.equals("j:password"))
                    .filter(name -> !name.equals("*"))
                    .distinct()
                    .sorted()
                    .collect(Collectors.toList());
        } catch (NoSuchNodeTypeException e) {
            LOGGER.error("jnt:user node type not found", e);
            return Collections.emptyList();
        }
    }

    @GraphQLField
    @GraphQLName("isGenerating")
    @GraphQLDescription("Returns true if a users and groups report is currently being generated")
    public Boolean getIsGenerating() {
        final ReportUsersAndGroupsService service = BundleUtils.getOsgiService(ReportUsersAndGroupsService.class, null);
        return service != null && service.isGenerating();
    }

    @GraphQLField
    @GraphQLName("files")
    @GraphQLDescription("Lists generated users and groups report CSV files under the given JCR root path, sorted by creation date descending")
    public List<GqlContentReportsUsersGroupsReportFile> getFiles(
            @GraphQLName("csvRootPath") @GraphQLNonNull final String csvRootPath) {
        final String rootPath = ReportUsersAndGroupsGenerator.normalizeRootPath(csvRootPath);
        try {
            return ReportUsersAndGroupsFiles.list(rootPath).stream()
                    .map(file -> new GqlContentReportsUsersGroupsReportFile(
                            file.getPath(),
                            "/files/" + Constants.EDIT_WORKSPACE + file.getPath(),
                            DateTimeFormatter.ISO_INSTANT.format(file.getCreated())))
                    .collect(Collectors.toList());
        } catch (RepositoryException e) {
            LOGGER.error("Error listing users and groups reports at {}", LogText.of(rootPath), e);
            throw new BaseGqlClientException("The reports cannot be listed: see the log of the server", null, Collections.emptyMap());
        }
    }

    @GraphQLField
    @GraphQLName("fileContent")
    @GraphQLDescription("The CSV text of a generated users and groups report, or null when the path is not such a report")
    public String getFileContent(@GraphQLName("path") @GraphQLNonNull final String path) {
        try {
            final String content = ReportUsersAndGroupsFiles.read(path).orElse(null);
            final String loggedPath = LogText.of(path);
            LOGGER.info("Users and groups report {} read by {}: {}", loggedPath,
                    JCRSessionFactory.getInstance().getCurrentUser().getUsername(), content == null ? "not a report" : "ok");
            return content;
        } catch (RepositoryException e) {
            LOGGER.error("Error reading the users and groups report {}", LogText.of(path), e);
            throw new BaseGqlClientException("The report cannot be read: see the log of the server", null, Collections.emptyMap());
        }
    }

    @GraphQLName("ContentReportsUsersGroupsReportFile")
    @GraphQLDescription("A generated users and groups report CSV file")
    public static class GqlContentReportsUsersGroupsReportFile {

        private final String path;
        private final String downloadUrl;
        private final String createdAt;

        public GqlContentReportsUsersGroupsReportFile(String path, String downloadUrl, String createdAt) {
            this.path = path;
            this.downloadUrl = downloadUrl;
            this.createdAt = createdAt;
        }

        @GraphQLField
        @GraphQLName("path")
        @GraphQLDescription("JCR path of the report file")
        public String getPath() {
            return path;
        }

        @GraphQLField
        @GraphQLName("downloadUrl")
        @GraphQLDescription("URL of the file in the repository. Only a server administrator can open it: use fileContent")
        public String getDownloadUrl() {
            return downloadUrl;
        }

        @GraphQLField
        @GraphQLName("createdAt")
        @GraphQLDescription("ISO-8601 creation timestamp")
        public String getCreatedAt() {
            return createdAt;
        }
    }
}
