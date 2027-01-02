package upstream.tile;

import upstream.coordinate.Coordinate;
import upstream.exceptions.ConflictException;
import upstream.match.Match;
import upstream.model.BaseEntity;
import upstream.validation.ValidNumber;

import java.util.Set;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name="tiles")
public class Tile extends BaseEntity {

    @ValidNumber(min=0, max=5)
    Integer capacity;

    @ValidNumber(min=0)
    Integer orientation;

    @ValidNumber(min=0, max=5)
    Integer salmonsNumber;

    @Embedded
    @Valid
    Coordinate coordinate;

    @Enumerated(EnumType.STRING)
    TileType tileType;

    @ManyToOne
    Match match;

    public void setCapacityWithGameLogic (Match match) {
        if (this.getTileType().equals(TileType.ROCK)) {
            if (match.getPlayersNumber() > 2) this.setCapacity(match.getPlayersNumber()-1);
            else this.setCapacity(2);
        }
        else this.setCapacity(match.getPlayersNumber());
    }

    public boolean isFull () {
        return this.getSalmonsNumber() >= this.getCapacity();
    }

    public Tile eagleToWater() {
        this.setTileType(TileType.WATER);
        return this;
    }

    public void removeSalmon() {
        int current = this.getSalmonsNumber() != null ? this.getSalmonsNumber() : 0;
        this.setSalmonsNumber(Math.max(0, current - 1));
    }

    public Boolean isPlaced() {
        return this.getCoordinate() != null;
    }

    public Boolean isBear() {
        return TileType.BEAR.equals(tileType);
    }

    public Boolean isEagle() {
        return TileType.EAGLE.equals(tileType);
    }

    public Boolean isJump() {
        return TileType.JUMP.equals(tileType);
    }

    public Boolean isHeron() {
        return TileType.HERON.equals(tileType);
    }

    public void decrementCoordinate() {
        this.setCoordinate(new Coordinate(this.getCoordinate().x(), this.getCoordinate().y()-1));
    }

    public Boolean isAtRiverBottom() {
        return this.getCoordinate() != null && this.getCoordinate().y() <= 0;
    }

    public void positionIsOcccupied(Coordinate requestCoordinate) {
        Boolean positionOccupied = requestCoordinate.equals(this.getCoordinate());
        if (positionOccupied)
            throw new ConflictException("Ya existe una Tile en las coordenadas especificadas.");
    }

    public record EnergyAndSalmonLoss (Integer energyLoss, Integer salmonLoss) {
        
        public static final EnergyAndSalmonLoss NORMAL = new EnergyAndSalmonLoss(1, 0);
        public static final EnergyAndSalmonLoss JUMP_ONLY = new EnergyAndSalmonLoss(2, 0);
        public static final EnergyAndSalmonLoss BEAR_WITH_JUMP = new EnergyAndSalmonLoss(2, 1);

    }

    public enum Direction {
        ABOVE(0, Set.of(3, 4), Set.of(2, 3, 4), Set.of(0, 1), Set.of(0, 1, 5)),
        LEFT (-1, Set.of(2, 3), Set.of(1, 2, 3), Set.of(0, 5), Set.of(0, 4, 5)),
        RIGHT(1, Set.of(4, 5), Set.of(3, 4, 5), Set.of(1, 2), Set.of(0, 1, 2));

        public final Integer dx;
        final Set<Integer> mineBear, mineJump, toTravelBear, toTravelJump; // The order of the Sets

        Direction(Integer dx, Set<Integer> mineBear, Set<Integer> mineJump, Set<Integer> toTravelBear, Set<Integer> toTravelJump) {
            this.dx = dx;
            this.mineBear = mineBear;
            this.mineJump = mineJump;
            this.toTravelBear = toTravelBear;
            this.toTravelJump = toTravelJump;
        }
    }

    public EnergyAndSalmonLoss exitLoss(Direction dir) {
        if (orientation == null) return EnergyAndSalmonLoss.NORMAL;
        if (this.isBear() && dir.mineBear.contains(orientation)) return EnergyAndSalmonLoss.BEAR_WITH_JUMP;
        if (this.isJump() && dir.mineJump.contains(orientation)) return EnergyAndSalmonLoss.JUMP_ONLY;
        return EnergyAndSalmonLoss.NORMAL;
    }

    public EnergyAndSalmonLoss enterLoss(Direction dir) {
        if (orientation == null) return EnergyAndSalmonLoss.NORMAL;
        if (this.isBear() && dir.toTravelBear.contains(orientation)) return EnergyAndSalmonLoss.BEAR_WITH_JUMP;
        if (this.isJump() && dir.toTravelJump.contains(orientation)) return EnergyAndSalmonLoss.JUMP_ONLY;
        return EnergyAndSalmonLoss.NORMAL;
    }

    public static EnergyAndSalmonLoss calculateMoveLoss(Tile toTravel, Tile myTile, Direction dir) {
        EnergyAndSalmonLoss exit = myTile != null ? myTile.exitLoss(dir) : EnergyAndSalmonLoss.NORMAL;
        EnergyAndSalmonLoss enter = toTravel != null ? toTravel.enterLoss(dir) : EnergyAndSalmonLoss.NORMAL;
        int energyLoss = Math.max(exit.energyLoss(), enter.energyLoss());
        boolean isJump = energyLoss > EnergyAndSalmonLoss.NORMAL.energyLoss();
        int salmonLoss = isJump
                ? (myTile != null && myTile.isBear() ? 1 : 0)
                    + (toTravel != null && toTravel.isBear() ? 1 : 0)
                : 0;
        return new EnergyAndSalmonLoss(energyLoss, salmonLoss);
    }

}
