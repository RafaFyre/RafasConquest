package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import rafasconquest.RafasConquest;
import rafasconquest.battle.AirCard;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Airships we fly: any Sable body (an Aeronautics airship built by hand) taken over and flown as its air card says, by
 * setting its velocity and spin each tick as {@link BattleShips} sails ships ({@link Airships} does that). Its own
 * balloons and propellers still work, but our helm has the last word. Touches no Sable API itself.
 */
public final class AirshipLink {
    /**
     * One airship: its Sable body, card, which way its bow points in its own frame (radians), and where it flies; the
     * Strategy Board it answers to (null: none) and its number there as a unit in the battle screen; the enemy ship its
     * crews were ordered to fire on (null: none); and whether it is a dummy, a target that only hovers.
     */
    static final class Craft {
        /** Its own id (its first body's), kept for good; its body now, which Sable may rebuild under a new id. */
        final UUID id;
        UUID body;
        /** The tag (key and value) we gave its body, to find it by if Sable rebuilds it; null for a taken airship. */
        String tag, key;
        /** Where it was last seen. */
        Vec3 last;
        final AirCard card;
        final double bowYaw;
        double[] goal;
        BlockPos board;
        final int number = nextNumber++;
        UUID target;
        boolean dummy;
        /** The side a broadside ship keeps to its foe: +1 its left, -1 its right, 0 not chosen yet (it takes the one it is on). */
        int side;
        /** Its deck's height over the lowest of its blocks: a riding balloon's under it. */
        int deckAbove = rafasconquest.style.ShipHulls.DECK + 1;
        /** The player flying it from its helm (null: its captain's AI), the keys they hold ({@code LevititeHelm} bits), and its engines. */
        UUID pilot;
        int keys;
        final rafasconquest.battle.LevititeHelm.Engine engine = new rafasconquest.battle.LevititeHelm.Engine();
        /**
         * Levitite Captain Mode: where the pilot's cursor points (null: not in it), all its guns and turrets laid there,
         * and whether they hold left-click (the main cannons fire) and right-click (the autocannons); its cannon mounts
         * no crew of ours works, as last read, and when, and when each may next be loaded.
         */
        Vec3 aim;
        /** The captain's locked ship's motion (blocks a tick, zero when none is locked): the guns lead it. */
        Vec3 aimMotion = Vec3.ZERO;
        /** The body (or id) of the ship the captain has locked on (null: none): their TARGET monitor shows it. */
        UUID lockOn;
        boolean fireMain, fireAuto;
        java.util.List<BlockPos> mounts = java.util.List.of();
        long mountsRead = Long.MIN_VALUE;
        final Map<BlockPos, Long> loadAt = new HashMap<>();
        /** Those mounts' autocannons' rounds left in their magazines ({@link BigGuns#MAGAZINE} full). */
        final Map<BlockPos, Integer> autoLeft = new HashMap<>();
        /** Fires burning aboard, as last counted ({@code HelmView}). */
        int fires;
        /** Its missiles, anti-air missiles and flares left, and when (game ticks) its AI may next launch each. */
        int missilesLeft, aaLeft, flaresLeft;
        long nextMissile, nextAa;
        /** The player whose squadron it flies in (a major or above at a helm), or null. */
        UUID leader;
        /** A battle's ship that the battle steers (BattleShips): known here for its missiles, fighters and side, never flown by us. */
        boolean passive;
        /** A battle's ship's banner dyes (its fighters' far sprites take them). */
        byte sail, stripe;
        /** The velocity it was last flown at {x, y, z} (its momentum, kept apart from gravity: Airships.flown); null until flown. */
        double[] flown;
        /** A levitite hull's lean, the slope its deck lies along (AirHelm.lean); level until flown. */
        double[] lean = {0, 0};

        Craft(UUID body, AirCard card, double bowYaw) {
            this.id = body;
            this.body = body;
            this.card = card;
            this.bowYaw = bowYaw;
            this.missilesLeft = card.missiles;
            this.aaLeft = card.aaMissiles;
            this.flaresLeft = card.flares;
        }
    }

