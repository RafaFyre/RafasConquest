package rafasconquest.bridge;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rafasconquest.RafasConquest;
import rafasconquest.battle.AirCard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Big Cannons on our airships worked by their crews, as a gunship's Medium Cannons are ({@code MediumCannonEntity}): two
 * Recruits siege engineers at each gun, held at their posts as the ship moves. The gunner lays the gun on its mark a
 * little each tick and fires it once laid; the loader reloads it after each shot. Without its gunner a gun is never
 * laid or fired; without its loader it is never reloaded. Its mark: the test order ({@link #order}), else its ship's
 * ordered target ({@link AirshipLink}), else the gunner's own target.
 */
public final class BigGuns {
    /** How fast a gunner lays the gun, degrees a tick, and how near the mark it must be laid to fire (as a Medium Cannon's). */
    private static final float SLEW = 3, ON = 0.5f;
    /** How near its turret must bring a turret gun round to fire (degrees): a jointed body settles less finely than a mount. */
    private static final float TURRET_ON = 1;
    /**
     * Ticks to reload, and the gun's swing either side of where it points at rest (degrees), so it never fires through
     * its own ship. shortcut: guesses, until tuned in game.
     */
    private static final int RELOAD = 20 * 8;
    /** How far (blocks) an autocannon looks for a fighter or missile to fire on. */
    static final double AA_REACH = 220;
    /**
     * HighFleet's guns (the user's, 2026-11-29): each mount holds a magazine, fires out of it at its fire rate, and its
     * loader puts a round back in every reload (its calibre's reload). Fire rates: big cannons 2 a second, autocannons 8
     * (ticks between shots; an autocannon's alternate 2 and 3). shortcut: reload rates are the calibres' old reloads, until tuned.
     */
    private static final int MAIN_FIRE = 10;
    /** An autocannon's magazine (the user's, 2026-11-28); Airships' uncrewed mounts still refill theirs whole in {@link #AUTO_REFILL}. */
    public static final int MAGAZINE = 48, AUTO_REFILL = 20 * 5;
    /** A captain's autocannons are solved this often (ticks), not {@link #AIM_EVERY}: fast enough to stay on a missile. */
    private static final int AUTO_AIM_EVERY = 2;
    /** A captain's gun bears within this many degrees of its shot: AutoRounds sends such shots off on their exact solution (its ON_SOLUTION). */
    private static final double CAPTAIN_ON = 10;
    private static final float ARC = 70;
    /** A crewman further than this from their post is put back on it. */
    private static final double OFF_POST = 2;

    /**
     * One gun: its ship, its mount and its crew's posts (in its ship's plot: the gunner two blocks behind the breech, the
     * loader beside him), its card, its swing at rest, and its state.
     */
    static final class Gun {
        final UUID ship;
        final BlockPos mount;
        BlockPos gunnerPost;
        BlockPos loaderPost;
        final AirCard card;
        final float restYaw;
        /** An autocannon: a round a shot, fired and fed fast. */
        final boolean auto;
        /** Its calibre class, read from its blocks: how fast it is laid and reloaded, and the shell its crew loads. */
        rafasconquest.battle.Calibre calibre = rafasconquest.battle.Calibre.MEDIUM;
        /**
         * Its part in its ship's volley (levitite gunships): whether it bears on its mark and is laid and loaded, ticks it
         * has held so, ticks left of its red aim warning before it fires (0: not warned), and where it is aimed.
         */
        boolean armed, ready;
        int held, aim;
        Vec3 mark;
        /** Whether it is laid on a fighter or a missile now (an autocannon's): it fires as it bears, out of its ship's volley. */
        boolean air;
        float yaw, pitch;
        /** The last aim solution (yaw, pitch), kept between {@link #AIM_EVERY} solves; null: nothing to lay on. */
        float[] want;
        /** Diagnostic: its last round logged ({@link #traceRound}), and when it was fired. */
        UUID round;
        long roundAt;
        UUID gunner, loader;
        /** Ticks till it may fire again (its fire rate), and till its loader puts the next round in its magazine. */
        int reload, fill;
        boolean loaded = true;
        /** Rounds in its magazine (the one in its breech too), and how many it holds. */
        final int cap;
        int rounds;
        /** Whether its crew are mustered here (a test airship's); else a battle's, the soldiers standing at its posts ({@link #addCrewed}). */
        boolean musters = true;
        /** A turret's other guns are worked by its lead gun's crew, two to a turret (the user's rule, 2026-11-25); null: its own. */
        Gun lead;
        /** A turret's gun: it keeps its yaw in the housing and lays only its elevation; the turret turns it ({@link AirTurrets}). */
        boolean turret;
        /** A turret gun's last solved bore (world, unit), laid again each tick as the turret turns under it; null: none. */
        org.joml.Vector3d bore;
        /** The bore solved before {@link #bore}, and the game ticks each was solved on: how fast its aim swings. */
        org.joml.Vector3d lastBore;
        long boreAt, lastBoreAt;
        /** Whether its last solve reached its mark (else it was laid to throw as far as it can, and can't hit). */
        boolean reaches;
        /** The highest it is laid (degrees), once its turret is known ({@link #top}); null: not yet. */
        Float top;
        /** When {@link #top} may next look for its turret. */
        long topAt;

        Gun(UUID ship, BlockPos mount, Direction along, AirCard card, float restYaw, float pitch, boolean auto) {
            this.auto = auto;
            this.cap = this.rounds = auto ? MAGAZINE : card.magazine;
            this.ship = ship;
            this.mount = mount;
            this.gunnerPost = mount.relative(along.getOpposite(), 2);
            this.loaderPost = gunnerPost.relative(along.getClockWise());
            this.card = card;
            this.restYaw = restYaw;
            this.yaw = restYaw;
            this.pitch = pitch;
        }
    }

    static final Map<BlockPos, Gun> guns = new HashMap<>();
    /** A test order for every gun: fire on this (null: each at its ship's target, else its gunner's own). */
    private static Vec3 order;

    private BigGuns() {
    }

    /** Every gun fires on {@code at}, or (null) on its own target again. How many guns. */
    public static int order(Vec3 at) {
        order = at;
        return guns.size();
    }

    /** The assembled gun on {@code mount}, aboard {@code ship}, pointing {@code along} at rest, gets its crew of two. */
    static void add(ServerLevel level, UUID ship, BlockPos mount, Direction along, AirCard card) {
        CannonLink.Gun gun = CannonLink.gun(level, mount);
        if (gun != null) {
            Gun g = new Gun(ship, mount, along, card, gun.yaw(), gun.pitch(), gun.auto());
            g.calibre = CannonLink.calibre(level, mount);
            guns.put(mount, g);
        }
    }

    /**
     * As {@link #add}, for a battle's airship: its crew are none of ours but the battle's soldiers put at its posts
     * ({@code SeaLanes.Size.posts}, the same two places), taken on as they come to stand there.
     */
    static void addCrewed(ServerLevel level, UUID ship, BlockPos mount, Direction along, AirCard card) {
        add(level, ship, mount, along, card);
        Gun g = guns.get(mount);
        if (g != null) {
            g.musters = false;
        }
    }

    /** The gun on {@code follower} is worked by the crew of the gun on {@code lead} (a turret's). */
    static void share(BlockPos lead, BlockPos follower) {
        Gun l = guns.get(lead), f = guns.get(follower);
        if (l != null && f != null) {
            l.turret = f.turret = true;
            if (l != f) {
                f.lead = l;
            }
        }
    }

    /**
     * The gun on {@code mount} is a hand-built turret's, worked by two men of its own (the user's, 2026-11-27): it lays only
     * its elevation as the turret turns it, its loader between its gunner and its mount, inside the turret (ShipHulls' posts).
     */
    static void turret(BlockPos mount) {
        Gun g = guns.get(mount);
        if (g != null) {
            g.turret = true;
            g.loaderPost = new BlockPos((mount.getX() + g.gunnerPost.getX()) / 2, mount.getY(), (mount.getZ() + g.gunnerPost.getZ()) / 2);
        }
    }

    /**
     * A Levitite turret worked from afar (the user's, 2026-12-02): its guns are its lead gun's two men's, who stand at the
     * Weapons Console {@code console} (in its hull's plot), not in the turning turret.
     */
    static void console(ServerLevel level, BlockPos lead, java.util.Collection<BlockPos> mounts, BlockPos console) {
        Gun g = guns.get(lead);
        net.minecraft.world.level.block.state.BlockState state = level.getBlockState(console);
        if (g == null || !(state.getBlock() instanceof rafasconquest.content.WeaponsConsoleBlock)) {
            return;
        }
        mounts.forEach(m -> share(lead, m));
        g.turret = true;
        // In front of it (the user's, 2026-12-02: never on top): its slope's side if that is free, else the first free
        // side round it, so a wall, the helm or another console there can't push its men up onto it.
        net.minecraft.core.Direction looks = state.getValue(rafasconquest.content.WeaponsConsoleBlock.FACING);
        net.minecraft.core.Direction side = looks.getOpposite();
        for (net.minecraft.core.Direction d : new net.minecraft.core.Direction[]{looks.getOpposite(), looks.getClockWise(), looks.getCounterClockWise(), looks}) {
            if (room(level, console.relative(d))) {
                side = d;
                break;
            }
        }
        g.gunnerPost = console.relative(side);
        net.minecraft.core.Direction beside = side.getOpposite().getClockWise(); // his right, looking at the console
        g.loaderPost = room(level, g.gunnerPost.relative(beside)) ? g.gunnerPost.relative(beside)
                : room(level, g.gunnerPost.relative(beside.getOpposite())) ? g.gunnerPost.relative(beside.getOpposite()) : g.gunnerPost;
    }

    /** Whether a man can stand at {@code pos} in a hull's plot: it and the block over it open, a floor under it. */
    private static boolean room(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }

    /** The Weapons Consoles in a hull's plot box, in {@link rafasconquest.style.ShipHulls#CONSOLE_ORDER}: the i-th works its i-th turret. */
    static List<BlockPos> consoles(ServerLevel level, BlockPos min, BlockPos max) {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            if (level.getBlockState(p).getBlock() instanceof rafasconquest.content.WeaponsConsoleBlock) {
                out.add(p.immutable());
            }
        }
        out.sort(rafasconquest.style.ShipHulls.CONSOLE_ORDER);
        return out;
    }

    /**
     * How far (radians, right-handed about its up) the turret {@code turret} must still turn to bring the gun on {@code
     * mount} onto its solved shot; NaN with no shot solved.
     */
    static double turnLeft(BlockPos mount, org.joml.Quaterniondc turret) {
        Gun g = mount == null ? null : guns.get(mount);
        return g == null || g.bore == null || g.gunner == null && !AirshipLink.captained(g.ship) ? Double.NaN : rafasconquest.battle.Ballistics.turretError(turret, g.restYaw, g.bore);
    }

    /**
     * How fast (radians a second, right-handed about unit {@code up}) the lead gun on {@code mount}'s solved bore swings
     * about its turret's up, from its last two solves; 0 with none, or across a jump (a new mark) or a long gap.
     */
    static double boreSpin(BlockPos mount, org.joml.Vector3dc up) {
        Gun g = mount == null ? null : guns.get(mount);
        if (g == null || g.bore == null || g.lastBore == null) {
            return 0;
        }
        long dt = g.boreAt - g.lastBoreAt;
        double turned = rafasconquest.battle.Ballistics.turnAbout(up, g.lastBore, g.bore);
        return dt <= 0 || dt > 2 * AIM_EVERY || Math.abs(turned) > 0.5 ? 0 : turned * 20 / dt;
    }

    /** Diagnostic: the gun on {@code mount}'s wanted and laid elevation, its highest, and its bore off its turret's {@code up}. */
    static String aimReport(BlockPos mount, org.joml.Vector3dc up) {
        Gun g = mount == null ? null : guns.get(mount);
        if (g == null) {
            return "no gun";
        }
        String off = g.bore == null ? "no bore" : String.format("bore %.0f° off its axis", Math.toDegrees(g.bore.angle(up)));
        return String.format("pitch wanted %s laid %.0f (top %s), %s", g.want == null ? "-" : String.format("%.0f", g.want[1]), g.pitch,
                g.top == null ? "card " + g.card.maxElevation : String.format("%.0f", g.top), off);
    }

    /**
     * The highest gun {@code g} is laid (degrees): its card's; a Dorsal or Sponson turret's gun as high as Big Cannons'
     * mount lets it (straight out of a Sponson's side is its zenith: at the card's 60° it could never bear there).
     */
    private static float top(ServerLevel level, Gun g) {
        if (g.top == null && g.turret && level.getGameTime() >= g.topAt) {
            g.topAt = level.getGameTime() + 20; // its turret not built yet: looked for again in a second, not every tick
            Boolean turned = AirTurrets.turnedAt(level, g.mount);
            float most = turned == null ? Float.NaN : CannonLink.maxElevation(level, g.mount);
            if (turned != null && !Float.isNaN(most)) {
                // Big Cannons' own limit, which it holds the barrel to whatever we lay: so our laid pitch is the real one
                g.top = turned ? most : (float) g.card.maxElevation;
                if (turned) {
                    RafasConquest.LOGGER.info("[guns] turned turret's {} at {} lays up to {}° ({})", g.auto ? "autocannon" : "cannon",
                            g.mount.toShortString(), g.top, CannonLink.describe(level, g.mount));
                }
            }
        }
        return g.top == null ? (float) g.card.maxElevation : g.top;
    }

    /** Whether soldier {@code id} works a gun now. */
    static boolean crewman(UUID id) {
        for (Gun g : guns.values()) {
            if (id.equals(g.gunner) || id.equals(g.loader)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the gun on {@code mount} has its gunner (a turret's lead gun: then the turret is turned). */
    static boolean manned(BlockPos mount) {
        Gun g = guns.get(mount);
        return g != null && g.gunner != null;
    }

    /** Whether the gun on {@code mount} is an autocannon (a turret's lead gun: the turret turns fast). */
    static boolean auto(BlockPos mount) {
        Gun g = mount == null ? null : guns.get(mount);
        return g != null && g.auto;
    }

    /** Ship {@code id}'s (or body {@code body}'s) autocannons: {rounds left in their magazines, how many, its big guns' rounds, and what their magazines hold}. */
    static int[] autoRounds(UUID id, UUID body) {
        int[] n = new int[4];
        for (Gun g : guns.values()) {
            if (g.ship.equals(id) || g.ship.equals(body)) {
                if (g.auto) {
                    n[0] += g.rounds;
                    n[1]++;
                } else {
                    n[2] += g.rounds;
                    n[3] += g.cap;
                }
            }
        }
        return n;
    }

    /** Where the gun on {@code mount} is laid if it is on a fighter or missile now (its turret swings to it), else null. */
    static Vec3 airMark(BlockPos mount) {
        Gun g = mount == null ? null : guns.get(mount);
        return g != null && g.air ? g.mark : null;
    }

    /** Ship {@code id}'s (or body {@code body}'s) crewed guns, said shortly: how many, manned, laid on a mark, and loaded. */
    static String report(UUID id, UUID body) {
        int all = 0, manned = 0, aimed = 0, loaded = 0;
        for (Gun g : guns.values()) {
            if (g.ship.equals(id) || g.ship.equals(body)) {
                all++;
                manned += g.gunner != null ? 1 : 0;
                aimed += g.want != null ? 1 : 0;
                loaded += g.loaded ? 1 : 0;
            }
        }
        return all + " crewed guns, " + manned + " manned, " + aimed + " with a shot, " + loaded + " loaded";
    }

    /** What ship {@code ship}'s guns fire on: the test order, else the ship its crews were ordered to fire on; or null. */
    static Vec3 mark(ServerLevel level, UUID ship) {
        return order != null ? order : AirshipLink.aimOf(level, ship);
    }

    /**
     * The soldier nearest {@code post} (in the plot) who works no gun yet, engineers first (the battle made its gunners
     * engineers), or null. Looked for wide: an airship's crew are put aboard two blocks high (a turret's land on its roof)
     * and drift on deck, so a 1.5-block look found none and the guns stood unworked.
     */
    private static UUID standingAt(ServerLevel level, BlockPos post) {
        Vec3 at = SableLink.outOfPlot(level, Vec3.atBottomCenterOf(post));
        AbstractRecruitEntity best = null;
        double nearest = Double.MAX_VALUE;
        for (AbstractRecruitEntity man : level.getEntitiesOfClass(AbstractRecruitEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(3, 4, 3))) {
            if (!man.isAlive() || crewman(man.getUUID())) {
                continue;
            }
            double d = man.distanceToSqr(at) + (man.getType() == ModEntityTypes.SIEGE_ENGINEER.get() ? 0 : 1000);
            if (d < nearest) {
                nearest = d;
                best = man;
            }
        }
        return best == null ? null : best.getUUID();
    }

    /** Ship {@code ship}'s crewmen alive (entity ids) and how many it should have. */
    static int[] crew(ServerLevel level, UUID ship, int[] count) {
        List<Integer> ids = new ArrayList<>();
        for (Gun g : guns.values()) {
            if (g.ship.equals(ship) && g.lead == null) {
                count[0] += 2;
                for (UUID u : new UUID[]{g.gunner, g.loader}) {
                    Entity e = u == null ? null : level.getEntity(u);
                    if (e != null && e.isAlive()) {
                        ids.add(e.getId());
                    }
                }
            }
        }
        return ids.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Each ship's guns bearing and, of those, laid and loaded, as they stood last tick: {ready, armed}. */
    private static final Map<UUID, int[]> volleys = new HashMap<>();

    /** Each overworld tick. */
    public static void tick(ServerLevel level) {
        if (guns.isEmpty()) {
            return;
        }
        volleys.clear();
        for (Gun g : guns.values()) {
            int[] v = volleys.computeIfAbsent(g.ship, k -> new int[2]);
            v[0] += g.ready ? 1 : 0;
            v[1] += g.armed ? 1 : 0;
        }
        guns.values().removeIf(g -> !work(level, g));
    }

    /** Ship {@code ship}'s guns loaded, and all its guns: {loaded, guns}. */
    static int[] loaded(UUID ship) {
        int[] n = new int[2];
        for (Gun g : guns.values()) {
            if (g.ship.equals(ship)) {
                n[0] += g.loaded && g.reload == 0 ? 1 : 0;
                n[1]++;
            }
        }
        return n;
    }

    /**
     * Ticks between a gun's aim solutions (and its check the cannon is still there): the solver flies many trial shots,
     * too dear for every gun every tick. Guns are staggered across these ticks; between, the gunner lays to the last one.
     */
    private static final int AIM_EVERY = 10;

    /** One tick of a gun's crew; false once the gun is gone. */
    private static boolean work(ServerLevel level, Gun g) {
        if (!level.isLoaded(g.mount)) {
            return true;
        }
        // A captain's guns are theirs: laid, loaded and fired with no crew if need be, fired on their click, laid or not.
        boolean captain = AirshipLink.captained(g.ship);
        boolean aimNow = Math.floorMod(level.getGameTime() + g.mount.hashCode(), captain && g.auto ? AUTO_AIM_EVERY : AIM_EVERY) == 0;
        if (aimNow && CannonLink.gun(level, g.mount) == null) {
            return false;
        }
        Gun crew = g.lead != null && guns.containsValue(g.lead) ? g.lead : g; // a turret's guns, its lead gun's two men
        AbstractRecruitEntity gunner = man(level, crew.gunner, crew.gunnerPost);
        AbstractRecruitEntity loader = man(level, crew.loader, crew.loaderPost);
        // A turret's other guns muster no one: their crew are mustered at its lead gun, as it works itself.
        if (crew == g && gunner == null && level.getGameTime() % 20 == 0) {
            g.gunner = g.musters ? muster(level, SableLink.outOfPlot(level, Vec3.atBottomCenterOf(g.gunnerPost))) : standingAt(level, g.gunnerPost);
        }
        if (crew == g && loader == null && level.getGameTime() % 20 == 10) {
            g.loader = g.musters ? muster(level, SableLink.outOfPlot(level, Vec3.atBottomCenterOf(g.loaderPost))) : standingAt(level, g.loaderPost);
        }
        if (g.round != null && level.getGameTime() >= g.roundAt + 10) { // diagnostic: is its last round still flying?
            Entity r = level.getEntity(g.round);
            RafasConquest.LOGGER.info("[guns] autocannon round 10 ticks on: {}", r == null ? "GONE" : "at " + r.blockPosition().toShortString());
            g.round = null;
        }
        // The loader fills the magazine a round each reload, and feeds the breech from it once it may fire again; with no
        // one at the gun (and no captain), it stays as it is.
        boolean fed = loader != null || captain;
        if (g.reload > 0) {
            g.reload--;
        }
        if (fed && g.rounds < g.cap && --g.fill <= 0) {
            g.rounds++;
            g.fill = g.calibre.reload; // its loading sound loops on the captain's client while a magazine is short (LevititeSounds)
        }
        if (fed && !g.loaded && g.rounds > 0 && g.reload == 0) {
            // From his pack, which never runs dry: a cartridge and a shot for each loading; tried again shortly if it fails.
            if (loader != null) {
                stock(loader, g);
            }
            g.loaded = CannonLink.reload(level, g.mount, g.calibre.shell);
            if (g.loaded) {
                for (String id : loader == null ? new String[0] : ammo(g)) {
                    take(loader, id);
                }
            } else {
                g.reload = RETRY;
            }
        }
        g.armed = g.ready = false;
        if (gunner == null && !captain) {
            g.want = null;
            g.bore = null;
            return true;
        }
        if (aimNow) {
            // An autocannon lays on what is fastest and nearest first: an enemy missile, else an enemy fighter (the user's,
            // 2026-11-26), leading it; then on its ship's mark as any gun does.
            Vec3[] air = g.auto && order == null && !AirshipLink.captained(g.ship) ? AirThreats.target(g.ship, SableLink.outOfPlot(level, Vec3.atCenterOf(g.mount)), AA_REACH) : null;
            g.air = air != null;
            if (air != null) {
                g.want = CannonLink.aimAt(level, g.mount, air[0], air[1], false);
                g.mark = air[0];
            }
        }
        if (aimNow && !g.air) {
            Vec3 mark = mark(level, g.ship);
            if (mark == null && !g.musters) {
                mark = BattleShips.foeOf(g.ship); // a battle's airship: the nearest enemy one, at its deck
            }
            if (mark == null && gunner != null && gunner.getTarget() instanceof LivingEntity t && t.isAlive()) {
                mark = t.position().add(0, t.getBbHeight() / 2, 0);
            }
            // a captain's locked ship is led as it moves
            g.want = mark == null ? null : CannonLink.aimAt(level, g.mount, mark, captain ? AirshipLink.aimMotionOf(g.ship) : Vec3.ZERO, false);
            g.reaches = g.want != null;
            if (g.want == null && captain && mark != null) {
                g.want = CannonLink.farthestAt(level, g.mount, mark); // past its shot's reach: a captain's laid to throw as near as it can
            }
            g.mark = mark;
        }
        if (g.turret) {
            // Its shot kept as a world bore, read again in the turret's frame each tick as the turret turns toward it.
            org.joml.Quaterniond turn = SableLink.turnAt(level, g.mount);
            if (aimNow) {
                org.joml.Vector3d was = g.bore;
                g.bore = g.want == null || turn == null ? null : rafasconquest.battle.Ballistics.mountBore(turn, g.want[0], g.want[1]);
                g.lastBore = g.bore == null ? null : was;
                g.lastBoreAt = g.boreAt;
                g.boreAt = level.getGameTime();
            } else if (g.bore != null && turn != null) {
                g.want = rafasconquest.battle.Ballistics.mountAngles(turn, g.bore);
            }
        }
        float[] want = g.want;
        if (want == null || !g.turret && Math.abs(net.minecraft.util.Mth.wrapDegrees(want[0] - g.restYaw)) > ARC) {
            return true; // nothing to fire on, out of range, or behind its own ship's side: the gunner waits
        }
        float wantPitch = (float) Math.max(g.card.minElevation, Math.min(top(level, g), want[1]));
        float wasYaw = g.yaw, wasPitch = g.pitch;
        float slew = g.calibre.slew; // the bigger the gun, the slower it is laid (HighFleet's rule)
        if (!g.turret) { // a turret's gun is a barrel: the turret turns it left and right, the gun only lays up and down
            g.yaw += Math.max(-slew, Math.min(slew, net.minecraft.util.Mth.wrapDegrees(want[0] - g.yaw)));
        }
        g.pitch += Math.max(-slew, Math.min(slew, wantPitch - g.pitch));
        if (g.yaw != wasYaw || g.pitch != wasPitch) { // each lay sends the mount to every player near: only when it moves
            CannonLink.lay(level, g.mount, g.yaw, g.pitch);
        }
        boolean laid = Math.abs(net.minecraft.util.Mth.wrapDegrees(want[0] - g.yaw)) <= (g.turret ? TURRET_ON : ON) && Math.abs(want[1] - g.pitch) <= ON;
        g.armed = true;
        // A captain's gun fires only if it can hit (the user's, 2026-12-04): its shot reaches, its elevation is within what
        // its mount allows (not down through its own hull), and its barrel is within CAPTAIN_ON of the shot, where
        // AutoRounds sends the shot off on its exact solution.
        boolean bears = !captain ? laid : g.reaches && want[1] >= g.card.minElevation && want[1] <= top(level, g)
                && rafasconquest.battle.Ballistics.mountBore(null, want[0], want[1]).angle(rafasconquest.battle.Ballistics.mountBore(null, g.yaw, g.pitch))
                <= Math.toRadians(CAPTAIN_ON);
        // a captain's: the main cannons fire while left-click is held, the autocannons while right-click is
        g.ready = bears && g.loaded && g.reload == 0 && !AirshipLink.holdsFire(g.ship, g.auto)
                && (captain || !RecruitsBattle.deploying()); // crews hold fire while the armies deploy
        if (!g.ready) {
            g.held = 0;
            g.aim = 0;
            return true;
        }
        if (g.card.levitite() && !g.air && !AirshipLink.captained(g.ship)) { // a captain's guns fire when they say
            // HighFleet's rhythm: a dancer's guns wait for the full volley; every gun shows its red aim before it fires.
            g.held++;
            if (g.aim == 0) {
                int[] v = volleys.getOrDefault(g.ship, new int[]{1, 1});
                if (rafasconquest.battle.Temperament.of(g.card, g.ship).opens(v[0], v[1], g.held)) {
                    g.aim = rafasconquest.battle.Temperament.WARNING;
                }
                return true;
            }
            if (--g.aim > 0) {
                return true;
            }
        }
        {
            String before = g.auto && roundsLogged < 20 ? CannonLink.state(level, g.mount) : null; // diagnostic
            CannonLink.fire(level, g.mount);
            GunCues.fired(level, g);
            if (g.auto) {
                traceRound(level, g, before);
            }
            g.loaded = false;
            g.ready = false;
            g.held = 0;
            if (g.rounds == g.cap) {
                g.fill = g.calibre.reload; // its loader starts on the round to put back
            }
            g.rounds = Math.max(0, g.rounds - 1);
            g.reload = g.auto ? 2 + (int) (level.getGameTime() & 1) : MAIN_FIRE;
        }
        return true;
    }

    /** The crewman {@code id}, if alive: held on {@code post} (in the plot) as the ship moves under them; else null. */
    private static AbstractRecruitEntity man(ServerLevel level, UUID id, BlockPos post) {
        if (!(id != null && level.getEntity(id) instanceof AbstractRecruitEntity man) || !man.isAlive()) {
            return null;
        }
        Vec3 at = SableLink.outOfPlot(level, Vec3.atBottomCenterOf(post));
        man.setHoldPos(at);
        man.setFollowState(3);
        // Off their post, or on another floor of it: a Weapons Console's men came aboard two blocks up (RecruitsBattle.deckY),
        // on the deck over the bridge, and could never walk down to it (the user's, 2026-12-02).
        if (man.distanceToSqr(at) > OFF_POST * OFF_POST || Math.abs(man.getY() - at.y) > OFF_FLOOR) {
            man.teleportTo(at.x, at.y, at.z);
        }
        return man;
    }

    /** More than this (blocks) above or below their post, a crewman is on another floor: put back on it. */
    private static final double OFF_FLOOR = 1.2;

    /** Autocannon rounds logged so far ({@link #traceRound}): a few, not every shot of a battle. */
    private static int roundsLogged;

    /**
     * Diagnostic (2026-11-25: tracers unseen though autocannons fire): the round a shot just made, where it is (the ship's
     * plot or the world), whether Big Cannons made it a tracer, and (next) whether it still flies 10 ticks on.
     * shortcut: logs the first 20 shots only; take it out once tracers show.
     */
    private static void traceRound(ServerLevel level, Gun g, String before) {
        if (roundsLogged >= 20) {
            return;
        }
        Vec3 world = SableLink.outOfPlot(level, Vec3.atCenterOf(g.mount));
        List<Entity> found = new ArrayList<>();
        for (Vec3 at : new Vec3[]{Vec3.atCenterOf(g.mount), world}) {
            found.addAll(level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(at, at).inflate(8), e -> e.tickCount == 0
                    && net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("createbigcannons")
                    && !(e instanceof net.minecraft.world.entity.item.ItemEntity)));
        }
        roundsLogged++;
        if (found.isEmpty()) {
            RafasConquest.LOGGER.info("[guns] autocannon at {} fired: NO round found near the gun (plot or world {}); before firing: {}", g.mount.toShortString(), world, before);
            return;
        }
        Entity r = found.get(0);
        boolean inPlot = r.position().distanceTo(Vec3.atCenterOf(g.mount)) < 9;
        RafasConquest.LOGGER.info("[guns] autocannon at {} fired {} at {} ({}), tracer {}, moving {}; before firing: {}", g.mount.toShortString(),
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(r.getType()), r.blockPosition().toShortString(),
                inPlot ? "IN THE SHIP'S PLOT" : "in the world", CannonLink.tracer(r), r.getDeltaMovement(), before);
        g.round = r.getUUID();
        g.roundAt = level.getGameTime();
    }

    /** Ticks before a reload that failed is tried again. */
    private static final int RETRY = 20;
    /** What a loader carries: Big Cannons' big cartridges and solid shot, topped up to {@link #STOCK} whenever below {@link #LOW}. */
    private static final String[] BIG_AMMO = {"createbigcannons:big_cartridge", "createbigcannons:solid_shot"};
    /** An autocannon loader's: its rounds. */
    private static final String[] AUTO_AMMO = {"createbigcannons:autocannon_cartridge"};
    private static final int STOCK = 16, LOW = 4;

    /** What gun {@code g}'s loader puts in for each loading: a big cartridge and its calibre's shell, or an autocannon's round. */
    private static String[] ammo(Gun g) {
        return g.auto ? AUTO_AMMO : new String[]{BIG_AMMO[0], g.calibre.shell};
    }

    /** Tops up {@code loader}'s pack of cartridges and shells for gun {@code g}: a bottomless supply. */
    private static void stock(AbstractRecruitEntity loader, Gun g) {
        for (String id : ammo(g)) {
            net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id));
            if (item == net.minecraft.world.item.Items.AIR) {
                continue;
            }
            int have = loader.getInventory().countItem(item);
            if (have < LOW) {
                loader.getInventory().addItem(new net.minecraft.world.item.ItemStack(item, STOCK - have));
            }
        }
    }

    /** One of {@code id} out of {@code loader}'s pack, as it goes into the gun. */
    private static void take(AbstractRecruitEntity loader, String id) {
        net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id));
        var pack = loader.getInventory();
        for (int i = 0; i < pack.getContainerSize(); i++) {
            if (pack.getItem(i).is(item)) {
                pack.getItem(i).shrink(1);
                return;
            }
        }
    }

    /** Whether any gun aboard {@code ship} is being reloaded now. */
    static boolean reloading(UUID ship) {
        for (Gun g : guns.values()) {
            if (g.ship.equals(ship) && (g.reload > 0 || !g.loaded)) {
                return true;
            }
        }
        return false;
    }

    /** A siege engineer at a post (as a gunship's gunners are: Recruits' engineers, spawned as RecruitsBattle does). */
    private static UUID muster(ServerLevel level, Vec3 post) {
        var engineer = ModEntityTypes.SIEGE_ENGINEER.get().create(level);
        if (engineer == null) {
            return null;
        }
        engineer.moveTo(post.x, post.y, post.z, 0, 0);
        // Recruits 1.15.2's engineer finalizeSpawn crashes the server (RecruitsBattle.dressedAt): this is the rest of it.
        engineer.setRandomSpawnBonus();
        engineer.initSpawn();
        engineer.setPersistenceRequired();
        engineer.setHunger(100);
        engineer.setMoral(100);
        engineer.setHoldPos(post);
        engineer.setFollowState(3);
        engineer.addTag(Airborne.CREW);
        // his pack is filled at his first reload, with his gun's calibre of shell
        if (!level.addFreshEntity(engineer)) {
            return null;
        }
        RafasConquest.LOGGER.debug("[guns] a crewman mustered at {}", post);
        return engineer.getUUID();
    }
}
