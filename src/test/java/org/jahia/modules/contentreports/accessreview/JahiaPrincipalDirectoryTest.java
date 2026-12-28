package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRNodeIteratorWrapper;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRValueWrapper;
import org.jahia.services.content.decorator.JCRGroupNode;
import org.jahia.services.usermanager.JahiaGroupManagerService;
import org.jahia.services.usermanager.JahiaUserManagerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import javax.jcr.RepositoryException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * A group with a broken member must show its other members, and say that one is missing.
 */
class JahiaPrincipalDirectoryTest {

    private static final String EDITORS = "/groups/editors";
    private static final String BOB = "/users/bb/bob";

    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class, Mockito.RETURNS_DEEP_STUBS);
    private final JahiaGroupManagerService groups = mock(JahiaGroupManagerService.class);
    private final JCRGroupNode editors = mock(JCRGroupNode.class);
    private MockedStatic<JahiaGroupManagerService> groupManagers;
    private MockedStatic<JahiaUserManagerService> userManagers;
    private JahiaPrincipalDirectory directory;

    @BeforeEach
    void connect() {
        final JahiaUserManagerService users = mock(JahiaUserManagerService.class);
        groupManagers = mockStatic(JahiaGroupManagerService.class);
        groupManagers.when(JahiaGroupManagerService::getInstance).thenReturn(groups);
        userManagers = mockStatic(JahiaUserManagerService.class);
        userManagers.when(JahiaUserManagerService::getInstance).thenReturn(users);
        when(groups.lookupGroupByPath(EDITORS, session)).thenReturn(editors);
        directory = new JahiaPrincipalDirectory(session);
    }

    @AfterEach
    void close() {
        groupManagers.close();
        userManagers.close();
    }

    @Test
    void readsTheMembersInTheirFolders() throws RepositoryException {
        final JCRNodeWrapper inner = folder(member("/users/bb/bob", BOB));
        final JCRNodeWrapper members = folder(inner, member("/groups/writers", "/groups/writers"));
        when(editors.getNode("j:members")).thenReturn(members);

        final PrincipalDirectory.Members found = directory.getMembersOf(EDITORS);

        assertEquals(Arrays.asList(BOB, "/groups/writers"), found.getPaths());
        assertTrue(found.getMissing().isEmpty());
        assertTrue(found.isComplete());
    }

    @Test
    void namesAMemberThatDoesNotExist() throws RepositoryException {
        final JCRNodeWrapper members = folder(member("/users/cc/gone", null), member(BOB, BOB));
        when(editors.getNode("j:members")).thenReturn(members);

        final PrincipalDirectory.Members found = directory.getMembersOf(EDITORS);

        assertEquals(Collections.singletonList(BOB), found.getPaths());
        assertEquals(Collections.singletonList("/users/cc/gone"), found.getMissing());
        assertTrue(found.isComplete());
    }

    @Test
    void keepsTheOtherMembersWhenOneCannotBeRead() throws RepositoryException {
        final JCRNodeWrapper broken = member("/users/cc/broken", BOB);
        when(broken.getProperty("j:member")).thenThrow(new RepositoryException("test"));
        final JCRNodeWrapper members = folder(broken, member(BOB, BOB));
        when(editors.getNode("j:members")).thenReturn(members);

        final PrincipalDirectory.Members found = directory.getMembersOf(EDITORS);

        assertEquals(Collections.singletonList(BOB), found.getPaths());
        assertFalse(found.isComplete());
    }

    @Test
    void reportsAGroupThatCannotBeRead() throws RepositoryException {
        when(editors.getNode("j:members")).thenThrow(new RepositoryException("test"));

        assertFalse(directory.getMembersOf(EDITORS).isComplete());
        assertFalse(directory.getMembersOf("/groups/gone").isComplete());
    }

    @Test
    void findsAllTheUsersWithAName() throws RepositoryException {
        final JCRNodeWrapper user = mock(JCRNodeWrapper.class);
        when(user.getPath()).thenReturn("/sites/one/users/o'neil");
        final JCRNodeIteratorWrapper result = iterator(user);
        when(session.getWorkspace().getQueryManager()
                .createQuery("SELECT * FROM [jnt:user] AS u WHERE u.[j:nodename] = 'o''neil'", "JCR-SQL2").execute().getNodes()).thenReturn(result);

        assertEquals(Collections.singleton("/sites/one/users/o'neil"), directory.getUsersNamed("o'neil"));
    }

    private static JCRNodeWrapper folder(JCRNodeWrapper... children) throws RepositoryException {
        final JCRNodeIteratorWrapper nodes = iterator(children);
        final JCRNodeWrapper folder = mock(JCRNodeWrapper.class);
        when(folder.isNodeType("jnt:members")).thenReturn(true);
        when(folder.getNodes()).thenReturn(nodes);
        return folder;
    }

    private static JCRNodeWrapper member(String placeInGroup, String targetPath) throws RepositoryException {
        final JCRValueWrapper value = mock(JCRValueWrapper.class);
        if (targetPath != null) {
            final JCRNodeWrapper target = mock(JCRNodeWrapper.class);
            when(target.getPath()).thenReturn(targetPath);
            when(value.getNode()).thenReturn(target);
        }
        final JCRPropertyWrapper property = mock(JCRPropertyWrapper.class);
        when(property.getValue()).thenReturn(value);
        final JCRNodeWrapper member = mock(JCRNodeWrapper.class);
        when(member.getPath()).thenReturn(EDITORS + "/j:members" + placeInGroup);
        when(member.isNodeType("jnt:member")).thenReturn(true);
        when(member.hasProperty(anyString())).thenReturn(true);
        when(member.getProperty("j:member")).thenReturn(property);
        return member;
    }

    private static JCRNodeIteratorWrapper iterator(JCRNodeWrapper... nodes) {
        final Iterator<JCRNodeWrapper> iterator = Arrays.asList(nodes).iterator();
        final JCRNodeIteratorWrapper result = mock(JCRNodeIteratorWrapper.class);
        when(result.hasNext()).thenAnswer(call -> iterator.hasNext());
        when(result.nextNode()).thenAnswer(call -> iterator.next());
        return result;
    }
}
