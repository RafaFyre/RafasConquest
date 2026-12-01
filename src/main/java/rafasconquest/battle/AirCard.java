package rafasconquest.battle;

import java.util.ArrayList;
import java.util.List;

/**
 * An air card: one kind of steam-age aircraft, from {@code mods/RafasConquest/units/air/<id>.json} ({@link UnitCards}).
 * Speeds in blocks a second, turns in degrees a second, heights as world y.
 */
public final class AirCard {
    public enum Kind { AIRSHIP, FIGHTER, BOMBER, CARRIER }

    private static final List<AirCard> ALL = new ArrayList<>();
    /** ALL by id: the far ship drawer looks a card up for every ship every frame. */
    private static final java.util.Map<String, AirCard> BY_ID = new java.util.concurrent.ConcurrentHashMap<>();

    public static final AirCard AIRSHIP = builtIn("airship");
    /** An air fleet's kinds of craft (as {@code politics.AirFleet} counts them). */
    public static final AirCard LARGE = builtIn("large_airship");
    public static final AirCard MEDIUM = builtIn("medium_airship");
    public static final AirCard LIGHT = builtIn("light_airship");
    public static final AirCard FIGHTER = builtIn("fighter");
    public static final AirCard BOMBER = builtIn("bomber");
    /** Gun airships by how their Big Cannons are mounted ({@link #style}). */
    public static final AirCard LARGE_BROADSIDE = builtIn("large_broadside");
    public static final AirCard MEDIUM_BROADSIDE = builtIn("medium_broadside");
    /** Autocannons only, down both rails (the user's rule: light ships carry no Big Cannons in a broadside). */
    public static final AirCard LIGHT_BROADSIDE = builtIn("light_broadside");
    /** Battleship-like gun airships: turrets of Big Cannons down the centreline (AirGuns.turreted); the light one a gunboat. */
    public static final AirCard LARGE_TURRETED = builtIn("large_turreted");
    public static final AirCard MEDIUM_TURRETED = builtIn("medium_turreted");
    public static final AirCard LIGHT_TURRETED = builtIn("light_turreted");
    /** Levitite Age gunships: levitite cores, no balloon; fast, with momentum, fighting from a foe's weaker side. */
    public static final AirCard LEVITITE_CORVETTE = builtIn("levitite_corvette");
    public static final AirCard LEVITITE_FRIGATE = builtIn("levitite_frigate");
    /** The user's Borey V1 (2026-11-30): a second Levitite medium, sharing the medium slot with the Karvel V1 (frigate). */
    public static final AirCard LEVITITE_BOREY = builtIn("levitite_borey");
    /** The user's Tolstyak V1 (2026-11-30): a third Levitite medium in the same slot, two turrets of class 2 heavy cannons. */
    public static final AirCard LEVITITE_TOLSTYAK = builtIn("levitite_tolstyak");
    /** The Levitite mediums, flown in turn in the medium slot (the Karvel's, levitite_frigate, first). */
    public static final List<AirCard> LEVITITE_MEDIUMS = List.of(LEVITITE_FRIGATE, LEVITITE_BOREY, LEVITITE_TOLSTYAK);

    /** The Levitite medium ship {@code ship} (any number that tells a fleet's ships apart) flies as: Karvel, Borey and Tolstyak in turn. */
    public static AirCard levititeMedium(int ship) {
        return LEVITITE_MEDIUMS.get(Math.floorMod(ship, LEVITITE_MEDIUMS.size()));
    }
    /** The user's Anterres (2026-11-30): the Levitite Age's heavy ship, large hull, turreted. */
    public static final AirCard LEVITITE_CRUISER = builtIn("levitite_cruiser");
    /** Light hull, two autocannon turrets, 20 Light Missiles it fires through a battle in support (the user's, 2026-11-25). */
    public static final AirCard LEVITITE_MISSILE_BOAT = builtIn("levitite_missile_boat");
    /** Large hull with a flat flight deck, six fighters it launches off its bow; no guns of its own (the user's, 2026-11-25). */
    public static final AirCard LEVITITE_CARRIER = builtIn("levitite_carrier");

