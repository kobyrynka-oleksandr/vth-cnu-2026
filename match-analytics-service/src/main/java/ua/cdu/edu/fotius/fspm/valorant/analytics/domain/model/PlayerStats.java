package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;

public record PlayerStats(int kills, int deaths, int assists, int combatScore) {
    public PlayerStats {
        if (kills < 0 || deaths < 0 || assists < 0 || combatScore < 0) {
            throw new MatchDomainException(MatchDomainException.INVALID_MATCH,
                "Match statistics cannot be negative");
        }
    }
}