package rafasconquest.bridge;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rafasconquest.RafasConquest;
import rafasconquest.core.SeaLanes;
import rafasconquest.core.Swell;
import rafasconquest.map.BaseMap;
import rafasconquest.style.ShipHulls;
import rafasconquest.worldgen.ConquestRuntime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Real ships on the sea lanes: where a lane's ship ({@link SeaLanes}) comes within a player's view distance, its hull
 * ({@link ShipHulls}) is built on the water and made a Sable sub-level, which is then steered every tick to where the
 * lane says the ship is. When no player is near any more it is taken away again; far ships are only drawn by clients.
 * Sable has no buoyancy, so the steering holds the ship at its waterline too. Only {@link SableLink} calls this.
 */
final class SableShips {
    private static final String TAG = RafasConquest.MOD_ID + ":ship";
    /** Ships are taken away this much further out than they are built, so one at the edge isn't built over and over. */
    private static final double KEEP_PAST = 32;
    /** Further than this from where it should be (it was unloaded, or knocked away), a ship is moved there at once. */
    private static final double SNAP = 40;
    /** How hard a ship is pulled back onto its lane and turned to its heading, per second. */
    private static final double PULL = 2;
    static final double TURN = 3;
    /** The pull back to the lane is at most this many blocks a second, so steering clear can win over it. */
    private static final double MAX_PULL = 4;
    /** Blocks a second to steer clear of another ship or of land. */
    private static final double AVOID = 5;

    /** The ships sailing now, by lane ship id; found again from Sable's sub-levels every second. */
    private static final Map<String, ServerSubLevel> live = new HashMap<>();
    /** Each ship's float on the swell, kept as long as its Sable body is. */
    private static final Map<ServerSubLevel, Swell.Ride> rides = new WeakHashMap<>();

    private SableShips() {
    }

