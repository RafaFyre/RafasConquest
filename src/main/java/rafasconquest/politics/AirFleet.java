package rafasconquest.politics;

import net.minecraft.nbt.CompoundTag;

import java.util.Random;

/**
 * An airfield's air fleet: its craft of each kind, the full number it was raised with and those it has now. A city's
 * airfield raises one at random: 1–3 large, 3–5 medium and 3–7 light airships (so 7–15 airships), and 4–24 fighters,
 * and 2–8 bombers, neither counted among its airships. Craft lost are rebuilt over the days.
 */
public final class AirFleet {
    public static final int LARGE = 0, MEDIUM = 1, LIGHT = 2, FIGHTERS = 3, BOMBERS = 4, KINDS = 5;
    /** Each kind's fewest and most, as raised. */
    static final int[][] RANGE = {{1, 3}, {3, 5}, {3, 7}, {4, 24}, {2, 8}};
    /** Craft of each kind rebuilt a day, until full. shortcut: a guess, to be tuned (or costed once the economy is in). */
    static final int[] REBUILT_A_DAY = {1, 1, 1, 2, 1};

    public final int[] full = new int[KINDS];
    public final int[] has = new int[KINDS];

    /** A new airfield's air fleet, at full strength. */
    public static AirFleet raise(Random random) {
        AirFleet f = new AirFleet();
        for (int k = 0; k < KINDS; k++) {
            f.full[k] = f.has[k] = RANGE[k][0] + random.nextInt(RANGE[k][1] - RANGE[k][0] + 1);
        }
        return f;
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
        return airships() + fighters() + bombers() == 0;
    }

    /** A day's rebuilding, up to full. */
    public void rebuild() {
        for (int k = 0; k < KINDS; k++) {
            has[k] = Math.min(full[k], has[k] + REBUILT_A_DAY[k]);
        }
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
            f.full[k] = (RANGE[k][0] + RANGE[k][1]) / 2; // a kind newer than the save: its airfield builds it up over the days
        }
        return f;
    }
}