    static final Map<UUID, Craft> crafts = new HashMap<>();
    /** Airships' unit numbers in the battle screen: far above any battle's own. */
    static final int FIRST_NUMBER = 1_000_000;
    private static int nextNumber = FIRST_NUMBER;
    /** The Strategy Board each player last opened, which is whose airships their battle screen shows. */
    private static final Map<UUID, BlockPos> opened = new HashMap<>();
    /** How near (blocks, across; up or down half that) a spawned airship looks for the Strategy Board it answers to. */
    static final int BOARD_REACH = 32;
    /** The name on a test airship's card in the battle screen. */
    static final String PROTO_NAME = "Proto Airship";
    /** The unit mode the battle screen shows as RELOADING (past Recruits' own), while any of its guns is being reloaded. */
    public static final int RELOADING = 5;
    /** A right-click this near (blocks, across) an enemy airship sends the ships to fire on it, not to fly there. */
    static final double ATTACK_PICK = 20;

    private AirshipLink() {
    }

    public static boolean available() {
        return SableLink.available();
    }

    /**
     * Takes over the Sable body holding {@code pos} as an airship of {@code cardId}, its bow the way {@code look} points
     * (as the taker looks along it). Its turrets take the card's turn and elevation limits. What happened.
     */
    public static String take(ServerLevel level, BlockPos pos, Vec3 look, String cardId) {
        AirCard card = AirCard.byId(cardId);
        if (card == null) {
            return "No air card " + cardId;
        }
        try {
            String said = Airships.take(level, pos, look, card);
            if (said != null) {
                TurretLink.limits(card.turretTurn, card.minElevation, card.maxElevation);
            }
            return said == null ? "That isn't a Sable body" : said;
        } catch (LinkageError e) {
            return "Sable's API doesn't match";
        }
    }

    /**
     * Spawns card {@code cardId}'s airship, its hull's middle at {@code at}, bow toward {@code yaw} (radians, 0 along +z),
     * flown as a taken airship ({@link SkyShips#spawn}): armed with its first Big Cannon and crewed, answering to the
     * Strategy Board nearest {@code by}; or unarmed, a dummy to shoot at. What happened.
     */
    public static String spawn(ServerLevel level, String cardId, Vec3 at, double yaw, boolean armed, Vec3 by) {
        AirCard card = AirCard.byId(cardId);
        if (card == null) {
            return "No air card " + cardId;
        }
        if (!available()) {
            return "Airships need Sable";
        }
        try {
            return SkyShips.spawn(level, card, at.x, at.y, at.z, yaw, armed, armed ? nearestBoard(level, BlockPos.containing(by)) : null);
        } catch (LinkageError e) {
            return "Sable's API doesn't match";
        }
    }

