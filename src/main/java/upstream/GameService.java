package upstream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;

import jakarta.validation.constraints.NotNull;
import upstream.coordinate.Coordinate;
import upstream.exceptions.InsufficientEnergyException;
import upstream.exceptions.NotValidMoveException;
import upstream.exceptions.ResourceNotFoundException;
import upstream.match.Match;
import upstream.match.MatchService;
import upstream.match.Phase;
import upstream.match.State;
import upstream.match.dto.CreateMatchRequest;
import upstream.match.dto.DashboardMatchDTO;
import upstream.match.dto.MatchDTO;
import upstream.tile.Tile;
import upstream.tile.Tile.EnergyAndSalmonLoss;
import upstream.tile.TileService;
import upstream.tile.dto.TileCoordinateDTO;
import upstream.tile.dto.TileDTO;
import upstream.tile.dto.PlaceTileRequest;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.player.PlayerService.CreatePlayerTuple;
import upstream.player.PlayerService.NextPlayerResult;
import upstream.player.playerdto.CreatePlayerRequest;
import upstream.player.playerdto.LobbyPlayerDTO;
import upstream.salmon.Salmon;
import upstream.salmon.SalmonService;
import upstream.salmon.SalmonService.CoordinateInteger;
import upstream.salmon.SalmonService.MoveContext;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.salmon.dto.SalmonDTO;
import upstream.user.User;
import upstream.user.UserService;
import upstream.userachievement.UserAchievementService;

@Service
public class GameService {
    
    private final MatchService matchService;
    private final PlayerService playerService;
    private final TileService tileService;
    private final SalmonService salmonService;
    private final UserService userService;
    private final UserAchievementService userAchievementService;
    private final SimpMessagingTemplate messagingTemplate;
    private final ApplicationEventPublisher eventPublisher;

    public GameService(MatchService matchService, PlayerService playerService, TileService tileService, SalmonService salmonService, UserService userService, UserAchievementService userAchievementService, SimpMessagingTemplate messagingTemplate, ApplicationEventPublisher eventPublisher) {
        this.matchService = matchService;
        this.playerService = playerService;
        this.tileService = tileService;
        this.salmonService = salmonService;
        this.userService = userService;
        this.userAchievementService = userAchievementService;
        this.messagingTemplate = messagingTemplate;
        this.eventPublisher = eventPublisher;
    }

    public record MatchUpdatedEvent(MatchDTO matchDto) {}
    public record PlayersUpdatedEvent(Integer matchId) {}
    public record PlayerUpdateEvent(LobbyPlayerDTO player) {}
    public record MatchStartedEvent(Integer matchId) {}
    public record MatchDashboardUpdatedEvent(DashboardMatchDTO matchDto) {}
    public record TilesAndSalmonsUpdatedEvent(Integer matchId) {}
    public record TilesAndSalmonsDeltaEvent(Integer matchId, List<TileDTO> tiles, List<SalmonDTO> salmons) {}
    public record SalmonSpawnUpdateEvent(Integer matchId, List<SalmonDTO> salmons) {}
    public record TileUpdatedEvent(TileDTO tile) {}

    private void publishMatchDashboardUpdated(Match match) {
        this.eventPublisher.publishEvent(new MatchDashboardUpdatedEvent(this.matchService.toDashboardDTO(match)));
    }

    private void publishMatchUpdate(Match matchUpdatedEvent) {
        this.eventPublisher.publishEvent(new MatchUpdatedEvent(this.matchService.toDTO(matchUpdatedEvent)));
    }

    //MatchService

    public void notifyPlayerAndMatchUpdate (Match match) {
        this.matchService.save(match);
        this.playerService.notifyPlayersUpdate(match.getId());
        this.matchService.notifyMatchUpdate(match);
    }

    @Transactional
    public MatchDTO createMatchWMatchCreator(Integer userId, CreateMatchRequest request) {
        User u = this.userService.findById(userId);
        Match m = this.matchService.createMatchWMatchCreator(u, request);
        this.matchService.save(m);
        this.publishMatchDashboardUpdated(m);
        return this.matchService.toDTO(m);
    }

