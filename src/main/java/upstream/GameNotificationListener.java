package upstream;

import java.util.List;
import java.util.Map;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import upstream.GameService.MatchDashboardUpdatedEvent;
import upstream.GameService.MatchStartedEvent;
import upstream.GameService.MatchTileUpdatedEvent;
import upstream.GameService.MatchUpdatedEvent;
import upstream.GameService.PlayerUpdateEvent;
import upstream.GameService.PlayersUpdatedEvent;
import upstream.GameService.SalmonMatchSpawnUpdateEvent;
import upstream.GameService.TilesAndSalmonsDeltaEvent;
import upstream.GameService.TilesAndSalmonsUpdatedEvent;
import upstream.chat.MessageDTO;
import upstream.chat.MessageService.MessageSentEvent;
import upstream.matchtile.MatchTileService;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.player.PlayerService;
import upstream.player.playerdto.PlayerDTO;
import upstream.salmonmatch.SalmonMatchService;
import upstream.salmonmatch.dto.SalmonMatchDTO;

@Component
public class GameNotificationListener {

    private final SimpMessagingTemplate messagingTemplate;
    private final SalmonMatchService salmonMatchService;
    private final MatchTileService matchTileService;
    private final PlayerService playerService;

    private static final String SALMON_MATCHES = "salmonMatches";
    private static final String MATCH_TILES = "matchTiles";

    public GameNotificationListener(SimpMessagingTemplate messagingTemplate, SalmonMatchService salmonMatchService, MatchTileService matchTileService, PlayerService playerService) {
        this.messagingTemplate = messagingTemplate;
        this.salmonMatchService = salmonMatchService;
        this.matchTileService = matchTileService;
        this.playerService = playerService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleMessageSent(MessageSentEvent event) {
        MessageDTO messageDTO = event.messageDTO();
        this.messagingTemplate.convertAndSend("/topic/chat/" + messageDTO.getMatchId(), messageDTO);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleMatchUpdated(MatchUpdatedEvent event) {
        this.messagingTemplate.convertAndSend("/topic/match/update/" + event.matchDto().getId(), event.matchDto());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handlePlayersUpdated(PlayersUpdatedEvent event) {
        List<PlayerDTO> playersDto = this.playerService.findPlayersByMatchSortedPlayerOrderAsDTO(event.matchId());
        this.messagingTemplate.convertAndSend("/topic/players/" + event.matchId(), playersDto);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handlePlayerUpdate(PlayerUpdateEvent event) {
        this.messagingTemplate.convertAndSend("/topic/match/newPlayer/" + event.player().getMatchId(), event.player());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleMatchStarted(MatchStartedEvent event) {
        this.messagingTemplate.convertAndSend("/topic/match/start/" + event.matchId(), "Navigate to game screen");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleMatchDashboardUpdated(MatchDashboardUpdatedEvent event) {
        this.messagingTemplate.convertAndSend("/topic/matches/dashboard", event.matchDto());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleMatchTileUpdated(MatchTileUpdatedEvent event) {
        this.messagingTemplate.convertAndSend("/topic/tiles/place/" + event.matchTile().getMatchId(), event.matchTile());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleSalmonMatchSpawnUpdate(SalmonMatchSpawnUpdateEvent event) {
        this.messagingTemplate.convertAndSend("/topic/salmons/spawn/" + event.matchId(), event.salmonMatches());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleTilesAndSalmonsDelta(TilesAndSalmonsDeltaEvent event) {
        this.messagingTemplate.convertAndSend(
                "/topic/tilesAndSalmons/" + event.matchId(),
                Map.of(MATCH_TILES, event.matchTiles(), SALMON_MATCHES, event.salmonMatches()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleTilesAndSalmonsUpdated(TilesAndSalmonsUpdatedEvent event) {
        List<SalmonMatchDTO> salmonMatches = this.salmonMatchService.findAllFromMatchDTO(event.matchId());
        List<MatchTileDTO> matchTiles = this.matchTileService.findByMatchIdAsDTO(event.matchId());
        this.messagingTemplate.convertAndSend("/topic/tilesAndSalmonsByMatchId/" + event.matchId(), Map.of(MATCH_TILES, matchTiles, SALMON_MATCHES, salmonMatches));
    }
    
}