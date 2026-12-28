import org.jahia.services.content.JCRCallback
import org.jahia.services.content.JCRTemplate
import org.jahia.services.usermanager.JahiaUserManagerService

// More accounts than one page of the table shows
JCRTemplate.getInstance().doExecuteWithSystemSession({ session ->
    def users = JahiaUserManagerService.getInstance()
    (1..NUMBER).each { users.createUser("PREFIX" + it, UUID.randomUUID().toString(), new Properties(), session) }
    session.save()
    null
} as JCRCallback)
