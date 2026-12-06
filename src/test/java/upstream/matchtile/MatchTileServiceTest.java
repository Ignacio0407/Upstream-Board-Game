package upstream.matchtile;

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
import upstream.matchtile.MatchTileService.Tuple;
import upstream.matchtile.dto.MTCoordinateDTO;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.matchtile.dto.PlaceTileRequest;
import upstream.player.Player;
import upstream.tile.Tile;
import upstream.tile.TileService;
import upstream.tile.TileType;

@ExtendWith(MockitoExtension.class)
class MatchTileServiceTest {

    @InjectMocks
    private MatchTileService matchTileService;

    @Mock private TileService tileService;
    @Mock private MatchTileRepository matchTileRepository;
    @Mock private MatchTileMapper matchTileMapper;
    @Mock private SimpMessagingTemplate messagingTemplate;

    private Match match;
    private MatchTile matchTile;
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

        matchTile = new MatchTile();
        matchTile.setId(1);
        matchTile.setMatch(match);
        matchTile.setCoordinate(new Coordinate(1, 0));
    }

    // ── getWaterTile ──────────────────────────────────────────────────────────

    @Test
    void shouldReturnWaterTile() {
        Tile waterTile = new Tile();
        waterTile.setId(1);
        waterTile.setType(TileType.WATER);
        when(tileService.findById(1)).thenReturn(waterTile);

        assertThat(matchTileService.getWaterTile()).isEqualTo(waterTile);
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
        assertThat(matchTileService.validateTilePlacement(round, y)).isEqualTo(expected);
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

        List<MatchTile> existingTiles = new ArrayList<>();
        if (y != 0) {
            MatchTile pred = new MatchTile();
            pred.setCoordinate(new Coordinate(x, y - 1));
            existingTiles.add(pred);
        }

        if (expectException) {
            assertThatThrownBy(() -> matchTileService.updateCoordinate(existingTiles, matchTile, match, player, request))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("No se puede actualizar el MatchTile en esta ronda");
        } else {
            Tuple result = matchTileService.updateCoordinate(existingTiles, matchTile, match, player, request);
            assertThat(result.matchTile().getCoordinate()).isEqualTo(new Coordinate(x, y));
            assertThat(result.matchTile().getOrientation()).isZero();
        }
    }

    @Test
    void shouldThrowWhenPositionAlreadyOccupied() {
        PlaceTileRequest request = new PlaceTileRequest(1, 1, 0);

        MatchTile support = new MatchTile();
        support.setCoordinate(new Coordinate(1, 0));
        MatchTile occupying = new MatchTile();
        occupying.setCoordinate(new Coordinate(1, 1));

        assertThatThrownBy(() -> matchTileService.updateCoordinate(List.of(support, occupying), matchTile, match, player, request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Ya existe una MatchTile");
    }

    @Test
    void shouldThrowWhenTileLacksSupportBelow() {
        PlaceTileRequest request = new PlaceTileRequest(1, 2, 0);

        assertThatThrownBy(() -> matchTileService.updateCoordinate(List.of(matchTile), matchTile, match, player, request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ── findMyTile ────────────────────────────────────────────────────────────

    @Test
    void shouldFindTileByCoordinate() {
        MatchTile mt1 = new MatchTile(); mt1.setCoordinate(new Coordinate(0, 5));
        MatchTile mt2 = new MatchTile(); mt2.setCoordinate(new Coordinate(1, 10));

        MatchTile result = matchTileService.findMyTile(List.of(mt1, mt2), new Coordinate(1, 10));

        assertThat(result).isEqualTo(mt2);
    }

    @Test
    void shouldReturnNullWhenTileNotFound() {
        MatchTile mt1 = new MatchTile(); mt1.setCoordinate(new Coordinate(0, 5));

        MatchTile result = matchTileService.findMyTile(List.of(mt1), new Coordinate(2, 9));

        assertThat(result).isNull();
    }

    // ── createMultipleMatchTiles ──────────────────────────────────────────────

    private List<Tile> sixCatalogTiles(TileType rockOrDefaultType) {
        List<Tile> tiles = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Tile t = new Tile();
            t.setId(i + 1);
            t.setType(rockOrDefaultType);
            tiles.add(t);
        }
        return tiles;
    }

    @Test
    void shouldCreate29MatchTilesWithCorrectCounts() {
        List<Tile> catalog = List.of(
            tileOf(TileType.WATER),
            tileOf(TileType.ROCK),
            tileOf(TileType.HERON),
            tileOf(TileType.BEAR),
            tileOf(TileType.EAGLE),
            tileOf(TileType.JUMP)
        );

        List<MatchTile> created = matchTileService.createMultipleMatchTiles(match, catalog);

        assertThat(created).hasSize(29);
        assertThat(created.stream().filter(mt -> mt.getTile().getType() == TileType.ROCK)).hasSize(5);
    }

    @Test
    void shouldSetRockCapacityToPlayersMinusOneWhenMoreThan2Players() {
        match.setPlayersNumber(4);
        List<Tile> catalog = sixCatalogTiles(TileType.ROCK);

        List<MatchTile> created = matchTileService.createMultipleMatchTiles(match, catalog);

        assertThat(created).hasSize(29);
        assertThat(created).allMatch(mt -> mt.getCapacity().equals(3));
    }

    @Test
    void shouldSetRockCapacityToTwoWhenTwoOrLessPlayers() {
        match.setPlayersNumber(2);
        List<Tile> catalog = sixCatalogTiles(TileType.ROCK);

        List<MatchTile> created = matchTileService.createMultipleMatchTiles(match, catalog);

        assertThat(created).hasSize(29);
        assertThat(created).allMatch(mt -> mt.getCapacity().equals(2));
    }

    private Tile tileOf(TileType type) {
        Tile t = new Tile();
        t.setType(type);
        return t;
    }

    // ── Repository & Notification helpers ─────────────────────────────────────

    @Test
    void testVariousFindMethods() {
        when(matchTileRepository.findByMatchIdAndCoordinateIsNull(1)).thenReturn(List.of(matchTile));
        assertThat(matchTileService.findByMatchIdNoCoord(1)).containsExactly(matchTile);

        MatchTileDTO dto = new MatchTileDTO();
        when(matchTileRepository.findByMatchIdAndCoordinateIsNullAsDTO(1)).thenReturn(List.of(dto));
        assertThat(matchTileService.findByMatchIdNoCoordAsDTO(1)).containsExactly(dto);

        when(matchTileRepository.findByCoordinate(1, 2)).thenReturn(Optional.of(matchTile));
        assertThat(matchTileService.findByCoordinate(1, 2)).isEqualTo(matchTile);

        when(matchTileRepository.findByCoordinate(9, 9)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> matchTileService.findByCoordinate(9, 9))
                .isInstanceOf(ResourceNotFoundException.class);

        when(matchTileRepository.findHeronWithCoordFromGame(1)).thenReturn(List.of(matchTile));
        assertThat(matchTileService.findHeronWithCoordsFromGame(1)).containsExactly(matchTile);

        MTCoordinateDTO mtDto = new MTCoordinateDTO(1, new Coordinate(1, 1));
        when(matchTileRepository.findByMatchIdNoCoordAsMTCoordinateDTO(1)).thenReturn(List.of(mtDto));
        assertThat(matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(1)).containsExactly(mtDto);

        when(matchTileRepository.findByMatchIdAsMTCoordinateDTO(1)).thenReturn(List.of(mtDto));
        assertThat(matchTileService.findByMatchIdAsMTCoordinateDTO(1)).containsExactly(mtDto);
    }

    @Test
    void testUpdateEntityFields() {
        MatchTile newTile = new MatchTile();
        newTile.setCapacity(4);
        newTile.setOrientation(2);
        newTile.setSalmonsNumber(3);
        Coordinate c = new Coordinate(1, 1);
        newTile.setCoordinate(c);
        Tile t = new Tile();
        newTile.setTile(t);
        Match m = new Match();
        newTile.setMatch(m);

        MatchTile result = matchTileService.updateEntityFields(newTile, matchTile);

        assertThat(result.getCapacity()).isEqualTo(4);
        assertThat(result.getOrientation()).isEqualTo(2);
        assertThat(result.getSalmonsNumber()).isEqualTo(3);
        assertThat(result.getCoordinate()).isEqualTo(c);
        assertThat(result.getTile()).isEqualTo(t);
        assertThat(result.getMatch()).isEqualTo(m);
    }

    @Test
    void testToDTO_NullAndListAndNotifications() {
        assertThat(matchTileService.toDTO((MatchTile) null)).isNull();

        MatchTileDTO dto = new MatchTileDTO();
        dto.setMatchId(1);
        when(matchTileMapper.toDTOList(List.of(matchTile))).thenReturn(List.of(dto));
        assertThat(matchTileService.toDTOList(List.of(matchTile))).containsExactly(dto);

        matchTileService.notifyTilePlacement(dto);
        verify(messagingTemplate).convertAndSend("/topic/tiles/place/1", dto);

        matchTileService.notifyTileRotation(dto);
        verify(messagingTemplate).convertAndSend("/topic/tiles/rotation/1", dto);
    }
}
