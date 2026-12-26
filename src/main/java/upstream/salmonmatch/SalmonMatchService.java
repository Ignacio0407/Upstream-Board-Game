package upstream.salmonmatch;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import upstream.coordinate.Coordinate;
import upstream.exceptions.InsufficientEnergyException;
import upstream.exceptions.NotValidMoveException;
import upstream.match.Match;
import upstream.matchtile.MatchTile;
import upstream.matchtile.MatchTile.Direction;
import upstream.matchtile.MatchTile.EnergyAndSalmonLoss;
import upstream.matchtile.MatchTileService;
import upstream.model.BaseServiceWithDTO;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.salmon.Salmon;
import upstream.salmon.SalmonService;
import upstream.salmonmatch.dto.SMCoordinateDTO;
import upstream.salmonmatch.dto.SalmonMatchDTO;

@Service
public class SalmonMatchService extends BaseServiceWithDTO<SalmonMatch, SalmonMatchDTO, Integer>{

    SalmonMatchRepository salmonMatchRepository;
    public SalmonMatchMapper salmonMatchMapper;
    PlayerService playerService;
    SalmonService salmonService;
    MatchTileService matchTileService;
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    public SalmonMatchService(SalmonMatchRepository salmonMatchRepository, SalmonMatchMapper salmonMatchMapper,  PlayerService playerService,  SalmonService salmonService,  MatchTileService matchTileService, SimpMessagingTemplate messagingTemplate) {
        super(salmonMatchRepository, salmonMatchMapper);
        this.salmonMatchRepository = salmonMatchRepository;
        this.salmonMatchMapper = salmonMatchMapper;
        this.playerService = playerService;
        this.salmonService = salmonService;
        this.matchTileService = matchTileService;
        this.messagingTemplate = messagingTemplate;
    }

    public record MoveContext(
        MatchTile myTile, MatchTile toTravel, Coordinate myCoordinate, Coordinate newCoordinate,
        SalmonMatch salmonMatch, Player player) {}

    private MatchTile toWater(MatchTile tile) {
        return tile.eagleToWater(this.matchTileService.getWaterTile());
    }

    private MatchTile eagleAction(SalmonMatch salmonMatch, MatchTile matchTile) {
        if (matchTile.isEagle()) {
            salmonMatch.loseSalmon();
            matchTile = this.toWater(matchTile);
        }
        return matchTile;
    }

	public List<SalmonMatch> findAllFromMatch(Integer matchId) {
		return this.salmonMatchRepository.findByMatchId(matchId);
	}

	public List<SalmonMatchDTO> findAllFromMatchDTO(Integer matchId) {
		return this.salmonMatchRepository.findByMatchIdAsDTO(matchId);
	}

	public List<SalmonMatch> findAllFromPlayer(Integer playerId) {
		return this.salmonMatchRepository.findByPlayerId(playerId);
	}

	public List<SalmonMatchDTO> findAllFromPlayerDTO(Integer playerId) {
		return this.salmonMatchRepository.findByPlayerIdAsDTO(playerId);
	}

    public List<SalmonMatch> findFromGameInSpawn(Integer matchId) {
        return this.salmonMatchRepository.findFromGameInSpawn(matchId);
    }

    public List<SalmonMatchDTO> findFromGameInSpawnDTO(Integer matchId) {
        return this.salmonMatchRepository.findFromGameInSpawnAsDTO(matchId);
    }

    public List<SalmonMatch> findAllFromPlayerInRiver(Integer playerId) {
        return this.salmonMatchRepository.findAllFromPlayerInRiver(playerId);
    }

    public List<SalmonMatch> findAllFromPlayerInSea(Integer playerId) {
        return this.salmonMatchRepository.findByPlayerIdAndCoordinateIsNull(playerId);
    }

    public List<SalmonMatch> findSalmonsInSea(Integer matchId) {
        return this.salmonMatchRepository.findByMatchIdAndCoordinateIsNull(matchId);
    }

    public List<SalmonMatch> findSalmonsFromPlayerInSpawn(Integer playerId){
        return this.salmonMatchRepository.findAllFromPlayerInSpawn(playerId);
    }

    public List<SalmonMatch> findByMatchIdNoCoord(Integer matchId){
        return this.salmonMatchRepository.findByMatchIdAndCoordinateIsNull(matchId);
    }

    public Integer findPointsFromAllSalmonInSpawn(SalmonMatch sm) {
        return sm.isOnSpawn() ? sm.getCoordinate().y() - 20 : 0;
    }

    @Transactional
    public List<SMCoordinateDTO> findByPlayerIdAsCoordinateDTO (Integer playerId) {
        return this.salmonMatchRepository.findByPlayerIdAsCoordinateDTO(playerId);
    }

    public List<SMCoordinateDTO> findByPlayerIdInRiverAsCoordinateDTO (Integer playerId) {
        return this.salmonMatchRepository.findByPlayerIdInRiverAsCoordinateDTO(playerId);
    }