    @Transactional
    public void startGame(Integer matchId) throws ResourceNotFoundException {
        Match match = this.matchService.findById(matchId);
        List<Player> player = this.playerService.findPlayersByMatch(matchId);
        Match m = this.matchService.startGame(match, player);
        this.matchService.save(m);
        this.publishMatchUpdate(m);
        this.publishMatchDashboardUpdated(m);
    }

    @Transactional
    public void changeInitialPlayer(Match match) {
        List<Player> players = this.playerService.findAlivePlayersByMatchSortedPlayerOrder(match.getId());
        Match m = this.matchService.changeInitialPlayer(match, players);
        this.matchService.save(m);
    }

    private Player findNextEligiblePlayer(Player currentPlayer, List<Player> players, List<Player> playersFinished, int currentIndex, Match match) {
        int nPlayers = players.size();
        Player nextPlayer = players.get(currentIndex);
        while (playersFinished.contains(nextPlayer)) {
            currentIndex = (currentIndex + 1) % nPlayers;
            nextPlayer = players.get(currentIndex);
            if (nextPlayer.equals(currentPlayer) &&
                this.salmonService.findByPlayerIdAsCoordinateDTO(currentPlayer.getId()).stream().allMatch(s -> s.isOnSpawn()) &&
                !match.getState().equals(State.FINALIZED)) {
                match.setState(State.FINALIZED);
                this.finalScore(match.getId());
                break;
            }
        }
        return nextPlayer;
    }

    private void handleEarlyPhase(Match match, Player player, List<Player> players, List<TileCoordinateDTO> tilesNoCoord) {
        if (players.stream().allMatch(p -> p.noEnergy())) {
            if (!tilesNoCoord.isEmpty()) match.setPhase(Phase.TILES);
            match.setRound(match.getRound() + 1);
            this.changeInitialPlayer(match);
            match.setActualPlayer(match.getInitialPlayer());
        } else {
            Player nextPlayer = this.playerService.findNextPlayer(player, players).player();
            match.setActualPlayer(nextPlayer);
        }
    }

    private void changePlayerTurn(Player player) {
        Match match = player.getMatch();
        List<Player> players = this.playerService.findAlivePlayersByMatchSortedPlayerOrder(match.getId());
        List<TileCoordinateDTO> tilesNoCoord = new ArrayList<>();
        if (match.getRound() <= 6) tilesNoCoord = tileService.findByMatchIdNoCoordAsTileCoordinateDTO(match.getId());
        if (match.getRound() > 6) {
            List<Player> playersFinished = playerService.findAlivePlayersByMatch(match.getId()).stream().filter(
                p -> salmonService.findByPlayerIdAsCoordinateDTO(p.getId()).stream().allMatch(s -> s.isOnSpawn())).toList();
            NextPlayerResult nxt = playerService.findNextPlayer(player, players);
            Player nextPlayer = this.findNextEligiblePlayer(player, players, playersFinished, nxt.nextIndex(), match);
            match.setActualPlayer(nextPlayer);
        } else {
            this.handleEarlyPhase(match, player, players, tilesNoCoord);
        }
        this.matchService.save(match);
    }

    private record Triple (List<Tile> tiles, List<Salmon> salmons, List<Player> players) {};

    private void checkGameHasFinished (Match match, Triple data) {
        List<Tile> tiles = data.tiles;
        List<Salmon> salmons = data.salmons;
        List<Player> players = data.players;
        if (this.checkFinishCondition(tiles, salmons, players, match)) {
            match.setState(State.FINALIZED);
            this.matchService.save(match);
            this.finalScore(match.getId());
        }
    }

    private Boolean checkFinishCondition (List<Tile> tiles, List<Salmon> salmons, List<Player> players, Match match) {
        return (tiles.isEmpty() || salmons.isEmpty() || players.stream().allMatch(p -> Boolean.FALSE.equals(p.getAlive()))
            || players.stream().allMatch(p -> this.checkPlayerFinished(p.getId())))
            && !match.getState().equals(State.FINALIZED);
    }

