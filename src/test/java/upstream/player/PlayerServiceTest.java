package upstream.player;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import upstream.coordinate.Coordinate;
import upstream.exceptions.InsufficientEnergyException;
import upstream.exceptions.NotValidMoveException;
import upstream.match.Match;
import upstream.player.PlayerService.CreatePlayerTuple;
import upstream.player.PlayerService.NextPlayerResult;
import upstream.player.playerdto.LobbyPlayerDTO;
import upstream.player.playerdto.PlayerDTO;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.user.User;

@ExtendWith(MockitoExtension.class)
class PlayerServiceTest {

    @InjectMocks
    private PlayerService playerService;

    @Mock private PlayerRepository playerRepository;
    @Mock private PlayerMapper playerMapper;
    @Mock private SimpMessagingTemplate messagingTemplate;

    private List<Player> players;
    private Player player;

    @BeforeEach
    void setUp() {
        players = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Player p = new Player();
            p.setId(i + 1);
            p.setPlayerOrder(i);
            players.add(p);
        }
        player = players.get(0);
        player.rechargeEnergy();
        player.setAlive(true);
        player.setPoints(0);
    }

    // ── findNextPlayer ────────────────────────────────────────────────────────

    @ParameterizedTest(name = "Player in index {0} -> next in index {1}")
    @CsvSource({"0,1", "1,2", "2,3", "3,0"})
    void shouldFindNextPlayerInRotation(int currentIndex, int expectedNextIndex) {
        NextPlayerResult result = playerService.findNextPlayer(
                players.get(currentIndex), players);

        assertThat(result.player().getId()).isEqualTo(players.get(expectedNextIndex).getId());
        assertThat(result.nextIndex()).isEqualTo(expectedNextIndex);
    }

    // ── throwExceptionNotEnoughEnergy ─────────────────────────────────────────

    @Test
    void shouldNotThrowWhenEnergyIsSufficient() {
        player.rechargeEnergy();
        assertThatNoException().isThrownBy(() ->
            playerService.throwExceptionNotEnoughEnergy(player, 5)
        );
    }

    @Test
    void shouldNotThrowWhenEnergyIsExact() {
        player.setEnergy(3);
        assertThatNoException().isThrownBy(() ->
            playerService.throwExceptionNotEnoughEnergy(player, 3)
        );
    }

    @Test
    void shouldThrowWhenEnergyIsInsufficient() {
        player.setEnergy(2);
        assertThatThrownBy(() -> playerService.throwExceptionNotEnoughEnergy(player, 3))
                .isInstanceOf(InsufficientEnergyException.class)
                .hasMessageContaining("Insufficient energy");
    }

    @Test
    void shouldThrowWhenEnergyIsZeroAndMovementRequired() {
        player.setEnergy(0);
        assertThatThrownBy(() -> playerService.throwExceptionNotEnoughEnergy(player, 1))
                .isInstanceOf(InsufficientEnergyException.class);
    }

    // ── checkPlayerFinished ───────────────────────────────────────────────────

    @Test
    void shouldReturnTrueWhenAllSalmonsInSpawn() {
        List<SalmonCoordinateDTO> salmons = List.of(
                new SalmonCoordinateDTO(new Coordinate(1, 21)),
                new SalmonCoordinateDTO(new Coordinate(2, 23))
        );

        assertThat(playerService.checkPlayerFinished(salmons)).isTrue();
    }

    @Test
    void shouldReturnFalseWhenSomeSalmonsStillInRiver() {
        List<SalmonCoordinateDTO> salmons = List.of(
                new SalmonCoordinateDTO(new Coordinate(1, 21)),
                new SalmonCoordinateDTO(new Coordinate(1, 10))
        );

        assertThat(playerService.checkPlayerFinished(salmons)).isFalse();
    }

    @Test
    void shouldReturnFalseWhenNoSalmons() {
        assertThat(playerService.checkPlayerFinished(Collections.emptyList())).isFalse();
    }

    @Test
    void shouldUpdatePlayerStatusesFromPreloadedSalmonCoordinates() {
        Player deadPlayer = players.get(0);
        Player finishedPlayer = players.get(1);
        Player activePlayer = players.get(2);
        deadPlayer.setAlive(true);
        deadPlayer.setEnergy(4);
        finishedPlayer.setAlive(true);
        finishedPlayer.setEnergy(3);
        activePlayer.setAlive(true);
        activePlayer.setEnergy(2);

        Map<Integer, List<SalmonCoordinateDTO>> salmonsByPlayerId = Map.of(
                deadPlayer.getId(), Collections.emptyList(),
                finishedPlayer.getId(), List.of(new SalmonCoordinateDTO(new Coordinate(1, 21))),
                activePlayer.getId(), List.of(new SalmonCoordinateDTO(new Coordinate(1, 10)))
        );

        playerService.checkPlayersDeadOrFinished(
                List.of(deadPlayer, finishedPlayer, activePlayer), salmonsByPlayerId);

        assertThat(deadPlayer.getAlive()).isFalse();
        assertThat(deadPlayer.getEnergy()).isZero();
        assertThat(deadPlayer.getPlayerOrder()).isEqualTo(10);
        assertThat(finishedPlayer.getEnergy()).isZero();
        assertThat(activePlayer.getAlive()).isTrue();
        assertThat(activePlayer.getEnergy()).isEqualTo(2);
    }

    @Test
    void shouldFindAlivePlayersWithSalmonsInRiverOrSeaFromPreloadedCoordinates() {
        Player seaPlayer = players.get(0);
        Player riverPlayer = players.get(1);
        Player spawnPlayer = players.get(2);
        Player deadPlayer = players.get(3);
        seaPlayer.setAlive(true);
        riverPlayer.setAlive(true);
        spawnPlayer.setAlive(true);
        deadPlayer.setAlive(false);

        Map<Integer, List<SalmonCoordinateDTO>> salmonsByPlayerId = Map.of(
                seaPlayer.getId(), List.of(new SalmonCoordinateDTO(null)),
                riverPlayer.getId(), List.of(new SalmonCoordinateDTO(new Coordinate(1, 10))),
                spawnPlayer.getId(), List.of(new SalmonCoordinateDTO(new Coordinate(1, 21))),
                deadPlayer.getId(), List.of(new SalmonCoordinateDTO(new Coordinate(1, 10)))
        );

        assertThat(playerService.findAlivePlayersWithSalmonsInRiverOrSea(
                players, salmonsByPlayerId)).containsExactly(seaPlayer, riverPlayer);
    }

    // ── checkPlayerIsDead ─────────────────────────────────────────────────────

    @Test
    void shouldReturnTrueWhenNoSalmonsRemain() {
        assertThat(playerService.checkPlayerIsDead(Collections.emptyList())).isTrue();
    }

    @Test
    void shouldReturnFalseWhenSalmonsRemain() {
        List<SalmonCoordinateDTO> salmons = List.of(
                new SalmonCoordinateDTO(new Coordinate(1, 10))
        );

        assertThat(playerService.checkPlayerIsDead(salmons)).isFalse();
    }

    // ── checkPlayerNoEnergy ───────────────────────────────────────────────────

    @Test
    void shouldReturnTrueWhenEnergyIsZero() {
        player.setEnergy(0);
        assertThat(playerService.checkPlayerNoEnergy(player)).isTrue();
    }

    @Test
    void shouldReturnFalseWhenEnergyIsPositive() {
        player.setEnergy(3);
        assertThat(playerService.checkPlayerNoEnergy(player)).isFalse();
    }

    // ── setPlayerDead ─────────────────────────────────────────────────────────

    @Test
    void shouldSetPlayerDeadCorrectly() {
        player.setAlive(true);
        player.setEnergy(3);

        playerService.setPlayerDead(player);

        assertThat(player.getAlive()).isFalse();
        assertThat(player.getEnergy()).isZero();
        assertThat(player.getPlayerOrder()).isEqualTo(10);
        verify(playerRepository).save(player);
    }

    // ── setPlayerNoEnergy ─────────────────────────────────────────────────────

    @Test
    void shouldSetPlayerEnergyToZeroWhenFinished() {
        player.setEnergy(3);

        playerService.setPlayerNoEnergy(player);

        assertThat(player.getEnergy()).isZero();
        verify(playerRepository).save(player);
    }

    @Test
    void testFindPlayersByMatchAndDTO() {
        when(playerRepository.findByMatchId(10)).thenReturn(List.of(player));
        assertThat(playerService.findPlayersByMatch(10)).containsExactly(player);

        PlayerDTO dto = new PlayerDTO();
        when(playerRepository.findPlayersByMatchAsDTO(10)).thenReturn(List.of(dto));
        assertThat(playerService.findPlayersByMatchAsDTO(10)).containsExactly(dto);

        when(playerRepository.findByUserPlayer_IdAndMatch_Id(1, 10)).thenReturn(player);
        assertThat(playerService.findPlayerByUserAndMatch(1, 10)).isEqualTo(player);

        when(playerRepository.findByMatchIdAndAliveTrue(10)).thenReturn(List.of(player));
        assertThat(playerService.findAlivePlayersByMatch(10)).containsExactly(player);
    }

    @Test
    void testFindAlivePlayersByMatchSortedPlayerOrder() {
        when(playerRepository.findByMatchIdAndAliveTrueOrderByPlayerOrderAsc(10)).thenReturn(List.of(player));
        assertThat(playerService.findAlivePlayersByMatchSortedPlayerOrder(10)).containsExactly(player);
    }

    @Test
    void testUpdateEntityFields() {
        Player playerToUpdate = new Player();
        Player newPlayer = new Player();
        newPlayer.setName("NewName");
        newPlayer.setColor(Color.RED);
        newPlayer.setAlive(true);
        newPlayer.setEnergy(4);
        newPlayer.setPoints(10);
        newPlayer.setPlayerOrder(2);

        Player result = playerService.updateEntityFields(playerToUpdate, newPlayer);

        assertThat(result.getName()).isEqualTo("NewName");
        assertThat(result.getColor()).isEqualTo(Color.RED);
        assertThat(result.getAlive()).isTrue();
        assertThat(result.getEnergy()).isEqualTo(4);
        assertThat(result.getPoints()).isEqualTo(10);
        assertThat(result.getPlayerOrder()).isEqualTo(2);
    }

    @Test
    void testIsUserInMatch() {
        when(playerRepository.existsByUsernameAndMatchId("user1", 5)).thenReturn(true);
        assertThat(playerService.isUserInMatch("user1", 5)).isTrue();
    }

    @Test
    void testNotificationAndMapperMethods() {
        PlayerDTO dto = new PlayerDTO();
        when(playerRepository.findByMatchIdOrderByPlayerOrderAscAsDTO(5)).thenReturn(List.of(dto));
        playerService.notifyPlayersUpdate(5);
        verify(messagingTemplate).convertAndSend("/topic/players/5", List.of(dto));

        LobbyPlayerDTO lobbyDto = new LobbyPlayerDTO();
        lobbyDto.setMatchId(5);
        playerService.notifyNewPlayer(lobbyDto);
        verify(messagingTemplate).convertAndSend("/topic/match/newPlayer/5", lobbyDto);

        when(playerMapper.toLobby(player)).thenReturn(lobbyDto);
        assertThat(playerService.toLobby(player)).isEqualTo(lobbyDto);

        when(playerMapper.toDTO(player)).thenReturn(dto);
        assertThat(playerService.toDTO(player)).isEqualTo(dto);
    }

    @Test
    void testCreatePlayerInMatch() {
        Match match = new Match();
        match.setPlayersNumber(1);
        User user = new User();
        user.setName("Alice");

        CreatePlayerTuple tuple = playerService.createPlayerInMatch(match, user, Color.RED);

        assertThat(tuple.match().getPlayersNumber()).isEqualTo(2);
        assertThat(tuple.player().getName()).isEqualTo("Alice");
        assertThat(tuple.player().getColor()).isEqualTo(Color.RED);
        assertThat(tuple.player().getEnergy()).isEqualTo(5);
        assertThat(tuple.player().getPlayerOrder()).isEqualTo(1);
        assertThat(tuple.player().getAlive()).isTrue();
    }

    @Test
    void testSetEnergyToZero_SuccessAndNotPlayersTurn() {
        Match match = new Match();
        match.setActualPlayer(player);
        player.setMatch(match);

        when(playerRepository.findById(1)).thenReturn(Optional.of(player));

        playerService.setEnergyToZero(1);
        assertThat(player.getEnergy()).isZero();
        verify(playerRepository).save(player);

        Player otherPlayer = new Player();
        otherPlayer.setId(2);
        match.setActualPlayer(otherPlayer);

        assertThatThrownBy(() -> playerService.setEnergyToZero(1))
                .isInstanceOf(NotValidMoveException.class)
                .hasMessageContaining("It is not your turn!");
    }

    @Test
    void testRegenerateEnergy() {
        player.setEnergy(1);
        when(playerRepository.findById(1)).thenReturn(Optional.of(player));
        PlayerDTO dto = new PlayerDTO();
        when(playerMapper.toDTO(player)).thenReturn(dto);

        PlayerDTO result = playerService.regenerateEnergy(1);

        assertThat(player.getEnergy()).isEqualTo(5);
        assertThat(result).isEqualTo(dto);
        verify(playerRepository).save(player);
    }
}
