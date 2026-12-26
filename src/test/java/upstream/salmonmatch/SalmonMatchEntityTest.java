package upstream.salmonmatch;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import upstream.coordinate.Coordinate;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SalmonMatch")
class SalmonMatchEntityTest {

    @Test
    @DisplayName("Losing salmons one by one until none are left")
    void testLoseSalmonIsAliveAndIsOnRiver() {
        SalmonMatch sm = new SalmonMatch();
        sm.setSalmonsNumber(2);

        assertFalse(sm.isOnRiver());
        assertTrue(sm.isAlive());

        sm.setCoordinate(new Coordinate(1, 0));
        assertTrue(sm.isOnRiver());

        sm.loseSalmon();
        assertEquals(1, sm.getSalmonsNumber());
        assertTrue(sm.isAlive());

        sm.loseSalmon();
        assertEquals(0, sm.getSalmonsNumber());
        assertFalse(sm.isAlive());

        sm.loseSalmon();
        assertEquals(0, sm.getSalmonsNumber());
    }

    @Test
    @DisplayName("A null salmon count means not alive and is treated as zero")
    void nullSalmonsNumber_isNotAliveAndBecomesZero() {
        SalmonMatch sm = new SalmonMatch();
        assertFalse(sm.isAlive());

        sm.loseSalmon();
        assertEquals(0, sm.getSalmonsNumber());
    }

    @ParameterizedTest(name = "{0} salmons, loses {1} -> {2}")
    @CsvSource({
        "2, 1, 1",
        "1, 2, 0",
        " , 1, 0"
    })
    @DisplayName("loseSalmons subtracts the loss without going below zero")
    void loseSalmons_subtractsAndClampsAtZero(Integer initial, Integer loss, Integer expected) {
        SalmonMatch sm = new SalmonMatch();
        sm.setSalmonsNumber(initial);

        sm.loseSalmons(loss);

        assertEquals(expected, sm.getSalmonsNumber());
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
        SalmonMatch sm = new SalmonMatch();
        sm.setCoordinate(new Coordinate(1, y));

        assertEquals(onRiver, sm.isOnRiver());
        assertEquals(onSpawn, sm.isOnSpawn());
    }

    @Test
    @DisplayName("A salmon without coordinate is not on the spawn")
    void isOnSpawn_isFalseWithoutCoordinate() {
        assertFalse(new SalmonMatch().isOnSpawn());
    }
}