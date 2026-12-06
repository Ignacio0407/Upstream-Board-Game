package upstream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;

import jakarta.validation.constraints.NotNull;
import upstream.coordinate.Coordinate;
import upstream.exceptions.ConflictException;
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
import upstream.matchtile.MatchTile;
import upstream.matchtile.MatchTileService;
import upstream.matchtile.MatchTileService.Tuple;
import upstream.matchtile.dto.MTCoordinateDTO;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.matchtile.dto.PlaceTileRequest;
import upstream.player.Player;
import upstream.player.PlayerService;
import upstream.player.PlayerService.CreatePlayerTuple;
import upstream.player.PlayerService.NextPlayerResult;
import upstream.player.playerdto.CreatePlayerRequest;
import upstream.player.playerdto.LobbyPlayerDTO;
import upstream.salmonmatch.SalmonMatch;
import upstream.salmonmatch.SalmonMatchService;
import upstream.salmonmatch.SalmonMatchService.CoordinateInteger;
import upstream.salmonmatch.dto.SMCoordinateDTO;
import upstream.salmonmatch.dto.SalmonMatchDTO;
import upstream.tile.Tile;
import upstream.tile.TileService;
import upstream.tile.TileType;
import upstream.user.User;
import upstream.user.UserService;
import upstream.userachievement.UserAchievementService;

@Service
public class GameService {
    
    private final MatchService matchService;
    private final PlayerService playerService;
    private final MatchTileService matchTileService;
    private final SalmonMatchService salmonMatchService;
    private final UserService userService;
    private final TileService tileService;
    private final UserAchievementService userAchievementService;
    private final SimpMessagingTemplate messagingTemplate;
    private final ApplicationEventPublisher eventPublisher;

