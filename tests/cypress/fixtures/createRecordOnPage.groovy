import org.jahia.services.content.JCRCallback
import org.jahia.services.content.JCRTemplate

// A node with the type of a login, but on a page: only the folder of the history has logins
JCRTemplate.getInstance().doExecuteWithSystemSession({ session ->
    def record = session.getNode("/sites/SITEKEY/home").addNode("record", "crnt:loginRecord")
    record.setProperty("userPath", "USERPATH")
    record.setProperty("lastLogin", Calendar.getInstance())
    session.save()
    null
} as JCRCallback)
