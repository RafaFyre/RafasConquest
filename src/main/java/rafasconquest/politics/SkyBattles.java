package rafasconquest.politics;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import rafasconquest.battle.AirCard;
import rafasconquest.battle.Sky;
import rafasconquest.net.ConquestNetwork;

import java.util.ArrayList;
import java.util.List;

/**
 * Air battles fought live, near players: each a {@link Sky} stepped every tick, its craft sent to the players about it
 * twice a second ({@link ConquestNetwork.SkyView}) to be drawn. A war's hands its result back to the war when it is over;
 * a support wing goes once the battle under it is over. (A test air battle is now a real one: /pve debug battle type airbattle.)
 */
public final class SkyBattles {
    /** Players this far from a battle (blocks, across) see it; one this near makes a war's air battle live. */
    public static final double SEEN = 2500, LIVE = 1500;
    /** Ticks between sendings, and the longest a battle is fought (ticks): ten minutes. */
    static final int SEND_EVERY = 10, LONGEST = 20 * 600;

    /** {@code dyes}: each side's banner dyes, as its ships' sails take them: side 0's base and stripe, then side 1's. */
    /** {@code real}: its rows flown as real Sable craft this tick (their figures aren't drawn). */
    /** {@code support}: a wing over a battle on the ground ({@link #support}), null for an air battle. */
    private record Live(long id, Sky sky, double x, double z, int[] seen, byte[] dyes, java.util.BitSet real, @org.jetbrains.annotations.Nullable Support support) {
    }

    private static final List<Live> live = new ArrayList<>();

    private SkyBattles() {
    }

    /** Flies a war's air battle live between nations {@code attacker} and {@code defender}: {@code war} gets its result when it is over. */
    static void start(long war, Sky sky, double x, double z, int attacker, int defender) {
        live.add(new Live(war, sky, x, z, new int[1], dyes(attacker, defender), new java.util.BitSet(), null));
    }

    /** Two nations' banner dyes, base and first layer each, as {@code FleetFigure} and the battle ships take them; white for none. */
    static byte[] dyes(int a, int b) {
        byte[] dyes = new byte[4];
        rafasconquest.map.BaseMap map = rafasconquest.worldgen.ConquestRuntime.map();
        for (int s = 0; s < 2; s++) {
            int nation = s == 0 ? a : b;
            int base = net.minecraft.world.item.DyeColor.WHITE.getId(), stripe = base;
            if (map != null && nation >= 0 && nation < map.nations().size()) {
                rafasconquest.faction.FactionBanner flag = rafasconquest.faction.FactionBanner.of(map.nations().get(nation).id());
                base = flag.base();
                stripe = flag.layers().isEmpty() ? base : flag.layers().get(0).color();
            }
            dyes[s * 2] = (byte) base;
            dyes[s * 2 + 1] = (byte) stripe;
        }
        return dyes;
    }

    /** Whether any player in the overworld is near enough (x, z) to make an air battle there live. */
    static boolean watched(MinecraftServer server, double x, double z) {
        for (ServerPlayer p : server.overworld().players()) {
            if (Math.hypot(p.getX() - x, p.getZ() - z) <= LIVE) {
                return true;
            }
        }
        return false;
    }

    /** Each tick: every live battle steps; its craft are sent now and then; one over goes back to its war. */
    public static void tick(MinecraftServer server) {
        support(server);
        realMissiles(server.overworld()); // before the early return: a last battle's missiles still go away
        if (live.isEmpty() && !flew) {
            return;
        }
        ServerLevel level = server.overworld();
        flyReal(level);
        for (Live l : new ArrayList<>(live)) {
            if (l.support() != null) {
                if (++l.seen()[0] % SEND_EVERY == 0) {
                    send(level, l, false);
                }
                continue; // flown and ended by support()
            }
            l.sky().step(0.05);
            boolean over = l.sky().over() || l.sky().time() * 20 >= LONGEST;
            if (over || ++l.seen()[0] % SEND_EVERY == 0) {
                send(level, l, over);
            }
            if (over) {
                live.remove(l);
                if (l.id() >= 0) {
                    Wars.airBattleOver(server, l.id(), l.sky());
                }
            }
        }
    }

    /** A wing over its war's battle fought for real: its war, which side of the battle it is (0 the attacker), the height it circles at, and when each row strikes next (seconds). */
    private record Support(long war, int side, double altitude, double[] strikeAt) {
    }

    /** Support entries' ids, clear of wars' (0 up) and test battles' (-1 down). */
    private static long supportId(long war, int side) {
        return Long.MIN_VALUE / 2 + war * 2 + side;
    }

