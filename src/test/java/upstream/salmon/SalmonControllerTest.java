package upstream.salmon;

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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.WebSecurityConfigurer;
import org.springframework.test.web.servlet.MockMvc;

import upstream.GameService;
import upstream.exceptions.InsufficientEnergyException;
import upstream.exceptions.ResourceNotFoundException;
import upstream.salmon.dto.SalmonDTO;

@WebMvcTest(controllers = SalmonController.class,
    excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = WebSecurityConfigurer.class))
@AutoConfigureMockMvc(addFilters = false)
class SalmonControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SalmonService salmonService;

    @MockBean
    private GameService gameService;

    // ── GET /match/{matchId} ──────────────────────────────────────────────────

    @Test
    @DisplayName("GET /match/{matchId} - Happy Path")
    void shouldFindAllFromMatch() throws Exception {
        SalmonDTO dto = new SalmonDTO();
        dto.setId(1);
        when(salmonService.findAllFromMatchDTO(1)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/salmons/match/1"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$[0].id").value(1));

        verify(salmonService).findAllFromMatchDTO(1);
    }

    @Test
    @DisplayName("GET /match/{matchId} - Edge Case (Type Mismatch -> 400)")
    void shouldFailFindAllFromMatchOnTypeMismatch() throws Exception {
        mockMvc.perform(get("/api/v1/salmons/match/abc"))
               .andExpect(status().isBadRequest());

        verify(salmonService, never()).findAllFromMatchDTO(any());
    }

    // ── PATCH /move-batch/{id} ────────────────────────────────────────────────

    @Test
    @DisplayName("PATCH /move-batch/{id} - Happy Path")
    void shouldUpdateCoordinateBatch() throws Exception {
        String payload = "[{\"salmonId\": 1, \"x\": 1, \"y\": 2, \"enterSpawn\": false}]";
        doNothing().when(gameService).updateCoordinateBatch(eq(1), any());

        mockMvc.perform(patch("/api/v1/salmons/move-batch/1")
               .contentType(MediaType.APPLICATION_JSON)
               .content(payload))
               .andExpect(status().isOk());

        verify(gameService).updateCoordinateBatch(eq(1), any());
    }

    @Test
    @DisplayName("PATCH /move-batch/{id} - Negative Path (Insufficient Energy -> 400)")
    void shouldFailUpdateCoordinateBatchNoEnergy() throws Exception {
        String payload = "[{\"salmonId\": 1, \"x\": 1, \"y\": 2, \"enterSpawn\": false}]";
        doThrow(new InsufficientEnergyException("No energy"))
            .when(gameService).updateCoordinateBatch(eq(1), any());

        mockMvc.perform(patch("/api/v1/salmons/move-batch/1")
               .contentType(MediaType.APPLICATION_JSON)
               .content(payload))
               .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PATCH /move-batch/{id} - Edge Case (Malformed JSON -> 400)")
    void shouldFailUpdateCoordinateBatchOnMalformedJson() throws Exception {
        mockMvc.perform(patch("/api/v1/salmons/move-batch/1")
               .contentType(MediaType.APPLICATION_JSON)
               .content("[{ \"salmonId\": 1, \"x\" }]"))
               .andExpect(status().isBadRequest());

        verify(gameService, never()).updateCoordinateBatch(any(), any());
    }

    // ── POST /player/{playerId} ───────────────────────────────────────────────

    @Test
    @DisplayName("POST /player/{playerId} - Happy Path")
    void shouldCreateSalmonesForPlayer() throws Exception {
        doNothing().when(gameService).createSalmonsForPlayer(1);

        mockMvc.perform(post("/api/v1/salmons/player/1"))
            .andExpect(status().isOk());

        verify(gameService).createSalmonsForPlayer(1);
    }

    @Test
    @DisplayName("POST /player/{playerId} - Negative Path (Player Not Found -> 404)")
    void shouldFailCreateSalmonesWhenPlayerNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Player not found"))
            .when(gameService).createSalmonsForPlayer(99);

        mockMvc.perform(post("/api/v1/salmons/player/99"))
            .andExpect(status().isNotFound());
    }
}
