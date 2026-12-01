package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import java.util.List;

import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

@Singleton
public class MatchApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchApplicationService.class);

    private final MatchRepository matchRepository;
    private final RankCalculatorClient rankClient;
    private final RosterServiceClient rosterClient;

    @Inject
    public MatchApplicationService(MatchRepository matchRepository,
                                   RankCalculatorClient rankClient,
                                   RosterServiceClient rosterClient) {
        this.matchRepository = matchRepository;
        this.rankClient = rankClient;
        this.rosterClient = rosterClient;
    }

    public Match submitMatch(SubmitMatchCommand command, String authorization) {
        // 1. Fail-fast: доменна валідація статистики до будь-яких зовнішніх викликів
        PlayerStats stats = new PlayerStats(command.kills(), command.deaths(), command.assists(), command.combatScore());

        // 2. Перевірка стану складу (має бути LOCKED)
        ensureRosterIsLocked(command.rosterId(), authorization);

        // 3. Розрахунок рейтингу в Rank Calculator
        RatingChange rating = calculateRating(command);

        // 4. Побудова матчу (доменні правила) до архівації, щоб не архівувати склад під некоректний матч
        Match match = Match.create(command.rosterId(), command.playerId(), command.mapName(),
            MatchResult.of(command.isWin()), command.roundMargin(), stats, rating);

        // 5. Архівація складу
        archiveRoster(command.rosterId(), authorization);

        // 6. Збереження матчу, а при збої компенсація (unarchive)
        saveOrCompensate(match, authorization);

        log.info("submitMatch - match recorded: matchId={}", match.getId().value());
        return match;
    }

    public List<MatchHistoryEntry> getHistory(String playerId) {
        return matchRepository.findHistoryByPlayerId(playerId);
    }

    private void ensureRosterIsLocked(String rosterId, String authorization) {
        String status = fetchRosterStatus(rosterId, authorization);
        if ("ARCHIVED".equals(status)) {
            log.warn("submitMatch - roster {} is ARCHIVED (already submitted), rejecting", rosterId);
            throw new MatchDomainException(MatchDomainException.ROSTER_ALREADY_SUBMITTED,
                "Match already submitted for roster " + rosterId);
        }
        if (!"LOCKED".equals(status)) {
            log.warn("submitMatch - roster {} is {} (not LOCKED), rejecting", rosterId, status);
            throw new MatchDomainException(MatchDomainException.ROSTER_NOT_LOCKED,
                "Roster must be LOCKED before match submission (current status: " + status + ")");
        }
    }

    private String fetchRosterStatus(String rosterId, String authorization) {
        try {
            return rosterClient.getRoster(rosterId, authorization).status();
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 404) {
                throw new MatchDomainException(MatchDomainException.ROSTER_NOT_FOUND,
                    "Roster not found for roster " + rosterId);
            }
            throw new MatchDomainException(MatchDomainException.ROSTER_UNAVAILABLE,
                "Could not verify roster status for roster " + rosterId + ": " + e.getMessage());
        } catch (Exception e) {
            throw new MatchDomainException(MatchDomainException.ROSTER_UNAVAILABLE,
                "Could not verify roster status for roster " + rosterId + ": " + e.getMessage());
        }
    }

    private RatingChange calculateRating(SubmitMatchCommand c) {
        var response = rankClient.calculateRating(new RankCalculatorClient.RankCalculationRequest(
            c.isWin(), c.roundMargin(), c.kills(), c.deaths(), c.assists(), c.combatScore(), c.isAfk()));
        log.info("submitMatch - rank calc: deltaRR={}, tierStatus={}", response.deltaRR(), response.tierStatus());
        return new RatingChange(response.deltaRR(), response.tierStatus());
    }

    private void archiveRoster(String rosterId, String authorization) {
        try {
            rosterClient.archiveRoster(rosterId, authorization);
            log.info("submitMatch - roster {} archived", rosterId);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 409) {
                log.warn("submitMatch - roster {} already archived (409), client inconsistent", rosterId);
                throw new MatchDomainException(MatchDomainException.ROSTER_ALREADY_SUBMITTED,
                    "Match already submitted for roster " + rosterId);
            }
            throw new MatchDomainException(MatchDomainException.ROSTER_ARCHIVE_FAILED,
                "Failed to archive roster " + rosterId + ": " + e.getMessage());
        } catch (Exception e) {
            throw new MatchDomainException(MatchDomainException.ROSTER_ARCHIVE_FAILED,
                "Failed to archive roster " + rosterId + ": " + e.getMessage());
        }
    }

    private void saveOrCompensate(Match match, String authorization) {
        try {
            matchRepository.save(match);
        } catch (Exception e) {
            compensateArchive(match.getRosterId(), authorization);
            throw new MatchDomainException(MatchDomainException.MATCH_PERSISTENCE_FAILED,
                "Failed to persist match: " + e.getMessage());
        }
    }

    private void compensateArchive(String rosterId, String authorization) {
        try {
            rosterClient.unarchiveRoster(rosterId, authorization);
            log.info("submitMatch - compensated: roster {} unarchived", rosterId);
        } catch (Exception e) {
            log.warn("submitMatch - compensation failed for roster {}: {}", rosterId, e.getMessage());
        }
    }
}