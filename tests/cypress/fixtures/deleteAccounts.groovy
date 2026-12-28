import org.jahia.services.content.JCRCallback
import org.jahia.services.content.JCRTemplate
import org.jahia.services.usermanager.JahiaUserManagerService

JCRTemplate.getInstance().doExecuteWithSystemSession({ session ->
    def users = JahiaUserManagerService.getInstance()
    (1..NUMBER).each {
        def user = users.lookupUser("PREFIX" + it, session)
        if (user != null) {
            users.deleteUser(user.path, session)
        }
    }
    session.save()
    null
} as JCRCallback)
