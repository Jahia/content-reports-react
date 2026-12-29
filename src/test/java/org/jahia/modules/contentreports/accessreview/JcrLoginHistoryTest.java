package org.jahia.modules.contentreports.accessreview;

import org.jahia.services.content.JCRCallback;
import org.jahia.services.content.JCRNodeIteratorWrapper;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.jahia.services.content.JCRSessionWrapper;
import org.jahia.services.content.JCRTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import javax.jcr.ItemExistsException;
import javax.jcr.RepositoryException;
import java.time.Duration;
import java.time.Instant;
import java.util.Calendar;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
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
    private final JCRSessionWrapper session = mock(JCRSessionWrapper.class, Mockito.RETURNS_DEEP_STUBS);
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
        when(root.getAclInheritanceBreak()).thenReturn(false, true);
        when(root.hasProperty("recordingSince")).thenReturn(false, true);

        history.start(MORNING);

        final InOrder order = inOrder(root, session);
        order.verify(root).setAclInheritanceBreak(true);
        order.verify(session).save();
        verify(root).setProperty(eq("recordingSince"), at(MORNING));
    }

    @Test
    void startsTheRecordingAgainWhenNothingShowsThatItWasActive() throws RepositoryException {
        activeUntil(MORNING.minus(Duration.ofHours(25)));

        history.start(MORNING);

        verify(root).setProperty(eq("recordingSince"), at(MORNING));
        verify(root).setProperty(eq("activeUntil"), at(MORNING));
    }

    @Test
    void keepsTheRecordingAfterAShortStop() throws RepositoryException {
        activeUntil(MORNING.minus(Duration.ofHours(23)));

        history.start(MORNING);

        verify(root, never()).setProperty(eq("recordingSince"), any(Calendar.class));
        verify(root).setProperty(eq("activeUntil"), at(MORNING));
    }

    @Test
    void notesThatTheRecordingWasActive() throws RepositoryException {
        activeUntil(MORNING);
        history.start(MORNING);
        clearInvocations(root);

        history.recordLogin(ALICE, MORNING.plusSeconds(60));
        verify(root, never()).setProperty(eq("activeUntil"), any(Calendar.class));

        final Instant nextDay = MORNING.plus(Duration.ofDays(1));
        history.recordLogin(ALICE, nextDay);
        verify(root).setProperty(eq("activeUntil"), at(nextDay));

        history.stop(nextDay.plusSeconds(60));
        verify(root).setProperty(eq("activeUntil"), at(nextDay.plusSeconds(60)));
    }

    /** The start can fail when the repository is not ready: the first login must still find the time without recording. */
    @Test
    void findsTheTimeWithoutRecordingAfterAFailedStart() throws RepositoryException {
        activeUntil(MORNING.minus(Duration.ofDays(90)));
        doThrow(new RepositoryException("not ready")).doNothing().when(session).save();
        assertThrows(RepositoryException.class, () -> history.start(MORNING));
        clearInvocations(root);

        history.recordLogin(ALICE, MORNING.plusSeconds(60));

        verify(root).setProperty(eq("recordingSince"), at(MORNING.plusSeconds(60)));
    }

    /** A server without a login during the weekend still records. */
    @Test
    void keepsTheRecordingAfterAQuietTime() throws RepositoryException {
        activeUntil(MORNING);
        history.start(MORNING);

        history.recordLogin(ALICE, MORNING.plus(Duration.ofDays(3)));

        verify(root, never()).setProperty(eq("recordingSince"), any(Calendar.class));
    }

    @Test
    void storesTheDateOfALostLoginForTheOtherServers() throws RepositoryException {
        activeUntil(MORNING);
        history.start(MORNING);
        assertEquals(Optional.empty(), history.getLastLostLogin());

        history.noteLostLogin(MORNING.plusSeconds(10));
        assertEquals(Optional.of(MORNING.plusSeconds(10)), history.getLastLostLogin());
        history.recordLogin(ALICE, MORNING.plusSeconds(60));

        verify(root).setProperty(eq("lastLostLogin"), at(MORNING.plusSeconds(10)));
    }

    @Test
    void readsTheLastLoginOfAllUsers() throws RepositoryException {
        final JCRPropertyWrapper path = mock(JCRPropertyWrapper.class);
        when(path.getString()).thenReturn(ALICE);
        when(login.getProperty("userPath")).thenReturn(path);
        existingLogin(MORNING);
        final JCRNodeIteratorWrapper records = mock(JCRNodeIteratorWrapper.class);
        when(records.hasNext()).thenReturn(true, false);
        when(records.nextNode()).thenReturn(login);
        when(session.getWorkspace().getQueryManager().createQuery(
                "SELECT * FROM [crnt:loginRecord] AS login WHERE ISDESCENDANTNODE(login, '/settings/contentReportsLoginHistory')", "JCR-SQL2")
                .execute().getNodes()).thenReturn(records);

        assertEquals(Collections.singletonMap(ALICE, MORNING), history.getLastLogins());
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
        when(root.getAclInheritanceBreak()).thenReturn(false, true);

        history.start(MORNING);

        verify(root).setAclInheritanceBreak(true);
        verify(root, never()).setProperty(eq("recordingSince"), any(Calendar.class));
    }

    @Test
    void createsTheRecordOfAUser() throws RepositoryException {
        history.recordLogin(ALICE, MORNING);

        verify(login).setProperty("userPath", ALICE);
        verify(login).setProperty(eq("lastLogin"), at(Instant.parse("2026-12-28T00:00:00Z")));
    }

    @Test
    void updatesTheRecordOnALaterDayOnly() throws RepositoryException {
        existingLogin(MORNING);

        history.recordLogin(ALICE, Instant.parse("2026-12-28T20:00:00Z"));
        history.recordLogin(ALICE, Instant.parse("2026-12-27T20:00:00Z"));
        verify(login, never()).setProperty(eq("lastLogin"), any(Calendar.class));

        final Instant nextDay = Instant.parse("2026-12-29T00:30:00Z");
        history.recordLogin(ALICE, nextDay);
        verify(login).setProperty(eq("lastLogin"), at(Instant.parse("2026-12-29T00:00:00Z")));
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
    void readsTheStartOfTheRecording() throws RepositoryException {
        assertEquals(Optional.empty(), history.getRecordingSince());

        when(settings.hasNode(anyString())).thenReturn(true);
        final JCRPropertyWrapper since = dateProperty(MORNING);
        when(root.hasProperty("recordingSince")).thenReturn(true);
        when(root.getProperty("recordingSince")).thenReturn(since);

        assertEquals(Optional.of(MORNING), history.getRecordingSince());
    }

    @Test
    void deletesTheOldLoginsAndNotesThatNothingOlderIsKnown() throws RepositoryException {
        activeUntil(MORNING);
        final JCRPropertyWrapper since = dateProperty(MORNING.minus(Duration.ofDays(900)));
        when(root.getProperty("recordingSince")).thenReturn(since);
        final JCRNodeIteratorWrapper records = mock(JCRNodeIteratorWrapper.class);
        when(records.hasNext()).thenReturn(true, false);
        when(records.nextNode()).thenReturn(login);
        when(session.getWorkspace().getQueryManager().createQuery(
                "SELECT * FROM [crnt:loginRecord] AS login WHERE ISDESCENDANTNODE(login, '/settings/contentReportsLoginHistory')"
                        + " AND login.[lastLogin] < CAST('2026-12-28T08:00:00.000Z' AS DATE)", "JCR-SQL2")
                .execute().getNodes()).thenReturn(records);

        history.deleteBefore(MORNING);

        verify(login).remove();
        verify(root).setProperty(eq("recordingSince"), at(MORNING));
        verify(session).save();
    }

    @Test
    void removesTheRightsThatWereAddedToTheHistory() throws RepositoryException {
        activeUntil(MORNING);
        final JCRNodeWrapper rights = mock(JCRNodeWrapper.class);
        final JCRNodeWrapper external = mock(JCRNodeWrapper.class);
        when(external.isNodeType("jnt:externalAce")).thenReturn(true);
        final JCRNodeIteratorWrapper entries = mock(JCRNodeIteratorWrapper.class);
        when(entries.hasNext()).thenReturn(true, false);
        when(entries.nextNode()).thenReturn(external);
        when(root.hasNode("j:acl")).thenReturn(true);
        when(root.getNode("j:acl")).thenReturn(rights);
        when(rights.hasNodes()).thenReturn(true);
        when(rights.getNodes()).thenReturn(entries);
        when(root.revokeAllRoles()).thenReturn(true, false);

        history.start(MORNING);

        verify(external).remove();
        final InOrder order = inOrder(root, session);
        order.verify(root).revokeAllRoles();
        order.verify(root).setAclInheritanceBreak(true);
        order.verify(session).save();
        assertThrows(RepositoryException.class, () -> history.start(MORNING), "the rights are still there");
    }

    private void activeUntil(Instant time) throws RepositoryException {
        when(settings.hasNode(anyString())).thenReturn(true);
        when(root.getAclInheritanceBreak()).thenReturn(true);
        when(root.hasProperty("recordingSince")).thenReturn(true);
        when(root.hasProperty("activeUntil")).thenReturn(true);
        final JCRPropertyWrapper property = dateProperty(time);
        when(root.getProperty("activeUntil")).thenReturn(property);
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
