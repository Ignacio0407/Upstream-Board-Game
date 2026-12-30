package upstream.salmon;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import upstream.model.BaseRestControllerWithDTO;
import upstream.GameService;
import upstream.GameService.MoveRequest;
import upstream.salmon.dto.SalmonDTO;

@RestController
@RequestMapping("/api/v1/salmons")
public class SalmonController extends BaseRestControllerWithDTO<Salmon, SalmonDTO, Integer>{

    SalmonService salmonService;
    GameService gameService;

    @Autowired
    public SalmonController(SalmonService salmonService, GameService gameService) {
        super(salmonService);
        this.salmonService = salmonService;
        this.gameService = gameService;
    }

    @GetMapping("/match/{matchId}")
    public ResponseEntity<List<SalmonDTO>> findAllFromMatch(@PathVariable Integer matchId) {
        return new ResponseEntity<>(this.salmonService.findAllFromMatchDTO(matchId), HttpStatus.OK);
    }

    @PatchMapping("/move-batch/{id}")
    public ResponseEntity<Void> updateCoordinateBatch(
            @PathVariable Integer id,
            @RequestBody List<@Valid MoveRequest> pendingMoves) {
        this.gameService.updateCoordinateBatch(id, pendingMoves);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/player/{playerId}")
    public ResponseEntity<Void> create(@PathVariable("playerId") Integer playerId) {
        this.gameService.createSalmonsForPlayer(playerId);
        return new ResponseEntity<>(HttpStatus.OK);
    }

}