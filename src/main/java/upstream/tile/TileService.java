package upstream.tile;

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
import upstream.tile.dto.TileCoordinateDTO;
import upstream.tile.dto.TileDTO;
import upstream.tile.dto.PlaceTileRequest;
import upstream.model.BaseServiceWithDTO;
import upstream.player.Player;

@Service
public class TileService extends BaseServiceWithDTO<Tile, TileDTO, Integer>{

    TileRepository tileRepository;
    TileMapper tileMapper;
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    public TileService(TileRepository tileRepository, TileMapper tileMapper, SimpMessagingTemplate messagingTemplate) {
        super(tileRepository, tileMapper);
        this.tileRepository = tileRepository;
        this.tileMapper = tileMapper;
        this.messagingTemplate = messagingTemplate;
    }

    public List<Tile> findByMatchId(Integer matchId) {
        return this.tileRepository.findByMatchId(matchId);
    }

    public List<Tile> findByMatchIdWithCoordinate(Integer matchId) {
        return this.tileRepository.findByMatchIdAndCoordinateIsNotNull(matchId);
    }

    public List<TileDTO> findByMatchIdAsDTO(Integer matchId) {
        return this.tileRepository.findByMatchIdAsDTO(matchId);
    }

    public List<Tile> findByMatchIdNoCoord(Integer matchId) {
        return this.tileRepository.findByMatchIdAndCoordinateIsNull(matchId);
    }

    public List<TileDTO> findByMatchIdNoCoordAsDTO(Integer matchId) {
        return this.tileRepository.findByMatchIdAndCoordinateIsNullAsDTO(matchId);
    }

    public Tile findByCoordinate(Integer x, Integer y) {
        return this.tileRepository.findByCoordinate(x,y).orElseThrow(() -> new ResourceNotFoundException("Coordinate (" + x + y + ") not found"));
    }

    public List<Tile> findHeronWithCoordsFromGame(Integer matchId){
        return this.tileRepository.findHeronWithCoordFromGame(matchId);
    }

    public List<TileCoordinateDTO> findByMatchIdNoCoordAsTileCoordinateDTO (Integer matchId) {
        return this.tileRepository.findByMatchIdNoCoordAsTileCoordinateDTO(matchId);
    }

    public List<TileCoordinateDTO> findByMatchIdAsTileCoordinateDTO (Integer matchId) {
        return this.tileRepository.findByMatchIdAsTileCoordinateDTO(matchId);
    }

    @Override
    @Transactional
    protected Tile updateEntityFields(Tile newTile, Tile tileToUpdate) {
        tileToUpdate.setCapacity(newTile.getCapacity());
        tileToUpdate.setOrientation(newTile.getOrientation());
        tileToUpdate.setSalmonsNumber(newTile.getSalmonsNumber());
        tileToUpdate.setCoordinate(newTile.getCoordinate());
        tileToUpdate.setTileType(newTile.getTileType());
        tileToUpdate.setMatch(newTile.getMatch());
        return tileToUpdate;
    }

    public TileDTO toDTO(Tile tile) {
        if (tile == null) {
            return null;
        }
        return this.tileMapper.toDTO(tile);
    }

    public List<TileDTO> toDTOList(List<Tile> tiles) {
        return this.tileMapper.toDTOList(tiles);
    }

    public void notifyTilePlacement (TileDTO updatedTile) {
        this.messagingTemplate.convertAndSend("/topic/tiles/place/" + updatedTile.getMatchId(), updatedTile);
    }

    public void notifyTileRotation (TileDTO updatedTile) {
        this.messagingTemplate.convertAndSend("/topic/tiles/rotation/" + updatedTile.getMatchId(), updatedTile);
    }

    public Boolean validateTilePlacement(Integer round, Integer y) {
        int maxAllowedRow = round - 1;
        return y <= maxAllowedRow;
    }

    public Tile findMyTile (List<Tile> tiles, Coordinate myCoordinate) {
        return tiles.stream().filter(t -> t.getCoordinate() != null && t.getCoordinate().equals(myCoordinate)).findFirst().orElse(null);
    }

    private boolean isNotYetPlaceable(Tile tile, Coordinate request) {
        int round = tile.getMatch().getRound();
        return round <= 1 && request.y() > round + 3;
    }

    private Boolean isEnterSpawnSlot (Tile tile, Coordinate request) {
        return tile.getMatch().getRound().equals(6) && request.x().equals(1) && request.y().equals(5);
    }

    private void positionIsValid(Tile tile, Coordinate requestCoordinate) {
        if (isNotYetPlaceable(tile, requestCoordinate) || isEnterSpawnSlot(tile, requestCoordinate))
            throw new ConflictException("No se puede actualizar el Tile en esta ronda");
    }

    @Transactional
    public Tile placeTile(List<Tile> tiles, Tile tile, Match match, Player myPlayer, PlaceTileRequest request) throws NotValidMoveException {
        tile.setOrientation(request.orientation());
        Coordinate requestCoordinate = new Coordinate(request.x(), request.y());
        tiles.forEach(t -> t.positionIsOcccupied(requestCoordinate));
        this.positionIsValid(tile, requestCoordinate);
        tile.setCoordinate(requestCoordinate);
        return tile;
    }

    private void createTile(Tile tile, TileType tileType, Match match, List<Tile> createdTiles) {
        tile.setTileType(tileType);
        tile.setMatch(match);
        tile.setCapacityWithGameLogic(match);
        tile.setOrientation(0);
        tile.setCoordinate(null);
        tile.setSalmonsNumber(0);
        createdTiles.add(tile);
    }

    private void addTiles(Match match, TileType tileType, int count, List<Tile> createdTiles) {
        for (int i = 0; i < count; i++) {
            this.createTile(new Tile(), tileType, match, createdTiles);
        }
    }

    public List<Tile> createMultipleTiles(Match match) {
        List<Tile> createdTiles = new ArrayList<>();
        this.addTiles(match, TileType.WATER, 7, createdTiles);
        this.addTiles(match, TileType.ROCK, 5, createdTiles);
        this.addTiles(match, TileType.HERON, 5, createdTiles);
        this.addTiles(match, TileType.BEAR, 3, createdTiles);
        this.addTiles(match, TileType.EAGLE, 5, createdTiles);
        this.addTiles(match, TileType.JUMP, 4, createdTiles);
        return createdTiles;
    }

}