    static void tick(ServerLevel level) {
        BaseMap map = ConquestRuntime.map();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (map == null || container == null) {
            return;
        }
        long time = level.getGameTime();
        boolean look = time % 20 == 0;
        if (look) {
            Map<String, ServerSubLevel> steered = new HashMap<>(live);
            live.clear();
            List<ServerSubLevel> twice = new ArrayList<>();
            for (ServerSubLevel sub : container.getAllSubLevels()) {
                CompoundTag tag = sub.getUserDataTag();
                if (tag == null || !tag.contains(TAG) || sub.isRemoved()) {
                    continue;
                }
                ServerSubLevel first = live.putIfAbsent(tag.getString(TAG), sub);
                if (first != null) {
                    // A second ship for one lane ship (Sable brought back one we'd rebuilt): keep the one being steered, so the
                    // ship in view stays and the stale one goes, not the other way round.
                    boolean keepNew = steered.get(tag.getString(TAG)) == sub;
                    if (keepNew) {
                        live.put(tag.getString(TAG), sub);
                    }
                    twice.add(keepNew ? first : sub);
                }
            }
            twice.forEach(sub -> container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED));
            if (!twice.isEmpty()) {
                RafasConquest.LOGGER.warn("[ships] took away {} lane ships built twice", twice.size());
            }
        }
        double range = level.getServer().getPlayerList().getViewDistance() * 16.0;
        Map<String, ServerSubLevel> unclaimed = look ? new HashMap<>(live) : Map.of();
        for (SeaLanes.Ship laneShip : SeaLanes.at(map.roads().shipping(), time)) {
            SeaLanes.Ship ship = atPier(laneShip);
            ServerSubLevel sub = live.get(ship.id());
            if (look) {
                unclaimed.remove(ship.id());
            }
            double nearest = nearestPlayer(level, ship);
            if (sub == null || sub.isRemoved()) {
                if (look && nearest <= range) {
                    build(level, ship);
                }
            } else if (nearest > range + KEEP_PAST) {
                remove(container, sub, ship.id());
            } else {
                steer(sub, ship, time);
            }
        }
        // Ships of lanes that are gone (another world map) sail no more.
        unclaimed.forEach((id, sub) -> remove(container, sub, id));
    }

    /**
     * Ships moored alongside a pier instead of in the harbour mouth while moored, by lane ship id: {x, z, dirX, dirZ}
     * ({@link Escorts}). Only the server's ship moves there.
     * shortcut: the client's far boxes and sprites still show it in the harbour mouth; fine while it is that near a player
     */
    static final Map<String, double[]> PIER = new java.util.concurrent.ConcurrentHashMap<>();

    static SeaLanes.Ship atPier(SeaLanes.Ship ship) {
        if (ship.lane() != null || ship.vx() != 0 || ship.vz() != 0) {
            DOCKED.remove(ship.id());
            return ship;
        }
        double[] p = PIER.get(ship.id());
        if (p == null) {
            p = dock(ship);
        }
        if (p == null) {
            return ship;
        }
        return new SeaLanes.Ship(ship.id(), p[0], p[1], p[2], p[3], 0, 0, ship.warship(), ship.size(), ship.home(), null);
    }

    /** Sea Dock Blocks a moored ship looks for within this of its mooring in the harbour mouth. */
    private static final double DOCK_REACH = 200;
    /** Which Sea Dock each moored ship lies in, by lane ship id; one ship to a dock. */
    private static final Map<String, rafasconquest.content.DockBlockEntity> DOCKED = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Where moored {@code ship} lies in a Sea Dock: the middle of the nearest free loaded dock box within {@link #DOCK_REACH}
     * that its hull fits flat (length along the box's long side, beam across), bow along that side; null if none.
     * shortcut: the box's height is not checked, ships keep their waterline; check it once docks can sit above the sea
     */
    @org.jetbrains.annotations.Nullable
    private static double[] dock(SeaLanes.Ship ship) {
        rafasconquest.content.DockBlockEntity dock = DOCKED.get(ship.id());
        if (dock == null || dock.isRemoved() || !fits(dock, ship)) {
            DOCKED.remove(ship.id());
            dock = null;
            double best = DOCK_REACH;
            for (rafasconquest.content.DockBlockEntity d : rafasconquest.content.DockBlockEntity.LOADED) {
                double dist = Math.hypot(d.getBlockPos().getX() - ship.x(), d.getBlockPos().getZ() - ship.z());
                if (!d.sky() && dist < best && !DOCKED.containsValue(d) && fits(d, ship)) {
                    best = dist;
                    dock = d;
                }
            }
            if (dock == null) {
                return null;
            }
            DOCKED.put(ship.id(), dock);
        }
        int[] c = dock.corners();
        boolean alongX = c[3] - c[0] > c[5] - c[2];
        return new double[]{(c[0] + c[3]) / 2.0, (c[2] + c[5]) / 2.0, alongX ? 1 : 0, alongX ? 0 : 1};
    }

    private static boolean fits(rafasconquest.content.DockBlockEntity dock, SeaLanes.Ship ship) {
        int[] c = dock.corners();
        int a = c[3] - c[0];
        int b = c[5] - c[2];
        return Math.max(a, b) >= ship.size().length && Math.min(a, b) >= ship.size().width;
    }

    /** Whether lane ship {@code id} lies in a Sea Dock now (steered in gently, without shoving off the pier). */
    private static boolean docked(String id) {
        return DOCKED.containsKey(id);
    }

    /** Where to stand on lane ship {@code id}'s deck, in its middle: {x, y, z}; null if it is not sailing near a player. */
    @org.jetbrains.annotations.Nullable
    static double[] deck(String id) {
        ServerSubLevel sub = live.get(id);
        if (sub == null || sub.isRemoved()) {
            return null;
        }
        dev.ryanhcode.sable.companion.math.BoundingBox3ic box = sub.getPlot().getBoundingBox();
        org.joml.Vector3d at = sub.logicalPose().transformPosition(new org.joml.Vector3d((box.minX() + box.maxX() + 1) / 2.0,
                box.minY() + ShipHulls.DECK + 1, (box.minZ() + box.maxZ() + 1) / 2.0));
        return new double[]{at.x, at.y, at.z};
    }

    private static double nearestPlayer(ServerLevel level, SeaLanes.Ship ship) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            best = Math.min(best, Math.hypot(player.getX() - ship.x(), player.getZ() - ship.z()));
        }
        return best;
    }

    /** Builds the ship's hull on the water where it is, bow to +z, and hands it to Sable, then turns it to its heading. */
    private static void build(ServerLevel level, SeaLanes.Ship ship) {
        ServerSubLevel sub = assemble(level, ship, TAG, ShipHulls.of(ship), null);
        if (sub != null) {
            // Else Sable unloads it when it touches a chunk not fully loaded, we build it again, and Sable brings the old one back.
            SubLevelContainer.getContainer(level).addForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
            live.put(ship.id(), sub);
            steer(sub, ship, level.getGameTime());
        }
    }

    /**
     * Builds a ship's hull ({@code parts}) on the water where it is, bow to +z, and hands it to Sable, tagged {@code key} = its id, with
     * its waterline height kept as "y"; null if it can't be built there yet.
     */
    @org.jetbrains.annotations.Nullable
    /** Builds {@code ship} from {@code parts}; its flags fly {@code nation}'s arms (null: the place's, as a structure's). */
    static ServerSubLevel assemble(ServerLevel level, SeaLanes.Ship ship, String key, List<ShipHulls.Part> parts,
                                   @org.jetbrains.annotations.Nullable java.util.UUID nation) {
        return assemble(level, ship, key, parts, nation, Double.NaN);
    }

    /** As above, but built with its keel at {@code y} in the air (a sky craft), not on the water; NaN: on the water. */
    static ServerSubLevel assemble(ServerLevel level, SeaLanes.Ship ship, String key, List<ShipHulls.Part> parts,
                                   @org.jetbrains.annotations.Nullable java.util.UUID nation, double y) {
        return assemble(level, ship, key, parts, nation, y, List.of(), new ArrayList<>());
    }

    /**
     * As above, with each of {@code loose} (in the hull's frame, as {@code parts}) built beside it and made a body of its
     * own, added to {@code bodies} in order (null where one couldn't be): as built, each lies where it stands on the hull.
     */
    static ServerSubLevel assemble(ServerLevel level, SeaLanes.Ship ship, String key, List<ShipHulls.Part> parts,
                                   @org.jetbrains.annotations.Nullable java.util.UUID nation, double y,
                                   List<List<ShipHulls.Part>> loose, List<ServerSubLevel> bodies) {
        List<ShipHulls.Part> all = new ArrayList<>(parts);
        loose.forEach(all::addAll);
        boolean afloat = Double.isNaN(y);
        BlockPos centre = BlockPos.containing(ship.x(), afloat ? level.getSeaLevel() : y, ship.z());
        if (!afloat) {
            // Blocks above the build limit are never set (and read as air), so Sable would make a massless body and its
            // physics would panic: build it low enough to fit; the sky callers then move it to its height (place).
            int top = all.stream().mapToInt(ShipHulls.Part::y).max().orElse(0);
            centre = new BlockPos(centre.getX(), Math.min(centre.getY(), level.getMaxBuildHeight() - 1 - top), centre.getZ());
        }
        if (!loaded(level, centre) || afloat && !level.getFluidState(centre.below()).is(FluidTags.WATER)) {
            return null; // not loaded yet, or the point lies over land at this block (a lane's smoothing cut a corner)
        }
        List<BlockPos> blocks = new ArrayList<>();
        for (ShipHulls.Part part : all) {
            BlockPos pos = centre.offset(part.x(), part.y(), part.z());
            if (level.isOutsideBuildHeight(pos) || !loaded(level, pos) || !level.getBlockState(pos).isAir()) {
                return null; // not loaded, or something stands there (a pier, an island): try again later
            }
            blocks.add(pos);
        }
        for (int i = 0; i < all.size(); i++) {
            level.setBlock(blocks.get(i), all.get(i).state(), Block.UPDATE_CLIENTS);
            if (nation != null && level.getBlockEntity(blocks.get(i)) instanceof rafasconquest.content.BattleBannerBlockEntity flag) {
                flag.claim(nation); // the side's, as its sails are
            }
        }
        List<BlockPos> hull = blocks.subList(0, parts.size());
        ServerSubLevel sub = SubLevelAssemblyHelper.assembleBlocks(level, centre, hull, BoundingBox3i.from(hull));
        if (sub == null) {
            blocks.forEach(pos -> level.removeBlock(pos, false));
            return null;
        }
        int from = parts.size();
        for (List<ShipHulls.Part> group : loose) {
            List<BlockPos> own = blocks.subList(from, from += group.size());
            ServerSubLevel body = own.isEmpty() ? null : SubLevelAssemblyHelper.assembleBlocks(level, own.get(0), own, BoundingBox3i.from(own));
            if (body == null) {
                own.forEach(pos -> level.removeBlock(pos, false));
            }
            bodies.add(body);
        }
        CompoundTag tag = new CompoundTag();
        tag.putString(key, ship.id());
        // Where its parts' frame lies in its plot: built at the world's centre, as it is still posed now. Its blocks are
        // read back by it (BattleShips.scan), so a battle ship's losses carry to its far copy.
        org.joml.Vector3d origin = sub.logicalPose().transformPositionInverse(new org.joml.Vector3d(centre.getX() + 0.5, centre.getY() + 0.5, centre.getZ() + 0.5));
        tag.putInt("ox", (int) Math.floor(origin.x));
        tag.putInt("oy", (int) Math.floor(origin.y));
        tag.putInt("oz", (int) Math.floor(origin.z));
        // It sits a block down in the water, where it was built (its floor on the surface) less its draught.
        tag.putDouble("y", sub.logicalPose().position().y() - 1);
        sub.setUserDataTag(tag);
        sub.setName("Ship " + ship.id());
        lastCentre = centre;
        return sub;
    }

    /** The block the last {@link #assemble} built about (its parts' frame's 0, 0, 0), for parts of it built later ({@link #assembleAt}). */
    static BlockPos lastCentre = BlockPos.ZERO;

    /**
     * One more body of a ship, {@code parts} (in its hull's frame) built about {@code centre} where its hull was built
     * ({@link #lastCentre} then), after the hull has gone from there; null if it can't be yet (not loaded, or something there).
     */
    @org.jetbrains.annotations.Nullable
    static ServerSubLevel assembleAt(ServerLevel level, BlockPos centre, List<ShipHulls.Part> parts) {
        List<BlockPos> blocks = new ArrayList<>();
        for (ShipHulls.Part part : parts) {
            BlockPos pos = centre.offset(part.x(), part.y(), part.z());
            if (level.isOutsideBuildHeight(pos) || !loaded(level, pos) || !level.getBlockState(pos).isAir()) {
                return null;
            }
            blocks.add(pos);
        }
        if (blocks.isEmpty()) {
            return null;
        }
        for (int i = 0; i < parts.size(); i++) {
            level.setBlock(blocks.get(i), parts.get(i).state(), Block.UPDATE_CLIENTS);
        }
        ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(level, blocks.get(0), blocks, BoundingBox3i.from(blocks));
        if (body == null) {
            blocks.forEach(pos -> level.removeBlock(pos, false));
        }
        return body;
    }

    /**
     * A ship's float on the swell ({@link Swell.Ride}), ticked on to now at its middle, heading as it does: once a tick.
     */
    static Swell.Ride ride(ServerSubLevel sub, double x, double z, double dirX, double dirZ, double halfLength, double halfBeam, long time) {
        Swell.Ride ride = rides.computeIfAbsent(sub, s -> new Swell.Ride());
        ride.tick(x, z, dirX, dirZ, halfLength, halfBeam, time, Sea.calm(sub.getLevel()));
        return ride;
    }

    /**
     * Turns a ship toward a heading (a turn about the up axis), pitched and rolled to lie along a slope (rise per block
     * along x, then z: {@link Swell.Ride#slope}), by setting its spin.
     */
    static Vector3d spinToward(Pose3dc pose, double yaw, Vector3d spin, double[] slope) {
        Quaterniond heading = new Quaterniond().rotationTo(0, 1, 0, -slope[0], 1, -slope[1]).mul(new Quaterniond().rotationY(yaw));
        // Not AxisAngle4d: at no turn at all its sqrt(1 - w²) rounds below zero and gives NaN, which breaks Sable's physics.
        Quaterniond turn = heading.mul(new Quaterniond(pose.orientation()).invert()).normalize();
        double s = turn.w < 0 ? -1 : 1; // the short way round
        Vector3d axis = new Vector3d(turn.x * s, turn.y * s, turn.z * s);
        double sin = axis.length();
        return axis.mul((sin < 1e-12 ? 2 : 2 * Math.atan2(sin, turn.w * s) / sin) * TURN).sub(spin);
    }

    /**
     * Sets the ship's velocity to its pace on the lane plus a pull back to where the lane says it is, at its
     * waterline on the swell, and pushes it clear of the other ships and of land seen ahead; its spin turns it to its
     * heading and heels it with the sea. Far off, it is moved there at once.
     */
    private static void steer(ServerSubLevel sub, SeaLanes.Ship ship, long time) {
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return;
        }
        Pose3dc pose = sub.logicalPose();
        CompoundTag tag = sub.getUserDataTag();
        Swell.Ride ride = ride(sub, ship.x(), ship.z(), ship.dirX(), ship.dirZ(), ship.size().length / 2.0, ship.size().width / 2.0, time);
        Vector3d target = new Vector3d(ship.x(), tag.getDouble("y") + ride.offset(), ship.z());
        Quaterniond heading = new Quaterniond().rotationY(ship.yaw());
        Vector3d off = target.sub(pose.position(), new Vector3d());
        Vector3d velocity = body.getLinearVelocity(new Vector3d());
        Vector3d spin = body.getAngularVelocity(new Vector3d());
        // In harbour a ship sails to and from its dock rather than jumping there.
        if (off.length() > (ship.lane() == null ? DOCK_REACH + SNAP : SNAP)) {
            body.teleport(target, heading);
            body.addLinearAndAngularVelocity(velocity.negate(), spin.negate());
            return;
        }
        // Coming alongside its dock, it stops shying from the pier and its neighbours.
        boolean berthing = docked(ship.id()) && off.length() < ship.size().length;
        Vector3d pull = off.mul(PULL);
        if (pull.length() > MAX_PULL) {
            pull.normalize(MAX_PULL);
        }
        Vector3d want = new Vector3d(ship.vx() * 20, ride.rise(), ship.vz() * 20).add(pull)
                .add(berthing ? new Vector3d() : avoid(sub, pose, ship));
        body.addLinearAndAngularVelocity(want.sub(velocity), spinToward(pose, ship.yaw(), spin, ride.slope()));
    }

    /**
     * Blocks a second to steer clear: away from each other ship within reach of its hull, and away from land ahead
     * (towards whichever bow quarter is open water).
     */
    private static Vector3d avoid(ServerSubLevel sub, Pose3dc pose, SeaLanes.Ship ship) {
        Vector3d away = new Vector3d();
        Vector3dc at = pose.position();
        double reach = ship.size().length / 2.0 + 8;
        for (ServerSubLevel other : live.values()) {
            if (other == sub || other.isRemoved()) {
                continue;
            }
            Vector3dc there = other.logicalPose().position();
            double dx = at.x() - there.x();
            double dz = at.z() - there.z();
            double d = Math.hypot(dx, dz);
            double room = reach + SeaLanes.Size.longestOnLanes() / 2.0;
            if (d > 1e-6 && d < room) {
                away.add(dx / d * AVOID * (1 - d / room), 0, dz / d * AVOID * (1 - d / room));
            }
        }
        ServerLevel level = (ServerLevel) sub.getLevel();
        double hx = ship.dirX();
        double hz = ship.dirZ();
        double rx = -hz;
        double rz = hx;
        for (double ahead = ship.size().length / 2.0 + 4; ahead <= reach + 16; ahead += 6) {
            if (land(level, at.x() + hx * ahead, at.z() + hz * ahead)) {
                boolean rightOpen = !land(level, at.x() + (hx + rx) * ahead, at.z() + (hz + rz) * ahead);
                double side = rightOpen ? 1 : -1;
                away.add(rx * side * AVOID - hx * AVOID / 2, 0, rz * side * AVOID - hz * AVOID / 2);
                break;
            }
        }
        return away;
    }

    /** Whether {@code pos}'s chunk is in, without waiting on one still loading as hasChunkAt does (Spark MwgaSpalwC). */
    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    /** Whether there is something solid at the waterline here: a shore, an island, a pier. */
    private static boolean land(ServerLevel level, double x, double z) {
        BlockPos pos = BlockPos.containing(x, level.getSeaLevel() - 1, z);
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    private static void remove(ServerSubLevelContainer container, ServerSubLevel sub, String id) {
        live.remove(id);
        if (!sub.isRemoved()) {
            container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
        }
    }
}
