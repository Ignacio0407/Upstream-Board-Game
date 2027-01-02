package upstream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import upstream.GameService.MatchDashboardUpdatedEvent;
import upstream.GameService.MatchStartedEvent;
import upstream.GameService.TileUpdatedEvent;
import upstream.GameService.MatchUpdatedEvent;
import upstream.GameService.MoveRequest;
import upstream.GameService.PlayerUpdateEvent;
import upstream.GameService.PlayersUpdatedEvent;
import upstream.GameService.SalmonSpawnUpdateEvent;
import upstream.GameService.TilesAndSalmonsDeltaEvent;
import upstream.GameService.TilesAndSalmonsUpdatedEvent;
import upstream.coordinate.Coordinate;
import upstream.exceptions.ConflictException;
import upstream.exceptions.InsufficientEnergyException;
import upstream.exceptions.NotValidMoveException;
import upstream.exceptions.ResourceNotFoundException;
import upstream.match.Match;
import upstream.match.MatchService;
import upstream.match.Phase;
import upstream.match.State;
import upstream.match.dto.CreateMatchRequest;
import upstream.match.dto.MatchDTO;
import upstream.tile.Tile;
import upstream.tile.TileService;
import upstream.tile.dto.TileCoordinateDTO;
import upstream.tile.dto.TileDTO;
import upstream.tile.dto.PlaceTileRequest;
import upstream.player.Color;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.player.PlayerService.CreatePlayerTuple;
import upstream.player.PlayerService.NextPlayerResult;
import upstream.player.playerdto.CreatePlayerRequest;
import upstream.player.playerdto.LobbyPlayerDTO;
import upstream.salmon.Salmon;
import upstream.salmon.SalmonMapper;
import upstream.salmon.SalmonRepository;
import upstream.salmon.SalmonService;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.salmon.dto.SalmonDTO;
import upstream.tile.TileType;
import upstream.user.User;
import upstream.user.UserService;
import upstream.userachievement.UserAchievementService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Game Service Tests")
class GameServiceTest {

    @InjectMocks
    private GameService gameService;

    @Mock private MatchService matchService;
    @Mock private PlayerService playerService;
    @Mock private TileService tileService;
    @Mock private SalmonService salmonService;
    @Mock private UserService userService;
    @Mock private UserAchievementService userAchievementService;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private ApplicationEventPublisher eventPublisher;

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
        user1.setPlayedgames(0);
        user1.setVictories(0);
        user1.setTotalpoints(0);

        user2 = new User();
        user2.setId(2);
        user2.setName("User2");
        user2.setPlayedgames(0);
        user2.setVictories(0);
        user2.setTotalpoints(0);

        player1 = new Player();
        player1.setId(1);
        player1.setUserPlayer(user1);
        player1.setPlayerOrder(0);
        player1.rechargeEnergy();
        player1.setAlive(true);
        player1.setPoints(0);

        player2 = new Player();
        player2.setId(2);
        player2.setUserPlayer(user2);
        player2.setPlayerOrder(1);
        player2.rechargeEnergy();
        player2.setAlive(true);
        player2.setPoints(0);

        match = new Match();
        match.setId(1);
        match.setName("Test Match");
        match.setState(State.WAITING);
        match.setRound(0);
        match.setPhase(Phase.TILES);
        match.setActualPlayer(player1);
        match.setInitialPlayer(player1);
        match.setFinalScoreCalculated(false);

        player1.setMatch(match);
        player2.setMatch(match);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ==========================================
    // HELPER STUB METHODS
    // ==========================================

