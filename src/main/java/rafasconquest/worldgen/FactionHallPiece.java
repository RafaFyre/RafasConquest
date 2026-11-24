package rafasconquest.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import rafasconquest.people.CityFactions;
import rafasconquest.style.FactionHalls;

/**
 * A city faction's building where its style has no file for it ({@link FactionHalls}): a square hall sized by tier, its
 * walls taller and finer by tier, a door in the middle of its front (north unturned, east turned once) under a sign with
 * the group's name and two banners in its colour, lanterns, and the briefing room across its back: a partition with a
 * doorway, a table down the middle.
 */
public class FactionHallPiece extends StructurePiece {
    private final int group;
    private final int tier;
    private final int minX;
    private final int minZ;
    private final int floor;
    private final int turns;
    private final String name;

    public FactionHallPiece(FactionHalls.Hq hq, int minX, int minZ, int floor, int turns, String name) {
        super(ConquestWorldgen.FACTION_HALL_PIECE.get(), 0, new BoundingBox(minX, floor, minZ,
                minX + FactionHalls.side(hq.tier()) - 1, floor + FactionHalls.wallHeight(hq.tier()) + 1, minZ + FactionHalls.side(hq.tier()) - 1));
        this.group = hq.group();
        this.tier = hq.tier();
        this.minX = minX;
        this.minZ = minZ;
        this.floor = floor;
        this.turns = turns;
        this.name = name;
        setOrientation(null);
    }

    public FactionHallPiece(CompoundTag tag) {
        super(ConquestWorldgen.FACTION_HALL_PIECE.get(), tag);
        this.group = tag.getInt("group");
        this.tier = tag.getInt("tier");
        this.minX = tag.getInt("minX");
        this.minZ = tag.getInt("minZ");
        this.floor = tag.getInt("floor");
        this.turns = tag.getInt("turns");
        this.name = tag.getString("name");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("group", group);
        tag.putInt("tier", tier);
        tag.putInt("minX", minX);
        tag.putInt("minZ", minZ);
        tag.putInt("floor", floor);
        tag.putInt("turns", turns);
        tag.putString("name", name);
    }

    /** The world position of hall-local (u across the front, v back from it, y up from the floor). */
    private BlockPos at(int u, int v, int y) {
        int[] at = FactionHalls.local(minX, minZ, FactionHalls.side(tier), turns, u, v);
        return new BlockPos(at[0], floor + y, at[1]);
    }

    /** The way out of the front. */
    private Direction out() {
        return turns == 0 ? Direction.NORTH : Direction.EAST;
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
        int s = FactionHalls.side(tier);
        int h = FactionHalls.wallHeight(tier);
        BlockState wall = (tier >= 5 ? Blocks.DEEPSLATE_BRICKS : tier == 4 ? Blocks.POLISHED_ANDESITE : Blocks.STONE_BRICKS).defaultBlockState();
        BlockState pillar = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState roof = Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        int mid = s / 2;
        int partition = FactionHalls.partition(s);
        for (int u = 0; u < s; u++) {
            for (int v = 0; v < s; v++) {
                boolean edgeU = u == 0 || u == s - 1;
                boolean edgeV = v == 0 || v == s - 1;
                set(level, chunk, at(u, v, 0), edgeU || edgeV ? pillar : planks);
                for (int y = 1; y <= h; y++) {
                    BlockState state = air;
                    if (edgeU && edgeV) {
                        state = pillar;
                    } else if (edgeU || edgeV) {
                        boolean window = y == 2 && (edgeU ? v : u) % 3 == 1 && !(v == 0 && Math.abs(u - mid) <= 1);
                        state = window ? Blocks.GLASS_PANE.defaultBlockState() : wall;
                    } else if (v == partition && !(u == mid && y <= 2)) {
                        state = wall; // the briefing room's partition, its doorway in the middle
                    }
                    set(level, chunk, at(u, v, y), state);
                }
                set(level, chunk, at(u, v, h + 1), roof);
            }
        }
        Direction out = out();
        // The front door, its sign above, and a banner either side.
        set(level, chunk, at(mid, 0, 1), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, out).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(level, chunk, at(mid, 0, 2), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, out).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockPos front = at(mid, 0, 3).relative(out);
        if (chunk.isInside(front)) {
            level.setBlock(front, Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, out), 2);
            if (level.getBlockEntity(front) instanceof SignBlockEntity sign) {
                // Loaded as saved data: setText sends a block update, and a chunk being generated has no level to send it to.
                CompoundTag text = new CompoundTag();
                text.put("front_text", net.minecraft.world.level.block.entity.SignText.DIRECT_CODEC
                        .encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, signText(sign, name)).getOrThrow());
                sign.loadCustomOnly(text, level.registryAccess());
            }
        }
        BlockState banner = banner(CityFactions.ALL.get(group).dye()).setValue(HorizontalDirectionalBlock.FACING, out);
        set(level, chunk, at(mid - 2, 0, 3).relative(out), banner);
        set(level, chunk, at(mid + 2, 0, 3).relative(out), banner);
        // The briefing room's table down its middle, a lantern over it; lanterns in the hall's corners.
        for (int v = partition + 2; v < s - 2; v++) {
            set(level, chunk, at(mid, v, 1), Blocks.SPRUCE_FENCE.defaultBlockState());
            set(level, chunk, at(mid, v, 2), Blocks.SPRUCE_PRESSURE_PLATE.defaultBlockState());
        }
        BlockState lantern = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        set(level, chunk, at(mid, (partition + s) / 2, h), lantern);
        set(level, chunk, at(2, 2, h), lantern);
        set(level, chunk, at(s - 3, 2, h), lantern);
    }

    /** The name over its door, a word or two a line. */
    private static net.minecraft.world.level.block.entity.SignText signText(SignBlockEntity sign, String name) {
        net.minecraft.world.level.block.entity.SignText text = sign.getFrontText();
        String[] lines = new String[4];
        int line = 0;
        for (String word : name.split(" ")) {
            if (line < 4 && lines[line] != null && lines[line].length() + 1 + word.length() > 15) {
                line++;
            }
            if (line >= 4) {
                break;
            }
            lines[line] = lines[line] == null ? word : lines[line] + " " + word;
        }
        for (int i = 0; i < 4; i++) {
            text = text.setMessage(i, Component.literal(lines[i] == null ? "" : lines[i]));
        }
        return text;
    }

    /** The wall banner of the dye nearest a colour. */
    private static BlockState banner(int rgb) {
        DyeColor best = DyeColor.WHITE;
        int bestD = Integer.MAX_VALUE;
        for (DyeColor c : DyeColor.values()) {
            int o = c.getTextureDiffuseColor();
            int dr = (o >> 16 & 255) - (rgb >> 16 & 255);
            int dg = (o >> 8 & 255) - (rgb >> 8 & 255);
            int db = (o & 255) - (rgb & 255);
            int d = dr * dr + dg * dg + db * db;
            if (d < bestD) {
                bestD = d;
                best = c;
            }
        }
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(best.getName() + "_wall_banner"));
        return block.defaultBlockState();
    }

    private static void set(WorldGenLevel level, BoundingBox chunk, BlockPos pos, BlockState state) {
        if (chunk.isInside(pos)) {
            level.setBlock(pos, state, 2);
        }
    }
}
