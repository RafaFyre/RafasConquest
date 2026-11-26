package rafasconquest.battle;

/**
 * A ship seen from its side, for the helm's corner monitors (HighFleet's cut-aways): one cell per block along its length
 * and up its height, each the kind of block that matters most across its beam there and how many blocks the column
 * has. Comparing a ship's cells with its first ones shows its damage: a thinner column yellow, an emptied one red.
 * Pure, so it can be tested.
 */
public final class Silhouette {
    /** Cell kinds, most important first wins: a magazine (guns' charges and shells), a levitite core, armour, any hull. */
    public static final int EMPTY = 0, HULL = 1, CORE = 2, MAGAZINE = 3, ARMOUR = 4;
    /** The largest silhouette sent: longer or taller ships are cut to this. */
    public static final int MAX_LENGTH = 128, MAX_HEIGHT = 48;

    private Silhouette() {
    }

    /** How a cell's kind ranks: a magazine shows over anything, then a core, armour, hull. */
    static int rank(int kind) {
        return switch (kind) {
            case MAGAZINE -> 4;
            case CORE -> 3;
            case ARMOUR -> 2;
            case HULL -> 1;
            default -> 0;
        };
    }

    /** A cell: its kind (high four bits) and its block count, up to 15 (low four). */
    public static byte cell(int kind, int count) {
        return (byte) (kind << 4 | Math.min(15, count));
    }

    public static int kind(byte cell) {
        return (cell >> 4) & 0xF;
    }

    public static int count(byte cell) {
        return cell & 0xF;
    }

    /** Adds a block of {@code kind} to {@code cells[i]}. */
    public static void add(byte[] cells, int i, int kind) {
        int k = kind(cells[i]);
        cells[i] = cell(rank(kind) > rank(k) ? kind : k, count(cells[i]) + 1);
    }

    /** Damage at a cell, against how it was: 0 whole, 1 thinned (yellow), 2 gone (red). */
    public static int damage(byte was, byte now) {
        if (count(was) == 0) {
            return 0;
        }
        return count(now) == 0 ? 2 : count(now) < count(was) ? 1 : 0;
    }
}
