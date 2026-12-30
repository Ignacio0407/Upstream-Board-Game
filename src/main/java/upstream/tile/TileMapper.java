package upstream.tile;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;

import upstream.match.Match;
import upstream.match.MatchService;
import upstream.tile.dto.TileDTO;
import upstream.model.EntityMapper;

@Mapper(componentModel = "spring")
public abstract class TileMapper implements EntityMapper<Tile, TileDTO>{
 
    @Autowired
    @Lazy
    protected MatchService matchService;

    @Override
    @Mapping(source = "match.id", target = "matchId")
    public abstract TileDTO toDTO(Tile match);

    @Override
    @Mapping(source = "matchId", target = "match") // needs to resolve the complete User (below)
    public abstract Tile toEntity(TileDTO dto);

    protected Match mapMatch(Integer matchId) {
        return matchId == null ? null : matchService.findById(matchId);
    }
}