    private void noMoreTilesToPlaceRechargeEnergy (List<Player> players, Match match) {
        players.forEach(p -> p.rechargeEnergy());
        this.playerService.saveAll(players);
        match.setPhase(Phase.MOVING);
        match.setActualPlayer(match.getInitialPlayer());
        this.matchService.save(match);
    }

    private void noMoreTilesToPlacePlayers (Match match, Player player, List<Player> players) {
        match.setPhase(Phase.MOVING);
        if(Boolean.TRUE.equals(this.playerService.checkPlayerNoEnergy(player))){
            this.changePlayerTurn(player);
        }
        if(players.stream().allMatch(p -> p.noEnergy())) {
            List<Salmon> salmonsInSpawn = this.salmonService.findFromGameInSpawn(match.getId());
            if (salmonsInSpawn != null && !salmonsInSpawn.isEmpty()) {
                List<Salmon> salmonsInSpawnExceptLast = salmonsInSpawn.stream()
                        .filter(s -> s.getCoordinate().y() < 25)
                        .toList();
                if (!salmonsInSpawnExceptLast.isEmpty()) {
                    salmonsInSpawnExceptLast.forEach(s -> s.setCoordinate(new Coordinate(s.getCoordinate().x(), s.getCoordinate().y() + 1)));
                    this.salmonService.saveAll(salmonsInSpawnExceptLast);
                    this.eventPublisher.publishEvent(
                            new SalmonSpawnUpdateEvent(match.getId(), this.salmonService.toDTOList(salmonsInSpawnExceptLast)));
                }
            }
            players.forEach(p -> p.rechargeEnergy());
            this.playerService.saveAll(players);
            match.setRound(match.getRound()+1);
        }
        this.matchService.save(match);
    }

    @Transactional()
    public void changePhase(Integer matchId, Integer playerId) {
        Match match = this.matchService.findById(matchId);
        Player player = this.playerService.findById(playerId);
        match.isPlayerTurn(player);
        Phase phase = match.getPhase();
        List<TileCoordinateDTO> tilesNoCoord = new ArrayList<>();
        if (match.getRound() <= 6) tilesNoCoord = this.tileService.findByMatchIdNoCoordAsTileCoordinateDTO(matchId);
        List<Player> players = this.playersForChangePhase(matchId);
        if (tilesNoCoord.isEmpty() && phase == Phase.TILES) {
            this.noMoreTilesToPlaceRechargeEnergy(players, match);
        }
        else if (tilesNoCoord.isEmpty()) {
            this.noMoreTilesToPlacePlayers(match, player, players);
        }
        else if (phase.equals(Phase.TILES)) {
            List<Integer> coordinatesToPlaceEachRound = List.of(17, 14, 11, 8, 5, 2, 0);
            if (coordinatesToPlaceEachRound.contains(tilesNoCoord.size()))
                this.noMoreTilesToPlaceRechargeEnergy(players, match);
            if (match.getRound() == 0 && tilesNoCoord.size() != 17) this.changePlayerTurn(player);
        }
        else
            if (Boolean.TRUE.equals(this.playerService.checkPlayerNoEnergy(player))) this.changePlayerTurn(player);

        if (match.getRound() >= 1 && this.checkPlayerIsDead(playerId)) {
            this.playerService.setPlayerDead(player);
            this.changePlayerTurn(player);
        }
        else if (match.getRound() >= 6 && this.checkPlayerFinished(playerId)) {
            this.playerService.setPlayerNoEnergy(player);
            this.changePlayerTurn(player);
        }
        Triple data = this.endRound(match);
        if (match.getRound() >= 2)
            this.checkGameHasFinished(match, data);

        // DTOs are built with the updated data in the session and the event is published (not yet sent to the client)
        this.eventPublisher.publishEvent(new PlayersUpdatedEvent(matchId));
        this.publishMatchUpdate(match);
    }

