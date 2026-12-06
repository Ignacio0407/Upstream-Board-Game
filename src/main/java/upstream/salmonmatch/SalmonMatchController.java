package upstream.salmonmatch;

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
import upstream.salmonmatch.dto.SalmonMatchDTO;

@RestController
@RequestMapping("/api/v1/salmonMatches")
public class SalmonMatchController extends BaseRestControllerWithDTO<SalmonMatch, SalmonMatchDTO, Integer>{

    SalmonMatchService salmonMatchService;
    GameService gameService;

    @Autowired
    public SalmonMatchController(SalmonMatchService salmonMatchService, GameService gameService) {
        super(salmonMatchService);
        this.salmonMatchService = salmonMatchService;
        this.gameService = gameService;
    }

    @GetMapping("/match/{matchId}")
    public ResponseEntity<List<SalmonMatchDTO>> findAllFromMatch(@PathVariable Integer matchId) {  
        return new ResponseEntity<>(this.salmonMatchService.findAllFromMatchDTO(matchId), HttpStatus.OK);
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
        this.gameService.createSalmonMachesForPlayer(playerId);
        return new ResponseEntity<>(HttpStatus.OK);
    }

}