    public final String id;
    private boolean builtIn;
    public String name;
    public Kind kind = Kind.AIRSHIP;
    /** Top speed, its fastest climb or sink, and its fastest turn. */
    public double speed = 8, climb = 9, turn = 10;
    /** Highest it flies (world y), and the least height it keeps over the ground below and ahead. */
    public double ceiling = 5000, clearance = 12;
    public double hits = 400;
    /**
     * Its guns, fought as numbers in {@link Sky}: how many fire together, their reach (blocks), damage a hit, reload
     * (seconds), the share that hit at point blank, and the arc they bear on (degrees about its course; 360 all round).
     */
    public int guns = 4;
    public double gunRange = 540, gunDamage = 10, reload = 4, accuracy = 0.4, arc = 360;
    /** Its turrets: fastest turn, and their guns' lowest and highest elevation (degrees). */
    public double turretTurn = 30, minElevation = -10, maxElevation = 60;
    /**
     * Its strikes on the ground when over a battle of its war: damage a strike (as hits on a block's soldiers, {@code
     * FieldRules.HIT} each), seconds between strikes, and the real Big Cannons shells a strike puts down near players.
     * A bomber's fall from it ({@link #drops}); an airship's are fired at the target. 0 damage: it doesn't strike.
     */
    public double groundDamage = 0, groundReload = 10;
    public int groundShells = 1;
    /** Rounds each of its big cannons holds (HighFleet's magazine, the user's 2026-11-29); its autocannons hold BigGuns.MAGAZINE. */
    public int magazine = 1;
    public boolean drops;
    /** The ship card ({@code units/ships}) whose hull it is built from as a real Sable craft near players; "" stays a figure. */
    public String hull = "";
    /** Its size class, "large", "medium" or "light" (turret count, deployment band); "" reads it from its id or hull. */
    public String size = "";
    /**
     * How its Big Cannons are mounted: "broadside", down both sides, every {@link AirGuns#BROADSIDE_GAP} blocks over its
     * full beam, firing out (it circles a foe with one side in); "turreted", in batteries on turrets; "" as {@link AirGuns}
     * lays it out by card.
     */
    public String style = "";
    /**
     * Its balloon: "hanging", the ship hung under it on chains; "riding", the ship sitting on it; "levitite", no balloon
     * but levitite cores down its keel (a Levitite Age gunship) ({@code style.AirBalloons}).
     */
    public String balloon = "hanging";
    /** How its captains fight ("volley_dancer" or "pacer", {@link Temperament}); null: each ship by its id. */
    @org.jetbrains.annotations.Nullable
    public Temperament temperament;
    /**
     * How fast it can change its velocity, blocks a second each second; 0: at once (a balloon ship's old helm). A
     * levitite hull carries its momentum: it drifts and swings wide, HighFleet-style.
     */
    public double accel = 0;
    /**
     * Its armour on top and underneath (1 = ordinary; more is thicker). Captains fight a foe from its weaker side, {@link
     * #duelGap} blocks above or below it; 0 gap: it keeps its own height.
     */
    public double armourTop = 1, armourBelly = 1, duelGap = 0;
    /** Its Big Cannons' calibre class ({@link Calibre}): medium unless the card says heavy or super_heavy. */
    public Calibre bigCalibre = Calibre.MEDIUM;
    /**
     * Its autocannons' and heavy (big) cannons' class, 1 to 3 (the user's, 2026-11-30): a class N heavy shell's blast
     * reaches N times as far and pierces N times the armour. Autocannon classes are labels only so far.
     */
    public int autoClass = 1, heavyClass = 1;
    /** Heat-seeking (anti-ship) missiles, anti-air missiles and flares it carries into a fight. */
    public int missiles = 0, aaMissiles = 0, flares = 0;
    /**
     * Jets it carries (the user's, 2026-11-27: a carrier is a ship armed mostly with jets, not jets with a ship): parked on
     * its deck when its made hull is built, and launched from its numbers when it has no ship. A hand-built ship carries the
     * jets its builder placed instead. A carrier's default is its deck's six slots; any other's none.
     */
    public int jets = 0;

    /** Whether it is a light ship (a light airship or corvette, not a missile boat): the skirmish shelf's, its guns on missiles first. */
    public boolean light() {
        return kind == Kind.AIRSHIP && missiles < Sky.SUPPORT_MISSILES && AirGuns.size(this).equals("light");
    }

    /** Whether it is a Levitite Age gunship (levitite cores, no balloon). */
    public boolean levitite() {
        return "levitite".equalsIgnoreCase(balloon);
    }

    private AirCard(String id) {
        this.id = id;
        this.name = id;
    }

    private static AirCard builtIn(String id) {
        AirCard c = add(id);
        c.builtIn = true;
        UnitCards.readBuiltIn(c);
        return c;
    }

    /** The card of {@code id}, made if new. */
    public static AirCard add(String id) {
        AirCard c = byId(id);
        if (c == null) {
            c = new AirCard(id);
            ALL.add(c);
            BY_ID.put(id, c);
        }
        return c;
    }

    public static AirCard byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static List<AirCard> values() {
        return List.copyOf(ALL);
    }

    public static void keepBuiltIns() {
        ALL.removeIf(c -> !c.builtIn);
        BY_ID.values().removeIf(c -> !c.builtIn);
    }

    public boolean builtIn() {
        return builtIn;
    }
}
