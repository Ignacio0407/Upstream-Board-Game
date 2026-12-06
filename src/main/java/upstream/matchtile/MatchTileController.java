package upstream.matchtile;

import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import upstream.GameService;
import upstream.matchtile.dto.MatchTileDTO;
import upstream.matchtile.dto.PlaceTileRequest;
import upstream.matchtile.dto.RotateMatchTileRequest;
import upstream.model.BaseRestControllerWithDTO;

@RestController
@RequestMapping("/api/v1/matchTiles")
public class MatchTileController extends BaseRestControllerWithDTO<MatchTile, MatchTileDTO, Integer>{

    MatchTileService matchTileService;
    GameService gameService;

    public MatchTileController(MatchTileService matchTileService, GameService gameService) {
        super(matchTileService);
        this.matchTileService = matchTileService;
        this.gameService = gameService;
    }

    @GetMapping("/match/{id}")
    public ResponseEntity<List<MatchTileDTO>> findByMatchId(@PathVariable("id") Integer id) {
        return ResponseEntity.ok(this.matchTileService.findByMatchIdAsDTO(id));
    }
    
    @PatchMapping("/{id}")
    public ResponseEntity<MatchTileDTO> updateMatchTile(@PathVariable("id") Integer id, @Valid @RequestBody PlaceTileRequest request) {
        this.gameService.updateCoordinate(id, request);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/{id}/rotate")
    public ResponseEntity<Void> broadcastMatchTileRotation(@PathVariable("id") Integer id, @Valid @RequestBody RotateMatchTileRequest request) {
        this.gameService.broadcastMatchTileRotation(id, request.rotation());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/createMatchTiles/{matchId}")
    @ResponseStatus(HttpStatus.CREATED)
    public void createMultipleMatchTiles(@PathVariable("matchId") Integer matchId) throws DataAccessException {
        this.gameService.createMultipleMatchTiles(matchId);
    }

}