    /**
     * Each tick: a side's air wing over its war's battle fought for real, with no foe's wing over it too ({@link
     * Politics#airSupport}'s rule), circles the field and strikes the enemy's blocks ({@link #strike}); it goes once that
     * no longer holds (the battle is over, or the foe's wing is there and the two fight it out).
     */
    private static void support(MinecraftServer server) {
        long warId = Wars.realWar();
        rafasconquest.bridge.RecruitsBattle battle = warId >= 0 && rafasconquest.bridge.RecruitsBattle.running()
                ? rafasconquest.bridge.RecruitsBattle.current() : null;
        rafasconquest.map.BaseMap map = rafasconquest.worldgen.ConquestRuntime.map();
        War w = null;
        if (battle != null && battle.field() != null && map != null) {
            for (War each : PoliticsData.get(server).politics.wars()) {
                if (each.id() == warId) {
                    w = each;
                }
            }
        }
        for (int side = 0; side < 2; side++) {
            boolean attacking = side == 0;
            War.Wing wing = w == null ? null : w.air(attacking), foe = w == null ? null : w.air(!attacking);
            boolean holds = wing != null && !w.airLive && Politics.over(w, wing) && !(foe != null && Politics.over(w, foe));
            long id = w == null ? 0 : supportId(w.id(), side);
            Live l = null;
            for (Live each : live) {
                if (each.support() != null && each.support().side() == side) {
                    l = each;
                }
            }
            if (l != null && (!holds || l.id() != id)) {
                live.remove(l); // its last view tells the clients it is gone
                send(server.overworld(), l, true);
                l = null;
            }
            if (!holds) {
                continue;
            }
            if (l == null) {
                AirFleet none = new AirFleet();
                double altitude = Sky.altitude(ground(server.overworld(), w.siteX(), w.siteZ()), AirFleet.levitite());
                Sky sky = Politics.sky(attacking ? wing.fleet() : none, attacking ? none : wing.fleet(),
                        altitude, w.id() ^ side, w.siteX(), w.siteZ());
                double[] strikeAt = new double[sky.size()];
                java.util.Random random = new java.util.Random(w.id());
                for (int i = 0; i < strikeAt.length; i++) {
                    strikeAt[i] = random.nextDouble() * sky.card(i).groundReload; // not all at once
                }
                l = new Live(id, sky, w.siteX(), w.siteZ(), new int[1], dyes(w.attacker(), w.defender()), new java.util.BitSet(),
                        new Support(w.id(), side, altitude, strikeAt));
                live.add(l);
            }
            l.sky().orbit(l.x(), l.z(), l.support().altitude(), 0.05);
            strike(server.overworld(), l, w, wing, battle.field(), MapLands.of(map).steamAge());
        }
    }

