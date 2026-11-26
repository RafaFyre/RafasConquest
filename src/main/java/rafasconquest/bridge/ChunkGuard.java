package rafasconquest.bridge;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import rafasconquest.RafasConquest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Sable loads, on the server thread and one by one, every chunk a force-loaded body touches that isn't ticking
 * (PhysicsChunkTicketManager.inhabitChunk): a body flying out of the loaded land drags chunk loading after it (the
 * user's, 2026-11-26: 25–65 s stalls, 890 chunks leaked). Each tick, a body about to touch such a chunk is logged once
 * by name, and one with no name (a piece broken off a hull) is taken away: no wreckage is worth a chunk load.
 */
final class ChunkGuard {
    /** Blocks short of an unloaded chunk at which a body is caught (it can cover this in a tick or two). */
    private static final double MARGIN = 12;
    private static final Set<UUID> told = new HashSet<>();

    private ChunkGuard() {
    }

    static void tick(ServerLevel level) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        List<ServerSubLevel> wreckage = new ArrayList<>();
        for (var each : container.getAllSubLevels()) {
            if (!(each instanceof ServerSubLevel sub) || sub.isRemoved() || loaded(level, sub)) {
                continue;
            }
            String name = sub.getName();
            if (told.add(sub.getUniqueId())) {
                var at = sub.logicalPose().position();
                RafasConquest.LOGGER.info("[chunks] {} reaches unloaded chunks at {} {} {}{}", name, (int) at.x(), (int) at.y(), (int) at.z(),
                        name == null ? ": wreckage, taken away" : "");
            }
            if (name == null) {
                wreckage.add(sub);
            }
        }
        wreckage.forEach(s -> container.removeSubLevel(s, SubLevelRemovalReason.REMOVED));
    }

    /** Whether every chunk within {@link #MARGIN} of {@code sub}'s bounds is ticking (Sable loads none for it). */
    private static boolean loaded(ServerLevel level, ServerSubLevel sub) {
        var b = sub.boundingBox();
        int x0 = Mth.floor(b.minX() - MARGIN) >> 4, x1 = Mth.floor(b.maxX() + MARGIN) >> 4;
        int z0 = Mth.floor(b.minZ() - MARGIN) >> 4, z1 = Mth.floor(b.maxZ() + MARGIN) >> 4;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (!PhysicsChunkTicketManager.isChunkLoadedEnough(level, x, z)) {
                    return false;
                }
            }
        }
        return true;
    }
}