    private void roundEquals2 (List<Salmon> salmons, List<Player> players) {
        List<Salmon> salmonsInOcean = salmons.stream().filter(s -> s.getCoordinate()==null).toList();
        this.salmonService.deleteAllInBatch(salmonsInOcean);
        this.checkPlayersDeadOrFinished(players);
    }

    private void noMoreTilesToPlace (Integer round, List<Salmon> salmons, List<Player> players, List<Tile> tiles) {
        List<Salmon> salmonsOutOfPosition = salmons.stream().filter(s -> s.getCoordinate().y() == (round - 8)).toList();
        this.salmonService.deleteAllInBatch(salmonsOutOfPosition);
        List<Tile> tilesToDelete = tiles.stream().filter(t -> t.getCoordinate().y() == round - 8).toList();
        this.tileService.deleteAllInBatch(tilesToDelete);
        this.checkPlayersDeadOrFinished(players);
        this.eventPublisher.publishEvent(new TilesAndSalmonsUpdatedEvent(players.get(0).getMatch().getId()));
    }

    private void midGame (List<Salmon> salmons, List<Player> players, List<Tile> tiles) {
        List<Salmon> salmonsToDelete = new ArrayList<>();
        List<Tile> tilesToDelete = new ArrayList<>();
        for(Salmon s:salmons) {
            if (s.getCoordinate().y()==0) salmonsToDelete.add(s);
            else {
                s.setCoordinate(new Coordinate(s.getCoordinate().x(), s.getCoordinate().y()-1));
            }
        }
        this.salmonService.deleteAllInBatch(salmonsToDelete);
        for(Tile t:tiles) {
            if(t.getCoordinate() != null && t.getCoordinate().y()==0) tilesToDelete.add(t);
            else if (t.getCoordinate() != null) {
                t.setCoordinate(new Coordinate(t.getCoordinate().x(), t.getCoordinate().y()-1));
            }
        }
        this.tileService.deleteAllInBatch(tilesToDelete);
        this.checkPlayersDeadOrFinished(players);
        this.eventPublisher.publishEvent(new TilesAndSalmonsUpdatedEvent(players.get(0).getMatch().getId()));
    }

    private Triple endRound (Match match) throws ResourceNotFoundException {
        List<Tile> tiles = this.tileService.findByMatchId(match.getId());
        List<TileCoordinateDTO> tilesNoCoord = this.tileService.findByMatchIdNoCoordAsTileCoordinateDTO(match.getId());
        List<Salmon> salmons = this.salmonService.findAllFromMatch(match.getId());
        List<Player> players = this.playerService.findPlayersByMatch(match.getId());
        List<Integer> tilesPerRound = List.of(17, 14, 11, 8, 5, 2);
        Integer round = match.getRound();
        if (round == 2) {
            this.roundEquals2(salmons, players);
        }
        else if (round > 7 && tilesNoCoord.isEmpty()) {
            this.noMoreTilesToPlace(round, salmons, players, tiles);
        }
        else if (round >2 && tilesPerRound.contains(tilesNoCoord.size()) && match.getPhase() == Phase.TILES) {
            this.midGame(salmons, players, tiles);
        }
        this.matchService.save(match);
        return new Triple(tiles, salmons, players);
    }

    @Transactional
    public MatchDTO finalScore(Integer id) {
        Match match = this.matchService.findById(id);
        match.checkFinalScoreAlreadyCalculated();
        List<Player> players = this.playerService.findPlayersByMatch(id);
        List<Salmon> salmonsInSpawn = this.salmonService.findFromGameInSpawn(id);
         Map<Player, List<Salmon>> playerSalmonsInSpawn = salmonsInSpawn.stream()
        .collect(Collectors.groupingBy(s -> s.getPlayer()));
        // 1. Calculate game scores
        List<User> updatedUsers = this.calculateFinalScore(players, playerSalmonsInSpawn);
        // 2. Determine the winner
        this.matchService.findWinner(match, players, playerSalmonsInSpawn);
        // 3. Persist users and players
        this.playerService.saveAll(players);
        this.userService.saveAll(updatedUsers);
        // 4. Evaluate achievements
        this.userAchievementService.unlockAchievements(updatedUsers);
        match.setFinalScoreCalculated(true);
        return this.matchService.toDTO( this.matchService.save(match));
    }

