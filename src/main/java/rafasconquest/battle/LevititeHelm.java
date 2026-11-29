package rafasconquest.battle;

/**
 * A player flying a levitite gunship from its helm, without Minecraft (HighFleet-style, kept level): the keys held,
 * as {@link #FORWARD}… bits, give the velocity and turn it wants; its card's {@link AirCard#accel} carries it there
 * ({@link AirHelm#steer}). The {@link Engine}'s afterburner is fast but overheats and cuts the engines for a while; a
 * fire-suppression charge cools them at once.
 */
public final class LevititeHelm {
    public static final int FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, UP = 16, DOWN = 32, BURNER = 64, SUPPRESS = 128;
    /** Once a press: a heat-seeking missile (G), flares (F), an anti-air missile (C). */
    public static final int MISSILE = 256, FLARE = 512, AA = 1024;
    /** Levitite Captain Mode: A/D slide the ship to its left and right (Q/E turn it, as LEFT/RIGHT), and once a press, leave the helm. */
    public static final int SLIDE_LEFT = 2048, SLIDE_RIGHT = 4096, LEAVE = 8192;
    /** The keys acted on once a press, not held. */
    public static final int PRESSES = SUPPRESS | MISSILE | FLARE | AA | LEAVE;
    /** The afterburner's speed and acceleration, times the card's. */
    public static final double BURNER_SPEED = 1.6, BURNER_ACCEL = 1.5;
    /** Backing up is slower than going ahead. */
    public static final double ASTERN = 0.5;
    /** Heat a second with the afterburner on, and cooling a second without; at 1 the engines cut out for {@link #CUTOFF} s. */
    public static final double HEAT_UP = 0.22, COOL = 0.1, CUTOFF = 6;
    /** Fire-suppression charges a ship carries into a fight. */
    public static final int CHARGES = 3;

    private LevititeHelm() {
    }

    /** A ship's engines: their heat (0 to 1), seconds left cut out, and fire-suppression charges left. */
    public static final class Engine {
        public double heat;
        public double cutoff;
        public int charges = CHARGES;

        /** One step of {@code dt} seconds with the afterburner held or not. */
        public void tick(double dt, boolean burner) {
            if (cutoff > 0) {
                cutoff = Math.max(0, cutoff - dt);
                heat = Math.max(0, heat - COOL * dt);
                return;
            }
            heat = burner ? heat + HEAT_UP * dt : Math.max(0, heat - COOL * dt);
            if (heat >= 1) {
                heat = 1;
                cutoff = CUTOFF; // overheated: the engines shut off
            }
        }

        public boolean running() {
            return cutoff <= 0;
        }

        /** Whether the afterburner is lit: held, and the engines running. */
        public boolean burning(int keys) {
            return running() && (keys & BURNER) != 0;
        }

        /** Spends a charge to cool the engines (and put out fires); false with none left. */
        public boolean suppress() {
            if (charges <= 0) {
                return false;
            }
            charges--;
            heat = 0;
            cutoff = 0;
            return true;
        }
    }

    /**
     * What the helm wants: {vx, vy, vz, turn}, blocks a second and radians a second (+ turns its bow from +z toward +x,
     * to the left), for a ship of {@code card} whose bow points along yaw {@code yaw} (bow (sin yaw, 0, cos yaw)).
     * With its engines cut out it can only drift: it wants no velocity and no turn (its momentum still carries it).
     */
    public static double[] want(AirCard card, double yaw, int keys, Engine engine) {
        if (!engine.running()) {
            return new double[]{0, 0, 0, 0};
        }
        double speed = card.speed * (engine.burning(keys) ? BURNER_SPEED : 1);
        double ahead = ((keys & FORWARD) != 0 ? 1 : 0) - ((keys & BACK) != 0 ? ASTERN : 0);
        double up = ((keys & UP) != 0 ? 1 : 0) - ((keys & DOWN) != 0 ? 1 : 0);
        double turn = (((keys & LEFT) != 0 ? 1 : 0) - ((keys & RIGHT) != 0 ? 1 : 0)) * Math.toRadians(card.turn);
        double side = ((keys & SLIDE_LEFT) != 0 ? 1 : 0) - ((keys & SLIDE_RIGHT) != 0 ? 1 : 0); // its left: (cos yaw, -sin yaw)
        return new double[]{(Math.sin(yaw) * ahead + Math.cos(yaw) * side) * speed, up * card.climb,
                (Math.cos(yaw) * ahead - Math.sin(yaw) * side) * speed, turn};
    }

    /** The acceleration the helm has: the card's, more with the afterburner lit. */
    public static double accel(AirCard card, int keys, Engine engine) {
        return card.accel * (engine.burning(keys) ? BURNER_ACCEL : 1);
    }
}
