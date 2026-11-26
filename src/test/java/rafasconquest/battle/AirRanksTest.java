package rafasconquest.battle;

import org.junit.jupiter.api.Test;
import rafasconquest.character.Rank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AirRanksTest {
    @Test
    void biggerShipsNeedHigherRanks() {
        assertFalse(AirRanks.mayCaptain(Rank.SOLDIER, AirCard.LEVITITE_CORVETTE), "a soldier serves a gun");
        assertTrue(AirRanks.mayCaptain(Rank.CORPORAL, AirCard.LEVITITE_CORVETTE));
        assertFalse(AirRanks.mayCaptain(Rank.CORPORAL, AirCard.LEVITITE_FRIGATE));
        assertTrue(AirRanks.mayCaptain(Rank.SERJEANT, AirCard.LEVITITE_FRIGATE));
        assertFalse(AirRanks.mayCaptain(Rank.SERJEANT, AirCard.LEVITITE_CRUISER));
        assertTrue(AirRanks.mayCaptain(Rank.CAPTAIN, AirCard.LEVITITE_CRUISER));
    }

    @Test
    void majorsLeadSquadronsAndColonelsCommandFromTheTable() {
        assertEquals(0, AirRanks.wingmen(Rank.CAPTAIN));
        assertEquals(2, AirRanks.wingmen(Rank.MAJOR));
        assertTrue(AirRanks.wingmen(Rank.COLONEL) > 2);
        assertFalse(AirRanks.commandsFromTable(Rank.MAJOR));
        assertTrue(AirRanks.commandsFromTable(Rank.COLONEL));
    }
}
