package rafasconquest.bridge;

import dev.letitwalk.content.WalkerCoreBlockEntity;
import dev.letitwalk.walker.WalkerTracker;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** {@link WalkerLink}'s side that touches Let it Walk! and Sable; only called once both are known to be installed. */
final class Walkers {
    private Walkers() {
    }

    static WalkerLink.Walker nearest(ServerLevel level, Vec3 from, double radius) {
        WalkerLink.Walker best = null;
        double bestSq = radius * radius;
        for (ServerSubLevel sub : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            BlockPos core = WalkerTracker.coreOf(sub);
            if (core == null || !(level.getBlockEntity(core) instanceof WalkerCoreBlockEntity walker)) {
                continue;
            }
            Vec3 at = sub.logicalPose().transformPosition(Vec3.atCenterOf(core));
            if (at.distanceToSqr(from) <= bestSq) {
                bestSq = at.distanceToSqr(from);
                best = new WalkerLink.Walker(walker.walkerId(), at, walker.isAssembled());
            }
        }
        return best;
    }

    /** Sends walker {@code id} its keys this tick; false once it is gone. */
    static boolean press(ServerLevel level, UUID id, int keys) {
        WalkerCoreBlockEntity walker = WalkerCoreBlockEntity.linked(level.getServer(), id);
        if (walker == null || walker.isRemoved()) {
            return false;
        }
        walker.receiveInput(keys, level.getGameTime());
        return true;
    }
}
