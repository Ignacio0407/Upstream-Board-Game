package upstream.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import upstream.exceptions.NotValidMoveException;
import upstream.coordinate.Coordinate;
import upstream.match.dto.CreateMatchRequest;
import upstream.match.dto.DashboardMatchDTO;
import upstream.match.dto.MatchDTO;
import upstream.player.Player;
import upstream.salmonmatch.SalmonMatch;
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
    private User user2;

    @BeforeEach
    void setUp() {
        user1 = new User();
        user1.setId(1);
        user1.setName("User1");
        user1.setVictories(0);

        user2 = new User();
        user2.setId(2);
        user2.setName("User2");
        user2.setVictories(0);

        player1 = new Player();
        player1.setId(1);
        player1.setPlayerOrder(0);
        player1.setUserPlayer(user1);

        player2 = new Player();
        player2.setId(2);
        player2.setPlayerOrder(1);
        player2.setUserPlayer(user2);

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

    private SalmonMatch spawn(Player player, int y, int salmonsNumber) {
        SalmonMatch salmon = new SalmonMatch();
        salmon.setPlayer(player);
        salmon.setSalmonsNumber(salmonsNumber);
        salmon.setCoordinate(new Coordinate(1, y));
        return salmon;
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

    @Test
    @DisplayName("Winner should be the player with the highest points")
    void findWinnerShouldUseHighestPoints() {
        player1.setPoints(10);
        player2.setPoints(8);

        matchService.findWinner(match, List.of(player1, player2),
                Map.of(player1, Collections.emptyList(), player2, Collections.emptyList()));

        assertThat(user1.getVictories()).isEqualTo(1);
        assertThat(user2.getVictories()).isZero();
    }

    @Test
    @DisplayName("Winner tie-break should use surviving salmon count")
    void findWinnerShouldUseSurvivingSalmonCount() {
        player1.setPoints(10);
        player2.setPoints(10);
        SalmonMatch player1Salmon = spawn(player1, 23, 1);
        SalmonMatch player2Salmon1 = spawn(player2, 23, 1);
        SalmonMatch player2Salmon2 = spawn(player2, 24, 1);

        matchService.findWinner(match, List.of(player1, player2),
                Map.of(player1, List.of(player1Salmon),
                        player2, List.of(player2Salmon1, player2Salmon2)));

        assertThat(user1.getVictories()).isZero();
        assertThat(user2.getVictories()).isEqualTo(1);
    }

    @Test
    @DisplayName("Winner tie-break should use the number of salmon tokens")
    void findWinnerShouldUseSalmonTokenCount() {
        player1.setPoints(10);
        player2.setPoints(10);
        SalmonMatch player1Salmon = spawn(player1, 23, 2);
        SalmonMatch player2Salmon1 = spawn(player2, 23, 1);
        SalmonMatch player2Salmon2 = spawn(player2, 24, 1);

        matchService.findWinner(match, List.of(player1, player2),
                Map.of(player1, List.of(player1Salmon),
                        player2, List.of(player2Salmon1, player2Salmon2)));

        assertThat(user1.getVictories()).isZero();
        assertThat(user2.getVictories()).isEqualTo(1);
    }

    @Test
    @DisplayName("Winner tie-break should use the furthest salmon position")
    void findWinnerShouldUseFurthestPosition() {
        player1.setPoints(10);
        player2.setPoints(10);
        SalmonMatch player1Salmon = spawn(player1, 25, 1);
        SalmonMatch player2Salmon = spawn(player2, 24, 1);

        matchService.findWinner(match, List.of(player1, player2),
                Map.of(player1, List.of(player1Salmon),
                        player2, List.of(player2Salmon)));

        assertThat(user1.getVictories()).isEqualTo(1);
        assertThat(user2.getVictories()).isZero();
    }

    @Test
    @DisplayName("Two-player final tie should award the player without the initial marker")
    void findWinnerShouldUseNonInitialPlayerAsFinalTieBreak() {
        match.setPlayersNumber(2);
        match.setInitialPlayer(player1);
        player1.setPoints(10);
        player2.setPoints(10);
        SalmonMatch player1Salmon = spawn(player1, 23, 1);
        SalmonMatch player2Salmon = spawn(player2, 23, 1);

        matchService.findWinner(match, List.of(player1, player2),
                Map.of(player1, List.of(player1Salmon),
                        player2, List.of(player2Salmon)));

        assertThat(user1.getVictories()).isZero();
        assertThat(user2.getVictories()).isEqualTo(1);
    }
}
