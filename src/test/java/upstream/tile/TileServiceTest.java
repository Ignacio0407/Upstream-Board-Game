package upstream.tile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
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
import upstream.exceptions.ConflictException;
import upstream.exceptions.ResourceNotFoundException;
import upstream.match.Match;
import upstream.tile.TileService.Tuple;
import upstream.tile.dto.TileCoordinateDTO;
import upstream.tile.dto.TileDTO;
import upstream.tile.dto.PlaceTileRequest;
import upstream.player.Player;

@ExtendWith(MockitoExtension.class)
class TileServiceTest {

    @InjectMocks
    private TileService tileService;

    @Mock private TileRepository tileRepository;
    @Mock private TileMapper tileMapper;
    @Mock private SimpMessagingTemplate messagingTemplate;

    private Match match;
    private Tile tile;
    private Player player;

    @BeforeEach
    void setUp() {
        player = new Player();
        player.setId(1);

        match = new Match();
        match.setId(1);
        match.setRound(1);
        match.setPlayersNumber(3);
        match.setActualPlayer(player);

        tile = new Tile();
        tile.setId(1);
        tile.setMatch(match);
        tile.setCoordinate(new Coordinate(1, 0));
    }

    // ── validateTilePlacement ─────────────────────────────────────────────────

    @ParameterizedTest(name = "Round {0}, y={1} -> valid={2}")
    @CsvSource({
        "1, 0, true",
        "1, 1, false",
        "3, 2, true",
        "3, 3, false",
        "6, 5, true",
        "6, 6, false"
    })
    void shouldValidateTilePlacementByRound(int round, int y, boolean expected) {
        assertThat(tileService.validateTilePlacement(round, y)).isEqualTo(expected);
    }

    // ── updateCoordinate — Round & Board Restrictions ─────────────────────────

    @ParameterizedTest(name = "Round {0}, position ({1},{2}) -> expected exception={3}")
    @CsvSource({
        "0, 1, 4, true",   // round 0: y=4 is > 3 (Exception)
        "0, 1, 3, false",  // round 0: y=3 (Allowed)
        "1, 1, 5, true",   // round 1: y=5 is > 4 (Exception)
        "1, 1, 4, false",  // round 1: y=4 (Allowed)
        "6, 1, 5, true",   // round 6: (1,5) is explicitly forbidden (Exception)
        "6, 1, 4, false"   // round 6: (1,4) (Allowed)
    })
    void shouldEnforcePlacementRestrictionsPerRound(int round, int x, int y, boolean expectException) {
        match.setRound(round);
        PlaceTileRequest request = new PlaceTileRequest(x, y, 0);

        List<Tile> existingTiles = new ArrayList<>();
        if (y != 0) {
            Tile pred = new Tile();
            pred.setCoordinate(new Coordinate(x, y - 1));
            existingTiles.add(pred);
        }

        if (expectException) {
            assertThatThrownBy(() -> tileService.updateCoordinate(existingTiles, tile, match, player, request))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("No se puede actualizar el Tile en esta ronda");
        } else {
            Tuple result = tileService.updateCoordinate(existingTiles, tile, match, player, request);
            assertThat(result.tile().getCoordinate()).isEqualTo(new Coordinate(x, y));
            assertThat(result.tile().getOrientation()).isZero();
        }
    }

