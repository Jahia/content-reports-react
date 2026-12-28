import org.jahia.services.content.JCRCallback
import org.jahia.services.content.JCRTemplate

// An external entry without a source: Jahia creates none, but applies it
JCRTemplate.getInstance().doExecuteWithSystemSession({ session ->
    def entry = session.getNode("/sites/SITEKEY/j:acl").addNode("REFhandmade_USERNAME", "jnt:externalAce")
    entry.setProperty("j:aceType", "GRANT")
    entry.setProperty("j:principal", "u:USERNAME")
    entry.setProperty("j:roles", ["editor"] as String[])
    entry.setProperty("j:externalPermissionsName", "handmade-access")
    entry.setProperty("j:protected", true)
    session.save()
    null
} as JCRCallback)
