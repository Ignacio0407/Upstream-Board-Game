package upstream.matchtile;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import upstream.matchtile.dto.MTCoordinateDTO;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.model.BaseRepository;

@Repository
public interface MatchTileRepository extends BaseRepository<MatchTile, MatchTileDTO, Integer>{
    
    @Override
    @Query("SELECT new upstream.matchtile.dto.MatchTileDTO(mt.id, mt.capacity, mt.orientation, mt.salmonsNumber, mt.coordinate, mt.tileType, mt.match.id) FROM MatchTile mt")
    List<MatchTileDTO> findAllAsDTO();

    @Override
    @Query("SELECT new upstream.matchtile.dto.MatchTileDTO(mt.id, mt.capacity, mt.orientation, mt.salmonsNumber, mt.coordinate, mt.tileType, mt.match.id) FROM MatchTile mt where mt.id = :id")
    Optional<MatchTileDTO> findByIdAsDTO(Integer id);

    List<MatchTile> findByMatchId(Integer matchId);

    List<MatchTile> findByMatchIdAndCoordinateIsNull(Integer matchId);

    @Query("SELECT new upstream.matchtile.dto.MatchTileDTO(mt.id, mt.capacity, mt.orientation, mt.salmonsNumber, mt.coordinate, mt.tileType, mt.match.id) FROM MatchTile mt WHERE mt.match.id = :matchId")
    List<MatchTileDTO> findByMatchIdAsDTO(@Param("matchId") Integer matchId);

    @Query("SELECT new upstream.matchtile.dto.MatchTileDTO(mt.id, mt.capacity, mt.orientation, mt.salmonsNumber, mt.coordinate, mt.tileType, mt.match.id) FROM MatchTile mt WHERE mt.match.id = :matchId AND mt.coordinate IS NULL")
    List<MatchTileDTO> findByMatchIdAndCoordinateIsNullAsDTO(@Param("matchId") Integer matchId);

    @Query("SELECT mt FROM MatchTile mt WHERE mt.tileType = upstream.tile.TileType.HERON AND mt.coordinate IS NOT NULL AND mt.match.id = :id")
    public List<MatchTile> findHeronWithCoordFromGame(@Param("id") Integer id);

    @Query("SELECT mt FROM MatchTile mt WHERE mt.coordinate.x = :x AND mt.coordinate.y = :y")
    Optional<MatchTile> findByCoordinate(Integer x, Integer y);

    @Query("SELECT new upstream.matchtile.dto.MTCoordinateDTO(mt.id, mt.coordinate) FROM MatchTile mt where mt.match.id = :matchId AND mt.coordinate IS NULL")
    List<MTCoordinateDTO> findByMatchIdNoCoordAsMTCoordinateDTO (Integer matchId);

    @Query("SELECT new upstream.matchtile.dto.MTCoordinateDTO(mt.id, mt.coordinate) FROM MatchTile mt where mt.match.id = :matchId")
    List<MTCoordinateDTO> findByMatchIdAsMTCoordinateDTO (Integer matchId);

}