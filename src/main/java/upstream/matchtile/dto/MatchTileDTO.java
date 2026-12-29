package upstream.matchtile.dto;

import upstream.coordinate.Coordinate;
import upstream.tile.TileType;
import upstream.validation.ValidNumber;
import jakarta.persistence.Embedded;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MatchTileDTO {
    
    Integer id;

    @ValidNumber(min=0, max=5)
    Integer capacity;

    @ValidNumber(min=0)
    Integer orientation;

    @ValidNumber(min=0, max=5)
    Integer salmonsNumber;

    @Embedded
    @Valid
    Coordinate coordinate;

    TileType tileType;

    Integer matchId;

    public MatchTileDTO(Integer id, Integer capacity, Integer orientation, Integer salmonsNumber, Coordinate coordinate, TileType tileType, Integer matchId) {
        this.id = id;
        this.capacity = capacity;
        this.orientation = orientation;
        this.salmonsNumber = salmonsNumber;
        this.coordinate = coordinate;
        this.tileType = tileType;
        this.matchId = matchId;
    }

    public MatchTileDTO() {}

}