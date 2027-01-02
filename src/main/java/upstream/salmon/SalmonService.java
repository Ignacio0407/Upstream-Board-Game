package upstream.salmon;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import upstream.coordinate.Coordinate;
import upstream.exceptions.NotValidMoveException;
import upstream.match.Match;
import upstream.tile.Tile;
import upstream.tile.Tile.Direction;
import upstream.tile.Tile.EnergyAndSalmonLoss;
import upstream.tile.TileService;
import upstream.model.BaseServiceWithDTO;
import upstream.player.Player;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.salmon.dto.SalmonDTO;

@Service
public class SalmonService extends BaseServiceWithDTO<Salmon, SalmonDTO, Integer>{

    SalmonRepository salmonRepository;
    public SalmonMapper salmonMapper;
    TileService tileService;
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    public SalmonService(SalmonRepository salmonRepository, SalmonMapper salmonMapper, TileService tileService, SimpMessagingTemplate messagingTemplate) {
        super(salmonRepository, salmonMapper);
        this.salmonRepository = salmonRepository;
        this.salmonMapper = salmonMapper;
        this.tileService = tileService;
        this.messagingTemplate = messagingTemplate;
    }

    public record MoveContext(
        Tile myTile, Tile toTravel, Coordinate myCoordinate, Coordinate newCoordinate,
        Salmon salmon) {}

    private Tile toWater(Tile tile) {
        return tile.eagleToWater();
    }

    private Tile eagleAction(Tile tile) {
        if (tile.isEagle()) {
            tile = this.toWater(tile);
        }
        return tile;
    }

	public List<Salmon> findAllFromMatch(Integer matchId) {
		return this.salmonRepository.findByMatchId(matchId);
	}

	public List<SalmonDTO> findAllFromMatchDTO(Integer matchId) {
		return this.salmonRepository.findByMatchIdAsDTO(matchId);
	}

	public List<Salmon> findAllFromPlayer(Integer playerId) {
		return this.salmonRepository.findByPlayerId(playerId);
	}

	public List<SalmonDTO> findAllFromPlayerDTO(Integer playerId) {
		return this.salmonRepository.findByPlayerIdAsDTO(playerId);
	}

    public List<Salmon> findFromGameInSpawn(Integer matchId) {
        return this.salmonRepository.findFromGameInSpawn(matchId);
    }

    public List<Salmon> findFromGameInSpawnExceptLast(Integer matchId) {
        return this.salmonRepository.findFromGameInSpawnExceptLast(matchId);
    }

    public List<SalmonDTO> findFromGameInSpawnDTO(Integer matchId) {
        return this.salmonRepository.findFromGameInSpawnAsDTO(matchId);
    }

    public List<Salmon> findAllFromPlayerInRiver(Integer playerId) {
        return this.salmonRepository.findAllFromPlayerInRiver(playerId);
    }

    public List<Salmon> findAllFromPlayerInSea(Integer playerId) {
        return this.salmonRepository.findByPlayerIdAndCoordinateIsNull(playerId);
    }

    public List<Salmon> findSalmonsInSea(Integer matchId) {
        return this.salmonRepository.findByMatchIdAndCoordinateIsNull(matchId);
    }

    public List<Salmon> findSalmonsFromPlayerInSpawn(Integer playerId){
        return this.salmonRepository.findAllFromPlayerInSpawn(playerId);
    }

    public List<Salmon> findByMatchIdNoCoord(Integer matchId){
        return this.salmonRepository.findByMatchIdAndCoordinateIsNull(matchId);
    }

    public Integer findPointsFromAllSalmonInSpawn(Salmon s) {
        return s.isOnSpawn() ? s.getCoordinate().y() - 20 : 0;
    }

    @Transactional
    public List<SalmonCoordinateDTO> findByPlayerIdAsCoordinateDTO (Integer playerId) {
        return this.salmonRepository.findByPlayerIdAsCoordinateDTO(playerId);
    }

    public List<SalmonCoordinateDTO> findByPlayerIdInRiverAsCoordinateDTO (Integer playerId) {
        return this.salmonRepository.findByPlayerIdInRiverAsCoordinateDTO(playerId);
    }

