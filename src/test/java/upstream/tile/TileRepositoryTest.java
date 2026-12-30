package upstream.tile;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import upstream.coordinate.Coordinate;
import upstream.match.Match;
import upstream.match.Phase;
import upstream.match.State;
import upstream.tile.dto.TileCoordinateDTO;
import upstream.tile.dto.TileDTO;

@DataJpaTest
class TileRepositoryTest {

    @Autowired
    private TestEntityManager em;

    @Autowired
    private TileRepository tileRepository;

    private Match match;
    private Match otherMatch;
    // tileWithCoord → coordinate (1,10), regularTile
    // tileNoCoord   → coordinate null,   regularTile
    // heronWithCoord→ coordinate (2,15), heronTile
    private Tile tileWithCoord;
    private Tile tileNoCoord;
    private Tile heronWithCoord;

    @BeforeEach
    void setUp() {
        match = new Match();
        match.setState(State.ON_GOING);
        match.setPhase(Phase.TILES);
        match.setPlayersNumber(2);
        match.setRound(1);
        match.setFinalScoreCalculated(false);
        em.persist(match);

        otherMatch = new Match();
        otherMatch.setState(State.WAITING);
        otherMatch.setPhase(Phase.TILES);
        otherMatch.setPlayersNumber(2);
        otherMatch.setRound(0);
        otherMatch.setFinalScoreCalculated(false);
        em.persist(otherMatch);

        tileWithCoord = new Tile();
        tileWithCoord.setMatch(match);
        tileWithCoord.setTileType(TileType.WATER);
        tileWithCoord.setCoordinate(new Coordinate(1, 10));
        tileWithCoord.setCapacity(2);
        tileWithCoord.setOrientation(0);
        tileWithCoord.setSalmonsNumber(0);
        em.persist(tileWithCoord);

        tileNoCoord = new Tile();
        tileNoCoord.setMatch(match);
        tileNoCoord.setTileType(TileType.WATER);
        tileNoCoord.setCoordinate(null);
        tileNoCoord.setCapacity(2);
        tileNoCoord.setOrientation(0);
        tileNoCoord.setSalmonsNumber(0);
        em.persist(tileNoCoord);

        heronWithCoord = new Tile();
        heronWithCoord.setMatch(match);
        heronWithCoord.setTileType(TileType.HERON);
        heronWithCoord.setCoordinate(new Coordinate(2, 15));
        heronWithCoord.setCapacity(1);
        heronWithCoord.setOrientation(1);
        heronWithCoord.setSalmonsNumber(0);
        em.persist(heronWithCoord);

        em.flush();
    }

    // ── findByMatchIdAsDTO ────────────────────────────────────────────────────

    @Test
    void shouldReturnAllTilesForMatchAsDTO() {
        List<TileDTO> result = tileRepository.findByMatchIdAsDTO(match.getId());
        assertThat(result).hasSize(3);
        assertThat(result).anySatisfy(dto -> assertThat(dto.getTileType()).isEqualTo(TileType.HERON));
    }

    @Test
    void shouldReturnEmptyDTOWhenMatchHasNoTiles() {
        List<TileDTO> result = tileRepository.findByMatchIdAsDTO(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldNotReturnTilesFromOtherMatchAsDTO() {
        Tile foreign = new Tile();
        foreign.setMatch(otherMatch);
        foreign.setTileType(TileType.WATER);
        foreign.setCoordinate(new Coordinate(0, 5));
        foreign.setCapacity(2);
        foreign.setOrientation(0);
        foreign.setSalmonsNumber(0);
        em.persistAndFlush(foreign);

        List<TileDTO> result = tileRepository.findByMatchIdAsDTO(match.getId());
        assertThat(result)
                .hasSize(3)
                .noneMatch(dto -> dto.getMatchId().equals(otherMatch.getId()));
    }

    // ── findByMatchIdAndCoordinateIsNullAsDTO ─────────────────────────────────

    @Test
    void shouldReturnOnlyNullCoordinateTilesAsDTO() {
        List<TileDTO> result = tileRepository.findByMatchIdAndCoordinateIsNullAsDTO(match.getId());
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCoordinate()).isNull();
    }

    @Test
    void shouldReturnEmptyNullCoordDTOWhenMatchHasNoTiles() {
        List<TileDTO> result = tileRepository.findByMatchIdAndCoordinateIsNullAsDTO(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldNotReturnTilesWithCoordinateInNullCoordQuery() {
        List<TileDTO> result = tileRepository.findByMatchIdAndCoordinateIsNullAsDTO(match.getId());
        assertThat(result).noneMatch(dto -> dto.getCoordinate() != null);
    }

    // ── findHeronWithCoordFromGame ────────────────────────────────────────────

    @Test
    void shouldReturnHeronTilesWithCoordinateForMatch() {
        List<Tile> result = tileRepository.findHeronWithCoordFromGame(match.getId());
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getTileType()).isEqualTo(TileType.HERON);
        assertThat(result.get(0).getCoordinate()).isNotNull();
    }

    @Test
    void shouldReturnEmptyWhenNoHeronTilesWithCoord() {
        List<Tile> result = tileRepository.findHeronWithCoordFromGame(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldNotReturnNonHeronTilesFromHeronQuery() {
        List<Tile> result = tileRepository.findHeronWithCoordFromGame(match.getId());
        assertThat(result).noneMatch(t -> t.getTileType() != TileType.HERON);
    }

    // ── findByCoordinate ──────────────────────────────────────────────────────

    @Test
    void shouldReturnTileWhenCoordinateMatches() {
        Optional<Tile> result = tileRepository.findByCoordinate(1, 10);
        assertThat(result).isPresent();
        assertThat(result.get().getCoordinate().x()).isEqualTo(1);
        assertThat(result.get().getCoordinate().y()).isEqualTo(10);
    }

    @Test
    void shouldReturnEmptyWhenCoordinateDoesNotMatch() {
        Optional<Tile> result = tileRepository.findByCoordinate(0, 0);
        assertThat(result).isEmpty();
    }

    // ── findByMatchIdNoCoordAsTileCoordinateDTO ─────────────────────────────────

    @Test
    void shouldReturnNullCoordTilesAsTileCoordinateDTO() {
        List<TileCoordinateDTO> result = tileRepository.findByMatchIdNoCoordAsTileCoordinateDTO(match.getId());
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCoordinate()).isNull();
    }

    @Test
    void shouldReturnEmptyTileCoordinateDTOWhenMatchHasNoNullCoordTiles() {
        List<TileCoordinateDTO> result = tileRepository.findByMatchIdNoCoordAsTileCoordinateDTO(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    // ── findByMatchIdAsTileCoordinateDTO ────────────────────────────────────────

    @Test
    void shouldReturnAllTilesAsTileCoordinateDTO() {
        List<TileCoordinateDTO> result = tileRepository.findByMatchIdAsTileCoordinateDTO(match.getId());
        assertThat(result).hasSize(3);
    }

    @Test
    void shouldReturnEmptyTileCoordinateDTOWhenMatchHasNoTiles() {
        List<TileCoordinateDTO> result = tileRepository.findByMatchIdAsTileCoordinateDTO(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldReturnMixOfNullAndNonNullCoordinatesAsTileCoordinateDTO() {
        List<TileCoordinateDTO> result = tileRepository.findByMatchIdAsTileCoordinateDTO(match.getId());
        assertThat(result)
                .anyMatch(dto -> dto.getCoordinate() == null)
                .anyMatch(dto -> dto.getCoordinate() != null);
    }
}