package upstream.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import upstream.exceptions.NotValidMoveException;
import upstream.match.dto.CreateMatchRequest;
import upstream.match.dto.DashboardMatchDTO;
import upstream.match.dto.MatchDTO;
import upstream.player.Player;
import upstream.user.User;

@ExtendWith(MockitoExtension.class)
@DisplayName("Match Service Tests")
class MatchServiceTest {

    @InjectMocks
    private MatchService matchService;

    @Mock private MatchRepository matchRepository;
    @Mock private MatchMapper matchMapper;
    @Mock private SimpMessagingTemplate messagingTemplate;

    private Match match;
    private Player player1;
    private Player player2;
    private User user1;

    @BeforeEach
    void setUp() {
        user1 = new User();
        user1.setId(1);
        user1.setName("User1");

        player1 = new Player();
        player1.setId(1);
        player1.setPlayerOrder(0);

        player2 = new Player();
        player2.setId(2);
        player2.setPlayerOrder(1);

        match = new Match();
        match.setId(1);
        match.setName("Test Match");
        match.setPassword("pass");
        match.setState(State.WAITING);
        match.setRound(0);
        match.setPhase(Phase.TILES);
        match.setPlayersNumber(2);
        match.setActualPlayer(player1);
        match.setInitialPlayer(player1);
        match.setFinalScoreCalculated(false);
    }

    @Test
    void testUpdateEntityFields() {
        Match newMatch = new Match();
        newMatch.setPassword("secret");
        newMatch.setState(State.ON_GOING);
        newMatch.setPlayersNumber(3);
        newMatch.setRound(2);
        newMatch.setPhase(Phase.MOVING);
        newMatch.setFinalScoreCalculated(true);
        newMatch.setInitialPlayer(player1);
        newMatch.setActualPlayer(player2);
        newMatch.setMatchCreator(user1);

        Match result = matchService.updateEntityFields(newMatch, match);

        assertThat(result.getPassword()).isEqualTo("secret");
        assertThat(result.getState()).isEqualTo(State.ON_GOING);
        assertThat(result.getPlayersNumber()).isEqualTo(3);
        assertThat(result.getRound()).isEqualTo(2);
        assertThat(result.getPhase()).isEqualTo(Phase.MOVING);
        assertThat(result.getFinalScoreCalculated()).isTrue();
        assertThat(result.getInitialPlayer()).isEqualTo(player1);
        assertThat(result.getActualPlayer()).isEqualTo(player2);
        assertThat(result.getMatchCreator()).isEqualTo(user1);
    }

    @Test
    void testNotificationMethods() {
        MatchDTO matchDTO = new MatchDTO();
        matchDTO.setId(1);
        when(matchMapper.toDTO(match)).thenReturn(matchDTO);

        matchService.notifyMatchUpdate(match);
        verify(messagingTemplate).convertAndSend("/topic/match/update/1", matchDTO);

        matchService.notifyMatchUpdateDTO(matchDTO);
        verify(messagingTemplate, org.mockito.Mockito.times(2)).convertAndSend("/topic/match/update/1", matchDTO);

        matchService.notifyMatchUpdateDashboard(match);
        verify(messagingTemplate).convertAndSend(org.mockito.ArgumentMatchers.eq("/topic/matches/dashboard"),
                org.mockito.ArgumentMatchers.any(DashboardMatchDTO.class));

        matchService.notifyMatchStarts(1);
        verify(messagingTemplate).convertAndSend("/topic/match/start/1", "Navigate to game screen");
    }

    @Test
    void testFindAllAsDashboardDTOAndToDTO() {
        DashboardMatchDTO dashDTO = new DashboardMatchDTO(1, "m1", "pass", State.WAITING, 2);
        when(matchRepository.findAllAsDashboardDTO()).thenReturn(List.of(dashDTO));
        assertThat(matchService.findAllAsDashboardDTO()).containsExactly(dashDTO);

        DashboardMatchDTO converted = matchService.toDashboardDTO(match);
        assertThat(converted.getId()).isEqualTo(1);
        assertThat(converted.getName()).isEqualTo("Test Match");

        MatchDTO dto = new MatchDTO();
        when(matchMapper.toDTO(match)).thenReturn(dto);
        assertThat(matchService.toDTO(match)).isEqualTo(dto);
    }

    @Test
    @DisplayName("Should build Match with creator, trimmed fields, and initial state")
    void testCreateMatchWMatchCreator() {
        CreateMatchRequest request = new CreateMatchRequest("  NewMatch  ", "  pass  ");

        Match created = matchService.createMatchWMatchCreator(user1, request);

        assertThat(created.getName()).isEqualTo("NewMatch");
        assertThat(created.getPassword()).isEqualTo("pass");
        assertThat(created.getMatchCreator()).isEqualTo(user1);
        assertThat(created.getState()).isEqualTo(State.WAITING);
        assertThat(created.getPhase()).isEqualTo(Phase.TILES);
        assertThat(created.getPlayersNumber()).isZero();
        assertThat(created.getRound()).isZero();
        assertThat(created.getFinalScoreCalculated()).isFalse();
    }

    @Test
    @DisplayName("Should set ON_GOING state, initial/actual player, and playersNumber when starting")
    void testStartGame() {
        Match started = matchService.startGame(match, List.of(player1, player2));

        assertThat(started.getState()).isEqualTo(State.ON_GOING);
        assertThat(started.getActualPlayer()).isEqualTo(player1);
        assertThat(started.getInitialPlayer()).isEqualTo(player1);
        assertThat(started.getPlayersNumber()).isEqualTo(2);
    }

    @Test
    @DisplayName("Should rotate initialPlayer to the next alive player")
    void testChangeInitialPlayer() {
        match.setInitialPlayer(player1);

        Match updated = matchService.changeInitialPlayer(match, List.of(player1, player2));

        assertThat(updated.getInitialPlayer()).isEqualTo(player2);
    }

    @Test
    @DisplayName("Match.isPlayerTurn should pass for actualPlayer and throw NotValidMoveException for others")
    void testMatchIsPlayerTurn() {
        assertThatNoException().isThrownBy(() -> match.isPlayerTurn(player1));

        assertThatThrownBy(() -> match.isPlayerTurn(player2))
                .isInstanceOf(NotValidMoveException.class)
                .hasMessageContaining("It is not your turn!");

        match.setActualPlayer(null);
        assertThatThrownBy(() -> match.isPlayerTurn(player2))
                .isInstanceOf(NotValidMoveException.class)
                .hasMessageContaining("It is not your turn!");
    }

    @Test
    @DisplayName("Match.checkEnterSpawn should throw before round 6 and pass from round 6")
    void testMatchCheckEnterSpawn() {
        match.setRound(5);
        assertThatThrownBy(() -> match.checkEnterSpawn())
                .isInstanceOf(NotValidMoveException.class)
                .hasMessageContaining("You cannot enter spawn until round 6!");

        match.setRound(6);
        assertThatNoException().isThrownBy(() -> match.checkEnterSpawn());
    }
}