    public List<SalmonCoordinateDTO> findByPlayerIdInSeaAsCoordinateDTO (Integer playerId) {
        return this.salmonRepository.findByPlayerIdInSeaAsCoordinateDTO(playerId);
    }

    public void notifySalmonSpawnUpdate (List<Salmon> salmons) {
        this.messagingTemplate.convertAndSend("/topic/salmons/spawn/" + salmons.get(0).getMatch().getId(), "Update salmons in spawn");
    }

    public List<SalmonDTO> toDTOList(List<Salmon> salmons) {
        return this.salmonMapper.toDTOList(salmons);
    }

    @Override
    @Transactional
    protected Salmon updateEntityFields (Salmon newSalmon, Salmon salmonToUpdate) {
        salmonToUpdate.setPlayer(newSalmon.getPlayer());
        salmonToUpdate.setSalmonsNumber(newSalmon.getSalmonsNumber());
        salmonToUpdate.setSpawningNumber(newSalmon.getSpawningNumber());
        salmonToUpdate.setCoordinate(newSalmon.getCoordinate());
        salmonToUpdate.setSalmonColor(newSalmon.getSalmonColor());
        salmonToUpdate.setMatch(newSalmon.getMatch());
        return salmonToUpdate;
    }

    public List<Salmon> create(Player player) {
        List<Salmon> salmons = new ArrayList<>();
        Match match = player.getMatch();
        for (int i=0; i < 4; i++) {
            Salmon salmon = new Salmon();
            Coordinate coordinate = new Coordinate(null, null);
            salmon.setPlayer(player);
            salmon.setSalmonsNumber(2);
            salmon.setSpawningNumber(0);
            salmon.setCoordinate(coordinate);
            salmon.setSalmonColor(player.getColor());
            salmon.setMatch(match);
            salmons.add(salmon);
        }
        return salmons;
    }

    public Boolean allSalmonsInSpawn(List<SalmonCoordinateDTO> salmons) {
        return salmons.stream().allMatch(SalmonCoordinateDTO::isOnSpawn);
    }

    public void throwExceptionsInitial(Coordinate myCoordinate, Coordinate newCoordinate) {
        if(myCoordinate != null && myCoordinate.equals(newCoordinate)) throw new NotValidMoveException("You cannot go to where yo already are");
        if (myCoordinate == null && !newCoordinate.y().equals(0)) throw new NotValidMoveException("You can only advance from 1 to 1");
    }

    public void throwExceptionsGrid (Coordinate distance, Coordinate myCoordinate, Coordinate newCoordinate) {
        if(distance.y() < 0) throw new NotValidMoveException("You can only move forward");
        if(myCoordinate.y().equals(newCoordinate.y()) && myCoordinate.x().equals(1)) throw new NotValidMoveException("You can only move forward");
        if(List.of(0, 2).contains(myCoordinate.x()) && Math.abs(distance.x()) == 1 && Math.abs(distance.y()) == 1) throw new NotValidMoveException("Not allowed movement");
    }

    public void herons(List<Salmon> salmonsFromPlayer, List<Tile> tiles) {
        List<Tile> herons = tiles.stream().filter(t -> t.isHeron() && t.isPlaced()).toList();
        Map<Coordinate, List<Salmon>> salmonsByCoord = salmonsFromPlayer.stream().collect(Collectors.groupingBy(Salmon::getCoordinate));
        for (Tile heron : herons) {
            List<Salmon> salmonsHere = salmonsByCoord.get(heron.getCoordinate());
            if (salmonsHere != null && !salmonsHere.isEmpty()) {
                Salmon target = salmonsHere.stream().filter(s -> s.getSalmonsNumber() == 2).findFirst().orElse(salmonsHere.get(0));
                target.loseSalmon();
                if (!target.isAlive()) heron.removeSalmon();
            }
        }
    }

