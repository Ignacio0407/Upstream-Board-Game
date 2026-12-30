package upstream.salmon;

import java.util.List;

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
import upstream.player.Color;
import upstream.player.Player;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.salmon.dto.SalmonDTO;
import upstream.user.Authority;
import upstream.user.User;

@DataJpaTest
class SalmonRepositoryTest {

    @Autowired
    private TestEntityManager em;

    @Autowired
    private SalmonRepository salmonRepository;

    private Match match;
    private Match otherMatch;
    private Player player;
    private Player otherPlayer;

    private Salmon sRiver;  // coordinate.y < 20
    private Salmon sSpawn;  // coordinate.y > 20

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

        User user = new User();
        user.setName("userOne");
        user.setPassword("pass");
        user.setAuthority(Authority.PLAYER);
        em.persist(user);

        User otherUser = new User();
        otherUser.setName("userTwo");
        otherUser.setPassword("pass");
        otherUser.setAuthority(Authority.PLAYER);
        em.persist(otherUser);

        player = new Player();
        player.setName("Alpha");
        player.setColor(Color.RED);
        player.setPlayerOrder(1);
        player.setAlive(true);
        player.setPoints(0);
        player.setEnergy(3);
        player.setMatch(match);
        player.setUserPlayer(user);
        em.persist(player);

        otherPlayer = new Player();
        otherPlayer.setName("Beta");
        otherPlayer.setColor(Color.YELLOW);
        otherPlayer.setPlayerOrder(2);
        otherPlayer.setAlive(true);
        otherPlayer.setPoints(0);
        otherPlayer.setEnergy(3);
        otherPlayer.setMatch(otherMatch);
        otherPlayer.setUserPlayer(otherUser);
        em.persist(otherPlayer);

        sRiver = new Salmon();
        sRiver.setMatch(match);
        sRiver.setPlayer(player);
        sRiver.setCoordinate(new Coordinate(1, 10)); // y < 20 → river
        sRiver.setSalmonsNumber(2);
        sRiver.setSpawningNumber(0);
        sRiver.setSalmonColor(Color.RED);
        em.persist(sRiver);

        sSpawn = new Salmon();
        sSpawn.setMatch(match);
        sSpawn.setPlayer(player);
        sSpawn.setCoordinate(new Coordinate(1, 22)); // y > 20 → spawn
        sSpawn.setSalmonsNumber(1);
        sSpawn.setSpawningNumber(1);
        sSpawn.setSalmonColor(Color.RED);
        em.persist(sSpawn);

