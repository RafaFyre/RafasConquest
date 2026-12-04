package rafasconquest.bridge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rafasconquest.RafasConquest;
import rafasconquest.net.LevititeNet;

import java.util.HashMap;
import java.util.Map;

/**
 * The Levitite age's effects (the user's, 2026-12-02: every Levitite particle on the GPU): blasts, smoke, fire, missile
 * exhaust, flares, sparks, jet tails, named here in place of vanilla particles and sent once a tick, one message a player
 * near any of them; clients draw them as GPU puffs ({@code client.FarSmoke#effects}).
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class LevititeFx {
    /** What an effect is; {@code size} scales it (a blast's radius). */
    public static final int BLAST = 0, SMOKE = 1, FIRE = 2, EXHAUST = 3, FLARE = 4, SPARKS = 5, JET_TAIL = 6;
    private static final int WIDTH = 5;

    /** This tick's effects, per level: {kind x y z size} each. */
    private static final Map<ServerLevel, float[]> rows = new HashMap<>();
    private static final Map<ServerLevel, Integer> counts = new HashMap<>();

    private LevititeFx() {
    }

    /** Effect {@code kind} at (x, y, z), {@code size} its scale. */
    public static void add(ServerLevel level, int kind, double x, double y, double z, float size) {
        int n = counts.getOrDefault(level, 0);
        float[] r = rows.computeIfAbsent(level, l -> new float[WIDTH * 256]);
        if ((n + 1) * WIDTH > r.length) {
            r = java.util.Arrays.copyOf(r, r.length * 2);
            rows.put(level, r);
        }
        int at = n * WIDTH;
        r[at] = kind;
        r[at + 1] = (float) x;
        r[at + 2] = (float) y;
        r[at + 3] = (float) z;
        r[at + 4] = size;
        counts.put(level, n + 1);
    }

    @SubscribeEvent
    public static void onTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Integer n = counts.remove(level);
        if (n == null || n == 0) {
            return;
        }
        float[] all = java.util.Arrays.copyOf(rows.get(level), n * WIDTH);
        LevititeNet.Effects msg = new LevititeNet.Effects(all);
        for (ServerPlayer p : level.players()) {
            for (int k = 0; k < all.length; k += WIDTH) {
                if (p.distanceToSqr(all[k + 1], all[k + 2], all[k + 3]) < AutoRounds.FAR * AutoRounds.FAR) {
                    LevititeNet.effects(p, msg);
                    break;
                }
            }
        }
    }
}
