package rafasconquest.battle;

import java.util.List;
import java.util.Map;

/**
 * Where an airship's guns stand on its deck (the user's layout, 2026-11-24): each a Big Cannon or an autocannon on a
 * mount, at (x across, 0 the centreline; z along, + toward the bow) in its hull's frame, facing over the bow or out over
 * its side (+x is its left, -x its right). Keyed by air card.
 */
public final class AirGuns {
    public enum Facing { BOW, OUT, AFT }

    /** {@code up}: blocks over the main deck its mount stands (0 on the deck; {@link #RAISED} on the raised gun deck). */
    public record Gun(int x, int z, boolean big, Facing facing, int up) {
    }

    private static Gun big(int x, int z, Facing f) {
        return new Gun(x, z, true, f, 0);
    }

    private static Gun auto(int x, int z, Facing f) {
        return new Gun(x, z, false, f, 0);
    }

    private static final Facing B = Facing.BOW, O = Facing.OUT;

    private static final Map<String, List<Gun>> LAYOUTS = Map.of(
            "large_airship", List.of(
                    big(-2, 12, B), big(0, 13, B), big(2, 12, B),
                    big(-3, 9, O), big(3, 9, O), big(-3, 4, O), big(3, 4, O), big(-3, 0, O), big(3, 0, O),
                    auto(-1, 8, B), auto(1, 8, B),
                    auto(-3, 2, O), auto(3, 2, O), auto(-3, -4, O), auto(3, -4, O)),
            "medium_airship", List.of(
                    big(-1, 9, B), big(1, 9, B),
                    big(-2, 6, O), big(2, 6, O), big(-2, 2, O), big(2, 2, O),
                    auto(-2, -2, O), auto(2, -2, O), auto(-2, -5, O), auto(2, -5, O)),
            "light_airship", List.of(
                    big(0, 6, B),
                    big(-1, 3, O), big(1, 3, O),
                    auto(-1, -3, O), auto(1, -3, O), auto(-1, -6, O), auto(1, -6, O)));

    private AirGuns() {
    }

    /** Card {@code id}'s guns; none for a card without a layout. */
    public static List<Gun> of(String id) {
        return LAYOUTS.getOrDefault(id, List.of());
    }

    /** Blocks between a broadside's guns, down each side (the user's rule, 2026-11-25: as a gunship's, one every 4). */
    public static final int BROADSIDE_GAP = 4;

    /**
     * Card {@code card}'s guns: a broadside card's from its hull ({@link #broadside}), any other's by its id ({@link #of(String)}).
     */
    public static List<Gun> of(AirCard card) {
        if (rafasconquest.style.ShipHulls.handBuilt(card.hull)) {
            return List.of(); // its builder's own guns are in its hull file
        }
        rafasconquest.core.SeaLanes.Size size = rafasconquest.core.SeaLanes.Size.byId(card.hull);
        if (size != null && "turreted".equals(card.style)) {
            return turreted(size.length, size.width, turretCount(card)).guns();
        }
        return "broadside".equals(card.style) && size != null ? broadside(size.length, size.width, size(card).equals("light")) : of(card.id);
    }

    /** A card's size, large, medium or light: its card's {@code size}, else from its id (large_turreted), else its hull. */
    static String size(AirCard card) {
        if (!card.size.isEmpty()) {
            return card.size;
        }
        for (String size : new String[]{"large", "medium", "light"}) {
            if (card.id.startsWith(size) || card.hull.startsWith(size)) {
                return size;
            }
        }
        return "light";
    }

    /**
     * A turret on the centreline, {@code z} along the hull, its floor {@code raise} blocks over the block on the main
     * deck (a superfiring turret stands on a barbette of the hull's), its guns pointing {@code facing} (BOW or AFT) at
     * rest: three Big Cannons, or (a gunboat's) two autocannons.
     */
    public record Turret(int z, int raise, Facing facing, boolean auto) {
        /** Its guns across it, x from its middle. */
        public int[] gunXs() {
            return auto ? new int[]{-1, 1} : new int[]{-2, 0, 2};
        }

        /** Its floor's half width across; its floor runs {@link #DEPTH} fore and aft of its middle. */
        public int halfWidth() {
            return auto ? 2 : 3;
        }

