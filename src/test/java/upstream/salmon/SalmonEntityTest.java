package upstream.salmon;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import upstream.coordinate.Coordinate;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Salmon")
class SalmonEntityTest {

    @Test
    @DisplayName("Losing salmons one by one until none are left")
    void testLoseSalmonIsAliveAndIsOnRiver() {
        Salmon s = new Salmon();
        s.setSalmonsNumber(2);

        assertFalse(s.isOnRiver());
        assertTrue(s.isAlive());

        s.setCoordinate(new Coordinate(1, 0));
        assertTrue(s.isOnRiver());

        s.loseSalmon();
        assertEquals(1, s.getSalmonsNumber());
        assertTrue(s.isAlive());

        s.loseSalmon();
        assertEquals(0, s.getSalmonsNumber());
        assertFalse(s.isAlive());

        s.loseSalmon();
        assertEquals(0, s.getSalmonsNumber());
    }

    @Test
    @DisplayName("A null salmon count means not alive and is treated as zero")
    void nullSalmonsNumber_isNotAliveAndBecomesZero() {
        Salmon s = new Salmon();
        assertFalse(s.isAlive());

        s.loseSalmon();
        assertEquals(0, s.getSalmonsNumber());
    }

    @ParameterizedTest(name = "{0} salmons, loses {1} -> {2}")
    @CsvSource({
        "2, 1, 1",
        "1, 2, 0",
        " , 1, 0"
    })
    @DisplayName("loseSalmons subtracts the loss without going below zero")
    void loseSalmons_subtractsAndClampsAtZero(Integer initial, Integer loss, Integer expected) {
        Salmon s = new Salmon();
        s.setSalmonsNumber(initial);

        s.loseSalmons(loss);

        assertEquals(expected, s.getSalmonsNumber());
    }

    @ParameterizedTest(name = "y={0} -> river={1}, spawn={2}")
    @CsvSource({
        "19, true,  false",
        "20, false, false",
        "21, false, true",
        "  , false, false"
    })
    @DisplayName("River and spawn zones are split at row 20")
    void zones_dependOnRow(Integer y, boolean onRiver, boolean onSpawn) {
        Salmon s = new Salmon();
        s.setCoordinate(new Coordinate(1, y));

        assertEquals(onRiver, s.isOnRiver());
        assertEquals(onSpawn, s.isOnSpawn());
    }

    @Test
    @DisplayName("A salmon without coordinate is not on the spawn")
    void isOnSpawn_isFalseWithoutCoordinate() {
        assertFalse(new Salmon().isOnSpawn());
    }
}