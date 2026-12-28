package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import javax.jcr.ItemExistsException;
import javax.jcr.RepositoryException;
import java.time.Instant;
import java.util.Calendar;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JcrLoginHistoryTest {

    private static final String ALICE = "/users/aa/bb/cc/alice";
    private static final Instant MORNING = Instant.parse("2026-12-28T08:00:00Z");

    private final JcrLoginHistory history = new JcrLoginHistory();
    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class);
    private final JCRNodeWrapper settings = mock(JCRNodeWrapper.class);
    private final JCRNodeWrapper root = mock(JCRNodeWrapper.class);
    private final JCRNodeWrapper bucket = mock(JCRNodeWrapper.class);
    private final JCRNodeWrapper login = mock(JCRNodeWrapper.class);
    private MockedStatic<JCRTemplate> templates;

    @BeforeEach
    void connectTheNodes() throws RepositoryException {
        final JCRTemplate template = mock(JCRTemplate.class);
        when(template.doExecuteWithSystemSession(any())).thenAnswer(call ->
                ((JCRCallback<?>) call.getArgument(0)).doInJCR(session));
        templates = mockStatic(JCRTemplate.class);
        templates.when(JCRTemplate::getInstance).thenReturn(template);

        when(session.getNode("/settings")).thenReturn(settings);
        when(settings.addNode(anyString(), eq("crnt:loginHistory"))).thenReturn(root);
        when(settings.getNode(anyString())).thenReturn(root);
        when(root.setAclInheritanceBreak(true)).thenReturn(true);
        when(root.addNode(anyString(), eq("crnt:loginBucket"))).thenReturn(bucket);
        when(root.getNode(anyString())).thenReturn(bucket);
        when(bucket.addNode(anyString(), eq("crnt:loginRecord"))).thenReturn(login);
        when(bucket.getNode(anyString())).thenReturn(login);
    }

    @AfterEach
    void close() {
        templates.close();
    }

    @Test
    void closesTheFolderToOtherUsersBeforeTheFirstSave() throws RepositoryException {
        history.start(MORNING);

        final InOrder order = inOrder(root, session);
        order.verify(root).setAclInheritanceBreak(true);
        order.verify(session).save();
        verify(root).setProperty(eq("recordingSince"), at(MORNING));
    }

    /** Jahia logs the error of this change and returns false. */
    @Test
    void savesNothingWhenTheFolderStaysOpen() throws RepositoryException {
        when(root.setAclInheritanceBreak(true)).thenReturn(false);

        assertThrows(RepositoryException.class, () -> history.recordLogin(ALICE, MORNING));
        verify(session, never()).save();
    }

    @Test
    void keepsTheFirstDateOfTheRecordingAndRepairsTheRights() throws RepositoryException {
        when(settings.hasNode(anyString())).thenReturn(true);
        when(root.hasProperty("recordingSince")).thenReturn(true);
        when(root.getAclInheritanceBreak()).thenReturn(false);

        history.start(MORNING);

        verify(root).setAclInheritanceBreak(true);
        verify(root, never()).setProperty(eq("recordingSince"), any(Calendar.class));
    }

    @Test
    void createsTheRecordOfAUser() throws RepositoryException {
        history.recordLogin(ALICE, MORNING);

        verify(login).setProperty("userPath", ALICE);
        verify(login).setProperty(eq("lastLogin"), at(MORNING));
    }

    @Test
    void updatesTheRecordOnALaterDayOnly() throws RepositoryException {
        existingLogin(MORNING);

        history.recordLogin(ALICE, Instant.parse("2026-12-28T20:00:00Z"));
        history.recordLogin(ALICE, Instant.parse("2026-12-27T20:00:00Z"));
        verify(login, never()).setProperty(eq("lastLogin"), any(Calendar.class));

        final Instant nextDay = Instant.parse("2026-12-29T00:30:00Z");
        history.recordLogin(ALICE, nextDay);
        verify(login).setProperty(eq("lastLogin"), at(nextDay));
    }

    @Test
    void triesOnceMoreWhenAnotherClusterNodeCreatedTheSameNode() throws RepositoryException {
        doThrow(new ItemExistsException()).doNothing().when(session).save();

        history.recordLogin(ALICE, MORNING);

        verify(session, times(2)).save();
    }

    @Test
    void reportsAFailureThatIsNotAConflict() throws RepositoryException {
        doThrow(new RepositoryException("down")).when(session).save();

        assertThrows(RepositoryException.class, () -> history.recordLogin(ALICE, MORNING));
        verify(session, times(1)).save();
    }

    @Test
    void readsTheLastLogin() throws RepositoryException {
        assertEquals(Optional.empty(), history.getLastLogin(ALICE));

        existingLogin(MORNING);

        assertEquals(Optional.of(MORNING), history.getLastLogin(ALICE));
    }

    @Test
    void readsTheStartOfTheRecording() throws RepositoryException {
        assertEquals(Optional.empty(), history.getRecordingSince());

        when(settings.hasNode(anyString())).thenReturn(true);
        final JCRPropertyWrapper since = dateProperty(MORNING);
        when(root.hasProperty("recordingSince")).thenReturn(true);
        when(root.getProperty("recordingSince")).thenReturn(since);

        assertEquals(Optional.of(MORNING), history.getRecordingSince());
    }

    private void existingLogin(Instant when) throws RepositoryException {
        when(settings.hasNode(anyString())).thenReturn(true);
        when(root.hasNode(anyString())).thenReturn(true);
        when(bucket.hasNode(anyString())).thenReturn(true);
        when(login.hasProperty("lastLogin")).thenReturn(true);
        final JCRPropertyWrapper property = dateProperty(when);
        when(login.getProperty("lastLogin")).thenReturn(property);
    }

    private static JCRPropertyWrapper dateProperty(Instant when) throws RepositoryException {
        final Calendar date = Calendar.getInstance();
        date.setTimeInMillis(when.toEpochMilli());
        final JCRPropertyWrapper property = mock(JCRPropertyWrapper.class);
        when(property.getDate()).thenReturn(date);
        return property;
    }

    private static Calendar at(Instant when) {
        return argThat(date -> date != null && date.toInstant().equals(when));
    }
}
