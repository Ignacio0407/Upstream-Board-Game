package upstream.tile;

import java.util.List;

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
import upstream.tile.dto.TileDTO;
import upstream.tile.dto.PlaceTileRequest;
import upstream.tile.dto.RotateTileRequest;
import upstream.model.BaseRestControllerWithDTO;

@RestController
@RequestMapping("/api/v1/tiles")
public class TileController extends BaseRestControllerWithDTO<Tile, TileDTO, Integer>{

    TileService tileService;
    GameService gameService;

    public TileController(TileService tileService, GameService gameService) {
        super(tileService);
        this.tileService = tileService;
        this.gameService = gameService;
    }

    @GetMapping("/match/{id}")
    public ResponseEntity<List<TileDTO>> findByMatchId(@PathVariable("id") Integer id) {
        return ResponseEntity.ok(this.tileService.findByMatchIdAsDTO(id));
    }
    
    @PatchMapping("/{id}")
    public ResponseEntity<TileDTO> updateTile(@PathVariable("id") Integer id, @Valid @RequestBody PlaceTileRequest request) {
        this.gameService.updateCoordinate(id, request);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/{id}/rotate")
    public ResponseEntity<Void> broadcastTileRotation(@PathVariable("id") Integer id, @Valid @RequestBody RotateTileRequest request) {
        this.gameService.broadcastTileRotation(id, request.rotation());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/createTiles/{matchId}")
    @ResponseStatus(HttpStatus.CREATED)
    public void createMultipleTiles(@PathVariable("matchId") Integer matchId) {
        this.gameService.createMultipleTiles(matchId);
    }

}