    private List<User> calculateFinalScore (List<Player> players, Map<Player, List<Salmon>> playerSalmonsInSpawn) {
        List<User> updatedUsers = new ArrayList<>();
        for (Player p : players) {
            User u = p.getUserPlayer();
            List<Salmon> salmons = playerSalmonsInSpawn.getOrDefault(p, Collections.emptyList());
            if (u != null) u.incrementPlayedGames();
            if(!salmons.isEmpty()) {
                Integer salmonPoints = salmons.stream().mapToInt(s -> this.salmonService.findPointsFromAllSalmonInSpawn(s)).sum();
                Integer filePoints = salmons.stream().mapToInt(s -> s.getSalmonsNumber()).sum();
                Integer totalPoints = salmonPoints + filePoints;
                p.setPoints(totalPoints);
                if (u != null) u.addPoints(totalPoints);
            }
            updatedUsers.add(u);
        }
        return updatedUsers;
    }

    // PlayerService

    public Player findMyPlayer(Integer matchId) {
        // 1. Extract user from JWT token
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String currentUsername = authentication.getName();
        // 2. Search player
        User authenticatedUser = this.userService.findUserByName(currentUsername);
        return this.playerService.findPlayerByUserAndMatch(authenticatedUser.getId(), matchId);
    }

    @Transactional
    public LobbyPlayerDTO createPlayerInMatch(Integer matchId, CreatePlayerRequest request) {
        User user = this.userService.findById(request.user());
        Match match = this.matchService.findById(matchId);
        CreatePlayerTuple matchAndPlayer = this.playerService.createPlayerInMatch(match, user, request.color());
        this.matchService.save(match);
        this.playerService.save(matchAndPlayer.player());
        LobbyPlayerDTO result = this.playerService.toLobby(matchAndPlayer.player());
        this.publishMatchUpdate(match);
        this.publishMatchDashboardUpdated(match);
        this.eventPublisher.publishEvent(new PlayerUpdateEvent(result));
        return result;
    }

    @Transactional
    public void deleteById(Integer id) {
        Player player = this.playerService.findById(id);
        Match match = player.getMatch();
        match.setPlayersNumber(match.getPlayersNumber() - 1);
        this.matchService.save(match);
        this.playerService.deleteById(id);
        this.eventPublisher.publishEvent(new MatchUpdatedEvent(this.matchService.toDTO(match)));
    }

    public Boolean checkPlayerFinished(Integer playerId) {
        List<SalmonCoordinateDTO> salmons = this.salmonService.findByPlayerIdAsCoordinateDTO(playerId);
        return !salmons.isEmpty() && salmons.stream().allMatch(s -> s.getCoordinate() != null && s.isOnSpawn());
    }

    public Boolean checkPlayerIsDead(Integer playerId) {
        List<SalmonCoordinateDTO> salmons = this.salmonService.findByPlayerIdAsCoordinateDTO(playerId);
        return salmons.isEmpty();
    }

    public void checkPlayersDeadOrFinished (List<Player> players) {
        for (Player p : players) {
            List<SalmonCoordinateDTO> salmons = this.salmonService.findByPlayerIdAsCoordinateDTO(p.getId());
            Boolean dead = this.playerService.checkPlayerIsDead(salmons);
            Boolean finished = this.playerService.checkPlayerFinished(salmons);
            if (Boolean.TRUE.equals(dead)) this.playerService.setPlayerDead(p);
            if (Boolean.TRUE.equals(finished)) this.playerService.setPlayerNoEnergy(p);
        }
    }

    @Transactional()
    public List<Player> playersForChangePhase (Integer matchId) {
        return this.playerService.findAlivePlayersByMatch(matchId).stream().filter(
            p -> !this.salmonService.findByPlayerIdInRiverAsCoordinateDTO(p.getId()).isEmpty()
            || !this.salmonService.findByPlayerIdInSeaAsCoordinateDTO(p.getId()).isEmpty()).toList();
    }
    

    // TileService

