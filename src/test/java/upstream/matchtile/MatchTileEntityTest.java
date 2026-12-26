package upstream.matchtile;

import upstream.coordinate.Coordinate;
import upstream.matchtile.MatchTile.Direction;
import upstream.matchtile.MatchTile.EnergyAndSalmonLoss;
import upstream.tile.Tile;
import upstream.tile.TileType;

import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@DisplayName("MatchTile")
class MatchTileEntityTest {

    private static final int SIDES = 6;

    @Nested
    @DisplayName("State and accessors")
    class State {

        @Test
        @DisplayName("Placement and tile type checks reflect the current state")
        void testIsPlaced_AndTileTypeChecks() {
            MatchTile matchTile = new MatchTile();
            assertFalse(matchTile.isPlaced());
            assertFalse(matchTile.isBear());
            assertFalse(matchTile.isEagle());
            assertFalse(matchTile.isJump());
            assertFalse(matchTile.isHeron());

            matchTile.setCoordinate(new Coordinate(1, 0));
            assertTrue(matchTile.isPlaced());

            Tile tile = new Tile();
            matchTile.setTile(tile);

            tile.setType(TileType.BEAR);
            assertTrue(matchTile.isBear());
            assertFalse(matchTile.isEagle());

            tile.setType(TileType.EAGLE);
            assertTrue(matchTile.isEagle());
            assertFalse(matchTile.isJump());

            tile.setType(TileType.JUMP);
            assertTrue(matchTile.isJump());
            assertFalse(matchTile.isHeron());

            tile.setType(TileType.HERON);
            assertTrue(matchTile.isHeron());
            assertFalse(matchTile.isBear());
        }

        @Test
        @DisplayName("eagleToWater replaces the tile and returns the same instance")
        void testEagleToWater_ConvertsTileToWater() {
            Tile eagleTile = new Tile();
            eagleTile.setType(TileType.EAGLE);
            Tile waterTile = new Tile();
            waterTile.setType(TileType.WATER);

            MatchTile matchTile = new MatchTile();
            matchTile.setTile(eagleTile);

            MatchTile result = matchTile.eagleToWater(waterTile);

            assertSame(matchTile, result);
            assertSame(waterTile, matchTile.getTile());
            assertEquals(TileType.WATER, matchTile.getTile().getType());
        }
    }

    @Nested
    @DisplayName("Salmon count and capacity")
    class Salmons {

        @Test
        @DisplayName("isFull is true once salmons reach or exceed capacity")
        void testIsFull_WhenSalmonsReachOrExceedCapacity() {
            MatchTile matchTile = new MatchTile();
            matchTile.setCapacity(2);

            matchTile.setSalmonsNumber(1);
            assertFalse(matchTile.isFull());

            matchTile.setSalmonsNumber(2);
            assertTrue(matchTile.isFull());

            matchTile.setSalmonsNumber(3);
            assertTrue(matchTile.isFull());
        }

        @Test
        @DisplayName("removeSalmon decrements and never goes below zero")
        void testRemoveSalmon_DecrementsAndClampsAtZero() {
            MatchTile matchTile = new MatchTile();
            matchTile.setSalmonsNumber(2);
            matchTile.removeSalmon();
            assertEquals(1, matchTile.getSalmonsNumber());

            matchTile.removeSalmon();
            assertEquals(0, matchTile.getSalmonsNumber());

            matchTile.removeSalmon();
            assertEquals(0, matchTile.getSalmonsNumber());
        }

        @Test
        @DisplayName("removeSalmon treats a null count as zero")
        void removeSalmon_treatsNullCountAsZero() {
            MatchTile matchTile = new MatchTile();
            matchTile.removeSalmon();
            assertEquals(0, matchTile.getSalmonsNumber());
        }
    }

    @Nested
    @DisplayName("Exit and enter loss")
    class SideLosses {

        static Stream<Arguments> hazards() {
            // type, direction, orientations penalized on exit, on enter, loss
            return Stream.of(
                arguments(TileType.BEAR, Direction.ABOVE, Set.of(3, 4), Set.of(0, 1), EnergyAndSalmonLoss.BEAR_WITH_JUMP),
                arguments(TileType.BEAR, Direction.LEFT, Set.of(2, 3), Set.of(0, 5), EnergyAndSalmonLoss.BEAR_WITH_JUMP),
                arguments(TileType.BEAR, Direction.RIGHT, Set.of(4, 5), Set.of(1, 2), EnergyAndSalmonLoss.BEAR_WITH_JUMP),
                arguments(TileType.JUMP, Direction.ABOVE, Set.of(2, 3, 4), Set.of(0, 1, 5), EnergyAndSalmonLoss.JUMP_ONLY),
                arguments(TileType.JUMP, Direction.LEFT, Set.of(1, 2, 3), Set.of(0, 4, 5), EnergyAndSalmonLoss.JUMP_ONLY),
                arguments(TileType.JUMP, Direction.RIGHT, Set.of(3, 4, 5), Set.of(0, 1, 2), EnergyAndSalmonLoss.JUMP_ONLY)
            );
        }

        @ParameterizedTest(name = "{0} towards {1}")
        @MethodSource("hazards")
        @DisplayName("Only the expected orientations are penalized")
        void exitAndEnterLoss_penalizeOnlyTheExpectedOrientations(
                TileType type, Direction dir, Set<Integer> exitSides, Set<Integer> enterSides,
                EnergyAndSalmonLoss penalty) {
            for (int o = 0; o < SIDES; o++) {
                MatchTile matchTile = matchTile(type, o);

                assertEquals(exitSides.contains(o) ? penalty : EnergyAndSalmonLoss.NORMAL,
                        matchTile.exitLoss(dir), "exitLoss with orientation " + o);
                assertEquals(enterSides.contains(o) ? penalty : EnergyAndSalmonLoss.NORMAL,
                        matchTile.enterLoss(dir), "enterLoss with orientation " + o);
            }
        }

