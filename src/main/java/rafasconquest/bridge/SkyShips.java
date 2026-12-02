package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.core.SeaLanes;
import rafasconquest.style.ShipHulls;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sky craft near players made real, as {@link BattleShips} makes a sea battle's formations real: one Sable body for
 * each {@link SableLink.Flyer}, built from its ship card's hull in its side's dyes, held on its row of the battle's
 * numbers ({@code battle.Sky}) by setting its velocity and spin each tick; every other one is taken away.
 */
final class SkyShips {
    private static final String TAG = rafasconquest.RafasConquest.MOD_ID + ":sky_ship";
    /** How hard a craft is pulled back onto its row, per second; further off than {@link #SNAP} it is moved there at once. */
    private static final double PULL = 1.5, SNAP = 40;
    /** Craft built a tick at most, so a battle coming near doesn't build them all in one tick. */
    private static final int BUILDS_A_TICK = 2;

    private static final Map<String, ServerSubLevel> craft = new HashMap<>();

    private SkyShips() {
    }

    static void tick(ServerLevel level, List<SableLink.Flyer> flyers) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        // Every sky craft there is, those Sable loaded back from a save too, so one no longer wanted goes.
        craft.values().removeIf(ServerSubLevel::isRemoved);
        for (ServerSubLevel sub : container.getAllSubLevels()) {
            CompoundTag tag = sub.getUserDataTag();
            if (tag != null && tag.contains(TAG) && !sub.isRemoved()) {
                ServerSubLevel had = craft.putIfAbsent(tag.getString(TAG), sub);
                if (had != null && had != sub) {
                    container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED); // never two for one craft
                }
            }
        }
        Set<String> wanted = new HashSet<>();
        int builds = 0;
        for (SableLink.Flyer f : flyers) {
            wanted.add(f.key());
            ServerSubLevel sub = craft.get(f.key());
            if (sub == null) {
                // A parked fighter waits for its carrier: the carrier is built first, then its fighters on top of it.
                if (builds < BUILDS_A_TICK && (f.parent() == null || craft.containsKey(f.parent())) && build(level, f)) {
                    builds++;
                }
            } else {
                fly(sub, f);
            }
        }
        for (Map.Entry<String, ServerSubLevel> e : new HashMap<>(craft).entrySet()) {
            if (!wanted.contains(e.getKey())) {
                craft.remove(e.getKey());
                if (!e.getValue().isRemoved()) {
                    container.removeSubLevel(e.getValue(), SubLevelRemovalReason.REMOVED);
                }
            }
        }
    }

    /** Builds craft {@code f} where its row is, heading along its course; false if it couldn't be built there yet. */
    private static boolean build(ServerLevel level, SableLink.Flyer f) {
        SeaLanes.Size size = SeaLanes.Size.byId(f.hull());
        if (size == null) {
            return false;
        }
        double speed = Math.hypot(f.vx(), f.vz());
        SeaLanes.Ship ship = new SeaLanes.Ship(f.key(), f.x(), f.z(), speed < 1e-6 ? 0 : f.vx() / speed,
                speed < 1e-6 ? 1 : f.vz() / speed, 0, 0, true, size, "", "");
        // Its card's ship: balloon and guns (blocks only; shortcut: their guns don't fire, the numbers fight; crew them if
        // real fire near players is wanted).
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(f.card());
        DyeColor sail = DyeColor.byId(f.sail()), stripe = DyeColor.byId(f.stripe());
        ServerSubLevel sub = SableShips.assemble(level, ship, TAG, card != null ? SableLink.skyCraft(card, sail, stripe)
                : SableLink.outfit(size, List.of(), "hanging", sail, stripe), null, f.y());
        if (sub == null) {
            return false;
        }
        sub.setName("Airship " + f.key());
        // Else Sable unloads it on touching a chunk not fully loaded (as with battle ships); taking it away drops it.
        SubLevelContainer.getContainer(level).addForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        craft.put(f.key(), sub);
        place(sub, f.x(), f.y(), f.z(), ship.yaw());
        return true;
    }

    /** Built bow to +z: turned to {@code yaw} about where it turns, its hull's middle at (x, y, z) (as BattleShips.build). */
    private static void place(ServerSubLevel sub, double x, double y, double z, double yaw) {
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body != null && body.isValid()) {
            Pose3dc pose = sub.logicalPose();
            Vector3d middle = middle(sub);
            double ox = middle.x - pose.position().x(), oz = middle.z - pose.position().z();
            double cos = Math.cos(yaw), sin = Math.sin(yaw);
            Vector3d to = new Vector3d(x - (ox * cos + oz * sin), pose.position().y() + y - middle.y, z - (oz * cos - ox * sin));
            Quaterniond turned = new Quaterniond().rotationY(yaw);
            AirTurrets.follow((ServerLevel) sub.getLevel(), sub, to, turned); // its turrets with it, where they stand
            MissileRacks.follow((ServerLevel) sub.getLevel(), sub, to, turned); // and its racked missiles
            body.teleport(to, turned);
        }
    }

    /** The way the mount at {@code mount} points (south if it can't be read). */
    static net.minecraft.core.Direction facing(ServerLevel level, net.minecraft.core.BlockPos mount) {
        var state = level.getBlockState(mount);
        var prop = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        return state.hasProperty(prop) ? state.getValue(prop) : net.minecraft.core.Direction.SOUTH;
    }

    /**
     * A turret's crew's gun of {@code mounts}: one with room for both its men (its gunner's post and his loader's beside
     * him clear, not in the turret's wall), the nearest the turret's middle; else the first.
     */
    static net.minecraft.core.BlockPos lead(ServerLevel level, List<net.minecraft.core.BlockPos> mounts) {
        if (mounts.isEmpty()) {
            return null;
        }
        double mx = mounts.stream().mapToInt(net.minecraft.core.BlockPos::getX).average().orElse(0);
        double mz = mounts.stream().mapToInt(net.minecraft.core.BlockPos::getZ).average().orElse(0);
        net.minecraft.core.BlockPos best = mounts.get(0);
        double nearest = Double.MAX_VALUE;
        for (net.minecraft.core.BlockPos m : mounts) {
            net.minecraft.core.Direction along = facing(level, m);
            net.minecraft.core.BlockPos gunner = m.relative(along.getOpposite(), 2), loader = gunner.relative(along.getClockWise());
            double d = Math.hypot(m.getX() - mx, m.getZ() - mz);
            if (level.getBlockState(gunner).isAir() && level.getBlockState(loader).isAir() && d < nearest) {
                nearest = d;
                best = m;
            }
        }
        return best;
    }

    private static final String TEST_TAG = rafasconquest.RafasConquest.MOD_ID + ":test_airship";
    private static int tests;

    /**
     * An airship for testing: card {@code card}'s hull, unmasted, built at (x, y, z) heading {@code yaw} and flown by our
     * helm ({@link AirshipLink}). Armed, it carries its layout's first Big Cannon ({@link rafasconquest.battle.AirGuns}),
     * loaded and assembled once the hull is a Sable body, and crewed ({@link BigGuns}); unarmed, it is a dummy to shoot
     * at. {@code board}: the Strategy Board it answers to (null: none). What happened.
     */
    static String spawn(ServerLevel level, rafasconquest.battle.AirCard card, double x, double y, double z, double yaw, boolean armed,
                        @org.jetbrains.annotations.Nullable net.minecraft.core.BlockPos board) {
        SeaLanes.Size size = SeaLanes.Size.byId(card.hull);
        if (size == null) {
            return card.id + " has no hull";
        }
        // A broadside or turreted card carries all its guns, autocannons too, and a turreted one its turrets; any other,
        // its layout's first Big Cannon (the first test's).
        boolean all = !card.style.isEmpty();
        List<rafasconquest.battle.AirGuns.Gun> guns = !armed ? List.of() : rafasconquest.battle.AirGuns.of(card).stream()
                .filter(g -> g.big() || all).toList();
        if (!all && !guns.isEmpty()) {
            guns = guns.subList(0, 1);
        }
        List<rafasconquest.battle.AirGuns.Turret> turrets = armed ? rafasconquest.battle.AirGuns.turrets(card) : List.of();
        boolean carrier = card.kind == rafasconquest.battle.AirCard.Kind.CARRIER; // gunless: its fighters fight for it
        boolean handBuilt = ShipHulls.handBuilt(card.hull); // its guns and turrets are its hull file's own
        if (armed && guns.isEmpty() && turrets.isEmpty() && !carrier && !handBuilt) {
            return card.id + " has no Big Cannon in its layout";
        }
        if (armed && !carrier && CannonLink.bigCannon(0, ShipHulls.DECK + 1, 0, net.minecraft.core.Direction.SOUTH).isEmpty()) {
            return "Create Big Cannons isn't installed";
        }
        // Its hull, guns and balloon (hung over it on chains clear of the guns' swing, or under its keel).
        rafasconquest.style.AirBalloons.Style balloon = rafasconquest.style.AirBalloons.style(card.balloon);
        List<ShipHulls.Part> parts = new java.util.ArrayList<>(SableLink.outfit(size, guns, turrets, card.balloon, armed ? DyeColor.WHITE : DyeColor.GRAY, DyeColor.RED));
        if (carrier && !handBuilt) { // a hand-built carrier's flight deck is its builder's
            parts = rafasconquest.style.CarrierDeck.lay(parts);
        }
        if (balloon == rafasconquest.style.AirBalloons.Style.LEVITITE) {
            SableLink.encase(parts, armed ? DyeColor.WHITE : DyeColor.GRAY); // as a battle's levitite craft are (SableLink.skyCraft)
        }
        SeaLanes.Ship ship = new SeaLanes.Ship("test-" + ++tests, x, z, Math.sin(yaw), Math.cos(yaw), 0, 0, true, size, "", "");
        parts = new java.util.ArrayList<>(parts); // cut takes its turrets, missiles and jets out of it
        // Its turrets are built on it, then each made a body of its own (AirTurrets).
        // Its Light Missiles upright in their deck cells, and a carrier's fighters parked on its deck, each a body of its own
        // too (MissileRacks): a hand-built hull's where its builder placed them, their placeholders cut away.
        // A hand-built ship's jets are its builder's own builds, every one it carries; a made carrier's its card's, on its deck.
        List<ShipHulls.Rack> racks = armed ? ShipHulls.racks(size) : List.of();
        List<List<ShipHulls.Part>> rackParts = ShipHulls.cut(parts, racks.stream().map(ShipHulls.Rack::cells).toList());
        List<ShipHulls.Rack> jetRacks = ShipHulls.pick(racks, true, Integer.MAX_VALUE);
        List<List<ShipHulls.Part>> missiles = !armed ? List.of() : handBuilt
                ? ShipHulls.pick(racks, false, Integer.MAX_VALUE).stream().map(r -> ShipHulls.body(r, racks, rackParts)).toList()
                : card.levitite() ? MissileRacks.parts(card, parts) : List.of();
        List<List<ShipHulls.Part>> fighters = !armed ? List.of() : handBuilt ? jetRacks.stream().map(r -> ShipHulls.body(r, racks, rackParts)).toList()
                : card.jets > 0 ? rafasconquest.style.CarrierDeck.fighters(card.jets, DyeColor.WHITE, DyeColor.RED) : List.of();
        // A hand-built hull's turrets cut out of it as they now are (cased in its colours); a laid-out one's built apart.
        List<ShipHulls.Turret> builtTurrets = armed ? ShipHulls.turrets(size) : List.of();
        List<List<ShipHulls.Part>> turretParts = builtTurrets.isEmpty() ? turrets.stream().map(SableLink::turret).toList()
                : ShipHulls.cut(parts, builtTurrets.stream().map(ShipHulls.Turret::cells).toList());
        List<Double> restYaws = builtTurrets.isEmpty()
                ? turrets.stream().map(t -> t.facing() == rafasconquest.battle.AirGuns.Facing.AFT ? Math.PI : 0.0).toList()
                : builtTurrets.stream().map(ShipHulls.Turret::restYaw).toList();
        parts = new java.util.ArrayList<>(ShipHulls.realMounts(parts));
        turretParts = new java.util.ArrayList<>(turretParts);
        int[] lifts = ShipHulls.uprightAll(builtTurrets, turretParts, parts); // Dorsal and Sponson turrets built upright and apart
        int gunCount = (int) java.util.stream.Stream.concat(parts.stream(), turretParts.stream().flatMap(List::stream))
                .filter(p -> ShipHulls.mount(p.state())).count();
        List<List<ShipHulls.Part>> loose = new java.util.ArrayList<>(turretParts);
        loose.addAll(missiles);
        loose.addAll(fighters);
        List<ServerSubLevel> looseBodies = new java.util.ArrayList<>();
        ServerSubLevel sub = SableShips.assemble(level, ship, TEST_TAG, parts, null, y, loose, looseBodies);
        List<ServerSubLevel> turretBodies = looseBodies.subList(0, Math.min(turretParts.size(), looseBodies.size()));
        int racked = 0, parked = 0;
        for (int i = turretParts.size(); sub != null && i < looseBodies.size(); i++) {
            if (looseBodies.get(i) != null) {
                boolean fighter = i >= turretParts.size() + missiles.size();
                int jet = i - turretParts.size() - missiles.size(); // a hand-built jet keeps its nose and its build
                if (fighter && jet < jetRacks.size() && handBuilt) {
                    MissileRacks.add(level, sub, looseBodies.get(i), sub.getUniqueId(), ship.id() + "@" + i, true, jetRacks.get(jet).nose(), fighters.get(jet));
                } else {
                    MissileRacks.add(level, sub, looseBodies.get(i), sub.getUniqueId(), ship.id() + "@" + i, fighter);
                }
                if (fighter) {
                    parked++;
                } else {
                    racked++;
                }
            }
        }
        if (sub == null) {
            return "Couldn't build it there: something in the way, or not loaded";
        }
        sub.setName((armed ? "Test airship " : "Dummy airship ") + tests);
        SubLevelContainer.getContainer(level).addForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        List<String> fitted = new java.util.ArrayList<>();
        List<net.minecraft.core.BlockPos> assembled = new java.util.ArrayList<>();
        if (armed) {
            BoundingBox3ic box = sub.getPlot().getBoundingBox();
            fitted = CannonLink.fit(level, new net.minecraft.core.BlockPos(box.minX(), box.minY(), box.minZ()),
                    new net.minecraft.core.BlockPos(box.maxX(), box.maxY(), box.maxZ()), assembled);
            for (net.minecraft.core.BlockPos mount : assembled) { // each crewed as a gunship's guns are, behind it as it points
                var state = level.getBlockState(mount);
                net.minecraft.core.Direction along = state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                        ? state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                        : net.minecraft.core.Direction.SOUTH;
                BigGuns.add(level, sub.getUniqueId(), mount, along, card);
            }
            List<net.minecraft.core.BlockPos> consoles = handBuilt ? BigGuns.consoles(level, new net.minecraft.core.BlockPos(box.minX(), box.minY(), box.minZ()),
                    new net.minecraft.core.BlockPos(box.maxX(), box.maxY(), box.maxZ())) : List.of();
            for (int i = 0; i < turretBodies.size(); i++) {
                ServerSubLevel turret = turretBodies.get(i);
                if (turret == null) {
                    fitted.add("Turret " + (i + 1) + " NOT built");
                    continue;
                }
                AirTurrets.Turret t = AirTurrets.add(level, sub, turret, ship.id() + "#" + i, restYaws.get(i), card.turretTurn,
                        i < builtTurrets.size() ? builtTurrets.get(i).mounting() : null, i < lifts.length ? lifts[i] : 0);
                BoundingBox3ic tb = turret.getPlot().getBoundingBox();
                List<net.minecraft.core.BlockPos> mounts = new java.util.ArrayList<>();
                fitted.addAll(CannonLink.fit(level, new net.minecraft.core.BlockPos(tb.minX(), tb.minY(), tb.minZ()),
                        new net.minecraft.core.BlockPos(tb.maxX(), tb.maxY(), tb.maxZ()), mounts));
                for (net.minecraft.core.BlockPos mount : mounts) {
                    BigGuns.add(level, sub.getUniqueId(), mount, facing(level, mount), card);
                }
                t.lead = lead(level, mounts);
                if (i < consoles.size()) {
                    BigGuns.console(level, t.lead, mounts, consoles.get(i)); // two men at its Weapons Console
                }
                for (net.minecraft.core.BlockPos mount : i < consoles.size() ? List.<net.minecraft.core.BlockPos>of() : mounts) {
                    if (handBuilt) {
                        BigGuns.turret(mount); // a builder's: two men to each gun
                    } else {
                        BigGuns.share(t.lead, mount); // two men to a turret
                    }
                }
                assembled.addAll(mounts);
            }
        }
        place(sub, x, y, z, yaw);
        AirshipLink.Craft craft = new AirshipLink.Craft(sub.getUniqueId(), card, 0); // built bow to +z
        craft.board = board;
        craft.dummy = !armed;
        craft.tag = TEST_TAG; // found again by it if Sable rebuilds its body
        craft.key = ship.id();
        craft.last = new net.minecraft.world.phys.Vec3(x, y, z);
        craft.deckAbove = rafasconquest.style.AirBalloons.below(balloon) + ShipHulls.DECK + 1; // a riding balloon is under its keel
        craft.missilesLeft = racked; // its supply: the missiles aboard
        AirshipLink.crafts.put(sub.getUniqueId(), craft);
        String name = (armed ? card.name : "dummy " + card.name) + " " + sub.getUniqueId().toString().substring(0, 8);
        if (!armed) {
            return "Spawned " + name + ", hovering as a target";
        }
        List<String> failed = fitted.stream().filter(s -> s.contains("NOT")).toList();
        return "Spawned " + name + ": " + assembled.size() + " of " + gunCount + " guns assembled and crewed"
                + (turretParts.isEmpty() ? "" : ", " + turretBodies.stream().filter(java.util.Objects::nonNull).count() + " of " + turretParts.size() + " turrets")
                + (missiles.isEmpty() ? "" : ", " + racked + " of " + (handBuilt ? missiles.size() : card.missiles) + " missiles racked")
                + (fighters.isEmpty() ? "" : ", " + parked + " of " + fighters.size() + " fighters on deck")
                + (failed.isEmpty() ? "" : ". " + String.join("; ", failed))
                + (board == null ? ". No Strategy Board near: it answers only to commands" : ". It answers to the Strategy Board at " + board.toShortString());
    }

    /** Flies as its row does, pulled back onto it, level, bow along its course; far off, moved there at once. */
    private static void fly(ServerSubLevel sub, SableLink.Flyer f) {
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return;
        }
        Pose3dc pose = sub.logicalPose();
        Vector3d middle = middle(sub);
        Vector3d off = new Vector3d(f.x(), f.y(), f.z()).sub(middle);
        if (off.length() > SNAP) {
            body.teleport(new Vector3d(pose.position()).add(off), new Quaterniond(pose.orientation()));
            return;
        }
        Vector3d velocity = body.getLinearVelocity(new Vector3d());
        Vector3d want = new Vector3d(f.vx(), f.vy(), f.vz()).add(off.mul(PULL));
        Vector3d bow = new Quaterniond(pose.orientation()).transform(new Vector3d(0, 0, 1));
        double yaw = Math.hypot(f.vx(), f.vz()) > 0.5 ? Math.atan2(f.vx(), f.vz()) : Math.atan2(bow.x, bow.z);
        Vector3d spin = body.getAngularVelocity(new Vector3d());
        body.addLinearAndAngularVelocity(want.sub(velocity), SableShips.spinToward(pose, yaw, spin, new double[]{0, 0}));
    }

    /** The middle of its blocks at its keel, in the world (not its pose's position: that is where it turns). */
    private static Vector3d middle(ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        return sub.logicalPose().transformPosition(new Vector3d((box.minX() + box.maxX() + 1) / 2.0, box.minY(),
                (box.minZ() + box.maxZ() + 1) / 2.0));
    }
}
