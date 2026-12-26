package upstream.salmonmatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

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
import org.springframework.messaging.simp.SimpMessagingTemplate;

import upstream.coordinate.Coordinate;
import upstream.match.Match;
import upstream.match.Phase;
import upstream.matchtile.MatchTileService;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.salmon.Salmon;
import upstream.salmon.SalmonService;
import upstream.salmonmatch.dto.SMCoordinateDTO;
import upstream.salmonmatch.dto.SalmonMatchDTO;

@ExtendWith(MockitoExtension.class)
@DisplayName("Salmon Match Service Tests")
class SalmonMatchServiceTest {

    @InjectMocks
    private SalmonMatchService salmonMatchService;

    @Mock private SalmonMatchRepository salmonMatchRepository;
    @Mock private SalmonMatchMapper salmonMatchMapper;
    @Mock private PlayerService playerService;
    @Mock private SalmonService salmonService;
    @Mock private MatchTileService matchTileService;
    @Mock private SimpMessagingTemplate messagingTemplate;

    private Match match;
    private Player player;
    private SalmonMatch salmonMatch;
    private Salmon salmon;

    @BeforeEach
    void setUp() {
        match = new Match();
        match.setId(1);
        match.setPhase(Phase.MOVING);
        match.setPlayersNumber(2);
        match.setRound(6);

        player = new Player();
        player.setId(1);
        player.rechargeEnergy();
        player.setMatch(match);

        salmon = new Salmon();
        salmon.setId(1);
        salmon.setImage("salmon_2_red");

        salmonMatch = new SalmonMatch();
        salmonMatch.setId(1);
        salmonMatch.setPlayer(player);
        salmonMatch.setMatch(match);
        salmonMatch.setSalmonsNumber(2);
        salmonMatch.setSalmon(salmon);
    }

    @Nested
    @DisplayName("Calculations: findPointsFromAllSalmonInSpawn")
    class FindPointsFromAllSalmonInSpawnTests {

        @ParameterizedTest(name = "Coordinate y={0} -> Grants {1} points")
        @CsvSource({"25, 5", "21, 1", "20, 0", "15, 0"})
        @DisplayName("Should correctly calculate spawn points based on Y coordinate")
        void shouldCalculateSpawnPoints(int y, int expectedPoints) {
            SalmonMatch sm = new SalmonMatch();
            sm.setCoordinate(new Coordinate(1, y));

            assertThat(salmonMatchService.findPointsFromAllSalmonInSpawn(sm)).isEqualTo(expectedPoints);
        }
    }

    @Nested
    @DisplayName("Creation: create")
    class CreateTests {

        @Test
        @DisplayName("Should build 4 salmon tokens with 2 salmons each for the player")
        void shouldCreate4SalmonMatchesWithPairEach() {
            when(salmonService.findFirstByColor(any())).thenReturn(salmon);

            List<SalmonMatch> created = salmonMatchService.create(player);

            assertThat(created).hasSize(4);
            assertThat(created).allMatch(sm -> sm.getSalmonsNumber() == 2
                    && sm.getPlayer().equals(player)
                    && sm.getMatch().equals(match));
        }
    }

    @Nested
    @DisplayName("Sprites: setSalmonImage")
    class SetSalmonImageTests {

        @Test
        @DisplayName("Should update to single-salmon sprite when only one salmon remains")
        void shouldUpdateSalmonImageWhenOneSalmonRemains() {
            salmon.setImage("salmon_2_red");
            salmonMatch.setSalmonsNumber(1);
            Salmon singleSalmon = new Salmon();
            singleSalmon.setId(6);
            singleSalmon.setImage("salmon_1_red");
            when(salmonService.findById(6)).thenReturn(singleSalmon);

            salmonMatchService.setSalmonImage(salmonMatch);

            assertThat(salmonMatch.getSalmon().getId()).isEqualTo(6);
        }

