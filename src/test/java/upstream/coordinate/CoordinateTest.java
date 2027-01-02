package upstream.coordinate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoordinateTest {

    @Test
    void testDirectionHelpersAndDistance() {
        Coordinate origin = new Coordinate(1, 2);
        Coordinate above = new Coordinate(1, 3);
        Coordinate right = new Coordinate(2, 3);
        Coordinate left = new Coordinate(0, 3);

        assertTrue(above.isAbove(origin));
        assertFalse(right.isAbove(origin));
        assertTrue(right.isRightOf(origin));
        assertFalse(left.isRightOf(origin));
        assertTrue(left.isLeftOf(origin));
        assertFalse(right.isLeftOf(origin));

        assertEquals(new Coordinate(0, 1), above.distanceTo(origin));
        assertEquals(new Coordinate(1, 1), right.distanceTo(origin));
        assertEquals(new Coordinate(-1, 1), left.distanceTo(origin));
    }

    @Test
    void testDirectionHelpersWithNullCoordinates() {
        Coordinate sea = new Coordinate(null, null);
        Coordinate river = new Coordinate(1, 0);

        assertFalse(river.isAbove(sea));
        assertFalse(sea.isAbove(river));
        assertFalse(river.isLeftOf(sea));
        assertFalse(river.isRightOf(sea));
        assertFalse(river.isAbove(null));
    }

    @Test
    void testAdjacency() {
        Coordinate origin = new Coordinate(1, 2);

        assertTrue(new Coordinate(2, 3).isAdjacent(origin));
        assertTrue(origin.isAdjacent(origin));
        assertFalse(new Coordinate(2, 4).isAdjacent(origin));
        assertFalse(new Coordinate(null, null).isAdjacent(origin));
        assertFalse(origin.isAdjacent(null));
    }
}
