package upstream;

import java.util.List;
import java.util.Map;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import upstream.GameService.MatchDashboardUpdatedEvent;
import upstream.GameService.MatchStartedEvent;
import upstream.GameService.TileUpdatedEvent;
import upstream.GameService.MatchUpdatedEvent;
import upstream.GameService.PlayerUpdateEvent;
import upstream.GameService.PlayersUpdatedEvent;
import upstream.GameService.SalmonSpawnUpdateEvent;
import upstream.GameService.TilesAndSalmonsDeltaEvent;
import upstream.GameService.TilesAndSalmonsUpdatedEvent;
import upstream.chat.MessageDTO;
import upstream.chat.MessageService.MessageSentEvent;
import upstream.tile.TileService;
import upstream.tile.dto.TileDTO;
import upstream.player.PlayerService;
import upstream.player.playerdto.PlayerDTO;
import upstream.salmon.SalmonService;
import upstream.salmon.dto.SalmonDTO;

@Component
public class GameNotificationListener {

    private final SimpMessagingTemplate messagingTemplate;
    private final SalmonService salmonService;
    private final TileService tileService;
    private final PlayerService playerService;

    private static final String SALMONS = "salmons";
    private static final String TILES = "tiles";

    public GameNotificationListener(SimpMessagingTemplate messagingTemplate, SalmonService salmonService, TileService tileService, PlayerService playerService) {
        this.messagingTemplate = messagingTemplate;
        this.salmonService = salmonService;
        this.tileService = tileService;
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
    public void handleTileUpdated(TileUpdatedEvent event) {
        this.messagingTemplate.convertAndSend("/topic/tiles/place/" + event.tile().getMatchId(), event.tile());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleSalmonSpawnUpdate(SalmonSpawnUpdateEvent event) {
        this.messagingTemplate.convertAndSend("/topic/salmons/spawn/" + event.matchId(), event.salmons());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleTilesAndSalmonsDelta(TilesAndSalmonsDeltaEvent event) {
        this.messagingTemplate.convertAndSend(
                "/topic/tilesAndSalmons/" + event.matchId(),
                Map.of(TILES, event.tiles(), SALMONS, event.salmons()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleTilesAndSalmonsUpdated(TilesAndSalmonsUpdatedEvent event) {
        List<SalmonDTO> salmons = this.salmonService.findAllFromMatchDTO(event.matchId());
        List<TileDTO> tiles = this.tileService.findByMatchIdAsDTO(event.matchId());
        this.messagingTemplate.convertAndSend("/topic/tilesAndSalmonsByMatchId/" + event.matchId(), Map.of(TILES, tiles, SALMONS, salmons));
    }
    
}