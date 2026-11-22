package rafasconquest.bridge;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;
import rafasconquest.core.SeatCities;
import rafasconquest.map.BaseMap;
import rafasconquest.people.CityFactions;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The people at court: each faction's envoy, in a row across the hall facing the throne, split by the rug, so each
 * stands clear of the others from the throne; their followers fill the hall behind; two elite guards at the dais's
 * foot; only the guards bear arms. They stand still (no AI), cannot be hurt, and are cleared when court is called again or ends.
 */
public final class CourtEnvoys {
    /** Tagged on everyone court puts in the hall, so they can be found and cleared. */
    private static final String TAG = "rafasconquest_court";
    private static final String FOLLOWER = "rafasconquest_court_follower";
    private static final String ENVOY = "rafasconquest_court_envoy_";
    private static final String HERALD = "rafasconquest_court_herald";
    private static final String PETITIONER = "rafasconquest_court_petitioner";
    private static final String GUARD = "rafasconquest_court_guard";
    /** On envoys and followers: the lineup slot of the faction they belong to. */
    private static final String OF = "rafasconquest_court_of_";
    /**
     * The group with no seat at court, the Peasantry (an index into CityFactions.ALL): in its place stand the king's
     * spymaster and their agents, who listen to its whispers. Its petitioners still come dressed as peasants.
     */
    public static final int SPIED = 0;
    private static final int BLACK = 0x1D1D21;
    /** Recruits' follow state: hold this position. */
    private static final int HOLD_POSITION = 2;
    /** The envoys' row, its distance from the hall's north wall, and the space between them. */
    private static final int ROW = 9;
    private static final int GAP = 2;
    /**
     * Followers per faction and throne guards in a 3-district court (more by the same share in bigger ones, see
     * {@link #scaled}), and the rows of a 35-wide hall the stragglers fill (from the north wall).
     */
    private static final int FOLLOWERS = 8;
    private static final int GUARDS = 4;
    private static final int STRAGGLERS_FROM = 15;
    private static final int STRAGGLERS_BACK = 8;
    /** A huddle's radius, and how fast people at court walk (Recruits' own pace is a run). */
    private static final double HUDDLE = 1.3;
    private static final double WALK = 0.12;
    /** A player's walk (4.3 blocks a second): a mob's pace goes with its speed squared, so 0.31 to the player's 0.1. */
    private static final double PETITIONER_WALK = 0.31;

    private CourtEnvoys() {
    }

