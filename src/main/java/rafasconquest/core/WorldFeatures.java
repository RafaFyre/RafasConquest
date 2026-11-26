package rafasconquest.core;

/**
 * Which of RafasConquest's optional systems a world has, chosen when it was made and set when its server starts, before
 * its map is drawn: the martial titles (Sword Gods, Sword Kings, Sword Saints, and the sword sanctums), the mantra
 * schools (an offensive magic system of ten schools, each with a dojo), and the ages its nations research through.
 */
public final class WorldFeatures {
    private static volatile boolean martialTitles = true;
    private static volatile boolean mantraSchools = true;
    private static volatile Age.Range ages = Age.Range.DEFAULT;

    private WorldFeatures() {
    }

    public static boolean martialTitles() {
        return martialTitles;
    }

    public static boolean mantraSchools() {
        return mantraSchools;
    }

    /**
     * The ages in play: with a game stage set ({@link #stage}), that one age alone, so the whole world is in it; else the
     * run the world was made with.
     */
    public static Age.Range ages() {
        Age s = stage;
        return s != null ? new Age.Range(s, s) : ages;
    }

    /** The run of ages the world was made with, whatever stage it is at. */
    public static Age.Range chosenAges() {
        return ages;
    }

    // ---- the game stage: one age the entire world is in (the user's, 2026-11-26; set by /pve debug age) ----

    private static volatile Age stage;
    private static volatile java.nio.file.Path stageFile;
    static final String STAGE_FILE = "rafasconquest_stage.txt";

    /** The age the entire world is in, or null when none is set (its nations' own research and the world's run decide). */
    public static Age stage() {
        return stage;
    }

    /** Reads the world's stage from its folder, as its server starts (none if it has never been set). */
    public static void loadStage(java.nio.file.Path worldRoot) {
        stageFile = worldRoot.resolve(STAGE_FILE);
        try {
            stage = java.nio.file.Files.exists(stageFile) ? Age.parse(java.nio.file.Files.readString(stageFile), null) : null;
        } catch (java.io.IOException e) {
            stage = null;
        }
    }

    /** Puts the entire world in {@code age} (null: no stage) and keeps it with the world. */
    public static void setStage(Age age) {
        stage = age;
        java.nio.file.Path file = stageFile;
        if (file == null) {
            return;
        }
        try {
            if (age == null) {
                java.nio.file.Files.deleteIfExists(file);
            } else {
                java.nio.file.Files.writeString(file, age.name());
            }
        } catch (java.io.IOException e) {
            rafasconquest.RafasConquest.LOGGER.warn("[world] couldn't save the game stage to {}", file, e);
        }
    }

    public static void set(boolean martial, boolean mantra, Age.Range range) {
        martialTitles = martial;
        mantraSchools = mantra;
        ages = range;
    }

    private static volatile boolean shapedCities = true;
    private static volatile boolean polygonWalls = true;
    private static volatile boolean curvedWalls = true;

    /** Whether cities take their shape from the land (worlds made before that keep square cities). */
    public static boolean shapedCities() {
        return shapedCities;
    }

    /** The city wall types ticked: with both, each city has one or the other. */
    public static boolean polygonWalls() {
        return polygonWalls;
    }

    public static boolean curvedWalls() {
        return curvedWalls;
    }

    public static void setCities(boolean shaped, boolean polygon, boolean curved) {
        shapedCities = shaped;
        polygonWalls = polygon || !curved; // never neither
        curvedWalls = curved;
    }
}
