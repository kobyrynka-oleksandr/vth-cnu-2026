package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import java.util.ArrayList;
import java.util.List;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("Application Service Unit Tests: MatchApplicationService (in-memory repository, mocked HTTP clients)")
class MatchApplicationServiceTest {

    private static final String AUTH = "Bearer jwt-token-for-ProGamer#EUW";

    /**
     * In-memory fake of the MatchRepository port: tests check the resulting state
     * (what was saved) instead of how the service called a mock.
     */
    private static class InMemoryMatchRepository implements MatchRepository {
        private final List<Match> saved = new ArrayList<>();
        private RuntimeException failOnSave;
        private Runnable beforeSave = () -> { };

        void failOnSave(RuntimeException error) { this.failOnSave = error; }

        void beforeSave(Runnable hook) { this.beforeSave = hook; }

        List<Match> saved() { return saved; }

        @Override
        public void save(Match match) {
            beforeSave.run();
            if (failOnSave != null) {
                throw failOnSave;
            }
            saved.add(match);
        }

        @Override
        public List<MatchHistoryEntry> findHistoryByPlayerId(String playerId) {
            return saved.stream()
                .filter(m -> m.getPlayerId().equals(playerId))
                .map(m -> new MatchHistoryEntry(m.getId().value(), m.getMapName(), m.getResult().name(),
                    m.getRating().deltaRR(), m.getRating().tierStatus()))
                .toList();
        }
    }

    private InMemoryMatchRepository repository;
    private RankCalculatorClient rankClient;
    private RosterServiceClient rosterClient;
    private MatchApplicationService service;

    @BeforeEach
    void setUp() {
        repository = new InMemoryMatchRepository();
        rankClient = mock(RankCalculatorClient.class);
        rosterClient = mock(RosterServiceClient.class);
        service = new MatchApplicationService(repository, rankClient, rosterClient);
    }

    private static SubmitMatchCommand command(int roundMargin, int kills) {
        return new SubmitMatchCommand("r-101", "p-001", "Ascent", true, roundMargin, kills, 12, 5, 310, false);
    }

    private static SubmitMatchCommand validCommand() {
        return command(5, 22);
    }

    private static RosterServiceClient.RosterResponse roster(String status) {
        return new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", status, null, null);
    }

    private static HttpClientResponseException httpError(HttpStatus status) {
        return new HttpClientResponseException(status.getReason(), HttpResponse.status(status));
    }

