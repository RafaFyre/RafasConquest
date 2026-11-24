package rafasconquest.peerage;

import org.junit.jupiter.api.Test;
import rafasconquest.people.Personality;
import rafasconquest.people.Stat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterPicksTest {
    /** Valid picks: one boon, a place, an attunement. */
    private static CharacterPicks valid() {
        return CharacterPicks.blank(0, false).withNames("Aldric", "Barford").withTraits(new int[]{Personality.BRAVE.ordinal()})
                .withOrigin(0, 5, CharacterPicks.TITLE_NONE, 1, -1, -1, 0).withSchool(0);
    }

    private static int[] traits(Personality... traits) {
        return java.util.Arrays.stream(traits).mapToInt(Enum::ordinal).toArray();
    }

    @Test
    void validPicksPass() {
        assertNull(valid().problem(false));
    }

    @Test
    void eachBoonPastTheFirstNeedsAFlawUpToThree() {
        assertNull(valid().withTraits(traits(Personality.BRAVE, Personality.CALM, Personality.GREEDY)).problem(false));
        assertNull(valid().withTraits(traits(Personality.BRAVE, Personality.CALM, Personality.JUST, Personality.GREEDY, Personality.LAZY)).problem(false));
        assertNotNull(valid().withTraits(traits(Personality.BRAVE, Personality.CALM)).problem(false), "a second boon without a flaw");
        assertNotNull(valid().withTraits(traits(Personality.GREEDY)).problem(false), "a flaw alone");
        assertNotNull(valid().withTraits(traits(Personality.BRAVE, Personality.CALM, Personality.JUST, Personality.HONEST,
                Personality.GREEDY, Personality.LAZY, Personality.SHY)).problem(false), "four boons");
        assertNotNull(valid().withTraits(new int[0]).problem(false), "no trait");
    }

    @Test
    void opposedTraitsCantBothBePicked() {
        assertNotNull(valid().withTraits(traits(Personality.BRAVE, Personality.CALM, Personality.CRAVEN)).problem(false));
    }

    @Test
    void thirteenPointsNoCapTraitsOnTop() {
        int[] points = new int[CharacterPicks.POINT_NAMES.length];
        points[PlayerStats.ATTRIBUTES.length + Stat.PROWESS.ordinal()] = 13;
        CharacterPicks all = valid().withPoints(points);
        assertNull(all.problem(false));
        assertEquals(15, all.skill(Stat.PROWESS), "Brave adds 2 prowess on top");
        points[0] = 1;
        assertNotNull(valid().withPoints(points).problem(false));
    }

    @Test
    void ranksAboveTheStartNeedTheUnlock() {
        CharacterPicks captain = valid().withOrigin(0, 5, CharacterPicks.TITLE_NONE, 4, -1, 2, 3);
        assertNotNull(captain.problem(false));
        assertNull(captain.problem(true));
    }

    @Test
    void namesAreLettersOnly() {
        assertNotNull(valid().withNames("", "Barford").problem(false));
        assertNotNull(valid().withNames("Al§dric", "Barford").problem(false));
    }

    @Test
    void skinsComeFromTheRacesLand() {
        CharacterPicks desert = valid().withRace(rafasconquest.people.Race.SUNBORN.ordinal(), false);
        int count = rafasconquest.people.Looks.skinCount(rafasconquest.people.Race.SUNBORN);
        assertNull(desert.withFace(count - 1, 0, 0, 0, 0).problem(false));
        assertNotNull(desert.withFace(count, 0, 0, 0, 0).problem(false));
        assertNull(valid().withFace(0, 0, 0, rafasconquest.people.Looks.HAIR.length, 0).problem(false), "the last beard colour");
    }

    @Test
    void grandOrnamentsAreLocked() {
        assertTrue(CharacterPicks.lockedOrnament("magistuarmory:crown_decoration"));
        assertTrue(CharacterPicks.lockedOrnament("magistuarmoryaddon:gold_circlet"));
        assertFalse(CharacterPicks.lockedOrnament("magistuarmory:big_plume_decoration"));
    }
}
