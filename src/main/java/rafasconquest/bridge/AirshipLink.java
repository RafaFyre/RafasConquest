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

        Craft(UUID body, AirCard card, double bowYaw) {
            this.id = body;
            this.body = body;
            this.card = card;
            this.bowYaw = bowYaw;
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
        for (int k = 0; k < units.size(); k++) {
            int[] numbers = units.get(k);
            java.util.List<Integer> rest = new java.util.ArrayList<>();
            for (int n : numbers) {
                Craft c = n >= FIRST_NUMBER ? byNumber(n) : null;
                if (n >= FIRST_NUMBER) {
                    if (c != null && c.board != null && (c.board.equals(board) || c.board.closerThan(player.blockPosition(), BOARD_REACH))) {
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
        } catch (LinkageError e) {
            crafts.clear();
            RafasConquest.LOGGER.warn("Sable's API doesn't match; airships let go", e);
        }
    }
}