    private void givenLockedRosterAndRating() {
        when(rosterClient.getRoster("r-101", AUTH)).thenReturn(roster("LOCKED"));
        when(rankClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));
    }

    private MatchDomainException submitExpectingError(SubmitMatchCommand command) {
        return assertThrows(MatchDomainException.class, () -> service.submitMatch(command, AUTH));
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN submitMatch THEN rating is calculated, roster archived and match saved")
    void shouldSubmitMatchSuccessfully() {
        givenLockedRosterAndRating();
        // the roster must already be archived at the moment the match is being saved
        repository.beforeSave(() -> verify(rosterClient).archiveRoster("r-101", AUTH));

        Match match = service.submitMatch(validCommand(), AUTH);

        assertEquals("r-101", match.getRosterId());
        assertEquals(MatchResult.WIN, match.getResult());
        assertEquals(20, match.getRating().deltaRR());
        assertEquals("MAINTAINED", match.getRating().tierStatus());
        assertEquals(List.of(match), repository.saved());

        InOrder order = inOrder(rosterClient, rankClient);
        order.verify(rosterClient).getRoster("r-101", AUTH);
        order.verify(rankClient).calculateRating(any());
        order.verify(rosterClient).archiveRoster("r-101", AUTH);
        verify(rosterClient, never()).unarchiveRoster(anyString(), anyString());
    }

    @Test
    @DisplayName("GIVEN ARCHIVED roster WHEN submitMatch THEN throws ROSTER_ALREADY_SUBMITTED and nothing is changed")
    void shouldRejectArchivedRoster() {
        when(rosterClient.getRoster("r-101", AUTH)).thenReturn(roster("ARCHIVED"));

        assertEquals(MatchDomainException.ROSTER_ALREADY_SUBMITTED, submitExpectingError(validCommand()).getCode());

        verifyNoInteractions(rankClient);
        verify(rosterClient, never()).archiveRoster(anyString(), anyString());
        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN DRAFT roster WHEN submitMatch THEN throws ROSTER_NOT_LOCKED")
    void shouldRejectRosterThatIsNotLocked() {
        when(rosterClient.getRoster("r-101", AUTH)).thenReturn(roster("DRAFT"));

        assertEquals(MatchDomainException.ROSTER_NOT_LOCKED, submitExpectingError(validCommand()).getCode());

        verifyNoInteractions(rankClient);
        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN Roster Service answers 404 WHEN submitMatch THEN throws ROSTER_NOT_FOUND")
    void shouldMapRosterNotFound() {
        when(rosterClient.getRoster("r-101", AUTH)).thenThrow(httpError(HttpStatus.NOT_FOUND));

        assertEquals(MatchDomainException.ROSTER_NOT_FOUND, submitExpectingError(validCommand()).getCode());

        verifyNoInteractions(rankClient);
        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN Roster Service fails WHEN submitMatch THEN throws ROSTER_UNAVAILABLE")
    void shouldMapRosterServiceFailure() {
        when(rosterClient.getRoster("r-101", AUTH)).thenThrow(httpError(HttpStatus.INTERNAL_SERVER_ERROR));
        assertEquals(MatchDomainException.ROSTER_UNAVAILABLE, submitExpectingError(validCommand()).getCode());

        doThrow(new RuntimeException("connection refused")).when(rosterClient).getRoster("r-101", AUTH);
        assertEquals(MatchDomainException.ROSTER_UNAVAILABLE, submitExpectingError(validCommand()).getCode());
    }

    @Test
    @DisplayName("GIVEN archive answers 409 (race) WHEN submitMatch THEN throws ROSTER_ALREADY_SUBMITTED, match not saved")
    void shouldMapArchiveConflict() {
        givenLockedRosterAndRating();
        doThrow(httpError(HttpStatus.CONFLICT)).when(rosterClient).archiveRoster("r-101", AUTH);

        assertEquals(MatchDomainException.ROSTER_ALREADY_SUBMITTED, submitExpectingError(validCommand()).getCode());

        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN archive fails WHEN submitMatch THEN throws ROSTER_ARCHIVE_FAILED, match not saved")
    void shouldMapArchiveFailure() {
        givenLockedRosterAndRating();
        doThrow(httpError(HttpStatus.INTERNAL_SERVER_ERROR)).when(rosterClient).archiveRoster("r-101", AUTH);

        assertEquals(MatchDomainException.ROSTER_ARCHIVE_FAILED, submitExpectingError(validCommand()).getCode());

        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN persistence fails WHEN submitMatch THEN roster is unarchived (compensation) and MATCH_PERSISTENCE_FAILED thrown")
    void shouldCompensateWhenPersistenceFails() {
        givenLockedRosterAndRating();
        repository.failOnSave(new RuntimeException("db down"));

        assertEquals(MatchDomainException.MATCH_PERSISTENCE_FAILED, submitExpectingError(validCommand()).getCode());

        assertTrue(repository.saved().isEmpty());
        InOrder order = inOrder(rosterClient);
        order.verify(rosterClient).archiveRoster("r-101", AUTH);
        order.verify(rosterClient).unarchiveRoster("r-101", AUTH);
    }

    @Test
    @DisplayName("GIVEN persistence and compensation both fail WHEN submitMatch THEN still throws MATCH_PERSISTENCE_FAILED")
    void shouldSurviveCompensationFailure() {
        givenLockedRosterAndRating();
        repository.failOnSave(new RuntimeException("db down"));
        doThrow(httpError(HttpStatus.INTERNAL_SERVER_ERROR)).when(rosterClient).unarchiveRoster("r-101", AUTH);

        assertEquals(MatchDomainException.MATCH_PERSISTENCE_FAILED, submitExpectingError(validCommand()).getCode());

        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN negative statistics WHEN submitMatch THEN throws INVALID_MATCH before any external call")
    void shouldFailFastOnInvalidStats() {
        assertEquals(MatchDomainException.INVALID_MATCH, submitExpectingError(command(5, -1)).getCode());

        verifyNoInteractions(rosterClient, rankClient);
        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN invalid roundMargin WHEN submitMatch THEN throws INVALID_MATCH and roster is NOT archived")
    void shouldNotArchiveRosterForInvalidMatch() {
        givenLockedRosterAndRating();

        assertEquals(MatchDomainException.INVALID_MATCH, submitExpectingError(command(14, 22)).getCode());

        verify(rosterClient, never()).archiveRoster(anyString(), anyString());
        assertTrue(repository.saved().isEmpty());
    }

    @Test
    @DisplayName("GIVEN a submitted match WHEN getHistory THEN returns it only for that player")
    void shouldReturnHistoryOfSubmittedMatch() {
        givenLockedRosterAndRating();
        Match match = service.submitMatch(validCommand(), AUTH);

        List<MatchHistoryEntry> history = service.getHistory("p-001");

        assertEquals(List.of(new MatchHistoryEntry(match.getId().value(), "Ascent", "WIN", 20, "MAINTAINED")), history);
        assertTrue(service.getHistory("p-002").isEmpty());
    }
}
