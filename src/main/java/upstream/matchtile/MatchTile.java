package upstream.matchtile;

import upstream.coordinate.Coordinate;
import upstream.match.Match;
import upstream.model.BaseEntity;
import upstream.tile.Tile;
import upstream.tile.TileType;
import upstream.validation.ValidNumber;

import java.util.Set;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name="match_tile")
public class MatchTile extends BaseEntity {

    @ValidNumber(min=0, max=5)
    Integer capacity;

    @ValidNumber(min=0)
    Integer orientation;

    @ValidNumber(min=0, max=5)
    Integer salmonsNumber;

    @Embedded
    @Valid
    Coordinate coordinate;

    @ManyToOne
    Tile tile;

    @ManyToOne
    Match match;

    public boolean isFull () {
        return this.getSalmonsNumber() >= this.getCapacity();
    }

    public MatchTile eagleToWater(Tile waterTile) {
        this.setTile(waterTile);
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
        return this.getTile() != null && TileType.BEAR.equals(this.getTile().getType());
    }

    public Boolean isEagle() {
        return this.getTile() != null && TileType.EAGLE.equals(this.getTile().getType());
    }

    public Boolean isJump() {
        return this.getTile() != null && TileType.JUMP.equals(this.getTile().getType());
    }

    public Boolean isHeron() {
        return this.getTile() != null && TileType.HERON.equals(this.getTile().getType());
    }

    public record EnergyAndSalmonLoss (Integer energyLoss, Integer salmonLoss) {
        
        public static final EnergyAndSalmonLoss NORMAL = new EnergyAndSalmonLoss(1, 0);
        public static final EnergyAndSalmonLoss JUMP_ONLY = new EnergyAndSalmonLoss(2, 0);
        public static final EnergyAndSalmonLoss BEAR_WITH_JUMP = new EnergyAndSalmonLoss(2, 1);

        public EnergyAndSalmonLoss combine(EnergyAndSalmonLoss other) {
            return new EnergyAndSalmonLoss(Math.max(this.energyLoss, other.energyLoss), this.salmonLoss + other.salmonLoss);
        }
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

    public static EnergyAndSalmonLoss calculateMoveLoss(MatchTile toTravel, MatchTile myTile, Direction dir) {
        EnergyAndSalmonLoss exit = myTile != null ? myTile.exitLoss(dir) : EnergyAndSalmonLoss.NORMAL;
        EnergyAndSalmonLoss enter = toTravel != null ? toTravel.enterLoss(dir) : EnergyAndSalmonLoss.NORMAL;
        return exit.combine(enter);
    }

}
