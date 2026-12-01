package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;

public record RatingChange(int deltaRR, String tierStatus) {
    public RatingChange {
        if (tierStatus == null || tierStatus.isBlank()) {
            throw new MatchDomainException(MatchDomainException.INVALID_MATCH, "Tier status is required");
        }
    }
}