package upstream.matchtile;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import upstream.coordinate.Coordinate;
import upstream.exceptions.ConflictException;
import upstream.exceptions.NotValidMoveException;
import upstream.exceptions.ResourceNotFoundException;
import upstream.match.Match;
import upstream.matchtile.dto.MTCoordinateDTO;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.matchtile.dto.PlaceTileRequest;
import upstream.model.BaseServiceWithDTO;
import upstream.player.Player;
import upstream.tile.TileType;

@Service
public class MatchTileService extends BaseServiceWithDTO<MatchTile, MatchTileDTO, Integer>{

    MatchTileRepository matchTileRepository;
    MatchTileMapper matchTileMapper;
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    public MatchTileService(MatchTileRepository matchTileRepository, MatchTileMapper matchTileMapper, SimpMessagingTemplate messagingTemplate) {
        super(matchTileRepository, matchTileMapper);
        this.matchTileRepository = matchTileRepository;
        this.matchTileMapper = matchTileMapper;
        this.messagingTemplate = messagingTemplate;
    }

    public List<MatchTile> findByMatchId(Integer matchId) {
        return this.matchTileRepository.findByMatchId(matchId);
    }

    public List<MatchTileDTO> findByMatchIdAsDTO(Integer matchId) {
        return this.matchTileRepository.findByMatchIdAsDTO(matchId);
    }

    public List<MatchTile> findByMatchIdNoCoord(Integer matchId) {
        return this.matchTileRepository.findByMatchIdAndCoordinateIsNull(matchId);
    }

    public List<MatchTileDTO> findByMatchIdNoCoordAsDTO(Integer matchId) {
        return this.matchTileRepository.findByMatchIdAndCoordinateIsNullAsDTO(matchId);
    }

    public MatchTile findByCoordinate(Integer x, Integer y) {
        return this.matchTileRepository.findByCoordinate(x,y).orElseThrow(() -> new ResourceNotFoundException("Coordinate (" + x + y + ") not found"));
    }

    public List<MatchTile> findHeronWithCoordsFromGame(Integer matchId){
        return this.matchTileRepository.findHeronWithCoordFromGame(matchId);
    }

    public List<MTCoordinateDTO> findByMatchIdNoCoordAsMTCoordinateDTO (Integer matchId) {
        return this.matchTileRepository.findByMatchIdNoCoordAsMTCoordinateDTO(matchId);
    }

    public List<MTCoordinateDTO> findByMatchIdAsMTCoordinateDTO (Integer matchId) {
        return this.matchTileRepository.findByMatchIdAsMTCoordinateDTO(matchId);
    }

    @Override
    @Transactional
    protected MatchTile updateEntityFields(MatchTile newMatchTile, MatchTile matchTileToUpdate) {
        matchTileToUpdate.setCapacity(newMatchTile.getCapacity());
        matchTileToUpdate.setOrientation(newMatchTile.getOrientation());
        matchTileToUpdate.setSalmonsNumber(newMatchTile.getSalmonsNumber());
        matchTileToUpdate.setCoordinate(newMatchTile.getCoordinate());
        matchTileToUpdate.setTileType(newMatchTile.getTileType());
        matchTileToUpdate.setMatch(newMatchTile.getMatch());
        return matchTileToUpdate;
    }

    public MatchTileDTO toDTO(MatchTile matchTile) {
        if (matchTile == null) {
            return null;
        }
        return this.matchTileMapper.toDTO(matchTile);
    }

    public List<MatchTileDTO> toDTOList(List<MatchTile> matchTiles) {
        return this.matchTileMapper.toDTOList(matchTiles);
    }

    public void notifyTilePlacement (MatchTileDTO updatedTile) {
        this.messagingTemplate.convertAndSend("/topic/tiles/place/" + updatedTile.getMatchId(), updatedTile);
    }

    public void notifyTileRotation (MatchTileDTO updatedTile) {
        this.messagingTemplate.convertAndSend("/topic/tiles/rotation/" + updatedTile.getMatchId(), updatedTile);
    }

    public Boolean validateTilePlacement(Integer round, Integer y) {
        int maxAllowedRow = round - 1;  
        return y <= maxAllowedRow;
    }

    public MatchTile findMyTile (List<MatchTile> matchTiles, Coordinate myCoordinate) {
        return matchTiles.stream().filter(mt -> mt.getCoordinate() != null && mt.getCoordinate().equals(myCoordinate)).findFirst().orElse(null);
    }

    public record Tuple (Match match, MatchTile matchTile) {}

    @Transactional
    public Tuple updateCoordinate(List<MatchTile> matchTiles, MatchTile matchTile, Match match, Player myPlayer, PlaceTileRequest request) throws NotValidMoveException {
        if (request.orientation() != null) {
            matchTile.setOrientation(request.orientation());
        }
        
        if (!Integer.valueOf(0).equals(request.y())) {
            boolean hasSupport = matchTiles.stream().filter(mT -> mT.getCoordinate() != null)
                .anyMatch(mT -> mT.getCoordinate().y().equals(request.y() - 1) && mT.getCoordinate().x().equals(request.x()));

            if (!hasSupport && !request.y().equals(1)) {
                throw new ResourceNotFoundException("No se puede actualizar el MatchTile en esta ronda", "ID", matchTile.getId());
            }
        }
        boolean positionOccupied = matchTiles.stream()
        .anyMatch(mT -> mT.getCoordinate() != null && mT.getCoordinate().x().equals(request.x()) && mT.getCoordinate().y().equals(request.y()));
        if (positionOccupied)
            throw new ConflictException("Ya existe una MatchTile en las coordenadas especificadas.");
    
        if((matchTile.getMatch().getRound().equals(0) && request.y() > 3) || (matchTile.getMatch().getRound().equals(1) && request.y() > 4)
        || (matchTile.getMatch().getRound().equals(6) && request.x().equals(1) && request.y().equals(5)))
            throw new ConflictException("No se puede actualizar el MatchTile en esta ronda");
             
        if (request.x() != null && request.y() != null) {
            matchTile.setCoordinate(new Coordinate(request.x(), request.y()));
        }
        return new Tuple(match, matchTile);
    }

    private void createMatchTile(MatchTile matchTile, TileType tileType, Match match, List<MatchTile> createdTiles) {
        matchTile.setTileType(tileType);
        matchTile.setMatch(match);
        if (tileType == TileType.ROCK) {
            if (match.getPlayersNumber() > 2) matchTile.setCapacity(match.getPlayersNumber()-1);
            else matchTile.setCapacity(2); 
        }
        else matchTile.setCapacity(match.getPlayersNumber());
        matchTile.setOrientation(0);
        matchTile.setCoordinate(null);
        matchTile.setSalmonsNumber(0);
        createdTiles.add(matchTile);
    }

    private void addMatchTiles(Match match, TileType tileType, int count, List<MatchTile> createdTiles) {
        for (int i = 0; i < count; i++) {
            this.createMatchTile(new MatchTile(), tileType, match, createdTiles);
        }
    }

    public List<MatchTile> createMultipleMatchTiles(Match match) {
        List<MatchTile> createdTiles = new ArrayList<>();
        this.addMatchTiles(match, TileType.WATER, 7, createdTiles);
        this.addMatchTiles(match, TileType.ROCK, 5, createdTiles);
        this.addMatchTiles(match, TileType.HERON, 5, createdTiles);
        this.addMatchTiles(match, TileType.BEAR, 3, createdTiles);
        this.addMatchTiles(match, TileType.EAGLE, 5, createdTiles);
        this.addMatchTiles(match, TileType.JUMP, 4, createdTiles);
        return createdTiles;
    }

}