    /**
     * Fills the hall whose inside corner and floor is {@code o} ({@code size} square, the throne on its north wall's
     * middle, the rug {@code rugHalf} either side of it, pillars at {@code pillars}) for the city seating {@code province}.
     */
    public static void seat(ServerLevel level, BlockPos o, int size, int scale, int rugHalf, Set<Long> pillars, int province) {
        clear(level, o, size);
        BaseMap map = rafasconquest.worldgen.ConquestRuntime.map();
        SeatCities.City city = map == null ? null : map.cities().stream().filter(c -> c.province() == province).findFirst().orElse(null);
        if (city == null) {
            return;
        }
        CityFactions.Lineup lineup = CityFactions.lineup(city, map.names().get(province));
        int mid = size / 2;
        float north = Direction.NORTH.toYRot();
        // Everyone named in the city's culture, the same names each time court is called.
        Random named = new Random(province * 131L + 3);
        // The envoys: first right of the rug, then left, outwards.
        for (int f = 0; f < lineup.size(); f++) {
            int side = f % 2 == 0 ? 1 : -1;
            int x = mid + side * (rugHalf + 2 + (f / 2) * GAP);
            AbstractRecruitEntity envoy = dressed(level, lineup, f, true, lineup.group(f).skin());
            if (envoy != null) {
                String name = name(province, named);
                envoy.setCustomName(Component.literal(name != null ? name : "Envoy of " + lineup.names()[f]));
                place(level, envoy, o.offset(x, 1, ROW), north);
                envoy.addTag(ENVOY + f);
                envoy.addTag(OF + f);
            }
        }
        // Their followers: most huddled by faction on the throne's flanks, out of the camera's way between the throne,
        // the rug and the envoys; the last of each faction a straggler, paired off with another in the back of the hall.
        Random r = new Random(province * 31L + 7);
        double stretch = size / 35.0; // a bigger hall spreads its huddles and stragglers out by as much
        double[][] flanks = new double[6][];
        for (int i = 0; i < 6; i++) {
            flanks[i] = new double[]{i % 2 == 0 ? 5 : size - 6, Math.round(4 + (i / 2) * 6 * stretch)};
        }
        int followers = scaled(FOLLOWERS, scale);
        int straggling = followers / 4; // the rest huddle, the bigger the huddle the wider
        int huddled = followers - straggling;
        double radius = HUDDLE * Math.sqrt(huddled / 3.0);
        List<AbstractRecruitEntity> stragglers = new ArrayList<>();
        for (int f = 0; f < lineup.size(); f++) {
            double[] c = flanks[f % flanks.length];
            for (int i = 0; i < followers; i++) {
                AbstractRecruitEntity follower = dressed(level, lineup, f, false, r.nextInt(15));
                if (follower == null) {
                    continue;
                }
                follower.addTag(OF + f);
                String name = name(province, named);
                if (name != null) {
                    follower.setCustomName(Component.literal(name));
                }
                if (i >= huddled) {
                    stragglers.add(follower);
                } else {
                    follower(level, follower, o, c[0], c[1], radius, 2 * Math.PI * i / huddled + r.nextDouble());
                }
            }
        }
        int strayFrom = (int) Math.round(STRAGGLERS_FROM * stretch);
        int strayTo = size - STRAGGLERS_BACK;
        java.util.Collections.shuffle(stragglers, r);
        Set<Long> taken = new HashSet<>(pillars);
        for (int i = 0; i < stragglers.size(); i += 2) { // in pairs, a trio if one is left over
            double[] c = null;
            for (int tries = 0; tries < 30 && c == null; tries++) {
                int x = 3 + r.nextInt(size - 6);
                int z = strayFrom + r.nextInt(strayTo - strayFrom);
                if (Math.abs(x - mid) > rugHalf + 3 && free(taken, x, z)) {
                    taken.add(BlockPos.asLong(x, 0, z));
                    c = new double[]{x, z};
                }
            }
            if (c == null) {
                c = flanks[i / 2 % flanks.length];
            }
            int n = i + 3 == stragglers.size() ? 3 : Math.min(2, stragglers.size() - i);
            for (int k = 0; k < n; k++) {
                follower(level, stragglers.get(i + k), o, c[0], c[1], HUDDLE, 2 * Math.PI * k / n);
            }
            if (n == 3) {
                break;
            }
        }
        // Elite guards in pairs either side of the throne, facing the hall: the first beside the slab ring's corners,
        // the rest along the north wall behind the retinue, out of the camera's way.
        BaseMap.Nation nation = map.holderOf(province);
        for (int k = 0; k < scaled(GUARDS, scale) / 2; k++) {
            for (int side : new int[]{-1, 1}) {
                AbstractRecruitEntity guard = ModEntityTypes.RECRUIT.get().create(level);
                if (guard == null) {
                    continue;
                }
                guard.finalizeSpawn(level, level.getCurrentDifficultyAt(o), MobSpawnType.STRUCTURE, null);
                if (nation != null) {
                    rafasconquest.gear.Armoury.dressTier(guard, 3, map, nation.id());
                }
                AbstractRecruitEntity.applyBiomeAndVariant(guard);
                String name = name(province, named);
                if (name != null) {
                    guard.setCustomName(Component.literal(name));
                }
                place(level, guard, o.offset(mid + side * (3 + 2 * k), 1, k == 0 ? 1 : 0), Direction.SOUTH.toYRot());
                guard.addTag(GUARD);
            }
        }
        // The Herald, beside the rug at the dais's foot, facing across it: calls each petitioner forward.
        AbstractRecruitEntity herald = ModEntityTypes.RECRUIT.get().create(level);
        if (herald != null) {
            herald.setVariant(4);
            rafasconquest.gear.Armoury.wearPieces(herald, 0x7A1E18, 0xC9A24A, "magistuarmoryaddon:fancy_hat", "magistuarmoryaddon:doublet",
                    "minecraft:leather_leggings", "magistuarmoryaddon:shoes", "minecraft:goat_horn", "magistuarmoryaddon:golden_necklace_decoration");
            String name = name(province, named);
            herald.setCustomName(Component.literal(name != null ? name : rafasconquest.data.Dialogue.say("court.herald_name")));
            place(level, herald, o.offset(mid + rugHalf + 2, 1, 6), Direction.WEST.toYRot());
            herald.addTag(HERALD);
        }
    }