    @Test
    void shouldThrowWhenPositionAlreadyOccupied() {
        PlaceTileRequest request = new PlaceTileRequest(1, 1, 0);

        Tile support = new Tile();
        support.setCoordinate(new Coordinate(1, 0));
        Tile occupying = new Tile();
        occupying.setCoordinate(new Coordinate(1, 1));

        assertThatThrownBy(() -> tileService.updateCoordinate(List.of(support, occupying), tile, match, player, request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Ya existe una Tile");
    }

    @Test
    void shouldThrowWhenTileLacksSupportBelow() {
        PlaceTileRequest request = new PlaceTileRequest(1, 2, 0);

        assertThatThrownBy(() -> tileService.updateCoordinate(List.of(tile), tile, match, player, request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ── findMyTile ────────────────────────────────────────────────────────────

    @Test
    void shouldFindTileByCoordinate() {
        Tile t1 = new Tile(); t1.setCoordinate(new Coordinate(0, 5));
        Tile t2 = new Tile(); t2.setCoordinate(new Coordinate(1, 10));

        Tile result = tileService.findMyTile(List.of(t1, t2), new Coordinate(1, 10));

        assertThat(result).isEqualTo(t2);
    }

    @Test
    void shouldReturnNullWhenTileNotFound() {
        Tile t1 = new Tile(); t1.setCoordinate(new Coordinate(0, 5));

        Tile result = tileService.findMyTile(List.of(t1), new Coordinate(2, 9));

        assertThat(result).isNull();
    }

    // ── createMultipleTiles ──────────────────────────────────────────────

    @Test
    void shouldCreate29TilesWithCorrectCounts() {
        List<Tile> created = tileService.createMultipleTiles(match);

        assertThat(created).hasSize(29);
        assertThat(created.stream().filter(t -> t.getTileType() == TileType.WATER)).hasSize(7);
        assertThat(created.stream().filter(t -> t.getTileType() == TileType.ROCK)).hasSize(5);
        assertThat(created.stream().filter(t -> t.getTileType() == TileType.HERON)).hasSize(5);
        assertThat(created.stream().filter(t -> t.getTileType() == TileType.BEAR)).hasSize(3);
        assertThat(created.stream().filter(t -> t.getTileType() == TileType.EAGLE)).hasSize(5);
        assertThat(created.stream().filter(t -> t.getTileType() == TileType.JUMP)).hasSize(4);
    }

    @Test
    void shouldSetRockCapacityToPlayersMinusOneWhenMoreThan2Players() {
        match.setPlayersNumber(4);

        List<Tile> created = tileService.createMultipleTiles(match);

        assertThat(created).hasSize(29);
        assertThat(created).filteredOn(t -> t.getTileType() == TileType.ROCK)
                .allMatch(t -> t.getCapacity().equals(3));
    }

    @Test
    void shouldSetRockCapacityToTwoWhenTwoOrLessPlayers() {
        match.setPlayersNumber(2);

        List<Tile> created = tileService.createMultipleTiles(match);

        assertThat(created).hasSize(29);
        assertThat(created).filteredOn(t -> t.getTileType() == TileType.ROCK)
                .allMatch(t -> t.getCapacity().equals(2));
    }

    // ── Repository & Notification helpers ─────────────────────────────────────

    @Test
    void testVariousFindMethods() {
        when(tileRepository.findByMatchIdAndCoordinateIsNull(1)).thenReturn(List.of(tile));
        assertThat(tileService.findByMatchIdNoCoord(1)).containsExactly(tile);

        TileDTO dto = new TileDTO();
        when(tileRepository.findByMatchIdAndCoordinateIsNullAsDTO(1)).thenReturn(List.of(dto));
        assertThat(tileService.findByMatchIdNoCoordAsDTO(1)).containsExactly(dto);

        when(tileRepository.findByCoordinate(1, 2)).thenReturn(Optional.of(tile));
        assertThat(tileService.findByCoordinate(1, 2)).isEqualTo(tile);

        when(tileRepository.findByCoordinate(9, 9)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> tileService.findByCoordinate(9, 9))
                .isInstanceOf(ResourceNotFoundException.class);

        when(tileRepository.findHeronWithCoordFromGame(1)).thenReturn(List.of(tile));
        assertThat(tileService.findHeronWithCoordsFromGame(1)).containsExactly(tile);

        TileCoordinateDTO tDto = new TileCoordinateDTO(1, new Coordinate(1, 1));
        when(tileRepository.findByMatchIdNoCoordAsTileCoordinateDTO(1)).thenReturn(List.of(tDto));
        assertThat(tileService.findByMatchIdNoCoordAsTileCoordinateDTO(1)).containsExactly(tDto);

        when(tileRepository.findByMatchIdAsTileCoordinateDTO(1)).thenReturn(List.of(tDto));
        assertThat(tileService.findByMatchIdAsTileCoordinateDTO(1)).containsExactly(tDto);
    }

    @Test
    void testUpdateEntityFields() {
        Tile newTile = new Tile();
        newTile.setCapacity(4);
        newTile.setOrientation(2);
        newTile.setSalmonsNumber(3);
        Coordinate c = new Coordinate(1, 1);
        newTile.setCoordinate(c);
        newTile.setTileType(TileType.HERON);
        Match m = new Match();
        newTile.setMatch(m);

        Tile result = tileService.updateEntityFields(newTile, tile);

        assertThat(result.getCapacity()).isEqualTo(4);
        assertThat(result.getOrientation()).isEqualTo(2);
        assertThat(result.getSalmonsNumber()).isEqualTo(3);
        assertThat(result.getCoordinate()).isEqualTo(c);
        assertThat(result.getTileType()).isEqualTo(TileType.HERON);
        assertThat(result.getMatch()).isEqualTo(m);
    }

    @Test
    void testToDTO_NullAndListAndNotifications() {
        assertThat(tileService.toDTO((Tile) null)).isNull();

        TileDTO dto = new TileDTO();
        dto.setMatchId(1);
        when(tileMapper.toDTOList(List.of(tile))).thenReturn(List.of(dto));
        assertThat(tileService.toDTOList(List.of(tile))).containsExactly(dto);

        tileService.notifyTilePlacement(dto);
        verify(messagingTemplate).convertAndSend("/topic/tiles/place/1", dto);

        tileService.notifyTileRotation(dto);
        verify(messagingTemplate).convertAndSend("/topic/tiles/rotation/1", dto);
    }
}
