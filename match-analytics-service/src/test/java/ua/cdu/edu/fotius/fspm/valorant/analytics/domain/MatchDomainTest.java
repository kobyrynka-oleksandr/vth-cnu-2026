package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pure Domain Unit Tests: Match entity & value objects")
class MatchDomainTest {

    private static final PlayerStats STATS = new PlayerStats(22, 12, 5, 310);
    private static final RatingChange RATING = new RatingChange(20, "MAINTAINED");

    private static Match validMatch(int roundMargin) {
        return Match.create("r-101", "p-001", "Ascent", MatchResult.WIN, roundMargin, STATS, RATING);
    }

    private static void assertInvalid(Runnable action) {
        MatchDomainException ex = assertThrows(MatchDomainException.class, action::run);
        assertEquals(MatchDomainException.INVALID_MATCH, ex.getCode());
    }

    // ---- PlayerStats ----

    @Test
    @DisplayName("GIVEN PlayerStats WHEN any value is negative THEN throws INVALID_MATCH")
    void shouldRejectNegativeStats() {
        assertInvalid(() -> new PlayerStats(-1, 0, 0, 0));
        assertInvalid(() -> new PlayerStats(0, -1, 0, 0));
        assertInvalid(() -> new PlayerStats(0, 0, -1, 0));
        assertInvalid(() -> new PlayerStats(0, 0, 0, -1));
    }

    @Test
    @DisplayName("GIVEN PlayerStats WHEN all values are zero THEN is valid")
    void shouldAcceptZeroStats() {
        PlayerStats stats = new PlayerStats(0, 0, 0, 0);
        assertEquals(0, stats.kills());
        assertEquals(0, stats.combatScore());
    }

    // ---- RatingChange ----

    @Test
    @DisplayName("GIVEN RatingChange WHEN tierStatus is null or blank THEN throws INVALID_MATCH")
    void shouldRequireTierStatus() {
        assertInvalid(() -> new RatingChange(10, null));
        assertInvalid(() -> new RatingChange(10, "   "));
    }

    @Test
    @DisplayName("GIVEN RatingChange WHEN deltaRR is negative THEN is valid (a loss lowers rating)")
    void shouldAllowNegativeDelta() {
        assertEquals(-15, new RatingChange(-15, "DEMOTED").deltaRR());
    }

    // ---- MatchId / MatchResult ----

    @Test
    @DisplayName("GIVEN MatchId WHEN value is null or blank THEN throws INVALID_MATCH")
    void shouldRequireMatchIdValue() {
        assertInvalid(() -> new MatchId(null));
        assertInvalid(() -> new MatchId(" "));
    }

    @Test
    @DisplayName("GIVEN MatchId.generate WHEN called twice THEN ids are non-blank and unique")
    void shouldGenerateUniqueIds() {
        MatchId first = MatchId.generate();
        MatchId second = MatchId.generate();
        assertFalse(first.value().isBlank());
        assertNotEquals(first, second);
    }

    @Test
    @DisplayName("GIVEN MatchResult.of WHEN isWin is true/false THEN returns WIN/LOSS")
    void shouldMapBooleanToResult() {
        assertEquals(MatchResult.WIN, MatchResult.of(true));
        assertEquals(MatchResult.LOSS, MatchResult.of(false));
    }

    // ---- Match.create ----

    @Test
    @DisplayName("GIVEN valid data WHEN Match.create THEN match holds all values and a generated id")
    void shouldCreateValidMatch() {
        Match match = validMatch(5);

        assertNotNull(match.getId());
        assertEquals("r-101", match.getRosterId());
        assertEquals("p-001", match.getPlayerId());
        assertEquals("Ascent", match.getMapName());
        assertEquals(MatchResult.WIN, match.getResult());
        assertEquals(5, match.getRoundMargin());
        assertEquals(STATS, match.getStats());
        assertEquals(RATING, match.getRating());
    }

    @Test
    @DisplayName("GIVEN roundMargin WHEN outside 1..13 THEN throws INVALID_MATCH, boundaries 1 and 13 are valid")
    void shouldValidateRoundMarginRange() {
        assertInvalid(() -> validMatch(0));
        assertInvalid(() -> validMatch(14));
        assertEquals(1, validMatch(1).getRoundMargin());
        assertEquals(13, validMatch(13).getRoundMargin());
    }

    @Test
    @DisplayName("GIVEN Match.create WHEN rosterId, playerId or mapName is blank THEN throws INVALID_MATCH")
    void shouldRequireTextFields() {
        assertInvalid(() -> Match.create(null, "p-001", "Ascent", MatchResult.WIN, 5, STATS, RATING));
        assertInvalid(() -> Match.create("r-101", " ", "Ascent", MatchResult.WIN, 5, STATS, RATING));
        assertInvalid(() -> Match.create("r-101", "p-001", "", MatchResult.WIN, 5, STATS, RATING));
    }

    @Test
    @DisplayName("GIVEN Match.create WHEN result, stats or rating is null THEN throws NullPointerException")
    void shouldRequireNonNullParts() {
        assertThrows(NullPointerException.class,
            () -> Match.create("r-101", "p-001", "Ascent", null, 5, STATS, RATING));
        assertThrows(NullPointerException.class,
            () -> Match.create("r-101", "p-001", "Ascent", MatchResult.WIN, 5, null, RATING));
        assertThrows(NullPointerException.class,
            () -> Match.create("r-101", "p-001", "Ascent", MatchResult.WIN, 5, STATS, null));
    }
}
