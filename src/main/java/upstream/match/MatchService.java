package upstream.match;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import jakarta.validation.constraints.NotNull;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import upstream.exceptions.ResourceNotFoundException;
import upstream.match.dto.CreateMatchRequest;
import upstream.match.dto.DashboardMatchDTO;
import upstream.match.dto.MatchDTO;
import upstream.model.BaseServiceWithDTO;
import upstream.player.Player;
import upstream.salmonmatch.SalmonMatch;
import upstream.user.User;

@Service
public class MatchService extends BaseServiceWithDTO<Match, MatchDTO, Integer>{

    MatchRepository matchRepository;
    MatchMapper matchMapper;
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    public MatchService(MatchRepository matchRepository, MatchMapper matchMapper, SimpMessagingTemplate messagingTemplate) {
        super(matchRepository, matchMapper);
        this.matchRepository = matchRepository;
        this.matchMapper = matchMapper;
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    @Transactional
    protected Match updateEntityFields(Match newMatch, Match matchToUpdate) {
        matchToUpdate.setPassword(newMatch.getPassword());
        matchToUpdate.setState(newMatch.getState());
        matchToUpdate.setPlayersNumber(newMatch.getPlayersNumber());
        matchToUpdate.setRound(newMatch.getRound());
        matchToUpdate.setPhase(newMatch.getPhase());
        matchToUpdate.setFinalScoreCalculated(newMatch.getFinalScoreCalculated());
        matchToUpdate.setInitialPlayer(newMatch.getInitialPlayer());
        matchToUpdate.setActualPlayer(newMatch.getActualPlayer());
        matchToUpdate.setMatchCreator(newMatch.getMatchCreator());
        return matchToUpdate;
    }

    public DashboardMatchDTO toDashboardDTO(Match match) {
        return new DashboardMatchDTO(match.getId(), match.getName(), match.getPassword(), match.getState(), match.getPlayersNumber());
    }

    public List<DashboardMatchDTO> findAllAsDashboardDTO() {
        return this.matchRepository.findAllAsDashboardDTO();
    }

    public void notifyMatchUpdate (Match match) {
        this.messagingTemplate.convertAndSend("/topic/match/update/" + match.getId(), this.matchMapper.toDTO(match));
    }

    public void notifyMatchUpdateDTO (MatchDTO matchDTO) {
        this.messagingTemplate.convertAndSend("/topic/match/update/" + matchDTO.getId(), matchDTO);
    }

    public void notifyMatchUpdateDashboard (Match match) {
        this.messagingTemplate.convertAndSend("/topic/matches/dashboard", this.toDashboardDTO(match));
    }

    public void notifyMatchStarts (Integer matchId) {
        this.messagingTemplate.convertAndSend("/topic/match/start/" + matchId, "Navigate to game screen");
    }

    public MatchDTO toDTO(Match match) {
        return this.matchMapper.toDTO(match);
    }

    public Match createMatchWMatchCreator(User u, CreateMatchRequest request) {
        String name = request.name() != null ? request.name().trim() : "";
        String password = request.password() != null ? request.password().trim() : "";
        Match m = new Match();
        m.setName(name);
        m.setPassword(password);
        m.setMatchCreator(u);
        m.setState(State.WAITING);
        m.setPlayersNumber(0);
        m.setRound(0);
        m.setPhase(Phase.TILES);
        m.setInitialPlayer(null);
        m.setActualPlayer(null);
        m.setFinalScoreCalculated(false);
        return m;
    }

    public Match startGame(Match match, List<Player> players) throws ResourceNotFoundException {
        match.setState(State.ON_GOING);
        match.setActualPlayer(players.get(0));
        match.setInitialPlayer(players.get(0));
        match.setPlayersNumber(players.size());
        return match;
    }

    public Match changeInitialPlayer(Match match, List<Player> players) {
        Integer initialOrder = match.getInitialPlayer().getPlayerOrder();
        Optional<Player> initialPlayerOpt = players.stream().filter(player -> player.getPlayerOrder().equals(initialOrder)).findFirst();
        int currentIndex = initialPlayerOpt.isPresent() ? players.indexOf(initialPlayerOpt.get()) : 0;
        int nextIndex = (currentIndex + 1) % players.size();
        Player nextInitialPlayer = players.get(nextIndex);
        match.setInitialPlayer(nextInitialPlayer);
        return match;
    }

    public void findWinner (Match match, List<Player> players, Map<Player, List<SalmonMatch>> playerSalmonsInSpawn) {
        if (players == null || players.isEmpty()) return;

        Comparator<Player> winnerComparator = (p1, p2) -> {
            // 1. Highest total points
            int points1 = p1.getPoints() != null ? p1.getPoints() : 0;
            int points2 = p2.getPoints() != null ? p2.getPoints() : 0;
            if (points1 != points2) {
                return Integer.compare(points1, points2);
            }

            List<SalmonMatch> salmons1 = playerSalmonsInSpawn.getOrDefault(p1, Collections.emptyList());
            List<SalmonMatch> salmons2 = playerSalmonsInSpawn.getOrDefault(p2, Collections.emptyList());

            // 2. Tie-breaker 1: Highest number of surviving salmons in spawn
            int totalSalmons1 = salmons1.stream().mapToInt(s -> s.getSalmonsNumber() != null ? s.getSalmonsNumber() : 0).sum();
            int totalSalmons2 = salmons2.stream().mapToInt(s -> s.getSalmonsNumber() != null ? s.getSalmonsNumber() : 0).sum();
            if (totalSalmons1 != totalSalmons2) {
                return Integer.compare(totalSalmons1, totalSalmons2);
            }

            // 3. Tie-breaker 2: Highest number of salmon tokens in spawn
            int tokenCount1 = salmons1.size();
            int tokenCount2 = salmons2.size();
            if (tokenCount1 != tokenCount2) {
                return Integer.compare(tokenCount1, tokenCount2);
            }

            // 4. Tie-breaker 3: Highest advanced pieces (comparing Y coordinates ordered from highest to lowest)
            List<Integer> coords1 = salmons1.stream()
                .map(s -> (s.getCoordinate() != null && s.getCoordinate().y() != null) ? s.getCoordinate().y() : 0)
                .sorted(Comparator.reverseOrder())
                .toList();
            List<Integer> coords2 = salmons2.stream()
                .map(s -> (s.getCoordinate() != null && s.getCoordinate().y() != null) ? s.getCoordinate().y() : 0)
                .sorted(Comparator.reverseOrder())
                .toList();

            for (int i = 0; i < Math.min(coords1.size(), coords2.size()); i++) {
                int cmp = Integer.compare(coords1.get(i), coords2.get(i));
                if (cmp != 0) {
                    return cmp;
                }
            }

            // 5. Tie-breaker 4 (in 2-player games): The player without the initial player marker wins
            if (match != null && match.getPlayersNumber() != null && match.getPlayersNumber() == 2 && match.getInitialPlayer() != null) {
                boolean isInitial1 = p1.getId().equals(match.getInitialPlayer().getId());
                boolean isInitial2 = p2.getId().equals(match.getInitialPlayer().getId());
                if (isInitial1 != isInitial2) {
                    return Boolean.compare(!isInitial1, !isInitial2);
                }
            }

            return 0;
        };

        Optional<Player> winner = players.stream().max(winnerComparator);
        if(winner.isPresent()) {
            User winnerUser = winner.get().getUserPlayer();
            if (winnerUser != null) {
                winnerUser.setVictories((winnerUser.getVictories() != null ? winnerUser.getVictories() : 0) + 1);
            }
        }
    }

}