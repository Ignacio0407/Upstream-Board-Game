package upstream.tile.dto;

import upstream.coordinate.Coordinate;
import lombok.Getter;

@Getter
public class TileCoordinateDTO {
    
    Integer id;

    Coordinate coordinate;

    public TileCoordinateDTO(Integer id, Coordinate coordinate) {
        this.id = id;
        this.coordinate = coordinate;
    }
}