package upstream.tile;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

import upstream.GameService;
import upstream.configuration.SecurityConfiguration;
import upstream.exceptions.ConflictException;
import upstream.exceptions.ResourceNotFoundException;
import upstream.tile.dto.TileDTO;
import upstream.tile.dto.PlaceTileRequest;

@WebMvcTest(controllers = TileController.class,
    excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = SecurityConfiguration.class))
@AutoConfigureMockMvc(addFilters = false)
class TileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private TileService tileService;

    @MockBean
    private GameService gameService;

    // ── GET /match/{id} ───────────────────────────────────────────────────────

    @Test
    @DisplayName("GET /match/{id} - Happy Path")
    void shouldGetTilesByMatchId() throws Exception {
        TileDTO dto = new TileDTO();
        dto.setId(1);
        when(tileService.findByMatchIdAsDTO(1)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/tiles/match/{id}", 1))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$[0].id").value(1));

        verify(tileService).findByMatchIdAsDTO(1);
    }

    @Test
    @DisplayName("GET /match/{id} - Negative Path (Match Not Found -> 404)")
    void shouldReturnNotFoundWhenMatchDoesNotExist() throws Exception {
        when(tileService.findByMatchIdAsDTO(99))
            .thenThrow(new ResourceNotFoundException("Match not found"));

        mockMvc.perform(get("/api/v1/tiles/match/{id}", 99))
               .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /match/{id} - Edge Case (Type Mismatch -> 400)")
    void shouldReturnBadRequestOnMatchIdTypeMismatch() throws Exception {
        mockMvc.perform(get("/api/v1/tiles/match/invalidId"))
               .andExpect(status().isBadRequest());

        verify(tileService, never()).findByMatchIdAsDTO(any());
    }

    // ── PATCH /{id} ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("PATCH /{id} - Happy Path (Update coordinates)")
    void shouldUpdateTileSuccessfully() throws Exception {
        Map<String, Integer> updates = Map.of("x", 0, "y", 0, "orientation", 0);

        doNothing().when(gameService).placeTile(eq(1), any(PlaceTileRequest.class));

        mockMvc.perform(patch("/api/v1/tiles/{id}", 1)
               .contentType(MediaType.APPLICATION_JSON)
               .content(objectMapper.writeValueAsString(updates)))
               .andExpect(status().isOk());

        verify(gameService).placeTile(eq(1), any(PlaceTileRequest.class));
    }

    @Test
    @DisplayName("PATCH /{id} - Negative Path (Position Occupied -> 409)")
    void shouldFailUpdateWhenPositionOccupied() throws Exception {
        Map<String, Integer> updates = Map.of("x", 0, "y", 0, "orientation", 0);

        doThrow(new ConflictException("Position occupied"))
            .when(gameService).placeTile(eq(1), any(PlaceTileRequest.class));

        mockMvc.perform(patch("/api/v1/tiles/{id}", 1)
               .contentType(MediaType.APPLICATION_JSON)
               .content(objectMapper.writeValueAsString(updates)))
               .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("PATCH /{id} - Negative Path (Tile Not Found -> 404)")
    void shouldFailUpdateWhenTileNotFound() throws Exception {
        Map<String, Integer> updates = Map.of("x", 1, "y", 1, "orientation", 0);

        doThrow(new ResourceNotFoundException("Tile not found"))
            .when(gameService).placeTile(eq(1), any(PlaceTileRequest.class));

        mockMvc.perform(patch("/api/v1/tiles/{id}", 1)
               .contentType(MediaType.APPLICATION_JSON)
               .content(objectMapper.writeValueAsString(updates)))
               .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PATCH /{id} - Edge Case (Malformed JSON -> 400)")
    void shouldFailUpdateOnMalformedJson() throws Exception {
        mockMvc.perform(patch("/api/v1/tiles/{id}", 1)
               .contentType(MediaType.APPLICATION_JSON)
               .content("{ \"x\": 1, \"y\": }"))
               .andExpect(status().isBadRequest());

        verify(gameService, never()).placeTile(any(), any(PlaceTileRequest.class));
    }

    // ── PATCH /{id}/rotate ────────────────────────────────────────────────────

    @Test
    @DisplayName("PATCH /{id}/rotate - Happy Path")
    void shouldBroadcastTileRotation() throws Exception {
        doNothing().when(gameService).broadcastTileRotation(1, 90);

        mockMvc.perform(patch("/api/v1/tiles/{id}/rotate", 1)
               .contentType(MediaType.APPLICATION_JSON)
               .content("{\"rotation\": 90}"))
               .andExpect(status().isOk());

        verify(gameService).broadcastTileRotation(1, 90);
    }

    // ── POST /createTiles/{matchId} ──────────────────────────────────────

    @Test
    @DisplayName("POST /createTiles/{matchId} - Happy Path")
    void shouldCreateMultipleTiles() throws Exception {
        doNothing().when(gameService).createMultipleTiles(1);

        mockMvc.perform(post("/api/v1/tiles/createTiles/{matchId}", 1))
               .andExpect(status().isCreated());

        verify(gameService).createMultipleTiles(1);
    }

    @Test
    @DisplayName("POST /createTiles/{matchId} - Negative Path (Match Not Found -> 404)")
    void shouldFailCreateMultipleWhenMatchNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Match not found"))
            .when(gameService).createMultipleTiles(99);

        mockMvc.perform(post("/api/v1/tiles/createTiles/{matchId}", 99))
               .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /createTiles/{matchId} - Edge Case (Type Mismatch -> 400)")
    void shouldFailCreateMultipleOnTypeMismatch() throws Exception {
        mockMvc.perform(post("/api/v1/tiles/createTiles/notAnInteger"))
               .andExpect(status().isBadRequest());

        verify(gameService, never()).createMultipleTiles(any());
    }
}