    public GameService(MatchService matchService, PlayerService playerService, MatchTileService matchTileService, SalmonMatchService salmonMatchService, UserService userService, TileService tileService, UserAchievementService userAchievementService, SimpMessagingTemplate messagingTemplate, ApplicationEventPublisher eventPublisher) {
        this.matchService = matchService;
        this.playerService = playerService;
        this.matchTileService = matchTileService;
        this.salmonMatchService = salmonMatchService;
        this.userService = userService;
        this.tileService = tileService;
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
    public record TilesAndSalmonsDeltaEvent(Integer matchId, List<MatchTileDTO> matchTiles, List<SalmonMatchDTO> salmonMatches) {}
    public record SalmonMatchSpawnUpdateEvent(Integer matchId, List<SalmonMatchDTO> salmonMatches) {}
    public record MatchTileUpdatedEvent(MatchTileDTO matchTile) {}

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
                this.salmonMatchService.findByPlayerIdAsCoordinateDTO(currentPlayer.getId()).stream().allMatch(s -> s.getCoordinate().y() > 20) &&
                !match.getState().equals(State.FINALIZED)) {
                match.setState(State.FINALIZED);
                this.finalScore(match.getId());
                break;
            }
        }
        return nextPlayer;
    }

    private void handleEarlyPhase(Match match, Player player, List<Player> players, List<MTCoordinateDTO> tilesNoCoord) {
        if (players.stream().allMatch(p -> p.getEnergy() <= 0)) {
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
        List<MTCoordinateDTO> tilesNoCoord = new ArrayList<>();
        if (match.getRound() <= 6) tilesNoCoord = matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(match.getId());
        if (match.getRound() > 6) {
            List<Player> playersFinished = playerService.findAlivePlayersByMatch(match.getId()).stream().filter(
                p -> salmonMatchService.findByPlayerIdAsCoordinateDTO(p.getId()).stream().allMatch(s -> s.getCoordinate().y() > 20)).toList();
            NextPlayerResult nxt = playerService.findNextPlayer(player, players);
            Player nextPlayer = this.findNextEligiblePlayer(player, players, playersFinished, nxt.nextIndex(), match);
            match.setActualPlayer(nextPlayer);
        } else {
            this.handleEarlyPhase(match, player, players, tilesNoCoord);
        }
        this.matchService.save(match);
    }

    private record Triple (List<MatchTile> matchTiles, List<SalmonMatch> salmonMatches, List<Player> players) {};

    private void checkGameHasFinished (Match match, Triple data) {
        List<MatchTile> tiles = data.matchTiles;
        List<SalmonMatch> salmons = data.salmonMatches;
        List<Player> players = data.players;
        if (this.checkFinishCondition(tiles, salmons, players, match)) {
            match.setState(State.FINALIZED);
            this.matchService.save(match);
            this.finalScore(match.getId());
            //this.matchService.notifyMatchUpdate(match);
        }
    }

    private Boolean checkFinishCondition (List<MatchTile> tiles, List<SalmonMatch> salmons, List<Player> players, Match match) {
        return (tiles.isEmpty() || salmons.isEmpty() || players.stream().allMatch(p -> Boolean.FALSE.equals(p.getAlive()))
            || players.stream().allMatch(p -> this.checkPlayerFinished(p.getId())))
            && !match.getState().equals(State.FINALIZED);
    }

    private void noMoreTilesToPlaceRechargeEnergy (List<Player> players, Match match) {
        players.forEach(p -> p.setEnergy(5));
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
        if(players.stream().allMatch(p -> p.getEnergy() <= 0)) {
            List<SalmonMatch> salmonMatchesInSpawn = this.salmonMatchService.findFromGameInSpawn(match.getId());
            if (salmonMatchesInSpawn != null && !salmonMatchesInSpawn.isEmpty()) {
                List<SalmonMatch> salmonMatchesInSpawnExceptLast = salmonMatchesInSpawn.stream()
                        .filter(s -> s.getCoordinate().y() < 25)
                        .toList();
                if (!salmonMatchesInSpawnExceptLast.isEmpty()) {
                    salmonMatchesInSpawnExceptLast.forEach(s -> s.setCoordinate(new Coordinate(s.getCoordinate().x(), s.getCoordinate().y() + 1)));
                    this.salmonMatchService.saveAll(salmonMatchesInSpawnExceptLast);
                    this.eventPublisher.publishEvent(
                            new SalmonMatchSpawnUpdateEvent(match.getId(), this.salmonMatchService.toDTOList(salmonMatchesInSpawnExceptLast)));
                }
            }
            players.forEach(p -> p.setEnergy(5));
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
        List<MTCoordinateDTO> mtNoC = new ArrayList<>();
        if (match.getRound() <= 6) mtNoC = this.matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(matchId);
        List<Player> players = this.playersForChangePhase(matchId);
        if (mtNoC.isEmpty() && phase == Phase.TILES) {
            this.noMoreTilesToPlaceRechargeEnergy(players, match);
        }
        else if (mtNoC.isEmpty()) {
            this.noMoreTilesToPlacePlayers(match, player, players);
        }
        else if (phase.equals(Phase.TILES)) {
            List<Integer> coordinatesToPlaceEachRound = List.of(17, 14, 11, 8, 5, 2, 0);
            if (coordinatesToPlaceEachRound.contains(mtNoC.size()))
                this.noMoreTilesToPlaceRechargeEnergy(players, match);
            if (match.getRound() == 0 && mtNoC.size() != 17) this.changePlayerTurn(player);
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

    private void roundEquals2 (List<SalmonMatch> salmonMatches, List<Player> players) {
        List<SalmonMatch> salmonMatchesInOcean = salmonMatches.stream().filter(m -> m.getCoordinate()==null).toList();
        this.salmonMatchService.deleteAllInBatch(salmonMatchesInOcean);
        this.checkPlayersDeadOrFinished(players);
    }

    private void noMoreTilesToPlace (Integer round, List<SalmonMatch> salmonMatches, List<Player> players, List<MatchTile> mt) {
        List<SalmonMatch> salmonMatchesOutOfPosition = salmonMatches.stream().filter(m -> m.getCoordinate().y() == (round - 8)).toList();
        this.salmonMatchService.deleteAllInBatch(salmonMatchesOutOfPosition);
        List<MatchTile> matchTilesToDelete = mt.stream().filter(m -> m.getCoordinate().y() == round - 8).toList();
        this.matchTileService.deleteAllInBatch(matchTilesToDelete);
        this.checkPlayersDeadOrFinished(players);
        this.eventPublisher.publishEvent(new TilesAndSalmonsUpdatedEvent(players.get(0).getMatch().getId()));
    }

    private void midGame (List<SalmonMatch> salmonMatches, List<Player> players, List<MatchTile> mt) {
        List<SalmonMatch> salmonMatchesToDelete = new ArrayList<>();
        List<MatchTile> matchTilesToDelete = new ArrayList<>();
        for(SalmonMatch sm:salmonMatches) {
            if (sm.getCoordinate().y()==0) salmonMatchesToDelete.add(sm);
            else {
                sm.setCoordinate(new Coordinate(sm.getCoordinate().x(), sm.getCoordinate().y()-1));
            }
        }
        this.salmonMatchService.deleteAllInBatch(salmonMatchesToDelete);
        for(MatchTile m:mt) {
            if(m.getCoordinate() != null && m.getCoordinate().y()==0) matchTilesToDelete.add(m);
            else if (m.getCoordinate() != null) {
                m.setCoordinate(new Coordinate(m.getCoordinate().x(), m.getCoordinate().y()-1));
            }
        }
        this.matchTileService.deleteAllInBatch(matchTilesToDelete);
        this.checkPlayersDeadOrFinished(players);
        this.eventPublisher.publishEvent(new TilesAndSalmonsUpdatedEvent(players.get(0).getMatch().getId()));
    }

    private Triple endRound (Match match) throws ResourceNotFoundException {
        List<MatchTile> mt = this.matchTileService.findByMatchId(match.getId());
        List<MTCoordinateDTO> mtNoc = this.matchTileService.findByMatchIdNoCoordAsMTCoordinateDTO(match.getId());
        List<SalmonMatch> salmonMatches = this.salmonMatchService.findAllFromMatch(match.getId());
        List<Player> players = this.playerService.findPlayersByMatch(match.getId());
        List<Integer> tilesPerRound = List.of(17, 14, 11, 8, 5, 2);
        Integer round = match.getRound();
        if (round == 2) {
            this.roundEquals2(salmonMatches, players);
        }
        else if (round > 7 && mtNoc.isEmpty()) {
            this.noMoreTilesToPlace(round, salmonMatches, players, mt);
        }
        else if (round >2 && tilesPerRound.contains(mtNoc.size()) && match.getPhase() == Phase.TILES) {
            this.midGame(salmonMatches, players, mt);
        }
        this.matchService.save(match);
        return new Triple(mt, salmonMatches, players);
    }

    @Transactional
    public MatchDTO finalScore(Integer id) {
        List<Player> players = this.playerService.findPlayersByMatch(id);
        Match match = this.matchService.findById(id);
        if (Boolean.TRUE.equals(match.getFinalScoreCalculated())) {
            throw new ConflictException("Final score for this match has already been calculated");
        }

        // 1. Calculate game scores
        List<User> updatedUsers = this.calculateFinalScore(players);

        // 2. Determine the winner
        this.findWinner(players);

        // 3. Persist users and players
        this.playerService.saveAll(players);
        this.userService.saveAll(updatedUsers);

        // 4. Evaluate achievements
        for (Player p : players) {
            if (p.getUserPlayer() != null) {
                this.userAchievementService.checkAndUnlockAchievements(p.getUserPlayer().getId());
            }
        }

        match.setFinalScoreCalculated(true);
        return this.matchService.toDTO( this.matchService.save(match));
    }

    private void findWinner (List<Player> players) {
        if (players == null || players.isEmpty()) return;

        Match match = players.get(0).getMatch();
        Map<Integer, List<SalmonMatch>> playerSalmonsInSpawn = new HashMap<>();
        for (Player p : players) {
            playerSalmonsInSpawn.put(p.getId(), this.salmonMatchService.findSalmonsFromPlayerInSpawn(p.getId()));
        }

        Comparator<Player> winnerComparator = (p1, p2) -> {
            // 1. Highest total points
            int points1 = p1.getPoints() != null ? p1.getPoints() : 0;
            int points2 = p2.getPoints() != null ? p2.getPoints() : 0;
            if (points1 != points2) {
                return Integer.compare(points1, points2);
            }

            List<SalmonMatch> salmons1 = playerSalmonsInSpawn.getOrDefault(p1.getId(), Collections.emptyList());
            List<SalmonMatch> salmons2 = playerSalmonsInSpawn.getOrDefault(p2.getId(), Collections.emptyList());

            // 2. Tie-breaker 1: Highest number of surviving salmons in spawn
            int totalSalmons1 = salmons1.stream().mapToInt(s -> s.getSalmonsNumber() != null ? s.getSalmonsNumber() : 0).sum();
            int totalSalmons2 = salmons2.stream().mapToInt(s -> s.getSalmonsNumber() != null ? s.getSalmonsNumber() : 0).sum();
            if (totalSalmons1 != totalSalmons2) {
                return Integer.compare(totalSalmons1, totalSalmons2);
            }

            // 3. Tie-breaker 2: Highest number of salmon tokens in spawn
            int tokenCount1 = salmons1.size();
            int tokenCount2 = salmons2.size();
            if (tokenCount1 != tokenCount2) {
                return Integer.compare(tokenCount1, tokenCount2);
            }

            // 4. Tie-breaker 3: Highest advanced pieces (comparing Y coordinates ordered from highest to lowest)
            List<Integer> coords1 = salmons1.stream()
                .map(s -> (s.getCoordinate() != null && s.getCoordinate().y() != null) ? s.getCoordinate().y() : 0)
                .sorted(Comparator.reverseOrder())
                .toList();
            List<Integer> coords2 = salmons2.stream()
                .map(s -> (s.getCoordinate() != null && s.getCoordinate().y() != null) ? s.getCoordinate().y() : 0)
                .sorted(Comparator.reverseOrder())
                .toList();

            for (int i = 0; i < Math.min(coords1.size(), coords2.size()); i++) {
                int cmp = Integer.compare(coords1.get(i), coords2.get(i));
                if (cmp != 0) {
                    return cmp;
                }
            }

            // 5. Tie-breaker 4 (in 2-player games): The player without the initial player marker wins
            if (match != null && match.getPlayersNumber() != null && match.getPlayersNumber() == 2 && match.getInitialPlayer() != null) {
                boolean isInitial1 = p1.getId().equals(match.getInitialPlayer().getId());
                boolean isInitial2 = p2.getId().equals(match.getInitialPlayer().getId());
                if (isInitial1 != isInitial2) {
                    return Boolean.compare(!isInitial1, !isInitial2);
                }
            }

            return 0;
        };

        Optional<Player> winner = players.stream().max(winnerComparator);
        if(winner.isPresent()) {
            User winnerUser = winner.get().getUserPlayer();
            if (winnerUser != null) {
                winnerUser.setVictories((winnerUser.getVictories() != null ? winnerUser.getVictories() : 0) + 1);
            }
        }
    }
    private List<User> calculateFinalScore (List<Player> players) {
        List<User> updatedUsers = new ArrayList<>();
        for (Player p : players) {
            User u = p.getUserPlayer();
            List<SalmonMatch> salmons = this.salmonMatchService.findSalmonsFromPlayerInSpawn(p.getId());
            if (u != null) {
                u.setPlayedgames((u.getPlayedgames() != null ? u.getPlayedgames() : 0) + 1);
            }
            if(!salmons.isEmpty()) {
                Integer salmonPoints = salmons.stream().mapToInt(s -> this.salmonMatchService.findPointsFromAllSalmonInSpawn(s)).sum();
                Integer filePoints = salmons.stream().mapToInt(sM -> sM.getSalmonsNumber()).sum();
                Integer totalPoints = salmonPoints + filePoints;
                p.setPoints(totalPoints);
                if (u != null) {
                    u.setTotalpoints((u.getTotalpoints() != null ? u.getTotalpoints() : 0) + totalPoints);
                }
            }
            if (u != null && !updatedUsers.contains(u)) {
                updatedUsers.add(u);
            }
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
        List<SMCoordinateDTO> salmons = this.salmonMatchService.findByPlayerIdAsCoordinateDTO(playerId);
        return !salmons.isEmpty() && salmons.stream().allMatch(s -> s.getCoordinate() != null && s.getCoordinate().y() > 20);
    }

    public Boolean checkPlayerIsDead(Integer playerId) {
        List<SMCoordinateDTO> salmons = this.salmonMatchService.findByPlayerIdAsCoordinateDTO(playerId);
        return salmons.isEmpty();
    }

    public void checkPlayersDeadOrFinished (List<Player> players) {
        for (Player p : players) {
            List<SMCoordinateDTO> salmons = this.salmonMatchService.findByPlayerIdAsCoordinateDTO(p.getId());
            Boolean dead = this.playerService.checkPlayerIsDead(salmons);
            Boolean finished = this.playerService.checkPlayerFinished(salmons);
            if (Boolean.TRUE.equals(dead)) this.playerService.setPlayerDead(p);
            if (Boolean.TRUE.equals(finished)) this.playerService.setPlayerNoEnergy(p);
        }
    }

    @Transactional()
    public List<Player> playersForChangePhase (Integer matchId) {
        return this.playerService.findAlivePlayersByMatch(matchId).stream().filter(
            p -> !this.salmonMatchService.findByPlayerIdInRiverAsCoordinateDTO(p.getId()).isEmpty()
            || !this.salmonMatchService.findByPlayerIdInSeaAsCoordinateDTO(p.getId()).isEmpty()).toList();
    }
    

    // MatchTileService

    @Transactional
    public void updateCoordinate(Integer id, PlaceTileRequest request) throws NotValidMoveException {
        MatchTile matchTile = this.matchTileService.findById(id);
        Match match = matchTile.getMatch();
        Player myPlayer = this.findMyPlayer(match.getId());
        match.isPlayerTurn(myPlayer);
        List<MatchTile> matchTiles = this.matchTileService.findByMatchId(matchTile.getMatch().getId());
        Tuple result = this.matchTileService.updateCoordinate(matchTiles, matchTile, match, myPlayer, request);
        this.matchTileService.save(result.matchTile());
        MatchTileDTO updatedTile = this.matchTileService.toDTO(result.matchTile());
        this.eventPublisher.publishEvent(new MatchTileUpdatedEvent(updatedTile));
        this.eventPublisher.publishEvent(new PlayersUpdatedEvent(updatedTile.getMatchId()));
        this.publishMatchUpdate(match);
    }

    @Transactional
    public void createMultipleMatchTiles(Integer matchId) {
        Match match = this.matchService.findById(matchId);
        List<Tile> tiles = this.tileService.findAll();

        List<MatchTile> matchTiles = this.matchTileService.createMultipleMatchTiles(match, tiles);
        Collections.shuffle(matchTiles);
        this.matchTileService.saveAll(matchTiles);
        this.eventPublisher.publishEvent(new MatchStartedEvent(matchId));
    }

    public void broadcastMatchTileRotation(Integer id, Integer rotation) {
        MatchTile matchTile = this.matchTileService.findById(id);
        Match match = matchTile.getMatch();
        Player myPlayer = this.findMyPlayer(match.getId());
        match.isPlayerTurn(myPlayer);
        matchTile.setOrientation(rotation);
        MatchTileDTO updatedTile = this.matchTileService.toDTO(matchTile);
        this.messagingTemplate.convertAndSend("/topic/tiles/rotation/" + updatedTile.getMatchId(), updatedTile);
    }

    // SalmonMatch
    
    @Transactional
    public void createSalmonMachesForPlayer(Integer playerId) {
        Player player = this.playerService.findById(playerId);
        List<SalmonMatch> salmonMatches = this.salmonMatchService.create(player);
        this.salmonMatchService.saveAll(salmonMatches);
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

        if (match.getPhase() != Phase.MOVING) throw new NotValidMoveException("Now the tiles have to be placed!");
        match.isPlayerTurn(player);

        List<MatchTile> matchTiles = this.matchTileService.findByMatchId(match.getId());
        List<SalmonMatch> mySalmons = this.salmonMatchService.findAllFromPlayer(player.getId());

        // 2. Movement logic to each move in the batch (without saving to DB yet, just updating memory)
        for (MoveRequest move : moves) {
            Integer salmonId = move.salmonId;
            Integer targetX = move.x;
            Integer targetY = move.y;
            boolean enterSpawn = Boolean.TRUE.equals(move.enterSpawn);

            SalmonMatch currentSalmon = mySalmons.stream().filter(s -> s.getId().equals(salmonId)).findFirst()
                    .orElseThrow(() -> new NotValidMoveException("Salmon not found or not yours"));

            // If salmon died in a previous step of this same turn, we ignore the rest of its movements
            if (currentSalmon.getSalmonsNumber() <= 0) continue;

            Coordinate myCoordinate = currentSalmon.getCoordinate();
            Coordinate newCoordinate = new Coordinate(targetX, targetY);

            MatchTile myTile = this.matchTileService.findMyTile(matchTiles, myCoordinate);
            MatchTile toTravel = this.matchTileService.findMyTile(matchTiles, newCoordinate);

            Integer energyUsed = 1;
            Coordinate newCoordinate2 = null;
            MatchTile toTravel2 = null;

            if (!enterSpawn) {
                this.salmonMatchService.throwExceptionsInitial(myCoordinate, newCoordinate, player, toTravel);
                TileType toTravelType = toTravel.getTile().getType();
                // --- Movement logic equal to the one in updateCoordinate ---
                if (myCoordinate == null) {
                    CoordinateInteger aux = this.salmonMatchService.fromSea(toTravel, currentSalmon, matchTiles, newCoordinate, toTravelType, player);
                    newCoordinate2 = aux.coordinate();
                    energyUsed = aux.energyUsed();
                    toTravel2 = aux.toTravel();
                }
                else if (Math.abs(myCoordinate.x() - newCoordinate.x()) <= 1 && Math.abs(myCoordinate.y() - newCoordinate.y()) <= 1) {
                    TileType myTileType = myTile.getTile().getType();
                    if (toTravel.isFull()) {
                        CoordinateInteger aux = this.salmonMatchService.fromGridFull(matchTiles, myCoordinate, newCoordinate, toTravel, currentSalmon, player, myTile);
                        newCoordinate2 = aux.coordinate();
                        toTravel2 = aux.toTravel();
                        energyUsed = aux.energyUsed();
                    }
                    else
                        energyUsed = this.salmonMatchService.fromGrid(myCoordinate, myTile, myTileType, newCoordinate, toTravel, toTravelType, currentSalmon, energyUsed, player);
                }
                else
                    throw new NotValidMoveException("You can only move from 1 to 1");
            }
            else {
                if (match.getRound() < 6) throw new NotValidMoveException("You cannot enter spawn until round 6!");
                energyUsed = this.salmonMatchService.enterSpawnMovement(myCoordinate, newCoordinate, myTile, currentSalmon, energyUsed, player);
                newCoordinate2 = new Coordinate(1, 21);
            }
            // --- Apply results in memory (¡Without doing this.save() here!) ---
            this.salmonMatchService.setSalmonImage(currentSalmon);
            currentSalmon.setCoordinate(newCoordinate2 != null ? newCoordinate2 : newCoordinate);
            player.setEnergy(player.getEnergy() - energyUsed);
            // Sum and remove salmons from tiles so that the next step of the loop sees the updated board
            if (currentSalmon.getSalmonsNumber() > 0 && !enterSpawn) {
                MatchTile finalTile = toTravel2 != null ? toTravel2 : toTravel;
                finalTile.setSalmonsNumber(finalTile.getSalmonsNumber() + 1);
            }
        }

        // 3. Post movement actions (Herons)
        if (player.getEnergy() == 0) {
            List<SalmonMatch> salmonsInRiver = mySalmons.stream().filter(s -> s.getCoordinate() != null && s.getCoordinate().y() < 20).toList();
            this.salmonMatchService.herons(salmonsInRiver, matchTiles);
        }

        this.batchSaveAndNotification(player, match, matchTiles, mySalmons);
    }

    private void batchSaveAndNotification(Player player, Match match, List<MatchTile> matchTiles,
            List<SalmonMatch> mySalmons) {
        // 4. Batch saving to DB
        this.playerService.save(player);
        List<SalmonMatch> salmonsToDelete = mySalmons.stream().filter(s -> s.getSalmonsNumber() <= 0).toList();
        if (!salmonsToDelete.isEmpty()) this.salmonMatchService.deleteAll(salmonsToDelete);
        List<SalmonMatch> mySalmonsToSave = mySalmons.stream().filter(s -> s.getSalmonsNumber() > 0).toList();
        if (!mySalmonsToSave.isEmpty()) this.salmonMatchService.saveAll(mySalmonsToSave);
        this.matchTileService.saveAll(matchTiles);
        this.matchService.save(match);

        // 5. Global WebSocket notifications (sent AFTER_COMMIT)
        this.eventPublisher.publishEvent(new PlayersUpdatedEvent(match.getId()));
        this.publishMatchUpdate(match);
        this.eventPublisher.publishEvent(new TilesAndSalmonsDeltaEvent(
                match.getId(),
                this.matchTileService.toDTOList(matchTiles),
                this.salmonMatchService.toDTOList(mySalmons)));
    }
}