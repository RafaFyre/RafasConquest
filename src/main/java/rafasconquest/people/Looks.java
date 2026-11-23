package rafasconquest.people;

/**
 * How a character looks: a Recruits skin of their race's land (which sets the skin tone), recoloured eyes, hair and
 * beard, and a facial marking. Shared by the creator, the server's checks and the skin painter on clients.
 */
public final class Looks {
    public static final String[] HAIR_NAMES = {"Black", "Dark brown", "Brown", "Auburn", "Red", "Blonde", "Ash blonde", "Grey", "White"};
    public static final int[] HAIR = {0x1C1A18, 0x3B2414, 0x6A4425, 0x8A3A1E, 0xB0451E, 0xC9A050, 0xB8AE8C, 0x8C8C8C, 0xE0E0DC};
    public static final String[] EYE_NAMES = {"Brown", "Hazel", "Green", "Blue", "Grey", "Amber"};
    public static final int[] EYES = {0x5A3A1E, 0x7A6A2A, 0x3E7A3A, 0x3A5ACA, 0x8A9098, 0xB07A20};
    /** Beards: clean-shaven (0), then the hair colours. */
    public static final int CLEAN_SHAVEN = 0;
    public static final String[] MARKINGS = {"None", "Warpaint", "Scar", "Tattoo"};
    /** Recruits' human skins. */
    public static final int SKINS = 20;

    private Looks() {
    }

    /** The Recruits skins a race may wear, from the first to before the last: their land's skin tones. */
    public static int[] skins(Race race) {
        return switch (race.homeland()) {
            case DESERT, JUNGLE, SAVANNA -> new int[]{15, 19};
            case SNOW -> new int[]{5, 10};
            case SWAMP, TAIGA -> new int[]{5, 14};
            case PLAINS -> new int[]{0, 14};
        };
    }

    public static int skinCount(Race race) {
        int[] s = skins(race);
        return s[1] - s[0];
    }

    /** The Recruits skin number of the race's {@code index}th skin. */
    public static int skin(Race race, int index) {
        return skins(race)[0] + Math.floorMod(index, skinCount(race));
    }
}