    public List<SMCoordinateDTO> findByPlayerIdInSeaAsCoordinateDTO (Integer playerId) {
        return this.salmonMatchRepository.findByPlayerIdInSeaAsCoordinateDTO(playerId);
    }

    public void notifySalmonMatchSpawnUpdate (List<SalmonMatch> salmonMatches) {
        this.messagingTemplate.convertAndSend("/topic/salmons/spawn/" + salmonMatches.get(0).getMatch().getId(), "Update salmons in spawn");
    }

    public List<SalmonMatchDTO> toDTOList(List<SalmonMatch> salmonMatches) {
        return this.salmonMatchMapper.toDTOList(salmonMatches);
    }

    @Override
    @Transactional
    protected SalmonMatch updateEntityFields (SalmonMatch newSalmonMatch, SalmonMatch salmonMatchToUpdate) {
        salmonMatchToUpdate.setPlayer(newSalmonMatch.getPlayer());
        salmonMatchToUpdate.setSalmonsNumber(newSalmonMatch.getSalmonsNumber());
        salmonMatchToUpdate.setSpawningNumber(newSalmonMatch.getSpawningNumber());
        salmonMatchToUpdate.setCoordinate(newSalmonMatch.getCoordinate());
        salmonMatchToUpdate.setSalmon(newSalmonMatch.getSalmon());
        salmonMatchToUpdate.setMatch(newSalmonMatch.getMatch());
        return salmonMatchToUpdate;
    }

    public List<SalmonMatch> create(Player player) {
        List<SalmonMatch> salmonMatches = new ArrayList<>();
        Match match = player.getMatch();
        for (int i=0; i < 4; i++) {
            SalmonMatch salmonMatch = new SalmonMatch();
            Salmon salmon = this.salmonService.findFirstByColor(player.getColor());
            Coordinate coordinate = new Coordinate(null, null);
            salmonMatch.setPlayer(player);
            salmonMatch.setSalmonsNumber(2);
            salmonMatch.setSpawningNumber(0);
            salmonMatch.setCoordinate(coordinate);
            salmonMatch.setSalmon(salmon);
            salmonMatch.setMatch(match);
            salmonMatches.add(salmonMatch);
        }
        return salmonMatches;
    }

    public void setSalmonImage (SalmonMatch salmonMatch) {
        if (!salmonMatch.getSalmon().getImage().contains("1") && salmonMatch.getSalmonsNumber() == 1)
            salmonMatch.setSalmon(this.salmonService.findById(salmonMatch.getSalmon().getId()+5));
    }

    public void throwExceptionsInitial(Coordinate myCoordinate, Coordinate newCoordinate, Player player, MatchTile toTravel) {
        if(myCoordinate != null && myCoordinate.equals(newCoordinate)) throw new NotValidMoveException("You cannot go to where yo already are");
        if (player.noEnergy()) throw new InsufficientEnergyException("Not enough energy for that move");
        if (myCoordinate == null && !newCoordinate.y().equals(0)) throw new NotValidMoveException("You can only advance from 1 to 1");
        if (player.getEnergy() < 3 && toTravel.isFull()) throw new NotValidMoveException("The tile is full and you don't have enough energy to jump!");
    }

    public void throwExceptionsGrid (Coordinate distance, Coordinate myCoordinate, Coordinate newCoordinate, MatchTile toTravel, Player player) {
        if(distance.y() < 0) throw new NotValidMoveException("You can only move forward");
        if(myCoordinate.y().equals(newCoordinate.y()) && myCoordinate.x().equals(1)) throw new NotValidMoveException("You can only move forward");
        if(List.of(0, 2).contains(myCoordinate.x()) && Math.abs(distance.x()) == 1 && Math.abs(distance.y()) == 1) throw new NotValidMoveException("Not allowed movement");
        if (player.getEnergy() < 3 && toTravel.isFull()) {
            throw new NotValidMoveException("The tile is full and you don't have enough energy to jump!");
        }
    }

    public MatchTile handleTileFull(Coordinate newCoordinate, SalmonMatch salmonMatch, MatchTile myTile,
        MatchTile toTravel, List<MatchTile> matchTiles, Integer x) {
        Coordinate newCoordinate2 = newCoordinateToTravel(newCoordinate, x, 1);
        MatchTile toTravel2 = this.matchTileService.findMyTile(matchTiles, newCoordinate2);
        if (toTravel2 == null) throw new NotValidMoveException("You cannot go to the tile or it has not still been placed!");
        if (toTravel2.isFull()) throw new NotValidMoveException("The destination tile and the next are full!");

        int salmonLoss = 0;
        if ((myTile != null && myTile.isBear())) salmonLoss++;
        if (toTravel.isBear()) salmonLoss++;
        if (toTravel2.isBear()) salmonLoss++;
        toTravel2 = this.eagleAction(salmonMatch, toTravel2);
        salmonMatch.loseSalmons(salmonLoss);
        return toTravel2;
    }

