package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A Dock Block's docking box: its near corner as an offset from the block (x y z), then its size (x y z). Kept with the
 * block and sent to clients, which outline it ({@link rafasconquest.client.DockRenderer}).
 */
public class DockBlockEntity extends BlockEntity {
    /** Offsets reach this far from the block; sizes are 1 to {@link #MAX_SIZE}. */
    public static final int MAX_OFFSET = 64;
    public static final int MAX_SIZE = 128;

    /** Dock blocks loaded on the server, which ships pick their mooring from. */
    // shortcut: only loaded docks are found, so a dock in an unloaded chunk sits empty; fine while ships sail only near players
    public static final Set<DockBlockEntity> LOADED = ConcurrentHashMap.newKeySet();

    /** Beside the block, room for a medium ship lying along z. */
    private int[] box = {1, -3, -12, 9, 8, 25};

    public DockBlockEntity(BlockPos pos, BlockState state) {
        super(ConquestContent.DOCK_ENTITY.get(), pos, state);
    }

    public boolean sky() {
        return getBlockState().getBlock() instanceof DockBlock dock && dock.sky;
    }

    public int[] box() {
        return box.clone();
    }

    /** Sets the box, kept within bounds, and sends it to clients. */
    public void setBox(int[] box) {
        this.box = clamp(box);
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /** The box as world block corners: {minX, minY, minZ, maxX, maxY, maxZ}, max exclusive. */
    public int[] corners() {
        BlockPos p = worldPosition;
        return new int[]{p.getX() + box[0], p.getY() + box[1], p.getZ() + box[2],
                p.getX() + box[0] + box[3], p.getY() + box[1] + box[4], p.getZ() + box[2] + box[5]};
    }

    static int[] clamp(int[] box) {
        int[] out = new int[6];
        for (int i = 0; i < 6; i++) {
            int v = box != null && box.length == 6 ? box[i] : 1;
            out[i] = i < 3 ? Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, v)) : Math.max(1, Math.min(MAX_SIZE, v));
        }
        return out;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            LOADED.add(this);
        }
    }

    @Override
    public void setRemoved() {
        LOADED.remove(this);
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        LOADED.remove(this);
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putIntArray("box", box);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("box")) {
            box = clamp(tag.getIntArray("box"));
        }
    }

    @Override
    public CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
