package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRNodeIteratorWrapper;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRValueWrapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.jcr.RepositoryException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Iterator;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiTokenReaderTest {

    private static final Instant CREATED = Instant.parse("2025-01-01T00:00:00Z");

    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class, Mockito.RETURNS_DEEP_STUBS);

    @Test
    void saysThatTheTokensAreNotAvailableWithoutTheirModule() throws RepositoryException {
        when(session.getWorkspace().getNodeTypeManager().hasNodeType("patnt:token")).thenReturn(false);

        assertFalse(new ApiTokenReader().read(session).isPresent());
    }

    @Test
    void readsATokenWithoutItsSecretPart() throws RepositoryException {
        final JCRNodeWrapper node = token(true);
        final Optional<ApiTokenReader.Result> result = read(node);

        final ApiToken token = result.orElseThrow(AssertionError::new).getTokens().get(0);
        assertEquals("/users/aa/alice", token.getOwnerPath());
        assertEquals("ci", token.getName());
        assertEquals(CREATED, token.getCreated());
        assertFalse(token.getExpiration().isPresent());
        assertEquals(Collections.singletonList("graphql"), token.getScopes());
        assertTrue(token.isOwnerLocked());
        verify(node, never()).getProperty("digest");
        verify(node, never()).getProperty("key");
    }

    /** Jahia accepts a token under a user only: a node somewhere else gives no access. */
    @Test
    void ignoresANodeThatIsNotUnderAUser() throws RepositoryException {
        final ApiTokenReader.Result result = read(token(false), token(true)).orElseThrow(AssertionError::new);

        assertEquals(1, result.getTokens().size());
        assertEquals(0, result.getUnreadable());
    }

    @Test
    void countsATokenThatItCannotRead() throws RepositoryException {
        final JCRNodeWrapper broken = token(true);
        when(broken.getProperty("active")).thenThrow(new RepositoryException("broken"));

        final ApiTokenReader.Result result = read(broken, token(true)).orElseThrow(AssertionError::new);

        assertEquals(1, result.getTokens().size());
        assertEquals(1, result.getUnreadable());
    }

    private Optional<ApiTokenReader.Result> read(JCRNodeWrapper... tokens) throws RepositoryException {
        final Iterator<JCRNodeWrapper> iterator = Arrays.asList(tokens).iterator();
        final JCRNodeIteratorWrapper nodes = mock(JCRNodeIteratorWrapper.class);
        when(nodes.hasNext()).thenAnswer(call -> iterator.hasNext());
        when(nodes.nextNode()).thenAnswer(call -> iterator.next());
        when(session.getWorkspace().getNodeTypeManager().hasNodeType("patnt:token")).thenReturn(true);
        when(session.getWorkspace().getQueryManager().createQuery(anyString(), anyString()).execute().getNodes()).thenReturn(nodes);
        return new ApiTokenReader().read(session);
    }

    private static JCRNodeWrapper token(boolean underAUser) throws RepositoryException {
        final JCRNodeWrapper owner = mock(JCRNodeWrapper.class);
        when(owner.getPath()).thenReturn("/users/aa/alice");
        when(owner.getIdentifier()).thenReturn("an-id");
        when(owner.isNodeType("jnt:user")).thenReturn(underAUser);
        final JCRPropertyWrapper yes = mock(JCRPropertyWrapper.class);
        when(yes.getBoolean()).thenReturn(true);
        when(owner.hasProperty("j:accountLocked")).thenReturn(true);
        when(owner.getProperty("j:accountLocked")).thenReturn(yes);
        final JCRNodeWrapper folder = mock(JCRNodeWrapper.class);
        when(folder.getParent()).thenReturn(owner);

        final JCRNodeWrapper token = mock(JCRNodeWrapper.class);
        when(token.getParent()).thenReturn(folder);
        when(token.getName()).thenReturn("ci");
        when(token.getProperty("active")).thenReturn(yes);
        final Calendar date = Calendar.getInstance();
        date.setTimeInMillis(CREATED.toEpochMilli());
        final JCRPropertyWrapper created = mock(JCRPropertyWrapper.class);
        when(created.getDate()).thenReturn(date);
        when(token.getProperty("jcr:created")).thenReturn(created);
        final JCRValueWrapper scope = mock(JCRValueWrapper.class);
        when(scope.getString()).thenReturn("graphql");
        final JCRPropertyWrapper scopes = mock(JCRPropertyWrapper.class);
        when(scopes.getValues()).thenReturn(new JCRValueWrapper[]{scope});
        when(token.hasProperty("scopes")).thenReturn(true);
        when(token.getProperty("scopes")).thenReturn(scopes);
        return token;
    }
}