    public Salmon findMySalmon(List<Salmon> mySalmons, Integer salmonId) {
        return mySalmons.stream().filter(s -> s.getId().equals(salmonId)).findFirst()
                    .orElseThrow(() -> new NotValidMoveException("Salmon not found or not yours"));
    }

    public record CoordinateInteger(Coordinate coordinate, Tile toTravel, Integer energyUsed, Integer salmonLoss) {}

    public CoordinateInteger handleTileFull(Coordinate newCoordinate, Tile myTile,
        Tile toTravel, List<Tile> tiles, Integer x) {
        Coordinate newCoordinate2 = newCoordinateToTravel(newCoordinate, x, 1);
        Tile toTravel2 = this.tileService.findMyTile(tiles, newCoordinate2);
        if (toTravel2 == null) throw new NotValidMoveException("You cannot go to the tile or it has not still been placed!");
        if (toTravel2.isFull()) throw new NotValidMoveException("The destination tile and the next are full!");

        int salmonLoss = 0;
        if ((myTile != null && myTile.isBear())) salmonLoss++;
        if (toTravel.isBear()) salmonLoss++;
        if (toTravel2.isBear()) salmonLoss++;
        if (toTravel2.isEagle()) salmonLoss++;
        toTravel2 = this.eagleAction(toTravel2);
        return new CoordinateInteger(newCoordinate2, toTravel2, 3, salmonLoss);
    }

    public Coordinate newCoordinateToTravel(Coordinate newCoordinate, Integer x, Integer y) {
        return new Coordinate(newCoordinate.x()+x, newCoordinate.y() + y);
    }

    public CoordinateInteger fromSea(Tile toTravel, List<Tile> tiles, Coordinate newCoordinate) {
        if (toTravel.isFull()) {
            return this.handleTileFull(newCoordinate, null, toTravel, tiles, 0);
        }
        int salmonLoss = toTravel.isEagle() ? 1 : 0;
        EnergyAndSalmonLoss loss = toTravel.enterLoss(Direction.ABOVE);
        salmonLoss += loss.salmonLoss();
        toTravel = this.eagleAction(toTravel);
        Integer energyUsed = loss.energyLoss();
        return new CoordinateInteger(newCoordinate, toTravel, energyUsed, salmonLoss);
    }

    public CoordinateInteger fromGridFull(List<Tile> tiles, MoveContext data) {
        Integer dx = data.newCoordinate().getDirection(data.myCoordinate(),
        "The destination tile is full and there are none to jump to!").dx;
        return this.handleTileFull(data.newCoordinate(), data.myTile(), data.toTravel(), tiles, dx);
    }

    public CoordinateInteger fromGrid(List<Tile> tiles, MoveContext data) {
        Coordinate distance = data.newCoordinate().distanceTo(data.myCoordinate());
        Tile toTravel = data.toTravel();
        this.throwExceptionsGrid(distance, data.myCoordinate(), data.newCoordinate());
        if (toTravel.isFull()) {
            return this.fromGridFull(tiles, data);
        }
        Direction direction = data.newCoordinate().getDirection(data.myCoordinate());
        int salmonLoss = toTravel.isEagle() ? 1 : 0;
        toTravel = this.eagleAction(toTravel);
        EnergyAndSalmonLoss loss = Tile.calculateMoveLoss(toTravel, data.myTile(), direction);
        Integer energyUsed = loss.energyLoss();
        salmonLoss += loss.salmonLoss();
        return new CoordinateInteger(data.newCoordinate(), toTravel, energyUsed, salmonLoss);
    }

    public EnergyAndSalmonLoss enterSpawnMovement(MoveContext data) {
        Integer energyUsed = 1;
        Integer salmonLoss = 0;
        if (data.newCoordinate().isAdjacent(data.myCoordinate())) {
            Direction direction = data.newCoordinate().getDirection(data.myCoordinate());
            EnergyAndSalmonLoss loss = Tile.calculateMoveLoss(null, data.myTile(), direction);
            energyUsed = loss.energyLoss();
            salmonLoss = loss.salmonLoss();
        }
        return new EnergyAndSalmonLoss(energyUsed, salmonLoss);
    }
}
