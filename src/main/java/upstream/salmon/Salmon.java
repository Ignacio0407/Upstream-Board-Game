package upstream.salmon;

import upstream.coordinate.Coordinate;
import upstream.match.Match;
import upstream.model.BaseEntity;
import upstream.player.Color;
import upstream.player.Player;
import upstream.validation.ValidNumber;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name="salmons")
public class Salmon extends BaseEntity{

    @ManyToOne
    Player player;
    
    @ValidNumber(min=0,max=2)
    Integer salmonsNumber;

    @ValidNumber(min=0,max=5)
    Integer spawningNumber;
    
    @Embedded
    @Valid
    Coordinate coordinate;
    
    @Enumerated(EnumType.STRING)
    @NotNull
    Color salmonColor;

    @ManyToOne
    @JoinColumn(name = "matches", nullable = false)
    private Match match;

    public void loseSalmon() {
        int current = this.getSalmonsNumber() != null ? this.getSalmonsNumber() : 0;
        this.setSalmonsNumber(Math.max(0, current - 1));
    }

    public void loseSalmons(Integer loss) {
        int current = this.getSalmonsNumber() != null ? this.getSalmonsNumber() : 0;
        this.setSalmonsNumber(Math.max(0, current - loss));
    }

    public Boolean isOnRiver() {
        return this.getCoordinate() != null && this.getCoordinate().y() != null && this.getCoordinate().y() < 20;
    }

    public Boolean isOnSpawn() {
        return this.getCoordinate() != null && this.getCoordinate().y() != null && this.getCoordinate().y() > 20;
    }

    public Boolean isAlive() {
        return this.getSalmonsNumber() != null && this.getSalmonsNumber() > 0;
    }

    public void decrementCoordinate() {
        this.setCoordinate(new Coordinate(this.getCoordinate().x(), this.getCoordinate().y()-1));
    }

    public void incrementCoordinate() {
        this.setCoordinate(new Coordinate(this.getCoordinate().x(), this.getCoordinate().y()+1));
    }

    public Boolean isAtRiverBottom() {
        return this.getCoordinate() != null && this.getCoordinate().y() <= 0;
    }

}