    /** The petitioners' clothes, by an issue's look: which group's people they dress as (an index into ALL). */
    private static int lookGroup(String look) {
        return switch (look) {
            case "craftsman" -> 3;
            case "merchant" -> 1;
            case "noble" -> 2;
            case "priest" -> 11;
            case "scholar" -> 4;
            case "hunter" -> 5;
            case "soldier" -> 10;
            case "player" -> 14;
            default -> 0;
        };
    }

    /**
     * Petitioner {@code i} of {@code count} comes in at the great doors, named, and walks up the rug to its place at the
     * dais's foot ({@link #standAt}). Returns them, or null.
     */
    public static AbstractRecruitEntity petitioner(ServerLevel level, BlockPos o, int size, CityFactions.Lineup lineup, String look, String name,
                                                   int i, int count, int variant) {
        AbstractRecruitEntity e = dressedAs(level, lineup, lookGroup(look), false, variant);
        if (e == null) {
            return null;
        }
        int mid = size / 2;
        place(level, e, o.offset(mid - (count - 1) + 2 * i, 1, size - 2), Direction.NORTH.toYRot());
        e.setCustomName(Component.literal(name));
        e.addTag(PETITIONER);
        e.setNoAi(false);
        walking(e);
        var speed = e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.setBaseValue(PETITIONER_WALK);
        }
        e.setHoldPos(standAt(o, size, i, count));
        return e;
    }

    /** A name in the culture of the nation holding {@code province} ("Aldric Kelford"), or null with no map. */
    public static String name(int province, Random r) {
        BaseMap map = rafasconquest.worldgen.ConquestRuntime.map();
        if (map == null || map.realm().cultures().isEmpty()) {
            return null;
        }
        int nation = map.holders()[province];
        int culture = nation >= 0 && nation < map.realm().nationCulture().length ? map.realm().nationCulture()[nation] : 0;
        var c = map.realm().cultures().get(culture);
        return c.givenName(r.nextInt(3) == 0, r) + " " + c.familyName(r);
    }

    /** The lineup slot of the faction an envoy or follower belongs to, or -1 (a guard, the Herald, a petitioner). */
    public static int factionOf(Entity e) {
        for (String t : e.getTags()) {
            if (t.startsWith(OF)) {
                return Integer.parseInt(t.substring(OF.length()));
            }
        }
        return -1;
    }

    public static boolean isEnvoy(Entity e) {
        return e.getTags().stream().anyMatch(t -> t.startsWith(ENVOY));
    }

    /** What an envoy or follower of lineup slot {@code slot} is called at court: "Envoy of …", or the spymaster's people. */
    public static String title(CityFactions.Lineup lineup, int slot, boolean envoy) {
        if (lineup.groups()[slot] == SPIED) {
            return rafasconquest.data.Dialogue.say(envoy ? "court.spymaster_title" : "court.agent_title");
        }
        return envoy ? rafasconquest.data.Dialogue.say("court.envoy_title", "faction", lineup.names()[slot]) : lineup.names()[slot];
    }

    public static boolean isGuard(Entity e) {
        return e.getTags().contains(GUARD);
    }

    /** Where petitioner {@code i} of {@code count} stands before the throne: side by side on the rug, at the dais's foot. */
    public static net.minecraft.world.phys.Vec3 standAt(BlockPos o, int size, int i, int count) {
        double x = o.getX() + size / 2 + 0.5 + (i - (count - 1) / 2.0) * 1.5;
        return new net.minecraft.world.phys.Vec3(x, o.getY() + 1, o.getZ() + 6.5);
    }

    /** Sends a petitioner walking: to {@code to}. */
    public static void walk(Entity e, net.minecraft.world.phys.Vec3 to) {
        if (e instanceof AbstractRecruitEntity r) {
            r.setNoAi(false);
            r.setHoldPos(to);
        }
    }

    /** Puts a petitioner where they were meant to reach, facing the throne (one who could not find the way). */
    public static void arrive(Entity e, net.minecraft.world.phys.Vec3 at) {
        e.teleportTo(at.x, at.y, at.z);
        face(e, Direction.NORTH.toYRot());
    }

    public static void face(Entity e, float yaw) {
        e.setYRot(yaw);
        e.setYHeadRot(yaw);
        if (e instanceof net.minecraft.world.entity.LivingEntity l) {
            l.setYBodyRot(yaw);
        }
    }

    /** Those stilled for the holder's entrance who walked about before it. */
    private static final String STILLED = "rafasconquest_court_stilled";

    /**
     * The holder's entrance: everyone in the hall stands still, faces {@code holder} and bows their head ({@code down}),
     * kept each tick as they pass; or, the holder seated, looks up again, and those who mingled before mingle again.
     */
    public static void homage(ServerLevel level, BlockPos o, int size, Entity holder, boolean down) {
        for (Entity e : tagged(level, o, size, TAG)) {
            if (down) {
                if (e instanceof AbstractRecruitEntity r && !r.isNoAi()) {
                    r.setNoAi(true);
                    r.getNavigation().stop();
                    r.addTag(STILLED);
                }
                face(e, (float) Math.toDegrees(Math.atan2(-(holder.getX() - e.getX()), holder.getZ() - e.getZ())));
                e.setXRot(40);
            } else {
                e.setXRot(0);
                if (e.removeTag(STILLED) && e instanceof AbstractRecruitEntity r) {
                    r.setNoAi(false);
                }
            }
        }
    }

    /** The walkway's half width about the rug's middle: the three-wide rug and a block either side. */
    private static final double WALKWAY = 2.5;

    /**
     * Clears the walkway for the holder's entrance: anyone standing on or beside the rug, from the dais to the doors, is
     * put just off it on their own side (done in the fade's black, before the hall is stilled by {@link #homage}).
     */
    public static void clearWalk(ServerLevel level, BlockPos o, int size) {
        double mid = o.getX() + size / 2 + 0.5;
        for (Entity e : tagged(level, o, size, TAG)) {
            double off = e.getX() - mid;
            if (Math.abs(off) < WALKWAY && e.getZ() > o.getZ() + 4) {
                if (e instanceof AbstractRecruitEntity r) {
                    r.getNavigation().stop();
                    r.setHoldPos(new net.minecraft.world.phys.Vec3(mid + Math.copySign(WALKWAY + 0.5, off), e.getY(), e.getZ()));
                }
                e.teleportTo(mid + Math.copySign(WALKWAY + 0.5, off), e.getY(), e.getZ());
            }
        }
    }

    /** A bow: kneeling down (crouched, head bent) or rising again. They stay still until sent walking ({@link #walk}). */
    public static void bow(Entity e, boolean down) {
        if (e instanceof AbstractRecruitEntity r) {
            r.setNoAi(true); // still while they bow and plead: Recruits' AI would wander off mid-plea
        }
        e.setPose(down ? net.minecraft.world.entity.Pose.CROUCHING : net.minecraft.world.entity.Pose.STANDING);
        e.setXRot(down ? 40 : 0);
    }

    /**
     * One tick of how a petitioner takes the judgement, {@code t} ticks after it: the glad jump for joy; the rest hang
     * their heads or shake a fist ({@code angry}).
     */
    public static void emote(Entity e, boolean glad, boolean angry, int t) {
        if (!(e instanceof AbstractRecruitEntity r)) {
            return;
        }
        if (glad) {
            r.setNoAi(false);
            if (t % 14 == 0 && r.onGround()) {
                r.setDeltaMovement(r.getDeltaMovement().add(0, 0.42, 0));
                r.hasImpulse = true;
            }
        } else if (angry) {
            r.setNoAi(true);
            if (t % 8 == 0) {
                r.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        } else {
            r.setNoAi(true);
            r.setXRot(55); // head hung
        }
    }

    /** The Herald of the hall at {@code o}, or null. */
    public static Entity herald(ServerLevel level, BlockPos o, int size) {
        return tagged(level, o, size, HERALD).stream().findFirst().orElse(null);
    }

    /** The envoy of lineup slot {@code slot}, or null. */
    public static Entity envoy(ServerLevel level, BlockPos o, int size, int slot) {
        return tagged(level, o, size, ENVOY + slot).stream().findFirst().orElse(null);
    }

    public static boolean isPetitioner(Entity e) {
        return e.getTags().contains(PETITIONER);
    }

    /** Anyone court put in a hall. */
    public static boolean atCourt(Entity e) {
        return e.getTags().contains(TAG);
    }

    private static List<Entity> tagged(ServerLevel level, BlockPos o, int size, String tag) {
        AABB hall = new AABB(o.getX() - 2, o.getY(), o.getZ() - 2, o.getX() + size + 2, o.getY() + 16, o.getZ() + size + 8);
        return level.getEntities((Entity) null, hall, e -> e.getTags().contains(tag));
    }

    /** A follower in their huddle about (cx, cz) of the hall at {@code o}, at angle {@code a} round it; they walk, and stay. */
    private static void follower(ServerLevel level, AbstractRecruitEntity e, BlockPos o, double cx, double cz, double radius, double a) {
        double x = o.getX() + cx + 0.5 + Math.cos(a) * radius;
        double z = o.getZ() + cz + 0.5 + Math.sin(a) * radius;
        float inward = (float) Math.toDegrees(Math.atan2(Math.cos(a), -Math.sin(a))); // facing the huddle's middle
        place(level, e, BlockPos.containing(x, o.getY() + 1, z), inward);
        e.getPersistentData().putDouble("courtHuddleX", o.getX() + cx + 0.5);
        e.getPersistentData().putDouble("courtHuddleZ", o.getZ() + cz + 0.5);
        e.getPersistentData().putDouble("courtHuddleR", radius);
        e.addTag(FOLLOWER);
        e.setNoAi(false); // they shuffle about their huddle (see mingle)
        walking(e);
        e.setHoldPos(new net.minecraft.world.phys.Vec3(x, o.getY() + 1, z));
    }

    /** Someone at court who moves: at a walk, holding the place they are given. */
    private static void walking(AbstractRecruitEntity e) {
        var speed = e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.setBaseValue(WALK);
        }
        e.setHunger(100);
        e.setMoral(100);
        e.setShouldHoldPos(true);
        e.setFollowState(HOLD_POSITION);
    }

    /**
     * Out of session (the Court View): each envoy leaves the row for their own faction's huddle and mills about in it
     * like their followers. Hold Court seats the hall again, row and all.
     */
    public static void loosen(ServerLevel level, BlockPos o, int size) {
        AABB hall = new AABB(o.getX(), o.getY(), o.getZ(), o.getX() + size, o.getY() + 6, o.getZ() + size);
        List<AbstractRecruitEntity> all = level.getEntitiesOfClass(AbstractRecruitEntity.class, hall, e -> e.getTags().contains(TAG));
        for (AbstractRecruitEntity envoy : all) {
            int slot = isEnvoy(envoy) ? factionOf(envoy) : -1;
            AbstractRecruitEntity huddle = slot < 0 ? null : all.stream()
                    .filter(e -> e.getTags().contains(FOLLOWER) && factionOf(e) == slot).findFirst().orElse(null);
            if (huddle == null) {
                continue;
            }
            for (String key : new String[]{"courtHuddleX", "courtHuddleZ", "courtHuddleR"}) {
                envoy.getPersistentData().putDouble(key, huddle.getPersistentData().getDouble(key));
            }
            envoy.addTag(FOLLOWER);
            envoy.setNoAi(false);
            walking(envoy);
            envoy.setHoldPos(huddle.position());
        }
    }

    /** The followers mingle: now and then some of them shuffle to another place in their own huddle, a step or two at most. */
    public static void mingle(ServerLevel level, BlockPos o, int size, int rugHalf, Random r) {
        AABB hall = new AABB(o.getX(), o.getY(), o.getZ(), o.getX() + size, o.getY() + 6, o.getZ() + size);
        for (AbstractRecruitEntity e : level.getEntitiesOfClass(AbstractRecruitEntity.class, hall, e -> e.getTags().contains(FOLLOWER))) {
            if (r.nextInt(4) != 0) {
                continue; // the rest keep talking where they are
            }
            double a = r.nextDouble() * Math.PI * 2;
            double radius = e.getPersistentData().contains("courtHuddleR") ? e.getPersistentData().getDouble("courtHuddleR") : HUDDLE;
            double x = e.getPersistentData().getDouble("courtHuddleX") + Math.cos(a) * radius;
            double z = e.getPersistentData().getDouble("courtHuddleZ") + Math.sin(a) * radius;
            e.setHoldPos(new net.minecraft.world.phys.Vec3(x, e.getY(), z));
        }
    }

    /** The player's retinue at court: stood either side of the dais, by their lord, nearest first. */
    public static void retinue(net.minecraft.server.level.ServerPlayer player, ServerLevel level, BlockPos o, int size) {
        int mid = size / 2;
        int i = 0;
        for (java.util.UUID id : rafasconquest.peerage.Peerage.get(player.server).of(player.getUUID()).retinue.keySet()) {
            for (ServerLevel l : player.server.getAllLevels()) {
                Entity member = l.getEntity(id);
                if (member == null) {
                    continue;
                }
                int side = i % 2 == 0 ? -1 : 1;
                int x = mid + side * (4 + 2 * ((i / 2) / 4)); // two files each side, four deep
                int z = 1 + (i / 2) % 4;
                member.teleportTo(level, o.getX() + x + 0.5, o.getY() + 1, o.getZ() + z + 0.5, java.util.Set.of(),
                        side < 0 ? Direction.EAST.toYRot() : Direction.WEST.toYRot(), 0);
                i++;
                break;
            }
        }
    }

    /** A 3-district court's {@code base} people, grown by the seat's districts a side (9 districts: three times as many). */
    static int scaled(int base, int scale) {
        return Math.round(base * scale / 3f);
    }

    /** No one already there, nor in the squares round it (so nobody stands in another's face). */
    private static boolean free(Set<Long> taken, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (taken.contains(BlockPos.asLong(x + dx, 0, z + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** One of faction {@code slot}'s people, its leader's outfit or its people's, as on the City Manager's poster. */
    private static AbstractRecruitEntity dressed(ServerLevel level, CityFactions.Lineup lineup, int slot, boolean leader, int variant) {
        if (lineup.groups()[slot] == SPIED) { // the spymaster in black, with a golden cross; their agents cloaked and hooded
            AbstractRecruitEntity e = ModEntityTypes.RECRUIT.get().create(level);
            if (e != null) {
                String a = "magistuarmoryaddon:";
                e.setVariant(variant);
                if (leader) {
                    rafasconquest.gear.Armoury.wearPieces(e, BLACK, BLACK, null, a + "doublet", "minecraft:leather_leggings", a + "shoes", null,
                            a + "medieval_cloak_decoration", a + "golden_cross_necklace_decoration");
                } else {
                    rafasconquest.gear.Armoury.wearPieces(e, BLACK, BLACK, "minecraft:leather_helmet", a + "tunic", "minecraft:leather_leggings",
                            a + "tunic_boots", null, "hood_decoration", a + "medieval_cloak_decoration");
                }
            }
            return e;
        }
        return dressedAs(level, lineup, lineup.groups()[slot], leader, variant);
    }

    /** Someone dressed as group {@code group}'s people (an index into ALL), in the city's colours where theirs are. */
    private static AbstractRecruitEntity dressedAs(ServerLevel level, CityFactions.Lineup lineup, int group, boolean leader, int variant) {
        AbstractRecruitEntity e = ModEntityTypes.RECRUIT.get().create(level);
        if (e == null) {
            return null;
        }
        CityFactions.Group g = CityFactions.ALL.get(group);
        int dye = g.dye() >= 0 ? g.dye() : net.minecraft.world.item.DyeColor.byName(lineup.colour(), net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        CityFactions.Outfit o = leader ? g.lead() : g.wear();
        String[] decorations = new String[o.decorations().length];
        for (int i = 0; i < decorations.length; i++) {
            decorations[i] = lineup.piece(o.decorations()[i]);
        }
        e.setVariant(variant);
        rafasconquest.gear.Armoury.wearPieces(e, dye, g.trim(), lineup.piece(o.head()), lineup.piece(o.chest()), lineup.piece(o.legs()),
                lineup.piece(o.feet()), o.hand(), decorations);
        if (rafasconquest.gear.Armoury.isWeapon(e.getMainHandItem())) {
            e.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY); // only the guards bear arms at court
        }
        return e;
    }

    private static void place(ServerLevel level, AbstractRecruitEntity e, BlockPos feet, float yaw) {
        e.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, yaw, 0);
        e.setYHeadRot(yaw);
        e.setYBodyRot(yaw);
        e.setNoAi(true); // they stand where court put them
        e.setInvulnerable(true);
        e.setSilent(true);
        e.setPersistenceRequired();
        e.addTag(TAG);
        level.addFreshEntity(e);
    }

    /** Clears everyone court put in the hall at {@code o}. */
    public static void clear(ServerLevel level, BlockPos o, int size) {
        AABB hall = new AABB(o.getX() - 2, o.getY(), o.getZ() - 2, o.getX() + size + 2, o.getY() + 16, o.getZ() + size + 8);
        List<Entity> them = new ArrayList<>(level.getEntities((Entity) null, hall, e -> e.getTags().contains(TAG)));
        them.forEach(Entity::discard);
    }
}