    public Coordinate newCoordinateToTravel(Coordinate newCoordinate, Integer x, Integer y) {
        return new Coordinate(newCoordinate.x()+x, newCoordinate.y() + y);
    }

    public void herons(List<SalmonMatch> salmonMatchesFromPlayer, List<MatchTile> matchTiles) {
        List<MatchTile> herons = matchTiles.stream()
            .filter(t -> t.getTile() != null && t.isHeron() && t.isPlaced()).toList();
        Map<Coordinate, List<SalmonMatch>> salmonsByCoord = salmonMatchesFromPlayer.stream().collect(Collectors.groupingBy(SalmonMatch::getCoordinate));
        for (MatchTile heron : herons) {
            List<SalmonMatch> salmonsHere = salmonsByCoord.get(heron.getCoordinate());
            if (salmonsHere != null && !salmonsHere.isEmpty()) {
                SalmonMatch target = salmonsHere.stream().filter(s -> s.getSalmonsNumber() == 2).findFirst().orElse(salmonsHere.get(0));
                target.loseSalmon();
                this.setSalmonImage(target);
                if (!target.isAlive()) heron.removeSalmon();
            }
        }
    }

    public record CoordinateInteger(Coordinate coordinate, MatchTile toTravel, Integer energyUsed) {}

    public CoordinateInteger fromSea(MatchTile toTravel, SalmonMatch salmonMatch, List<MatchTile> matchTiles, Coordinate newCoordinate, Player player) {
        MatchTile toTravel2 = null;
        Coordinate newCoordinate2 = null;
        Integer energyUsed = 1;

        if (toTravel.isFull()) {
            toTravel2 = this.handleTileFull(newCoordinate, salmonMatch, null, toTravel, matchTiles, 0);
            return new CoordinateInteger(newCoordinateToTravel(newCoordinate, 0, 1), toTravel2, 3);
        }
        else {
            EnergyAndSalmonLoss loss = toTravel.enterLoss(Direction.ABOVE);
            energyUsed = loss.energyLoss();
            this.playerService.throwExceptionNotEnoughEnergy(player, energyUsed);
            salmonMatch.loseSalmons(loss.salmonLoss());
        }
        return new CoordinateInteger(newCoordinate2, toTravel2, energyUsed);
    }

    public CoordinateInteger fromGridFull(List<MatchTile> matchTiles, MoveContext data) {
        if (null != data.myCoordinate().x()) {
            Integer dx = data.newCoordinate().getDirection(data.myCoordinate(),
            "The destination tile is full and there are none to jump to!").dx;

            MatchTile nextToTravel = handleTileFull(data.newCoordinate(), data.salmonMatch(), data.myTile(), data.toTravel(), matchTiles, dx);
            Coordinate nextCoordinate = newCoordinateToTravel(data.newCoordinate(), dx, 1);
            this.playerService.throwExceptionNotEnoughEnergy(data.player(), 3);
            data.myTile().removeSalmon();
            this.setSalmonImage(data.salmonMatch());
            return new CoordinateInteger(nextCoordinate, nextToTravel, 3);
        }
        throw new IllegalStateException("Move from full tile couldn't be calculated");
    }

    public Integer fromGrid(MoveContext data) {
        Coordinate distance = data.newCoordinate().distanceTo(data.myCoordinate());
        MatchTile toTravel = data.toTravel();
        this.throwExceptionsGrid(distance, data.myCoordinate(), data.newCoordinate(), toTravel, data.player());

        Direction direction = data.newCoordinate().getDirection(data.myCoordinate());
        toTravel = this.eagleAction(data.salmonMatch(), toTravel);
        EnergyAndSalmonLoss loss = MatchTile.calculateMoveLoss(toTravel, data.myTile(), direction);
        Integer energyUsed = loss.energyLoss();
        this.playerService.throwExceptionNotEnoughEnergy(data.player(), energyUsed);
        data.salmonMatch().loseSalmons(loss.salmonLoss());
        data.myTile().removeSalmon();
        return energyUsed;
    }

    public Integer enterSpawnMovement(MoveContext data) {
        Integer energyUsed = 1;

        if (Math.abs(data.myCoordinate().x() - data.newCoordinate().x()) <= 1 && Math.abs(data.myCoordinate().y() - data.newCoordinate().y()) <= 1) {
            Direction direction = data.newCoordinate().getDirection(data.myCoordinate());
            EnergyAndSalmonLoss loss = MatchTile.calculateMoveLoss(null, data.myTile(), direction);
            energyUsed = loss.energyLoss();
            data.salmonMatch().loseSalmons(loss.salmonLoss());
            data.myTile().removeSalmon();
        }
        this.playerService.throwExceptionNotEnoughEnergy(data.player(), energyUsed);
        return energyUsed;
    }
}
