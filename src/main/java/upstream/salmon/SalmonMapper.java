package upstream.salmon;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;

import upstream.match.Match;
import upstream.match.MatchService;
import upstream.model.EntityMapper;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.salmon.dto.SalmonDTO;

@Mapper(componentModel = "spring")
public abstract class SalmonMapper implements EntityMapper<Salmon, SalmonDTO> {
    
    @Autowired
    @Lazy
    protected PlayerService playerService;

    @Autowired
    @Lazy
    protected MatchService matchService;

    @Override
    @Mapping(source = "player.id", target = "playerId")
    @Mapping(source = "match.id", target = "matchId")
    public abstract SalmonDTO toDTO(Salmon player);

    @Override
    @Mapping(source = "playerId", target = "player") // needs to resolve the complete User (below)
    @Mapping(source = "matchId", target = "match")
    public abstract Salmon toEntity(SalmonDTO dto);

    // Auxiliar methods to mape Integer → Entity
    protected Player mapPlayer(Integer playerId) {
        return playerId == null ? null : playerService.findById(playerId);
    }

    protected Match mapMatch(Integer matchId) {
        return matchId == null ? null : matchService.findById(matchId);
    }

}