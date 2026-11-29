package rafasconquest.battle;

import org.junit.jupiter.api.Test;
import rafasconquest.battle.BattlePlan.Arm;
import rafasconquest.battle.BattlePlan.Point;
import rafasconquest.battle.FieldBlock.Duty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LineTrailTest {
    @Test
    void followerPlaceIsBackAlongTheTurnNotStraightBehind() {
        FieldBlock a = new FieldBlock(1, 0, Arm.GUNSHIP, 20, FieldRules.SOLDIER_HEALTH, BattlePlan.LEADER_INDEX, false,
                new Point(0, 0), 0, 1, Duty.FRONT);
        // Flew north up x = 0 to (0, 10), then turned east to (10, 10), where it is now.
        a.trail.add(new Point(0, 0));
        a.trail.add(new Point(0, 10));
        a.trail.add(new Point(10, 10));
        a.pos = new Point(10, 10);
        double[] spot = FieldBattle.astern(a, 15); // 10 back along the eastward leg, then 5 down the northward one
        assertEquals(0, spot[0], 1e-9);
        assertEquals(5, spot[1], 1e-9);
        assertEquals(0, spot[2], 1e-9); // heading there: north, toward the turn
        assertEquals(1, spot[3], 1e-9);
        assertNull(FieldBattle.astern(a, 25)); // the trail is only 20 long
    }
}
