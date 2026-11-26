package rafasconquest.politics;

import net.minecraft.nbt.CompoundTag;

import java.util.Random;

/**
 * An airfield's air fleet: its craft of each kind, the full number it was raised with and those it has now. A city's
 * airfield raises one at random: 1–3 large, 3–5 medium and 3–7 light airships (so 7–15 airships), and 4–24 fighters,
 * and 2–8 bombers, neither counted among its airships. In a Levitite world it also gets 1–3 missile boats and 1–2
 * carriers, and its fighters are the carriers' ({@link #FIGHTERS_A_CARRIER} each) instead (the user's, 2026-11-26). Craft
 * lost are rebuilt over the days.
 */
public final class AirFleet {
    public static final int LARGE = 0, MEDIUM = 1, LIGHT = 2, FIGHTERS = 3, BOMBERS = 4, MISSILE_BOATS = 5, CARRIERS = 6, KINDS = 7;
    /** Fighters each carrier carries; with carriers, no more fighters than they have room for. */
    public static final int FIGHTERS_A_CARRIER = 6;
    /** Each kind's fewest and most, as raised. */
    static final int[][] RANGE = {{1, 3}, {3, 5}, {3, 7}, {4, 24}, {2, 8}, {1, 3}, {1, 2}};
    /** Craft of each kind rebuilt a day, until full. shortcut: a guess, to be tuned (or costed once the economy is in). */
    static final int[] REBUILT_A_DAY = {1, 1, 1, 2, 1, 1, 1};

    public final int[] full = new int[KINDS];
    public final int[] has = new int[KINDS];

    /** A new airfield's air fleet, at full strength, as the world's ages allow. */
    public static AirFleet raise(Random random) {
        return raise(random, levitite());
    }

    /** As above: with {@code levitite}, carriers (and their fighters) and missile boats; else none of either. */
    public static AirFleet raise(Random random, boolean levitite) {
        AirFleet f = new AirFleet();
        for (int k = 0; k < KINDS; k++) {
            f.full[k] = f.has[k] = levitite || k < MISSILE_BOATS ? RANGE[k][0] + random.nextInt(RANGE[k][1] - RANGE[k][0] + 1) : 0;
        }
        if (levitite) {
            f.full[FIGHTERS] = f.has[FIGHTERS] = FIGHTERS_A_CARRIER * f.full[CARRIERS];
        }
        return f;
    }

    /** Whether this world has the Levitite Age (shortcut: by the world, not each nation's research, as Politics.airCards). */
    static boolean levitite() {
        return rafasconquest.core.WorldFeatures.ages().has(rafasconquest.core.Age.LEVITITE);
    }

    /**
     * Its kinds made to fit the world's age (a game stage set or changed): into the Levitite Age, carriers (and their
     * fighters) and missile boats join it at once, in the middle of their numbers; out of it, they go and its fighters
     * are an airfield's own again. Nothing changes when it already fits.
     */
    public void fitAge(boolean levitite) {
        if (levitite && full[CARRIERS] == 0) {
            for (int k : new int[]{MISSILE_BOATS, CARRIERS}) {
                full[k] = has[k] = (RANGE[k][0] + RANGE[k][1]) / 2;
            }
            full[FIGHTERS] = has[FIGHTERS] = FIGHTERS_A_CARRIER * full[CARRIERS];
        } else if (!levitite && full[CARRIERS] > 0) {
            full[MISSILE_BOATS] = has[MISSILE_BOATS] = full[CARRIERS] = has[CARRIERS] = 0;
            full[FIGHTERS] = (RANGE[FIGHTERS][0] + RANGE[FIGHTERS][1]) / 2;
        }
    }

    /** With carriers, its fighters no more than they have room for: those over go (a lost carrier's land on the rest). */
    public void berthFighters() {
        if (full[CARRIERS] > 0) {
            has[FIGHTERS] = Math.min(has[FIGHTERS], FIGHTERS_A_CARRIER * has[CARRIERS]);
        }
    }

    public int missileBoats() {
        return has[MISSILE_BOATS];
    }

    public int carriers() {
        return has[CARRIERS];
    }

    public int airships() {
        return has[LARGE] + has[MEDIUM] + has[LIGHT];
    }

    public int bombers() {
        return has[BOMBERS];
    }

    public int fighters() {
        return has[FIGHTERS];
    }

    public boolean empty() {
        return airships() + fighters() + bombers() + missileBoats() + carriers() == 0;
    }

    /** A day's rebuilding, up to full. */
    public void rebuild() {
        fitAge(levitite());
        for (int k = 0; k < KINDS; k++) {
            has[k] = Math.min(full[k], has[k] + REBUILT_A_DAY[k]);
        }
        berthFighters();
    }

    /** Takes all its craft now (to send out as a wing), leaving it none until they come home. */
    public AirFleet sortie() {
        AirFleet out = new AirFleet();
        System.arraycopy(full, 0, out.full, 0, KINDS);
        System.arraycopy(has, 0, out.has, 0, KINDS);
        java.util.Arrays.fill(has, 0);
        return out;
    }

    /** Craft come home from a wing, up to full. */
    public void land(AirFleet wing) {
        for (int k = 0; k < KINDS; k++) {
            has[k] = Math.min(full[k], has[k] + wing.has[k]);
        }
        berthFighters();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("full", full);
        tag.putIntArray("has", has);
        return tag;
    }

    public static AirFleet load(CompoundTag tag) {
        AirFleet f = new AirFleet();
        int[] full = tag.getIntArray("full"), has = tag.getIntArray("has");
        System.arraycopy(full, 0, f.full, 0, Math.min(KINDS, full.length));
        System.arraycopy(has, 0, f.has, 0, Math.min(KINDS, has.length));
        for (int k = full.length; k < KINDS; k++) {
            f.full[k] = k >= MISSILE_BOATS && !levitite() ? 0 : (RANGE[k][0] + RANGE[k][1]) / 2; // a kind newer than the save: its airfield builds it up over the days
        }
        return f;
    }
}