    @Transactional
    public void placeTile(Integer id, PlaceTileRequest request) throws NotValidMoveException {
        Tile tile = this.tileService.findById(id);
        Match match = tile.getMatch();
        Player myPlayer = this.findMyPlayer(match.getId());
        match.isPlayerTurn(myPlayer);
        List<Tile> tiles = this.tileService.findByMatchIdWithCoordinate(match.getId());
        Tile result = this.tileService.placeTile(tiles, tile, match, myPlayer, request);
        this.tileService.save(result);
        TileDTO updatedTile = this.tileService.toDTO(result);
        this.eventPublisher.publishEvent(new TileUpdatedEvent(updatedTile));
        this.eventPublisher.publishEvent(new PlayersUpdatedEvent(updatedTile.getMatchId()));
        this.publishMatchUpdate(match);
    }

    @Transactional
    public void createMultipleTiles(Integer matchId) {
        Match match = this.matchService.findById(matchId);
        List<Tile> tiles = this.tileService.createMultipleTiles(match);
        Collections.shuffle(tiles);
        this.tileService.saveAll(tiles);
        this.eventPublisher.publishEvent(new MatchStartedEvent(matchId));
    }

    public void broadcastTileRotation(Integer id, Integer rotation) {
        Tile tile = this.tileService.findById(id);
        Match match = tile.getMatch();
        Player myPlayer = this.findMyPlayer(match.getId());
        match.isPlayerTurn(myPlayer);
        tile.setOrientation(rotation);
        TileDTO updatedTile = this.tileService.toDTO(tile);
        this.messagingTemplate.convertAndSend("/topic/tiles/rotation/" + updatedTile.getMatchId(), updatedTile);
    }

    // Salmon
    
    @Transactional
    public void createSalmonsForPlayer(Integer playerId) {
        Player player = this.playerService.findById(playerId);
        List<Salmon> salmons = this.salmonService.create(player);
        this.salmonService.saveAll(salmons);
    }

    public record MoveRequest(
        @NotNull(message = "Salmon ID is required")
        Integer salmonId,

        @NotNull(message = "Coordinate x is required")
        Integer x,

        @NotNull(message = "Coordinate y is required")
        Integer y,

        Boolean enterSpawn
    ) {}
    
    @Transactional
    public void updateCoordinateBatch(Integer matchId, List<MoveRequest> moves) throws NotValidMoveException, InsufficientEnergyException {
        if (moves == null || moves.isEmpty()) return;
        // 1. Initiate data
        Player player = this.findMyPlayer(matchId);
        Match match = player.getMatch();

        match.checkPhase(Phase.MOVING);
        match.isPlayerTurn(player);

        List<Tile> tiles = this.tileService.findByMatchId(match.getId());
        List<Salmon> mySalmons = this.salmonService.findAllFromPlayer(player.getId());

        // 2. Movement logic to each move in the batch (without saving to DB yet, just updating memory)
        for (MoveRequest move : moves) {
            Boolean enterSpawn = Boolean.TRUE.equals(move.enterSpawn);
            Salmon currentSalmon = this.salmonService.findMySalmon(mySalmons, move.salmonId);
            // If salmon died in a previous step of this same turn, we ignore the rest of its movements
            if (!currentSalmon.isAlive()) continue;
            Coordinate myCoordinate = currentSalmon.getCoordinate();
            Coordinate newCoordinate = new Coordinate(move.x, move.y);
            Boolean isAdjacent = newCoordinate.isAdjacent(myCoordinate);
            Tile myTile = this.tileService.findMyTile(tiles, myCoordinate);
            Tile toTravel = this.tileService.findMyTile(tiles, newCoordinate);
            Integer energyUsed = 1;
            Integer salmonLoss = 0;
            Coordinate newCoordinate2 = null;
            Tile toTravel2 = null;
            MoveContext data = new MoveContext(myTile, toTravel, myCoordinate, newCoordinate, currentSalmon);

            if (!enterSpawn) {
                CoordinateInteger movement = this.processNonSpawnMove(tiles, data, isAdjacent);
                newCoordinate2 = movement.coordinate();
                energyUsed = movement.energyUsed();
                salmonLoss = movement.salmonLoss();
                toTravel2 = movement.toTravel();
            }
            else {
                match.checkEnterSpawn();
                EnergyAndSalmonLoss loss = this.salmonService.enterSpawnMovement(data);
                energyUsed = loss.energyLoss();
                salmonLoss = loss.salmonLoss();
                newCoordinate2 = new Coordinate(1, 21);
            }
            this.playerService.throwExceptionNotEnoughEnergy(player, energyUsed);
            this.updateData(data, player, enterSpawn, energyUsed, salmonLoss, newCoordinate2, toTravel2);
        }
        // 3. Post movement actions (Herons)
        this.heronsWhenNoEnergy(player, tiles, mySalmons);
        // 4. Batch saving to DB and notifications
        this.batchSaveAndNotification(player, match, tiles, mySalmons);
    }

