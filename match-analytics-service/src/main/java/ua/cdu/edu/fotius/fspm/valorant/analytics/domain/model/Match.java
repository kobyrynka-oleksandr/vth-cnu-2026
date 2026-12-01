package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import java.util.Objects;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;

public class Match {
    private final MatchId id;
    private final String rosterId;
    private final String playerId;
    private final String mapName;
    private final MatchResult result;
    private final int roundMargin;
    private final PlayerStats stats;
    private final RatingChange rating;

    private Match(MatchId id, String rosterId, String playerId, String mapName, MatchResult result,
                  int roundMargin, PlayerStats stats, RatingChange rating) {
        this.id = id;
        this.rosterId = rosterId;
        this.playerId = playerId;
        this.mapName = mapName;
        this.result = result;
        this.roundMargin = roundMargin;
        this.stats = stats;
        this.rating = rating;
    }

    public static Match create(String rosterId, String playerId, String mapName, MatchResult result,
                               int roundMargin, PlayerStats stats, RatingChange rating) {
        requireText(rosterId, "rosterId");
        requireText(playerId, "playerId");
        requireText(mapName, "mapName");
        if (roundMargin < 1 || roundMargin > 13) {
            throw new MatchDomainException(MatchDomainException.INVALID_MATCH,
                "roundMargin must be between 1 and 13");
        }
        return new Match(MatchId.generate(), rosterId, playerId, mapName,
            Objects.requireNonNull(result), roundMargin,
            Objects.requireNonNull(stats), Objects.requireNonNull(rating));
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new MatchDomainException(MatchDomainException.INVALID_MATCH, field + " is required");
        }
    }

    public MatchId getId() { return id; }
    public String getRosterId() { return rosterId; }
    public String getPlayerId() { return playerId; }
    public String getMapName() { return mapName; }
    public MatchResult getResult() { return result; }
    public int getRoundMargin() { return roundMargin; }
    public PlayerStats getStats() { return stats; }
    public RatingChange getRating() { return rating; }
}