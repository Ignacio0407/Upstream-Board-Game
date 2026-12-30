package upstream.salmon.dto;

import upstream.coordinate.Coordinate;
import lombok.Getter;

@Getter
public class SalmonCoordinateDTO {
    
    Coordinate coordinate;

    public SalmonCoordinateDTO(Coordinate coordinate) {
        this.coordinate = coordinate;
    }

    public Boolean isOnSpawn() {
        return this.getCoordinate() != null && this.getCoordinate().y() != null && this.getCoordinate().y() > 20;
    }
}