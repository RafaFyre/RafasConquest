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
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.RafasConquest;
import rafasconquest.battle.FieldBattle;
import rafasconquest.battle.Ramming;
import rafasconquest.core.Swell;
import rafasconquest.core.SeaLanes;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A battle's real ships: one under each formation afloat near a player (its soldiers ride on its flat deck), a Sable
 * sub-level of a plain flat-topped hull ({@link ShipHulls#battle}), steered every tick as its {@link SableLink.Helm} says
 * and held at its waterline. A ship whose bow strikes an enemy ship is reported as a ram; grappled ships are held
 * together; a ship keeps clear of its own side's. Ships no helm asks for are taken away. Only {@link SableLink} calls this.
 */
final class BattleShips {
    private static final String TAG = RafasConquest.MOD_ID + ":battle_ship";
    /** How hard a ship is pulled toward where it makes for, per second (capped at its speed). */
    private static final double PULL = 1.5;
    /** Further than this from where its formation is, a ship is moved there at once. */
    private static final double SNAP = 40;
    /**
     * Blocks a second to keep clear of a ship of its own side (more than the fastest ship sails, so no ship pressing on
     * for its place can push into another), and the room kept round each hull.
     */
    private static final double SPREAD = 6;
    private static final double ROOM = 3;

    private static final Map<String, ServerSubLevel> ships = new HashMap<>();
    /** Each ship's footprint this tick, by formation id. */
    private static final Map<Integer, Ramming.Hull> hulls = new HashMap<>();
    /** Each formation's side this tick, by formation id. */
    private static final Map<Integer, Integer> sides = new HashMap<>();
    /** Each ship's deck height this tick (where its soldiers stand), by formation id. */
    private static final Map<Integer, Double> decks = new HashMap<>();
    /** Each ship's deck height above its keel, its card's. */
    private static final Map<Integer, Integer> deckHeights = new HashMap<>();
    /** Each airship's lowest and highest block (world y) and its climb (blocks a second) this tick, by formation id. */
    private record Air(double bottom, double top, double vy) {
    }

    private static final Map<Integer, Air> airs = new HashMap<>();
    /** Each ship's formation id this tick, by its Sable body's id. */
    private static final Map<java.util.UUID, Integer> formations = new HashMap<>();

    /** The middle of the deck of the nearest ship of the other side to the ship whose body is {@code sub}; null if none (or not a battle ship). */
    @org.jetbrains.annotations.Nullable
    static net.minecraft.world.phys.Vec3 foeOf(java.util.UUID sub) {
        Integer id = formations.get(sub);
        // the nearest enemy ship of the battle, real or drawn as its sprite (most are sprites: only players' ships are real)
        return id == null ? null : RecruitsBattle.nearestFoeShip(id);
    }

    private BattleShips() {
    }

    private static final Set<ServerSubLevelContainer> WATCHED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /**
     * Diagnostic (2026-12-02: a battle ship built real and gone 2 s later, so its player only ever saw its sprite): every
     * battle hull's removal, its reason (UNLOADED: Sable sent it to disk) and who took it away.
     */
    private static final dev.ryanhcode.sable.api.sublevel.SubLevelObserver REMOVALS = new dev.ryanhcode.sable.api.sublevel.SubLevelObserver() {
        @Override
        public void onSubLevelRemoved(dev.ryanhcode.sable.sublevel.SubLevel sub, SubLevelRemovalReason reason) {
            CompoundTag tag = sub instanceof ServerSubLevel s ? s.getUserDataTag() : null;
            if (tag == null || !tag.contains(TAG)) {
                return;
            }
            StringBuilder by = new StringBuilder();
            StackTraceElement[] stack = new Throwable().getStackTrace();
            for (int i = 1; i < Math.min(stack.length, 12); i++) {
                by.append("\n    at ").append(stack[i]);
            }
            var p = sub.logicalPose().position();
            RafasConquest.LOGGER.warn("[battle] ship {} body {} removed ({}) at {} {} {}, plot {}; by:{}", tag.getString(TAG), sub.getUniqueId(),
                    reason, (int) p.x(), (int) p.y(), (int) p.z(), sub.getPlot().getBoundingBox(), by);
        }
    };

    /** The battle a ship was built for: its ships saved by Sable on quitting load back later with the same formation ids. */
    private static final String BATTLE = RafasConquest.MOD_ID + ":battle_run";

    static List<SableLink.Ram> tick(ServerLevel level, String battle, List<SableLink.Helm> helms) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return List.of();
        }
        if (WATCHED.add(container)) {
            container.addObserver(REMOVALS);
        }
        // Every tick, every battle ship there is, and never two for one formation: a second one, however it came about,
        // would sit in the first, unsteered and never taken away, so it goes at once. So does one of another battle.
        ships.values().removeIf(ServerSubLevel::isRemoved);
        List<ServerSubLevel> twice = new ArrayList<>();
        int stale = 0;
        for (ServerSubLevel sub : container.getAllSubLevels()) {
            CompoundTag tag = sub.getUserDataTag();
            if (tag != null && tag.contains(TAG) && !sub.isRemoved()) {
                if (!battle.equals(tag.getString(BATTLE))) {
                    if (ships.get(tag.getString(TAG)) == sub) {
                        ships.remove(tag.getString(TAG));
                    }
                    container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
                    stale++;
                    continue;
                }
                ServerSubLevel tracked = ships.putIfAbsent(tag.getString(TAG), sub);
                if (tracked != null && tracked != sub) {
                    twice.add(sub);
                }
            }
        }
        for (ServerSubLevel sub : twice) {
            container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
        }
        if (!twice.isEmpty()) {
            RafasConquest.LOGGER.warn("[battle] took away {} ships built twice for one formation", twice.size());
        }
        if (stale > 0 && !battle.isEmpty()) {
            RafasConquest.LOGGER.info("[battle] took away {} ships left from another battle", stale);
        }
        Set<String> wanted = new HashSet<>();
        Map<Integer, SableLink.Helm> sailing = new HashMap<>();
        hulls.clear();
        formations.clear();
        decks.clear();
        deckHeights.clear();
        sides.clear();
        airs.clear();
        PASSING.lapse(level.getGameTime());
        List<SableLink.Helm> unbuilt = new ArrayList<>();
        for (SableLink.Helm h : helms) {
            wanted.add(key(h));
            sides.put(h.id(), h.side());
            deckHeights.put(h.id(), size(h).deck);
            ServerSubLevel sub = ships.get(key(h));
            if (sub == null) {
                if (level.getGameTime() % 20 == h.id() % 20) { // a try a second each, spread over the ticks
                    unbuilt.add(h);
                }
            } else {
                hulls.put(h.id(), hull(sub, h)); // where it lies, steered or not, so none is built on it
                formations.put(sub.getUniqueId(), h.id());
                decks.put(h.id(), middle(sub).y + size(h).deck + 1 // a riding balloon hangs under the keel
                        + (h.airship() ? rafasconquest.style.AirBalloons.below(rafasconquest.style.AirBalloons.of(h.nation())) : 0));
                RigidBodyHandle body = RigidBodyHandle.of(sub);
                if (body != null && body.isValid()) {
                    sailing.put(h.id(), h);
                    if (h.airship()) {
                        BoundingBox3ic box = sub.getPlot().getBoundingBox();
                        double bottom = middle(sub).y;
                        airs.put(h.id(), new Air(bottom, bottom + box.maxY() - box.minY() + 1, body.getLinearVelocity(new Vector3d()).y));
                    }
                }
            }
        }
        // Built only where it would lie clear of every other ship: where its formation is, else beside it (formations
        // stacked on one spot had only one ship ever built, the rest standing on the water for good); else, next second.
        Map<Integer, Ramming.Hull> sailingHulls = new HashMap<>(hulls);
        for (SableLink.Helm h : unbuilt) {
            double[] at = clearSpot(h);
            if (at != null && build(level, battle, h, at[0], at[1])) {
                builtAt.put(key(h), level.getGameTime());
                hulls.put(h.id(), footprint(h, at[0], at[1])); // so none built after it this tick lies on it
                break; // one hull a tick: several assembled at once were 334–520 ms ticks (Spark HKT8MgOFMu); the rest next second
            }
        }
        hulls.keySet().retainAll(sailingHulls.keySet()); // a ship just built is measured from next tick
        buildTurrets(level); // the turrets of ships built before this tick, a few at a time
        List<SableLink.Ram> rams = new ArrayList<>();
        for (SableLink.Helm a : sailing.values()) {
            for (SableLink.Helm b : sailing.values()) {
                if (a.side() == b.side() || a.airship() || b.airship() || a.lashed().contains(b.id()) || a.hooked().contains(b.id()) || b.hooked().contains(a.id())) {
                    continue;
                }
                double closing = Ramming.closing(hulls.get(a.id()), hulls.get(b.id()));
                if (closing > 0) {
                    double[] knock = Ramming.knock(hulls.get(a.id()), hulls.get(b.id()), closing);
                    rams.add(new SableLink.Ram(a.id(), b.id(), knock[0], knock[1]));
                }
            }
        }
        for (SableLink.Helm h : sailing.values()) {
            steer(ships.get(key(h)), h, sailing, level.getGameTime());
        }
        CHASES.keySet().retainAll(sailing.keySet());
        FLOWN.keySet().retainAll(sailing.keySet());
        LEAN.keySet().retainAll(sailing.keySet());
        RETURNING.retainAll(sailing.keySet());
        for (Map.Entry<String, ServerSubLevel> e : new HashMap<>(ships).entrySet()) {
            if (!wanted.contains(e.getKey())) {
                ships.remove(e.getKey());
                builtAt.remove(e.getKey());
                if (!e.getValue().isRemoved()) {
                    container.removeSubLevel(e.getValue(), SubLevelRemovalReason.REMOVED);
                }
            }
        }
        return rams;
    }

    /**
     * Where formation {@code id}'s ship is, which way its bow points, its deck's height and an airship's keel height:
     * {x, z, dirX, dirZ, deckY, keelY} (keelY NaN at sea); null with no ship sailing.
     */
    @org.jetbrains.annotations.Nullable
    static double[] where(int id) {
        Ramming.Hull h = hulls.get(id);
        Air air = airs.get(id);
        ServerSubLevel sub = air == null ? null : ships.get("battle-" + id);
        double keel = sub == null ? Double.NaN : air.bottom() + sub.getUserDataTag().getDouble("keel");
        return h == null ? null : new double[]{h.x(), h.z(), h.dirX(), h.dirZ(), decks.getOrDefault(id, Double.NaN), keel};
    }

    /** Whether formation {@code id}'s ship is built and not taken away, measured yet ({@link #where}) or not. */
    static boolean built(int id) {
        ServerSubLevel sub = ships.get("battle-" + id);
        return sub != null && !sub.isRemoved();
    }

    /** When each ship was built, by its key; a ship loaded back from a save has none, and counts as long settled. */
    private static final Map<String, Long> builtAt = new HashMap<>();
    /** Ticks a new ship stands, its blocks and body in place, before its crew come aboard. */
    private static final long SETTLE_TICKS = 40;

    /** Whether formation {@code id}'s ship is built, its Sable body live, and {@link #SETTLE_TICKS} old: crew spawned now land on its deck. */
    static boolean settled(int id, long now) {
        ServerSubLevel sub = ships.get("battle-" + id);
        if (sub == null || sub.isRemoved() || !hulls.containsKey(id)) {
            return false;
        }
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        return body != null && body.isValid() && now - builtAt.getOrDefault("battle-" + id, Long.MIN_VALUE / 2) >= SETTLE_TICKS;
    }

    /** Formation {@code id}'s Sable ship's id (as its clients have it too); null with no ship sailing. */
    @org.jetbrains.annotations.Nullable
    static java.util.UUID id(int id) {
        ServerSubLevel sub = ships.get("battle-" + id);
        return sub == null || sub.isRemoved() ? null : sub.getUniqueId();
    }

    /**
     * Where a spot on formation {@code id}'s deck is in the world: {@code right} and {@code back} of its hull's middle,
     * standing on the deck as the ship lies now, turned, rolled and pitched: {x, y, z}; null with no ship sailing.
     */
    @org.jetbrains.annotations.Nullable
    static double[] onDeck(int id, double right, double back) {
        ServerSubLevel sub = ships.get("battle-" + id);
        if (sub == null || sub.isRemoved()) {
            return null;
        }
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        // Built bow to +z, so its right (seen facing the bow) is -x and astern is -z.
        Vector3d at = sub.logicalPose().transformPosition(new Vector3d((box.minX() + box.maxX() + 1) / 2.0 - right,
                box.minY() + deckHeights.getOrDefault(id, ShipHulls.DECK) + 1, (box.minZ() + box.maxZ() + 1) / 2.0 - back));
        return new double[]{at.x, at.y, at.z};
    }

    /** Whether {@code sub} is a battle's ship (its guns' crews are the battle's own soldiers, not engineers of their own). */
    public static boolean battleShip(ServerSubLevel sub) {
        return sub.getUserDataTag().contains(BATTLE);
    }

    private static String key(SableLink.Helm h) {
        return "battle-" + h.id();
    }

    /** The formation whose real ship is Sable body {@code body} (its hull, or one of its turrets); -1 for none. */
    static int shipIdOf(java.util.UUID body) {
        // asked by every round in flight every tick (AutoRounds' far-ship check): worked out once a tick per body
        long now = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() == null ? 0
                : net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().getTickCount();
        if (now != shipIdsTick) {
            shipIdsTick = now;
            SHIP_IDS.clear();
        }
        Integer known = SHIP_IDS.get(body);
        if (known != null) {
            return known;
        }
        int id = -1;
        for (Map.Entry<String, ServerSubLevel> e : ships.entrySet()) {
            if (e.getValue().getUniqueId().equals(body)) {
                id = Integer.parseInt(e.getKey().substring("battle-".length()));
                break;
            }
        }
        // a turret's guns fire from the turret's own body (Anterres' all do): its ship is its hull's
        for (int i = 0; id < 0 && i < AirTurrets.turrets.size(); i++) {
            AirTurrets.Turret t = AirTurrets.turrets.get(i);
            if (body.equals(t.body) && !body.equals(t.hull)) {
                id = shipIdOf(t.hull);
            }
        }
        SHIP_IDS.put(body, id);
        return id;
    }

    private static final Map<java.util.UUID, Integer> SHIP_IDS = new java.util.HashMap<>();
    private static long shipIdsTick = Long.MIN_VALUE;

    /** Where formation {@code id}'s real ship's middle (its pose's position) is now; null with none built. */
    static net.minecraft.world.phys.Vec3 middle(int id) {
        ServerSubLevel sub = ships.get("battle-" + id);
        if (sub == null || sub.isRemoved()) {
            return null;
        }
        var p = sub.logicalPose().position();
        return new net.minecraft.world.phys.Vec3(p.x(), p.y(), p.z());
    }

    /** Whether formation {@code id}'s real ship has a player at its helm ({@link AirshipLink#piloted}). */
    static boolean piloted(int id) {
        ServerSubLevel sub = ships.get("battle-" + id);
        return sub != null && !sub.isRemoved() && AirshipLink.piloted(sub.getUniqueId());
    }

    private static SeaLanes.Size size(SableLink.Helm h) {
        return h.hull();
    }

    /** The footprint formation {@code h}'s ship would have at (x, z), at rest, bow along its helm's facing. */
    private static Ramming.Hull footprint(SableLink.Helm h, double x, double z) {
        double length = Math.max(1e-6, Math.hypot(h.faceX(), h.faceZ()));
        SeaLanes.Size size = size(h);
        return new Ramming.Hull(x, z, h.faceX() / length, h.faceZ() / length, size.length / 2.0, size.width / 2.0, 0, 0);
    }

    /** The ship kinds whose gun count was logged already. */
    private static final java.util.Set<String> TOLD_SIZES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Ships tried this many places abeam each side of a blocked formation before waiting for the next second. */
    private static final int MAX_SHIFT = 6;

    /** A Levitite air battle's side, as the stand-in Strategy Board its craft answer to: far off any real one. */
    static final int SIDE_BOARD = 29_000_000;

    /**
     * Where formation {@code h}'s ship would lie clear ({@link #clearAt}): where it is, else a beam and room at a time
     * abeam, nearest first, alternating sides; null if nowhere near is.
     */
    private static double[] clearSpot(SableLink.Helm h) {
        double length = Math.max(1e-6, Math.hypot(h.faceX(), h.faceZ()));
        double ax = -h.faceZ() / length;
        double az = h.faceX() / length;
        double step = size(h).width + ROOM;
        for (int i = 0; i <= 2 * MAX_SHIFT; i++) {
            double k = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * step; // 0, -1, +1, -2, +2 ...
            double x = h.x() + ax * k;
            double z = h.z() + az * k;
            if (clearAt(h, x, z)) {
                return new double[]{x, z};
            }
        }
        return null;
    }

    /** Builds formation {@code h}'s ship at (x, z); false if it couldn't be built there yet. Its soldiers board it ({@code RecruitsBattle#keepDeck}). */
    private static boolean build(ServerLevel level, String battle, SableLink.Helm h, double x, double z) {
        double length = Math.max(1e-6, Math.hypot(h.faceX(), h.faceZ()));
        SeaLanes.Ship hull = new SeaLanes.Ship(key(h), x, z, h.faceX() / length, h.faceZ() / length, 0, 0, true,
                size(h), "", "");
        if (h.airship()) {
            return buildAirship(level, battle, h, hull);
        }
        List<ShipHulls.Part> seaParts = ShipHulls.battle(size(h),
                net.minecraft.world.item.DyeColor.byId(h.sail()), net.minecraft.world.item.DyeColor.byId(h.stripe()));
        ServerSubLevel sub = SableShips.assemble(level, hull, TAG, seaParts, h.nation());
        if (sub == null) {
            return false;
        }
        long guns = ShipHulls.battle(size(h), net.minecraft.world.item.DyeColor.byId(h.sail()), net.minecraft.world.item.DyeColor.byId(h.stripe()))
                .stream().filter(p -> ShipHulls.gunOf(p.state()) != null).count();
        if (guns > 0 || TOLD_SIZES.add(size(h).id)) { // diagnostic: a gunless kind is told once, so a hull missing its guns shows
            RafasConquest.LOGGER.info("[guns] built {} ({}, {}, hull '{}') with {} guns", sub.getName(), size(h).id, size(h).type,
                    size(h).hull, guns);
        }
        CompoundTag tag = sub.getUserDataTag().copy();
        tag.putString(BATTLE, battle);
        sub.setUserDataTag(tag);
        // Else Sable unloads it once it touches a chunk not fully loaded, and it's built again: two ships blinking in and
        // out. Sable's own ticket type, as one of ours left in a save would be unknown to it on loading. Taking it away drops it.
        SubLevelContainer.getContainer(level).addForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        ships.put(key(h), sub);
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body != null && body.isValid()) {
            // Built bow to +z, it turns to its heading about the point it turns on (its centre of mass, aft of the middle
            // with the mast and sail), and moves so the middle of its hull is where its formation is.
            Pose3dc pose = sub.logicalPose();
            Vector3d middle = middle(sub);
            double ox = middle.x - pose.position().x();
            double oz = middle.z - pose.position().z();
            double cos = Math.cos(hull.yaw());
            double sin = Math.sin(hull.yaw());
            body.teleport(new Vector3d(x - (ox * cos + oz * sin), sub.getUserDataTag().getDouble("y"), z - (oz * cos - ox * sin)),
                    new Quaterniond().rotationY(hull.yaw()));
        }
        return true;
    }

    /** Turrets built this many a tick after their ship ({@link #buildTurrets}): an Anterres' 16 over 8 ticks. */
    private static final int TURRETS_A_TICK = 2;
    /** Ticks a turret is tried for (its spot not loaded, or something there) before it is given up. */
    private static final int TURRET_TRIES = 200;

    /** A ship's turret still to build: about {@code centre}, where its hull was built, its i-th, and all it needs then. */
    private static final class PendingTurret {
        final String ship;
        final ServerSubLevel hull;
        final net.minecraft.core.BlockPos centre;
        final List<ShipHulls.Part> parts;
        final int index;
        final String key;
        final double restYaw;
        final org.joml.Quaterniond base;
        final int lift;
        final rafasconquest.battle.AirCard card;
        final boolean handBuilt;
        final net.minecraft.core.BlockPos console;
        int tries;
        /** Not before this tick: the hull's teleport must have reached its pose before a turret is seated on it. */
        long from;
        /** Set for a racked missile or parked jet instead of a turret: the craft it is racked on, and a jet's nose and build. */
        @org.jetbrains.annotations.Nullable AirshipLink.Craft craft;
        boolean fighter;
        double nose;
        @org.jetbrains.annotations.Nullable List<ShipHulls.Part> jet;

        PendingTurret(String ship, ServerSubLevel hull, net.minecraft.core.BlockPos centre, List<ShipHulls.Part> parts, int index, String key,
                      double restYaw, @org.jetbrains.annotations.Nullable org.joml.Quaterniond base, int lift, rafasconquest.battle.AirCard card,
                      boolean handBuilt, @org.jetbrains.annotations.Nullable net.minecraft.core.BlockPos console) {
            this.ship = ship;
            this.hull = hull;
            this.centre = centre;
            this.parts = parts;
            this.index = index;
            this.key = key;
            this.restYaw = restYaw;
            this.base = base;
            this.lift = lift;
            this.card = card;
            this.handBuilt = handBuilt;
            this.console = console;
        }
    }

    private static final List<PendingTurret> pending = new ArrayList<>();

    /** Each tick: up to {@link #TURRETS_A_TICK} turrets built and put on their ships; a ship gone, its turrets with it. */
    private static void buildTurrets(ServerLevel level) {
        int built = 0;
        for (java.util.Iterator<PendingTurret> it = pending.iterator(); it.hasNext() && built < TURRETS_A_TICK; ) {
            PendingTurret p = it.next();
            if (p.hull.isRemoved() || ships.get(p.ship) != p.hull) {
                it.remove();
                continue;
            }
            if (level.getGameTime() < p.from) continue;
            ServerSubLevel body = SableShips.assembleAt(level, p.centre, p.parts);
            if (body == null) {
                if (++p.tries >= TURRET_TRIES) {
                    RafasConquest.LOGGER.warn("[turrets] {} given up: no room to build it at {} after {} ticks", p.key, p.centre.toShortString(), p.tries);
                    it.remove();
                }
                continue;
            }
            it.remove();
            built++;
            // Where it was built, in its hull's plot as the hull was built there (unturned: the plot's corner ox oy oz lies on centre).
            CompoundTag tag = p.hull.getUserDataTag();
            Vector3d shift = new Vector3d(tag.getInt("ox") - p.centre.getX(), tag.getInt("oy") - p.centre.getY(), tag.getInt("oz") - p.centre.getZ());
            if (p.craft != null) { // a missile or jet: racked, then onto its ship where it now flies
                MissileRacks.add(level, p.hull, body, p.craft.id, p.key, p.fighter, p.nose, p.jet, w -> new Vector3d(w).add(shift));
                p.craft.missilesLeft += p.fighter ? 0 : 1;
                Pose3dc pose = p.hull.logicalPose();
                MissileRacks.follow(level, p.hull, pose.position(), pose.orientation());
                continue;
            }
            AirTurrets.Turret t = AirTurrets.add(level, p.hull, body, p.key, p.restYaw, p.card.turretTurn, p.base, p.lift, w -> new Vector3d(w).add(shift));
            AirTurrets.seat(level, p.hull, t); // onto its ship where it now flies
            crew(level, p, body, t);
        }
    }

    /** Turret {@code t}'s guns given their crew: at its Weapons Console, else inside it. */
    private static void crew(ServerLevel level, PendingTurret p, ServerSubLevel turret, AirTurrets.Turret t) {
        if (!CannonLink.available()) {
            return;
        }
        BoundingBox3ic tb = turret.getPlot().getBoundingBox();
        List<net.minecraft.core.BlockPos> mounts = new ArrayList<>();
        CannonLink.fit(level, new net.minecraft.core.BlockPos(tb.minX(), tb.minY(), tb.minZ()),
                new net.minecraft.core.BlockPos(tb.maxX(), tb.maxY(), tb.maxZ()), mounts);
        for (net.minecraft.core.BlockPos mount : mounts) {
            BigGuns.addCrewed(level, p.hull.getUniqueId(), mount, SkyShips.facing(level, mount), p.card);
        }
        t.lead = SkyShips.lead(level, mounts);
        if (p.console != null) {
            BigGuns.console(level, t.lead, mounts, p.console); // two men, the battle's, at its Weapons Console
            return;
        }
        for (net.minecraft.core.BlockPos mount : mounts) {
            if (p.handBuilt) {
                BigGuns.turret(mount); // a builder's: two men to each gun, at its own posts inside the turret
            } else {
                BigGuns.share(t.lead, mount); // two men to a turret, the battle's, at its lead gun's posts
            }
        }
    }

    /**
     * An air battle's airship for formation {@code h}: its card's hull, balloon (in its nation's style, {@link
     * rafasconquest.style.AirBalloons#of}) and Big Cannons, each cannon assembled and worked by the two of its crew at its
     * posts ({@link BigGuns}); its keel at the battle's height, heading as {@code hull} does.
     */
    private static boolean buildAirship(ServerLevel level, String battle, SableLink.Helm h, SeaLanes.Ship hull) {
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(size(h).id);
        rafasconquest.style.AirBalloons.Style style = rafasconquest.style.AirBalloons.of(h.nation());
        // A broadside's or turreted ship's every gun (autocannons too, and a turreted one's turrets); a classic one's Big Cannons.
        List<rafasconquest.battle.AirGuns.Gun> guns = card == null ? List.of()
                : rafasconquest.battle.AirGuns.of(card).stream().filter(g -> g.big() || !card.style.isEmpty()).toList();
        List<rafasconquest.battle.AirGuns.Turret> turrets = card == null ? List.of() : rafasconquest.battle.AirGuns.turrets(card);
        rafasconquest.battle.Calibre calibre = card == null ? rafasconquest.battle.Calibre.MEDIUM : card.bigCalibre;
        boolean levitite = card != null && card.levitite();
        if (levitite) {
            style = rafasconquest.style.AirBalloons.Style.LEVITITE; // no balloon: its cores under its keel
        }
        List<ShipHulls.Part> parts = new ArrayList<>(SableLink.outfit(size(h), guns, turrets,
                levitite ? "levitite" : style == rafasconquest.style.AirBalloons.Style.RIDING ? "riding" : "hanging",
                net.minecraft.world.item.DyeColor.byId(h.sail()), net.minecraft.world.item.DyeColor.byId(h.stripe())));
        // A Levitite ship as a test one is (SkyShips.spawn): a carrier's flight deck, iron cased, its missiles in their
        // cells and a carrier's fighters parked on its deck, each a body of its own (the user's, 2026-11-26).
        boolean carrier = card != null && card.kind == rafasconquest.battle.AirCard.Kind.CARRIER;
        boolean handBuilt = card != null && ShipHulls.handBuilt(size(h).id); // its guns, turrets, missiles, jets and deck its own
        if (carrier && !handBuilt) {
            parts = rafasconquest.style.CarrierDeck.lay(parts);
        }
        if (levitite) {
            SableLink.encase(parts, net.minecraft.world.item.DyeColor.byId(h.sail()));
        }
        parts = new ArrayList<>(parts); // cut takes its turrets, missiles and jets out of it
        var sail = net.minecraft.world.item.DyeColor.byId(h.sail());
        var stripe = net.minecraft.world.item.DyeColor.byId(h.stripe());
        // A hand-built hull's missiles where its builder placed them, and its jets its builder's own builds, every one it
        // carries; a made carrier's jets its card's, on its deck.
        List<ShipHulls.Rack> racks = handBuilt ? ShipHulls.racks(size(h)) : List.of();
        List<List<ShipHulls.Part>> rackParts = ShipHulls.cut(parts, racks.stream().map(ShipHulls.Rack::cells).toList());
        List<List<ShipHulls.Part>> missiles = handBuilt
                ? ShipHulls.pick(racks, false, Integer.MAX_VALUE).stream().map(r -> ShipHulls.body(r, racks, rackParts)).toList()
                : levitite ? MissileRacks.parts(card, parts) : List.of();
        // A carrier's craft is the battle's for it (CarrierWings.deck), real or not: its ship parks only the jets it has left.
        AirshipLink.Craft deck = carrier ? AirshipLink.crafts.get(CarrierWings.deckId(battle, h.id())) : null;
        int aboard = handBuilt ? ShipHulls.pick(racks, true, Integer.MAX_VALUE).size() : card == null ? 0 : card.jets;
        int parkedLeft = deck == null ? aboard : CarrierWings.parked(deck.id, aboard);
        List<ShipHulls.Rack> jetRacks = ShipHulls.pick(racks, true, parkedLeft);
        List<List<ShipHulls.Part>> fighters = handBuilt ? jetRacks.stream().map(r -> ShipHulls.body(r, racks, rackParts)).toList()
                : parkedLeft > 0 ? rafasconquest.style.CarrierDeck.fighters(parkedLeft, sail, stripe) : List.of();
        // A hand-built hull's turrets cut out of it as they now are (cased in its colours), its guns the calibre built.
        List<ShipHulls.Turret> builtTurrets = card == null ? List.of() : ShipHulls.turrets(size(h));
        List<List<ShipHulls.Part>> turretParts = builtTurrets.isEmpty()
                ? turrets.stream().map(t -> SableLink.refit(SableLink.turret(t), calibre)).toList()
                : ShipHulls.cut(parts, builtTurrets.stream().map(ShipHulls.Turret::cells).toList());
        List<Double> restYaws = builtTurrets.isEmpty()
                ? turrets.stream().map(t -> t.facing() == rafasconquest.battle.AirGuns.Facing.AFT ? Math.PI : 0.0).toList()
                : builtTurrets.stream().map(ShipHulls.Turret::restYaw).toList();
        List<List<ShipHulls.Part>> loose = new ArrayList<>(turretParts);
        loose.addAll(missiles);
        loose.addAll(fighters);
        List<ServerSubLevel> looseBodies = new ArrayList<>();
        List<ShipHulls.Part> hullParts = ShipHulls.realMounts(handBuilt ? parts : SableLink.refit(parts, calibre));
        // Dorsal and Sponson turrets built upright and apart (after their losses are taken, as those are by where they stand).
        int[] lifts = ShipHulls.uprightAll(builtTurrets, loose, hullParts);
        // Its turrets built a few a tick after it (pending), not with it: an Anterres' 16 at once froze the server 2–4 s
        // (the user's, 2026-12-02). Built about the same spot, so it is kept low enough for them too.
        List<List<ShipHulls.Part>> turretGroups = new ArrayList<>(loose.subList(0, turretParts.size()));
        // A Levitite ship's missiles and jets likewise (the user's, 2026-12-02); others still built with it.
        List<List<ShipHulls.Part>> others = new ArrayList<>(loose.subList(turretParts.size(), loose.size()));
        int looseTop = loose.stream().flatMap(List::stream).mapToInt(ShipHulls.Part::y).max().orElse(0);
        double buildY = Math.min(h.air(), level.getMaxBuildHeight() - 1 - looseTop);
        ServerSubLevel sub = SableShips.assemble(level, hull, TAG, hullParts, h.nation(), buildY, levitite ? List.of() : others, looseBodies);
        if (sub == null) {
            return false;
        }
        net.minecraft.core.BlockPos centre = SableShips.lastCentre;
        if (levitite) {
            // Known to the missiles' and fighters' systems as a craft they fly nothing of (the battle steers it), its side
            // told by a board of its own, so missiles, flak and fighters know friend from foe.
            AirshipLink.Craft craft = deck != null ? deck : new AirshipLink.Craft(sub.getUniqueId(), card, 0);
            craft.body = sub.getUniqueId();
            craft.passive = true;
            craft.sail = (byte) h.sail();
            craft.stripe = (byte) h.stripe();
            craft.board = new net.minecraft.core.BlockPos(SIDE_BOARD + h.side(), 0, battle.hashCode());
            craft.last = new net.minecraft.world.phys.Vec3(hull.x(), h.air(), hull.z());
            AirshipLink.crafts.put(craft.id, craft);
            craft.missilesLeft = 0; // counted up as its missiles are built (buildTurrets)
            for (int i = 0; i < others.size(); i++) { // its missiles, then its parked fighters
                boolean fighter = i >= missiles.size();
                int jet = i - missiles.size(); // a hand-built jet keeps its nose and its build
                PendingTurret p = new PendingTurret(key(h), sub, centre, others.get(i), i, battle + "/" + key(h) + "@" + i, 0, null, 0, card, handBuilt, null);
                p.from = level.getGameTime() + 2;
                p.craft = craft;
                p.fighter = fighter;
                if (fighter && jet < jetRacks.size() && handBuilt) {
                    p.nose = jetRacks.get(jet).nose();
                    p.jet = fighters.get(jet);
                }
                pending.add(p);
            }
        }
        CompoundTag tag = sub.getUserDataTag().copy();
        tag.putString(BATTLE, battle);
        sub.setUserDataTag(tag);
        SubLevelContainer.getContainer(level).addForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        ships.put(key(h), sub);
        BoundingBox3ic hb = sub.getPlot().getBoundingBox();
        List<net.minecraft.core.BlockPos> consoles = handBuilt ? BigGuns.consoles(level, new net.minecraft.core.BlockPos(hb.minX(), hb.minY(), hb.minZ()),
                new net.minecraft.core.BlockPos(hb.maxX(), hb.maxY(), hb.maxZ())) : List.of();
        for (int i = 0; i < turretGroups.size(); i++) {
            PendingTurret p = new PendingTurret(key(h), sub, centre, turretGroups.get(i), i, battle + "/" + key(h) + "#" + i, restYaws.get(i),
                    i < builtTurrets.size() ? builtTurrets.get(i).mounting() : null, i < lifts.length ? lifts[i] : 0, card, handBuilt,
                    i < consoles.size() ? consoles.get(i) : null);
            p.from = level.getGameTime() + 2;
            pending.add(p);
        }
        if (card != null && CannonLink.available()) {
            BoundingBox3ic box = sub.getPlot().getBoundingBox();
            List<net.minecraft.core.BlockPos> mounts = new ArrayList<>();
            CannonLink.fit(level, new net.minecraft.core.BlockPos(box.minX(), box.minY(), box.minZ()),
                    new net.minecraft.core.BlockPos(box.maxX(), box.maxY(), box.maxZ()), mounts);
            for (net.minecraft.core.BlockPos mount : mounts) {
                var state = level.getBlockState(mount);
                net.minecraft.core.Direction along = state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                        ? state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                        : net.minecraft.core.Direction.SOUTH;
                BigGuns.addCrewed(level, sub.getUniqueId(), mount, along, card); // its crew are the battle's, at its posts
            }
        }
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body != null && body.isValid()) {
            // Turned to its heading about the point it turns on, its middle where its formation is and its keel (its lowest
            // block, less a riding balloon under it) at the battle's height; held there by steer.
            Pose3dc pose = sub.logicalPose();
            Vector3d middle = middle(sub);
            double ox = middle.x - pose.position().x();
            double oz = middle.z - pose.position().z();
            double cos = Math.cos(hull.yaw());
            double sin = Math.sin(hull.yaw());
            double y = pose.position().y() + h.air() - (middle.y + rafasconquest.style.AirBalloons.below(style));
            CompoundTag held = sub.getUserDataTag().copy();
            held.putDouble("y", y);
            held.putDouble("keel", rafasconquest.style.AirBalloons.below(style)); // its keel over its lowest block
            sub.setUserDataTag(held);
            Vector3d to = new Vector3d(hull.x() - (ox * cos + oz * sin), y, hull.z() - (oz * cos - ox * sin));
            Quaterniond turned = new Quaterniond().rotationY(hull.yaw());
            AirTurrets.follow(level, sub, to, turned); // its turrets with it, where they stand
            MissileRacks.follow(level, sub, to, turned); // and its racked missiles and parked fighters
            body.teleport(to, turned);
        }
        return true;
    }

    /**
     * Whether formation {@code h}'s ship, at (x, z), would lie clear of every other ship: with room to spare from its
     * own side's, and at least not in an enemy's (alongside one, near enough to board, is clear).
     */
    private static boolean clearAt(SableLink.Helm h, double x, double z) {
        Ramming.Hull at = footprint(h, x, z);
        for (Map.Entry<Integer, Ramming.Hull> e : hulls.entrySet()) {
            boolean own = sides.getOrDefault(e.getKey(), -1) == h.side();
            if (e.getKey() != h.id() && Ramming.overlap(at, e.getValue(), own ? ROOM / 2 : -0.25)) {
                return false;
            }
        }
        return true;
    }

    /** The ship's footprint now: the middle of its hull, its bow's heading, its size and velocity (none while it has no body yet). */
    private static Ramming.Hull hull(ServerSubLevel sub, SableLink.Helm h) {
        Pose3dc pose = sub.logicalPose();
        Vector3d bow = new Quaterniond(pose.orientation()).transform(new Vector3d(0, 0, 1));
        double flat = Math.max(1e-6, Math.hypot(bow.x, bow.z));
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        Vector3d v = body != null && body.isValid() ? body.getLinearVelocity(new Vector3d()) : new Vector3d();
        Vector3d middle = middle(sub);
        SeaLanes.Size size = size(h);
        return new Ramming.Hull(middle.x, middle.z, bow.x / flat, bow.z / flat, size.length / 2.0, size.width / 2.0, v.x, v.z);
    }

    /**
     * The middle of a ship's blocks, in the world. Not its pose's position: that is the point it turns about, its centre
     * of mass, a couple of blocks aft with the mast and sail.
     */
    private static Vector3d middle(ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        return sub.logicalPose().transformPosition(new Vector3d((box.minX() + box.maxX() + 1) / 2.0, box.minY(),
                (box.minZ() + box.maxZ() + 1) / 2.0));
    }

    /**
     * Sails for where its helm makes for, at its waterline, as a ship does ({@link FieldBattle#sail} for one that is only
     * numbers): it can't move sideways, only turn (at most {@link FieldBattle#TURN_RATE} a second) and go ahead along its
     * heading, or astern at half speed; it comes round toward its mark as it goes, slower the further it has to turn, so
     * it sails in an arc, backs to a place close astern, and once there comes round to lie as its helm says. It turns
     * away from ships of its own side it would foul, and drops back from one ahead of it. Grappled, it lies still.
     */
    private static void steer(ServerSubLevel sub, SableLink.Helm h, Map<Integer, SableLink.Helm> sailing, long time) {
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid() || AirshipLink.piloted(sub.getUniqueId())) {
            return; // its player flies it (Airships.pilot)
        }
        Pose3dc pose = sub.logicalPose();
        double y = sub.getUserDataTag().getDouble("y");
        Vector3d velocity = body.getLinearVelocity(new Vector3d());
        Vector3d spin = body.getAngularVelocity(new Vector3d());
        Ramming.Hull me = hulls.get(h.id());
        double heading = Math.atan2(me.dirX(), me.dirZ());
        net.minecraft.world.phys.Vec3 chase = h.airship() ? chase((ServerLevel) sub.getLevel(), sub, h, time) : null;
        if (RETURNING.contains(h.id()) && Math.hypot(me.x() - h.x(), me.z() - h.z()) <= SNAP) {
            RETURNING.remove(h.id()); // back on station: free to peel off again
        }
        // Floats on the swell: up and down with it, pulled back to it, and rolling and pitching with it. Grappled ships
        // ride it as one: each on the water under the middle of all those lashed together.
        double waterline;
        double[] slope;
        if (chase != null) { // up or down after the missile, as fast as it can climb
            waterline = Math.max(-h.speed(), Math.min(h.speed(), (chase.y - pose.position().y()) * PULL));
            slope = new double[]{0, 0};
        } else if (h.airship()) { // held level at its height: no swell in the air
            waterline = (y - pose.position().y()) * PULL;
            if (RETURNING.contains(h.id())) { // back up or down from a chase no faster than it chased
                waterline = Math.max(-h.speed(), Math.min(h.speed(), waterline));
            }
            slope = new double[]{0, 0};
        } else {
            double[] on = grappledMiddle(h, sailing);
            Swell.Ride ride = SableShips.ride(sub, on[0], on[1], me.dirX(), me.dirZ(), me.halfLength(), me.halfBeam(), time);
            waterline = ride.rise() + (y + ride.offset() - pose.position().y()) * PULL;
            slope = ride.slope();
        }
        if (h.lashed().stream().anyMatch(sailing::containsKey)) {
            // Grappled: it lies still alongside, or bow in, as it is.
            body.addLinearAndAngularVelocity(new Vector3d(0, waterline, 0).sub(velocity), SableShips.spinToward(pose, heading, spin, slope));
            return;
        }
        if (chase == null && !RETURNING.contains(h.id()) && Math.hypot(me.x() - h.x(), me.z() - h.z()) > SNAP && clearAt(h, h.x(), h.z())) {
            // Moved as it lies, so the middle of its hull is where its formation is.
            Vector3d to = new Vector3d(pose.position().x() + h.x() - me.x(), h.airship() ? pose.position().y() : y, pose.position().z() + h.z() - me.z());
            if (h.airship()) {
                AirTurrets.follow((ServerLevel) sub.getLevel(), sub, to, new Quaterniond(pose.orientation()));
                MissileRacks.follow((ServerLevel) sub.getLevel(), sub, to, new Quaterniond(pose.orientation()));
            }
            body.teleport(to, new Quaterniond(pose.orientation()));
            body.addLinearAndAngularVelocity(velocity.negate(), spin.negate());
            FLOWN.remove(h.id());
            return;
        }
        if (h.airship() && !h.line()) { // Thruster combat: free in 3D; Line combat's airships turn as sea ships do, below
            steerAir(sub, h, body, pose, me, velocity, spin, chase, sailing, time);
            return;
        }
        // Every other real ship but those it is grappled to or hooking: room to turn; those of its own side: to sail round.
        List<Ramming.Hull> others = new ArrayList<>();
        List<Ramming.Hull> allies = new ArrayList<>();
        for (SableLink.Helm o : sailing.values()) {
            Ramming.Hull hull = hulls.get(o.id());
            if (o.id() != h.id() && hull != null && !h.lashed().contains(o.id()) && !h.hooked().contains(o.id())) {
                others.add(hull);
                if (o.side() == h.side()) {
                    allies.add(hull);
                }
            }
        }
        double toX = chase != null ? chase.x : h.toX(), toZ = chase != null ? chase.z : h.toZ();
        double dx = toX - me.x();
        double dz = toZ - me.z();
        double d = Math.hypot(dx, dz);
        boolean there = chase == null && d <= FieldBattle.AT_PLACE;
        double[] round = there ? null : Ramming.detour(me, toX, toZ, allies);
        if (round != null) { // one of its own side across its way: it makes for a point off that ship's side
            dx = round[0] - me.x();
            dz = round[1] - me.z();
            d = Math.max(1e-6, Math.hypot(dx, dz));
        }
        double wantX = there ? h.faceX() : dx / d;
        double wantZ = there ? h.faceZ() : dz / d;
        boolean astern = !there && wantX * me.dirX() + wantZ * me.dirZ() < 0 && d <= FieldBattle.ASTERN_WITHIN;
        if (astern) {
            wantX = -wantX; // its stern toward it
            wantZ = -wantZ;
        }
        Vector3d away = crowding(me, h, sailing);
        if (!there && !astern && away.lengthSquared() > 0) {
            wantX += away.x; // going ahead, it turns away from those of its own side it would foul
            wantZ += away.z;
        }
        double giveWay = 1;
        double[] yielding = h.airship() && !there && !astern ? giveWay(me, h, sailing) : null;
        if (yielding != null) {
            wantX += yielding[0];
            wantZ += yielding[1];
            giveWay = yielding[2];
        }
        boolean sails = h.hull().propulsion == SeaLanes.Propulsion.SAIL;
        if (sails && !there && !astern) { // no closer to the wind than close-hauled, as FieldBattle.sail
            double length = Math.max(1e-9, Math.hypot(wantX, wantZ));
            double[] can = rafasconquest.battle.Wind.steer(wantX / length, wantZ / length, me.dirX(), me.dirZ(), h.wind());
            wantX = can[0];
            wantZ = can[1];
        }
        double off = wrap(Math.atan2(wantX, wantZ) - heading);
        double pace = there ? 0 : Math.min(astern ? h.speed() / 2 : h.speed(), d * PULL) * Math.max(FieldBattle.MIN_WAY, Math.cos(off));
        if (sails && pace > 0) {
            pace *= rafasconquest.battle.Wind.pace(me.dirX(), me.dirZ(), h.wind());
        }
        pace = (astern ? -pace : pace) * giveWay;
        if (Ramming.turnFouls(me, off, others)) {
            pace = -h.speed() / 2; // no room to come round: astern, straight, until there is
            off = 0;
        }
        // Drops back from one of its own side ahead of it, goes on from one astern: along its heading, never sideways.
        pace += (away.x * me.dirX() + away.z * me.dirZ()) * SPREAD;
        pace = Math.max(-h.speed() / 2, Math.min(h.speed(), pace));
        double turn = Math.max(-FieldBattle.TURN_RATE, Math.min(FieldBattle.TURN_RATE, off)) / SableShips.TURN;
        Vector3d want = new Vector3d(me.dirX() * pace, waterline, me.dirZ() * pace);
        if (h.hooked().stream().anyMatch(sailing::containsKey) && d > 1e-6) {
            // Its grapple lines haul it toward its place alongside, any way they pull, sideways too.
            double haul = Math.min(FieldBattle.HAUL_SPEED, d * PULL);
            want.add(dx / d * haul, 0, dz / d * haul);
        }
        body.addLinearAndAngularVelocity(want.sub(velocity), SableShips.spinToward(pose, heading + turn, spin, slope));
    }

    /** Airships' agreements over who passes over whom ({@link rafasconquest.battle.AirPassing}), shared by every battle ship. */
    private static final rafasconquest.battle.AirPassing PASSING = new rafasconquest.battle.AirPassing();
    /** The velocity each airship was last flown at (its momentum, so gravity never builds up), by formation id. */
    private static final Map<Integer, double[]> FLOWN = new HashMap<>();
    /** Each levitite battle ship's lean (AirHelm.lean), kept with its momentum. */
    private static final Map<Integer, double[]> LEAN = new HashMap<>();
    /** Below this (blocks a second across) an airship isn't under way, and lies as its helm wants rather than along its course. */
    private static final double UNDER_WAY = 2;
    /** Blocks over its clearance an airship keeps when it jinks down. */
    private static final double JINK_ROOM = 6;

    /**
     * Flies airship {@code h} in 3D (the user's, 2026-11-26), as a levitite hull flies: any way at once, no turning circle,
     * its velocity changed only as fast as its card's acceleration. It makes for where its admiral sends it, at the height
     * he wants it (or after the missile it chases), easing in to stop there, never nearer the ground than its clearance.
     * Every ship it would foul, of either side, it passes over or under as agreed with it ({@link rafasconquest.battle.AirPassing});
     * it never backs away. Its bow turns to its course while under way, else as its helm wants it to lie.
     */
    private static void steerAir(ServerSubLevel sub, SableLink.Helm h, RigidBodyHandle body, Pose3dc pose, Ramming.Hull me, Vector3d velocity,
                                 Vector3d spin, @org.jetbrains.annotations.Nullable net.minecraft.world.phys.Vec3 chase,
                                 Map<Integer, SableLink.Helm> sailing, long time) {
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(h.hull().id);
        Air mine = airs.get(h.id());
        double keelOff = sub.getUserDataTag().getDouble("keel");
        double climb = chase != null ? h.speed() : card == null ? 9 : card.climb;
        double accel = card == null ? 0 : card.accel;
        double gx = chase != null ? chase.x : h.toX(), gz = chase != null ? chase.z : h.toZ();
        // Where its lowest block makes for: its keel at the wanted height, or the missile at its middle.
        double goal = chase != null ? chase.y - (mine.top() - mine.bottom()) / 2 : (Double.isNaN(h.toAir()) ? h.air() : h.toAir()) - keelOff;
        double dx = gx - me.x(), dz = gz - me.z(), far = Math.hypot(dx, dz);
        boolean there = chase == null && far <= FieldBattle.AT_PLACE;
        double pace = there ? 0 : arrive(h.speed(), accel, far);
        double vx = far < 1e-6 ? 0 : dx / far * pace, vz = far < 1e-6 ? 0 : dz / far * pace;
        List<rafasconquest.battle.AirPassing.Flier> others = new ArrayList<>();
        for (SableLink.Helm o : sailing.values()) {
            Air air = airs.get(o.id());
            Ramming.Hull hull = hulls.get(o.id());
            if (o.id() != h.id() && air != null && hull != null) {
                others.add(flier(o.id(), hull, air));
            }
        }
        rafasconquest.battle.AirPassing.Way way = PASSING.pass(flier(h.id(), me, mine), vx, vz, climb, others, time);
        double floor = Airships.ground((ServerLevel) sub.getLevel(), me.x(), me.z()) + (card == null ? 12 : card.clearance) - keelOff;
        double bottom = Math.max(floor, Math.min(way.high(), Math.max(way.low(), goal)));
        double rise = bottom - mine.bottom();
        double vy = Math.signum(rise) * arrive(climb, accel, Math.abs(rise));
        double[] wanted = {way.vx(), vy, way.vz()};
        // HighFleet's dodge here too, as a flown ship's (Airships; the user's, 2026-11-27): a volley dancer, its guns
        // reloading, jinks across its foe's line and bobs, at its battle pace; never down into its clearance.
        // shortcut: it may jink into a ship beside it (AirPassing agreed its way before the dodge); keep it inside the way if seen.
        net.minecraft.world.phys.Vec3 foe = chase == null ? foeOf(sub.getUniqueId()) : null;
        if (foe != null && card != null && card.levitite()
                && rafasconquest.battle.Temperament.of(card, sub.getUniqueId()) == rafasconquest.battle.Temperament.VOLLEY_DANCER && BigGuns.reloading(sub.getUniqueId())) {
            double[] dodge = Airships.jink(sub.getUniqueId(), h.speed(), climb, me.x(), me.z(), foe.x, foe.z, time);
            wanted[0] += dodge[0];
            wanted[1] += dodge[1] < 0 && mine.bottom() + dodge[1] < floor + JINK_ROOM ? 0 : dodge[1];
            wanted[2] += dodge[2];
        }
        double[] had = FLOWN.getOrDefault(h.id(), new double[]{velocity.x, velocity.y, velocity.z});
        double[] took = rafasconquest.battle.AirHelm.steer(accel, had, wanted, 1 / 20.0);
        FLOWN.put(h.id(), took);
        // A levitite hull lists and pitches to its thrust (AirHelm.lean); others kept level.
        double[] lean = card != null && card.levitite()
                ? LEAN.compute(h.id(), (k, was) -> rafasconquest.battle.AirHelm.lean(was == null ? new double[]{0, 0} : was, had, took, 1 / 20.0))
                : new double[]{0, 0};
        double heading = Math.atan2(me.dirX(), me.dirZ());
        double yaw = Math.hypot(took[0], took[2]) > UNDER_WAY ? Math.atan2(took[0], took[2])
                : there ? Math.atan2(h.faceX(), h.faceZ()) : heading;
        double turn = Math.max(-FieldBattle.TURN_RATE, Math.min(FieldBattle.TURN_RATE, wrap(yaw - heading))) / SableShips.TURN;
        body.addLinearAndAngularVelocity(new Vector3d(took[0], took[1], took[2]).sub(velocity),
                SableShips.spinToward(pose, heading + turn, spin, lean));
    }

    /** The speed (at most {@code top}) to close {@code far} blocks and stop there with {@code accel} to brake (0: at once). */
    private static double arrive(double top, double accel, double far) {
        double pace = Math.min(top, far * rafasconquest.battle.AirHelm.CATCH_UP);
        return accel > 0 ? Math.min(pace, Math.sqrt(accel * far)) : pace;
    }

    private static rafasconquest.battle.AirPassing.Flier flier(int id, Ramming.Hull hull, Air air) {
        return new rafasconquest.battle.AirPassing.Flier(id, hull.x(), hull.z(), hull.vx(), hull.vz(), air.bottom(), air.top(),
                Math.hypot(hull.halfLength(), hull.halfBeam()));
    }

    /** A light ship's chase: the missile it peeled off after, and the tick it gives up and makes back for its place. */
    private record Chase(rafasconquest.battle.Missiles.Missile missile, long until) {
    }

    /** Light ships chasing a missile, by formation; and those making back for their place since, not to peel off again till there. */
    private static final Map<Integer, Chase> CHASES = new HashMap<>();
    private static final Set<Integer> RETURNING = new HashSet<>();
    /** How far off (blocks) a light ship sees a missile to peel off after; and the shortest and longest chase, in seconds, each as likely. */
    private static final double CHASE_REACH = 300;
    private static final int CHASE_LEAST = 9, CHASE_MOST = 15;

    /**
     * Where light airship {@code h} makes for after an enemy missile (the user's, 2026-11-26): it peels off after the
     * nearest heat-seeker within {@link #CHASE_REACH} and chases it for {@link #CHASE_LEAST} to {@link #CHASE_MOST}
     * seconds, or until it is down, then makes back for its place (the ship it was fighting) before it peels off again.
     * Null when it isn't chasing. shortcut: flies straight at the missile, no lead; lead it if they never meet.
     */
    @org.jetbrains.annotations.Nullable
    private static net.minecraft.world.phys.Vec3 chase(ServerLevel level, ServerSubLevel sub, SableLink.Helm h, long time) {
        Chase c = CHASES.get(h.id());
        if (c != null && (time >= c.until() || !LevititeMissiles.flying(c.missile()))) {
            CHASES.remove(h.id());
            RETURNING.add(h.id());
            c = null;
        }
        if (c == null) {
            rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(h.hull().id);
            if (RETURNING.contains(h.id()) || card == null || !card.light()) {
                return null;
            }
            var at = sub.logicalPose().position();
            rafasconquest.battle.Missiles.Missile m = LevititeMissiles.nearestEnemyMissile(sub.getUniqueId(),
                    new net.minecraft.world.phys.Vec3(at.x(), at.y(), at.z()), CHASE_REACH);
            if (m == null) {
                return null;
            }
            c = new Chase(m, time + 20L * (CHASE_LEAST + level.random.nextInt(CHASE_MOST - CHASE_LEAST + 1)));
            CHASES.put(h.id(), c);
        }
        return new net.minecraft.world.phys.Vec3(c.missile().x, c.missile().y, c.missile().z);
    }

    /**
     * Where ship {@code h} rides the swell: under its own middle, or, grappled, under the middle of every ship lashed
     * to it and to those (so they heave, roll and pitch as one).
     */
    private static double[] grappledMiddle(SableLink.Helm h, Map<Integer, SableLink.Helm> sailing) {
        Set<Integer> group = new HashSet<>(Set.of(h.id()));
        List<SableLink.Helm> todo = new ArrayList<>(List.of(h));
        while (!todo.isEmpty()) {
            for (int id : todo.remove(todo.size() - 1).lashed()) {
                SableLink.Helm o = sailing.get(id);
                if (o != null && group.add(id)) {
                    todo.add(o);
                }
            }
        }
        double x = 0;
        double z = 0;
        for (int id : group) {
            Ramming.Hull hull = hulls.get(id);
            x += hull.x();
            z += hull.z();
        }
        return new double[]{x / group.size(), z / group.size()};
    }

    /** How far ahead an airship looks for another it would strike, seconds, and how often in that time. */
    static final double LOOK_SECONDS = 4;
    private static final int LOOKS = 4;
    /** Airships whose keels fly at least this far apart pass over and under each other: no need to give way. */
    static final double PASS_OVER = 16;
    /** A ship giving way slows to no less than this share of its way, the nearer the strike the slower. */
    private static final double YIELD_PACE = 0.25;

    /**
     * Airship {@code h} giving way to another real airship it would strike within {@link #LOOK_SECONDS}, both flying on
     * as they are (velocity and heading), if that one lies ahead of it: {turnX, turnZ, paceShare}, a turn to its (-z, x)
     * hand (so two meeting bow to bow both turn the same way and pass side to side) and how much of its way it keeps.
     * Null with none to give way to: one astern of it gives way instead. The earliest strike counts.
     */
    @org.jetbrains.annotations.Nullable
    private static double[] giveWay(Ramming.Hull me, SableLink.Helm h, Map<Integer, SableLink.Helm> sailing) {
        double soonest = Double.MAX_VALUE;
        for (SableLink.Helm o : sailing.values()) {
            Ramming.Hull other = hulls.get(o.id());
            if (o.id() == h.id() || other == null || h.lashed().contains(o.id()) || h.hooked().contains(o.id())
                    || !o.airship() || Math.abs(o.air() - h.air()) >= PASS_OVER) {
                continue;
            }
            if ((other.x() - me.x()) * me.dirX() + (other.z() - me.z()) * me.dirZ() <= 0) {
                continue; // astern of it: that one gives way
            }
            for (int i = 1; i <= LOOKS && i * LOOK_SECONDS / LOOKS < soonest; i++) {
                double t = i * LOOK_SECONDS / LOOKS;
                if (Ramming.overlap(ahead(me, t), ahead(other, t), ROOM)) {
                    soonest = t;
                    break;
                }
            }
        }
        if (soonest == Double.MAX_VALUE) {
            return null;
        }
        return new double[]{-me.dirZ(), me.dirX(), YIELD_PACE + (1 - YIELD_PACE) * soonest / LOOK_SECONDS};
    }

    /** A ship's footprint {@code t} seconds on, flying as it is. */
    private static Ramming.Hull ahead(Ramming.Hull s, double t) {
        return new Ramming.Hull(s.x() + s.vx() * t, s.z() + s.vz() * t, s.dirX(), s.dirZ(), s.halfLength(), s.halfBeam(), s.vx(), s.vz());
    }

    /** An angle brought to between -pi and pi. */
    private static double wrap(double angle) {
        return Math.atan2(Math.sin(angle), Math.cos(angle));
    }

    /**
     * Away from each ship of its own side whose hull, with room round it, overlaps its own: the sum of the ways from
     * each of them to it (side by side and centred alike, abeam, the first of them one way and the other the other).
     */
    private static Vector3d crowding(Ramming.Hull me, SableLink.Helm h, Map<Integer, SableLink.Helm> sailing) {
        Vector3d away = new Vector3d();
        for (SableLink.Helm o : sailing.values()) {
            if (o.id() == h.id() || o.side() != h.side()) {
                continue;
            }
            Ramming.Hull other = hulls.get(o.id());
            if (!Ramming.overlap(me, other, ROOM / 2)) {
                continue;
            }
            double ox = me.x() - other.x();
            double oz = me.z() - other.z();
            double d = Math.hypot(ox, oz);
            double side = h.id() < o.id() ? 1 : -1;
            away.add(d < 1e-6 ? -me.dirZ() * side : ox / d, 0, d < 1e-6 ? me.dirX() * side : oz / d);
        }
        return away;
    }
}
