package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeIteratorWrapper;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.jahia.services.content.JCRValueWrapper;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import javax.jcr.RepositoryException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class AccessEntryReaderTest {

    @Test
    void mergesTheWorkspacesAndSkipsTheDerivedEntries() throws RepositoryException {
        final AccessEntryReader.Result result = read(
                Arrays.asList(ace("/sites/a", "u:bob", "GRANT", "editor", "reviewer"), external(ace("/sites/a", "u:bob", "GRANT", "reviewer", "editor"))),
                Arrays.asList(ace("/sites/a", "u:bob", "GRANT", "editor"), ace("/sites/a", "u:bob", "DENY", "editor")));

        assertEquals(Arrays.asList("editor true [default, live]", "reviewer true [default]", "editor false [live]"),
                result.getEntries().stream().map(e -> e.getRole() + " " + e.isGranted() + " " + e.getWorkspaces())
                        .collect(Collectors.toList()));
        assertEquals(0, result.getUnreadable().size());
    }

    @Test
    void countsTheEntriesThatItCannotRead() throws RepositoryException {
        final JCRNodeWrapper broken = mock(JCRNodeWrapper.class);
        when(broken.getParent()).thenThrow(new RepositoryException("broken"));

        final AccessEntryReader.Result result = read(
                Arrays.asList(broken, ace("/sites/a", "u:bob", "GRANT", "editor")), Arrays.asList());

        assertEquals(1, result.getEntries().size());
        assertEquals(1, result.getUnreadable().size());
    }

    /** Somebody who can write entries can hide a right in this way. */
    @Test
    void showsAnExternalEntryThatNoEntryExplains() throws RepositoryException {
        final AccessEntryReader.Result result = read(
                Arrays.asList(external(), external(ace("/sites/a", "u:alice", "GRANT", "editor")), external(ace("/sites/a", "u:bob", "GRANT", "reviewer")),
                        external(ace("/sites/a", "u:bob", "DENY", "editor"))),
                Collections.singletonList(external((JCRNodeWrapper) null)));

        assertEquals(Collections.singletonList("/modules u:bob editor/modules-access [default, live]"), result.getEntries().stream()
                .map(e -> e.getNodePath() + " " + e.getPrincipal() + " " + e.getRole() + " " + e.getWorkspaces()).collect(Collectors.toList()));
    }

    @Test
    void theSourceOfAnExternalEntryIsOnTheSameSite() throws RepositoryException {
        final AccessEntryReader.Result result = read(Arrays.asList(externalOn("/sites/a", ace("/sites/a", "u:bob", "GRANT", "editor")),
                externalOn("/sites/b", ace("/sites/a", "u:bob", "GRANT", "editor"))), Collections.emptyList());

        assertEquals(Collections.singletonList("/sites/b"), result.getEntries().stream().map(AccessEntry::getNodePath).collect(Collectors.toList()));
    }

    /** Jahia ignores the second character. */
    @Test
    void readsThePrincipalLikeJahia() throws RepositoryException {
        final AccessEntryReader.Result result = read(Arrays.asList(ace("/a", "uXbob", "GRANT", "editor"), ace("/a", "g-all", "GRANT", "editor"),
                ace("/a", "x", "GRANT", "editor"), ace("/a", "", "GRANT", "editor"), ace("/a", "u:", "GRANT", "editor"), ace("/a", "bob", "GRANT", "editor")),
                Collections.emptyList());

        assertEquals(Arrays.asList("u:bob", "g:all"), result.getEntries().stream().map(AccessEntry::getPrincipal).collect(Collectors.toList()));
        assertEquals(4, result.getUnreadable().size());
    }

    private static AccessEntryReader.Result read(List<JCRNodeWrapper> edit, List<JCRNodeWrapper> live) throws RepositoryException {
        final JCRSessionWrapper editSession = sessionWith(edit);
        final JCRSessionWrapper liveSession = sessionWith(live);
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSessionAsUser(isNull(), eq("default"), isNull(), any())).thenAnswer(call ->
                ((JCRCallback<?>) call.getArgument(3)).doInJCR(editSession));
        when(template.doExecuteWithSystemSessionAsUser(isNull(), eq("live"), isNull(), any())).thenAnswer(call ->
                ((JCRCallback<?>) call.getArgument(3)).doInJCR(liveSession));
        try (MockedStatic<JCRTemplate> templates = mockStatic(JCRTemplate.class)) {
            templates.when(JCRTemplate::getInstance).thenReturn(template);
            return new AccessEntryReader().read();
        }
    }

    private static JCRSessionWrapper sessionWith(List<JCRNodeWrapper> aces) throws RepositoryException {
        final Iterator<JCRNodeWrapper> iterator = aces.iterator();
        final JCRNodeIteratorWrapper nodes = mock(JCRNodeIteratorWrapper.class);
        when(nodes.hasNext()).thenAnswer(call -> iterator.hasNext());
        when(nodes.nextNode()).thenAnswer(call -> iterator.next());
        final JCRSessionWrapper session = mock(JCRSessionWrapper.class, Mockito.RETURNS_DEEP_STUBS);
        when(session.getWorkspace().getQueryManager().createQuery(anyString(), anyString()).execute().getNodes()).thenReturn(nodes);
        return session;
    }

    private static JCRNodeWrapper external(JCRNodeWrapper... sources) throws RepositoryException {
        return externalOn("/modules", sources);
    }

    private static JCRNodeWrapper externalOn(String nodePath, JCRNodeWrapper... sources) throws RepositoryException {
        final JCRNodeWrapper ace = ace(nodePath, "u:bob", "GRANT", "editor");
        when(ace.isNodeType("jnt:externalAce")).thenReturn(true);
        final JCRPropertyWrapper name = text("modules-access");
        when(ace.getProperty("j:externalPermissionsName")).thenReturn(name);
        final JCRValueWrapper[] values = new JCRValueWrapper[sources.length];
        for (int i = 0; i < sources.length; i++) {
            values[i] = mock(JCRValueWrapper.class);
            when(values[i].getNode()).thenReturn(sources[i]);
        }
        final JCRPropertyWrapper property = mock(JCRPropertyWrapper.class);
        when(property.getValues()).thenReturn(values);
        when(ace.hasProperty("j:sourceAce")).thenReturn(sources.length > 0);
        when(ace.getProperty("j:sourceAce")).thenReturn(property);
        return ace;
    }

    private static JCRNodeWrapper ace(String nodePath, String principal, String type, String... roles) throws RepositoryException {
        final JCRNodeWrapper node = mock(JCRNodeWrapper.class);
        when(node.getPath()).thenReturn(nodePath);
        final JCRNodeWrapper acl = mock(JCRNodeWrapper.class);
        when(acl.getParent()).thenReturn(node);
        final JCRNodeWrapper ace = mock(JCRNodeWrapper.class);
        when(ace.getParent()).thenReturn(acl);
        when(ace.getPath()).thenReturn(nodePath + "/j:acl/entry");
        final JCRPropertyWrapper principalProperty = text(principal);
        final JCRPropertyWrapper typeProperty = text(type);
        when(ace.getProperty("j:principal")).thenReturn(principalProperty);
        when(ace.getProperty("j:aceType")).thenReturn(typeProperty);
        final JCRValueWrapper[] values = new JCRValueWrapper[roles.length];
        for (int i = 0; i < roles.length; i++) {
            values[i] = mock(JCRValueWrapper.class);
            when(values[i].getString()).thenReturn(roles[i]);
        }
        final JCRPropertyWrapper rolesProperty = mock(JCRPropertyWrapper.class);
        when(rolesProperty.getValues()).thenReturn(values);
        when(ace.getProperty("j:roles")).thenReturn(rolesProperty);
        return ace;
    }

    private static JCRPropertyWrapper text(String value) throws RepositoryException {
        final JCRPropertyWrapper property = mock(JCRPropertyWrapper.class);
        when(property.getString()).thenReturn(value);
        return property;
    }
}
