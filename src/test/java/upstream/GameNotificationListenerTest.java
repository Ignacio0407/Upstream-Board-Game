package upstream;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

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
import upstream.match.State;
import upstream.match.dto.DashboardMatchDTO;
import upstream.match.dto.MatchDTO;
import upstream.matchtile.MatchTileService;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.player.PlayerService;
import upstream.player.playerdto.LobbyPlayerDTO;
import upstream.player.playerdto.PlayerDTO;
import upstream.salmonmatch.SalmonMatchService;
import upstream.salmonmatch.dto.SalmonMatchDTO;

@ExtendWith(MockitoExtension.class)
@DisplayName("Game Notification Listener Tests")
class GameNotificationListenerTest {

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @Mock
    private SalmonMatchService salmonMatchService;

    @Mock
    private MatchTileService matchTileService;

    @Mock
    private PlayerService playerService;

    @InjectMocks
    private GameNotificationListener listener;

    @Test
    @DisplayName("Should broadcast chat message to match chat topic")
    void shouldHandleMessageSent() {
        MessageDTO messageDto = new MessageDTO();
        messageDto.setMatchId(42);
        messageDto.setContent("Hola");

        listener.handleMessageSent(new MessageSentEvent(messageDto));

        verify(messagingTemplate).convertAndSend("/topic/chat/42", messageDto);
    }

    @Test
    @DisplayName("Should broadcast match update to match update topic")
    void shouldHandleMatchUpdated() {
        MatchDTO matchDto = new MatchDTO();
        matchDto.setId(7);

        listener.handleMatchUpdated(new MatchUpdatedEvent(matchDto));

        verify(messagingTemplate).convertAndSend("/topic/match/update/7", matchDto);
    }

    @Test
    @DisplayName("Should load sorted players and broadcast to players topic")
    void shouldHandlePlayersUpdated() {
        List<PlayerDTO> players = List.of(new PlayerDTO());
        when(playerService.findPlayersByMatchSortedPlayerOrderAsDTO(5)).thenReturn(players);

        listener.handlePlayersUpdated(new PlayersUpdatedEvent(5));

        verify(messagingTemplate).convertAndSend("/topic/players/5", players);
    }

    @Test
    @DisplayName("Should broadcast new player to lobby topic")
    void shouldHandlePlayerUpdate() {
        LobbyPlayerDTO playerDto = new LobbyPlayerDTO();
        playerDto.setMatchId(3);

        listener.handlePlayerUpdate(new PlayerUpdateEvent(playerDto));

        verify(messagingTemplate).convertAndSend("/topic/match/newPlayer/3", playerDto);
    }

    @Test
    @DisplayName("Should broadcast match start navigation message")
    void shouldHandleMatchStarted() {
        listener.handleMatchStarted(new MatchStartedEvent(9));

        verify(messagingTemplate).convertAndSend("/topic/match/start/9", "Navigate to game screen");
    }

    @Test
    @DisplayName("Should broadcast match dashboard update")
    void shouldHandleMatchDashboardUpdated() {
        DashboardMatchDTO dashboardDto = new DashboardMatchDTO(1, "Test", null, State.WAITING, 1);

        listener.handleMatchDashboardUpdated(new MatchDashboardUpdatedEvent(dashboardDto));

        verify(messagingTemplate).convertAndSend("/topic/matches/dashboard", dashboardDto);
    }

    @Test
    @DisplayName("Should broadcast placed tile to tile placement topic")
    void shouldHandleMatchTileUpdated() {
        MatchTileDTO tileDto = new MatchTileDTO();
        tileDto.setMatchId(11);

        listener.handleMatchTileUpdated(new MatchTileUpdatedEvent(tileDto));

        verify(messagingTemplate).convertAndSend("/topic/tiles/place/11", tileDto);
    }

    @Test
    @DisplayName("Should broadcast salmon spawn update")
    void shouldHandleSalmonMatchSpawnUpdate() {
        List<SalmonMatchDTO> spawns = List.of(new SalmonMatchDTO());

        listener.handleSalmonMatchSpawnUpdate(new SalmonMatchSpawnUpdateEvent(4, spawns));

        verify(messagingTemplate).convertAndSend("/topic/salmons/spawn/4", spawns);
    }

    @Test
    @DisplayName("Should broadcast tiles and salmons delta map")
    void shouldHandleTilesAndSalmonsDelta() {
        List<MatchTileDTO> tiles = List.of(new MatchTileDTO());
        List<SalmonMatchDTO> salmons = List.of(new SalmonMatchDTO());

        listener.handleTilesAndSalmonsDelta(new TilesAndSalmonsDeltaEvent(1, tiles, salmons));

        verify(messagingTemplate).convertAndSend(
                "/topic/tilesAndSalmons/1",
                Map.of("matchTiles", tiles, "salmonMatches", salmons));
    }

    @Test
    @DisplayName("Should fetch full board state and broadcast tiles and salmons update")
    void shouldHandleTilesAndSalmonsUpdated() {
        List<SalmonMatchDTO> salmons = List.of(new SalmonMatchDTO());
        List<MatchTileDTO> tiles = List.of(new MatchTileDTO());
        when(salmonMatchService.findAllFromMatchDTO(1)).thenReturn(salmons);
        when(matchTileService.findByMatchIdAsDTO(1)).thenReturn(tiles);

        listener.handleTilesAndSalmonsUpdated(new TilesAndSalmonsUpdatedEvent(1));

        verify(messagingTemplate).convertAndSend(
                "/topic/tilesAndSalmonsByMatchId/1",
                Map.of("matchTiles", tiles, "salmonMatches", salmons));
    }
}
