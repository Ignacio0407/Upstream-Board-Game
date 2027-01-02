package upstream.coordinate;

import upstream.exceptions.NotValidMoveException;
import upstream.tile.Tile.Direction;
import upstream.validation.ValidNumber;
import jakarta.persistence.Embeddable;

@Embeddable
public record Coordinate(

    @ValidNumber(min = 0, max = 2)
    Integer x,

    @ValidNumber(min = 0, max = 25)
    Integer y

) {
    public Boolean isAbove(Coordinate mine) {
        return mine != null && this.x() != null && this.y() != null
            && this.x().equals(mine.x()) && this.y().equals(mine.y() + 1);
    }

    public Boolean isLeftOf(Coordinate mine) {
        return mine != null && this.x() != null && mine.x() != null
            && this.x().equals(mine.x() - 1);
    }

    public Boolean isRightOf(Coordinate mine) {
        return mine != null && this.x() != null && mine.x() != null
            && this.x().equals(mine.x() + 1);
    }

    public boolean isAdjacent(Coordinate mine) {
        return mine != null && this.x() != null && this.y() != null
            && mine.x() != null && mine.y() != null
            && Math.abs(this.x() - mine.x()) <= 1
            && Math.abs(this.y() - mine.y()) <= 1;
    }

    public Coordinate distanceTo(Coordinate mine) {
        return new Coordinate((this.x() - mine.x()), (this.y() - mine.y()));
    }

    public Direction getDirection(Coordinate myCoordinate) {
        return this.getDirection(myCoordinate, "Not allowed movement");
    }

    public Boolean isOutOfPosition (Integer round) {
        return this.y() == (round - 8);
    }

    public Direction getDirection(Coordinate myCoordinate, String errorMessage) {
        if (this.isAbove(myCoordinate)) return Direction.ABOVE;
        if (this.isLeftOf(myCoordinate)) return Direction.LEFT;
        if (this.isRightOf(myCoordinate)) return Direction.RIGHT;
        throw new NotValidMoveException(errorMessage);
    }
}