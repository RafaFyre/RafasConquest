package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.battle.AirCard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A carrier's fighters (the user's, 2026-11-25): parked on its flight deck ({@link rafasconquest.style.CarrierDeck}),
 * racked as its missiles are ({@link MissileRacks}); once it has a foe they launch one by one off its bow, rising off
 * the deck and running ahead, in two squads of three (the user's, 2026-11-26): each squad's leader makes attack passes
 * at its foe (in at it, guns firing when it lies ahead, past it and away, then round again), its two wingmen in echelon
 * off its quarters, firing as their guns bear. With no foe they circle their carrier. Each a real Sable body flown, as a missile is, on its
 * own numbers here, firing real Big Cannons autocannon rounds. shortcut: nothing aims at them but flak and
 * missiles' shrapnel don't touch them yet; they never land.
 */
final class CarrierWings {
    /** Fighters launch in squads of {@link #SQUAD}; ticks between launches in a squad, and between squads. How many: its card's jets, or those racked aboard. */
    static final int SQUAD = 3, LAUNCH_EVERY = 10, SQUAD_EVERY = 60;
    /** A carrier's range: how far off it finds a foe to send its fighters at (the user's, 2026-11-26); a fighter's dogfight reach. */
    static final double FOE_REACH = 7000, DOGFIGHT_REACH = 700;
    /** Seconds rising off the deck, then running ahead before it turns for anything. */
    private static final double RISE = 0.5, RUN = 2;
    /** Blocks over a numbers carrier's deck a fighter launched from it starts at, clear of its hull if it is built. */
    private static final double LIFT_OFF = 14;
    /**
     * Passes (blocks, at its card's 360 b/s): at a ship, dive-bombing runs ({@link #DIVE_ANGLE}); in a dogfight, guns in
     * {@link #GUN_REACH} (tripled, the user's, 2026-11-26), flying on {@link #OUT} after a run; with no foe, circling its
     * carrier {@link #ORBIT} off (no tighter than its turn allows at its speed).
     */
    private static final double OUT = 400, GUN_REACH = 180, GUN_CONE = 0.35, ORBIT = 400; // cone 0.25 -> 0.35 (2026-11-27: jets were never seen firing)
    /**
     * A dive-bombing run at a ship (the user's, 2026-11-27): it climbs to a point {@link #DIVE_START} from the ship up its
     * dive, {@link #DIVE_ANGLE} below level (very steep, never straight down), on the side it comes from; dives at the
     * ship, its guns from {@link #FIRE_FROM} to {@link #FIRE_TO} off; pulls out at {@link #BREAK_AT}, climbing away at
     * {@link #PULL_UP} for {@link #OUT}, then round and up again. In the dive once within {@link #ENTRY_NEAR} of its point.
     */
    private static final double DIVE_ANGLE = Math.toRadians(70), DIVE_START = 1500, FIRE_FROM = 1200, FIRE_TO = 800,
            BREAK_AT = 400, PULL_UP = Math.toRadians(30), ENTRY_NEAR = 150;
    static final int CLIMBING = 1, DIVING = 2;
    /** In a dogfight, how near (blocks) an enemy fighter may come before it breaks off a moment so as not to ram it. */
    private static final double RAM = 25;
    /** A wingman's place off its leader: this far out to its side and back, a place further each. */
    private static final double WING = 15;
    /** Jets' chances to fire since the last [jets] line: no mark, breaking away, out of reach, off the nose, fired. shortcut: take out once jets fire in game. */
    private static final int[] tally = new int[5];
    private static double worstCone;
    /** Ticks between its bursts (a round from each gun): ten a second, as it closes fast. */
    static final int BURST_EVERY = 2;
    /** A burst's damage to a ship only numbers: its card's hits a second at its accuracy, shared over its ten bursts a second. shortcut: a guess, tune in game. */
    private static final double BURST_DAMAGE = AirCard.FIGHTER.gunDamage * AirCard.FIGHTER.accuracy * BURST_EVERY / 20.0;

    private static final class Jet {
        final UUID carrier;
        UUID body;
        double x, y, z, vx, vy, vz, age, out;
        /** Its run at a ship: {@link #CLIMBING} to its dive, {@link #DIVING}, else none (a dogfight, or circling). */
        int run;
        /** Its squad (by launch) and place in it: 0 its leader, 1 and 2 its wingmen, left and right. */
        int squad, slot;
        /** Its hits left (its card's), and seconds since it was shot down (below 0: flying). */
        double hp = AirCard.FIGHTER.hits, downed = -1;
        /** Where its guns are laid on now (its squad's mark: an enemy fighter or ship), or null. */
        @Nullable Vector3d mark;
        /** Whether its mark is a ship only numbers (no real one to hit): its bursts strike it as the battle has it. */
        boolean onNumbers;
        /** Flying on its numbers alone, its body taken away (past ticking chunks: {@link #realOrFar}). */
        boolean far;
        /** Its row in the far view, kept as its body changes. */
        final short row;
        /**
         * Its nose's bearing in its body (0: +z; a hand-built jet parked another way), and its own blocks to build it again
         * in flight (null: the stock fighter's) (the user's, 2026-11-27: a jet keeps its build).
         */
        double nose;
        @Nullable List<rafasconquest.style.ShipHulls.Part> parts;

        Jet(UUID carrier, UUID body, double x, double y, double z, double vx, double vy, double vz) {
            this.carrier = carrier;
            this.body = body;
            this.row = (short) (body.hashCode() & 0x7FFF); // shortcut: a clash only jumps a sprite
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
        }
    }

    private static final List<Jet> jets = new ArrayList<>();
    private static final Map<UUID, Long> nextLaunch = new HashMap<>();
    private static final Map<UUID, Integer> launched = new HashMap<>();
    /** Ticks between any two launches of every carrier together (each body built is a lag spike), and the next tick one may go. */
    private static final int STAGGER = 5;
    private static long nextAny;

    private CarrierWings() {
    }

    /**
     * A battle's carriers, real or only numbers (the user's, 2026-11-26: carriers stay back, past where real ships are
     * built, and must still launch): by craft id, the tick each was last told of, and the enemy ship nearest it then.
     */
    private static final Map<UUID, Long> decks = new HashMap<>();
    private static final Map<UUID, Vec3> deckFoes = new HashMap<>();
    private static final Map<UUID, Integer> deckFoeShips = new HashMap<>();
    /** Ticks a carrier untold of is kept: past them it is sunk, or the battle over, and its wing goes with it. */
    private static final int DECK_KEPT = 40;

    /** Battle {@code battle}'s carrier formation {@code ship}'s craft id: the same while it lives, real or not. */
    static UUID deckId(String battle, int ship) {
        return UUID.nameUUIDFromBytes((battle + "#carrier" + ship).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * Each tick from the battle: its carrier {@code ship} of {@code side} is at {@code at} (its deck), the enemy ship
     * nearest it at {@code foe} (null: none). Its craft is kept for it, with its real ship's body while it has one
     * (BattleShips), else at its numbers, so its fighters launch and fly wherever it is.
     */
    static void deck(ServerLevel level, String battle, int ship, int side, AirCard card, Vec3 at, @Nullable Vec3 foe, int foeShip, int sail, int stripe) {
        UUID id = deckId(battle, ship);
        AirshipLink.Craft c = AirshipLink.crafts.get(id);
        if (c == null) {
            c = new AirshipLink.Craft(id, card, 0);
            c.passive = true;
            c.sail = (byte) sail;
            c.stripe = (byte) stripe;
            c.board = new BlockPos(BattleShips.SIDE_BOARD + side, 0, battle.hashCode());
            AirshipLink.crafts.put(id, c);
        }
        if (!(SubLevelContainer.getContainer(level).getSubLevel(c.body) instanceof ServerSubLevel s) || s.isRemoved()) {
            c.last = at; // only numbers: where they are (a real one's is its body's, Airships.fly)
        }
        decks.put(id, level.getGameTime());
        if (foe == null) {
            deckFoes.remove(id);
            deckFoeShips.remove(id);
        } else {
            deckFoes.put(id, foe);
            deckFoeShips.put(id, foeShip);
        }
    }

    /** Whether craft {@code id} is a battle's carrier ({@link #deck}). */
    static boolean isDeck(UUID id) {
        return decks.containsKey(id);
    }

    /** Whether battle carrier {@code id} is still told of; one that isn't is forgotten (false). */
    static boolean fed(UUID id, long now) {
        Long told = decks.get(id);
        if (told != null && now - told <= DECK_KEPT) {
            return true;
        }
        decks.remove(id);
        deckFoes.remove(id);
        deckFoeShips.remove(id);
        launched.remove(id);
        nextLaunch.remove(id);
        return false;
    }

    /**
     * A battle's airship that is only numbers, as the battle has it this tick: battle {@code battle}'s ship {@code ship}
     * of {@code side} at {@code at}. Its autocannons and missiles fire at fighters as its real ship's would.
     */
    record Gunner(String battle, int ship, int side, AirCard card, Vec3 at) {
    }

    private static List<Gunner> gunners = List.of();
    private static long gunnersAt;
    /** Each numbers missile ship's missiles fired, and the tick it may fire again, by battle and ship. */
    private static final Map<String, Integer> gunnerFired = new HashMap<>();
    private static final Map<String, Long> gunnerNext = new HashMap<>();
    /** A numbers ship's flak at a fighter at the heart of its reach, hits a second (a fighter has 20). shortcut: a guess, tune in game. */
    private static final double FLAK_DPS = 4;
    /** Ticks between numbers fire: its flak and its missile boats' choice of fighter. */
    private static final int NUMBERS_EVERY = 10;

    /** Each tick from the battle: every airship of it only numbers now (no real ship to fire real guns). */
    static void gunners(List<Gunner> now, long tick) {
        gunners = now;
        gunnersAt = tick;
    }

    /**
     * Fighters under fire from ships only numbers (the user's, 2026-11-26: real ships' guns and missiles reach only
     * fighters near real ships): flak from each enemy one's autocannons within {@link BigGuns#AA_REACH}, less further
     * off; and a missile boat's heat-seeker at the nearest within its launch reach, as a real one's support fire.
     */
    private static void numbersFire(ServerLevel level, long now) {
        if (now - gunnersAt > DECK_KEPT) {
            return; // the battle is over
        }
        double dt = NUMBERS_EVERY / 20.0;
        for (Gunner g : gunners) {
            Jet nearest = null;
            double near = Double.MAX_VALUE;
            for (Jet j : jets) {
                AirshipLink.Craft c = AirshipLink.crafts.get(j.carrier);
                if (j.downed >= 0 || j.age < RISE || c == null || !c.passive || side(c) == g.side()) {
                    continue;
                }
                double d = g.at().distanceTo(new Vec3(j.x, j.y, j.z));
                if (d < near) {
                    near = d;
                    nearest = j;
                }
                if (g.card().guns > 0 && d < BigGuns.AA_REACH) {
                    hurt(level, j, FLAK_DPS * dt * (1 - d / BigGuns.AA_REACH));
                }
            }
            String key = g.battle() + "#" + g.ship();
            if (nearest != null && near < LevititeMissiles.LAUNCH_REACH && g.card().missiles >= LevititeMissiles.SUPPORT_MISSILES
                    && gunnerFired.getOrDefault(key, 0) < g.card().missiles && now >= gunnerNext.getOrDefault(key, 0L)) {
                LevititeMissiles.atFighter(level, key, nearest.body, g.at());
                gunnerFired.merge(key, 1, Integer::sum);
                gunnerNext.put(key, now + LevititeMissiles.SUPPORT_EVERY);
            }
        }
    }

    /** Fighters still parked on battle carrier {@code id}'s deck, for its real ship when it is built (again): its card's jets. */
    static int parked(UUID id) {
        AirshipLink.Craft c = AirshipLink.crafts.get(id);
        return parked(id, c == null ? 0 : c.card.jets);
    }

    /** As above, of {@code aboard} it carried (a hand-built ship: the jets its builder placed). */
    static int parked(UUID id, int aboard) {
        return Math.max(0, aboard - launched.getOrDefault(id, 0));
    }

    /** Every launched fighter's body (so the racks' sweep leaves them be). */
    static Set<UUID> bodies() {
        Set<UUID> out = new HashSet<>();
        jets.forEach(j -> out.add(j.body));
        return out;
    }

    /** Each overworld tick, after the missiles. */
    static void tick(ServerLevel level) {
        long now = level.getGameTime();
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            // A battle's carrier launches as the battle begins (the user's, 2026-11-26); any other once it has a foe.
            boolean go = c.passive ? RecruitsBattle.fighting() : foe(c) != null;
            // Any ship with jets aboard (the user's, 2026-11-27: a carrier is a ship armed with jets, not jets with a ship), as missiles.
            boolean jets = c.card.jets > 0 || MissileRacks.loaded(c.id, true) > 0;
            if (jets && c.last != null && go && now >= nextLaunch.getOrDefault(c.id, 0L) && (now >= nextAny || nextAny - now > STAGGER)) { // the second: the game's clock went back (another world)
                int was = launched.getOrDefault(c.id, 0), n = launch(level, c);
                if (n > was) {
                    nextAny = now + STAGGER; // only a launch holds the others back, not a carrier with none left
                }
                nextLaunch.put(c.id, now + (n % SQUAD == 0 ? SQUAD_EVERY : LAUNCH_EVERY)); // a squad close together, then a pause
            }
        }
        if (now % NUMBERS_EVERY == 0) {
            numbersFire(level, now);
        }
        var container = SubLevelContainer.getContainer(level);
        for (Jet j : new ArrayList<>(jets)) {
            ServerSubLevel sub = j.far ? null
                    : container != null && container.getSubLevel(j.body) instanceof ServerSubLevel s && !s.isRemoved() ? s : null;
            AirshipLink.Craft carrier = AirshipLink.crafts.get(j.carrier);
            if (sub == null && !j.far || carrier == null) {
                if (sub != null) {
                    container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED); // shortcut: with its carrier gone, it is too (no landing yet)
                }
                jets.remove(j);
                continue;
            }
            sub = realOrFar(level, j, sub, carrier);
            if (j.downed >= 0) {
                fall(level, j, sub, 1 / 20.0);
            } else {
                fly(level, j, sub, carrier, 1 / 20.0);
            }
        }
        if (now % 10 == 0) {
            sendFar(level);
        }
        if (now % 100 == 0 && !jets.isEmpty()) {
            // Diagnostic (2026-11-27: the user never saw jets fire): each jet's chances to fire since the last line, and why not.
            rafasconquest.RafasConquest.LOGGER.info("[jets] {} flying: {} no mark, {} breaking away, {} out of reach, {} off its nose (worst {}°), {} bursts fired",
                    jets.size(), tally[0], tally[1], tally[2], tally[3], Math.round(Math.toDegrees(worstCone)), tally[4]);
            java.util.Arrays.fill(tally, 0);
            worstCone = 0;
        }
        Map<UUID, Vec3> flying = new HashMap<>();
        for (Jet j : jets) {
            if (j.downed < 0) {
                flying.put(j.body, new Vec3(j.x, j.y, j.z));
            }
        }
        JetSounds.tick(level, flying);
    }

    /** The battle's fighters' view, as a sky battle's (SkyFigures): one id of its own, never a sky battle's. */
    private static final long FAR_VIEW = Long.MIN_VALUE;
    private static boolean farSent;

    /**
     * An air battle's fighters in flight to the players about them, as a sky battle's craft are: each marked real, so a
     * client draws its sprite only where it has no Sable body there (past its render distance), where before it vanished.
     */
    private static void sendFar(ServerLevel level) {
        List<Jet> shown = new ArrayList<>();
        byte[] dyes = new byte[4];
        for (Jet j : jets) {
            AirshipLink.Craft c = AirshipLink.crafts.get(j.carrier);
            if (c != null && c.passive && j.downed < 0 && j.age >= RISE) {
                int side = side(c);
                dyes[side * 2] = c.sail;
                dyes[side * 2 + 1] = c.stripe;
                shown.add(j);
            }
        }
        if (shown.isEmpty() && !farSent) {
            return;
        }
        farSent = !shown.isEmpty(); // an empty view once, to take them away
        short[] row = new short[shown.size()];
        byte[] kind = new byte[shown.size()];
        float[] at = new float[shown.size() * 3];
        for (int i = 0; i < shown.size(); i++) {
            Jet j = shown.get(i);
            row[i] = j.row;
            kind[i] = (byte) (3 | side(AirshipLink.crafts.get(j.carrier)) << 2 | (j.far ? 0 : 8)); // 8: Sable draws it where the client has it
            at[i * 3] = (float) j.x;
            at[i * 3 + 1] = (float) j.y;
            at[i * 3 + 2] = (float) j.z;
        }
        rafasconquest.net.ConquestNetwork.SkyView view = new rafasconquest.net.ConquestNetwork.SkyView(FAR_VIEW, dyes, row, kind, at);
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            rafasconquest.net.ConquestNetwork.skyView(p, view);
        }
    }

    /**
     * Fighters load no chunks (the user's, 2026-11-26): its body is real only where chunks are ticking, here and half a
     * second on its way; past them it is taken away and the fighter flies on its numbers alone, drawn far (SkyFigures),
     * built again once it is a second's flight inside them. Its body, or null while far.
     */
    @Nullable
    private static ServerSubLevel realOrFar(ServerLevel level, Jet j, @Nullable ServerSubLevel sub, AirshipLink.Craft carrier) {
        if (sub != null) {
            if (ticking(level, j, 0) && ticking(level, j, 0.5)) {
                return sub;
            }
            SubLevelContainer.getContainer(level).removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            j.far = true;
            return null;
        }
        if (j.downed >= 0 || !ticking(level, j, 0) || !ticking(level, j, 1)) {
            return null;
        }
        // Built again where it flies, bow to +z (its steering turns it onto its way), as a sky battle's craft are.
        rafasconquest.core.SeaLanes.Size size = rafasconquest.core.SeaLanes.Size.byId(AirCard.FIGHTER.hull);
        if (size == null) {
            return null;
        }
        rafasconquest.core.SeaLanes.Ship ship = new rafasconquest.core.SeaLanes.Ship(j.body.toString(), j.x, j.z, 0, 1, 0, 0, true, size, "", "");
        ServerSubLevel back = SableShips.assemble(level, ship, MissileRacks.TAG, j.parts != null ? j.parts // a hand-built jet as built
                : SableLink.skyCraft(AirCard.FIGHTER, net.minecraft.world.item.DyeColor.byId(carrier.sail), net.minecraft.world.item.DyeColor.byId(carrier.stripe)), null, j.y);
        if (back == null) {
            return null; // something in the way: on its numbers a while longer
        }
        back.setName("Fighter " + j.body);
        SubLevelContainer.getContainer(level).addForceLoadTicket(back, dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        j.body = back.getUniqueId();
        j.far = false;
        return back;
    }

    /** Whether the chunk under jet {@code j}, {@code seconds} on its way, is ticking entities (loaded and in a player's reach). */
    private static boolean ticking(ServerLevel level, Jet j, double seconds) {
        return level.isPositionEntityTicking(BlockPos.containing(j.x + j.vx * seconds, j.y, j.z + j.vz * seconds));
    }

    /** A battle craft's side (0 or 1), from the stand-in board BattleShips gave it. */
    private static int side(AirshipLink.Craft c) {
        return c.board == null ? 0 : Math.floorMod(c.board.getX() - BattleShips.SIDE_BOARD, 2);
    }

    // ---- hits: rounds, flak and blasts on fighters ----

    /** Seconds a downed fighter falls, burning, before it is gone; how hard it drops (blocks a second, each second). */
    private static final double FALL = 8, DROP = 12;

    /** Whether Sable body {@code body} is a fighter in flight. */
    static boolean isJet(UUID body) {
        return jets.stream().anyMatch(j -> j.body.equals(body));
    }

    /** {@code damage} to the fighter whose body is {@code body} (a round in it); true if it is one. */
    static boolean damage(ServerLevel level, UUID body, double damage) {
        for (Jet j : jets) {
            if (j.body.equals(body)) {
                hurt(level, j, damage);
                return true;
            }
        }
        return false;
    }

    /** A burst (flak, a missile) of {@code damage} at {@code at}: every fighter within {@code reach} takes its share, less further off. */
    static void burst(ServerLevel level, Vec3 at, double reach, double damage) {
        for (Jet j : new ArrayList<>(jets)) {
            double d = at.distanceTo(new Vec3(j.x, j.y, j.z));
            if (d < reach) {
                hurt(level, j, damage * (1 - d / reach));
            }
        }
    }

    private static void hurt(ServerLevel level, Jet j, double damage) {
        if (j.downed >= 0) {
            return;
        }
        j.hp -= damage;
        level.sendParticles(ParticleTypes.SMOKE, j.x, j.y, j.z, 4, 0.5, 0.5, 0.5, 0.02);
        if (j.hp <= 0) {
            j.downed = 0; // shot down: it falls burning
            level.sendParticles(ParticleTypes.EXPLOSION, j.x, j.y, j.z, 1, 0, 0, 0, 0);
            level.playSound(null, j.x, j.y, j.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 2, 1.2f);
        }
    }

    /** A downed fighter: on along its way, dropping ever faster, smoke and flame behind; gone with a blast on the ground or after {@link #FALL}. */
    private static void fall(ServerLevel level, Jet j, @Nullable ServerSubLevel sub, double dt) {
        j.downed += dt;
        j.vy -= DROP * dt;
        j.vx *= 1 - 0.3 * dt;
        j.vz *= 1 - 0.3 * dt;
        j.x += j.vx * dt;
        j.y += j.vy * dt;
        j.z += j.vz * dt;
        level.sendParticles(ParticleTypes.LARGE_SMOKE, j.x, j.y, j.z, 3, 0.3, 0.3, 0.3, 0.02);
        level.sendParticles(ParticleTypes.FLAME, j.x, j.y, j.z, 2, 0.2, 0.2, 0.2, 0.02);
        if (j.downed > FALL || j.y <= groundY(level, j) + 1) {
            if (sub != null) { // far, it blasts no unloaded chunk
                level.explode(null, j.x, j.y, j.z, 2f, Level.ExplosionInteraction.BLOCK);
                SubLevelContainer.getContainer(level).removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            }
            jets.remove(j);
            return;
        }
        if (sub != null) {
            steer(level, sub, j);
        }
    }

    /** The nearest enemy fighter in flight within {@code reach} of {@code at}, for craft {@code side}'s side; null if none. */
    @Nullable
    private static Jet enemyJet(UUID side, Vector3d at, double reach) {
        Jet best = null;
        double near = reach * reach;
        for (Jet o : jets) {
            if (o.downed < 0 && o.age >= RISE && !LevititeMissiles.sameSide(o.carrier, side)) {
                double d = at.distanceSquared(o.x, o.y, o.z);
                if (d < near) {
                    near = d;
                    best = o;
                }
            }
        }
        return best;
    }

    /**
     * For ship {@code ship}'s gunners (the user's, 2026-11-26: ship autocannons fire on fighters): the nearest enemy
     * fighter within {@code reach} of {@code from}, {its middle, its velocity in blocks a tick}; null if none.
     */
    @Nullable
    static Vec3[] enemyFighter(UUID ship, Vec3 from, double reach) {
        Jet j = enemyJet(ship, new Vector3d(from.x, from.y, from.z), reach);
        return j == null ? null : new Vec3[]{new Vec3(j.x, j.y, j.z), new Vec3(j.vx / 20, j.vy / 20, j.vz / 20)};
    }

    /** Where the fighter whose body is {@code body} is, or null (a missile's target). */
    @Nullable
    static double[] where(UUID body) {
        for (Jet j : jets) {
            if (j.body.equals(body) && j.downed < 0) {
                return new double[]{j.x, j.y, j.z};
            }
        }
        return null;
    }

    /** The nearest enemy fighter's body within {@code reach} of {@code at} for {@code side}, or null (a missile boat's target). */
    @Nullable
    static UUID enemyFighterBody(UUID side, Vec3 at, double reach) {
        Jet j = enemyJet(side, new Vector3d(at.x, at.y, at.z), reach);
        return j == null ? null : j.body;
    }

    /** The carrier's foe: its ordered target, else the nearest ship of another side within {@link #FOE_REACH}. */
    @Nullable
    private static AirshipLink.Craft foe(AirshipLink.Craft c) {
        AirshipLink.Craft t = c.target == null ? null : AirshipLink.crafts.get(c.target);
        if (t != null && t.last != null) {
            return t;
        }
        AirshipLink.Craft best = null;
        double near = c.passive ? Double.MAX_VALUE : FOE_REACH * FOE_REACH; // a battle's fighters go for its foes wherever they are
        for (AirshipLink.Craft o : AirshipLink.crafts.values()) {
            if (o.last != null && !LevititeMissiles.sameSide(o.id, c.id) && o.last.distanceToSqr(c.last) < near) {
                near = o.last.distanceToSqr(c.last);
                best = o;
            }
        }
        return best;
    }

    /**
     * Where carrier {@code c}'s fighters strike: its foe craft ({@link #foe}), or for a battle's carrier the enemy ship
     * nearest it as the battle has it, if nearer (most enemy ships are only numbers, with no craft); null if none.
     */
    @Nullable
    private static Vec3 foeAt(AirshipLink.Craft c) {
        AirshipLink.Craft f = foe(c);
        Vec3 numbers = deckFoes.get(c.id);
        if (f == null || c.target == null && numbers != null && numbers.distanceToSqr(c.last) < f.last.distanceToSqr(c.last)) {
            return numbers;
        }
        return f.last;
    }

    /** Launches its next fighter; how many it has launched now (none left aboard: as many as before). */
    private static int launch(ServerLevel level, AirshipLink.Craft c) {
        int n = launched.getOrDefault(c.id, 0);
        // Its jets are what it carries: every one racked aboard; a ship only numbers, its card's.
        MissileRacks.Rack rack = MissileRacks.takeRack(level, c.id, true);
        ServerSubLevel body = rack == null ? null : rack.taken;
        if (body == null && (!decks.containsKey(c.id) || n >= c.card.jets)) {
            return n; // none left aboard
        }
        launched.put(c.id, n + 1);
        Vec3 v = Airships.velocity(level, c.body);
        Jet j;
        if (body != null) { // off its real deck
            Vector3d at = body.logicalPose().transformPosition(MissileRacks.middle(body), new Vector3d());
            j = new Jet(c.id, body.getUniqueId(), at.x, at.y, at.z, v == null ? 0 : v.x, v == null ? 0 : v.y, v == null ? 0 : v.z);
        } else { // a carrier only numbers: off where it is, far (drawn as a sprite) till it flies into ticking chunks
            j = new Jet(c.id, UUID.randomUUID(), c.last.x, c.last.y + LIFT_OFF, c.last.z, 0, 0, 0);
            j.far = true;
        }
        if (rack != null) {
            j.nose = rack.nose;
            j.parts = rack.parts;
        }
        Vector3d at = new Vector3d(j.x, j.y, j.z);
        j.squad = n / SQUAD;
        j.slot = n % SQUAD;
        jets.add(j);
        JetSounds.takeOff(level, new Vec3(at.x, at.y, at.z));
        return n + 1;
    }

    /** Jet {@code j}'s squad leader now: the lowest place of its squad still flying past its take-off; null if that is itself. */
    @Nullable
    private static Jet leader(Jet j) {
        Jet best = null;
        for (Jet o : jets) {
            if (o.carrier.equals(j.carrier) && o.squad == j.squad && o.age >= RISE + RUN && (best == null || o.slot < best.slot)) {
                best = o;
            }
        }
        return best == null || best == j || best.slot > j.slot ? null : best;
    }

    /** One step of a fighter: its numbers steered as its phase says, its body flown onto them, its guns fired when they bear. */
    private static void fly(ServerLevel level, Jet j, @Nullable ServerSubLevel sub, AirshipLink.Craft carrier, double dt) {
        AirCard card = AirCard.FIGHTER;
        j.age += dt;
        Vector3d heading = sub != null ? new Quaterniond(sub.logicalPose().orientation()).transform(new Vector3d(Math.sin(j.nose), 0, Math.cos(j.nose))) // its nose
                : j.vx * j.vx + j.vz * j.vz > 1e-9 ? new Vector3d(j.vx, j.vy, j.vz).normalize() : new Vector3d(0, 0, 1); // far: its way
        double speed = Math.min(card.speed, Math.sqrt(j.vx * j.vx + j.vy * j.vy + j.vz * j.vz) + card.speed * dt);
        Vector3d dir;
        Vec3 foe = foeAt(carrier);
        if (j.age < RISE) {
            dir = new Vector3d(0, 1, 0); // up off the deck
            speed = 6;
        } else if (j.age < RISE + RUN) {
            dir = new Vector3d(heading.x, 0.1, heading.z).normalize(); // ahead, as it was parked: along its carrier's bow run
        } else {
            Vector3d aim;
            Jet lead = leader(j), enemy;
            j.onNumbers = false;
            if (lead != null) {
                // A wingman: in echelon off its leader's quarter (its first wingman left, its second right), where it will be.
                double h = Math.max(1e-6, Math.hypot(lead.vx, lead.vz)), fx = lead.vx / h, fz = lead.vz / h;
                double side = (j.slot % 2 == 1 ? -1 : 1) * WING * j.slot, back = -WING * j.slot;
                aim = new Vector3d(lead.x + lead.vx * 0.3 + fz * side + fx * back, lead.y + lead.vy * 0.3,
                        lead.z + lead.vz * 0.3 - fx * side + fz * back);
                speed = Math.min(card.speed * 1.15, speed + card.speed * dt); // a little faster, to keep up
                j.mark = lead.mark; // its guns on its leader's mark
                j.onNumbers = lead.onNumbers;
                j.run = lead.run; // diving with it
            } else if ((enemy = enemyJet(j.carrier, new Vector3d(j.x, j.y, j.z), DOGFIGHT_REACH)) != null) {
                // A dogfight: after the nearest enemy fighter, aimed where it will be; breaking off only short of ramming it.
                j.run = 0;
                double lead2 = Math.min(1, new Vector3d(enemy.x, enemy.y, enemy.z).distance(j.x, j.y, j.z) / Math.max(1, speed));
                aim = new Vector3d(enemy.x + enemy.vx * lead2, enemy.y + enemy.vy * lead2, enemy.z + enemy.vz * lead2);
                j.mark = new Vector3d(aim);
                if (j.out > 0) {
                    j.out -= dt;
                    aim = new Vector3d(j.x + j.vx, j.y + 10, j.z + j.vz);
                } else if (aim.distance(j.x, j.y, j.z) < RAM) {
                    j.out = 0.5;
                }
            } else if (foe != null) {
                // A dive-bombing run (DIVE_ANGLE): up to its point over the ship, down at it, out and round again.
                Vector3d ship = new Vector3d(foe.x, foe.y + 6, foe.z);
                j.mark = new Vector3d(ship);
                j.onNumbers = foe == deckFoes.get(carrier.id);
                if (j.out > 0) { // pulled out: climbing away along its way, before coming round for the next
                    j.out -= dt;
                    j.run = CLIMBING;
                    double h = Math.max(1e-6, Math.hypot(j.vx, j.vz));
                    aim = new Vector3d(j.x + j.vx / h * 100 * Math.cos(PULL_UP), j.y + 100 * Math.sin(PULL_UP), j.z + j.vz / h * 100 * Math.cos(PULL_UP));
                } else if (j.run == DIVING) {
                    aim = ship;
                    if (ship.distance(j.x, j.y, j.z) < BREAK_AT) {
                        j.out = OUT / Math.max(1, speed); // its break-away, as far whatever its speed
                    }
                } else {
                    j.run = CLIMBING;
                    aim = diveEntry(ship, j, card);
                    if (aim.distance(j.x, j.y, j.z) < ENTRY_NEAR) {
                        j.run = DIVING;
                    }
                }
            } else { // no foe: circling its carrier
                j.run = 0;
                j.mark = null;
                double t = j.age * card.speed / ORBIT + j.squad * Math.PI; // the two squads on opposite sides
                aim = new Vector3d(carrier.last.x + Math.cos(t) * ORBIT, carrier.last.y + 40, carrier.last.z + Math.sin(t) * ORBIT);
            }
            if (aim.y < groundY(level, j) + 15) {
                aim.y = groundY(level, j) + 25; // never into the ground
            }
            dir = turn(new Vector3d(j.vx, j.vy, j.vz), aim.sub(j.x, j.y, j.z), Math.toRadians(card.turn) * dt);
            if (level.getGameTime() % BURST_EVERY == 0) {
                if (j.mark == null) {
                    tally[0]++;
                } else if ((lead != null ? lead.out > 0 : j.out > 0) || j.run == CLIMBING) {
                    tally[1]++; // breaking away, or climbing for its dive: no shot
                } else if (j.run == DIVING) {
                    guns(level, j, sub, heading, j.mark, FIRE_TO, FIRE_FROM);
                } else {
                    guns(level, j, sub, heading, j.mark, 0, GUN_REACH + 40);
                }
            }
        }
        j.vx = dir.x * speed;
        j.vy = dir.y * speed;
        j.vz = dir.z * speed;
        j.x += j.vx * dt;
        j.y += j.vy * dt;
        j.z += j.vz * dt;
        if (sub != null) {
            steer(level, sub, j);
        }
    }

    private static double groundY(ServerLevel level, Jet j) {
        // Not hasChunkAt or getHeight: both wait on a chunk still loading (Spark MwgaSpalwC: 3%).
        int x = (int) Math.floor(j.x), z = (int) Math.floor(j.z);
        var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) {
            return level.getSeaLevel(); // reading the height would load its chunk
        }
        return chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
    }

    /** {@code from}'s direction turned toward {@code to} by at most {@code most} radians (straight on if it has none). */
    static Vector3d turn(Vector3d from, Vector3d to, double most) {
        Vector3d a = from.lengthSquared() < 1e-9 ? new Vector3d(to).normalize() : new Vector3d(from).normalize();
        Vector3d b = new Vector3d(to).normalize();
        double angle = Math.acos(Math.max(-1, Math.min(1, a.dot(b))));
        if (angle <= most || angle < 1e-9) {
            return b;
        }
        return a.add(b.sub(a, new Vector3d()).mul(most / angle)).normalize();
    }

    /** Its body flown onto its numbers: their velocity plus a pull back to them, its bow turned along them, level but for climb or dive. */
    private static void steer(ServerLevel level, ServerSubLevel sub, Jet j) {
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return;
        }
        Vector3d middle = sub.logicalPose().transformPosition(MissileRacks.middle(sub), new Vector3d());
        if (!level.getBlockState(BlockPos.containing(middle.x, middle.y - 1, middle.z)).isAir() && j.age > RISE + RUN) {
            level.explode(null, middle.x, middle.y, middle.z, 2f, Level.ExplosionInteraction.BLOCK); // flown into the ground
            SubLevelContainer.getContainer(level).removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            return;
        }
        Vector3d want = new Vector3d(j.vx, j.vy, j.vz).add(new Vector3d(j.x, j.y, j.z).sub(middle).mul(6));
        double horiz = Math.hypot(j.vx, j.vz);
        Quaterniond goal = horiz < 1e-6 ? new Quaterniond(sub.logicalPose().orientation())
                : new Quaterniond().rotationY(Math.atan2(j.vx, j.vz)).rotateX(-Math.atan2(j.vy, horiz)).rotateY(-j.nose); // its nose on its way
        Quaterniond turn = goal.mul(new Quaterniond(sub.logicalPose().orientation()).invert()).normalize();
        double s = turn.w < 0 ? -1 : 1;
        Vector3d axis = new Vector3d(turn.x * s, turn.y * s, turn.z * s);
        double sin = axis.length();
        Vector3d spin = axis.mul(sin < 1e-12 ? 0 : 2 * Math.atan2(sin, turn.w * s) / sin * 8);
        body.addLinearAndAngularVelocity(want.sub(body.getLinearVelocity(new Vector3d())), spin.sub(body.getAngularVelocity(new Vector3d())));
        SubLevelContainer.getContainer(level).physicsSystem().getPipeline().wakeUp(sub);
        Vector3d tail = new Vector3d(middle).fma(-6, new Vector3d(j.vx, j.vy, j.vz).normalize());
        level.sendParticles(ParticleTypes.SMALL_FLAME, tail.x, tail.y, tail.z, 2, 0.1, 0.1, 0.1, 0.01);
    }

    /**
     * Where a fighter's dive at {@code ship} starts: {@link #DIVE_START} back up its dive from the ship, {@link #DIVE_ANGLE}
     * over level, on the side the fighter is (it comes round and climbs to it), never over its card's ceiling.
     */
    private static Vector3d diveEntry(Vector3d ship, Jet j, AirCard card) {
        return diveEntry(ship, j.x, j.z, j.vx, j.vz, card.ceiling);
    }

    /** {@link #diveEntry} for a fighter at (x, z) flying (vx, vz), under {@code ceiling}. */
    static Vector3d diveEntry(Vector3d ship, double x, double z, double vx, double vz, double ceiling) {
        double bx = x - ship.x, bz = z - ship.z, b = Math.hypot(bx, bz);
        if (b < 1) { // right over it: the side it is flying to
            bx = vx;
            bz = vz;
            b = Math.max(1e-6, Math.hypot(bx, bz));
        }
        double out = DIVE_START * Math.cos(DIVE_ANGLE);
        return new Vector3d(ship.x + bx / b * out, Math.min(ceiling, ship.y + DIVE_START * Math.sin(DIVE_ANGLE)), ship.z + bz / b * out);
    }

    /**
     * A burst, if its mark lies ahead between {@code from} and {@code to} blocks off: a Big Cannons AP autocannon round
     * from each of its guns (fire).
     */
    private static void guns(ServerLevel level, Jet j, @Nullable ServerSubLevel sub, Vector3d heading, Vector3d mark, double near, double far) {
        Vector3d to = new Vector3d(mark).sub(j.x, j.y, j.z);
        if (to.length() > far || to.length() < near) {
            tally[2]++;
            return;
        }
        if (heading.angle(to) > GUN_CONE) {
            tally[3]++;
            worstCone = Math.max(worstCone, heading.angle(to));
            return;
        }
        tally[4]++;
        if (j.onNumbers) { // no real ship there for its rounds to hit: the battle takes the burst on its numbers
            RecruitsBattle.fighterStrike(deckFoeShips.getOrDefault(j.carrier, -1), BURST_DAMAGE);
        }
        if (sub == null) { // far: from its numbers, its bow along its way, as far ships fire
            fire(level, new Vector3d(j.x, j.y, j.z), new Quaterniond().rotationY(Math.atan2(j.vx, j.vz))
                    .rotateX(-Math.atan2(j.vy, Math.hypot(j.vx, j.vz))), new Vec3(j.vx, j.vy, j.vz));
            return;
        }
        fire(level, sub.logicalPose().transformPosition(MissileRacks.middle(sub), new Vector3d()),
                new Quaterniond(sub.logicalPose().orientation()).rotateY(j.nose), new Vec3(j.vx, j.vy, j.vz)); // along its nose
    }

    /** Where on the flight {@code from}–{@code to} a round of {@code shooter}'s side passes within {@code reach} of a far enemy fighter (it has no body to strike); null if nowhere. */
    @Nullable
    static Vec3 farOnPath(Vec3 from, Vec3 to, @Nullable UUID shooter, double reach) {
        Vec3 best = null;
        for (Jet j : jets) {
            if (j.far && j.downed < 0 && shooter != null && !LevititeMissiles.sameSide(j.carrier, shooter)) {
                Vec3 at = new Vec3(j.x, j.y, j.z), on = AirThreats.closest(from, to, at);
                if (on.distanceTo(at) <= reach && (best == null || on.distanceToSqr(from) < best.distanceToSqr(from))) {
                    best = on;
                }
            }
        }
        return best;
    }

    /** {@code damage} to the far fighter nearest {@code at} (a round {@link #farOnPath} found in it). */
    static void hurtFar(ServerLevel level, Vec3 at, double damage) {
        Jet best = null;
        for (Jet j : jets) {
            if (j.far && j.downed < 0 && (best == null || at.distanceToSqr(j.x, j.y, j.z) < at.distanceToSqr(best.x, best.y, best.z))) {
                best = j;
            }
        }
        if (best != null) {
            hurt(level, best, damage);
        }
    }

    /** Its two guns' muzzles in a fighter's frame from its middle: at the wing roots, out past its nose. */
    private static final double GUN_SIDE = 2, GUN_AHEAD = 8;

    /**
     * A fighter's burst (the user's, 2026-11-26): one real AP autocannon round, a tracer, from each wing-root gun along
     * its bow, with its own way on; a fighter in the middle {@code middle}, turned {@code orientation}, moving {@code
     * velocity} (blocks a second). Fired out past its nose, so they never strike it.
     */
    static void fire(ServerLevel level, Vector3d middle, org.joml.Quaterniondc orientation, Vec3 velocity) {
        Quaterniond q = new Quaterniond(orientation);
        Vector3d bow = q.transform(new Vector3d(0, 0, 1)), across = q.transform(new Vector3d(1, 0, 0));
        List<Vec3> muzzles = new ArrayList<>();
        for (int s : new int[]{-1, 1}) {
            Vector3d m = new Vector3d(middle).fma(GUN_AHEAD, bow).fma(s * GUN_SIDE, across);
            muzzles.add(new Vec3(m.x, m.y, m.z));
        }
        CannonLink.fighterBurst(level, muzzles, new Vec3(bow.x, bow.y, bow.z), velocity);
        level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 0.5f, 2f);
    }
}
