package upstream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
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
import upstream.GameService.MatchTileUpdatedEvent;
import upstream.GameService.MatchUpdatedEvent;
import upstream.GameService.MoveRequest;
import upstream.GameService.PlayerUpdateEvent;
import upstream.GameService.PlayersUpdatedEvent;
import upstream.GameService.SalmonMatchSpawnUpdateEvent;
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
import upstream.matchtile.MatchTile;
import upstream.matchtile.MatchTileService;
import upstream.matchtile.MatchTileService.Tuple;
import upstream.matchtile.dto.MTCoordinateDTO;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.matchtile.dto.PlaceTileRequest;
import upstream.player.Color;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.player.PlayerService.CreatePlayerTuple;
import upstream.player.PlayerService.NextPlayerResult;
import upstream.player.playerdto.CreatePlayerRequest;
import upstream.player.playerdto.LobbyPlayerDTO;
import upstream.salmon.Salmon;
import upstream.salmon.SalmonService;
import upstream.salmonmatch.SalmonMatch;
import upstream.salmonmatch.SalmonMatchMapper;
import upstream.salmonmatch.SalmonMatchRepository;
import upstream.salmonmatch.SalmonMatchService;
import upstream.salmonmatch.dto.SMCoordinateDTO;
import upstream.salmonmatch.dto.SalmonMatchDTO;
import upstream.tile.Tile;
import upstream.tile.TileService;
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
    @Mock private MatchTileService matchTileService;
    @Mock private SalmonMatchService salmonMatchService;
    @Mock private UserService userService;
    @Mock private TileService tileService;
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
        when(playerService.findAlivePlayersByMatch(1)).thenReturn(List.of(player1, player2));
        lenient().when(salmonMatchService.findByPlayerIdInRiverAsCoordinateDTO(any()))
                .thenReturn(List.of(new SMCoordinateDTO(new Coordinate(1, 1))));
        lenient().when(salmonMatchService.findByPlayerIdAsCoordinateDTO(1))
                .thenReturn(List.of(new SMCoordinateDTO(new Coordinate(1, 1))));
    }

    private void stubEndRound(List<MatchTile> tiles, List<SalmonMatch> salmons) {
        when(matchTileService.findByMatchId(1)).thenReturn(tiles);
        when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());
        when(salmonMatchService.findAllFromMatch(1)).thenReturn(salmons);
        when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));
    }

    private List<MTCoordinateDTO> createDummyTilesList(int size) {
        return IntStream.range(0, size)
                .mapToObj(i -> new MTCoordinateDTO(i, new Coordinate(null, null))).toList();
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

            List<MTCoordinateDTO> tilesLeft = createDummyTilesList(16);
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(tilesLeft);

            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player1, player2));
            when(playerService.findNextPlayer(player1, List.of(player1, player2)))
                    .thenReturn(new NextPlayerResult(player2, 1));

            when(matchTileService.findByMatchId(1)).thenReturn(List.of(new MatchTile()));
            when(salmonMatchService.findAllFromMatch(1)).thenReturn(List.of(new SalmonMatch()));
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player2);
            assertThat(match.getPhase()).isEqualTo(Phase.TILES);
            assertThat(match.getRound()).isZero();
        }

        @Test
        @DisplayName("Moving phase: Should NOT change turn if current player still has energy")
        void shouldNotChangeTurnDuringMovingPhaseIfEnergyRemains() {
            stubChangePhaseBase(Phase.MOVING, 1);
            player1.setEnergy(4);

            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(playerService.checkPlayerNoEnergy(player1)).thenReturn(false);

            stubEndRound(List.of(new MatchTile()), List.of(new SalmonMatch()));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player1);
            assertThat(match.getPhase()).isEqualTo(Phase.MOVING);
        }

        @Test
        @DisplayName("Tiles phase: Should transition to Moving Phase and recharge energy when out of tiles")
        void shouldChangeToMovingAndRechargeWhenNoTilesLeft() {
            stubChangePhaseBase(Phase.TILES, 1);
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1))
                    .thenReturn(Collections.emptyList());
            stubEndRound(List.of(new MatchTile()), List.of(new SalmonMatch()));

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
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(playerService.checkPlayerNoEnergy(player1)).thenReturn(true);
            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player1, player2));
            when(playerService.findNextPlayer(player1, List.of(player1, player2)))
                    .thenReturn(new NextPlayerResult(player2, 1));

            stubEndRound(List.of(new MatchTile()), List.of(new SalmonMatch()));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player2);
        }

        @Test
        @DisplayName("Should immediately pass turn and update status if a player dies mid-game")
        void shouldChangeTurnWhenPlayerDies() {
            stubChangePhaseBase(Phase.MOVING, 1);
            when(salmonMatchService.findByPlayerIdAsCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());

            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player2));
            when(playerService.findNextPlayer(player1, List.of(player2)))
                    .thenReturn(new NextPlayerResult(player2, 0));

            stubEndRound(List.of(new MatchTile()), List.of(new SalmonMatch()));

            gameService.changePhase(1, 1);

            assertThat(match.getActualPlayer()).isEqualTo(player2);
            verify(playerService).setPlayerDead(player1);
        }

        @Test
        @DisplayName("NoMoreTilesToPlacePlayers: Should advance spawn salmons and increment round when all players out of energy")
        void testChangePhase_NoMoreTilesToPlacePlayers_WithSpawnSalmons() {
            stubChangePhaseBase(Phase.MOVING, 1);
            player1.setEnergy(0);
            player2.setEnergy(0);

            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());
            when(playerService.checkPlayerNoEnergy(player1)).thenReturn(true);

            SalmonMatch smSpawn = new SalmonMatch();
            smSpawn.setId(10);
            smSpawn.setCoordinate(new Coordinate(1, 22));
            SalmonMatchDTO spawnDto = new SalmonMatchDTO();
            when(salmonMatchService.findFromGameInSpawn(1)).thenReturn(List.of(smSpawn));
            when(salmonMatchService.toDTOList(List.of(smSpawn))).thenReturn(List.of(spawnDto));
            when(playerService.findAlivePlayersByMatchSortedPlayerOrder(1)).thenReturn(List.of(player1, player2));
            lenient().when(playerService.findNextPlayer(player1, List.of(player1, player2)))
                    .thenReturn(new NextPlayerResult(player2, 1));
            stubEndRound(List.of(new MatchTile()), List.of(new SalmonMatch()));

            gameService.changePhase(1, 1);

            assertThat(smSpawn.getCoordinate().y()).isEqualTo(23);
            verify(salmonMatchService).saveAll(List.of(smSpawn));
            verify(eventPublisher).publishEvent(new SalmonMatchSpawnUpdateEvent(1, List.of(spawnDto)));
        }

        @Test
        @DisplayName("Should recharge energy when no tiles remain in TILES phase")
        void testChangePhase_NoMoreTilesToPlaceRechargeEnergy() {
            stubChangePhaseBase(Phase.TILES, 3);
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(List.of());
            stubEndRound(List.of(new MatchTile()), List.of(new SalmonMatch()));

            gameService.changePhase(1, 1);

            assertThat(match.getPhase()).isEqualTo(Phase.MOVING);
            assertThat(match.getActualPlayer()).isEqualTo(player1);
            assertThat(player1.getEnergy()).isEqualTo(5);
            verify(playerService).saveAll(List.of(player1, player2));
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
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());

            SalmonMatch salmonInOcean = new SalmonMatch();
            salmonInOcean.setCoordinate(null);

            SalmonMatch salmonInRiver = new SalmonMatch();
            salmonInRiver.setCoordinate(new Coordinate(1, 1));

            stubEndRound(Collections.emptyList(), List.of(salmonInOcean, salmonInRiver));

            gameService.changePhase(1, 1);

            verify(salmonMatchService).deleteAllInBatch(List.of(salmonInOcean));
        }

        @Test
        @DisplayName("Mid-Game: Recharges players energy on tile milestone")
        void shouldMoveRiverAndRechargeEnergyDuringMidGameEndRound() {
            stubChangePhaseBase(Phase.TILES, 3);
            List<MTCoordinateDTO> tilesLeft = createDummyTilesList(14);
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(tilesLeft);

            MatchTile tileToMove = new MatchTile(); tileToMove.setCoordinate(new Coordinate(1, 5));
            MatchTile tileToDelete = new MatchTile(); tileToDelete.setCoordinate(new Coordinate(1, 0));

            SalmonMatch salmonToMove = new SalmonMatch(); salmonToMove.setCoordinate(new Coordinate(1, 3));
            SalmonMatch salmonToDelete = new SalmonMatch(); salmonToDelete.setCoordinate(new Coordinate(1, 0));

            when(matchTileService.findByMatchId(1)).thenReturn(List.of(tileToMove, tileToDelete));
            when(salmonMatchService.findAllFromMatch(1)).thenReturn(List.of(salmonToMove, salmonToDelete));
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
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());

            MatchTile oldTile = new MatchTile(); oldTile.setId(10); oldTile.setCoordinate(new Coordinate(1, 1));
            SalmonMatch oldSalmon = new SalmonMatch(); oldSalmon.setId(20); oldSalmon.setCoordinate(new Coordinate(1, 1));

            MatchTile validTile = new MatchTile(); validTile.setId(11); validTile.setCoordinate(new Coordinate(1, 2));
            SalmonMatch validSalmon = new SalmonMatch(); validSalmon.setId(21); validSalmon.setCoordinate(new Coordinate(1, 2));

            stubEndRound(List.of(oldTile, validTile), List.of(oldSalmon, validSalmon));

            gameService.changePhase(1, 1);

            verify(matchTileService).deleteAllInBatch(List.of(oldTile));
            verify(salmonMatchService).deleteAllInBatch(List.of(oldSalmon));
        }

        @Test
        @DisplayName("endRound Mid-Game direct invocation shifts Y coordinates and deletes Y=0")
        void testEndRound_MidGameExecution() {
            match.setRound(3);
            match.setPhase(Phase.TILES);

            MTCoordinateDTO dtoNoC = new MTCoordinateDTO(1, null);
            List<MTCoordinateDTO> mtNoC = IntStream.range(0, 17).mapToObj(i -> dtoNoC).toList();
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(mtNoC);

            MatchTile mtY0 = new MatchTile();
            mtY0.setId(1);
            mtY0.setCoordinate(new Coordinate(1, 0));

            MatchTile mtY1 = new MatchTile();
            mtY1.setId(2);
            mtY1.setCoordinate(new Coordinate(1, 1));

            when(matchTileService.findByMatchId(1)).thenReturn(List.of(mtY0, mtY1));

            SalmonMatch smY0 = new SalmonMatch();
            smY0.setId(10);
            smY0.setMatch(match);
            smY0.setCoordinate(new Coordinate(1, 0));

            SalmonMatch smY1 = new SalmonMatch();
            smY1.setId(11);
            smY1.setMatch(match);
            smY1.setCoordinate(new Coordinate(1, 1));

            when(salmonMatchService.findAllFromMatch(1)).thenReturn(List.of(smY0, smY1));
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1));

            ReflectionTestUtils.invokeMethod(gameService, "endRound", match);

            verify(salmonMatchService).deleteAllInBatch(List.of(smY0));
            assertThat(smY1.getCoordinate().y()).isZero();
            verify(matchTileService).deleteAllInBatch(List.of(mtY0));
            assertThat(mtY1.getCoordinate().y()).isZero();
            verify(eventPublisher).publishEvent(new TilesAndSalmonsUpdatedEvent(1));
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
            when(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(Collections.emptyList());

            when(matchTileService.findByMatchId(1))
                    .thenReturn(tilesEmpty ? Collections.emptyList() : List.of(new MatchTile()));
            when(salmonMatchService.findAllFromMatch(1))
                    .thenReturn(salmonsEmpty ? Collections.emptyList() : List.of(new SalmonMatch()));

            player1.setAlive(!allDead);
            player2.setAlive(!allDead);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            List<SMCoordinateDTO> coords = allFinished
                    ? List.of(new SMCoordinateDTO(new Coordinate(1, 21)))
                    : List.of(new SMCoordinateDTO(new Coordinate(1, 5)));
            lenient().when(salmonMatchService.findByPlayerIdAsCoordinateDTO(any())).thenReturn(coords);

            gameService.changePhase(1, 1);

            assertThat(match.getState()).isEqualTo(expectedState);
        }

        @ParameterizedTest(name = "y={0}, salmonsNumber={1} -> expectedPoints={2}")
        @CsvSource({
            "21, 1, 2",
            "21, 2, 3",
            "25, 1, 6",
            "25, 2, 7",
            "20, 2, 2",
        })
        @DisplayName("Should calculate points correctly based on salmon amount and Y position")
        void shouldCalculateFinalScoreCorrectly(int yCoord, int numSalmons, int expectedPoints) {
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1));

            SalmonMatch sm = new SalmonMatch();
            sm.setId(1);
            sm.setSalmonsNumber(numSalmons);
            sm.setCoordinate(new Coordinate(1, yCoord));

            when(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).thenReturn(List.of(sm));
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm))
                    .thenReturn(yCoord > 20 ? yCoord - 20 : 0);
            when(matchService.save(match)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(new MatchDTO());

            gameService.finalScore(1);

            assertThat(player1.getPoints()).isEqualTo(expectedPoints);
            assertThat(user1.getTotalpoints()).isEqualTo(expectedPoints);
            assertThat(user1.getPlayedgames()).isEqualTo(1);
        }

        @Test
        @DisplayName("Should award victory count only to the winner")
        void shouldIncrementVictoriesToWinnerOnly() {
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            SalmonMatch sm1 = new SalmonMatch(); sm1.setId(1); sm1.setSalmonsNumber(2);
            sm1.setCoordinate(new Coordinate(1, 25));
            SalmonMatch sm2 = new SalmonMatch(); sm2.setId(2); sm2.setSalmonsNumber(1);
            sm2.setCoordinate(new Coordinate(1, 21));

            when(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).thenReturn(List.of(sm1));
            when(salmonMatchService.findSalmonsFromPlayerInSpawn(2)).thenReturn(List.of(sm2));
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm1)).thenReturn(5);
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm2)).thenReturn(1);
            when(matchService.save(match)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(new MatchDTO());

            gameService.finalScore(1);

            assertThat(user1.getVictories()).isEqualTo(1);
            assertThat(user2.getVictories()).isZero();
        }

        @Test
        @DisplayName("Should evaluate achievements after saving points and victory count to winner")
        void shouldCheckAchievementsAfterVictoryAndStatsAreSaved() {
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            SalmonMatch sm1 = new SalmonMatch(); sm1.setId(1); sm1.setSalmonsNumber(2);
            sm1.setCoordinate(new Coordinate(1, 25));
            when(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).thenReturn(List.of(sm1));
            when(salmonMatchService.findSalmonsFromPlayerInSpawn(2)).thenReturn(Collections.emptyList());
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm1)).thenReturn(5);
            when(matchService.save(match)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(new MatchDTO());

            AtomicInteger victoriesWhenCheckingUser1 = new AtomicInteger(-1);
            doAnswer(invocation -> {
                victoriesWhenCheckingUser1.set(user1.getVictories());
                return null;
            }).when(userAchievementService).checkAndUnlockAchievements(1);

            gameService.finalScore(1);

            assertThat(victoriesWhenCheckingUser1.get()).isEqualTo(1);
            InOrder inOrder = inOrder(userService, userAchievementService);
            inOrder.verify(userService).saveAll(any());
            inOrder.verify(userAchievementService).checkAndUnlockAchievements(1);
            inOrder.verify(userAchievementService).checkAndUnlockAchievements(2);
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
        @DisplayName("Tie-break 1: Should award victory to player with more salmons when points are equal")
        void shouldBreakTieByMostSalmonsWhenPointsAreEqual() {
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            SalmonMatch sm1 = new SalmonMatch(); sm1.setId(1); sm1.setSalmonsNumber(2);
            sm1.setCoordinate(new Coordinate(1, 23));
            SalmonMatch sm2 = new SalmonMatch(); sm2.setId(2); sm2.setSalmonsNumber(1);
            sm2.setCoordinate(new Coordinate(1, 24));

            when(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).thenReturn(List.of(sm1));
            when(salmonMatchService.findSalmonsFromPlayerInSpawn(2)).thenReturn(List.of(sm2));
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm1)).thenReturn(3);
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm2)).thenReturn(4);
            when(matchService.save(match)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(new MatchDTO());

            gameService.finalScore(1);

            assertThat(user1.getVictories()).isEqualTo(1);
            assertThat(user2.getVictories()).isZero();
        }

        @Test
        @DisplayName("Tie-break 2: Should award victory to player with more tokens when points and salmons are equal")
        void shouldBreakTieByMostTokensWhenPointsAndSalmonsAreEqual() {
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            SalmonMatch sm1 = new SalmonMatch(); sm1.setId(1); sm1.setSalmonsNumber(2);
            sm1.setCoordinate(new Coordinate(1, 22));
            SalmonMatch sm2a = new SalmonMatch(); sm2a.setId(2); sm2a.setSalmonsNumber(1);
            sm2a.setCoordinate(new Coordinate(1, 21));
            SalmonMatch sm2b = new SalmonMatch(); sm2b.setId(3); sm2b.setSalmonsNumber(1);
            sm2b.setCoordinate(new Coordinate(2, 21));

            when(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).thenReturn(List.of(sm1));
            when(salmonMatchService.findSalmonsFromPlayerInSpawn(2)).thenReturn(List.of(sm2a, sm2b));
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm1)).thenReturn(2);
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm2a)).thenReturn(1);
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm2b)).thenReturn(1);
            when(matchService.save(match)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(new MatchDTO());

            gameService.finalScore(1);

            assertThat(user1.getVictories()).isZero();
            assertThat(user2.getVictories()).isEqualTo(1);
        }

        @Test
        @DisplayName("Tie-break 3: Should award victory to player with furthest tokens when points, salmons and tokens are equal")
        void shouldBreakTieByFurthestPositionWhenPointsSalmonsAndTokensAreEqual() {
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            SalmonMatch sm1 = new SalmonMatch(); sm1.setId(1); sm1.setSalmonsNumber(1);
            sm1.setCoordinate(new Coordinate(1, 25));
            SalmonMatch sm2 = new SalmonMatch(); sm2.setId(2); sm2.setSalmonsNumber(1);
            sm2.setCoordinate(new Coordinate(1, 24));

            when(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).thenReturn(List.of(sm1));
            when(salmonMatchService.findSalmonsFromPlayerInSpawn(2)).thenReturn(List.of(sm2));
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm1)).thenReturn(5);
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm2)).thenReturn(5);
            when(matchService.save(match)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(new MatchDTO());

            gameService.finalScore(1);

            assertThat(user1.getVictories()).isEqualTo(1);
            assertThat(user2.getVictories()).isZero();
        }

        @Test
        @DisplayName("Tie-break 4: In 2-player match, should award victory to non-initial player when all else is tied")
        void shouldBreakTieInTwoPlayerGameByNonInitialPlayer() {
            match.setPlayersNumber(2);
            match.setInitialPlayer(player1);
            when(matchService.findById(1)).thenReturn(match);
            when(playerService.findPlayersByMatch(1)).thenReturn(List.of(player1, player2));

            SalmonMatch sm1 = new SalmonMatch(); sm1.setId(1); sm1.setSalmonsNumber(1);
            sm1.setCoordinate(new Coordinate(1, 23));
            SalmonMatch sm2 = new SalmonMatch(); sm2.setId(2); sm2.setSalmonsNumber(1);
            sm2.setCoordinate(new Coordinate(2, 23));

            when(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).thenReturn(List.of(sm1));
            when(salmonMatchService.findSalmonsFromPlayerInSpawn(2)).thenReturn(List.of(sm2));
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm1)).thenReturn(3);
            when(salmonMatchService.findPointsFromAllSalmonInSpawn(sm2)).thenReturn(3);
            when(matchService.save(match)).thenReturn(match);
            when(matchService.toDTO(match)).thenReturn(new MatchDTO());

            gameService.finalScore(1);

            assertThat(user1.getVictories()).isZero();
            assertThat(user2.getVictories()).isEqualTo(1);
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
        void testCheckPlayerFinishedIsDeadAndDeadOrFinished() {
            when(salmonMatchService.findByPlayerIdAsCoordinateDTO(1)).thenReturn(List.of(
                    new SMCoordinateDTO(new Coordinate(1, 21)),
                    new SMCoordinateDTO(new Coordinate(2, 23))
            ));
            assertThat(gameService.checkPlayerFinished(1)).isTrue();
            assertThat(gameService.checkPlayerIsDead(1)).isFalse();

            when(salmonMatchService.findByPlayerIdAsCoordinateDTO(1)).thenReturn(Collections.emptyList());
            assertThat(gameService.checkPlayerFinished(1)).isFalse();
            assertThat(gameService.checkPlayerIsDead(1)).isTrue();

            when(playerService.checkPlayerIsDead(Collections.emptyList())).thenReturn(true);
            when(playerService.checkPlayerFinished(Collections.emptyList())).thenReturn(false);
            gameService.checkPlayersDeadOrFinished(List.of(player1));
            verify(playerService).setPlayerDead(player1);

            List<SMCoordinateDTO> finishedCoords = List.of(new SMCoordinateDTO(new Coordinate(1, 22)));
            when(salmonMatchService.findByPlayerIdAsCoordinateDTO(2)).thenReturn(finishedCoords);
            when(playerService.checkPlayerIsDead(finishedCoords)).thenReturn(false);
            when(playerService.checkPlayerFinished(finishedCoords)).thenReturn(true);
            gameService.checkPlayersDeadOrFinished(List.of(player2));
            verify(playerService).setPlayerNoEnergy(player2);
        }

        @Test
        void testPlayersForChangePhase() {
            when(playerService.findAlivePlayersByMatch(10)).thenReturn(List.of(player1));
            when(salmonMatchService.findByPlayerIdInRiverAsCoordinateDTO(1)).thenReturn(List.of(new SMCoordinateDTO(null)));

            List<Player> result = gameService.playersForChangePhase(10);

            assertThat(result).containsExactly(player1);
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
            MatchTile matchTile = new MatchTile();
            matchTile.setId(1);
            matchTile.setMatch(match);

            when(matchTileService.findById(1)).thenReturn(matchTile);
            stubAuthenticatedUser("User1", user1, player1);

            PlaceTileRequest request = new PlaceTileRequest(1, 2, 0);

            assertThatThrownBy(() -> gameService.updateCoordinate(1, request))
                    .isInstanceOf(NotValidMoveException.class)
                    .hasMessageContaining("It is not your turn!");
        }

        @Test
        void shouldUpdateCoordinateAndOrientationSuccessfullyAndNotifyEveryone() {
            MatchTile matchTile = new MatchTile();
            matchTile.setId(1);
            matchTile.setMatch(match);
            PlaceTileRequest request = new PlaceTileRequest(2, 0, 3);
            MatchTileDTO dto = new MatchTileDTO();
            dto.setMatchId(1);

            when(matchTileService.findById(1)).thenReturn(matchTile);
            stubAuthenticatedUser("User1", user1, player1);
            when(matchTileService.findByMatchId(1)).thenReturn(List.of(matchTile));
            when(matchTileService.updateCoordinate(List.of(matchTile), matchTile, match, player1, request))
                    .thenReturn(new Tuple(match, matchTile));
            when(matchTileService.toDTO(matchTile)).thenReturn(dto);

            gameService.updateCoordinate(1, request);

            verify(matchTileService).save(matchTile);
            verify(eventPublisher).publishEvent(new MatchTileUpdatedEvent(dto));
            verify(eventPublisher).publishEvent(new PlayersUpdatedEvent(1));
            verify(eventPublisher).publishEvent(any(MatchUpdatedEvent.class));
        }

        @Test
        void shouldBroadcastRotationWithoutSavingToDatabase() {
            MatchTile matchTile = new MatchTile();
            matchTile.setId(1);
            matchTile.setMatch(match);
            MatchTileDTO dto = new MatchTileDTO();
            dto.setMatchId(1);

            when(matchTileService.findById(1)).thenReturn(matchTile);
            stubAuthenticatedUser("User1", user1, player1);
            when(matchTileService.toDTO(matchTile)).thenReturn(dto);

            gameService.broadcastMatchTileRotation(1, 4);

            assertThat(matchTile.getOrientation()).isEqualTo(4);
            verify(messagingTemplate).convertAndSend("/topic/tiles/rotation/1", dto);
            verify(matchTileService, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotPlayersTurnOnBroadcastRotation() {
            match.setActualPlayer(player2);
            MatchTile matchTile = new MatchTile();
            matchTile.setId(1);
            matchTile.setMatch(match);

            when(matchTileService.findById(1)).thenReturn(matchTile);
            stubAuthenticatedUser("User1", user1, player1);

            assertThatThrownBy(() -> gameService.broadcastMatchTileRotation(1, 3))
                    .isInstanceOf(NotValidMoveException.class)
                    .hasMessageContaining("It is not your turn!");
        }

        @Test
        void shouldCreateMultipleMatchTilesAndNotifyMatchStarts() {
            List<Tile> tiles = List.of(new Tile());
            List<MatchTile> createdTiles = new java.util.ArrayList<>(List.of(new MatchTile(), new MatchTile()));

            when(matchService.findById(1)).thenReturn(match);
            when(tileService.findAll()).thenReturn(tiles);
            when(matchTileService.createMultipleMatchTiles(match, tiles)).thenReturn(createdTiles);

            gameService.createMultipleMatchTiles(1);

            verify(matchTileService).saveAll(createdTiles);
            verify(eventPublisher).publishEvent(new MatchStartedEvent(1));
        }

        @Test
        void shouldCreateSalmonMatchesForPlayer() {
            List<SalmonMatch> tokens = List.of(new SalmonMatch(), new SalmonMatch());
            when(playerService.findById(1)).thenReturn(player1);
            when(salmonMatchService.create(player1)).thenReturn(tokens);

            gameService.createSalmonMachesForPlayer(1);

            verify(salmonMatchService).saveAll(tokens);
        }
    }

    // ==========================================
    // 6. BATCH MOVE: updateCoordinateBatch
    // ==========================================

    @Nested
    @DisplayName("6. Batch Move: updateCoordinateBatch")
    class UpdateCoordinateBatchTests {

        @Mock private SalmonMatchRepository salmonMatchRepository;
        @Mock private SalmonMatchMapper salmonMatchMapper;
        @Mock private SalmonService salmonService;

        private SalmonMatchService realSalmonMatchService;
        private GameService batchGameService;
        private SalmonMatch salmonMatch;
        private Salmon salmon;

        @BeforeEach
        void setUpBatch() {
            match.setPhase(Phase.MOVING);
            match.setPlayersNumber(2);
            match.setRound(6);
            match.setActualPlayer(player1);

            realSalmonMatchService = new SalmonMatchService(
                    salmonMatchRepository, salmonMatchMapper, playerService,
                    salmonService, matchTileService, messagingTemplate);
            batchGameService = new GameService(
                    matchService, playerService, matchTileService, realSalmonMatchService,
                    userService, tileService, userAchievementService, messagingTemplate, eventPublisher);

            lenient().doCallRealMethod().when(playerService).throwExceptionNotEnoughEnergy(any(), any());

            Tile waterTile = new Tile();
            waterTile.setId(1);
            waterTile.setType(TileType.WATER);
            lenient().when(matchTileService.getWaterTile()).thenReturn(waterTile);

            salmon = new Salmon();
            salmon.setId(1);
            salmon.setImage("salmon_2_red");

            salmonMatch = new SalmonMatch();
            salmonMatch.setId(1);
            salmonMatch.setPlayer(player1);
            salmonMatch.setMatch(match);
            salmonMatch.setSalmonsNumber(2);
            salmonMatch.setSalmon(salmon);
        }

        private MatchTile tile(int x, int y, TileType type, int orientation, int capacity, int salmonsNumber) {
            Tile t = new Tile();
            t.setType(type);
            MatchTile mt = new MatchTile();
            mt.setCoordinate(new Coordinate(x, y));
            mt.setTile(t);
            mt.setOrientation(orientation);
            mt.setCapacity(capacity);
            mt.setSalmonsNumber(salmonsNumber);
            mt.setMatch(match);
            return mt;
        }

        private MatchTile water(int x, int y) {
            return tile(x, y, TileType.WATER, 0, 10, 0);
        }

        private void stubAuth() {
            stubAuthenticatedUser("User1", user1, player1);
        }

        private void stubBatch(List<SalmonMatch> mySalmons, List<MatchTile> tiles) {
            stubAuth();
            when(matchTileService.findByMatchId(match.getId())).thenReturn(tiles);
            when(salmonMatchRepository.findByPlayerId(player1.getId())).thenReturn(mySalmons);
            lenient().when(matchTileService.findMyTile(any(), any())).thenAnswer(inv -> {
                Coordinate c = inv.getArgument(1);
                if (c == null) return null;
                return tiles.stream()
                        .filter(t -> t.getCoordinate() != null && t.getCoordinate().equals(c))
                        .findFirst().orElse(null);
            });
            lenient().when(salmonMatchRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
            lenient().when(salmonMatchMapper.toDTOList(any())).thenReturn(Collections.emptyList());
        }

        private void stubBatch(SalmonMatch sm, List<MatchTile> tiles) {
            stubBatch(List.of(sm), tiles);
        }

        @Nested
        @DisplayName("Entry Guards & Initial Checks")
        class EntryGuards {

            @Test
            @DisplayName("Should return immediately when moves are null or empty")
            void shouldReturnImmediatelyWhenMovesAreNullOrEmpty() {
                batchGameService.updateCoordinateBatch(1, null);
                batchGameService.updateCoordinateBatch(1, List.of());

                verifyNoInteractions(playerService, matchTileService, matchService, salmonMatchRepository);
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
                salmonMatch.setCoordinate(null);
                stubBatch(salmonMatch, List.of(water(1, 0)));
                List<MoveRequest> moves = List.of(new MoveRequest(999, 1, 0, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("Salmon not found or not yours");
            }

            @Test
            @DisplayName("Should throw exception when moving to the same coordinate")
            void shouldThrowWhenMovingToSameCoordinate() {
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                stubBatch(salmonMatch, List.of(water(1, 1)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 1, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class);
            }

            @Test
            @DisplayName("Should throw exception when player has no energy left")
            void shouldThrowWhenPlayerHasNoEnergy() {
                player1.setEnergy(0);
                salmonMatch.setCoordinate(null);
                stubBatch(salmonMatch, List.of(water(1, 0)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(InsufficientEnergyException.class);
            }

            @Test
            @DisplayName("Should throw exception when advancing from sea to a Y != 0")
            void shouldThrowWhenFromSeaNotMovingToY0() {
                salmonMatch.setCoordinate(null);
                stubBatch(salmonMatch, List.of(water(1, 1)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 1, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("advance from 1 to 1");
            }

            @Test
            @DisplayName("Should throw exception when moving more than one step in the grid")
            void shouldThrowWhenMovingMoreThanOneStepInTheGrid() {
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                stubBatch(salmonMatch, List.of(water(1, 1), water(1, 3)));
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
                salmonMatch.setCoordinate(null);
                stubBatch(salmonMatch, List.of(water(1, 0)));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(1, 0));
                assertThat(player1.getEnergy()).isEqualTo(4);
            }

            @Test
            @DisplayName("Should jump from sea with cost 3 when Y=0 tile is full")
            void shouldJumpFromSeaWhenY0TileFullAndNextNotFull() {
                salmonMatch.setCoordinate(null);
                MatchTile fullTile = tile(1, 0, TileType.WATER, 0, 2, 2);
                MatchTile nextTile = water(1, 1);
                stubBatch(salmonMatch, List.of(fullTile, nextTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 0, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(1, 1));
                assertThat(player1.getEnergy()).isEqualTo(2);
            }

            @Test
            @DisplayName("Should throw exception when both sea entry tiles are full")
            void shouldThrowWhenBothSeaTilesAreFull() {
                salmonMatch.setCoordinate(null);
                MatchTile fullTile = tile(1, 0, TileType.WATER, 0, 2, 2);
                MatchTile alsoFull = tile(1, 1, TileType.WATER, 0, 2, 2);
                stubBatch(salmonMatch, List.of(fullTile, alsoFull));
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
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                salmonMatch.setSalmonsNumber(initSalmons);
                player1.setEnergy(initEnergy);

                MatchTile src = tile(1, 1, srcType, srcOrient, 10, 1);
                MatchTile dst = tile(dstX, dstY, dstType, dstOrient, 10, 0);
                stubBatch(salmonMatch, List.of(src, dst));
                List<MoveRequest> moves = List.of(new MoveRequest(1, dstX, dstY, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(player1.getEnergy()).as("energía").isEqualTo(expEnergy);
                assertThat(salmonMatch.getSalmonsNumber()).as("salmones").isEqualTo(expSalmons);
                if (dstType == TileType.EAGLE) {
                    assertThat(dst.getTile().getType()).isEqualTo(TileType.WATER);
                }
            }

            @Test
            @DisplayName("Should jump over a full tile costing 3 energy")
            void shouldJumpOverFullTileWithCost3() {
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile full = tile(1, 2, TileType.WATER, 0, 2, 2);
                MatchTile next = water(1, 3);
                stubBatch(salmonMatch, List.of(src, full, next));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(1, 3));
                assertThat(player1.getEnergy()).isEqualTo(2);
            }

            @Test
            @DisplayName("Should throw exception when attempting to jump a full tile with insufficient energy")
            void shouldThrowWhenJumpingFullTileWithInsufficientEnergy() {
                player1.setEnergy(2);
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile full = tile(1, 2, TileType.WATER, 0, 2, 2);
                MatchTile next = water(1, 3);
                stubBatch(salmonMatch, List.of(src, full, next));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("The tile is full and you don't have enough energy to jump!");
            }

            @Test
            @DisplayName("Should jump diagonally right and left over full tiles")
            void shouldJumpDiagonallyOverFullTiles() {
                // Moving from (0,1) over full (1,1) -> lands on (2,2)
                salmonMatch.setCoordinate(new Coordinate(0, 1));
                MatchTile srcLeft = water(0, 1);
                srcLeft.setSalmonsNumber(1);
                MatchTile fullMid = tile(1, 1, TileType.WATER, 0, 2, 2);
                MatchTile dstRight = water(2, 2);
                stubBatch(salmonMatch, List.of(srcLeft, fullMid, dstRight));

                batchGameService.updateCoordinateBatch(1, List.of(new MoveRequest(1, 1, 1, false)));

                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(2, 2));
                assertThat(player1.getEnergy()).isEqualTo(2);

                // Moving from (2,1) over full (1,1) -> lands on (0,2)
                player1.rechargeEnergy();
                salmonMatch.setCoordinate(new Coordinate(2, 1));
                MatchTile srcRight = water(2, 1);
                srcRight.setSalmonsNumber(1);
                MatchTile dstLeft = water(0, 2);
                stubBatch(salmonMatch, List.of(srcRight, fullMid, dstLeft));

                batchGameService.updateCoordinateBatch(1, List.of(new MoveRequest(1, 1, 1, false)));

                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(0, 2));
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
                salmonMatch.setCoordinate(new Coordinate(srcX, 4));
                salmonMatch.setSalmonsNumber(initSalmons);
                player1.setEnergy(initEnergy);
                MatchTile myTile = tile(srcX, 4, myTileType, orientation, 10, 1);
                stubBatch(salmonMatch, List.of(myTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 5, true));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(1, 21));
                assertThat(player1.getEnergy()).isEqualTo(expEnergy);
                assertThat(salmonMatch.getSalmonsNumber()).isEqualTo(expSalmons);
            }

            @Test
            @DisplayName("Should throw exception if trying to enter spawn before round 6")
            void shouldThrowWhenEnteringSpawnBeforeRound6() {
                match.setRound(5);
                salmonMatch.setCoordinate(new Coordinate(1, 4));

                MatchTile myTile = water(1, 4);
                stubBatch(salmonMatch, List.of(myTile));

                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 5, true));

                assertThatThrownBy(() -> batchGameService.updateCoordinateBatch(1, moves))
                        .isInstanceOf(NotValidMoveException.class)
                        .hasMessageContaining("You cannot enter spawn until round 6!");
            }

            @Test
            @DisplayName("Should not increment any destination tile's salmon count when entering spawn")
            void shouldNotIncrementDestinationTileWhenEnteringSpawn() {
                salmonMatch.setCoordinate(new Coordinate(1, 4));
                MatchTile myTile = water(1, 4);
                myTile.setSalmonsNumber(1);
                stubBatch(salmonMatch, List.of(myTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 5, true));

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(myTile.getSalmonsNumber()).isZero();
                verify(matchTileService).saveAll(List.of(myTile));
            }
        }

        @Nested
        @DisplayName("Batch Semantics & Herons")
        class BatchSemantics {

            @Test
            @DisplayName("Should skip remaining moves in the batch for a token that died earlier")
            void shouldSkipRemainingMovesForATokenThatDiedEarlierInTheSameBatch() {
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                salmonMatch.setSalmonsNumber(1);
                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile eagleTile = tile(1, 2, TileType.EAGLE, 0, 10, 0);
                stubBatch(salmonMatch, List.of(src, eagleTile));

                List<MoveRequest> moves = List.of(
                        new MoveRequest(1, 1, 2, false),
                        new MoveRequest(1, 1, 3, false)
                );

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmonMatch.getSalmonsNumber()).isZero();
                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(1, 2));
                assertThat(player1.getEnergy()).isEqualTo(4);
                verify(salmonMatchRepository).deleteAll(List.of(salmonMatch));
                verify(salmonMatchRepository, never()).saveAll(List.of(salmonMatch));
            }

            @Test
            @DisplayName("Should accumulate energy costs across multiple moves in a single batch")
            void shouldAccumulateEnergyCostAcrossSeveralMovesOfTheSameBatch() {
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile mid = tile(1, 2, TileType.JUMP, 0, 10, 0);
                MatchTile dst = water(1, 3);
                stubBatch(salmonMatch, List.of(src, mid, dst));

                List<MoveRequest> moves = List.of(
                        new MoveRequest(1, 1, 2, false),
                        new MoveRequest(1, 1, 3, false)
                );

                batchGameService.updateCoordinateBatch(1, moves);

                assertThat(salmonMatch.getCoordinate()).isEqualTo(new Coordinate(1, 3));
                assertThat(player1.getEnergy()).isEqualTo(2);
            }

            @Test
            @DisplayName("Should apply Heron attacks only after player fully spends energy for the turn")
            void shouldApplyHeronsOnlyAfterPlayerFullySpendsEnergyForTheTurn() {
                player1.setEnergy(3);

                SalmonMatch movingSalmon = salmonMatch;
                movingSalmon.setCoordinate(new Coordinate(1, 1));

                SalmonMatch heronVictim = new SalmonMatch();
                heronVictim.setId(2);
                heronVictim.setPlayer(player1);
                heronVictim.setMatch(match);
                heronVictim.setSalmonsNumber(2);
                heronVictim.setSalmon(salmon);
                heronVictim.setCoordinate(new Coordinate(0, 5));

                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile full = tile(1, 2, TileType.WATER, 0, 2, 2);
                MatchTile next = water(1, 3);
                MatchTile heronTile = tile(0, 5, TileType.HERON, 0, 10, 1);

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

                SalmonMatch movingSalmon = salmonMatch;
                movingSalmon.setCoordinate(new Coordinate(1, 1));

                SalmonMatch potentialVictim = new SalmonMatch();
                potentialVictim.setId(2);
                potentialVictim.setPlayer(player1);
                potentialVictim.setMatch(match);
                potentialVictim.setSalmonsNumber(2);
                potentialVictim.setSalmon(salmon);
                potentialVictim.setCoordinate(new Coordinate(0, 5));

                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile dst = water(1, 2);
                MatchTile heronTile = tile(0, 5, TileType.HERON, 0, 10, 1);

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
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                salmonMatch.setSalmonsNumber(1);
                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile eagleTile = tile(1, 2, TileType.EAGLE, 0, 10, 0);
                stubBatch(salmonMatch, List.of(src, eagleTile));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                verify(salmonMatchRepository).deleteAll(List.of(salmonMatch));
                verify(salmonMatchRepository, never()).saveAll(List.of(salmonMatch));
                verify(playerService).save(player1);
                verify(matchService).save(match);
                verify(eventPublisher).publishEvent(new PlayersUpdatedEvent(1));
                verify(eventPublisher).publishEvent(any(MatchUpdatedEvent.class));
                verify(eventPublisher).publishEvent(any(TilesAndSalmonsDeltaEvent.class));
            }

            @Test
            @DisplayName("Should save surviving tokens and avoid deletion calls when no tokens are extinguished")
            void shouldSaveSurvivingTokenAndNotifyWhenNoTokenIsExtinguished() {
                salmonMatch.setCoordinate(new Coordinate(1, 1));
                MatchTile src = water(1, 1);
                src.setSalmonsNumber(1);
                MatchTile dst = water(1, 2);
                stubBatch(salmonMatch, List.of(src, dst));
                List<MoveRequest> moves = List.of(new MoveRequest(1, 1, 2, false));

                batchGameService.updateCoordinateBatch(1, moves);

                verify(salmonMatchRepository).saveAll(List.of(salmonMatch));
                verify(salmonMatchRepository, never()).deleteAll(any());
                verify(matchTileService).saveAll(List.of(src, dst));
            }
        }
    }
}
