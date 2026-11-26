package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static rafasconquest.battle.Silhouette.*;

class SilhouetteTest {
    @Test
    void aMagazineShowsOverTheHullAroundIt() {
        byte[] cells = new byte[1];
        add(cells, 0, HULL);
        add(cells, 0, MAGAZINE);
        add(cells, 0, HULL);
        assertEquals(MAGAZINE, kind(cells[0]));
        assertEquals(3, count(cells[0]));
    }

    @Test
    void damageIsThinnedOrGone() {
        byte was = cell(HULL, 5);
        assertEquals(0, damage(was, cell(HULL, 5)));
        assertEquals(1, damage(was, cell(HULL, 2)));
        assertEquals(2, damage(was, cell(EMPTY, 0)));
        assertEquals(0, damage(cell(EMPTY, 0), cell(EMPTY, 0)), "empty air was never damaged");
    }
}