    /** The Strategy Board nearest {@code at} within {@link #BOARD_REACH}; null with none. */
    @org.jetbrains.annotations.Nullable
    static BlockPos nearestBoard(ServerLevel level, BlockPos at) {
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-BOARD_REACH, -BOARD_REACH / 2, -BOARD_REACH),
                at.offset(BOARD_REACH, BOARD_REACH / 2, BOARD_REACH))) {
            if (level.isLoaded(p) && level.getBlockState(p).is(rafasconquest.content.ConquestContent.STRATEGY_BOARD.get())
                    && p.distSqr(at) < nearest) {
                nearest = p.distSqr(at);
                best = p.immutable();
            }
        }
        return best;
    }

    /** Every airship (not the dummies) flies for {@code goal}, or (null) hovers where it is. How many. */
    public static int go(Vec3 goal) {
        int n = 0;
        for (Craft c : crafts.values()) {
            if (!c.dummy) {
                c.goal = goal == null ? null : new double[]{goal.x, goal.y, goal.z};
                n++;
            }
        }
        return n;
    }

    /** A player opened the Strategy Board at {@code board}: their battle screen shows the airships answering to it. */
    public static void opened(net.minecraft.server.level.ServerPlayer player, BlockPos board) {
        opened.put(player.getUUID(), board.immutable());
    }

    /**
     * The airships answering to the Strategy Board {@code player} last opened, as units of their battle screen: one card
     * each (a gunship's), its crew as its soldiers, holding or under way, fighting while it has a target.
     */
    public static java.util.List<rafasconquest.net.ConquestNetwork.UnitInfo> unitInfo(net.minecraft.server.level.ServerPlayer player) {
        java.util.List<rafasconquest.net.ConquestNetwork.UnitInfo> info = new java.util.ArrayList<>();
        BlockPos board = opened.get(player.getUUID());
        if (crafts.isEmpty() || !available()) {
            return info;
        }
        ServerLevel level = player.serverLevel();
        rafasconquest.battle.BattlePlan.Arm gunship = rafasconquest.battle.BattlePlan.Arm.byId("gunship");
        for (Craft c : crafts.values()) {
            // Its board: the one this player opened, or any within reach of where they stand (clicks and replies may cross).
            boolean ours = c.board != null && (c.board.equals(board) || c.board.closerThan(player.blockPosition(), BOARD_REACH));
            Vec3 at = ours ? where(level, c.body) : null;
            if (at == null) {
                continue;
            }
            int[] count = new int[1];
            int[] ids = BigGuns.crew(level, c.id, count);
            info.add(new rafasconquest.net.ConquestNetwork.UnitInfo(c.number, ids.length, count[0], at.x, at.z,
                    BigGuns.reloading(c.id) ? RELOADING : c.goal != null ? 2 : 1, 0,
                    false, 0xFFB000, c.number, false, 1, gunship == null ? 0 : gunship.ordinal(), c.target != null, false, ids, -1, null,
                    at.y, PROTO_NAME, hull(level, c)));
        }
        return info;
    }

    /**
     * The battle screen's orders to {@code player}'s airships (units numbered from {@link #FIRST_NUMBER}), carried out
     * here: a place right-clicked near an enemy airship ({@link #ATTACK_PICK}) has their crews fire on it, holding where
     * they are; anywhere else, they fly there at their height; Hold, they hover. Each order's units come back without the
     * airships, for the battle's own.
     */
    public static void hornOrders(net.minecraft.server.level.ServerPlayer player, java.util.List<int[]> units,
                                  java.util.List<RecruitsBattle.UnitOrder> orders, java.util.List<Vec3> places) {
        BlockPos board = opened.get(player.getUUID());
        ServerLevel level = player.serverLevel();
        boolean mayCommand = rafasconquest.battle.AirRanks.commandsFromTable(Squadrons.rank(player));
        for (int k = 0; k < units.size(); k++) {
            int[] numbers = units.get(k);
            java.util.List<Integer> rest = new java.util.ArrayList<>();
            for (int n : numbers) {
                Craft c = n >= FIRST_NUMBER ? byNumber(n) : null;
                if (n >= FIRST_NUMBER) {
                    if (!mayCommand) {
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal("Only a Colonel or above orders airships from the battle table"), true);
                    } else if (c != null && c.board != null && (c.board.equals(board) || c.board.closerThan(player.blockPosition(), BOARD_REACH))) {
                        order(level, c, orders.get(k), places.get(k));
                    }
                } else {
                    rest.add(n);
                }
            }
            units.set(k, rest.stream().mapToInt(Integer::intValue).toArray());
        }
    }

    private static Craft byNumber(int number) {
        for (Craft c : crafts.values()) {
            if (c.number == number) {
                return c;
            }
        }
        return null;
    }

    private static void order(ServerLevel level, Craft c, RecruitsBattle.UnitOrder order, Vec3 place) {
        Vec3 at = where(level, c.body);
        if (at == null) {
            return;
        }
        switch (order) {
            case HOLD -> {
                c.goal = null;
                c.target = null;
            }
            case GO, MOVE, CHARGE, LEAD_CHARGE, RAM -> {
                if (place == null) {
                    return;
                }
                Craft foe = enemyNear(level, c, place);
                if (foe != null) {
                    c.target = foe.id; // fire on it from where it is (a broadside ship circles it)
                    c.side = 0;
                    c.goal = null;
                } else {
                    c.target = null;
                    c.goal = new double[]{place.x, at.y, place.z};
                }
            }
            default -> {
            }
        }
    }

    /** The airship nearest {@code place} (across) within {@link #ATTACK_PICK} that isn't on {@code c}'s board; null with none. */
    private static Craft enemyNear(ServerLevel level, Craft c, Vec3 place) {
        Craft best = null;
        double nearest = ATTACK_PICK;
        for (Craft o : crafts.values()) {
            Vec3 at = o == c || (o.board != null && o.board.equals(c.board)) ? null : where(level, o.body);
            if (at != null && Math.hypot(at.x - place.x, at.z - place.z) <= nearest) {
                nearest = Math.hypot(at.x - place.x, at.z - place.z);
                best = o;
            }
        }
        return best;
    }

    /** Where the enemy ship {@code ship}'s crews were ordered to fire on is now; null with no order, or it is gone. */
    @org.jetbrains.annotations.Nullable
    static Vec3 targetOf(ServerLevel level, UUID ship) {
        Craft c = crafts.get(ship);
        if (c == null || c.target == null) {
            return null;
        }
        Craft foe = crafts.get(c.target);
        Vec3 at = foe == null ? null : where(level, foe.body);
        if (at == null) {
            c.target = null;
        }
        return at;
    }

    /** Where an airship's body is now (its pose's position); null when it is gone or Sable can't say. */
    @org.jetbrains.annotations.Nullable
    static Vec3 where(ServerLevel level, UUID body) {
        try {
            int deck = rafasconquest.style.ShipHulls.DECK + 1;
            for (Craft c : crafts.values()) {
                if (c.body.equals(body)) {
                    deck = c.deckAbove;
                }
            }
            return Airships.where(level, body, deck);
        } catch (LinkageError e) {
            return null;
        }
    }

    /** Enemy airships this near a player (blocks) are sent to their battle screen to be right-clicked as targets. */
    static final double FOES_SEEN = 600;

    /**
     * The airships not answering to a Strategy Board near {@code player} (nor the one they opened), within {@link
     * #FOES_SEEN}: x, y, z of each one's deck middle, for their battle screen to right-click as a target.
     */
    public static float[] foes(net.minecraft.server.level.ServerPlayer player) {
        if (crafts.isEmpty() || !available()) {
            return new float[0];
        }
        BlockPos board = opened.get(player.getUUID());
        java.util.List<Float> out = new java.util.ArrayList<>();
        for (Craft c : crafts.values()) {
            boolean ours = c.board != null && (c.board.equals(board) || c.board.closerThan(player.blockPosition(), BOARD_REACH));
            Vec3 at = ours ? null : where(player.serverLevel(), c.body);
            if (at != null && at.distanceTo(player.position()) <= FOES_SEEN) {
                out.add((float) at.x);
                out.add((float) at.y);
                out.add((float) at.z);
            }
        }
        float[] f = new float[out.size()];
        for (int i = 0; i < f.length; i++) {
            f[i] = out.get(i);
        }
        return f;
    }

    /** An airship's hull as the battle screen outlines it: {length, width, bow x, bow z}; none when unknown. */
    private static float[] hull(ServerLevel level, Craft c) {
        rafasconquest.core.SeaLanes.Size size = rafasconquest.core.SeaLanes.Size.byId(c.card.hull);
        Vec3 bow;
        try {
            bow = Airships.bow(level, c.body);
        } catch (LinkageError e) {
            bow = null;
        }
        return size == null || bow == null ? new float[0] : new float[]{size.length, size.width, (float) bow.x, (float) bow.z};
    }

    /** Whether body {@code body} is one of our airships' now. */
    static boolean flown(UUID body) {
        for (Craft c : crafts.values()) {
            if (c.body.equals(body)) {
                return true;
            }
        }
        return false;
    }

    /** What every airship we fly is doing, a line each, and the board {@code player} last opened. */
    public static java.util.List<String> list(net.minecraft.server.level.ServerPlayer player) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        BlockPos board = opened.get(player.getUUID());
        lines.add(crafts.size() + " airships flown; your board: " + (board == null ? "none opened" : board.toShortString()));
        for (Craft c : crafts.values()) {
            Vec3 at = where(player.serverLevel(), c.body);
            lines.add("#" + c.number + " " + c.card.id + (c.dummy ? " (dummy)" : "") + ": body "
                    + (at == null ? "NOT FOUND" : "at " + (int) at.x + ", " + (int) at.y + ", " + (int) at.z)
                    + (c.body.equals(c.id) ? "" : " (rebuilt by Sable)") + "; board " + (c.board == null ? "none" : c.board.toShortString())
                    + "; " + (c.target != null ? "firing on a ship" : c.goal != null ? "under way" : "hovering"));
        }
        return lines;
    }

    /** Lets every airship go (Sable may unload it again once no player is near). */
    public static void release(ServerLevel level) {
        try {
            crafts.values().forEach(c -> Airships.release(level, c));
        } catch (LinkageError ignored) {
            // Sable gone or changed: nothing to let go of.
        }
        crafts.clear();
    }

    /** Each overworld tick. */
    public static void tick(ServerLevel level) {
        if (!available()) {
            return;
        }
        try {
            crafts.values().removeIf(c -> !Airships.fly(level, c));
            AirTurrets.tick(level); // a battle's turrets too, and a last ship's, which go with it
            MissileRacks.tick(level);
            if (level.getGameTime() % 2 == 0) {
                helmStates(level);
            }
            GunCues.tick(level);
            HelmView.tick(level);
            Squadrons.tick(level);
            LevititeMissiles.tick(level);
            CarrierWings.tick(level);
            ChunkGuard.tick(level);
        } catch (LinkageError e) {
            crafts.clear();
            RafasConquest.LOGGER.warn("Sable's API doesn't match; airships let go", e);
        }
    }

    /** A player used a Helm: takes or lets go of that ship's helm. A message for them, or null when it isn't on a Sable body. */
    @org.jetbrains.annotations.Nullable
    public static String helm(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state,
                              net.minecraft.server.level.ServerPlayer player) {
        if (!available()) {
            return null;
        }
        try {
            // a player flies one ship at a time
            for (Craft c : crafts.values()) {
                if (player.getUUID().equals(c.pilot) && !c.body.equals(bodyAt(level, pos))) {
                    c.pilot = null;
                    c.keys = 0;
                }
            }
            String said = Airships.helm(level, pos, state, player.getUUID(), Squadrons.rank(player));
            if (said != null && pilotOf(player.getUUID()) == null) {
                rafasconquest.net.LevititeNet.helmState(player, rafasconquest.net.LevititeNet.HelmState.NONE);
            }
            return said;
        } catch (LinkageError e) {
            return null;
        }
    }

    private static UUID bodyAt(ServerLevel level, BlockPos pos) {
        return dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos) instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel sub
                ? sub.getUniqueId() : null;
    }

    /** The ship {@code player} flies, or null. */
    @org.jetbrains.annotations.Nullable
    static Craft pilotOf(UUID player) {
        for (Craft c : crafts.values()) {
            if (player.equals(c.pilot)) {
                return c;
            }
        }
        return null;
    }

    /** Where every ship a player flies is now: a battle's ships near them turn real, to be rammed. */
    static java.util.List<Vec3> pilotedShips() {
        java.util.List<Vec3> out = new java.util.ArrayList<>();
        for (Craft c : crafts.values()) {
            if (c.pilot != null && c.last != null) {
                out.add(c.last);
            }
        }
        return out;
    }

    /** Whether a player is at the helm of Sable body {@code body}'s ship (its hull, or one of its turrets): then no AI steers it. */
    static boolean piloted(UUID body) {
        Craft c = craftOf(body);
        return c != null && c.pilot != null;
    }

    /** A pilot's keys ({@code LevititeHelm} bits); a fire-suppression press spends a charge at once. */
    public static void helmKeys(net.minecraft.server.level.ServerPlayer player, int keys) {
        Craft c = pilotOf(player.getUUID());
        if (c == null) {
            return;
        }
        if ((keys & rafasconquest.battle.LevititeHelm.LEAVE) != 0) { // Levitite Captain Mode closed
            c.pilot = null;
            c.keys = 0;
            c.aim = null;
            c.aimMotion = Vec3.ZERO;
            c.lockOn = null;
            rafasconquest.net.LevititeNet.helmState(player, rafasconquest.net.LevititeNet.HelmState.NONE);
            return;
        }
        if ((keys & rafasconquest.battle.LevititeHelm.SUPPRESS) != 0 && c.engine.suppress()) {
            FireSuppression.douse(player.serverLevel(), c);
        }
        LevititeMissiles.keys(player.serverLevel(), c, keys);
        c.keys = keys & ~rafasconquest.battle.LevititeHelm.PRESSES;
    }

    /** How far (blocks) from their ship a captain's cursor may lay its guns (a far ship drawn off, as its tracers are seen); a farther point (or a bad one) is ignored. */
    private static final double AIM_REACH = 10000;

    /**
     * A captain's cursor in Levitite Captain Mode: where it points in the world, and whether they hold left-click (the
     * main cannons) and right-click (the autocannons). Each press logs what the guns are doing, to see why none fire.
     */
    public static void helmAim(net.minecraft.server.level.ServerPlayer player, Vec3 at, Vec3 motion, boolean main, boolean auto, UUID lock) {
        Craft c = pilotOf(player.getUUID());
        if (c != null) {
            c.lockOn = lock.getMostSignificantBits() == 0 && lock.getLeastSignificantBits() == 0 ? null : lock;
        }
        if (c == null || c.last == null || !Double.isFinite(at.x + at.y + at.z) || at.distanceToSqr(c.last) > AIM_REACH * AIM_REACH) {
            return;
        }
        c.aimMotion = Double.isFinite(motion.x + motion.y + motion.z) && motion.lengthSqr() < 30 * 30 ? motion : Vec3.ZERO;
        if (main && !c.fireMain || auto && !c.fireAuto) {
            RafasConquest.LOGGER.info("[captain] {} fires the {} at {}: {}; {} own mounts", c.card.name, main ? "main cannons" : "autocannons",
                    at, BigGuns.report(c.id, c.body), c.mounts.size());
        }
        c.aim = at;
        c.fireMain = main;
        c.fireAuto = auto;
    }

    /** The airship known by id, hull body or turret body {@code ship}, or null. */
    static Craft craftOf(UUID ship) {
        Craft c = crafts.get(ship);
        if (c != null) {
            return c;
        }
        // asked for every round against every fighter (friend or foe): the slow way worked out once a tick per body
        long now = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() == null ? 0
                : net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().getTickCount();
        if (now != craftsTick) {
            craftsTick = now;
            CRAFT_OF.clear();
        }
        if (CRAFT_OF.containsKey(ship)) {
            return CRAFT_OF.get(ship);
        }
        for (Craft each : crafts.values()) {
            if (ship.equals(each.body)) {
                c = each;
                break;
            }
        }
        // a turret's guns are kept under, and fire from, the turret's own body: its ship is its hull's
        for (int i = 0; c == null && i < AirTurrets.turrets.size(); i++) {
            AirTurrets.Turret t = AirTurrets.turrets.get(i);
            if (ship.equals(t.body) && !ship.equals(t.hull)) {
                c = craftOf(t.hull);
            }
        }
        CRAFT_OF.put(ship, c);
        return c;
    }

    private static final java.util.Map<UUID, Craft> CRAFT_OF = new java.util.HashMap<>();
    private static long craftsTick = Long.MIN_VALUE;

    /**
     * Every Sable body of the ship body {@code body} is part of: its hull, its turrets and its missiles in flight (its own
     * shots and blasts spare them all, the user's 2026-11-29); just {@code body} for any other; empty for null.
     */
    public static java.util.Set<UUID> shipBodies(@org.jetbrains.annotations.Nullable UUID body) {
        if (body == null) {
            return java.util.Set.of();
        }
        // asked by every round in flight each tick (hundreds): worked out once a tick per body
        long now = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() == null ? 0
                : net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().getTickCount();
        if (now != bodiesTick) {
            bodiesTick = now;
            BODIES.clear();
        }
        return BODIES.computeIfAbsent(body, AirshipLink::workOutShipBodies);
    }

    private static final java.util.Map<UUID, java.util.Set<UUID>> BODIES = new java.util.HashMap<>();
    private static long bodiesTick = Long.MIN_VALUE;

    private static java.util.Set<UUID> workOutShipBodies(UUID body) {
        Craft c = craftOf(body);
        if (c == null) {
            return java.util.Set.of(body);
        }
        java.util.Set<UUID> all = new java.util.HashSet<>();
        all.add(body);
        all.add(c.id);
        if (c.body != null) {
            all.add(c.body);
        }
        for (AirTurrets.Turret t : AirTurrets.turrets) {
            if (t.body != null && (t.hull.equals(c.id) || t.hull.equals(c.body))) {
                all.add(t.body);
            }
        }
        LevititeMissiles.bodiesOf(c.id, all);
        return all;
    }

    /** Whether ship {@code ship} has a captain in Levitite Captain Mode: its guns are theirs, not its crews' choosing. */
    static boolean captained(UUID ship) {
        Craft c = craftOf(ship);
        return c != null && c.pilot != null && c.aim != null;
    }

    /** The heavy-cannon class (AirCard.heavyClass) of body {@code body}'s ship (a hull, or one of its turrets); 1 for none of ours. */
    static int heavyClass(@org.jetbrains.annotations.Nullable UUID body) {
        for (UUID each : shipBodies(body)) {
            Craft c = craftOf(each);
            if (c != null) {
                return c.card.heavyClass;
            }
        }
        return 1;
    }

    /** Whether Sable body {@code body} (a hull, or one of its turrets) is of a ship a captain flies in Levitite Captain Mode. */
    static boolean captainedBody(@org.jetbrains.annotations.Nullable UUID body) {
        return captainAim(body) != null;
    }

    /** What the captain of body {@code body}'s ship lays on and how it moves (blocks a tick): {aim, motion}; null with no captain. */
    @org.jetbrains.annotations.Nullable
    static Vec3[] captainAim(@org.jetbrains.annotations.Nullable UUID body) {
        for (UUID each : shipBodies(body)) {
            Craft c = craftOf(each);
            if (c != null && c.pilot != null && c.aim != null) {
                return new Vec3[]{c.aim, c.aimMotion};
            }
        }
        return null;
    }

    /** How the ship ship's captain's locked ship moves (blocks a tick), for its guns to lead; zero with no captain or lock. */
    static Vec3 aimMotionOf(UUID ship) {
        Craft c = craftOf(ship);
        return c != null && c.pilot != null && c.aim != null ? c.aimMotion : Vec3.ZERO;
    }

    /** What ship {@code ship}'s guns and turrets lay on: its captain's cursor in Levitite Captain Mode, else its target. */
    static Vec3 aimOf(ServerLevel level, UUID ship) {
        Craft c = craftOf(ship);
        return c != null && c.pilot != null && c.aim != null ? c.aim : targetOf(level, ship);
    }

    /**
     * Whether ship {@code ship}'s captain holds its {@code auto}cannons' (else main cannons') fire: in Levitite Captain
     * Mode they fire only while right-click (else left-click) is held.
     */
    static boolean holdsFire(UUID ship, boolean auto) {
        Craft c = craftOf(ship);
        return c != null && c.pilot != null && c.aim != null && !(auto ? c.fireAuto : c.fireMain);
    }

    /** The players last told they fly a ship: each told once they no longer do (let go, strayed, or the ship destroyed). */
    private static final java.util.Set<UUID> told = new java.util.HashSet<>();

    /** Tells each pilot their ship's engines, height and speed (the helm's readout), and a past pilot that they no longer fly. */
    private static void helmStates(ServerLevel level) {
        java.util.Set<UUID> flying = new java.util.HashSet<>();
        for (Craft c : crafts.values()) {
            if (c.pilot == null || !(level.getPlayerByUUID(c.pilot) instanceof net.minecraft.server.level.ServerPlayer p)) {
                continue;
            }
            flying.add(c.pilot);
            Vec3 v = Airships.velocity(level, c.body);
            int[] auto = BigGuns.autoRounds(c.id, c.body); // its crewed autocannons', then its own uncrewed ones'
            for (int left : c.autoLeft.values()) {
                auto[0] += left;
                auto[1]++;
            }
            for (BlockPos m : c.mounts) { // its uncrewed big guns: a round each, in the breech or not
                CannonLink.Gun gun = c.autoLeft.containsKey(m) ? null : CannonLink.gun(level, m);
                if (gun != null && !gun.auto()) {
                    auto[2] += gun.speed() > 0 ? 1 : 0;
                    auto[3]++;
                }
            }
            rafasconquest.net.LevititeNet.helmState(p, new rafasconquest.net.LevititeNet.HelmState(true, c.card.name,
                    (float) c.engine.heat, (float) c.engine.cutoff, c.engine.charges, c.last == null ? 0 : (float) c.last.y,
                    v == null ? 0 : (float) v.y, v == null ? 0 : (float) Math.hypot(v.x, v.z), c.engine.burning(c.keys), auto[0], auto[1], auto[2], auto[3]));
        }
        for (UUID was : told) {
            if (!flying.contains(was) && level.getPlayerByUUID(was) instanceof net.minecraft.server.level.ServerPlayer p) {
                rafasconquest.net.LevititeNet.helmState(p, rafasconquest.net.LevititeNet.HelmState.NONE);
            }
        }
        told.clear();
        told.addAll(flying);
    }
}
