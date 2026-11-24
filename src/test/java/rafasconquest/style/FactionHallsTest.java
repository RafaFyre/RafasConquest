package rafasconquest.style;

import org.junit.jupiter.api.Test;
import rafasconquest.peerage.CourtIssues;
import rafasconquest.people.CityFactions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FactionHallsTest {
    private static final int BANKS = 6;
    private static final int GUN_BARONS = 9;
    private static final int BREECHWARDENS = 17;

    @Test
    void tiersFollowScopeCapitalAndTheWorldsHead() {
        assertEquals(3, FactionHalls.tier(BANKS, true, true), "regional stays at 3 even in the biggest capital");
        assertEquals(3, FactionHalls.tier(GUN_BARONS, false, false));
        assertEquals(4, FactionHalls.tier(GUN_BARONS, true, true), "national tops out at 4");
        assertEquals(3, FactionHalls.tier(BREECHWARDENS, false, false));
        assertEquals(4, FactionHalls.tier(BREECHWARDENS, true, false));
        assertEquals(5, FactionHalls.tier(BREECHWARDENS, true, true));
    }

    @Test
    void everyGroupHasAKeyAndFiveFolders() {
        assertEquals(CityFactions.ALL.size(), CourtIssues.KEYS.size());
        assertEquals(CityFactions.ALL.size() * 5, FactionHalls.slots().size());
    }

    @Test
    void anHqsGroupComesFromItsHallOrItsFolder() {
        assertEquals(BREECHWARDENS, FactionHalls.group(FactionHalls.HALL + BREECHWARDENS + "/4"));
        assertEquals(BANKS, FactionHalls.group("style/plains/city/buildings/factions/banks/tier3/lodge.nbt"));
        assertEquals(-1, FactionHalls.group("style/plains/city/buildings/common/house.nbt"));
    }

    @Test
    void theBriefingRoomSpotIsInsideTheHallBehindItsPartition() {
        for (int tier = 3; tier <= 5; tier++) {
            int side = FactionHalls.side(tier);
            int v = (FactionHalls.partition(side) + side) / 2;
            assertTrue(v > FactionHalls.partition(side) && v < side - 1, "tier " + tier);
        }
    }

    @Test
    void hallFilesRoundTrip() {
        FactionHalls.Hq hq = FactionHalls.parse(FactionHalls.HALL + BREECHWARDENS + "/5");
        assertEquals(new FactionHalls.Hq(BREECHWARDENS, 5), hq);
    }
}