    /** The ground's height at (x, z), as {@code Wars}' front reads it: sea level where it isn't loaded. */
    private static double ground(ServerLevel level, double x, double z) {
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(x, 0, z);
        return level.hasChunkAt(at) ? level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())
                : level.getSeaLevel();
    }

    /**
     * Each craft whose time has come strikes an enemy block still standing: its damage to the block's soldiers (and the
     * first strike on a block frightens it), and real Big Cannons shells onto it where a player is near. At sea in the
     * Steam age the ships' guns let only part through and may shoot it down, lost from its wing.
     */
    private static void strike(ServerLevel level, Live l, War w, War.Wing wing, rafasconquest.battle.FieldBattle field, boolean steamAge) {
        Sky sky = l.sky();
        double now = sky.time();
        boolean shipGuns = steamAge && (w.type() == rafasconquest.battle.BattleType.OCEAN || w.type() == rafasconquest.battle.BattleType.AMPHIBIOUS);
        List<rafasconquest.battle.FieldBlock> targets = new ArrayList<>();
        for (rafasconquest.battle.FieldBlock b : field.army(1 - l.support().side()).blocks()) {
            if (b.alive() > 0) {
                targets.add(b);
            }
        }
        java.util.Random random = new java.util.Random(level.getGameTime() ^ l.id());
        for (int i = 0; i < sky.size() && !targets.isEmpty(); i++) {
            AirCard card = sky.card(i);
            if (!sky.inFight(i) || card.groundDamage <= 0 || now < l.support().strikeAt()[i]) {
                continue;
            }
            l.support().strikeAt()[i] = now + card.groundReload;
            if (shipGuns && random.nextDouble() < Politics.SHIP_AA_DOWNS) {
                sky.down(i);
                for (int k = 0; k < AirFleet.KINDS; k++) {
                    if (Politics.airCards()[k] == Politics.slotCard(card) && wing.fleet().has[k] > 0) {
                        wing.fleet().has[k]--;
                    }
                }
                continue;
            }
            rafasconquest.battle.FieldBlock target = targets.get(random.nextInt(targets.size()));
            field.airStrike(target, card.groundDamage * (shipGuns ? Politics.SHIP_AA_LETS_THROUGH : 1));
            double tx = target.pos().x(), tz = target.pos().z();
            net.minecraft.core.BlockPos ground = net.minecraft.core.BlockPos.containing(tx, 0, tz);
            if (!level.hasChunkAt(ground) || level.getNearestPlayer(tx, sky.y(i), tz, REAL, false) == null) {
                continue; // out of sight: the numbers are all of it
            }
            double ty = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, ground.getX(), ground.getZ());
            // From under its hull, clear of its own body.
            rafasconquest.bridge.CannonLink.strike(level, new net.minecraft.world.phys.Vec3(sky.x(i), sky.y(i) - 6, sky.z(i)),
                    new net.minecraft.world.phys.Vec3(sky.vx(i), sky.vy(i), sky.vz(i)), new net.minecraft.world.phys.Vec3(tx, ty, tz),
                    card.drops, card.groundShells);
        }
    }

    /**
     * Craft with a hull this near a player fly as real Sable craft, nearest first, at most {@link #REAL_MOST} of them
     * (shortcut: both are guesses until a Spark test of many real airships sets them).
     */
    static final double REAL = 400;
    static final int REAL_MOST = 30;
    /** Of those, fighters at most, so a swarm near a player doesn't take the airships' places (a guess, as above). */
    static final int REAL_FIGHTERS = 12;
    /** Whether any craft flew real last tick, so the last are taken away once their battles are over. */
    private static boolean flew;

    /** Whether any missile flew real last tick (so the last are taken away once none are left). */
    private static boolean missilesFlew;

    /** Every live battle's missiles to SkyMissiles: those from launchers flying real are made real Light Missiles. */
    private static void realMissiles(ServerLevel level) {
        List<double[]> missiles = new ArrayList<>(), marks = new ArrayList<>();
        List<Boolean> real = new ArrayList<>();
        for (Live l : live) {
            Sky s = l.sky();
            for (double[] m : s.missiles()) {
                int t = (int) m[1];
                missiles.add(m);
                real.add(l.real().get((int) m[0]));
                marks.add(new double[]{s.x(t), s.y(t), s.z(t)});
            }
        }
        if (!missiles.isEmpty() || missilesFlew) {
            rafasconquest.bridge.SableLink.skyMissiles(level, missiles, real, marks);
        }
        missilesFlew = !missiles.isEmpty();
    }

    /** Picks the craft to fly real this tick and flies them as their rows do ({@link SableLink#flySky}). */
    private static void flyReal(ServerLevel level) {
        List<double[]> near = new ArrayList<>(); // {distance, battle, row}
        for (int b = 0; b < live.size(); b++) {
            Live l = live.get(b);
            l.real().clear();
            for (int i = 0; i < l.sky().size(); i++) {
                if (!l.sky().inFight(i) || l.sky().card(i).hull.isEmpty()) {
                    continue;
                }
                double nearest = Double.MAX_VALUE;
                for (ServerPlayer p : level.players()) {
                    nearest = Math.min(nearest, Math.sqrt(p.distanceToSqr(l.sky().x(i), l.sky().y(i), l.sky().z(i))));
                }
                if (nearest <= REAL) {
                    near.add(new double[]{nearest, b, i});
                }
            }
        }
        near.sort(java.util.Comparator.comparingDouble(n -> n[0]));
        List<rafasconquest.bridge.SableLink.Flyer> flyers = new ArrayList<>();
        int fighters = 0;
        for (double[] n : near) {
            if (flyers.size() >= REAL_MOST) {
                break;
            }
            Live l = live.get((int) n[1]);
            int i = (int) n[2], side = l.sky().side(i);
            Sky s = l.sky();
            if (s.card(i).kind == rafasconquest.battle.AirCard.Kind.FIGHTER && fighters++ >= REAL_FIGHTERS) {
                continue; // drawn as a figure instead
            }
            l.real().set(i);
            flyers.add(new rafasconquest.bridge.SableLink.Flyer("sky" + l.id() + "-" + i, s.x(i), s.y(i), s.z(i), s.vx(i), s.vy(i), s.vz(i),
                    s.card(i).hull, l.dyes()[side * 2], l.dyes()[side * 2 + 1], s.card(i).id,
                    s.parkedOn(i) < 0 ? null : "sky" + l.id() + "-" + s.parkedOn(i)));
            if (s.card(i).kind == rafasconquest.battle.AirCard.Kind.FIGHTER && level.getGameTime() % FIGHTER_BURST_EVERY == 0 && bears(s, i)) {
                // A real fighter fires real rounds at its foe as it bears (the numbers still decide the fight).
                rafasconquest.bridge.SableLink.fighterFire(level, s.x(i), s.y(i), s.z(i), s.vx(i), s.vy(i), s.vz(i));
            }
        }
        if (!flyers.isEmpty() || flew) {
            rafasconquest.bridge.SableLink.flySky(level, flyers);
        }
        flew = !flyers.isEmpty();
    }

    /** Ticks between a real fighter's bursts (as a carrier's fighters fire); how near its foe must be and how nearly ahead (radians). */
    static final int FIGHTER_BURST_EVERY = 5;
    static final double FIGHTER_GUN_REACH = 300, FIGHTER_GUN_CONE = 0.25; // tripled: the user's, 2026-11-26

    /** Whether fighter {@code i}'s foe lies ahead of it (along its course) within its guns' reach. */
    static boolean bears(Sky s, int i) {
        int f = s.foe(i);
        if (f < 0 || !s.inFight(f)) {
            return false;
        }
        double dx = s.x(f) - s.x(i), dy = s.y(f) - s.y(i), dz = s.z(f) - s.z(i), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double v = Math.sqrt(s.vx(i) * s.vx(i) + s.vy(i) * s.vy(i) + s.vz(i) * s.vz(i));
        if (d > FIGHTER_GUN_REACH || d < 1e-6 || v < 1e-6) {
            return false;
        }
        double cos = (dx * s.vx(i) + dy * s.vy(i) + dz * s.vz(i)) / (d * v);
        return Math.acos(Math.max(-1, Math.min(1, cos))) <= FIGHTER_GUN_CONE;
    }

    /** The battle's craft still in the fight to the players about it (none once it is over: they take it away). */
    private static void send(ServerLevel level, Live l, boolean over) {
        Sky sky = l.sky();
        int n = 0;
        float[] at = new float[sky.size() * 3];
        byte[] kind = new byte[sky.size()];
        short[] row = new short[sky.size()];
        for (int i = 0; i < sky.size() && !over; i++) {
            if (sky.inFight(i)) {
                at[n * 3] = (float) sky.x(i);
                at[n * 3 + 1] = (float) sky.y(i);
                at[n * 3 + 2] = (float) sky.z(i);
                kind[n] = (byte) (kindOf(sky.card(i)) | sky.side(i) << 2 | (l.real().get(i) ? 8 : 0)
                        | ("broadside".equals(sky.card(i).style) ? 16 : 0) | (sky.card(i).levitite() ? 32 : 0) | (special(sky.card(i)) ? 64 : 0) | (sky.card(i) == AirCard.LEVITITE_BOREY ? 128 : 0)
                        | (sky.card(i) == AirCard.LEVITITE_TOLSTYAK ? 16 : 0)); // 16 (broadside) is free on a levitite ship
                row[n] = (short) i;
                n++;
            }
        }
        ConquestNetwork.SkyView view = new ConquestNetwork.SkyView(l.id(), l.dyes(), java.util.Arrays.copyOf(row, n),
                java.util.Arrays.copyOf(kind, n), java.util.Arrays.copyOf(at, n * 3));
        for (ServerPlayer p : level.players()) {
            if (Math.hypot(p.getX() - l.x(), p.getZ() - l.z()) <= SEEN) {
                ConquestNetwork.skyView(p, view);
            }
        }
    }

    /** A craft's shape as the client draws it: 0 large, 1 medium, 2 light airship, 3 fighter (with 16 for a broadside, 32 levitite, 64 a carrier (shape 0) or missile boat (2): SkyFigures.card). */
    /** A levitite carrier or missile boat: drawn as itself, not as the cruiser or corvette of its size. */
    static boolean special(AirCard card) {
        return card == AirCard.LEVITITE_CARRIER || card == AirCard.LEVITITE_MISSILE_BOAT;
    }

    static int kindOf(AirCard card) {
        if (card.levitite()) {
            return card == AirCard.LEVITITE_CRUISER || card == AirCard.LEVITITE_CARRIER ? 0 : AirCard.LEVITITE_MEDIUMS.contains(card) ? 1 : 2;
        }
        return card.kind == AirCard.Kind.FIGHTER || card.kind == AirCard.Kind.BOMBER ? 3
                : card == AirCard.LARGE || card == AirCard.LARGE_BROADSIDE ? 0 : card == AirCard.MEDIUM || card == AirCard.MEDIUM_BROADSIDE ? 1 : 2;
    }
}
