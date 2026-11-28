package rafasconquest.battle;

import rafasconquest.people.Personality;

import java.util.Collection;
import java.util.UUID;

/**
 * How a levitite gunship's captain fights (the user's two kinds of HighFleet player, 2026-11-25): a {@link #VOLLEY_DANCER}
 * holds fire until every gun is laid, fires one full volley, then jinks and dodges while the guns reload; a {@link
 * #PACER} fires each gun as it bears and keeps a steady course, shooting and moving at once. The patient and calm wait
 * for their volley; the impatient, wrathful and brave don't.
 */
public enum Temperament {
    VOLLEY_DANCER, PACER;

    /** A captain's temperament by their traits; with none that decides, by {@code fallback}'s id. */
    public static Temperament of(Collection<Personality> traits, UUID fallback) {
        int lean = 0;
        for (Personality p : traits) {
            switch (p) {
                case PATIENT, CALM, DILIGENT, CRAVEN -> lean++;
                case IMPATIENT, WRATHFUL, BRAVE, ARROGANT -> lean--;
                default -> {
                }
            }
        }
        return lean > 0 ? VOLLEY_DANCER : lean < 0 ? PACER : of(fallback);
    }

    /**
     * Ship {@code ship} of card {@code card}: its card's own temperament if it names one (every Lightning a volley dancer,
     * the user's, 2026-11-27), else by its id; with neither, a pacer.
     */
    public static Temperament of(@org.jetbrains.annotations.Nullable AirCard card, @org.jetbrains.annotations.Nullable UUID ship) {
        if (card != null && card.temperament != null) {
            return card.temperament;
        }
        return ship == null ? PACER : of(ship);
    }

    /**
     * A volley dancer's dodge while it is only numbers, {across, up} blocks off its place at game tick {@code ticks}
     * (the user's, 2026-11-27): a swing whose fastest is a real one's jink (0.7 of its battle pace {@code pace}, blocks a
     * second, across the line to its foe, a 3 s cycle; up and down at its climb as its {@code accel} allows, 6 s),
     * staggered by {@code seed}. Its far copy weaves by it (client.DistantShips) and far shells strike by it
     * ({@link FieldBattle}), so the two agree.
     */
    public static double[] dodge(double ticks, int seed, double pace, AirCard card) {
        double t = (ticks + (seed & 0xFF)) / 20.0;
        double across = 0.7 * pace * 3 / (2 * Math.PI) * Math.sin(2 * Math.PI * t / 3);
        double up = Math.min(0.8 * card.climb, card.accel * 1.5) * 6 / (2 * Math.PI) * Math.sin(2 * Math.PI * t / 6);
        return new double[]{across, up};
    }

    /** A ship without a known captain: half of them each, fixed by its id. */
    public static Temperament of(UUID ship) {
        return ship != null && (rafasconquest.core.SeedHash.mix(ship.getMostSignificantBits() ^ ship.getLeastSignificantBits() * 31) & 1) == 1
                ? PACER : VOLLEY_DANCER;
    }

    /**
     * Whether a gun that is laid and loaded may open fire: a pacer's at once; a dancer's only when all {@code armed}
     * guns bearing are {@code ready}, or it has held {@code held} ticks of {@link #HOLD} (a gun that can't bear must
     * not keep the rest waiting forever).
     */
    public boolean opens(int ready, int armed, int held) {
        return this == PACER || ready >= armed || held >= HOLD;
    }

    /** Ticks a dancer holds a laid gun for the rest of its volley. */
    public static final int HOLD = 60;
    /** Ticks between the red aim warning and the shot. */
    public static final int WARNING = 10;
}