        public static final int DEPTH = 3;
    }

    /** A turreted airship's turrets and the guns off them (its raised midships sections' autocannons). */
    public record Turreted(List<Turret> turrets, List<Gun> guns) {
    }

    /**
     * A nation's airships' style (the user's rule, 2026-11-25: each nation's are all one or the other, as its balloons are
     * all hanging or all riding): "broadside" or "turreted", by a bit of its id beside the one its balloons go by; no
     * nation: broadside.
     */
    public static String styleOf(@org.jetbrains.annotations.Nullable java.util.UUID nation) {
        return nation != null && (nation.hashCode() >> 1 & 1) == 1 ? "turreted" : "broadside";
    }

    /**
     * A Levitite air battle's ship's height over the battle's line, by its hull {@code hull} (the user's, 2026-11-26: the
     * fleet in three dimensions): each kind its layer, as a sky battle's (Politics.DEEP: corvettes low, cruisers the middle,
     * frigates over, missile boats higher, carriers highest; lifted so the lowest is the line itself), and within a kind
     * three deep, 16 apart, by ship id {@code ship}. 0 for any other ship.
     */
    public static double layer(String hull, int ship) {
        double kind = switch (hull) {
            case "levitite_corvette" -> 0;
            case "levitite_cruiser" -> 40;
            case "levitite_frigate", "levitite_borey", "levitite_tolstyak" -> 75;
            case "levitite_missile_boat" -> 90;
            case "levitite_carrier" -> 135;
            default -> -1;
        };
        return kind < 0 ? 0 : kind + Math.floorMod(ship, 3) * 16;
    }

    /**
     * The card id of airship card {@code id}'s size (large, medium or light) in {@code style} ("" or "classic": the plain
     * card): {@code large_turreted}, say.
     */
    public static String styled(String id, String style) {
        String size = id.startsWith("large") ? "large" : id.startsWith("medium") ? "medium" : id.startsWith("light") ? "light" : null;
        if (size == null) {
            return id;
        }
        return switch (style) {
            // The Levitite Age's (the user's, 2026-11-26): iron, turreted, balloonless.
            case "levitite" -> size.equals("large") ? "levitite_cruiser" : size.equals("medium") ? "levitite_frigate" : "levitite_corvette";
            case "turreted" -> size + "_turreted";
            case "broadside" -> size + "_broadside";
            default -> size + "_airship";
        };
    }

    /** As above, for a fleet's ship {@code ship}: a Levitite medium flies as the Karvel or the Borey in turn (AirCard.levititeMedium). */
    public static String styled(String id, String style, int ship) {
        String styled = styled(id, style);
        return styled.equals("levitite_frigate") ? AirCard.levititeMedium(ship).id : styled;
    }

    /** Card {@code card}'s turrets (none unless turreted). */
    public static List<Turret> turrets(AirCard card) {
        rafasconquest.core.SeaLanes.Size size = rafasconquest.core.SeaLanes.Size.byId(card.hull);
        return size != null && "turreted".equals(card.style) && !rafasconquest.style.ShipHulls.handBuilt(card.hull) ? turreted(size.length, size.width, turretCount(card)).turrets() : List.of();
    }

    /** How many turrets a turreted card carries (the user's, 2026-11-25): large 5, medium 3, light (a gunboat) 2. */
    static int turretCount(AirCard card) {
        return switch (size(card)) {
            case "large" -> 5;
            case "medium" -> 3;
            default -> 2;
        };
    }

    /** Blocks between a superfiring turret's middle and the lower one's before it. */
    static final int TURRET_GAP = 9;

