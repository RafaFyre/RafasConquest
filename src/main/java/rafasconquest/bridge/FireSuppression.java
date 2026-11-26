package rafasconquest.bridge;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;

/** A ship's fire-suppression charge: puts out every fire on its body (its engines are cooled by {@code LevititeHelm}). */
final class FireSuppression {
    private FireSuppression() {
    }

    /** Puts out the fires on airship {@code c}'s body; how many. */
    static int douse(ServerLevel level, AirshipLink.Craft c) {
        if (!(SubLevelContainer.getContainer(level).getSubLevel(c.body) instanceof ServerSubLevel sub) || sub.isRemoved()) {
            return 0;
        }
        var box = sub.getPlot().getBoundingBox();
        int out = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int y = box.minY(); y <= box.maxY() + 1; y++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    pos.set(x, y, z);
                    if (level.getBlockState(pos).is(BlockTags.FIRE)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        out++;
                    }
                }
            }
        }
        if (c.last != null) {
            level.playSound(null, c.last.x, c.last.y, c.last.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 2, 0.8f);
        }
        return out;
    }
}
