package upstream.salmon;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import upstream.model.BaseRepository;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.salmon.dto.SalmonDTO;

public interface SalmonRepository extends BaseRepository<Salmon, SalmonDTO, Integer>{

    @Override
    @Query("SELECT new upstream.salmon.dto.SalmonDTO(s.id, s.player.id, s.salmonsNumber, s.spawningNumber, s.coordinate, s.salmonColor, s.match.id) FROM Salmon s WHERE s.id = :id")
    Optional<SalmonDTO> findByIdAsDTO(Integer id);

    @Override
    @Query("SELECT new upstream.salmon.dto.SalmonDTO(s.id, s.player.id, s.salmonsNumber, s.spawningNumber, s.coordinate, s.salmonColor, s.match.id) FROM Salmon s")
    List<SalmonDTO> findAllAsDTO();
    
    List<Salmon> findByMatchId(@Param("matchId") Integer matchId);

    List<Salmon> findByPlayerId(@Param("playerId") Integer playerId);

    @Query("SELECT s from Salmon s WHERE s.match.id = :matchId AND s.coordinate.y > 20")
    List<Salmon> findFromGameInSpawn(@Param("matchId") Integer matchId);

    @Query("SELECT s from Salmon s WHERE s.match.id = :matchId AND s.coordinate.y > 20 AND s.coordinate.y < 25")
    List<Salmon> findFromGameInSpawnExceptLast(@Param("matchId") Integer matchId);

    @Query("SELECT new upstream.salmon.dto.SalmonDTO(s.id, s.player.id, s.salmonsNumber, s.spawningNumber, s.coordinate, s.salmonColor, s.match.id) FROM Salmon s WHERE s.match.id = :matchId")
    List<SalmonDTO> findByMatchIdAsDTO(@Param("matchId") Integer matchId);

    @Query("SELECT new upstream.salmon.dto.SalmonDTO(s.id, s.player.id, s.salmonsNumber, s.spawningNumber, s.coordinate, s.salmonColor, s.match.id) FROM Salmon s WHERE s.player.id = :playerId")
    List<SalmonDTO> findByPlayerIdAsDTO(@Param("playerId") Integer playerId);

    @Query("SELECT new upstream.salmon.dto.SalmonDTO(s.id, s.player.id, s.salmonsNumber, s.spawningNumber, s.coordinate, s.salmonColor, s.match.id) FROM Salmon s WHERE s.match.id = :matchId AND s.coordinate.y > 20")
    List<SalmonDTO> findFromGameInSpawnAsDTO(@Param("matchId") Integer matchId);

    @Query("SELECT s from Salmon s WHERE s.match.id = :matchId AND s.coordinate IS NOT NULL AND s.coordinate.y < 20")
    List<Salmon> findAllFromMatchInRiver(@Param("matchId") Integer matchId);

    List<Salmon> findByPlayerIdAndCoordinateIsNull(@Param("playerId") Integer playerId);

    @Query("SELECT s from Salmon s WHERE s.player.id = :playerId AND s.coordinate IS NOT NULL AND s.coordinate.y < 20")
    List<Salmon> findAllFromPlayerInRiver(@Param("playerId") Integer playerId);

    List<Salmon> findByMatchIdAndCoordinateIsNull(Integer matchId);

    @Query("SELECT s from Salmon s WHERE s.player.id = :playerId AND s.coordinate.y > 20")
    List<Salmon> findAllFromPlayerInSpawn(@Param("playerId") Integer playerId);

    @Query("SELECT new upstream.salmon.dto.SalmonCoordinateDTO(s.coordinate) FROM Salmon s where s.player.id = :playerId")
    List<SalmonCoordinateDTO> findByPlayerIdAsCoordinateDTO(@Param("playerId") Integer playerId);

    @Query("SELECT new upstream.salmon.dto.SalmonCoordinateDTO(s.coordinate) FROM Salmon s where s.player.id = :playerId AND s.coordinate IS NOT NULL AND s.coordinate.y < 20")
    List<SalmonCoordinateDTO> findByPlayerIdInRiverAsCoordinateDTO(@Param("playerId") Integer playerId);

    @Query("SELECT new upstream.salmon.dto.SalmonCoordinateDTO(s.coordinate) FROM Salmon s where s.player.id = :playerId AND s.coordinate IS NULL")
    List<SalmonCoordinateDTO> findByPlayerIdInSeaAsCoordinateDTO(@Param("playerId") Integer playerId);
}
