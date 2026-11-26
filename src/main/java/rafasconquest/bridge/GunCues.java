package rafasconquest.bridge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import rafasconquest.net.LevititeNet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What players near an air fight are shown of each ship's guns, HighFleet-style: over each ship how loaded its guns are
 * and their calibre, and a red beam along each gun about to fire ({@code Temperament.WARNING} ticks before it does).
 */
final class GunCues {
    /** Ticks between sendings, and how near (blocks) a player must be to some ship to be sent them. */
    private static final int EVERY = 4;
    private static final double REACH = 600;

    private GunCues() {
    }

    /** Gun {@code g} just fired: every player within earshot is told, to hear its calibre near or its rumble late. */
    static void fired(ServerLevel level, BigGuns.Gun g) {
        Vec3 at = SableLink.outOfPlot(level, Vec3.atCenterOf(g.mount).add(0, 2, 0));
        LevititeNet.GunFired shot = new LevititeNet.GunFired((float) at.x, (float) at.y, (float) at.z, g.calibre.ordinal());
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) < EARSHOT * EARSHOT) {
                LevititeNet.gunFired(p, shot);
            }
        }
    }

    /** How far (blocks) a gunshot carries. */
    private static final double EARSHOT = 1500;

    static void tick(ServerLevel level) {
        if (level.getGameTime() % EVERY != 0 || BigGuns.guns.isEmpty()) {
            return;
        }
        List<Float> beams = new ArrayList<>();
        Map<UUID, double[]> ships = new HashMap<>(); // x, y, z sums, guns, top calibre
        for (BigGuns.Gun g : BigGuns.guns.values()) {
            if (!level.isLoaded(g.mount)) {
                continue;
            }
            Vec3 muzzle = SableLink.outOfPlot(level, Vec3.atCenterOf(g.mount).add(0, 2, 0));
            double[] s = ships.computeIfAbsent(g.ship, k -> new double[5]);
            s[0] += muzzle.x;
            s[1] += muzzle.y;
            s[2] += muzzle.z;
            s[3]++;
            s[4] = Math.max(s[4], g.calibre.ordinal());
            if (g.aim > 0 && g.mark != null) {
                for (double v : new double[]{muzzle.x, muzzle.y, muzzle.z, g.mark.x, g.mark.y, g.mark.z}) {
                    beams.add((float) v);
                }
            }
        }
        float[] shipRows = new float[ships.size() * 5];
        int i = 0;
        for (Map.Entry<UUID, double[]> e : ships.entrySet()) {
            double[] s = e.getValue();
            int[] loaded = BigGuns.loaded(e.getKey());
            shipRows[i++] = (float) (s[0] / s[3]);
            shipRows[i++] = (float) (s[1] / s[3] + 4);
            shipRows[i++] = (float) (s[2] / s[3]);
            shipRows[i++] = loaded[1] == 0 ? 0 : loaded[0] / (float) loaded[1];
            shipRows[i++] = (float) s[4];
        }
        float[] beamRows = new float[beams.size()];
        for (int k = 0; k < beamRows.length; k++) {
            beamRows[k] = beams.get(k);
        }
        LevititeNet.GunCues cues = new LevititeNet.GunCues(shipRows, beamRows);
        for (ServerPlayer p : level.players()) {
            for (int k = 0; k < shipRows.length; k += 5) {
                if (p.distanceToSqr(shipRows[k], shipRows[k + 1], shipRows[k + 2]) < REACH * REACH) {
                    LevititeNet.gunCues(p, cues);
                    break;
                }
            }
        }
    }
}
