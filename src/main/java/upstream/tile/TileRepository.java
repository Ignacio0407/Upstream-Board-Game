package upstream.tile;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import upstream.tile.dto.TileCoordinateDTO;
import upstream.tile.dto.TileDTO;
import upstream.model.BaseRepository;

@Repository
public interface TileRepository extends BaseRepository<Tile, TileDTO, Integer>{
    
    @Override
    @Query("SELECT new upstream.tile.dto.TileDTO(t.id, t.capacity, t.orientation, t.salmonsNumber, t.coordinate, t.tileType, t.match.id) FROM Tile t")
    List<TileDTO> findAllAsDTO();

    @Override
    @Query("SELECT new upstream.tile.dto.TileDTO(t.id, t.capacity, t.orientation, t.salmonsNumber, t.coordinate, t.tileType, t.match.id) FROM Tile t where t.id = :id")
    Optional<TileDTO> findByIdAsDTO(Integer id);

    List<Tile> findByMatchId(Integer matchId);

    List<Tile> findByMatchIdAndCoordinateIsNotNull(Integer matchId);

    List<Tile> findByMatchIdAndCoordinateIsNull(Integer matchId);

    @Query("SELECT new upstream.tile.dto.TileDTO(t.id, t.capacity, t.orientation, t.salmonsNumber, t.coordinate, t.tileType, t.match.id) FROM Tile t WHERE t.match.id = :matchId")
    List<TileDTO> findByMatchIdAsDTO(@Param("matchId") Integer matchId);

    @Query("SELECT new upstream.tile.dto.TileDTO(t.id, t.capacity, t.orientation, t.salmonsNumber, t.coordinate, t.tileType, t.match.id) FROM Tile t WHERE t.match.id = :matchId AND t.coordinate IS NULL")
    List<TileDTO> findByMatchIdAndCoordinateIsNullAsDTO(@Param("matchId") Integer matchId);

    @Query("SELECT t FROM Tile t WHERE t.tileType = upstream.tile.TileType.HERON AND t.coordinate IS NOT NULL AND t.match.id = :id")
    public List<Tile> findHeronWithCoordFromGame(@Param("id") Integer id);

    @Query("SELECT t FROM Tile t WHERE t.coordinate.x = :x AND t.coordinate.y = :y")
    Optional<Tile> findByCoordinate(Integer x, Integer y);

    @Query("SELECT new upstream.tile.dto.TileCoordinateDTO(t.id, t.coordinate) FROM Tile t where t.match.id = :matchId AND t.coordinate IS NULL")
    List<TileCoordinateDTO> findByMatchIdNoCoordAsTileCoordinateDTO (Integer matchId);

    @Query("SELECT new upstream.tile.dto.TileCoordinateDTO(t.id, t.coordinate) FROM Tile t where t.match.id = :matchId")
    List<TileCoordinateDTO> findByMatchIdAsTileCoordinateDTO (Integer matchId);

}