    /**
     * A turreted airship's layout, as a battleship's (the user's, 2026-11-25), on a made hull {@code length} by {@code
     * width}: 5 turrets: two forward (the second superfiring over the first), one amidships, two aft (superfiring the
     * same way); 3: two forward, one aft; 2 (a gunboat's, two autocannons each): one forward, one aft. Between the
     * forward and aft turrets (either side of the amidships one), raised sections with an autocannon every {@link
     * #BROADSIDE_GAP} down each side, as a broadside's raised deck; none on a gunboat.
     */
    public static Turreted turreted(int length, int width, int count) {
        int half = length / 2, beam = width / 2, quarter = Math.max(1, half / 2);
        int full = 0; // the furthest row from the middle still at full beam
        for (int z = 0; z <= half; z++) {
            if (Math.min(beam, (half - z) * 2 * beam / quarter) >= beam) {
                full = z;
            }
        }
        int end = full - Turret.DEPTH; // the end turrets' middles, their floors inside the full beam
        List<Turret> turrets = new java.util.ArrayList<>();
        if (count <= 2) {
            turrets.add(new Turret(end, 0, Facing.BOW, true));
            turrets.add(new Turret(-end, 0, Facing.AFT, true));
            return new Turreted(turrets, List.of());
        }
        turrets.add(new Turret(end, 0, Facing.BOW, false));
        turrets.add(new Turret(end - TURRET_GAP, RAISED, Facing.BOW, false));
        if (count >= 5) {
            turrets.add(new Turret(0, 0, Facing.BOW, false));
            turrets.add(new Turret(-end + TURRET_GAP, RAISED, Facing.AFT, false));
        }
        turrets.add(new Turret(-end, 0, Facing.AFT, false));
        // The raised sections: clear of the turrets either side by a turret's depth and more.
        int clear = 2 * Turret.DEPTH;
        int fore = end - TURRET_GAP - clear;
        int aft = count >= 5 ? -fore : -end + clear;
        List<int[]> sections = count >= 5 ? List.of(new int[]{clear, fore}, new int[]{-fore, -clear}) : List.<int[]>of(new int[]{aft, fore});
        List<Gun> guns = new java.util.ArrayList<>();
        for (int[] s : sections) {
            for (int z = s[0]; z <= s[1]; z += BROADSIDE_GAP) {
                guns.add(new Gun(-(beam - INBOARD), z, false, O, RAISED));
                guns.add(new Gun(beam - INBOARD, z, false, O, RAISED));
            }
        }
        return new Turreted(turrets, guns);
    }

    /**
     * A broadside on a made hull {@code length} by {@code width}: a Big Cannon on each side's rail every {@link
     * #BROADSIDE_GAP} blocks over its full beam (where {@code ShipHulls.plain} narrows it no more), firing out; with
     * {@code autosOnly} (a light ship's) an autocannon there instead, and no raised deck.
     */
    public static List<Gun> broadside(int length, int width) {
        return broadside(length, width, false);
    }

    public static List<Gun> broadside(int length, int width, boolean autosOnly) {
        int half = length / 2, beam = width / 2, quarter = Math.max(1, half / 2);
        List<Integer> full = new java.util.ArrayList<>();
        for (int z = -half; z <= half; z++) {
            if (Math.min(beam, (half - Math.abs(z)) * 2 * beam / quarter) >= beam) {
                full.add(z);
            }
        }
        List<Gun> guns = new java.util.ArrayList<>();
        for (int z = full.isEmpty() ? 1 : full.get(0); !full.isEmpty() && z <= full.get(full.size() - 1); z += BROADSIDE_GAP) {
            if (autosOnly) {
                guns.add(auto(-beam, z, O));
                guns.add(auto(beam, z, O));
                continue;
            }
            guns.add(big(-beam, z, O));
            guns.add(big(beam, z, O));
            // The raised gun deck's autocannons: INBOARD from the rail, midway between this Big Cannon and the next.
            if (z + BROADSIDE_GAP <= full.get(full.size() - 1)) {
                guns.add(new Gun(-(beam - INBOARD), z + BROADSIDE_GAP / 2, false, O, RAISED));
                guns.add(new Gun(beam - INBOARD, z + BROADSIDE_GAP / 2, false, O, RAISED));
            }
        }
        return guns;
    }

    /**
     * A broadside's raised gun deck (the user's design, 2026-11-25): its autocannons stand {@code INBOARD} blocks in from
     * the rail, their mounts {@code RAISED} over the main deck, on a gallery whose floor clears the Big Cannon crews'
     * heads below and puts the autocannons' barrels over the Big Cannons. {@code GALLERY}: its width from the mounts inboard,
     * room for each autocannon's gunner two behind it.
     */
    public static final int INBOARD = 4, RAISED = 3, GALLERY = 3; // INBOARD 2 → 4: pushed in 2 (the user's, 2026-11-25)
}