        @Test
        @DisplayName("Should not query or update sprite if it is already a single-salmon image")
        void shouldNotUpdateSalmonImageWhenAlreadySingle() {
            salmon.setId(6);
            salmon.setImage("salmon_1_red");
            salmonMatch.setSalmonsNumber(1);

            salmonMatchService.setSalmonImage(salmonMatch);

            verify(salmonService, never()).findById(any());
        }
    }

    @Test
    void testRepositoryHelperMethods() {
        when(salmonMatchRepository.findFromGameInSpawn(1)).thenReturn(List.of(salmonMatch));
        assertThat(salmonMatchService.findFromGameInSpawn(1)).containsExactly(salmonMatch);

        SalmonMatchDTO smDto = new SalmonMatchDTO();
        when(salmonMatchRepository.findFromGameInSpawnAsDTO(1)).thenReturn(List.of(smDto));
        assertThat(salmonMatchService.findFromGameInSpawnDTO(1)).containsExactly(smDto);

        when(salmonMatchRepository.findByPlayerIdAndCoordinateIsNull(1)).thenReturn(List.of(salmonMatch));
        when(salmonMatchRepository.findByMatchIdAndCoordinateIsNull(1)).thenReturn(List.of(salmonMatch));
        assertThat(salmonMatchService.findAllFromPlayerInSea(1)).containsExactly(salmonMatch);
        assertThat(salmonMatchService.findSalmonsInSea(1)).containsExactly(salmonMatch);
        assertThat(salmonMatchService.findByMatchIdNoCoord(1)).containsExactly(salmonMatch);

        when(salmonMatchRepository.findAllFromPlayerInSpawn(1)).thenReturn(List.of(salmonMatch));
        assertThat(salmonMatchService.findSalmonsFromPlayerInSpawn(1)).containsExactly(salmonMatch);

        salmonMatch.setCoordinate(new Coordinate(1, 23));
        assertThat(salmonMatchService.findPointsFromAllSalmonInSpawn(salmonMatch)).isEqualTo(3);

        salmonMatch.setCoordinate(new Coordinate(1, 15));
        assertThat(salmonMatchService.findPointsFromAllSalmonInSpawn(salmonMatch)).isZero();

        SMCoordinateDTO dto = new SMCoordinateDTO(null);
        when(salmonMatchRepository.findByPlayerIdInSeaAsCoordinateDTO(1)).thenReturn(List.of(dto));
        assertThat(salmonMatchService.findByPlayerIdInSeaAsCoordinateDTO(1)).containsExactly(dto);
    }

    @Test
    void testNotifySalmonMatchSpawnUpdateAndToDTOList() {
        salmonMatchService.notifySalmonMatchSpawnUpdate(List.of(salmonMatch));
        verify(messagingTemplate).convertAndSend("/topic/salmons/spawn/1", "Update salmons in spawn");

        SalmonMatchDTO dto = new SalmonMatchDTO();
        when(salmonMatchMapper.toDTOList(List.of(salmonMatch))).thenReturn(List.of(dto));
        assertThat(salmonMatchService.toDTOList(List.of(salmonMatch))).containsExactly(dto);
    }

    @Test
    void testUpdateEntityFields() {
        SalmonMatch newSm = new SalmonMatch();
        newSm.setPlayer(player);
        newSm.setSalmonsNumber(3);
        newSm.setSpawningNumber(1);
        Coordinate c = new Coordinate(2, 2);
        newSm.setCoordinate(c);
        newSm.setSalmon(salmon);
        newSm.setMatch(match);

        SalmonMatch result = salmonMatchService.updateEntityFields(newSm, salmonMatch);

        assertThat(result.getPlayer()).isEqualTo(player);
        assertThat(result.getSalmonsNumber()).isEqualTo(3);
        assertThat(result.getSpawningNumber()).isEqualTo(1);
        assertThat(result.getCoordinate()).isEqualTo(c);
        assertThat(result.getSalmon()).isEqualTo(salmon);
        assertThat(result.getMatch()).isEqualTo(match);
    }
}
