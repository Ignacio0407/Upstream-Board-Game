package upstream.match;

import java.util.List;
import java.util.Optional;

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

}