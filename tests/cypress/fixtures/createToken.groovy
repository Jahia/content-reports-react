import org.jahia.osgi.BundleUtils
import org.jahia.services.content.JCRCallback
import org.jahia.services.content.JCRTemplate
import org.jahia.services.usermanager.JahiaUserManagerService

// The token never expires. Its value is not kept: no test needs it
JCRTemplate.getInstance().doExecuteWithSystemSession({ session ->
    def tokens = BundleUtils.getOsgiService("org.jahia.modules.apitokens.TokenService", null)
    def owner = JahiaUserManagerService.getInstance().lookupUser("USERNAME", session)
    tokens.tokenBuilder(owner.path, "TOKENNAME", session).setActive(true).create()
    session.save()
    null
} as JCRCallback)
