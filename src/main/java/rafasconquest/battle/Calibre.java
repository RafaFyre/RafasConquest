package rafasconquest.battle;

import java.util.Collection;

/**
 * A gun's calibre class (the user's mapping, 2026-11-25), read from its Big Cannons blocks: an autocannon is LIGHT, a
 * plain big cannon MEDIUM, one with a built-up (large) chamber HEAVY, one with a thick (very large) chamber SUPER_HEAVY.
 * HighFleet's gun rules come with it ({@code highfleet.fandom.com/wiki/Guns}):
 * <ul>
 *   <li>turrets traverse the slower the bigger the gun;</li>
 *   <li>armour subtracts from each hit's damage, so small guns barely scratch armour;</li>
 *   <li>medium shells and up splash; and each class fires its own shell, the only one its crews load.</li>
 * </ul>
 * shortcut: the numbers are guesses, until tuned in game.
 */
public enum Calibre {
    /** Point defence and light guns: autocannons, fast, small rounds (flak or AP). */
    LIGHT("Light", 6, 10, 0, false, "createbigcannons:flak_autocannon_round"),
    MEDIUM("Medium", 3, 20 * 6, 1, true, "createbigcannons:he_shell"),
    HEAVY("Heavy", 2, 20 * 9, 2.5, true, "createbigcannons:ap_shell"),
    SUPER_HEAVY("Super-heavy", 1.2f, 20 * 12, 4, true, "createbigcannons:ap_shell");

    public final String title;
    /** How fast its gunner lays it, degrees a tick. */
    public final float slew;
    /** Ticks its loader takes to reload it. */
    public final int reload;
    /** Its blast's reach beyond the hit, blocks (0: none). */
    public final double splash;
    /** Whether its shells splash (medium and up). */
    public final boolean splashes;
    /** The Big Cannons shell (or autocannon round) its crews load. */
    public final String shell;

    Calibre(String title, float slew, int reload, double splash, boolean splashes, String shell) {
        this.title = title;
        this.slew = slew;
        this.reload = reload;
        this.splash = splash;
        this.splashes = splashes;
        this.shell = shell;
    }

    /** The class of a gun made of these Big Cannons block ids (createbigcannons:steel_cannon_chamber, …). */
    public static Calibre of(Collection<String> blocks) {
        Calibre c = MEDIUM;
        for (String id : blocks) {
            if (id.contains("autocannon") || id.contains("machine_gun")) {
                return LIGHT;
            }
            if (id.contains("thick") || id.contains("very_large")) {
                return SUPER_HEAVY;
            }
            if (id.contains("built_up") || id.contains("large_")) {
                c = HEAVY;
            }
        }
        return c;
    }

    /** By name ("heavy", "super_heavy"…), or the fallback. */
    public static Calibre parse(String name, Calibre fallback) {
        for (Calibre c : values()) {
            if (c.name().equalsIgnoreCase(name == null ? "" : name.trim())) {
                return c;
            }
        }
        return fallback;
    }

    /** A shell fits a gun only of its own class. */
    public boolean fits(Calibre shell) {
        return shell == this;
    }

    /**
     * A hit's damage once armour {@code armour} takes its share: armour subtracts (HighFleet's rule), so a light gun's
     * {@code damage} against heavy armour does next to nothing. Never below a tenth, so armour is never quite proof.
     */
    public static double through(double damage, double armour) {
        return Math.max(damage * 0.1, damage - armour);
    }
}
