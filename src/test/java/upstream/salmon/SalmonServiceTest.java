package upstream.salmon;

import static org.assertj.core.api.Assertions.assertThat;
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
import upstream.tile.TileService;
import upstream.player.Color;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.salmon.dto.SalmonDTO;

@ExtendWith(MockitoExtension.class)
@DisplayName("Salmon Match Service Tests")
class SalmonServiceTest {

    @InjectMocks
    private SalmonService salmonService;

    @Mock private SalmonRepository salmonRepository;
    @Mock private SalmonMapper salmonMapper;
    @Mock private PlayerService playerService;
    @Mock private TileService tileService;
    @Mock private SimpMessagingTemplate messagingTemplate;

    private Match match;
    private Player player;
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
        player.setColor(Color.RED);
        player.rechargeEnergy();
        player.setMatch(match);

        salmon = new Salmon();
        salmon.setId(1);
        salmon.setPlayer(player);
        salmon.setMatch(match);
        salmon.setSalmonsNumber(2);
        salmon.setSalmonColor(Color.RED);
    }

    @Nested
    @DisplayName("Calculations: findPointsFromAllSalmonInSpawn")
    class FindPointsFromAllSalmonInSpawnTests {

        @ParameterizedTest(name = "Coordinate y={0} -> Grants {1} points")
        @CsvSource({"25, 5", "21, 1", "20, 0", "15, 0"})
        @DisplayName("Should correctly calculate spawn points based on Y coordinate")
        void shouldCalculateSpawnPoints(int y, int expectedPoints) {
            Salmon s = new Salmon();
            s.setCoordinate(new Coordinate(1, y));

            assertThat(salmonService.findPointsFromAllSalmonInSpawn(s)).isEqualTo(expectedPoints);
        }
    }

    @Nested
    @DisplayName("Creation: create")
    class CreateTests {

        @Test
        @DisplayName("Should build 4 salmon tokens with 2 salmons each for the player")
        void shouldCreate4SalmonesWithPairEach() {
            List<Salmon> created = salmonService.create(player);

            assertThat(created).hasSize(4);
            assertThat(created).allMatch(s -> s.getSalmonsNumber() == 2
                    && s.getPlayer().equals(player)
                    && s.getMatch().equals(match)
                    && s.getSalmonColor() == player.getColor());
        }
    }

    @Test
    void testRepositoryHelperMethods() {
        when(salmonRepository.findFromGameInSpawn(1)).thenReturn(List.of(salmon));
        assertThat(salmonService.findFromGameInSpawn(1)).containsExactly(salmon);

        SalmonDTO sDto = new SalmonDTO();
        when(salmonRepository.findFromGameInSpawnAsDTO(1)).thenReturn(List.of(sDto));
        assertThat(salmonService.findFromGameInSpawnDTO(1)).containsExactly(sDto);

        when(salmonRepository.findByPlayerIdAndCoordinateIsNull(1)).thenReturn(List.of(salmon));
        when(salmonRepository.findByMatchIdAndCoordinateIsNull(1)).thenReturn(List.of(salmon));
        assertThat(salmonService.findAllFromPlayerInSea(1)).containsExactly(salmon);
        assertThat(salmonService.findSalmonsInSea(1)).containsExactly(salmon);
        assertThat(salmonService.findByMatchIdNoCoord(1)).containsExactly(salmon);

        when(salmonRepository.findAllFromPlayerInSpawn(1)).thenReturn(List.of(salmon));
        assertThat(salmonService.findSalmonsFromPlayerInSpawn(1)).containsExactly(salmon);

        salmon.setCoordinate(new Coordinate(1, 23));
        assertThat(salmonService.findPointsFromAllSalmonInSpawn(salmon)).isEqualTo(3);

        salmon.setCoordinate(new Coordinate(1, 15));
        assertThat(salmonService.findPointsFromAllSalmonInSpawn(salmon)).isZero();

        SalmonCoordinateDTO dto = new SalmonCoordinateDTO(null);
        when(salmonRepository.findByPlayerIdInSeaAsCoordinateDTO(1)).thenReturn(List.of(dto));
        assertThat(salmonService.findByPlayerIdInSeaAsCoordinateDTO(1)).containsExactly(dto);
    }

    @Test
    void testNotifySalmonSpawnUpdateAndToDTOList() {
        salmonService.notifySalmonSpawnUpdate(List.of(salmon));
        verify(messagingTemplate).convertAndSend("/topic/salmons/spawn/1", "Update salmons in spawn");

        SalmonDTO dto = new SalmonDTO();
        when(salmonMapper.toDTOList(List.of(salmon))).thenReturn(List.of(dto));
        assertThat(salmonService.toDTOList(List.of(salmon))).containsExactly(dto);
    }

    @Test
    void testUpdateEntityFields() {
        Salmon newSm = new Salmon();
        newSm.setPlayer(player);
        newSm.setSalmonsNumber(3);
        newSm.setSpawningNumber(1);
        Coordinate c = new Coordinate(2, 2);
        newSm.setCoordinate(c);
        newSm.setSalmonColor(Color.RED);
        newSm.setMatch(match);

        Salmon result = salmonService.updateEntityFields(newSm, salmon);

        assertThat(result.getPlayer()).isEqualTo(player);
        assertThat(result.getSalmonsNumber()).isEqualTo(3);
        assertThat(result.getSpawningNumber()).isEqualTo(1);
        assertThat(result.getCoordinate()).isEqualTo(c);
        assertThat(result.getSalmonColor()).isEqualTo(Color.RED);
        assertThat(result.getMatch()).isEqualTo(match);
    }
}
