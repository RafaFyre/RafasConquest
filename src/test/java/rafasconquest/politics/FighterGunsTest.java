package rafasconquest.politics;

import org.junit.jupiter.api.Test;
import rafasconquest.battle.AirCard;
import rafasconquest.battle.Sky;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FighterGunsTest {
    /** A fighter flying at its foe has its guns bear; with the foe behind it, they don't. */
    @Test
    void gunsBearOnlyAhead() {
        Sky ahead = new Sky(1, 0, 0);
        ahead.add(0, AirCard.FIGHTER, 0, 200, 0, 1, 0);
        ahead.add(1, AirCard.LIGHT, 60, 200, 0, -1, 0);
        ahead.formUp();
        ahead.step(0.05);
        assertTrue(SkyBattles.bears(ahead, 0), "foe 60 ahead");

        Sky behind = new Sky(1, 0, 0);
        behind.add(0, AirCard.FIGHTER, 0, 200, 0, 1, 0);
        behind.add(1, AirCard.LIGHT, -60, 200, 0, 1, 0);
        behind.formUp();
        behind.step(0.05);
        assertFalse(SkyBattles.bears(behind, 0), "foe behind");
    }
}
