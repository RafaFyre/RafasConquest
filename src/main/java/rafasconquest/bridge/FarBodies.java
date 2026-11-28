package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.net.FarShipsNet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Every Sable body not built by us (a player's own ship, airship or contraption, of any shape), seen far off as it is
 * built: its outer blocks read off its plot ({@link #shape}), each shape sent once to each player, and where every body
 * is sent a few times a second ({@link FarShipsNet}); the client draws them as it draws our ships ({@code
 * client.DistantShips}). Ours (lane and battle ships, turrets, racks, missiles, jets, gates) carry a tag of ours and are
 * drawn from their cards as before.
 * <p>
 * A body is read only while some player is far enough off to need its far copy ({@link #far}), one body at a time, a
 * few thousand blocks a tick ({@link #BUDGET}), so even a huge ship costs a fraction of a millisecond a tick; read again
 * when its box changes (built on, broken off) and else every {@link #RECAPTURE} ticks.
 */
final class FarBodies {
    /** Ticks between feeds; how long a shape stands before it is read again, its box unchanged; how far (flat) a body is sent. */
    static final int EVERY = 5, RECAPTURE = 600;
    static final double RANGE = 8192;
    /**
     * A body this share of a player's sync range off (the view distance, both theirs and the server's, within which
     * Sable sends them the real one) or more is fed to them: a little inside it, so its shape has come by the time Sable
     * lets it go.
     */
    static final double FED_PAST = 0.75;
    /** Blocks read a tick (about half a millisecond); a box past this volume is never read. */
    static final int BUDGET = 12_000;
    private static final long MOST_VOLUME = 2_000_000;
    /** At most this many new shapes go to a player a feed: a big one is half a megabyte. */
    private static final int SHAPES_SENT = 2;

    /** A body's shape: its hash, its blocks (x, y, z triples; state ids), its plot box as read, and the game time it was read. */
    record Shape(long hash, short[] xyz, int[] states, Box box, long readAt) {
    }

    /** A plot box, to tell when a body's blocks reach further (or less far) than when it was read. */
    record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        static Box of(BoundingBox3ic b) {
            return new Box(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
        }

        long volume() {
            return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        }
    }

    private static final Map<UUID, Shape> SHAPES = new HashMap<>();
    private static final Map<ServerPlayer, Set<Long>> SENT = new WeakHashMap<>();
    /** The one read under way (null: none), carried on a {@link #BUDGET} each tick. */
    private static Read reading;

    private FarBodies() {
    }

    static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (reading != null && reading.step(level)) {
            if (reading.shape != null) {
                SHAPES.put(reading.id, reading.shape);
            } else if (reading.done == reading.ids.length) { // read through, nothing to see: kept so it isn't read again and again
                SHAPES.put(reading.id, new Shape(0, new short[0], new int[0], reading.box, reading.startedAt));
            }
            reading = null;
        }
        if (now % EVERY != 0 || level.players().isEmpty()) {
            return;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        List<ServerPlayer> players = level.players();
        double[] fedPast = new double[players.size()];
        int server = level.getServer().getPlayerList().getViewDistance();
        for (int i = 0; i < fedPast.length; i++) {
            fedPast[i] = Math.min(players.get(i).requestedViewDistance(), server) * 16.0 * FED_PAST;
        }
        List<double[]> rows = new ArrayList<>();
        List<Shape> shapes = new ArrayList<>();
        Set<UUID> alive = new HashSet<>();
        ServerSubLevel next = null;
        int nextRank = 0;
        for (var each : container.getAllSubLevels()) {
            if (!(each instanceof ServerSubLevel sub) || sub.isRemoved() || ours(sub.getUserDataTag())) {
                continue;
            }
            UUID id = sub.getUniqueId();
            alive.add(id);
            BoundingBox3ic b = sub.getPlot().getBoundingBox();
            Pose3dc pose = sub.logicalPose();
            // Its middle column's foot, as its shape's blocks are laid about it (x and z centred on the column).
            Vector3d foot = pose.transformPosition(new Vector3d(middle(b.minX(), b.maxX()) + 0.5, b.minY(), middle(b.minZ(), b.maxZ()) + 0.5));
            if (!far(players, fedPast, foot.x, foot.z)) {
                continue; // every player near it sees the real one, or is too far for any: neither read nor fed
            }
            Shape s = SHAPES.get(id);
            Box box = Box.of(b);
            int rank = reading == null ? due(s, box, now) : 0;
            if (rank > nextRank && loaded(level, box)) { // not one it can't read yet: it would hold up every other
                next = sub;
                nextRank = rank;
            }
            if (s == null || s.states.length == 0) {
                continue; // not read yet (drawn far once it is), or nothing of it to see
            }
            Quaterniond q = new Quaterniond(pose.orientation());
            RigidBodyHandle body = RigidBodyHandle.of(sub);
            Vector3d v = body != null && body.isValid() ? body.getLinearVelocity(new Vector3d()) : new Vector3d();
            rows.add(new double[]{Double.longBitsToDouble(id.getMostSignificantBits()), Double.longBitsToDouble(id.getLeastSignificantBits()),
                    Double.longBitsToDouble(s.hash), foot.x, foot.y, foot.z, q.x, q.y, q.z, q.w, v.x, v.y, v.z, 0});
            shapes.add(s);
        }
        SHAPES.keySet().retainAll(alive);
        if (next != null) {
            reading = Read.start(level, next);
        }
        for (int pi = 0; pi < players.size(); pi++) {
            ServerPlayer p = players.get(pi);
            Set<Long> sent = SENT.computeIfAbsent(p, k -> new HashSet<>());
            List<double[]> mine = new ArrayList<>();
            int sending = 0;
            for (int i = 0; i < rows.size() && mine.size() < FarShipsNet.MOST_BODIES; i++) {
                double[] r = rows.get(i);
                double d = Math.hypot(r[3] - p.getX(), r[5] - p.getZ());
                if (d > RANGE || d < fedPast[pi]) {
                    continue; // out of sight, or Sable sends them the real one
                }
                Shape s = shapes.get(i);
                if (!sent.contains(s.hash)) {
                    if (sending >= SHAPES_SENT) {
                        continue; // its shape goes in a later feed; till then it isn't drawn far
                    }
                    sending++;
                    sent.add(s.hash);
                    FarShipsNet.shape(p, new FarShipsNet.ShipShape(s.hash, s.xyz, s.states));
                }
                mine.add(r);
            }
            double[] flat = new double[mine.size() * FarShipsNet.FarFeed.ROW];
            for (int i = 0; i < mine.size(); i++) {
                System.arraycopy(mine.get(i), 0, flat, i * FarShipsNet.FarFeed.ROW, FarShipsNet.FarFeed.ROW);
            }
            FarShipsNet.feed(p, new FarShipsNet.FarFeed(flat)); // sent even when empty: the client forgets those gone
        }
    }

    /** Whether some player is between {@code fedPast} (theirs) and {@link #RANGE} of (x, z), flat: one who needs its far copy. */
    private static boolean far(List<ServerPlayer> players, double[] fedPast, double x, double z) {
        for (int i = 0; i < fedPast.length; i++) {
            double d = Math.hypot(x - players.get(i).getX(), z - players.get(i).getZ());
            if (d >= fedPast[i] && d <= RANGE) {
                return true;
            }
        }
        return false;
    }

    /**
     * How soon a body with shape {@code s} (null: never read), its box now {@code box}, should be read: 3 never read,
     * 2 its box changed, 1 older than {@link #RECAPTURE} ticks, 0 not due; never a box too big to read.
     */
    static int due(Shape s, Box box, long now) {
        if (box.volume() > MOST_VOLUME || box.volume() <= 0) {
            return 0;
        }
        return s == null ? 3 : !s.box.equals(box) ? 2 : now - s.readAt >= RECAPTURE ? 1 : 0;
    }

    /** Whether a body's tag holds a key of ours (every body we build is tagged with one). */
    static boolean ours(CompoundTag tag) {
        if (tag == null) {
            return false;
        }
        for (String key : tag.getAllKeys()) {
            if (key.regionMatches(true, 0, "rafasconquest", 0, "rafasconquest".length())) {
                return true;
            }
        }
        return false;
    }

    /** A box's middle column from {@code min} to {@code max}: the one its shape's x (or z) 0 is. */
    static int middle(int min, int max) {
        return min + (max - min + 1) / 2;
    }

    /**
     * A body's blocks being read off its plot, {@link #BUDGET} a tick, x fastest then z then y. Given up (no shape) if the
     * body goes, its box changes, or a chunk of its plot unloads: reading one would load it (Sable's chunk-load freezes).
     */
    private static final class Read {
        final ServerSubLevel sub;
        final UUID id;
        final Box box;
        final int w, h, d;
        final int[] ids;
        final boolean[] opaque;
        final long startedAt;
        int done;
        Shape shape;

        private Read(ServerSubLevel sub, Box box, long now) {
            this.sub = sub;
            this.id = sub.getUniqueId();
            this.box = box;
            this.w = box.maxX - box.minX + 1;
            this.h = box.maxY - box.minY + 1;
            this.d = box.maxZ - box.minZ + 1;
            this.ids = new int[w * h * d];
            this.opaque = new boolean[ids.length];
            this.startedAt = now;
        }

        static Read start(ServerLevel level, ServerSubLevel sub) {
            return new Read(sub, Box.of(sub.getPlot().getBoundingBox()), level.getGameTime());
        }

        /** Reads its next {@link #BUDGET} blocks; true once finished or given up. */
        boolean step(ServerLevel level) {
            if (sub.isRemoved() || !box.equals(Box.of(sub.getPlot().getBoundingBox())) || !loaded(level, box)) {
                return true;
            }
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            int end = Math.min(ids.length, done + BUDGET);
            for (int i = done; i < end; i++) {
                int x = i % w, z = i / w % d, y = i / (w * d);
                BlockState s = level.getBlockState(at.set(box.minX + x, box.minY + y, box.minZ + z));
                ids[i] = s.isAir() || s.liquid() ? -1 : Block.getId(s);
                opaque[i] = ids[i] >= 0 && s.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            }
            done = end;
            if (done < ids.length) {
                return false;
            }
            shape = shape(w, h, d, ids, opaque, middle(0, w - 1), middle(0, d - 1), box, startedAt);
            return true;
        }
    }

    /** Whether every chunk of a plot box is loaded (so reading it loads none). */
    private static boolean loaded(ServerLevel level, Box box) {
        for (int cx = box.minX >> 4; cx <= box.maxX >> 4; cx++) {
            for (int cz = box.minZ >> 4; cz <= box.maxZ >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * The shape of a {@code w} × {@code h} × {@code d} box of blocks ({@code ids}, x fastest then z then y; -1 for none):
     * its blocks with a face not hidden by an opaque neighbour, x and z off column ({@code mx}, {@code mz}), y off the
     * box's foot, at most {@link FarShipsNet#MOST_PARTS} of them (the lowest first); null with none. Its hash is of all of them.
     */
    static Shape shape(int w, int h, int d, int[] ids, boolean[] opaque, int mx, int mz, Box box, long now) {
        int n = 0;
        short[] xyz = new short[Math.min(ids.length, FarShipsNet.MOST_PARTS) * 3];
        int[] states = new int[xyz.length / 3];
        long hash = 1125899906842597L ^ ((long) w << 40 | (long) h << 20 | d);
        for (int y = 0; y < h; y++) {
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    int i = (y * d + z) * w + x;
                    if (ids[i] < 0 || hidden(w, h, d, opaque, x, y, z)) {
                        continue;
                    }
                    hash = (hash ^ ((long) i << 24 | ids[i] & 0xFFFFFFL)) * 0x100000001B3L;
                    if (n < states.length) {
                        xyz[n * 3] = (short) (x - mx);
                        xyz[n * 3 + 1] = (short) y;
                        xyz[n * 3 + 2] = (short) (z - mz);
                        states[n++] = ids[i];
                    }
                }
            }
        }
        if (n == 0) {
            return null;
        }
        return new Shape(hash, java.util.Arrays.copyOf(xyz, n * 3), java.util.Arrays.copyOf(states, n), box, now);
    }

    /** Whether all six neighbours of (x, y, z) in the box are opaque blocks: nothing of it can be seen. */
    private static boolean hidden(int w, int h, int d, boolean[] opaque, int x, int y, int z) {
        return x > 0 && x < w - 1 && y > 0 && y < h - 1 && z > 0 && z < d - 1
                && opaque[(y * d + z) * w + x - 1] && opaque[(y * d + z) * w + x + 1]
                && opaque[((y - 1) * d + z) * w + x] && opaque[((y + 1) * d + z) * w + x]
                && opaque[(y * d + z - 1) * w + x] && opaque[(y * d + z + 1) * w + x];
    }
}
