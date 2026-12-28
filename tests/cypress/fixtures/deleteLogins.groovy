import org.jahia.services.content.JCRCallback
import org.jahia.services.content.JCRTemplate

// The module keeps the login of a deleted user: the tests must not leave theirs
JCRTemplate.getInstance().doExecuteWithSystemSession({ session ->
    def records = session.workspace.queryManager.createQuery("SELECT * FROM [crnt:loginRecord]", "JCR-SQL2").execute().nodes
    records.findAll { it.getProperty("userPath").string.endsWith("/USERNAME") }.each { it.remove() }
    session.save()
    null
} as JCRCallback)
