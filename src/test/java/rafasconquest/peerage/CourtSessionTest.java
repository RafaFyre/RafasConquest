package rafasconquest.peerage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CourtSessionTest {
    @Test
    void envoysWaitForFourFifthsOfThePleaRoundedUp() {
        assertEquals(1, CourtSession.heardFirst(1));
        assertEquals(2, CourtSession.heardFirst(2)); // 1.6 → 2
        assertEquals(3, CourtSession.heardFirst(3)); // 2.4 → 3
        assertEquals(4, CourtSession.heardFirst(5)); // exactly 4
        assertEquals(6, CourtSession.heardFirst(7)); // 5.6 → 6
        assertEquals(8, CourtSession.heardFirst(10));
    }
}
