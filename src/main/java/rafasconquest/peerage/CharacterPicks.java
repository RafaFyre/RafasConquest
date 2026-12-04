package rafasconquest.peerage;

import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;
import rafasconquest.people.Looks;
import rafasconquest.people.Personality;
import rafasconquest.people.Race;
import rafasconquest.people.Stat;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Everything picked in the character creator, as the client sends it on Finalize, and the rules both sides check (the
 * client to enable Finalize, the server again before saving, as the client can't be trusted). The rules that need the
 * world (nations, holds, unlocked schools) are checked by {@link CharacterCreation}.
 */
public record CharacterPicks(int race, boolean female, String given, String family, int[] points, int weapon, int[] traits,
                             int nation, int place, int title, int militaryRank, int organization, int faction, int factionRank,
                             int school, int skin, int eye, int hair, int beard, int marking, String headOrnament, String bodyOrnament) {
    /** Points to spend over the six attributes and the six skills. */
    public static final int POINTS = 13;
    /** The most boons; each boon past the first brings a flaw. */
    public static final int MAX_BOONS = 3;
    /** What {@link #points} holds, in order: the player attributes, then the CK3 skills. */
    public static final String[] POINT_NAMES = names();
    /** Titles at the start: none, a knight, or the hold of the chosen place. */
    public static final int TITLE_NONE = 0, TITLE_KNIGHT = 1, TITLE_HOLD = 2;
    /** The highest ranks open at the start, unless the dev command unlocked them. */
    public static final int START_MILITARY_RANK = 3;
    public static final int START_FACTION_RANK = 2;
    public static final int MAX_FACTION_RANK = 5;
    private static final Pattern NAME = Pattern.compile("[\\p{L}][\\p{L}' -]{0,23}");

    private static String[] names() {
        String[] all = Arrays.copyOf(PlayerStats.ATTRIBUTES, PlayerStats.ATTRIBUTES.length + Stat.values().length);
        for (Stat s : Stat.values()) {
            all[PlayerStats.ATTRIBUTES.length + s.ordinal()] = s.title();
        }
        return all;
    }

    /** A first set of picks: the given race, nothing else chosen. */
    public static CharacterPicks blank(int race, boolean female) {
        return new CharacterPicks(race, female, "", "", new int[POINT_NAMES.length], 1, new int[0],
                -1, -1, TITLE_NONE, 1, -1, -1, 0, -1, 0, 0, 0, Looks.CLEAN_SHAVEN, 0, "", "");
    }

    public String fullName() {
        return (given.trim() + " " + family.trim()).trim();
    }

    public int spent() {
        return Arrays.stream(points).sum();
    }

    /** Boons are the first of each opposed pair (Brave, Calm, ...); flaws their opposites. */
    public static boolean boon(Personality trait) {
        return trait.ordinal() % 2 == 0;
    }

    public int boons() {
        return (int) Arrays.stream(traits).filter(t -> boon(Personality.values()[t])).count();
    }

    /** A skill with the traits' bonuses on top of the points (never below 0). */
    public int skill(Stat stat) {
        int value = points[PlayerStats.ATTRIBUTES.length + stat.ordinal()];
        for (int t : traits) {
            value += Personality.values()[t].modifies(stat);
        }
        return Math.max(0, value);
    }

    /** Crowns, circlets and anything gold look too grand for a new character. */
    public static boolean lockedOrnament(String id) {
        String path = id.substring(id.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        for (String grand : new String[]{"crown", "circlet", "diadem", "tiara", "gold", "gilded", "royal"}) {
            if (path.contains(grand)) {
                return true;
            }
        }
        return false;
    }

    /** What's wrong with these picks, leaving out what needs the world; null if nothing. */
    @Nullable
    public String problem(boolean unlocked, boolean magic) {
        if (race < 0 || race >= Race.values().length) {
            return "Pick a race.";
        }
        if (!NAME.matcher(given.trim()).matches() || !NAME.matcher(family.trim()).matches()) {
            return "Give a given name and a family name (letters only, up to 24).";
        }
        if (points.length != POINT_NAMES.length || Arrays.stream(points).anyMatch(p -> p < 0)) {
            return "Bad points.";
        }
        if (spent() > POINTS) {
            return "Only " + POINTS + " points to spend.";
        }
        if (weapon < 0 || weapon >= PlayerStats.WEAPONS.length) {
            return "Pick a starting weapon.";
        }
        boolean[] taken = new boolean[Personality.values().length];
        for (int t : traits) {
            if (t < 0 || t >= taken.length || taken[t]) {
                return "Bad traits.";
            }
            taken[t] = true;
        }
        for (int t : traits) {
            if (taken[Personality.values()[t].opposite().ordinal()]) {
                return "Opposed traits can't both be picked.";
            }
        }
        int boons = boons();
        if (boons < 1 || boons > MAX_BOONS || traits.length - boons != boons - 1) {
            return "Pick one boon to start; each boon after it needs a flaw (up to " + MAX_BOONS + " boons).";
        }
        if (nation < 0 || place < 0) {
            return "Pick your nation and a place in it.";
        }
        if (title < TITLE_NONE || title > TITLE_HOLD) {
            return "Bad title.";
        }
        if (militaryRank < 1 || militaryRank > (unlocked ? 8 : START_MILITARY_RANK)) {
            return "That military rank is locked.";
        }
        if (factionRank < 0 || factionRank > (unlocked ? MAX_FACTION_RANK : START_FACTION_RANK) || (faction < 0) != (factionRank == 0)) {
            return "Pick a city faction rank for your faction.";
        }
        if (magic && school < 0) {
            return "Pick an attunement.";
        }
        if (skin < 0 || skin >= Looks.skinCount(Race.values()[race]) || eye < 0 || eye >= Looks.EYES.length || hair < 0
                || hair >= Looks.HAIR.length || beard < 0 || beard > Looks.HAIR.length || marking < 0 || marking >= Looks.MARKINGS.length) {
            return "Bad face.";
        }
        if (lockedOrnament(headOrnament) || lockedOrnament(bodyOrnament)) {
            return "That ornament is locked.";
        }
        return null;
    }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(race);
        b.writeBoolean(female);
        b.writeUtf(given, 64);
        b.writeUtf(family, 64);
        b.writeVarIntArray(points);
        b.writeVarInt(weapon);
        b.writeVarIntArray(traits);
        b.writeVarInt(nation);
        b.writeVarInt(place);
        b.writeVarInt(title);
        b.writeVarInt(militaryRank);
        b.writeVarInt(organization);
        b.writeVarInt(faction);
        b.writeVarInt(factionRank);
        b.writeVarInt(school);
        b.writeVarInt(skin);
        b.writeVarInt(eye);
        b.writeVarInt(hair);
        b.writeVarInt(beard);
        b.writeVarInt(marking);
        b.writeUtf(headOrnament, 128);
        b.writeUtf(bodyOrnament, 128);
    }

    public static CharacterPicks read(FriendlyByteBuf b) {
        return new CharacterPicks(b.readVarInt(), b.readBoolean(), b.readUtf(64), b.readUtf(64), b.readVarIntArray(32), b.readVarInt(),
                b.readVarIntArray(32), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readUtf(128), b.readUtf(128));
    }

    // Records compare arrays by reference; the screen rebuilds picks with these.
    public CharacterPicks withRace(int race, boolean female) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withNames(String given, String family) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withPoints(int[] points) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withWeapon(int weapon) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withTraits(int[] traits) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withOrigin(int nation, int place, int title, int militaryRank, int organization, int faction, int factionRank) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withSchool(int school) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withFace(int skin, int eye, int hair, int beard, int marking) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    public CharacterPicks withOrnaments(String headOrnament, String bodyOrnament) {
        return new CharacterPicks(race, female, given, family, points, weapon, traits, nation, place, title, militaryRank, organization, faction, factionRank, school, skin, eye, hair, beard, marking, headOrnament, bodyOrnament);
    }

    /** What others see of the face, as clients paint it: {race, feminine, skin, eye, hair, beard, marking}. */
    public int[] looks() {
        return new int[]{race, female ? 1 : 0, skin, eye, hair, beard, marking};
    }
}
