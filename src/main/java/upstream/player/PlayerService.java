package upstream.player;

import java.util.List;
import java.util.Map;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import upstream.exceptions.InsufficientEnergyException;
import upstream.match.Match;
import upstream.model.BaseServiceWithDTO;
import upstream.player.playerdto.PlayerDTO;
import upstream.player.playerdto.LobbyPlayerDTO;
import upstream.salmon.dto.SalmonCoordinateDTO;
import upstream.user.User;

@Service
public class PlayerService extends BaseServiceWithDTO<Player, PlayerDTO, Integer>{

    PlayerRepository playerRepository;
    PlayerMapper playerMapper;
    SimpMessagingTemplate messagingTemplate;

    public PlayerService(PlayerRepository playerRepository, PlayerMapper playerMapper, SimpMessagingTemplate messagingTemplate) {
        super(playerRepository, playerMapper);
        this.playerRepository = playerRepository;
        this.playerMapper = playerMapper;
        this.messagingTemplate = messagingTemplate;
    }

    public List<Player> findPlayersByMatch(Integer id) {
        return this.playerRepository.findByMatchId(id);
    }

    public Player findPlayerByUserAndMatch(Integer userId, Integer matchId) {
        return this.playerRepository.findByUserPlayer_IdAndMatch_Id(userId, matchId);
    }

    public List<PlayerDTO> findPlayersByMatchAsDTO(Integer id) {
        return this.playerRepository.findPlayersByMatchAsDTO(id);
    }

    public List<PlayerDTO> findPlayersByMatchSortedPlayerOrderAsDTO(Integer id) {
        return this.playerRepository.findByMatchIdOrderByPlayerOrderAscAsDTO(id);
    }

    public List<Player> findAlivePlayersByMatch(Integer id) {
        return this.playerRepository.findByMatchIdAndAliveTrue(id);
    }

    public List<Player> findAlivePlayersByMatchSortedPlayerOrder(Integer id) {
        return this.playerRepository.findByMatchIdAndAliveTrueOrderByPlayerOrderAsc(id);
    }

    public List<Player> findAlivePlayersWithSalmonsInRiverOrSea(List<Player> players,
            Map<Integer, List<SalmonCoordinateDTO>> salmonsByPlayerId) {
        return players.stream()
                .filter(player -> Boolean.TRUE.equals(player.getAlive()))
                .filter(player -> salmonsByPlayerId.get(player.getId()).stream()
                        .anyMatch(salmon -> salmon.getCoordinate() == null
                                || (salmon.getCoordinate().y() != null && salmon.getCoordinate().y() < 20)))
                .toList();
    }

    public void checkPlayersDeadOrFinished(List<Player> players,
            Map<Integer, List<SalmonCoordinateDTO>> salmonsByPlayerId) {
        for (Player player : players) {
            List<SalmonCoordinateDTO> salmons = salmonsByPlayerId.get(player.getId());
            if (Boolean.TRUE.equals(this.checkPlayerIsDead(salmons))) this.markPlayerDead(player);
            if (Boolean.TRUE.equals(this.checkPlayerFinished(salmons))) this.markPlayerNoEnergy(player);
        }
    }

    @Override
    @Transactional
    protected Player updateEntityFields (Player playerToUpdate, Player newPlayer) {
        playerToUpdate.setName(newPlayer.getName());
        playerToUpdate.setColor(newPlayer.getColor());
        playerToUpdate.setAlive(newPlayer.getAlive());
        playerToUpdate.setEnergy(newPlayer.getEnergy());
        playerToUpdate.setPoints(newPlayer.getPoints());
        playerToUpdate.setPlayerOrder(newPlayer.getPlayerOrder());
        return playerToUpdate;
    }

    @Transactional(readOnly = true)
    public Boolean isUserInMatch(String username, Integer matchId) {
        return this.playerRepository.existsByUsernameAndMatchId(username, matchId);
    }

    public void notifyNewPlayer (LobbyPlayerDTO lobbyPlayer) {
        this.messagingTemplate.convertAndSend("/topic/match/newPlayer/" + lobbyPlayer.getMatchId(), lobbyPlayer);
    }

    public void notifyPlayersUpdate(Integer matchId) {
        List<PlayerDTO> playersDTO = this.findPlayersByMatchSortedPlayerOrderAsDTO(matchId);
        this.messagingTemplate.convertAndSend("/topic/players/" + matchId, playersDTO);
    }

    public void throwExceptionNotEnoughEnergy(Player player, Integer energyUsed) {
        if (player.getEnergy() - energyUsed < 0) {
            throw new InsufficientEnergyException(String.format("Insufficient energy for that move. Actual: %d, Tried using: %d",
                player.getEnergy(), energyUsed));
        }
    }

    public LobbyPlayerDTO toLobby(Player p) {
        return this.playerMapper.toLobby(p);
    }

    public PlayerDTO toDTO (Player p) {
        return this.playerMapper.toDTO(p);
    }

    public record CreatePlayerTuple (Match match, Player player) {}

    public CreatePlayerTuple createPlayerInMatch(Match match, User user, Color color) {
        Player p = new Player();
        p.setName(user.getName());
        p.setColor(color);
        p.setAlive(true);
        p.rechargeEnergy();
        p.setUserPlayer(user);
        p.setMatch(match);
        p.setPoints(0);
        p.setPlayerOrder(match.getPlayersNumber());
        match.setPlayersNumber(match.getPlayersNumber() + 1);
        return new CreatePlayerTuple(match, p);
    }

    @Transactional
    public void setEnergyToZero(Integer id) {
        Player player = this.findById(id);
        Match match = player.getMatch();
        match.isPlayerTurn(player);
        player.setEnergy(0);
        this.save(player);
    }

    @Transactional
    public PlayerDTO regenerateEnergy(Integer id) {
        Player player = this.findById(id);
        player.rechargeEnergy();
        this.save(player);
        return this.toDTO(player);
    }

    @Transactional
    public void setPlayerDead(Player player) {
        this.markPlayerDead(player);
        this.save(player);
    }

    public void markPlayerDead(Player player) {
        player.setAlive(false);
        player.setEnergy(0);
        player.setPlayerOrder(10);
    }

    @Transactional
    public void setPlayerNoEnergy(Player player) {
        this.markPlayerNoEnergy(player);
        this.save(player);
    }

    public void markPlayerNoEnergy(Player player) {
        player.setEnergy(0);
    }

    @Transactional
    public Boolean checkPlayerFinished(List<SalmonCoordinateDTO> salmons) {
        return !salmons.isEmpty() && salmons.stream().allMatch(s -> s.isOnSpawn());
    }

    @Transactional
    public Boolean checkPlayerIsDead(List<SalmonCoordinateDTO> salmons) {
        return salmons.isEmpty();
    }

    @Transactional
    public Boolean checkPlayerNoEnergy(Player player) {
        return player.getEnergy() == 0;
    }

    public record NextPlayerResult(Player player, int nextIndex) {}

    public NextPlayerResult findNextPlayer (Player player, List<Player> players) {
        Integer myOrder = player.getPlayerOrder();
        Integer nPlayers = players.size();
        Integer currentIndex = players.indexOf(players.stream().filter(p -> p.getPlayerOrder().equals(myOrder)).findFirst().orElse(null));
        Integer nextIndex = (currentIndex + 1) % nPlayers;
        Player nextPlayer = players.get(nextIndex);
        return new NextPlayerResult(nextPlayer, nextIndex);
    }

}