    private void stubAuthenticatedUser(String username, User user, Player player) {
        Authentication authentication = mock(Authentication.class);
        SecurityContext securityContext = mock(SecurityContext.class);
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);
        when(authentication.getName()).thenReturn(username);
        when(userService.findUserByName(username)).thenReturn(user);
        lenient().when(playerService.findPlayerByUserAndMatch(user.getId(), match.getId())).thenReturn(player);
    }

    private void stubChangePhaseBase(Phase phase, int round) {
        match.setPhase(phase);
        match.setRound(round);
        match.setActualPlayer(player1);
        when(matchService.findById(1)).thenReturn(match);
        when(playerService.findById(1)).thenReturn(player1);
        when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));
        lenient().when(playerService.findAlivePlayersWithSalmonsInRiverOrSea(any(), any()))
                .thenReturn(List.of(player1, player2));
        lenient().when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1))
                .thenReturn(Collections.emptyList());
        lenient().when(salmonService.findByPlayerIdAsCoordinateDTO(any()))
                .thenReturn(List.of(new SalmonCoordinateDTO(new Coordinate(1, 1))));
    }

    private void stubEndRound(List<Tile> tiles, List<Salmon> salmons) {
        when(tileService.findByMatchId(1)).thenReturn(tiles);
        when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());
        when(salmonService.findAllFromMatch(1)).thenReturn(salmons);
        when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));
    }

    private void stubFinalScore(List<Salmon> player1Salmons, List<Salmon> player2Salmons) {
        when(matchService.findById(1)).thenReturn(match);
        when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

        List<Salmon> spawnSalmons = new ArrayList<>();
        for (Salmon salmon : player1Salmons) {
            salmon.setPlayer(player1);
            salmon.setMatch(match);
            spawnSalmons.add(salmon);
        }
        for (Salmon salmon : player2Salmons) {
            salmon.setPlayer(player2);
            salmon.setMatch(match);
            spawnSalmons.add(salmon);
        }

        lenient().when(salmonService.findFromGameInSpawn(1)).thenReturn(spawnSalmons);
        lenient().when(salmonService.findPointsFromAllSalmonInSpawn(any())).thenAnswer(invocation -> {
            Salmon salmon = invocation.getArgument(0);
            Coordinate coordinate = salmon.getCoordinate();
            return coordinate != null && coordinate.y() != null && coordinate.y() > 20
                    ? coordinate.y() - 20
                    : 0;
        });
        when(matchService.save(match)).thenReturn(match);
        when(matchService.toDTO(match)).thenReturn(new MatchDTO());
    }

    private List<TileCoordinateDTO> createDummyTilesList(int size) {
        return IntStream.range(0, size)
                .mapToObj(i -> new TileCoordinateDTO(i, new Coordinate(null, null))).toList();
    }

    // ==========================================
    // 1. MATCH CREATION & STARTUP
    // ==========================================

    @Nested
    @DisplayName("1. Match Creation & Startup")
    class MatchCreationAndStartupTests {

        @Test
        @DisplayName("Should successfully create a match with given name and password")
        void shouldCreateMatchWithNameAndPassword() {
            CreateMatchRequest req = new CreateMatchRequest("New match", "1234");
            MatchDTO expectedDto = new MatchDTO();

            when(userService.findById(1)).thenReturn(user1);
            when(matchService.createMatchWMatchCreator(user1, req)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(expectedDto);

            MatchDTO result = gameService.createMatchWMatchCreator(1, req);

            assertThat(result).isEqualTo(expectedDto);
            verify(matchService).save(match);
            verify(eventPublisher).publishEvent(any(MatchDashboardUpdatedEvent.class));
        }

        @Test
        @DisplayName("Should change match state to ON_GOING when starting the game")
        void shouldStartGameAndSetOnGoingState() {
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));
            when(matchService.startGame(match, List.of(player1, player2))).thenAnswer(inv -> {
                match.setState(State.ON_GOING);
                match.setActualPlayer(player1);
                match.setInitialPlayer(player1);
                match.setPlayersNumber(2);
                return match;
            });

            gameService.startGame(1);

            assertThat(match.getState()).isEqualTo(State.ON_GOING);
            assertThat(match.getActualPlayer()).isEqualTo(player1);
            assertThat(match.getInitialPlayer()).isEqualTo(player1);
            assertThat(match.getPlayersNumber()).isEqualTo(2);
            verify(matchService).save(match);
            verify(eventPublisher).publishEvent(any(MatchUpdatedEvent.class));
            verify(eventPublisher).publishEvent(any(MatchDashboardUpdatedEvent.class));
        }

        @Test
        @DisplayName("Should throw exception if trying to start a non-existent match")
        void shouldThrowWhenStartingNonExistentMatch() {
            when(matchService.findById(999)).thenThrow(new ResourceNotFoundException("Match not found"));

            assertThatThrownBy(() -> gameService.startGame(999))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    // ==========================================
    // 2. TURN & PHASE MANAGEMENT
    // ==========================================

    @Nested
    @DisplayName("2. Turn & Phase Management")
    class TurnAndPhaseManagementTests {

        @Test
        @DisplayName("Should throw exception if a player tries to play out of turn")
        void shouldThrowWhenNotPlayersTurn() {
            match.setActualPlayer(player2);
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findById(1)).thenReturn(player1);

            assertThatThrownBy(() -> gameService.changePhase(1, 1))
                    .isInstanceOf(NotValidMoveException.class)
                    .hasMessageContaining("It is not your turn!");
        }

        @Test
        @DisplayName("Should successfully rotate the initial player to the next one")
        void shouldRotateInitialPlayerToNext() {
            match.setInitialPlayer(player1);
            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1))
                    .thenReturn(List.of(player1, player2));
            when(matchService.changeInitialPlayer(match, List.of(player1, player2))).thenAnswer(inv -> {
                match.setInitialPlayer(player2);
                return match;
            });

            gameService.changeInitialPlayer(match);

            assertThat(match.getInitialPlayer()).isEqualTo(player2);
            verify(matchService).save(match);
        }

        @Test
        @DisplayName("Tiles phase (Round 0): Should rotate turn but keep Phase and Round intact")
        void shouldChangeTurnDuringTilesPhaseRoundZero() {
            stubChangePhaseBase(Phase.TILES, 0);

            List<TileCoordinateDTO> tilesLeft = createDummyTilesList(16);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(tilesLeft);

            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player1, player2));
            when(playerService.findNextPlayer(player1, List.of(player1, player2)))
                    .thenReturn(new NextPlayerResult(player2, 1));

            when(tileService.findByMatchId(1)).thenReturn(List.of(new Tile()));
            when(salmonService.findAllFromMatch(1)).thenReturn(List.of(new Salmon()));
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player2);
            assertThat(match.getPhase()).isEqualTo(Phase.TILES);
            assertThat(match.getRound()).isZero();
            verify(tileService, times(1)).findByMatchIdNoCoordAsTileCoordinateDTO(1);
        }

        @Test
        @DisplayName("Moving phase: Should NOT change turn if current player still has energy")
        void shouldNotChangeTurnDuringMovingPhaseIfEnergyRemains() {
            stubChangePhaseBase(Phase.MOVING, 1);
            player1.setEnergy(4);

            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(playerService.checkPlayerNoEnergy(player1)).thenReturn(false);

            stubEndRound(List.of(new Tile()), List.of(new Salmon()));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player1);
            assertThat(match.getPhase()).isEqualTo(Phase.MOVING);
        }

        @Test
        @DisplayName("Tiles phase: Should transition to Moving Phase and recharge energy when out of tiles")
        void shouldChangeToMovingAndRechargeWhenNoTilesLeft() {
            stubChangePhaseBase(Phase.TILES, 1);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1))
                    .thenReturn(Collections.emptyList());
            stubEndRound(List.of(new Tile()), List.of(new Salmon()));

            gameService.changePhase(1, 1);

            assertThat(match.getPhase()).isEqualTo(Phase.MOVING);
            assertThat(player1.getEnergy()).isEqualTo(5);
            assertThat(player2.getEnergy()).isEqualTo(5);
            assertThat(match.getActualPlayer()).isEqualTo(player1);
        }

        @Test
        @DisplayName("Moving phase: Should rotate turn when player completely depletes energy")
        void shouldChangeTurnWhenPlayerHasNoEnergy() {
            player1.setEnergy(0);
            stubChangePhaseBase(Phase.MOVING, 1);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(playerService.checkPlayerNoEnergy(player1)).thenReturn(true);
            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player1, player2));
            when(playerService.findNextPlayer(player1, List.of(player1, player2)))
                    .thenReturn(new NextPlayerResult(player2, 1));

            stubEndRound(List.of(new Tile()), List.of(new Salmon()));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player2);
        }

        @Test
        @DisplayName("Should immediately pass turn and update status if a player dies mid-game")
        void shouldChangeTurnWhenPlayerDies() {
            stubChangePhaseBase(Phase.MOVING, 1);
            when(salmonService.findByPlayerIdAsCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(playerService.checkPlayerIsDead(Collections.emptyList())).thenReturn(true);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());

            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player2));
            when(playerService.findNextPlayer(player1, List.of(player2)))
                    .thenReturn(new NextPlayerResult(player2, 0));

            stubEndRound(List.of(new Tile()), List.of(new Salmon()));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player2);
            verify(playerService).markPlayerDead(player1);
        }

        @Test
        @DisplayName("NoMoreTilesToPlacePlayers: Should advance spawn salmons and increment round when all players out of energy")
        void testChangePhase_NoMoreTilesToPlacePlayers_WithSpawnSalmons() {
            stubChangePhaseBase(Phase.MOVING, 1);
            player1.setEnergy(0);
            player2.setEnergy(0);

            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(playerService.checkPlayerNoEnergy(player1)).thenReturn(true);

            Salmon sSpawn = new Salmon();
            sSpawn.setId(10);
            sSpawn.setCoordinate(new Coordinate(1, 22));
            SalmonDTO spawnDto = new SalmonDTO();
            when(salmonService.findFromGameInSpawnExceptLast(1)).thenReturn(List.of(sSpawn));
            when(salmonService.toDTOList(List.of(sSpawn))).thenReturn(List.of(spawnDto));
            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player1, player2));
            lenient().when(playerService.findNextPlayer(player1, List.of(player1, player2)))
                    .thenReturn(new NextPlayerResult(player2, 1));
            stubEndRound(List.of(new Tile()), List.of(new Salmon()));

            gameService.changePhase(1, 1);

            assertThat(sSpawn.getCoordinate().y()).isEqualTo(23);
            verify(salmonService, times(1)).saveAll(List.of(sSpawn));
            verify(matchService, times(1)).save(match);
            verify(eventPublisher).publishEvent(new SalmonSpawnUpdateEvent(1, List.of(spawnDto)));
        }

        @Test
        void shouldPreserveLateRoundPhaseLogicWhenUnplacedTilesExist() {
            stubChangePhaseBase(Phase.MOVING, 9);
            player1.setEnergy(0);
            player2.setEnergy(0);
            stubEndRound(List.of(new Tile()), List.of(new Salmon()));
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1))
                    .thenReturn(List.of(new TileCoordinateDTO(1, null)));
            when(playerService.checkPlayerNoEnergy(player1)).thenReturn(true);
            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1))
                    .thenReturn(List.of(player1, player2));
            when(playerService.findNextPlayer(player1, List.of(player1, player2)))
                    .thenReturn(new NextPlayerResult(player2, 1));

            gameService.changePhase(1, 1);

            assertThat(match.getRound()).isEqualTo(10);
            verify(tileService, times(1)).findByMatchIdNoCoordAsTileCoordinateDTO(1);
        }

        @Test
        @DisplayName("Should recharge energy when no tiles remain in TILES phase")
        void testChangePhase_NoMoreTilesToPlaceRechargeEnergy() {
            stubChangePhaseBase(Phase.TILES, 3);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(List.of());
            stubEndRound(List.of(new Tile()), List.of(new Salmon()));

            gameService.changePhase(1, 1);

            assertThat(match.getPhase()).isEqualTo(Phase.MOVING);
            assertThat(match.getActualPlayer()).isEqualTo(player1);
            assertThat(player1.getEnergy()).isEqualTo(5);
            verify(playerService, times(1)).saveAll(List.of(player1, player2));
            verify(matchService, times(1)).save(match);
            verify(salmonService, times(1)).findByPlayerIdAsCoordinateDTO(1);
            verify(salmonService, times(1)).findByPlayerIdAsCoordinateDTO(2);
            verify(tileService, times(1)).findByMatchIdNoCoordAsTileCoordinateDTO(1);
        }
    }

    // ==========================================
    // 3. END ROUND MECHANICS
    // ==========================================

    @Nested
    @DisplayName("3. End Round Mechanics (Board Evolution)")
    class EndRoundMechanicsTests {

        @Test
        @DisplayName("Round 2 (Early-Game): Deletes salmons that failed to leave the ocean")
        void shouldDeleteSalmonsInOceanOnRoundTwo() {
            stubChangePhaseBase(Phase.MOVING, 2);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());

            Salmon salmonInOcean = new Salmon();
            salmonInOcean.setPlayer(player1);
            salmonInOcean.setMatch(match);
            salmonInOcean.setCoordinate(null);

            stubEndRound(Collections.emptyList(), List.of(salmonInOcean));

            gameService.changePhase(1, 1);

            verify(salmonService).deleteAllInBatch(List.of(salmonInOcean));
            verify(playerService).checkPlayersDeadOrFinished(
                    eq(List.of(player1, player2)),
                    argThat(salmons -> salmons.get(player1.getId()).isEmpty()));
        }

        @Test
        @DisplayName("Mid-Game: Recharges players energy on tile milestone")
        void shouldMoveRiverAndRechargeEnergyDuringMidGameEndRound() {
            stubChangePhaseBase(Phase.TILES, 3);
            List<TileCoordinateDTO> tilesLeft = createDummyTilesList(14);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(tilesLeft);

            Tile tileToMove = new Tile(); tileToMove.setCoordinate(new Coordinate(1, 5));
            Tile tileToDelete = new Tile(); tileToDelete.setCoordinate(new Coordinate(1, 0));

            Salmon salmonToMove = new Salmon(); salmonToMove.setPlayer(player1); salmonToMove.setCoordinate(new Coordinate(1, 3));
            Salmon salmonToDelete = new Salmon(); salmonToDelete.setPlayer(player1); salmonToDelete.setCoordinate(new Coordinate(1, 0));

            when(tileService.findByMatchId(1)).thenReturn(List.of(tileToMove, tileToDelete));
            when(salmonService.findAllFromMatch(1)).thenReturn(List.of(salmonToMove, salmonToDelete));
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            gameService.changePhase(1, 1);

            assertThat(player1.getEnergy()).isEqualTo(5);
            assertThat(player2.getEnergy()).isEqualTo(5);
            assertThat(match.getPhase()).isEqualTo(Phase.MOVING);
            assertThat(tileToMove.getCoordinate()).isEqualTo(new Coordinate(1, 5));
            assertThat(salmonToMove.getCoordinate()).isEqualTo(new Coordinate(1, 3));
        }

        @Test
        @DisplayName("Late-Game (>7): Deletes outdated tiles and salmons out of the game range")
        void shouldDeleteOutdatedTilesAndSalmonsWhenRoundGreaterThanSeven() {
            stubChangePhaseBase(Phase.MOVING, 9);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());

            Tile oldTile = new Tile(); oldTile.setId(10); oldTile.setCoordinate(new Coordinate(1, 1));
            Salmon oldSalmon = new Salmon(); oldSalmon.setId(20); oldSalmon.setPlayer(player1); oldSalmon.setCoordinate(new Coordinate(1, 1));

            Tile validTile = new Tile(); validTile.setId(11); validTile.setCoordinate(new Coordinate(1, 2));
            Salmon validSalmon = new Salmon(); validSalmon.setId(21); validSalmon.setPlayer(player1); validSalmon.setCoordinate(new Coordinate(1, 2));

            stubEndRound(List.of(oldTile, validTile), List.of(oldSalmon, validSalmon));

            gameService.changePhase(1, 1);

            verify(tileService).deleteAllInBatch(List.of(oldTile));
            verify(salmonService).deleteAllInBatch(List.of(oldSalmon));
        }

        @Test
        @DisplayName("endRound Mid-Game direct invocation shifts Y coordinates and deletes Y=0")
        void testEndRound_MidGameExecution() {
            match.setRound(3);
            match.setPhase(Phase.TILES);

            TileCoordinateDTO dtoNoC = new TileCoordinateDTO(1, null);
            List<TileCoordinateDTO> tNoC = IntStream.range(0, 17).mapToObj(i -> dtoNoC).toList();

            Tile tY0 = new Tile();
            tY0.setId(1);
            tY0.setCoordinate(new Coordinate(1, 0));

            Tile tY1 = new Tile();
            tY1.setId(2);
            tY1.setCoordinate(new Coordinate(1, 1));

            when(tileService.findByMatchId(1)).thenReturn(List.of(tY0, tY1));

            Salmon sY0 = new Salmon();
            sY0.setId(10);
            sY0.setMatch(match);
            sY0.setPlayer(player1);
            sY0.setCoordinate(new Coordinate(1, 0));

            Salmon sY1 = new Salmon();
            sY1.setId(11);
            sY1.setMatch(match);
            sY1.setPlayer(player1);
            sY1.setCoordinate(new Coordinate(1, 21));

            when(salmonService.findAllFromMatch(1)).thenReturn(List.of(sY0, sY1));
            ReflectionTestUtils.invokeMethod(gameService, "endRound", match, List.of(player1),
                    tNoC, new HashMap<>(Collections.singletonMap(player1.getId(), Collections.emptyList())));

            verify(salmonService).deleteAllInBatch(List.of(sY0));
            assertThat(sY1.getCoordinate().y()).isEqualTo(20);
            verify(tileService).deleteAllInBatch(List.of(tY0));
            assertThat(tY1.getCoordinate().y()).isZero();
            verify(eventPublisher).publishEvent(new TilesAndSalmonsUpdatedEvent(1));
            verify(playerService).checkPlayersDeadOrFinished(
                    eq(List.of(player1)),
                    argThat(salmons -> salmons.get(player1.getId()).get(0).getCoordinate()
                            .equals(new Coordinate(1, 20))));
        }
    }

    // ==========================================
    // 4. END GAME & SCORING
    // ==========================================

    @Nested
    @DisplayName("4. End Game & Scoring")
    class EndGameAndScoringTests {

        @ParameterizedTest(name = "tiles empty={0}, salmons empty={1}, all dead={2}, all finished={3} -> expected {4}")
        @CsvSource({
            "true,  false, false, false, FINALIZED",
            "false, true,  false, false, FINALIZED",
            "false, false, true,  false, FINALIZED",
            "false, false, false, true,  FINALIZED",
            "false, false, false, false, ON_GOING",
        })
        @DisplayName("Should detect endgame conditions correctly and finalize match")
        void shouldFinalizeMatchWhenEndConditionMet(
                boolean tilesEmpty, boolean salmonsEmpty,
                boolean allDead, boolean allFinished, State expectedState) {

            match.setState(State.ON_GOING);
            stubChangePhaseBase(Phase.MOVING, 3);
            when(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(Collections.emptyList());

            when(tileService.findByMatchId(1))
                    .thenReturn(tilesEmpty ? Collections.emptyList() : List.of(new Tile()));
            when(salmonService.findAllFromMatch(1))
                    .thenReturn(salmonsEmpty ? Collections.emptyList() : List.of(new Salmon()));

            player1.setAlive(!allDead);
            player2.setAlive(!allDead);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            List<SalmonCoordinateDTO> coords = allFinished
                    ? List.of(new SalmonCoordinateDTO(new Coordinate(1, 21)))
                    : List.of(new SalmonCoordinateDTO(new Coordinate(1, 5)));
            lenient().when(salmonService.findByPlayerIdAsCoordinateDTO(any())).thenReturn(coords);
            lenient().when(playerService.checkPlayerFinished(coords)).thenReturn(allFinished);

            gameService.changePhase(1, 1);

            assertThat(match.getState()).isEqualTo(expectedState);
        }

        @ParameterizedTest(name = "y={0}, salmonsNumber={1} -> expectedPoints={2}")
        @CsvSource({
            "21, 1, 2",
            "21, 2, 3",
            "25, 1, 6",
            "25, 2, 7"
        })
        @DisplayName("Should calculate points correctly based on salmon amount and Y position")
        void shouldCalculateFinalScoreCorrectly(int yCoord, int numSalmons, int expectedPoints) {
            Salmon s = new Salmon();
            s.setId(1);
            s.setSalmonsNumber(numSalmons);
            s.setCoordinate(new Coordinate(1, yCoord));
            stubFinalScore(List.of(s), Collections.emptyList());

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(expectedPoints);
            assertThat(user1.getTotalpoints()).isEqualTo(expectedPoints);
            assertThat(user1.getPlayedgames()).isEqualTo(1);
        }

        @Test
        @DisplayName("Should calculate final points for both players")
        void shouldCalculateFinalPointsForBothPlayers() {
            Salmon s1 = new Salmon(); s1.setId(1); s1.setSalmonsNumber(2);
            s1.setCoordinate(new Coordinate(1, 25));
            Salmon s2 = new Salmon(); s2.setId(2); s2.setSalmonsNumber(1);
            s2.setCoordinate(new Coordinate(1, 21));
            stubFinalScore(List.of(s1), List.of(s2));

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(7);
            assertThat(player2.getPoints()).isEqualTo(2);
            assertThat(user1.getTotalpoints()).isEqualTo(7);
            assertThat(user2.getTotalpoints()).isEqualTo(2);
            assertThat(user1.getPlayedgames()).isEqualTo(1);
            assertThat(user2.getPlayedgames()).isEqualTo(1);
        }

        @Test
        @DisplayName("Should update both players and users before final-score completion")
        void shouldUpdateFinalScoreStateBeforeCompletion() {
            Salmon s1 = new Salmon(); s1.setId(1); s1.setSalmonsNumber(2);
            s1.setCoordinate(new Coordinate(1, 25));
            stubFinalScore(List.of(s1), Collections.emptyList());

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(7);
            assertThat(player2.getPoints()).isZero();
            assertThat(user1.getTotalpoints()).isEqualTo(7);
            assertThat(user1.getPlayedgames()).isEqualTo(1);
            assertThat(user2.getPlayedgames()).isEqualTo(1);
        }

        @Test
        @DisplayName("Should throw ConflictException if the match was already calculated")
        void shouldThrowConflictWhenScoreAlreadyCalculated() {
            match.setFinalScoreCalculated(true);
            when(matchService.findById(1)).thenReturn(match);

            assertThatThrownBy(() -> gameService.finalScore(1))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("Should calculate equal final points when salmon totals differ")
        void shouldCalculateFinalPointsForSalmonsOfDifferentCounts() {
            Salmon s1 = new Salmon(); s1.setId(1); s1.setSalmonsNumber(2);
            s1.setCoordinate(new Coordinate(1, 23));
            Salmon s2 = new Salmon(); s2.setId(2); s2.setSalmonsNumber(1);
            s2.setCoordinate(new Coordinate(1, 24));
            stubFinalScore(List.of(s1), List.of(s2));

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(5);
            assertThat(player2.getPoints()).isEqualTo(5);
        }

        @Test
        @DisplayName("Should calculate equal final points when token arrangements differ")
        void shouldCalculateFinalPointsForDifferentTokenArrangements() {
            Salmon s1 = new Salmon(); s1.setId(1); s1.setSalmonsNumber(2);
            s1.setCoordinate(new Coordinate(1, 22));
            Salmon s2a = new Salmon(); s2a.setId(2); s2a.setSalmonsNumber(1);
            s2a.setCoordinate(new Coordinate(1, 21));
            Salmon s2b = new Salmon(); s2b.setId(3); s2b.setSalmonsNumber(1);
            s2b.setCoordinate(new Coordinate(2, 21));
            stubFinalScore(List.of(s1), List.of(s2a, s2b));

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(4);
            assertThat(player2.getPoints()).isEqualTo(4);
        }

        @Test
        @DisplayName("Should calculate different points for furthest spawn positions")
        void shouldCalculateFinalPointsForFurthestPositions() {
            Salmon s1 = new Salmon(); s1.setId(1); s1.setSalmonsNumber(1);
            s1.setCoordinate(new Coordinate(1, 25));
            Salmon s2 = new Salmon(); s2.setId(2); s2.setSalmonsNumber(1);
            s2.setCoordinate(new Coordinate(1, 24));
            stubFinalScore(List.of(s1), List.of(s2));

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(6);
            assertThat(player2.getPoints()).isEqualTo(5);
        }

        @Test
        @DisplayName("Should calculate equal points for a fully tied two-player score")
        void shouldCalculateFinalPointsForAFullTie() {
            match.setPlayersNumber(2);
            match.setInitialPlayer(player1);
            Salmon s1 = new Salmon(); s1.setId(1); s1.setSalmonsNumber(1);
            s1.setCoordinate(new Coordinate(1, 23));
            Salmon s2 = new Salmon(); s2.setId(2); s2.setSalmonsNumber(1);
            s2.setCoordinate(new Coordinate(2, 23));
            stubFinalScore(List.of(s1), List.of(s2));

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(4);
            assertThat(player2.getPoints()).isEqualTo(4);
        }
    }

    // ==========================================
    // 5. PLAYER, TILE & SALMON ORCHESTRATION
    // ==========================================

    @Nested
    @DisplayName("5. Player, Tile & Notification Orchestration")
    class PlayerAndTileOrchestrationTests {

        @Test
        @DisplayName("findMyPlayer - Happy Path: Returns authenticated player")
        void shouldFindMyPlayerSuccessfully() {
            stubAuthenticatedUser("testUser", user1, player1);

            Player result = gameService.findMyPlayer(1);

            assertThat(result).isEqualTo(player1);
            verify(userService).findUserByName("testUser");
        }

        @Test
        @DisplayName("findMyPlayer - Negative Path: Throws when user not found")
        void shouldThrowExceptionWhenUserNotFound() {
            Authentication authentication = mock(Authentication.class);
            SecurityContext securityContext = mock(SecurityContext.class);
            when(securityContext.getAuthentication()).thenReturn(authentication);
            SecurityContextHolder.setContext(securityContext);
            when(authentication.getName()).thenReturn("unknownUser");
            when(userService.findUserByName("unknownUser")).thenThrow(new ResourceNotFoundException("User not found"));

            assertThatThrownBy(() -> gameService.findMyPlayer(99))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("User not found");
        }

        @Test
        void testCreatePlayerInMatch() {
            CreatePlayerRequest req = new CreatePlayerRequest(1, Color.RED);
            LobbyPlayerDTO lobbyDTO = new LobbyPlayerDTO();
            lobbyDTO.setMatchId(1);

            when(userService.findById(1)).thenReturn(user1);
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.createPlayerInMatch(match, user1, Color.RED))
                    .thenReturn(new CreatePlayerTuple(match, player1));
            when(playerService.toLobby(player1)).thenReturn(lobbyDTO);

            LobbyPlayerDTO result = gameService.createPlayerInMatch(1, req);

            assertThat(result).isEqualTo(lobbyDTO);
            verify(matchService).save(match);
            verify(eventPublisher).publishEvent(any(MatchUpdatedEvent.class));
            verify(eventPublisher).publishEvent(any(MatchDashboardUpdatedEvent.class));
            verify(playerService).save(player1);
            verify(eventPublisher).publishEvent(new PlayerUpdateEvent(lobbyDTO));
        }

        @Test
        void testDeleteById() {
            match.setPlayersNumber(3);
            when(playerService.findById(1)).thenReturn(player1);

            gameService.deleteById(1);

            assertThat(match.getPlayersNumber()).isEqualTo(2);
            verify(matchService).save(match);
            verify(eventPublisher).publishEvent(any(MatchUpdatedEvent.class));
            verify(playerService).deleteById(1);
        }

        @Test
        void testNotificationMethods() {
            gameService.notifyPlayerAndMatchUpdate(match);
            verify(matchService).save(match);
            verify(playerService).notifyPlayersUpdate(1);
            verify(matchService).notifyMatchUpdate(match);
        }

        @Test
        void shouldThrowWhenNotPlayersTurnOnUpdateCoordinate() {
            match.setActualPlayer(player2);
            Tile tile = new Tile();
            tile.setId(1);
            tile.setMatch(match);

            when(tileService.findById(1)).thenReturn(tile);
            stubAuthenticatedUser("User1", user1, player1);

            PlaceTileRequest request = new PlaceTileRequest(1, 2, 0);

            assertThatThrownBy(() -> gameService.placeTile(1, request))
                    .isInstanceOf(NotValidMoveException.class)
                    .hasMessageContaining("It is not your turn!");
        }

        @Test
        void shouldUpdateCoordinateAndOrientationSuccessfullyAndNotifyEveryone() {
            Tile tile = new Tile();
            tile.setId(1);
            tile.setMatch(match);
            PlaceTileRequest request = new PlaceTileRequest(2, 0, 3);
            TileDTO dto = new TileDTO();
            dto.setMatchId(1);

            when(tileService.findById(1)).thenReturn(tile);
            stubAuthenticatedUser("User1", user1, player1);
            when(tileService.findByMatchIdWithCoordinate(1)).thenReturn(List.of());
            when(tileService.placeTile(List.of(), tile, match, player1, request))
                    .thenReturn(tile);
            when(tileService.toDTO(tile)).thenReturn(dto);

            gameService.placeTile(1, request);

            verify(tileService).save(tile);
            verify(eventPublisher).publishEvent(new TileUpdatedEvent(dto));
            verify(eventPublisher).publishEvent(new PlayersUpdatedEvent(1));
            verify(eventPublisher).publishEvent(any(MatchUpdatedEvent.class));
        }

        @Test
        void shouldBroadcastRotationWithoutSavingToDatabase() {
            Tile tile = new Tile();
            tile.setId(1);
            tile.setMatch(match);
            TileDTO dto = new TileDTO();
            dto.setMatchId(1);

            when(tileService.findById(1)).thenReturn(tile);
            stubAuthenticatedUser("User1", user1, player1);
            when(tileService.toDTO(tile)).thenReturn(dto);

            gameService.broadcastTileRotation(1, 4);

            assertThat(tile.getOrientation()).isEqualTo(4);
            verify(messagingTemplate).convertAndSend("/topic/tiles/rotation/1", dto);
            verify(tileService, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotPlayersTurnOnBroadcastRotation() {
            match.setActualPlayer(player2);
            Tile tile = new Tile();
            tile.setId(1);
            tile.setMatch(match);

            when(tileService.findById(1)).thenReturn(tile);
            stubAuthenticatedUser("User1", user1, player1);

            assertThatThrownBy(() -> gameService.broadcastTileRotation(1, 3))
                    .isInstanceOf(NotValidMoveException.class)
                    .hasMessageContaining("It is not your turn!");
        }

        @Test
        void shouldCreateMultipleTilesAndNotifyMatchStarts() {
            List<Tile> createdTiles = new java.util.ArrayList<>(List.of(new Tile(), new Tile()));

            when(matchService.findById(1)).thenReturn(match);
            when(tileService.createMultipleTiles(match)).thenReturn(createdTiles);

            gameService.createMultipleTiles(1);

            verify(tileService).saveAll(createdTiles);
            verify(eventPublisher).publishEvent(new MatchStartedEvent(1));
        }

        @Test
        void shouldCreateSalmonesForPlayer() {
            List<Salmon> tokens = List.of(new Salmon(), new Salmon());
            when(playerService.findById(1)).thenReturn(player1);
            when(salmonService.create(player1)).thenReturn(tokens);

            gameService.createSalmonsForPlayer(1);

            verify(salmonService).saveAll(tokens);
        }
    }

    // ==========================================
    // 6. BATCH MOVE: updateCoordinateBatch
    // ==========================================

    @Nested
    @DisplayName("6. Batch Move: updateCoordinateBatch")
    class UpdateCoordinateBatchTests {

        @Mock private SalmonRepository salmonRepository;
        @Mock private SalmonMapper salmonMapper;

        private SalmonService realSalmonService;
        private GameService batchGameService;
        private Salmon salmon;

        @BeforeEach
        void setUpBatch() {
            match.setPhase(Phase.MOVING);
            match.setPlayersNumber(2);
            match.setRound(6);
            match.setActualPlayer(player1);

            realSalmonService = new SalmonService(
                    salmonRepository, salmonMapper, tileService, messagingTemplate);
            batchGameService = new GameService(
                    matchService, playerService, tileService, realSalmonService,
                    userService, userAchievementService, messagingTemplate, eventPublisher);

            lenient().doCallRealMethod().when(playerService).throwExceptionNotEnoughEnergy(any(), any());

            salmon = new Salmon();
            salmon.setId(1);
            salmon.setPlayer(player1);
            salmon.setMatch(match);
            salmon.setSalmonsNumber(2);
            salmon.setSalmonColor(Color.RED);
        }

        private Tile tile(int x, int y, TileType type, int orientation, int capacity, int salmonsNumber) {
            Tile t = new Tile();
            t.setCoordinate(new Coordinate(x, y));
            t.setTileType(type);
            t.setOrientation(orientation);
            t.setCapacity(capacity);
            t.setSalmonsNumber(salmonsNumber);
            t.setMatch(match);
            return t;
        }

        private Tile water(int x, int y) {
            return tile(x, y, TileType.WATER, 0, 10, 0);
        }

        private void stubAuth() {
            stubAuthenticatedUser("User1", user1, player1);
        }

        private void stubBatch(List<Salmon> mySalmons, List<Tile> tiles) {
            stubAuth();
            when(tileService.findByMatchId(match.getId())).thenReturn(tiles);
            when(salmonRepository.findByPlayerId(player1.getId())).thenReturn(mySalmons);
            lenient().when(tileService.findMyTile(any(), any())).thenAnswer(inv -> {
                Coordinate c = inv.getArgument(1);
                if (c == null) return null;
                return tiles.stream()
                        .filter(t -> t.getCoordinate() != null && t.getCoordinate().equals(c))
                        .findFirst().orElse(null);
            });
            lenient().when(salmonRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
            lenient().when(salmonMapper.toDTOList(any())).thenReturn(Collections.emptyList());
        }

        private void stubBatch(Salmon s, List<Tile> tiles) {
            stubBatch(List.of(s), tiles);
        }

        @Nested
        @DisplayName("Entry Guards & Initial Checks")
        class EntryGuards {

            @Test
            @DisplayName("Should return immediately when moves are null or empty")
            void shouldReturnImmediatelyWhenMovesAreNullOrEmpty() {
                batchGameService.updateCoordinateBatch(1, null);
                batchGameService.updateCoordinateBatch(1, List.of());

                verifyNoInteractions(playerService, tileService, matchService, salmonRepository);
            }

            @Test
            @DisplayName("Should throw exception when match phase is not MOVING")
            void shouldThrowWhenPhaseIsNotMoving() {
                match.setPhase(Phase.TILES);
                stubAuth();
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("You cannot do this action in this phase!");
            }

            @Test
            @DisplayName("Should throw exception when it is not the player's turn")
            void shouldThrowWhenItIsNotThePlayersTurn() {
                Player otherPlayer = new Player();
                otherPlayer.setId(99);
                match.setActualPlayer(otherPlayer);
                stubAuth();
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("It is not your turn!");
            }

            @Test
            @DisplayName("Should throw exception when salmon is not found or not owned by player")
            void shouldThrowWhenSalmonInMoveIsNotFoundOrNotOwned() {
                salmon.setCoordinate(null);
                stubBatch(salmon, List.of(water(1, 0)));
                List<MoveRequest> moves = List.of(new MoveRequest(999, 1, 0, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("Salmon not found or not yours");
            }

            @Test
            @DisplayName("Should throw exception when moving to the same coordinate")
            void shouldThrowWhenMovingToSameCoordinate() {
                salmon.setCoordinate(new Coordinate(1, 1));
                stubBatch(salmon, List.of(water(1, 1)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 1, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class);
            }

            @Test
            @DisplayName("Should throw exception when player has no energy left")
            void shouldThrowWhenPlayerHasNoEnergy() {
                player1.setEnergy(0);
                salmon.setCoordinate(null);
                stubBatch(salmon, List.of(water(1, 0)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(InsufficientEnergyException.class);
            }

            @Test
            @DisplayName("Should throw exception when advancing from sea to a Y != 0")
            void shouldThrowWhenFromSeaNotMovingToY0() {
                salmon.setCoordinate(null);
                stubBatch(salmon, List.of(water(1, 1)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 1, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("advance from 1 to 1");
            }

            @Test
            @DisplayName("Should throw exception when moving more than one step in the grid")
            void shouldThrowWhenMovingMoreThanOneStepInTheGrid() {
                salmon.setCoordinate(new Coordinate(1, 1));
                stubBatch(salmon, List.of(water(1, 1), water(1, 3)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 3, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("only move from 1 to 1");
            }
        }

        @Nested
        @DisplayName("Movement from Sea")
        class FromSea {

            @Test
            @DisplayName("Should move from sea to river with a standard cost of 1")
            void shouldMoveFromSeaToRiverWithCost1() {
                salmon.setCoordinate(null);
                stubBatch(salmon, List.of(water(1, 0)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(1, 0));
                assertThat(player1.getEnergy()).isEqualTo(4);
                verify(playerService).throwExceptionNotEnoughEnergy(player1, 1);
            }

            @Test
            @DisplayName("Should jump from sea with cost 3 when Y=0 tile is full")
            void shouldJumpFromSeaWhenY0TileFullAndNextNotFull() {
                salmon.setCoordinate(null);
                Tile fullTile = tile(1, 0, TileType.WATER, 0, 2, 2);
                Tile nextTile = water(1, 1);
                stubBatch(salmon, List.of(fullTile, nextTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(1, 1));
                assertThat(player1.getEnergy()).isEqualTo(2);
            }

            @Test
            @DisplayName("Should throw exception when both sea entry tiles are full")
            void shouldThrowWhenBothSeaTilesAreFull() {
                salmon.setCoordinate(null);
                Tile fullTile = tile(1, 0, TileType.WATER, 0, 2, 2);
                Tile alsoFull = tile(1, 1, TileType.WATER, 0, 2, 2);
                stubBatch(salmon, List.of(fullTile, alsoFull));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("The destination tile and the next are full!");
            }
        }

        @Nested
        @DisplayName("Grid Movement Matrix")
        class GridMovement {

            @ParameterizedTest(name = "Moves to ({0},{1}) | {2}({3}) -> {4}({5}) | energy={6}->{7}, salmons={8}->{9}")
            @CsvSource({
                "1, 2, WATER, 0, WATER, 0, 5, 4, 2, 2",
                "1, 2, WATER, 0, EAGLE, 0, 5, 4, 2, 1",
                "1, 2, WATER, 0, JUMP,  0, 5, 3, 2, 2",
                "1, 2, WATER, 0, BEAR,  0, 5, 3, 2, 1",
                "1, 2, BEAR,  3, WATER, 0, 5, 3, 2, 1",
                "1, 2, BEAR,  3, BEAR,  0, 5, 3, 2, 0",
                "0, 2, WATER, 0, WATER, 0, 5, 4, 2, 2",
                "0, 2, WATER, 0, JUMP,  4, 5, 3, 2, 2",
                "0, 2, WATER, 0, BEAR,  5, 5, 3, 2, 1",
                "0, 2, BEAR,  2, WATER, 0, 5, 3, 2, 1",
                "0, 2, BEAR,  2, BEAR,  5, 5, 3, 2, 0",
                "2, 2, WATER, 0, WATER, 0, 5, 4, 2, 2",
                "2, 2, WATER, 0, JUMP,  1, 5, 3, 2, 2",
                "2, 2, WATER, 0, BEAR,  2, 5, 3, 2, 1",
                "2, 2, BEAR,  4, WATER, 0, 5, 3, 2, 1",
                "2, 2, BEAR,  4, BEAR,  1, 5, 3, 2, 0"
            })
            @DisplayName("Should apply accurate energy and salmon loss rules across the grid")
            void shouldApplyGridMovementRules(int dstX, int dstY, TileType srcType, int srcOrient,
                                              TileType dstType, int dstOrient, int initEnergy,
                                              int expEnergy, int initSalmons, int expSalmons) {
                salmon.setCoordinate(new Coordinate(1, 1));
                salmon.setSalmonsNumber(initSalmons);
                player1.setEnergy(initEnergy);

                Tile src = tile(1, 1, srcType, srcOrient, 10, 1);
                Tile dst = tile(dstX, dstY, dstType, dstOrient, 10, 0);
                stubBatch(salmon, List.of(src, dst));
                List<MoveRequest> moves = List.of(new MoveRequest(1, dstX, dstY, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(player1.getEnergy()).as("energía").isEqualTo(expEnergy);
                assertThat(salmon.getSalmonsNumber()).as("salmones").isEqualTo(expSalmons);
                if (dstType == TileType.EAGLE) {
                    assertThat(dst.getTileType()).isEqualTo(TileType.WATER);
                }
            }

            @Test
            @DisplayName("Should jump over a full tile costing 3 energy")
            void shouldJumpOverFullTileWithCost3() {
                salmon.setCoordinate(new Coordinate(1, 1));
                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile full = tile(1, 2, TileType.WATER, 0, 2, 2);
                Tile next = water(1, 3);
                stubBatch(salmon, List.of(src, full, next));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(1, 3));
                assertThat(player1.getEnergy()).isEqualTo(2);
            }

            @Test
            @DisplayName("Should throw exception when attempting to jump a full tile with insufficient energy")
            void shouldThrowWhenJumpingFullTileWithInsufficientEnergy() {
                player1.setEnergy(2);
                salmon.setCoordinate(new Coordinate(1, 1));
                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile full = tile(1, 2, TileType.WATER, 0, 2, 2);
                Tile next = water(1, 3);
                stubBatch(salmon, List.of(src, full, next));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(InsufficientEnergyException.class);
            }

            @Test
            @DisplayName("Should jump diagonally right and left over full tiles")
            void shouldJumpDiagonallyOverFullTiles() {
                // Moving from (0,1) over full (1,1) -> lands on (2,2)
                salmon.setCoordinate(new Coordinate(0, 1));
                Tile srcLeft = water(0, 1);
                srcLeft.setSalmonsNumber(1);
                Tile fullMid = tile(1, 1, TileType.WATER, 0, 2, 2);
                Tile dstRight = water(2, 2);
                stubBatch(salmon, List.of(srcLeft, fullMid, dstRight));

                batchGameService.updateCoordinateBatch(1, List.of(new MoveRequest(1, 1, 1, false)));

                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(2, 2));
                assertThat(player1.getEnergy()).isEqualTo(2);

                // Moving from (2,1) over full (1,1) -> lands on (0,2)
                player1.rechargeEnergy();
                salmon.setCoordinate(new Coordinate(2, 1));
                Tile srcRight = water(2, 1);
                srcRight.setSalmonsNumber(1);
                Tile dstLeft = water(0, 2);
                stubBatch(salmon, List.of(srcRight, fullMid, dstLeft));

                batchGameService.updateCoordinateBatch(1, List.of(new MoveRequest(1, 1, 1, false)));

                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(0, 2));
                assertThat(player1.getEnergy()).isEqualTo(2);
            }
        }

        @Nested
        @DisplayName("Enter Spawn Logic")
        class EnterSpawn {

            @ParameterizedTest(name = "From ({0},4) {1}({2}) -> (1,5) | energy={3}->{4}, salmons={5}->{6}")
            @CsvSource({
                "1, WATER, 0, 5, 4, 2, 2",
                "1, BEAR,  3, 5, 3, 2, 1",
                "1, JUMP,  3, 5, 3, 2, 2",
                "0, BEAR,  4, 5, 3, 2, 1",
                "0, JUMP,  5, 5, 3, 2, 2",
                "2, BEAR,  2, 5, 3, 2, 1",
                "2, JUMP,  1, 5, 3, 2, 2"
            })
            @DisplayName("Should apply correct logic when entering spawn based on origin tile and direction")
            void shouldEnterSpawnAsFlaggedMove(int srcX, TileType myTileType, int orientation, int initEnergy,
                                               int expEnergy, int initSalmons, int expSalmons) {
                salmon.setCoordinate(new Coordinate(srcX, 4));
                salmon.setSalmonsNumber(initSalmons);
                player1.setEnergy(initEnergy);
                Tile myTile = tile(srcX, 4, myTileType, orientation, 10, 1);
                stubBatch(salmon, List.of(myTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 5, true));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(1, 21));
                assertThat(player1.getEnergy()).isEqualTo(expEnergy);
                assertThat(salmon.getSalmonsNumber()).isEqualTo(expSalmons);
            }

            @Test
            @DisplayName("Should throw exception if trying to enter spawn before round 6")
            void shouldThrowWhenEnteringSpawnBeforeRound6() {
                match.setRound(5);
                salmon.setCoordinate(new Coordinate(1, 4));

                Tile myTile = water(1, 4);
                stubBatch(salmon, List.of(myTile));

                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 5, true));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("You cannot enter spawn until round 6!");
            }

            @Test
            @DisplayName("Should not increment any destination tile's salmon count when entering spawn")
            void shouldNotIncrementDestinationTileWhenEnteringSpawn() {
                salmon.setCoordinate(new Coordinate(1, 4));
                Tile myTile = water(1, 4);
                myTile.setSalmonsNumber(1);
                stubBatch(salmon, List.of(myTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 5, true));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(myTile.getSalmonsNumber()).isZero();
                verify(tileService).saveAll(List.of(myTile));
            }

            @Test
            @DisplayName("Should decrement source tile salmon count when entering spawn from beyond one step")
            void shouldRemoveSalmonFromSourceTileWhenEnteringSpawnFromFarAway() {
                salmon.setCoordinate(new Coordinate(1, 2));
                Tile myTile = water(1, 2);
                myTile.setSalmonsNumber(1);
                stubBatch(salmon, List.of(myTile));

                batchGameService.updateCoordinateBatch(1, List.of(new MoveRequest(1, 1, 5, true)));

                assertThat(myTile.getSalmonsNumber()).isZero();
            }
        }

        @Nested
        @DisplayName("Batch Semantics & Herons")
        class BatchSemantics {

            @Test
            @DisplayName("Should skip remaining moves in the batch for a token that died earlier")
            void shouldSkipRemainingMovesForATokenThatDiedEarlierInTheSameBatch() {
                salmon.setCoordinate(new Coordinate(1, 1));
                salmon.setSalmonsNumber(1);
                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile eagleTile = tile(1, 2, TileType.EAGLE, 0, 10, 0);
                stubBatch(salmon, List.of(src, eagleTile));

                List<MoveRequest> moves = List.of(
                        new MoveRequest(1, 1, 2, false),
                        new MoveRequest(1, 1, 3, false)
                );

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmon.getSalmonsNumber()).isZero();
                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(1, 2));
                assertThat(player1.getEnergy()).isEqualTo(4);
                verify(salmonRepository).deleteAll(List.of(salmon));
                verify(salmonRepository, never()).saveAll(List.of(salmon));
            }

            @Test
            @DisplayName("Should accumulate energy costs across multiple moves in a single batch")
            void shouldAccumulateEnergyCostAcrossSeveralMovesOfTheSameBatch() {
                salmon.setCoordinate(new Coordinate(1, 1));
                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile mid = tile(1, 2, TileType.JUMP, 0, 10, 0);
                Tile dst = water(1, 3);
                stubBatch(salmon, List.of(src, mid, dst));

                List<MoveRequest> moves = List.of(
                        new MoveRequest(1, 1, 2, false),
                        new MoveRequest(1, 1, 3, false)
                );

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmon.getCoordinate()).isEqualTo(new Coordinate(1, 3));
                assertThat(player1.getEnergy()).isEqualTo(2);
            }

            @Test
            @DisplayName("Should apply Heron attacks only after player fully spends energy for the turn")
            void shouldApplyHeronsOnlyAfterPlayerFullySpendsEnergyForTheTurn() {
                player1.setEnergy(3);

                Salmon movingSalmon = salmon;
                movingSalmon.setCoordinate(new Coordinate(1, 1));

                Salmon heronVictim = new Salmon();
                heronVictim.setId(2);
                heronVictim.setPlayer(player1);
                heronVictim.setMatch(match);
                heronVictim.setSalmonsNumber(2);
                heronVictim.setSalmonColor(Color.RED);
                heronVictim.setCoordinate(new Coordinate(0, 5));

                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile full = tile(1, 2, TileType.WATER, 0, 2, 2);
                Tile next = water(1, 3);
                Tile heronTile = tile(0, 5, TileType.HERON, 0, 10, 1);

                stubBatch(List.of(movingSalmon, heronVictim), List.of(src, full, next, heronTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(player1.getEnergy()).isZero();
                assertThat(heronVictim.getSalmonsNumber()).isEqualTo(1);
            }

            @Test
            @DisplayName("Should NOT apply Heron attacks when player still has energy left")
            void shouldNotApplyHeronsWhenPlayerStillHasEnergyLeft() {
                player1.rechargeEnergy();

                Salmon movingSalmon = salmon;
                movingSalmon.setCoordinate(new Coordinate(1, 1));

                Salmon potentialVictim = new Salmon();
                potentialVictim.setId(2);
                potentialVictim.setPlayer(player1);
                potentialVictim.setMatch(match);
                potentialVictim.setSalmonsNumber(2);
                potentialVictim.setSalmonColor(Color.RED);
                potentialVictim.setCoordinate(new Coordinate(0, 5));

                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile dst = water(1, 2);
                Tile heronTile = tile(0, 5, TileType.HERON, 0, 10, 1);

                stubBatch(List.of(movingSalmon, potentialVictim), List.of(src, dst, heronTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(player1.getEnergy()).isEqualTo(4);
                assertThat(potentialVictim.getSalmonsNumber()).isEqualTo(2);
            }
        }

        @Nested
        @DisplayName("Persistence & Notifications")
        class Persistence {

            @Test
            @DisplayName("Should delete extinguished tokens, save survivors, and trigger global notifications")
            void shouldDeleteExtinguishedTokensAndSaveSurvivorsAndNotifyOnce() {
                salmon.setCoordinate(new Coordinate(1, 1));
                salmon.setSalmonsNumber(1);
                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile eagleTile = tile(1, 2, TileType.EAGLE, 0, 10, 0);
                stubBatch(salmon, List.of(src, eagleTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                verify(salmonRepository).deleteAll(List.of(salmon));
                verify(salmonRepository, never()).saveAll(List.of(salmon));
                verify(playerService).save(player1);
                verify(matchService).save(match);
                verify(eventPublisher).publishEvent(new PlayersUpdatedEvent(1));
                verify(eventPublisher).publishEvent(any(MatchUpdatedEvent.class));
                verify(eventPublisher).publishEvent(any(TilesAndSalmonsDeltaEvent.class));
            }

            @Test
            @DisplayName("Should save surviving tokens and avoid deletion calls when no tokens are extinguished")
            void shouldSaveSurvivingTokenAndNotifyWhenNoTokenIsExtinguished() {
                salmon.setCoordinate(new Coordinate(1, 1));
                Tile src = water(1, 1);
                src.setSalmonsNumber(1);
                Tile dst = water(1, 2);
                stubBatch(salmon, List.of(src, dst));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                verify(salmonRepository).saveAll(List.of(salmon));
                verify(salmonRepository, never()).deleteAll(any());
                verify(tileService).saveAll(List.of(src, dst));
            }
        }
    }
}