    private void updateData(MoveContext data, Player player, Boolean enterSpawn, Integer energyUsed, Integer salmonLoss,
            Coordinate newCoordinate2, Tile toTravel2) {
        // --- Apply results in memory (¡Without doing this.save() here!) ---
        data.salmon().loseSalmons(salmonLoss);
        data.salmon().setCoordinate(newCoordinate2 != null ? newCoordinate2 : data.newCoordinate());
        player.setEnergy(player.getEnergy() - energyUsed);
        // Sum and remove salmons from tiles so that the next step of the loop sees the updated board
        this.updateDestinationTile(enterSpawn, data.salmon(), data.toTravel(), toTravel2);
        data.myTile().removeSalmon();
    }

    private CoordinateInteger processNonSpawnMove (List<Tile> tiles, MoveContext data, Boolean isAdjacent) {
        this.salmonService.throwExceptionsInitial(data.myCoordinate(), data.newCoordinate());
        if (data.myCoordinate() == null) {
            return this.salmonService.fromSea(data.toTravel(), tiles, data.newCoordinate());
        }
        if (isAdjacent) {
            return this.salmonService.fromGrid(tiles, data);
        }
        throw new NotValidMoveException("You can only move from 1 to 1");
    }

    private void updateDestinationTile(Boolean enterSpawn, Salmon currentSalmon, Tile toTravel, Tile toTravel2) {
        if (currentSalmon.isAlive() && !enterSpawn) {
            Tile finalTile = toTravel2 != null ? toTravel2 : toTravel;
            finalTile.setSalmonsNumber(finalTile.getSalmonsNumber() + 1);
        }
    }

    private void heronsWhenNoEnergy(Player player, List<Tile> tiles, List<Salmon> mySalmons) {
        if (player.getEnergy() == 0) {
            List<Salmon> salmonsInRiver = mySalmons.stream().filter(s -> s.isOnRiver()).toList();
            this.salmonService.herons(salmonsInRiver, tiles);
        }
    }

    private void batchSaveAndNotification(Player player, Match match, List<Tile> tiles,
            List<Salmon> mySalmons) {
        // 4. Batch saving to DB
        this.playerService.save(player);
        List<Salmon> salmonsToDelete = mySalmons.stream().filter(s -> !s.isAlive()).toList();
        if (!salmonsToDelete.isEmpty()) this.salmonService.deleteAll(salmonsToDelete);
        List<Salmon> mySalmonsToSave = mySalmons.stream().filter(Salmon::isAlive).toList();
        if (!mySalmonsToSave.isEmpty()) this.salmonService.saveAll(mySalmonsToSave);
        this.tileService.saveAll(tiles);
        this.matchService.save(match);

        // 5. Global WebSocket notifications (sent AFTER_COMMIT)
        this.eventPublisher.publishEvent(new PlayersUpdatedEvent(match.getId()));
        this.publishMatchUpdate(match);
        this.eventPublisher.publishEvent(new TilesAndSalmonsDeltaEvent(
                match.getId(),
                this.tileService.toDTOList(tiles),
                this.salmonService.toDTOList(mySalmons)));
    }
}