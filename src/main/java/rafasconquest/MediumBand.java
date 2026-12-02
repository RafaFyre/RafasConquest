package rafasconquest;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Medium Band (the user's, 2026-11-28; widened 2000 → 4000 and made the player's own 2026-12-02): within this many
 * blocks (across) of a player a battle's ships are drawn as their sprites and their guns fire real shells; past it they
 * are only numbers. Each player sets theirs in the Settings window (kept in rafasconquest-client.toml); their client
 * tells the server on joining and on each change.
 */
public final class MediumBand {
    public static final int DEFAULT = 4000, MIN = 1000, MAX = 10_000, STEP = 500;

    public static final ModConfigSpec CLIENT_SPEC;
    private static final ModConfigSpec.IntValue BLOCKS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        BLOCKS = b.comment("The Medium Band (blocks): out to this, a battle's ships are drawn and fire real shells.")
                .defineInRange("mediumBand", DEFAULT, MIN, MAX);
        CLIENT_SPEC = b.build();
    }

    /** Each player's, as their client last told it. */
    private static final Map<UUID, Integer> PLAYERS = new ConcurrentHashMap<>();

    private MediumBand() {
    }

    /** This client's own. */
    public static int mine() {
        return CLIENT_SPEC.isLoaded() ? BLOCKS.get() : DEFAULT;
    }

    /** Sets this client's own (the caller tells the server). */
    public static void setMine(int blocks) {
        BLOCKS.set(clamp(blocks));
        BLOCKS.save();
    }

    /** Player {@code p}'s, on the server. */
    public static int of(ServerPlayer p) {
        return PLAYERS.getOrDefault(p.getUUID(), DEFAULT);
    }

    /** The widest any player in {@code level} has. */
    public static int widest(net.minecraft.server.level.ServerLevel level) {
        return level.players().stream().mapToInt(MediumBand::of).max().orElse(DEFAULT);
    }

    /** What player {@code p}'s client told the server. */
    public static void told(ServerPlayer p, int blocks) {
        PLAYERS.put(p.getUUID(), clamp(blocks));
    }

    static int clamp(int blocks) {
        return Math.max(MIN, Math.min(MAX, blocks));
    }
}