        em.flush();
    }

    // ── findByMatchIdAsDTO ────────────────────────────────────────────────────

    @Test
    void shouldReturnAllSalmonesForMatchAsDTO() {
        List<SalmonDTO> result = salmonRepository.findByMatchIdAsDTO(match.getId());
        assertThat(result).hasSize(2);
        assertThat(result).allSatisfy(dto -> {
            assertThat(dto.getSalmonColor()).isEqualTo(Color.RED);
        });
    }

    @Test
    void shouldReturnEmptyDTOWhenMatchHasNoSalmones() {
        List<SalmonDTO> result = salmonRepository.findByMatchIdAsDTO(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldNotReturnSalmonesFromOtherMatchAsDTO() {
        Salmon foreign = new Salmon();
        foreign.setMatch(otherMatch);
        foreign.setPlayer(otherPlayer);
        foreign.setCoordinate(new Coordinate(0, 5));
        foreign.setSalmonsNumber(1);
        foreign.setSpawningNumber(0);
        foreign.setSalmonColor(Color.RED);
        em.persistAndFlush(foreign);

        List<SalmonDTO> result = salmonRepository.findByMatchIdAsDTO(match.getId());
        assertThat(result)
                .hasSize(2)
                .noneMatch(dto -> dto.getMatchId().equals(otherMatch.getId()));
    }

    // ── findByPlayerIdAsDTO ───────────────────────────────────────────────────

    @Test
    void shouldReturnAllSalmonesForPlayerAsDTO() {
        List<SalmonDTO> result = salmonRepository.findByPlayerIdAsDTO(player.getId());
        assertThat(result).hasSize(2);
    }

    @Test
    void shouldReturnEmptyDTOWhenPlayerHasNoSalmones() {
        List<SalmonDTO> result = salmonRepository.findByPlayerIdAsDTO(otherPlayer.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldNotReturnSalmonesFromOtherPlayerAsDTO() {
        List<SalmonDTO> result = salmonRepository.findByPlayerIdAsDTO(otherPlayer.getId());
        assertThat(result).noneMatch(dto -> dto.getPlayerId().equals(player.getId()));
    }

    // ── findFromGameInSpawn / findFromGameInSpawnAsDTO ────────────────────────

    @Test
    void shouldReturnOnlySalmonesInSpawnForMatch() {
        List<Salmon> result = salmonRepository.findFromGameInSpawn(match.getId());
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCoordinate().y()).isGreaterThan(20);
    }

    @Test
    void shouldReturnEmptyWhenNoSalmonesInSpawnForMatch() {
        List<Salmon> result = salmonRepository.findFromGameInSpawn(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldReturnSpawnSalmonesAsDTO() {
        List<SalmonDTO> result = salmonRepository.findFromGameInSpawnAsDTO(match.getId());
        assertThat(result).hasSize(1);
    }

    // ── findAllFromMatchInRiver ───────────────────────────────────────────────

    @Test
    void shouldReturnOnlySalmonesInRiverForMatch() {
        List<Salmon> result = salmonRepository.findAllFromMatchInRiver(match.getId());
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCoordinate().y()).isLessThan(20);
    }

    @Test
    void shouldReturnEmptyWhenNoSalmonesInRiverForMatch() {
        List<Salmon> result = salmonRepository.findAllFromMatchInRiver(otherMatch.getId());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldNotReturnSpawnSalmonesFromRiverQuery() {
        List<Salmon> result = salmonRepository.findAllFromMatchInRiver(match.getId());
        assertThat(result).noneMatch(s -> s.getCoordinate().y() > 20);
    }

    // ── findAllFromPlayerInRiver ──────────────────────────────────────────────

    @Test
    void shouldReturnSalmonesInRiverForPlayer() {
        List<Salmon> result = salmonRepository.findAllFromPlayerInRiver(player.getId());
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCoordinate().y()).isLessThan(20);
    }

    @Test
    void shouldReturnEmptyRiverResultForPlayerWithNoRiverSalmons() {
        List<Salmon> result = salmonRepository.findAllFromPlayerInRiver(otherPlayer.getId());
        assertThat(result).isEmpty();
    }

    // ── findAllFromPlayerInSpawn ──────────────────────────────────────────────

    @Test
    void shouldReturnSalmonesInSpawnForPlayer() {
        List<Salmon> result = salmonRepository.findAllFromPlayerInSpawn(player.getId());
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getCoordinate().y()).isGreaterThan(20);
    }

    @Test
    void shouldReturnEmptySpawnResultForPlayerWithNoSpawnSalmons() {
        List<Salmon> result = salmonRepository.findAllFromPlayerInSpawn(otherPlayer.getId());
        assertThat(result).isEmpty();
    }

    // ── findByPlayerIdAsCoordinateDTO ─────────────────────────────────────────

    @Test
    void shouldReturnAllCoordinatesForPlayer() {
        List<SalmonCoordinateDTO> result = salmonRepository.findByPlayerIdAsCoordinateDTO(player.getId());
        assertThat(result).hasSize(2);
    }

    @Test
    void shouldReturnEmptyCoordinatesForPlayerWithNoSalmons() {
        List<SalmonCoordinateDTO> result = salmonRepository.findByPlayerIdAsCoordinateDTO(otherPlayer.getId());
        assertThat(result).isEmpty();
    }

    // ── findByPlayerIdInRiverAsCoordinateDTO ──────────────────────────────────

    @Test
    void shouldReturnOnlyRiverCoordinatesForPlayer() {
        List<SalmonCoordinateDTO> result = salmonRepository.findByPlayerIdInRiverAsCoordinateDTO(player.getId());
        assertThat(result).hasSize(1);
    }

    @Test
    void shouldReturnEmptyRiverCoordinatesForPlayerWithNoRiverSalmons() {
        List<SalmonCoordinateDTO> result = salmonRepository.findByPlayerIdInRiverAsCoordinateDTO(otherPlayer.getId());
        assertThat(result).isEmpty();
    }
}