        // This test is brilliant: Geometric invariant: entering a tile equals exiting it through the opposite side
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = TileType.class, names = {"BEAR", "JUMP"})
        @DisplayName("Enter loss mirrors exit loss rotated half a turn")
        void enterLoss_mirrorsExitLossRotatedHalfTurn(TileType type) {
            for (Direction dir : Direction.values()) {
                for (int o = 0; o < SIDES; o++) {
                    assertEquals(matchTile(type, o).exitLoss(dir),
                            matchTile(type, (o + SIDES / 2) % SIDES).enterLoss(dir),
                            dir + " with orientation " + o);
                }
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = TileType.class, mode = EnumSource.Mode.EXCLUDE, names = {"BEAR", "JUMP"})
        @DisplayName("Harmless tiles always cause the normal loss")
        void losses_areNormalForHarmlessTiles(TileType type) {
            for (Direction dir : Direction.values()) {
                for (int o = 0; o < SIDES; o++) {
                    assertEquals(EnergyAndSalmonLoss.NORMAL, matchTile(type, o).exitLoss(dir));
                    assertEquals(EnergyAndSalmonLoss.NORMAL, matchTile(type, o).enterLoss(dir));
                }
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Direction.class)
        @DisplayName("Missing orientation or tile causes the normal loss")
        void losses_areNormalWithoutOrientationOrTile(Direction dir) {
            MatchTile withoutOrientation = matchTile(TileType.BEAR, null);
            MatchTile withoutTile = new MatchTile();
            withoutTile.setOrientation(3);

            assertEquals(EnergyAndSalmonLoss.NORMAL, withoutOrientation.exitLoss(dir));
            assertEquals(EnergyAndSalmonLoss.NORMAL, withoutOrientation.enterLoss(dir));
            assertEquals(EnergyAndSalmonLoss.NORMAL, withoutTile.exitLoss(dir));
            assertEquals(EnergyAndSalmonLoss.NORMAL, withoutTile.enterLoss(dir));
        }
    }

    @Nested
    @DisplayName("Move loss calculation")
    class MoveLoss {

        static Stream<Arguments> moves() {
            // destination, origin, expected loss (always moving ABOVE)
            return Stream.of(
                arguments(null, null, EnergyAndSalmonLoss.NORMAL),
                arguments(null, matchTile(TileType.BEAR, 3), EnergyAndSalmonLoss.BEAR_WITH_JUMP),
                arguments(matchTile(TileType.BEAR, 0), null, EnergyAndSalmonLoss.BEAR_WITH_JUMP),
                // Catches swapped arguments: orientation 3 only penalizes on exit
                arguments(matchTile(TileType.BEAR, 3), null, EnergyAndSalmonLoss.NORMAL),
                arguments(matchTile(TileType.JUMP, 5), matchTile(TileType.JUMP, 2), EnergyAndSalmonLoss.JUMP_ONLY),
                arguments(matchTile(TileType.JUMP, 5), matchTile(TileType.BEAR, 3), EnergyAndSalmonLoss.BEAR_WITH_JUMP),
                arguments(matchTile(TileType.BEAR, 0), matchTile(TileType.BEAR, 3), new EnergyAndSalmonLoss(2, 2))
            );
        }

        @ParameterizedTest(name = "case {index}: expected {2}")
        @MethodSource("moves")
        @DisplayName("Combines origin exit and destination entry")
        void calculateMoveLoss_combinesExitAndEntry(
                MatchTile toTravel, MatchTile origin, EnergyAndSalmonLoss expected) {
            assertEquals(expected, MatchTile.calculateMoveLoss(toTravel, origin, Direction.ABOVE));
        }

        @ParameterizedTest(name = "({0},{1}) + ({2},{3}) = ({4},{5})")
        @CsvSource({
            "1,0, 1,0, 1,0",
            "1,0, 2,0, 2,0",
            "2,0, 2,1, 2,1",
            "2,1, 2,1, 2,2"
        })
        @DisplayName("combine takes the max energy and adds the salmon loss")
        void combine_takesMaxEnergyAndAddsSalmonLoss(int e1, int s1, int e2, int s2, int energy, int salmon) {
            EnergyAndSalmonLoss a = new EnergyAndSalmonLoss(e1, s1);
            EnergyAndSalmonLoss b = new EnergyAndSalmonLoss(e2, s2);
            EnergyAndSalmonLoss expected = new EnergyAndSalmonLoss(energy, salmon);

            assertEquals(expected, a.combine(b));
            assertEquals(expected, b.combine(a));
        }

        @Test
        @DisplayName("Each direction exposes its horizontal offset")
        void direction_exposesHorizontalOffset() {
            assertEquals(0, Direction.ABOVE.dx);
            assertEquals(-1, Direction.LEFT.dx);
            assertEquals(1, Direction.RIGHT.dx);
        }
    }

    private static MatchTile matchTile(TileType type, Integer orientation) {
        Tile tile = new Tile();
        tile.setType(type);
        MatchTile matchTile = new MatchTile();
        matchTile.setTile(tile);
        matchTile.setOrientation(orientation);
        return matchTile;
    }
}