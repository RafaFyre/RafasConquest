package rafasconquest.bridge;

import com.talhanation.recruits.FactionEvents;
import com.talhanation.recruits.config.RecruitsServerConfig;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.entities.BowmanEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import com.talhanation.recruits.util.FormationUtils;
import com.talhanation.recruits.world.RecruitsDiplomacyManager;
import com.talhanation.recruits.CommandEvents;
import com.talhanation.recruits.RecruitEvents;
import com.talhanation.recruits.world.RecruitsGroup;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import rafasconquest.character.Rank;
import rafasconquest.character.Trait;
import rafasconquest.battle.Doctrine.Strategy;
import rafasconquest.character.BattleRole;
import rafasconquest.character.Job;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.enchantment.Enchantments;
import rafasconquest.data.Ranks;
import rafasconquest.character.GameCharacter;
import com.talhanation.recruits.world.RecruitsDiplomacyManager.DiplomacyStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.battle.BattleSite;
import rafasconquest.battle.BattleType;
import rafasconquest.map.BaseMap;
import rafasconquest.people.Person;
import rafasconquest.people.Personality;
import rafasconquest.people.Stat;
import rafasconquest.worldgen.ConquestRuntime;
import rafasconquest.battle.BattlePlan;
import rafasconquest.battle.BattlePlan.Arm;
import rafasconquest.battle.BattlePlan.Point;
import rafasconquest.battle.Calibration;
import rafasconquest.battle.FieldArmy;
import rafasconquest.battle.FieldBattle;
import rafasconquest.battle.FieldBlock;
import rafasconquest.battle.FieldBlock.Duty;
import rafasconquest.battle.FieldRules;
import rafasconquest.battle.GroundPlan;
import rafasconquest.battle.FormationSnapshot;
import rafasconquest.faction.Faction;
import rafasconquest.faction.FactionBanner;
import rafasconquest.faction.FactionBannerNbt;
import rafasconquest.net.ConquestNetwork;

import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * A battle between two factions' armies, for the prototype: fought as numbers ({@link FieldBattle}) everywhere, and
 * by real Recruits soldiers wherever a player is near enough to see it.
 * <p>
 * The numeric battle is the whole battle: every block of 20 (and each general and standard-bearer) is always one of
 * its blocks, and its generals give every order ({@link BattlePlan}). A block within {@link #LIVE_WITHIN} blocks of a
 * player becomes real soldiers, standing where the block stands, each with the health they have left; beyond
 * {@link #NUMBERS_BEYOND} it goes back to numbers, keeping each soldier's health. While a block is real, its soldiers
 * walk and fight as Recruits soldiers do: each second they report where they are and how they are, the numeric battle
 * gives the block its orders, and those are passed on to them (stand in line here, charge, withdraw). Where real
 * soldiers fight a block that is only numbers, the numeric battle works the fight out and its damage is dealt to the
 * real soldiers. At most {@link #MAX_LIVE_SOLDIERS} soldiers are real at once, the nearest first.
 * <p>
 * Soldiers wear full leather dyed the faction's colour; each block's captain wears the faction banner; the general a
 * gold helmet and a banner on the back, with a standard-bearer at the side. The two factions are made enemies in
 * Recruits' diplomacy for the battle (so their soldiers attack each other and nobody else; a bystander is left alone
 * unless they strike first) and their old relation is restored afterwards. Also times every server tick while it
 * runs, and measures what real soldiers fighting real soldiers do, to calibrate the numbers. One battle at a time;
 * server thread only.
 */
public final class RecruitsBattle {
    static {
        // a player's ship takes no damage from the numbers, only from the real shots that strike it
        rafasconquest.battle.FieldBattle.playerFlown = SableLink::pilotedShip;
        // within a player's Medium Band ships' guns fire real shells, not dice
        rafasconquest.battle.FieldBattle.realFire = RecruitsBattle::inBand;
    }

    private static final int REPORT_SECONDS = 10;
    /**
     * Keeps the ground under real soldiers loaded and running, as a forceloaded chunk is, but only while they stand
     * there (not saved with the world).
     */
    private static final TicketType<ChunkPos> BATTLE_TICKET = TicketType.create(RafasConquest.MOD_ID + "_battle", Comparator.comparingLong(ChunkPos::toLong));
    /** A soldier's chunk and those this many chunks around it stay loaded: more than a soldier walks in a second. */
    private static final int HELD_RADIUS = 1;
    /** How often clients hear where the formations stand. */
    private static final int SNAPSHOT_TICKS = 20;
    /**
     * A block becomes real soldiers within this many blocks of a player, and goes back to numbers beyond the second
     * distance; the gap keeps a block from flickering between the two. Players see real soldiers only within about
     * 67 blocks, so a block is always real before anyone can see it.
     */
    public static final double LIVE_WITHIN = 96;
    public static final double NUMBERS_BEYOND = 128;
    /**
     * At most this many real soldiers at once, nearest the players first. A rider counts as two: the horse is an
     * entity too.
     */
    public static final int MAX_LIVE_SOLDIERS = 300;
    /** The cap in force: {@code /pve debug battle livecap}, kept in {@link #LIVE_CAP_FILE} across restarts. */
    private static int liveCap = loadLiveCap();
    private static final String LIVE_CAP_FILE = "livecap.txt";
    /**
     * At most this many soldiers become real each tick, the nearest first (160 a second), so a crowd doesn't appear in
     * one tick; the rest come on the ticks after ({@link #moreToSpawn}).
     */
    private static final int SPAWNS_PER_TICK = 8;
    /** Ticks between the early snapshots that tell clients of soldiers made real between the regular ones. */
    private static final int EARLY_SNAPSHOT_TICKS = 5;
    /** A real soldier stays real until this much further out than one that is numbers becomes real, against flicker. */
    private static final double KEEP_REAL_BIAS = 6;
    /** How far a block's soldiers may stand from its position, for skipping blocks far from everyone. */
    private static final double BLOCK_REACH = 40;
    /** A block's ground starts loading this much further out than it turns real. */
    private static final double GROUND_AHEAD = 32;
    /** A ship moored at a landing within this of a player is real (other ships are real only for a player: forPlayer). */
    public static final double SHIPS_WITHIN = NUMBERS_BEYOND + BLOCK_REACH;
    /** A battle ship already sailing is taken away only this much further out than {@link #SHIPS_WITHIN}. */
    private static final double SHIPS_KEPT_PAST = 32;

    /** A ship that may be real: its helm, its distance from the nearest player (less any head start), and whether it must be. */
    private record Afloat(SableLink.Helm helm, double near, boolean boarded) {
    }
    /**
     * Battles up to this many blocks (both sides) are also fought through as numbers at the start, for comparing; a
     * bigger one would hold the server up for seconds.
     */
    private static final int PREDICT_UP_TO_BLOCKS = 200;
    /** A general sounds the horn at most this often, this loud (a goat horn at 16 carries 256 blocks). */
    private static final int HORN_SECONDS = 5;
    /** How long an enlisted player's latest order stays above their hotbar. */
    private static final int ORDER_SHOWN_SECONDS = 6;
    /** Officers (Marshals and the general) give an enlisted player at most one order this often; a newer one replaces one waiting. */
    private static final int OFFICER_ORDER_SECONDS = 3;
    /** A front-row soldier goes after enemies this close to its place, and returns to it when there are none. */
    private static final double FRONT_ROW_REACH = 12;
    /** How many ranks of a block fight where real soldiers meet. */
    private static final int FRONT_RANKS = 2;
    /** A soldier in the ranks behind fights an enemy this close to it. */
    private static final double SELF_DEFENCE = 4;
    /** Real enemy blocks this near a block (their positions) are at hand for its soldiers to fight. */
    private static final double ENGAGE_NEAR = 24;
    private static final float HORN_VOLUME = 16;
    /** A charged soldier with no foe goes after the nearest real enemy this close. */
    private static final double HUNT_REACH = 80;
    /** Shield-bearers raise their shields within this reach of enemy archers (Recruits bowmen shoot out to 44). */
    private static final double ARROW_REACH = 50;
    /** ...and within this reach of any enemy, unless they're the ones striking. */
    private static final double MELEE_SHIELD_REACH = 12;
    /** Recruits' square formation, for the command screen. */
    private static final int SQUARE_FORMATION = 2;
    /** Sunset begins (the battle stops and the armies pull back), night falls, and dawn, in the time of day. */
    private static final long EVENING = 12000;
    private static final long NIGHTFALL = 13000;
    private static final long DAWN = 23000;
    /** A day's battle lasts at least this long, even if begun late in the day. */
    private static final int MIN_BATTLE_SECONDS = 60;
    /** A camp's command tent stands this far behind its army's rearmost block. */
    private static final double CAMP_GAP = 40;
    /** In the evening the armies re-form this far short of their camps. */
    private static final double PULLBACK_SHORT_OF_CAMP = 15;
    private static final int SOLDIERS_PER_TENT = 100;
    private static final int MIN_TENTS = 6;
    private static final int MAX_TENTS = 36;
    /** A beaten army leaves the field once the winner hasn't harmed it for this long. */
    private static final int QUIET_SECONDS = 30;
    /** A pursuit lasts this long at most. */
    private static final int PURSUIT_SECONDS = 300;
    /** A winner outnumbered by this much by the beaten army doesn't pursue it. */
    private static final double PURSUE_ONLY_UNDER = 0.8;
    private static final int FADE_PER_TICK = 6;
    /** A beacon shows where an order sends a player farther than this, goes once they're nearer, and shows again past the far reach. */
    private static final double BEACON_NEAR = 10;
    private static final double BEACON_FAR = 45;
    private static final Object TENT_ORDER = new Object();
    /** Orders to save breaking blocks: how near breaking, how near the player, how long, and the rest between them. */
    private static final double SUPPORT_RISK = 0.6;
    private static final double SUPPORT_SAFE = 0.3;
    private static final double SUPPORT_REACH = 150;
    private static final double SAVE_REACH = 60;
    private static final int SUPPORT_SECONDS = 120;
    private static final int SUPPORT_REST = 45;
    /** A unit in a line stands this many files wide. */
    private static final int LINE_FILES = 10;
    /** Units following their player stand this far apart, and their front this far behind the player. */
    private static final double UNIT_GAP = 3;
    private static final double FOLLOW_BEHIND = 2.5;
    /** A player who fought this recently (ticks) is in a fight: their units stop turning with them. */
    private static final int COMBAT_TICKS = 80;
    /** A charging unit goes after real enemies this close. */
    private static final double CHARGE_REACH = 40;
    /** Figures are looked for among enemy blocks this near a player, and struck by soldiers within this reach. */
    private static final double FIGURE_SEARCH = 60;
    private static final double SOLDIER_REACH = 2.5;
    /** A galloping cavalry player tramples a figure this close to their horse, at most once every this many ticks. */
    private static final double TRAMPLE_REACH = 1.8;
    private static final int TRAMPLE_TICKS = 10;
    private static final double TRAMPLE_DAMAGE = 4;
    /** A player's blow at a figure counts if the figure is this close. */
    private static final double PLAYER_FIGURE_REACH = 6;
    /** The deployment's countdown: the first day's, and every later morning's. */
    private static final int FIRST_DEPLOYMENT = 240;
    private static final int MORNING_DEPLOYMENT = 60;
    /** A player this close to their place is in position. */
    private static final double IN_POSITION = 5;
    /** How likely a general is, each morning, to give a player another task when there is a reason to. */
    private static final double NEW_TASK_CHANCE = 0.6;
    /** A messenger gives the orders to a player who comes this close. */
    private static final double MESSENGER_REACH = 4;
    /** A horse this fast (blocks a tick; a Recruits horse gallops at about 0.3) is charging. */
    private static final double GALLOP = 0.15;
    /** Marks the kit a player is given for a battle, to take back after. */
    private static final String KIT_TAG = "RafasConquestBattleKit";
    /** The slowing put on a spent charge's horses. */
    private static final net.minecraft.resources.ResourceLocation SPENT_HORSE = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "spent_charge");
    /** A charged soldier this close to its target is taken to be striking it (for calibration, and for momentum). */
    private static final double STRIKING_DISTANCE = 4;

    @Nullable
    private static RecruitsBattle current;
    /**
     * The airship style (classic, broadside or turreted) both sides of the next air battle fly, set by the test command
     * around its start; null: each nation's own ({@link rafasconquest.battle.AirGuns#styleOf}).
     */
    @Nullable
    public static String airStyle;
    /** This battle's own, so ships of an earlier one that Sable loads back aren't taken for its own. */
    private final String shipRun = UUID.randomUUID().toString();
    /** A battle's ground is being surveyed, before it begins. */
    private static boolean preparing;
    private static final Calibration SESSION_CALIBRATION = new Calibration();

    private final ServerLevel level;
    private FieldBattle field;
    /** An air battle's sea line: its airships' keels a block under it, as a sea battle's ships' are under the sea. NaN until worked out. */
    private double airLine = Double.NaN;

    /**
     * The height ships' decks are measured from: the sea's, or in an air battle a line {@link rafasconquest.battle.Sky#ABOVE_GROUND}
     * over the ground at the battle's middle: the height each airship's own is measured from.
     */
    private double seaLine() {
        if (field.type() != BattleType.AIR) {
            return level.getSeaLevel();
        }
        if (Double.isNaN(airLine)) {
            Point a = field.army(0).origin(), b = field.army(1).origin();
            int x = (int) Math.floor((a.x() + b.x()) / 2), z = (int) Math.floor((a.z() + b.z()) / 2);
            boolean levitite = rafasconquest.battle.AirStyle.of(field.army(0).blocks()) == rafasconquest.battle.AirStyle.THRUSTER
                    || rafasconquest.battle.AirStyle.of(field.army(1).blocks()) == rafasconquest.battle.AirStyle.THRUSTER;
            airLine = Math.round(rafasconquest.battle.Sky.altitude(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), levitite));
        }
        return airLine;
    }

    /** The keel height an air battle's ships fly at (NaN at sea: they float), for {@link SableLink.Helm#air}. */
    private double airKeel(FieldBlock block) {
        return field.type() == BattleType.AIR ? seaLine(block) - 1 : Double.NaN;
    }

    /**
     * Formation {@code block}'s own line: the battle's, raised in an air battle by its ship's shelf or layer ({@link
     * rafasconquest.battle.AirGuns#layer}), or in Line combat by its side and place in its line ({@link #lift}).
     */
    private double seaLine(FieldBlock block) {
        if (field.type() != BattleType.AIR || block.hull() == null) {
            return seaLine();
        }
        if (field.airStyle(block.side()) == rafasconquest.battle.AirStyle.LINE) {
            return seaLine() + lift(block);
        }
        return seaLine() + (Double.isNaN(block.shelfY()) ? rafasconquest.battle.AirGuns.layer(block.hull().id, block.shipId()) : block.shelfY());
    }
    /** Line combat: one side's airships fly this much over the other's, so lines meeting pass over and under, not through. */
    static final double SIDE_LIFT = 20;
    /** Line combat: every other ship of a line flies this much higher, so one closing on the ship ahead rides over or under it. */
    static final double SHIP_LIFT = 8;

    /** How far over the battle's line block {@code block}'s airship flies in Line combat: its ship's, by side and place in its line. */
    private double lift(FieldBlock block) {
        FieldBlock ship = field.holder(block);
        return ship.side() * SIDE_LIFT + (ship.lineIndex() % 2) * SHIP_LIFT;
    }

    /** The battle's name: of the province it is fought in, and the land at its middle. */
    private String name = "The Battle";
    /** Where the battle is fought, for each morning's deployment. */
    private Point centre = new Point(0, 0);
    private double axisX = 1;
    private double axisZ;
    private Phase phase = Phase.DEPLOYMENT;
    /** Seconds since the battle was set up, and when the phase began. */
    private int clock;
    private int phaseSince;
    private int day = 1;
    /** The winner, once decided (-1 before, or for a draw). */
    private int winner = -1;
    private boolean surrendered;
    /** When the beaten army was beaten, and when its real soldiers were last hurt, in battle seconds. */
    private int aftermathSince;
    private final int[] lastRealHurt = {-1, -1};
    /** Sides whose army has left the field, and the soldiers still fading away. */
    private final boolean[] faded = new boolean[2];
    private final List<UUID> fading = new ArrayList<>();
    private final WarCamp[] camps = new WarCamp[2];
    /** Each winged army's camps behind its left and right wings (by {@link FieldArmy#LEFT}, {@link FieldArmy#RIGHT}). */
    private final WarCamp[][] wingCamps = new WarCamp[2][3];
    /** A besieging army's camps behind its forces at the walls other than the main attack's, by their place in its fronts. */
    private final Map<Integer, WarCamp> frontCamps = new HashMap<>();
    /** How many tents of each camp are taken by enlisted players. */
    private final Map<WarCamp, Integer> tentsTaken = new HashMap<>();
    /** The land the battle is fought on, as read for deploying. */
    @Nullable
    private Terrain terrain;
    /** A siege's survey of its fortress, and its strategems and gates in the world; null in any other battle. */
    @Nullable
    private SiegeSurvey.Result survey;
    @Nullable
    private SiegeWorks works;
    /** Where the defenders' war council stands in a siege (in the barracks or keep, for they pitch no camp). */
    @Nullable
    private Vec3 hall;
    /** Each camp's guards, by side; the war council in the tents, with their side. */
    private final Map<Integer, List<UUID>> campFolk = new HashMap<>();
    private final Map<UUID, Integer> councillors = new HashMap<>();
    /** Who each of the council is: "general", "left", "right", or "vassal:<person>:<their lord>". */
    private final Map<UUID, String> councilRoles = new HashMap<>();
    /** Those of the council in a talk with a player, one on one: the player, and until when. */
    private final Map<UUID, Object[]> listening = new HashMap<>();
    /** The meeting in each command tent, by side: who last spoke, to which player, and until when the rest look at them. */
    private final Map<Integer, Object[]> speaking = new HashMap<>();
    private final WarCouncil council = new WarCouncil();
    /** The deployment's countdown bars: one per army, and one for players in neither. */
    private final ServerBossEvent[] deploymentBars = new ServerBossEvent[3];
    /** Each enlisted player's tent for the battle, and the next free tent of each camp. */
    private final Map<UUID, Integer> tents = new HashMap<>();
    private final Map<UUID, WarCamp> tentCamps = new HashMap<>();
    /** The general's orders for the day, for players given another task than their own. */
    private final Map<UUID, GeneralTask> dayRoles = new HashMap<>();
    private final Side[] sides;
    /** The blocks that are real soldiers now, and their soldiers. */
    private final Map<FieldBlock, Live> live = new LinkedHashMap<>();
    /** Blocks that have been real at some time (their soldiers' starting health is measured once). */
    /** Soldiers ever real (block id and index), counted once for calibration. */
    private final Set<Long> everReal = new HashSet<>();
    /** Spots treated like a player standing there, for testing the live area without one. */
    private final List<Point> watchPoints = new ArrayList<>();
    private final DiplomacyStatus[] oldRelations = new DiplomacyStatus[2];
    /** Every soldier and horse of the battle, so their deaths drop nothing. */
    private final Set<UUID> ours = new HashSet<>();
    /** The Siegeworks engines standing in the battle, by the id of the soldier who works each. */
    private final Map<Integer, Entity> machines = new HashMap<>();
    /** Every real soldier's block, by entity id, for the damage rules ({@link #adjustDamage}). */
    private final Map<Integer, Live> byEntity = new HashMap<>();
    /** When each side's general last sounded the horn. */
    private final int[] lastHorn = {-HORN_SECONDS, -HORN_SECONDS};
    /** Generals' entity ids â†’ the banner on their backs, for players who start seeing them. */
    private final Map<Integer, ItemStack> backBanners = new HashMap<>();
    /** Chunks held loaded, as {@link ChunkPos#toLong}. */
    private final Set<Long> heldChunks = new HashSet<>();
    /**
     * Ground loading for blocks about to turn real ({@link #groundReady}), by chunk: the tick it is held until, so
     * {@link #holdChunks} doesn't let go of it before the block's soldiers stand on it.
     */
    private final Map<Long, Integer> groundUntil = new HashMap<>();
    /**
     * Ground heights where nothing is loaded, from the world generator, one for each chunk (taken at its middle):
     * asking the generator is slow, and distant figures need no finer ground than that.
     */
    private final Map<Long, Integer> groundCache = new HashMap<>();
    /** Chunks whose height the generator is reading in the background. */
    private final Set<Long> groundAsked = new HashSet<>();
    /** Each block's last height, and how many generator lookups this second has made. */
    private final Map<Integer, Integer> lastGround = new HashMap<>();
    private int groundLookups;
    /** Where each block stood at the last snapshot, for which way its riders are going ({@link #faceOf}). */
    private final Map<Integer, Point> snappedAt = new HashMap<>();
    private static final int GROUND_LOOKUPS_PER_SECOND = 40;
    private final Calibration calibration = new Calibration();
    private final Map<FieldBlock, Double> lastHealth = new HashMap<>();
    private final Map<FieldBlock, Point> lastCentre = new HashMap<>();
    /** How the same battle came out fought only as numbers, for setting beside this one. */
    private final CompletableFuture<String> prediction;
    private final boolean[] chargeAnnounced = new boolean[2];
    private boolean meleeAnnounced;
    private int ticks;
    private boolean over;
    /** Whether the fighting has begun; until then the armies deploy and their blocks may be placed by hand. */
    private boolean started;
    /** The latest lines told to everyone, for the battle map. */
    private final List<String> lines = new ArrayList<>();
    /** Each side's named groups of blocks, by block id, chosen on the battle map. */
    private final List<Map<String, List<Integer>>> groups = List.of(new LinkedHashMap<>(), new LinkedHashMap<>());
    /** Players enlisted in the battle, by id, and the entity ids of the soldiers given them to command. */
    private final Map<UUID, Enlisted> enlisted = new LinkedHashMap<>();
    private final Set<Integer> commanded = new HashSet<>();
    private final TickTimes whole = new TickTimes();
    private final TickTimes window = new TickTimes();
    private long tickStart;
    private int snapshotTicks;
    /** The last switch stopped at {@link #SPAWNS_PER_TICK}: switch again next tick for the rest. */
    private boolean moreToSpawn;
    /** Soldiers came or went since the last snapshot: clients need their ids before the next regular one. */
    private boolean swapped;
    /** Time spent on the battle's own work since the last report, in nanoseconds. */
    private long ownNanos;
    /** Of that, the numbers' own second, the switching between real and numbers, and the snapshots. */
    private long fieldNanos;
    private long switchNanos;
    private long snapshotNanos;

    /** What each side fights as: its faction, Recruits team and colours. */
    private record Side(Faction faction, PlayerTeam team, int uniform, int mark, ItemStack banner, int horn, GameCharacter general,
                        String[] marshals, Trait[] traits) {
    }

    /**
     * A player enlisted in the battle: their side and rank, their block (the first to charge) and the blocks beside it
     * whose soldiers they command (as many as their rank leads), and the orders last given them.
     */
    private static final class Enlisted {
        final UUID player;
        final int side;
        final Rank rank;
        final FieldBlock home;
        final List<FieldBlock> blocks;
        final int quota;
        final Set<Integer> given = new HashSet<>();
        String order = "";
        int orderSince;
        /** The officers' latest order not yet shown, and when the last was shown. */
        @Nullable
        String pendingTitle;
        int titleAt = -OFFICER_ORDER_SECONDS;
        @Nullable
        Duty lastDuty;
        @Nullable
        FieldBlock lastStrike;
        boolean toldHold;
        boolean toldKill;
        /** Their soldiers, a unit per block, each its own group in Recruits, grouped into cards. */
        final List<Unit> units = new ArrayList<>();
        int nextCard = 1;
        /** When they may rally, and lead a charge, again (game ticks). */
        long rallyAt;
        long leadAt;
        /** Which way their following units face (the player's, until they fight), and when they last fought. */
        float formYaw;
        long lastCombat = Long.MIN_VALUE / 2;
        long lastTrample;
        /** The blocks an order has sent them to save, since when, and when the last such order ended. */
        final List<FieldBlock> support = new ArrayList<>();
        @Nullable
        Object supportKey;
        int supportSince;
        int supportEnded = -1000;
        /** The order the beacon shows the way to, and whether it shows now. */
        @Nullable
        Object beaconKey;
        boolean beaconShown;
        /** Their tent in camp (an index into that camp's tents), or -1. */
        int tent = -1;
        @Nullable
        WarCamp tentCamp;
        /** Heading out of camp to their position, their soldiers following them, not yet there. */
        boolean marching;
        /** A messenger with the general's orders, waiting at their tent, and whether they've heard them. */
        @Nullable
        UUID messenger;
        boolean briefed;
        int messengerLeaves;
        Job job = Job.HEAVY_INFANTRY;
        /** Their role for the day: support carries a glaive. */
        BattleRole role = BattleRole.FRONTLINE;
        /** The horse a cavalry player was given. */
        @Nullable
        UUID horse;
        /** Cavalry momentum: the player's own, and their riders'; whether each was in melee this second, and with cavalry. */
        double momentum;
        double unitMomentum;
        @Nullable
        Vec3 lastRide;
        @Nullable
        Point lastUnitCentre;
        boolean playerContact;
        boolean playerContactCavalry;
        boolean unitContact;
        boolean unitContactCavalry;

        Enlisted(UUID player, int side, Rank rank, FieldBlock home, List<FieldBlock> blocks, int quota) {
            this.player = player;
            this.side = side;
            this.rank = rank;
            this.home = home;
            this.blocks = blocks;
            this.quota = quota;
        }
    }

    /** A block that is real soldiers now: soldier i stands for the block's soldier i. */
    private static final class Live {
        final FieldBlock block;
        final AbstractRecruitEntity[] soldiers;
        /** The orders last passed on, so they are only passed on when they change. */
        @Nullable
        Point appliedLine;
        boolean appliedCharge;
        boolean appliedBraced;
        @Nullable
        Duty appliedDuty;
        /** In melee with a real enemy block, only its front row fighting ({@link #frontRowFights}). */
        boolean frontRow;
        /** Damage from numbers not yet dealt, short of a whole hit. */
        double damageCarry;

        Live(FieldBlock block) {
            this.block = block;
            this.soldiers = new AbstractRecruitEntity[block.started()];
        }

        List<AbstractRecruitEntity> living() {
            List<AbstractRecruitEntity> living = new ArrayList<>(soldiers.length);
            for (AbstractRecruitEntity s : soldiers) {
                if (s != null && s.isAlive()) {
                    living.add(s);
                }
            }
            return living;
        }
    }

    /** What a soldier is, for its kit. */
    private enum Role {
        SOLDIER, LEADER, GENERAL, BEARER, GUARD
    }

    /** Tick time totals, in nanoseconds. */
    private static final class TickTimes {
        long total;
        long worst;
        int count;

        void add(long nanos) {
            total += nanos;
            worst = Math.max(worst, nanos);
            count++;
        }

        String describe() {
            double mean = count == 0 ? 0 : total / 1e6 / count;
            double tps = Math.min(20, mean <= 0 ? 20 : 1000 / mean);
            return String.format(Locale.ROOT, "%.1f ms/tick average, %.1f ms worst (about %.1f TPS)", mean, worst / 1e6, tps);
        }

        void clear() {
            total = 0;
            worst = 0;
            count = 0;
        }
    }

    private RecruitsBattle(ServerLevel level, FieldBattle field, Side[] sides, CompletableFuture<String> prediction) {
        this.level = level;
        this.field = field;
        this.sides = sides;
        this.prediction = prediction;
    }

    /** Every few seconds while no battle runs: siege engines a stopped battle (or a crash) left behind are taken away. */
    public static void sweep(ServerLevel level) {
        if (!exists() && level.getGameTime() % 100 == 0) {
            SiegeWorks.sweep(level);
        }
    }

    public static boolean running() {
        return current != null && !current.over;
    }

    /** A battle has begun (deployed and started) and is not over. */
    public static boolean fighting() {
        return running() && current.started;
    }

    /** The armies are deploying: no one fires yet. */
    public static boolean deploying() {
        return running() && !current.started;
    }

    /** An air battle is being fought. */
    public static boolean airborne() {
        return running() && current.field != null && current.field.type() == BattleType.AIR;
    }

    /** A sea or air battle is being fought: everyone aboard ships. */
    public static boolean fleetsFighting() {
        return running() && current.field != null && current.field.type().fleets();
    }

    /** A battle, running or over but not yet cleared: it still sails its ships and keeps its engines. */
    public static boolean exists() {
        return current != null;
    }

    /** Whether this soldier or horse belongs to the current battle (its deaths drop nothing). */
    public static boolean isOurs(Entity entity) {
        return current != null && current.ours.contains(entity.getUUID());
    }

    /** A player started seeing an entity: if it is a general, tell them about the banner on its back. */
    public static void onStartTracking(ServerPlayer player, Entity entity) {
        ItemStack banner = current == null ? null : current.backBanners.get(entity.getId());
        if (banner != null) {
            ConquestNetwork.sendBackBanner(player, entity.getId(), banner);
        }
    }

    /**
     * Sets up both armies around {@code centre}, facing each other along ({@code axisX}, {@code axisZ}) (a unit
     * vector from {@code first}'s side toward {@code second}'s), and starts the battle. Each army is
     * {@code firstSoldiers} or {@code secondSoldiers} strong, in whole blocks of 20 ({@link BattlePlan#blocks}), plus its general and standard-bearer. Nobody is
     * spawned yet: blocks near players become real soldiers over the next seconds. Throws if Recruits isn't ready, or a
     * battle is already being set up.
     * <p>
     * The ground is surveyed first, off the server thread (reading unloaded land from the world generator is slow, and
     * needs nothing of the world), so the server keeps running meanwhile; the armies are then deployed and the battle
     * begun back on it, and {@code ready} gets a line for the caller (or {@code failed} why not).
     */
    public static void start(ServerLevel level, Faction first, int firstSoldiers, Faction second, int secondSoldiers,
                             Point centre, double axisX, double axisZ, Consumer<String> ready, Consumer<String> failed) {
        start(level, first, firstSoldiers, second, secondSoldiers, centre, axisX, axisZ, null, null, BattleType.LAND, 0, ready, failed);
    }

    /**
     * As above, with each side's general chosen by name (null: the best at war, by Martial), and of a kind: in a walled
     * battle the second side defends, its front line on its walls, and the battle stays where it was called. An
     * amphibious assault's port sends out {@code harbourShips} ships of its own against the attacker's.
     */
    public static void start(ServerLevel level, Faction first, int firstSoldiers, Faction second, int secondSoldiers,
                             Point centre, double axisX, double axisZ, @Nullable String firstGeneral, @Nullable String secondGeneral,
                             BattleType type, int harbourShips, Consumer<String> ready, Consumer<String> failed) {
        start(level, first, firstSoldiers, second, secondSoldiers, centre, axisX, axisZ, firstGeneral, secondGeneral, type, harbourShips,
                null, ready, failed);
    }

    /**
     * As above, the second side fighting under {@code secondTeam} rather than its faction's own team when one is given:
     * a feud's skirmish between two lords of one nation.
     */
    public static void start(ServerLevel level, Faction first, int firstSoldiers, Faction second, int secondSoldiers,
                             Point centre, double axisX, double axisZ, @Nullable String firstGeneral, @Nullable String secondGeneral,
                             BattleType type, int harbourShips, @Nullable PlayerTeam secondTeam, Consumer<String> ready,
                             Consumer<String> failed) {
        start(level, first, firstSoldiers, second, secondSoldiers, centre, axisX, axisZ, firstGeneral, secondGeneral, type,
                harbourShips, secondTeam, null, ready, failed);
    }

    /**
     * As above; a siege with a {@code survey} of its fortress ({@link SiegeSurvey}) is fought at its walls by the siege's
     * rules ({@link rafasconquest.battle.Siege}), wherever {@code centre} and the axis say: the attacker comes at the
     * wall the survey chose.
     */
    public static void start(ServerLevel level, Faction first, int firstSoldiers, Faction second, int secondSoldiers,
                             Point centre, double axisX, double axisZ, @Nullable String firstGeneral, @Nullable String secondGeneral,
                             BattleType type, int harbourShips, @Nullable PlayerTeam secondTeam, @Nullable SiegeSurvey.Result survey,
                             Consumer<String> ready, Consumer<String> failed) {
        start(level, first, firstSoldiers, second, secondSoldiers, centre, axisX, axisZ, firstGeneral, secondGeneral, type,
                harbourShips, secondTeam, survey, null, null, ready, failed);
    }

    /**
     * As above, each side of exactly its {@code mix} of blocks per arm (by ordinal; null: the usual shares): a grand
     * strategy army's cards.
     */
    public static void start(ServerLevel level, Faction first, int firstSoldiers, Faction second, int secondSoldiers,
                             Point centre, double axisX, double axisZ, @Nullable String firstGeneral, @Nullable String secondGeneral,
                             BattleType type, int harbourShips, @Nullable PlayerTeam secondTeam, @Nullable SiegeSurvey.Result survey,
                             @Nullable int[] firstMix, @Nullable int[] secondMix, Consumer<String> ready, Consumer<String> failed) {
        if (survey != null && type == BattleType.SIEGE) {
            double[] axis = survey.plan().axis();
            centre = survey.plan().battleCentre();
            axisX = axis[0];
            axisZ = axis[1];
        } else {
            survey = null;
        }
        startAt(level, first, firstSoldiers, second, secondSoldiers, centre, axisX, axisZ, firstGeneral, secondGeneral, type,
                harbourShips, secondTeam, survey, firstMix, secondMix, ready, failed);
    }

    private static void startAt(ServerLevel level, Faction first, int firstSoldiers, Faction second, int secondSoldiers,
                                Point centre, double axisX, double axisZ, @Nullable String firstGeneral, @Nullable String secondGeneral,
                                BattleType type, int harbourShips, @Nullable PlayerTeam secondTeam, @Nullable SiegeSurvey.Result survey,
                                @Nullable int[] firstMix, @Nullable int[] secondMix,
                                Consumer<String> ready, Consumer<String> failed) {
        if (preparing) {
            throw new IllegalStateException("A battle is already being set up");
        }
        if (type == BattleType.AIR) { // airship cards only: a block an airship
            firstMix = firstMix != null ? firstMix : BattlePlan.airMix(BattlePlan.blocks(firstSoldiers));
            secondMix = secondMix != null ? secondMix : BattlePlan.airMix(BattlePlan.blocks(secondSoldiers));
        }
        if (type == BattleType.OCEAN) { // fleets sail ship cards only: no land units at sea
            firstMix = firstMix != null ? firstMix : BattlePlan.navalMix(BattlePlan.blocks(firstSoldiers));
            secondMix = secondMix != null ? secondMix : BattlePlan.navalMix(BattlePlan.blocks(secondSoldiers));
            firstMix = BattlePlan.capFlagships(firstMix); // a grand strategy fleet's cards too
            secondMix = BattlePlan.capFlagships(secondMix);
            // Diagnostic for guns that never appear: which ship cards each fleet sails, and the ship each names.
            for (int[] mix : new int[][]{firstMix, secondMix}) {
                StringBuilder cards = new StringBuilder();
                for (int a = 0; mix != null && a < mix.length; a++) {
                    BattlePlan.Arm arm = BattlePlan.Arm.get(a);
                    if (mix[a] > 0 && arm != null) {
                        rafasconquest.core.SeaLanes.Size ship = arm.ship();
                        cards.append(' ').append(arm.id).append(" x").append(mix[a]).append(" (ship ")
                                .append(ship == null ? "none" : ship.id + ", " + ship.type + ", hull '" + ship.hull + "'").append(')');
                    }
                }
                RafasConquest.LOGGER.info("[guns] fleet{}", cards.length() == 0 ? " with no cards" : cards);
            }
        }
        stop();
        RecruitsFactions factions = new RecruitsFactions(level);
        PlayerTeam teamA = factions.team(first);
        PlayerTeam teamB = secondTeam != null ? secondTeam : factions.team(second);
        RecruitsDiplomacyManager diplomacy = FactionEvents.recruitsDiplomacyManager;
        if (teamA == null || teamB == null || diplomacy == null) {
            throw new IllegalStateException("Recruits isn't ready");
        }
        int[] uniforms = BattlePlan.uniformColors(mainColor(first), mainColor(second));
        java.util.Random characters = new java.util.Random(level.random.nextLong());
        Officers officersA = officers(first, characters, firstGeneral);
        Officers officersB = officers(second, characters, secondGeneral);
        Side[] sides = {
                new Side(first, teamA, uniforms[0], markColor(first), banner(level, first), horn(first),
                        officersA.general(), officersA.marshals(), officersA.traits()),
                new Side(second, teamB, uniforms[1], markColor(second), banner(level, second), horn(second),
                        officersB.general(), officersB.marshals(), officersB.traits())};
        int blocksA = firstMix == null ? BattlePlan.blocks(firstSoldiers) : java.util.Arrays.stream(firstMix).sum();
        int blocksB = secondMix == null ? BattlePlan.blocks(secondSoldiers) : java.util.Arrays.stream(secondMix).sum();
        long seed = level.random.nextLong();
        FieldBattle laidOut = new FieldBattle(blocksA, blocksB, centre, axisX, axisZ, seed, rafasconquest.battle.FieldRules.RATES,
                sides[0].general.plan(), sides[1].general.plan(), firstMix, secondMix);
        // Moved over the land, by the world map, so no part of an army is cut off by a river or the sea; a sea battle
        // the other way round, over open water so no ship of either fleet lies on land.
        BaseMap map = ConquestRuntime.map();
        if (type == BattleType.OCEAN) {
            laidOut.setType(type); // the fleets' lines, not the armies' ranks, are what must lie clear
        }
        Point shift = map == null || (type != BattleType.LAND && type != BattleType.OCEAN) ? new Point(0, 0)
                : BattleSite.shift(siteParts(laidOut), type == BattleType.OCEAN ? mapLand(map) : mapWater(map));
        Point site = centre.plus(shift.x(), shift.z());
        FieldBattle field = shift.x() == 0 && shift.z() == 0 ? laidOut
                : new FieldBattle(blocksA, blocksB, site, axisX, axisZ, seed, rafasconquest.battle.FieldRules.RATES,
                sides[0].general.plan(), sides[1].general.plan(), firstMix, secondMix);
        field.setType(type);
        if (type == BattleType.AIR) {
            // Each nation's airships all broadside or all turreted (as its balloons all hang or all ride), unless the
            // test battle's command said one style for both.
            for (int s = 0; s < 2; s++) {
                // In the Levitite Age, every airship a levitite one (the user's, 2026-11-26).
                field.restyleAirships(s, airStyle != null ? airStyle : rafasconquest.core.WorldFeatures.ages().has(rafasconquest.core.Age.LEVITITE)
                        ? "levitite" : rafasconquest.battle.AirGuns.styleOf(sides[s].faction.id()));
                field.shelveAirships(s);
            }
        }
        equipTrains(field, sides, survey == null ? null : survey.plan().engines());
        if (survey != null) {
            field.besiege(survey.plan());
        }
        if (type == BattleType.AMPHIBIOUS && harbourShips > 0) {
            field.addHarbourFleet(harbourShips);
        }
        if (field != laidOut) {
            RafasConquest.LOGGER.info("[battle] moved {} blocks ({}, {}) so no army is cut off by water (at sea: by land)",
                    Math.round(Math.hypot(shift.x(), shift.z())), Math.round(shift.x()), Math.round(shift.z()));
        }
        Terrain terrain = new Terrain(level, Terrain.stepFor(firstSoldiers + secondSoldiers), type == BattleType.AIR);
        preparing = true;
        DistantGeneration.pause(); // from the survey on, until the battle is over
        terrain.surveyInBackground(GroundPlan.area(field)).whenCompleteAsync((surveyed, error) -> {
            if (error != null) {
                preparing = false;
                RafasConquest.LOGGER.error("[battle] couldn't survey the ground", error);
                DistantGeneration.resume();
                failed.accept("Couldn't survey the ground: " + error.getMessage());
                return;
            }
            CompletableFuture<String> begun;
            try {
                begun = begin(level, field, sides, terrain, teamA, teamB, diplomacy, blocksA, blocksB, site, axisX, axisZ, survey);
            } catch (RuntimeException e) {
                begun = CompletableFuture.failedFuture(e);
            }
            begun.whenComplete((line, e) -> {
                preparing = false;
                if (e == null) {
                    ready.accept(line);
                    return;
                }
                Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
                RafasConquest.LOGGER.error("[battle] couldn't begin the battle", cause);
                if (current == null) {
                    DistantGeneration.resume();
                }
                failed.accept("Couldn't begin the battle: " + cause.getMessage());
            });
        }, level.getServer());
    }

    /**
     * The rest of {@link #start}, once the ground is surveyed: deploys the armies, loads the camps' ground in the
     * background, then pitches the camps and begins.
     */
    private static CompletableFuture<String> begin(ServerLevel level, FieldBattle field, Side[] sides, Terrain terrain, PlayerTeam teamA,
                                PlayerTeam teamB, RecruitsDiplomacyManager diplomacy, int blocksA, int blocksB, Point centre,
                                double axisX, double axisZ, @Nullable SiegeSurvey.Result survey) {
        // A siege's places are its walls': nothing is moved for the lie of the land.
        int hidden = survey == null ? GroundPlan.deploy(field, terrain) : 0;
        // Plain numbers, fought in the background: up to 20 whole battles held the server up as the real one began.
        CompletableFuture<String> prediction = CompletableFuture.supplyAsync(
                () -> predict(blocksA, blocksB, sides, centre, axisX, axisZ), net.minecraft.Util.backgroundExecutor());
        RecruitsBattle battle = new RecruitsBattle(level, field, sides, prediction);
        battle.terrain = terrain;
        if (survey != null && field.siege() != null) {
            battle.survey = survey;
            battle.works = new SiegeWorks(level, field.siege(), survey);
        }
        RafasConquest.LOGGER.info("[battle] deployed to the ground; {} blocks hide in ambush, {} of {} stand wet by the survey",
                hidden, GroundPlan.wetBlocks(field, terrain), blocksA + blocksB);
        battle.centre = centre;
        battle.axisX = axisX;
        battle.axisZ = axisZ;
        long loadStarted = System.nanoTime();
        // Fresh ground generates on the worker threads; loading it on the server thread froze it for seconds.
        return battle.loadGroundAsync(battle.campGround()).thenApplyAsync(loaded -> {
            RafasConquest.LOGGER.info("[battle] camp ground loaded in {} ms", (System.nanoTime() - loadStarted) / 1_000_000);
            return pitch(level, battle, field, sides, centre, diplomacy, teamA, teamB);
        }, level.getServer()).whenComplete((line, e) -> {
            if (e != null && current != battle) {
                battle.releaseChunks();
            }
        });
    }

    /** The end of {@link #begin}, once the camps' ground is loaded: pitches the camps, and announces the battle. */
    private static String pitch(ServerLevel level, RecruitsBattle battle, FieldBattle field, Side[] sides, Point centre,
                                RecruitsDiplomacyManager diplomacy, PlayerTeam teamA, PlayerTeam teamB) {
        long campsStarted = System.nanoTime();
        battle.buildCamps();
        battle.spawnCouncil();
        RafasConquest.LOGGER.info("[battle] camps pitched in {} ms", (System.nanoTime() - campsStarted) / 1_000_000);
        battle.enlist(); // players already on a side take their places for the deployment
        battle.oldRelations[0] = diplomacy.getRelation(teamA.getName(), teamB.getName());
        battle.oldRelations[1] = diplomacy.getRelation(teamB.getName(), teamA.getName());
        diplomacy.setRelation(teamA.getName(), teamB.getName(), DiplomacyStatus.ENEMY, level, false);
        diplomacy.setRelation(teamB.getName(), teamA.getName(), DiplomacyStatus.ENEMY, level, false);
        current = battle;
        battle.name = battleName(level, centre, field.type().title());
        String line = String.format(Locale.ROOT, "%s: %s, %d soldiers, against %s, %d soldiers, at %d, %d", battle.name,
                battle.describe(0), field.army(0).started(), battle.describe(1), field.army(1).started(),
                Math.round(centre.x()), Math.round(centre.z()));
        RafasConquest.LOGGER.info("[battle] {}", line);
        battle.broadcast(say("begins", "name", battle.name));
        for (Side side : sides) {
            FieldArmy army = battle.field.army(side == sides[0] ? 0 : 1);
            String title = field.type().fleets() ? say("title_admiral") : say(army.started() >= Rank.GRAND_MARSHAL.leads() ? "title_grand_marshal" : "title_general");
            battle.broadcast(say("led_by", "nation", side.faction.name(), "title", title, "general", side.general.name(), "plan",
                    side.general.plan().describe()));
            if (army.winged()) {
                battle.broadcast(String.format(Locale.ROOT, "    Marshals: left wing %s, centre %s, right wing %s", side.marshals[0],
                        side.marshals[1], side.marshals[2]));
            }
        }
        return line;
    }

    /** Sets how many soldiers may be real at once (riders counting two), and keeps it for later sessions. */
    public static String setLiveCap(int cap) {
        liveCap = cap;
        try {
            java.nio.file.Path file = liveCapFile();
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Files.writeString(file, Integer.toString(cap));
        } catch (java.io.IOException | RuntimeException e) {
            return "At most " + cap + " real battle soldiers at once (not saved: " + e.getMessage() + ")";
        }
        return "At most " + cap + " real battle soldiers at once";
    }

    public static int liveCap() {
        return liveCap;
    }

    private static java.nio.file.Path liveCapFile() {
        return FMLPaths.CONFIGDIR.get().resolve("rafasconquest").resolve(LIVE_CAP_FILE);
    }

    private static int loadLiveCap() {
        try {
            return Math.max(0, Integer.parseInt(java.nio.file.Files.readString(liveCapFile()).trim()));
        } catch (Exception e) {
            return MAX_LIVE_SOLDIERS;
        }
    }

    /** Treats a spot like a player standing there (for testing the live area), or with null clears all such spots. */
    public static String watch(@Nullable Point spot) {
        RecruitsBattle battle = current;
        if (battle == null) {
            return "No battle to watch";
        }
        if (spot == null) {
            battle.watchPoints.clear();
            return "Stopped watching";
        }
        battle.watchPoints.add(spot);
        return String.format(Locale.ROOT, "Watching from %d, %d", Math.round(spot.x()), Math.round(spot.z()));
    }

    private String describe(int side) {
        return sides[side].faction.name();
    }

    /** The faction's main colour (its banner's base dye) as RGB, the way vanilla dyes leather with it. */
    private static int mainColor(Faction faction) {
        return rgb(DyeColor.byId(FactionBanner.of(faction.id()).base()));
    }

    private static int markColor(Faction faction) {
        return rgb(DyeColor.byId(FactionBanner.of(faction.id()).layers().get(0).color()));
    }

    private static int rgb(DyeColor dye) {
        return dye.getTextureDiffuseColor() & 0xFFFFFF;
    }

    /**
     * A battle's name, from the province its middle lies in (named as {@link ProvinceNames} names provinces) and the
     * land there: "The Battle of Shukai Plains". Off the map, at sea or before the map is drawn: "The Battle of the
     * Plains".
     */
    static String battleName(ServerLevel level, Point centre, String type) {
        int x = Mth.floor(centre.x());
        int z = Mth.floor(centre.z());
        String province = null;
        rafasconquest.sim.ConquestServer server = rafasconquest.sim.ConquestServer.get();
        rafasconquest.map.BaseMap map = server == null ? null : server.mapStore().map();
        if (map != null) {
            rafasconquest.core.ProvinceMap.Centre c = map.provinceAt(x, z);
            if (c != null) {
                province = rafasconquest.core.ProvinceNames.name(level.getSeed(), c.x(), c.z());
            }
        }
        int y = level.getChunkSource().getGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level,
                level.getChunkSource().randomState());
        String land = landName(level.getBiome(new BlockPos(x, y, z)));
        return say(province != null ? "name" : "name_no_place", "type", type, "place", province, "land", land);
    }

    /** What a battle's land is called, from the biome at its middle. */
    private static String landName(Holder<net.minecraft.world.level.biome.Biome> biome) {
        String id = biome.unwrapKey().map(k -> k.location().getPath()).orElse("plains");
        String[][] names = {
                {"river", "River"}, {"beach", "Shore"}, {"shore", "Shore"}, {"ocean", "Coast"}, {"desert", "Desert"},
                {"badlands", "Badlands"}, {"savanna", "Savanna"}, {"jungle", "Jungle"}, {"swamp", "Marsh"},
                {"taiga", "Pines"}, {"grove", "Pines"}, {"meadow", "Meadows"}, {"cherry", "Blossoms"},
                {"peaks", "Mountains"}, {"slopes", "Mountains"}, {"windswept", "Hills"}, {"hills", "Hills"},
                {"snowy", "Snows"}, {"ice", "Snows"}, {"frozen", "Snows"}, {"forest", "Woods"}, {"birch", "Woods"},
                {"dark", "Woods"}, {"plains", "Plains"}, {"mushroom", "Fields"}};
        for (String[] n : names) {
            if (id.contains(n[0])) {
                return n[1];
            }
        }
        return "Plains";
    }

    /** An army's general, its Marshals (left wing, centre, right wing), and the four's traits in that order. */
    private record Officers(GameCharacter general, String[] marshals, Trait[] traits) {
    }

    /**
     * An army's officers: its nation's own characters (from the world map) by Martial, the best commanding and the next
     * three leading the wings, each officer's trait from their personality. Where the nation has too few characters, or
     * isn't on the map, the rest are made up as before.
     */
    private static Officers officers(Faction faction, java.util.Random characters, @Nullable String general) {
        BaseMap map = ConquestRuntime.map();
        List<Person> people = new ArrayList<>();
        if (map != null) {
            for (int n = 0; n < map.nations().size(); n++) {
                if (map.nations().get(n).id().equals(faction.id())) {
                    for (Person p : map.realm().people()) {
                        if (p.nation() == n && p.age() >= 16) {
                            people.add(p);
                        }
                    }
                }
            }
        }
        people.sort(Comparator.comparingInt((Person p) -> -p.stat(Stat.MARTIAL)));
        // A general chosen by name leads, whatever their Martial; the best of the rest are the Marshals.
        if (general != null) {
            people.stream().filter(p -> p.name().equalsIgnoreCase(general)).findFirst().ifPresent(chosen -> {
                people.remove(chosen);
                people.add(0, chosen);
            });
        }
        Trait[] traits = traits(characters);
        String[] names = new String[4];
        for (int i = 0; i < names.length; i++) {
            if (i < people.size()) {
                names[i] = people.get(i).name();
                Trait own = officerTrait(people.get(i));
                if (own != null) {
                    traits[i] = own;
                }
            } else {
                names[i] = GameCharacter.name(characters);
            }
        }
        return new Officers(GameCharacter.general(faction.doctrines(), characters, names[0]), new String[]{names[1], names[2], names[3]},
                traits);
    }

    /** The war-council trait a personality makes of an officer, or null if none of theirs says. */
    @Nullable
    private static Trait officerTrait(Person p) {
        if (p.has(Personality.DECEITFUL) || p.has(Personality.PARANOID)) {
            return Trait.CUNNING;
        }
        if (p.has(Personality.ARROGANT)) {
            return Trait.PROUD;
        }
        if (p.has(Personality.BRAVE) || p.has(Personality.WRATHFUL) || p.has(Personality.IMPATIENT)) {
            return Trait.BOLD;
        }
        if (p.has(Personality.CRAVEN) || p.has(Personality.PATIENT) || p.has(Personality.CALM)) {
            return Trait.CAUTIOUS;
        }
        return null;
    }

    /** The traits of an army's general and its Marshals of the left wing, centre and right wing. */
    private static Trait[] traits(java.util.Random characters) {
        return new Trait[]{Trait.random(characters), Trait.random(characters), Trait.random(characters), Trait.random(characters)};
    }

    /** The Marshals of an army's left wing, centre and right wing. */
    private static String[] marshals(java.util.Random characters) {
        return new String[]{GameCharacter.name(characters), GameCharacter.name(characters), GameCharacter.name(characters)};
    }

    /** The faction's horn: one of Minecraft's eight goat horn calls, always the same for the faction. */
    private static int horn(Faction faction) {
        return Math.floorMod(faction.id().hashCode(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.size());
    }

    private static ItemStack banner(ServerLevel level, Faction faction) {
        return FactionBannerNbt.item(level.registryAccess(), FactionBanner.of(faction.id()));
    }

    /** Ends any battle: removes every real soldier (and horse), and restores the old relations. */
    public static String stop() {
        RecruitsBattle battle = current;
        if (battle == null) {
            return "No battle to clear";
        }
        if (!battle.over) {
            battle.reportCalibration();
        }
        current = null;
        DistantGeneration.resume();
        int removed = 0;
        for (Live l : battle.live.values()) {
            removed += battle.discard(l);
        }
        battle.machines.values().forEach(Entity::discard); // any whose crew fell
        battle.machines.clear();
        battle.live.clear();
        battle.clearSnapshots();
        battle.dismissEnlisted();
        battle.dismissCouncil();
        battle.hideDeploymentBars();
        for (int side = 0; side < 2; side++) {
            battle.strikeCamp(side);
        }
        for (UUID id : battle.fading) {
            Entity e = battle.level.getEntity(id);
            if (e != null) {
                if (e.getVehicle() != null) {
                    e.getVehicle().discard();
                }
                e.discard();
            }
        }
        battle.fading.clear();
        if (battle.works != null) {
            battle.works.clear();
        }
        battle.releaseChunks();
        battle.restoreRelations();
        return "Cleared the battle (" + removed + " soldiers removed)";
    }

    private void restoreRelations() {
        RecruitsDiplomacyManager diplomacy = FactionEvents.recruitsDiplomacyManager;
        if (diplomacy != null && oldRelations[0] != null) {
            String a = sides[0].team.getName();
            String b = sides[1].team.getName();
            diplomacy.setRelation(a, b, oldRelations[0], level, false);
            diplomacy.setRelation(b, a, oldRelations[1], level, false);
            oldRelations[0] = null;
        }
    }

    // ---- real soldiers: becoming and leaving ----

    /**
     * Soldier i's place in its block's ranks, from the front rank's centre: how far to the right and back. The
     * captain stands in the middle of the back rank, as the figures draw it, and whoever's place that was takes theirs.
     */
    private static double slotRight(FieldBlock block, int i) {
        return block.slotRight(i);
    }

    private static double slotBack(FieldBlock block, int i) {
        return block.slotBack(i);
    }

    /** Where soldier i stands in the ranks of a block whose front rank's centre is at {@code front}. */
    private static Point slot(FieldBlock block, Point front, int i) {
        return BattlePlan.place(front, block.facingX(), block.facingZ(), slotRight(block, i), slotBack(block, i));
    }

    /**
     * Where a block's front rank stands, for placing the soldiers who are only numbers. A live block's position is
     * the middle of all its soldiers (see {@link #readBack}), so its front is that much ahead of it.
     */
    private static Point front(FieldBlock block, float[] health) {
        if (!block.live()) {
            return block.pos();
        }
        double right = 0;
        double back = 0;
        int n = 0;
        for (int i = 0; i < health.length; i++) {
            if (health[i] > 0) {
                right += slotRight(block, i);
                back += slotBack(block, i);
                n++;
            }
        }
        return n == 0 ? block.pos() : BattlePlan.place(block.pos(), block.facingX(), block.facingZ(), -right / n, -back / n);
    }

    /** A block's first soldier becomes real: the block is real from now on, in part or in whole. */
    private Live liveOf(FieldBlock block) {
        Live l = live.get(block);
        if (l == null) {
            loadGround(block.pos());
            l = new Live(block);
            live.put(block, l);
        }
        return l;
    }

    /** Soldier i of a block becomes real, at {@code p}, with the health they have left. */
    private void makeReal(Live l, int i, Point p, float health) {
        FieldBlock block = l.block;
        if (block.afloat() && block.ship() == FieldBlock.ShipKind.GUNSHIP && !block.hull().posts.isEmpty() && post(block, i) == null) {
            return; // a gunship's crew is its gunners: one for each post, the rest stay below decks as numbers
        }
        Side side = sides[block.side()];
        float yaw = yawOf(field.enemyDirection(block));
        boolean works = block.machine() != null && block.machine().ridden() && !block.afloat()
                && rafasconquest.battle.Machine.works(i, block.machine().inBlock(block.id()), BattlePlan.SOLDIERS_PER_FORMATION);
        rafasconquest.core.SeaLanes.Size.Post post = block.afloat() ? post(block, i) : null;
        boolean gunner = works || post != null && !post.gun().isEmpty();
        // Every gunner is a siege engineer, whatever their card: on land only engineers are worked by Siegeworks' Recruits
        // controller; at sea, a ship's gun crews are engineers too.
        EntityType<? extends AbstractRecruitEntity> type = block.duty() == Duty.BEARER ? ModEntityTypes.RECRUIT.get()
                : gunner ? ModEntityTypes.SIEGE_ENGINEER.get()
                : block.afloat() && block.arm().mounted() ? type(Arm.SKIRMISHERS) // no horses on deck: the guard sails on foot
                : type(block.arm());
        // Dismounted cavalry (super heavy infantry) keeps its riders' heavy armour, as the general's guard wears it.
        Role role = block.duty() == Duty.GENERAL ? Role.GENERAL : block.duty() == Duty.BEARER ? Role.BEARER
                : block.duty() == Duty.GUARD || block.superHeavy() ? Role.GUARD : i == block.captain() ? Role.LEADER : Role.SOLDIER;
        AbstractRecruitEntity soldier = spawn(type, side, role, p, yaw);
        if (soldier == null) {
            return;
        }
        if (role == Role.SOLDIER || role == Role.LEADER) {
            kitFor(soldier, side, block.afloat() && block.arm().mounted() ? Arm.SKIRMISHERS : block.arm(), role);
        }
        if (works) {
            work(soldier, block.machine(), yaw);
        }
        if (block.afloat()) {
            Point spot = deckSpot(block, i);
            soldier.teleportTo(spot.x(), deckY(block, i), spot.z()); // onto its ship's deck, not the sea floor
        }
        if (block.champion()) {
            makeChampion(soldier);
        }
        if (everReal.add(((long) block.id() << 16) | i) && (role == Role.SOLDIER || role == Role.LEADER)) {
            calibration.addSoldier(soldier.getHealth());
        }
        soldier.setHealth(Math.min(health, soldier.getMaxHealth()));
        if (block.duty() == Duty.BEARER) {
            soldier.setAggroState(3); // passive: carries the flag, doesn't fight
        }
        l.soldiers[i] = soldier;
        byEntity.put(soldier.getId(), l);
    }

    /**
     * Each side's siege train gets the engines its age, homeland and battle allow ({@link rafasconquest.battle.Machine#allowed}),
     * towers and rams only if the siege's {@code strategems} (null: any) include them.
     */
    private static void equipTrains(FieldBattle field, Side[] sides, @Nullable java.util.Set<rafasconquest.battle.Siege.Engine> strategems) {
        for (int s = 0; s < 2; s++) {
            List<rafasconquest.battle.Machine> allowed = new ArrayList<>(rafasconquest.battle.Machine.allowed(rafasconquest.core.WorldFeatures.ages().first(),
                    rafasconquest.gear.Armoury.homeland(ConquestRuntime.map(), sides[s].faction().id()), field.type(), s == 1));
            if (strategems != null) {
                allowed.removeIf(m -> m.role() == rafasconquest.battle.Machine.Role.TOWER && !strategems.contains(rafasconquest.battle.Siege.Engine.TOWERS)
                        || m.role() == rafasconquest.battle.Machine.Role.RAM && !strategems.contains(rafasconquest.battle.Siege.Engine.RAMS));
            }
            field.equip(s, allowed);
        }
    }

    /**
     * A siege train soldier sets up their engine where they stand, its ammunition in their pack, and works it: riding it,
     * Siegeworks' own crew AI aims, loads and fires at their target. The rest of its crew stand by as its soldiers.
     * shortcut: targets are Recruits' own pick (its nearest enemy); a fire zone on the numbers' target would use the
     * engine's full reach.
     */
    private void work(AbstractRecruitEntity soldier, rafasconquest.battle.Machine machine, float yaw) {
        Entity engine = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                .getOptional(net.minecraft.resources.ResourceLocation.parse(machine.entity()))
                .map(t -> t.create(level)).orElse(null);
        if (engine == null) {
            return; // Siegeworks is gone, or renamed it
        }
        engine.moveTo(soldier.getX(), soldier.getY(), soldier.getZ(), yaw, 0);
        engine.addTag(SiegeWorks.TAG); // swept up if a crash leaves it
        level.addFreshEntity(engine);
        machines.put(soldier.getId(), engine);
        man(soldier, engine, machine);
    }

    /** Whether a gunner who is no siege engineer was logged (once). */
    private static boolean toldNotEngineer;

    /** {@code soldier} takes {@code machine}'s ammunition into their pack and rides {@code engine} (already in the world) to work it. */
    public static void man(AbstractRecruitEntity soldier, Entity engine, rafasconquest.battle.Machine machine) {
        if (!(soldier instanceof com.talhanation.recruits.entities.SiegeEngineerEntity) && !toldNotEngineer) {
            toldNotEngineer = true; // every gunner should be one: Siegeworks fires only for siege engineers
            RafasConquest.LOGGER.warn("[guns] a {} was put on a {}; it will never fire it", soldier.getType(), machine.id);
        }
        for (java.util.Map.Entry<String, Integer> ammo : machine.ammo()) {
            Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(ammo.getKey()));
            for (int left = ammo.getValue(); left > 0 && item != Items.AIR; left -= item.getDefaultMaxStackSize()) {
                soldier.getInventory().addItem(new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
            }
        }
        soldier.setShouldRanged(true);
        soldier.startRiding(engine);
    }

    /** Soldier i goes back to numbers (its health already read back), leaving with its horse. */
    private void makeNumbers(Live l, int i) {
        AbstractRecruitEntity e = l.soldiers[i];
        l.soldiers[i] = null;
        if (e == null) {
            return;
        }
        // Cavalry get their horse from Recruits on their first tick; it outlives a rider who falls or dismounts.
        UUID mountId = e.getMountUUID();
        Entity mount = mountId == null ? null : level.getEntity(mountId);
        if (mount != null) {
            mount.discard();
        }
        backBanners.remove(e.getId());
        byEntity.remove(e.getId());
        cannonMarks.remove(e.getId());
        Entity machine = machines.remove(e.getId());
        if (machine != null) {
            machine.discard();
        }
        commanded.remove(e.getId());
        if (!e.isRemoved()) {
            e.discard();
        }
    }

    /** A block goes back to numbers, each soldier's health kept (already read this second), and its soldiers leave. */
    private void dematerialise(Live l) {
        discard(l);
        l.block.setReal(0);
        live.remove(l.block);
        lastHealth.remove(l.block);
        lastCentre.remove(l.block);
    }

    /** Removes a block's soldiers and their horses; returns how many soldiers were still standing. */
    private int discard(Live l) {
        int removed = 0;
        for (int i = 0; i < l.soldiers.length; i++) {
            AbstractRecruitEntity e = l.soldiers[i];
            if (e != null && !e.isRemoved()) {
                removed++;
            }
            makeNumbers(l, i);
        }
        return removed;
    }

    /**
     * Which soldiers should be real: each one near a player (the nearest first, within the budget) is real, the rest
     * are numbers, soldier by soldier, so a block can be part real and part figures as it comes into view. A real
     * soldier is measured from where it stands, one that is numbers from its place in its block's ranks; a real one
     * is kept a little longer than one that is numbers is made real ({@link #KEEP_REAL_BIAS}), so they don't flicker.
     */
    private void switchLive() {
        List<Point> watchers = new ArrayList<>(watchPoints);
        for (ServerPlayer player : level.players()) {
            watchers.add(new Point(player.getX(), player.getZ()));
        }
        record Candidate(FieldBlock block, int index, Point at, double distance, boolean real, int cost) {
        }
        List<Candidate> wanted = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            if (faded[side]) {
                continue;
            }
            for (FieldBlock block : field.army(side).blocks()) {
                if (block.alive() == 0) {
                    continue;
                }
                if (block.afloat() && SableLink.available() && !SableLink.shipSettled(block.shipId(), level.getGameTime())) {
                    continue; // no settled deck under them yet (or any more): numbers until their ship is built and still, not dropped into its hull
                }
                double near = Double.MAX_VALUE;
                for (Point w : watchers) {
                    near = Math.min(near, w.distanceTo(block.pos()));
                }
                if (near > NUMBERS_BEYOND + BLOCK_REACH) {
                    continue;
                }
                Live l = live.get(block);
                if (l == null && near <= LIVE_WITHIN + GROUND_AHEAD) {
                    groundReady(block.pos()); // coming: its ground loads now, so it turns real the moment it's near
                }
                float[] health = block.health();
                Point front = front(block, health);
                int cost = block.arm().mounted() && block.started() > 1 ? 2 : 1;
                for (int i = 0; i < health.length; i++) {
                    AbstractRecruitEntity s = l == null ? null : l.soldiers[i];
                    boolean real = s != null && s.isAlive() && !s.isRemoved();
                    if (!real && health[i] <= 0) {
                        continue;
                    }
                    if (block.afloat() && block.ship() == FieldBlock.ShipKind.GUNSHIP && post(block, i) == null) {
                        continue; // a gunship's crew are real only at its posts; the rest stay below decks, numbers
                    }
                    Point at = real ? new Point(s.getX(), s.getZ()) : slot(block, front, i);
                    double distance = Double.MAX_VALUE;
                    for (Point w : watchers) {
                        distance = Math.min(distance, w.distanceTo(at));
                    }
                    if (real && commanded.contains(s.getId())) {
                        // A player's own soldiers stay real however far they go: they're theirs, not the numbers'.
                        wanted.add(new Candidate(block, i, at, -Double.MAX_VALUE, true, cost));
                    } else if (distance <= LIVE_WITHIN || real && distance <= NUMBERS_BEYOND) {
                        wanted.add(new Candidate(block, i, at, real ? distance - KEEP_REAL_BIAS : distance, real, cost));
                    }
                }
            }
        }
        wanted.sort(Comparator.comparingDouble(Candidate::distance));
        Map<FieldBlock, Set<Integer>> keep = new HashMap<>();
        for (Candidate c : rafasconquest.battle.FieldRules.shareLive(wanted, w -> w.block().side(), Candidate::cost, liveCap)) {
            keep.computeIfAbsent(c.block(), b -> new HashSet<>()).add(c.index());
        }
        Set<Live> changed = new HashSet<>();
        for (Live l : new ArrayList<>(live.values())) {
            Set<Integer> kept = keep.getOrDefault(l.block, Set.of());
            List<Integer> leaving = new ArrayList<>();
            for (int i = 0; i < l.soldiers.length; i++) {
                if (l.soldiers[i] != null && !kept.contains(i)) {
                    leaving.add(i);
                }
            }
            if (leaving.isEmpty()) {
                continue;
            }
            readBack(l); // their health as it is now, before they go
            if (live.get(l.block) != l) {
                continue; // lost to unloading meanwhile, and gone back to numbers
            }
            for (int i : leaving) {
                makeNumbers(l, i);
            }
            changed.add(l);
        }
        int spawned = 0;
        moreToSpawn = false;
        for (Candidate c : wanted) {
            if (spawned >= SPAWNS_PER_TICK) {
                moreToSpawn = true;
                break;
            }
            if (c.real() || !keep.getOrDefault(c.block(), Set.of()).contains(c.index())) {
                continue;
            }
            if (!live.containsKey(c.block()) && !groundReady(c.block().pos())) {
                continue; // its ground is loading in the background; it comes on a later switch
            }
            Live l = liveOf(c.block());
            if (l.soldiers[c.index()] != null) {
                continue;
            }
            makeReal(l, c.index(), c.at(), c.block().health()[c.index()]);
            changed.add(l);
            spawned++;
        }
        swapped |= !changed.isEmpty();
        for (Live l : changed) {
            int real = l.living().size();
            if (real == 0) {
                dematerialise(l);
                continue;
            }
            l.block.setReal(real);
            // Their orders again, for the soldiers who came and the places of those who went.
            l.appliedLine = null;
            l.appliedDuty = null;
            l.appliedCharge = false;
            lastHealth.remove(l.block);
            lastCentre.remove(l.block);
            passOnOrders(l);
        }
    }

    // ---- the soldiers ----

    /** A card's soldiers' entity, as its file names it; a name that isn't a recruit's gives plain recruits (horsemen if mounted). */
    @SuppressWarnings("unchecked")
    private static EntityType<? extends AbstractRecruitEntity> type(Arm arm) {
        ResourceLocation id = ResourceLocation.tryParse(arm.recruit());
        EntityType<?> type = id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type != null && type.getBaseClass() != null && AbstractRecruitEntity.class.isAssignableFrom(type.getBaseClass())) {
            return (EntityType<? extends AbstractRecruitEntity>) type;
        }
        return arm.engine() ? ModEntityTypes.SIEGE_ENGINEER.get() : arm.mounted() ? ModEntityTypes.HORSEMAN.get() : ModEntityTypes.RECRUIT.get();
    }

    /** The slots a figure shows, in {@link ConquestNetwork.BattleSnapshot#gear}'s order (the horse's armour last). */
    private static final EquipmentSlot[] SHOWN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    /** What each kind of block wears, by side, duty and arm, worked out once a battle ({@link #gear}). */
    private final Map<String, int[]> gearOf = new HashMap<>();

    /**
     * What a block's soldiers wear, for its figures: a soldier dressed as {@link #makeReal} dresses one, never put in
     * the world, its items and their tints read off ({@link ConquestNetwork.BattleSnapshot#gear}). A captain wears the
     * banner, which the client draws itself.
     */
    private int[] gear(FieldBlock block) {
        boolean mountedAshore = block.arm().mounted() && !block.afloat();
        String key = block.side() + "/" + block.duty() + "/" + block.arm() + "/" + block.superHeavy() + "/" + block.afloat();
        return gearOf.computeIfAbsent(key, k -> {
            Role role = block.duty() == Duty.GENERAL ? Role.GENERAL : block.duty() == Duty.BEARER ? Role.BEARER
                    : block.duty() == Duty.GUARD || block.superHeavy() ? Role.GUARD : Role.SOLDIER;
            EntityType<? extends AbstractRecruitEntity> type = block.duty() == Duty.BEARER ? ModEntityTypes.RECRUIT.get()
                    : block.afloat() && block.arm().mounted() ? type(Arm.SKIRMISHERS) : type(block.arm());
            Side side = sides[block.side()];
            AbstractRecruitEntity sample = dressed(type, side, role, null, 0);
            int[] gear = new int[(SHOWN.length + 1) * 2];
            java.util.Arrays.fill(gear, -1);
            if (sample == null) {
                return gear;
            }
            if (role == Role.SOLDIER) {
                kitFor(sample, side, block.afloat() && block.arm().mounted() ? Arm.SKIRMISHERS : block.arm(), role);
            }
            for (int s = 0; s < SHOWN.length; s++) {
                item(gear, s, sample.getItemBySlot(SHOWN[s]));
            }
            if (mountedAshore) {
                boolean iron = block.duty() == Duty.GUARD || block.duty() == Duty.GENERAL || block.arm().has("barded");
                item(gear, SHOWN.length, horseArmour(side, iron));
            }
            sample.discard();
            return gear;
        });
    }

    /**
     * Writes an item and its tint into slot {@code s} of a gear list: a dyed item's dye, to colour its texture with; a
     * shield's banner colour, flagged (bit 24) as standing in for its texture; else -1.
     */
    private static void item(int[] gear, int s, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        gear[s * 2] = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(stack.getItem());
        net.minecraft.world.item.component.DyedItemColor dyed = stack.get(net.minecraft.core.component.DataComponents.DYED_COLOR);
        DyeColor base = stack.get(net.minecraft.core.component.DataComponents.BASE_COLOR);
        gear[s * 2 + 1] = dyed != null ? dyed.rgb() & 0xFFFFFF : base != null ? rgb(base) | 0x1000000 : -1;
    }

    @Nullable
    private AbstractRecruitEntity spawn(EntityType<? extends AbstractRecruitEntity> type, Side side, Role role, Point p, float yaw) {
        AbstractRecruitEntity soldier = dressed(type, side, role, p, yaw);
        if (soldier == null) {
            return null;
        }
        ours.add(soldier.getUUID());
        if (role == Role.GENERAL) {
            backBanners.put(soldier.getId(), side.banner.copy());
        }
        if (field.type() == BattleType.AIR) {
            soldier.addTag(Airborne.CREW); // before it is added: the tag must hold for its whole life
        }
        level.addFreshEntity(soldier);
        FactionEvents.addRecruitToTeam(soldier, side.team, level);
        return soldier;
    }

    /**
     * A soldier made and dressed for its side and role, standing at {@code p}, not yet in the world; nowhere ({@code p}
     * null, a sample only looked at), so no ground is loaded for it.
     */
    @Nullable
    private AbstractRecruitEntity dressed(EntityType<? extends AbstractRecruitEntity> type, Side side, Role role, @Nullable Point p, float yaw) {
        return dressedAt(level, type, side, role, p == null ? BlockPos.ZERO : ground(p), yaw);
    }

    @Nullable
    private static AbstractRecruitEntity dressedAt(ServerLevel level, EntityType<? extends AbstractRecruitEntity> type, Side side, Role role,
                                                   BlockPos feet, float yaw) {
        AbstractRecruitEntity soldier = type.create(level);
        if (soldier == null) {
            return null;
        }
        soldier.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, yaw, 0);
        if (soldier instanceof com.talhanation.recruits.entities.SiegeEngineerEntity engineer) {
            // Recruits 1.15.2's engineer finalizeSpawn casts its RecruitPathNavigation to GroundPathNavigation and
            // crashes the server; this is the rest of what it does.
            engineer.setRandomSpawnBonus();
            engineer.initSpawn();
        } else {
            soldier.finalizeSpawn(level, level.getCurrentDifficultyAt(feet), MobSpawnType.EVENT, null);
        }
        if (soldier instanceof BowmanEntity) {
            soldier.getInventory().addItem(new ItemStack(Items.ARROW, 64));
        } else if (soldier instanceof com.talhanation.recruits.entities.CrossBowmanEntity) {
            ItemStack cartridges = rafasconquest.gear.Armoury.cartridges(FieldRules.CARTRIDGES_EACH);
            soldier.getInventory().addItem(cartridges != null ? cartridges : new ItemStack(Items.ARROW, 64));
        }
        dress(soldier, side, role);
        soldier.setPersistenceRequired();
        soldier.setCanPickUpLoot(false); // keeps the uniform: no swapping it for armour off the dead
        soldier.setHunger(100);
        soldier.setMoral(100);
        soldier.setAggroState(0); // neutral: fights monsters and enemies of its faction, and whoever attacks it
        return soldier;
    }

    // ---- the debug display ----

    /** Marks a display's soldiers, horses and engines, for {@link #clearDisplay}. */
    private static final String DISPLAY_TAG = "rafasconquest_display";

    /**
     * One of each kind of the nation's soldiers (4 blocks on from the last), then one of each Siegeworks engine (15 on),
     * in a line from {@code start} going {@code along}, facing {@code yaw}: each on a stone block set on the ground,
     * frozen (no AI).
     */
    public static String display(ServerLevel level, Faction nation, BlockPos start, net.minecraft.core.Direction along, float yaw) {
        Side side = new Side(nation, new RecruitsFactions(level).team(nation), mainColor(nation), markColor(nation), banner(level, nation),
                horn(nation), null, new String[0], new Trait[0]);
        int at = 0;
        int soldiers = 0;
        int engines = 0;
        for (Arm arm : Arm.values()) {
            if (arm.machine() != null) {
                continue; // the engines are lined up below
            }
            BlockPos feet = pedestal(level, start.relative(along, at));
            at += 4;
            AbstractRecruitEntity soldier = dressedAt(level, type(arm), side, Role.SOLDIER, feet, yaw);
            if (soldier == null) {
                continue;
            }
            kitFor(soldier, side, arm, Role.SOLDIER);
            freeze(soldier, yaw);
            level.addFreshEntity(soldier);
            if (side.team != null) {
                FactionEvents.addRecruitToTeam(soldier, side.team, level);
            }
            Horse horse = arm.mounted() ? EntityType.HORSE.create(level) : null;
            if (horse != null) {
                horse.moveTo(soldier.getX(), soldier.getY(), soldier.getZ(), yaw, 0);
                horse.setTamed(true);
                horse.equipSaddle(new ItemStack(Items.SADDLE), null);
                horse.getSlot(401).set(horseArmour(side, arm.has("barded"))); // 401: the horse's armour slot
                freeze(horse, yaw);
                level.addFreshEntity(horse);
                soldier.startRiding(horse, true);
            }
            soldiers++;
        }
        at += 15 - 4;
        for (rafasconquest.battle.Machine machine : rafasconquest.battle.Machine.values()) {
            EntityType<?> type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(
                    net.minecraft.resources.ResourceLocation.parse(machine.entity())).orElse(null);
            Entity engine = type == null ? null : type.create(level);
            if (engine == null) {
                continue; // no Siegeworks
            }
            BlockPos feet = pedestal(level, start.relative(along, at));
            at += 15;
            engine.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, yaw, 0);
            freeze(engine, yaw);
            level.addFreshEntity(engine);
            engines++;
        }
        return "Showing " + soldiers + " kinds of soldier and " + engines + " engines of " + nation.name();
    }

    /** A stone block set on top of the ground in this column; the place to stand on it. */
    private static BlockPos pedestal(ServerLevel level, BlockPos column) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        level.setBlockAndUpdate(top, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        return top.above();
    }

    private static void freeze(Entity e, float yaw) {
        e.addTag(DISPLAY_TAG);
        if (e instanceof net.minecraft.world.entity.Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
            mob.setYHeadRot(yaw);
            mob.setYBodyRot(yaw);
        }
    }

    /** Removes every display's soldiers, horses and engines in loaded chunks, and the stone each stood on. */
    public static String clearDisplay(ServerLevel level) {
        List<Entity> shown = new ArrayList<>();
        for (Entity e : level.getAllEntities()) {
            if (e.getTags().contains(DISPLAY_TAG)) {
                shown.add(e);
            }
        }
        for (Entity e : shown) {
            BlockPos under = e.blockPosition().below();
            if (!e.isPassenger() && level.getBlockState(under).is(net.minecraft.world.level.block.Blocks.STONE)) {
                level.removeBlock(under, false);
            }
            e.discard();
        }
        return "Removed " + shown.size() + " displayed soldiers, horses and engines";
    }

    /**
     * Full leather dyed the army's colour. The head shows rank: a leather cap for the ranks and the standard-bearer,
     * the faction banner for a block's captain, a gold helmet for the general. The standard-bearer carries the
     * banner; the general's own is drawn on the back by the client.
     */
    private static void dress(AbstractRecruitEntity soldier, Side side, Role role) {
        if (role == Role.GUARD || role == Role.GENERAL) {
            // The general's guard rides in full iron; the general too, under a gold helmet.
            equip(soldier, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            equip(soldier, EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            equip(soldier, EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
            equip(soldier, EquipmentSlot.HEAD, new ItemStack(role == Role.GENERAL ? Items.GOLDEN_HELMET : Items.IRON_HELMET));
            // With Epic Knights: the general in their land's officers' harness, crested; the guard as its cavalry.
            wear(soldier, side, role == Role.GENERAL ? rafasconquest.gear.Armoury.Kit.GENERAL : rafasconquest.gear.Armoury.Kit.CAVALRY);
            return;
        }
        equip(soldier, EquipmentSlot.CHEST, dyed(Items.LEATHER_CHESTPLATE, side.uniform));
        equip(soldier, EquipmentSlot.LEGS, dyed(Items.LEATHER_LEGGINGS, side.uniform));
        equip(soldier, EquipmentSlot.FEET, dyed(Items.LEATHER_BOOTS, side.uniform));
        equip(soldier, EquipmentSlot.HEAD, switch (role) {
            case SOLDIER, BEARER -> dyed(Items.LEATHER_HELMET, side.uniform);
            case LEADER -> side.banner.copy();
            case GENERAL -> new ItemStack(Items.GOLDEN_HELMET);
            case GUARD -> new ItemStack(Items.IRON_HELMET);
        });
        if (role == Role.BEARER) {
            equip(soldier, EquipmentSlot.MAINHAND, side.banner.copy());
            equip(soldier, EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
        // With Epic Knights: cavalry in their land's harness; a captain's body armoured (the banner stays on the head).
        if (soldier instanceof com.talhanation.recruits.entities.HorsemanEntity) {
            wear(soldier, side, rafasconquest.gear.Armoury.Kit.CAVALRY);
        } else if (role == Role.LEADER) {
            wear(soldier, side, rafasconquest.gear.Armoury.Kit.CAPTAIN);
        }
    }

    /**
     * A block's soldier armed and armoured as its card's file says, over its dyed leather ({@link #dress}): its vanilla
     * gear, then its Epic Knights kit where that is installed. A captain keeps the banner on its head. Vanilla has no
     * spear (1.21.1), so vanilla levies carry stone swords and the vanilla spearmen iron ones.
     */
    private static void kitFor(AbstractRecruitEntity soldier, Side side, Arm arm, Role role) {
        ItemStack head = soldier.getItemBySlot(EquipmentSlot.HEAD).copy();
        EquipmentSlot[] worn = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < worn.length; i++) {
            ItemStack piece = gear(arm.gear(i), side);
            if (piece != null) {
                equip(soldier, worn[i], piece);
            }
        }
        ItemStack weapon = gear(arm.gear(4), side);
        if (weapon != null || arm.gear(4).isEmpty()) { // a weapon it can't have (no Musket Mod): its hands as they were
            if (weapon != null) {
                equip(soldier, EquipmentSlot.MAINHAND, weapon);
            }
            ItemStack offhand = gear(arm.gear(5), side);
            if (offhand != null) {
                equip(soldier, EquipmentSlot.OFFHAND, offhand);
            }
        }
        rafasconquest.gear.Armoury.Kit kit;
        try {
            kit = rafasconquest.gear.Armoury.Kit.valueOf(arm.kit().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            kit = rafasconquest.gear.Armoury.Kit.ARCHER; // in the archers' gambesons
        }
        wear(soldier, side, kit);
        ItemStack halberd = arm.has("halberd_sometimes") && soldier.getRandom().nextBoolean() ? rafasconquest.gear.Armoury.halberd() : null;
        if (halberd != null) {
            equip(soldier, EquipmentSlot.MAINHAND, halberd);
        }
        if (role == Role.LEADER) {
            equip(soldier, EquipmentSlot.HEAD, head); // the captain keeps the banner
        }
    }

    /**
     * A piece of a card's gear: an item id, "banner_shield" (a shield in the side's banner), "musket" (Musket Mod's),
     * "none" (an empty hand); null to leave the slot as it is ("", or an item not installed).
     */
    @Nullable
    private static ItemStack gear(String spec, Side side) {
        return switch (spec) {
            case "" -> null;
            case "none" -> ItemStack.EMPTY;
            case "banner_shield" -> bannerShield(side);
            case "musket" -> rafasconquest.gear.Armoury.musket();
            default -> {
                ResourceLocation id = ResourceLocation.tryParse(spec);
                Item item = id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).orElse(null);
                yield item == null ? null : new ItemStack(item);
            }
        };
    }

    /** Puts on an Epic Knights kit in the side's land's style, colour and banner (nothing, without Epic Knights). */
    private static void wear(AbstractRecruitEntity soldier, Side side, rafasconquest.gear.Armoury.Kit kit) {
        rafasconquest.gear.Armoury.Style land = rafasconquest.gear.Armoury.style(ConquestRuntime.map(), side.faction.id());
        rafasconquest.gear.Armoury.outfit(kit, land, side.uniform, side.banner).slots().forEach((slot, stack) -> equip(soldier, slot, stack));
    }

    /** Recruits keeps a copy of each worn item in its inventory; both have to change or the old kit comes back. */
    private static void equip(AbstractRecruitEntity soldier, EquipmentSlot slot, ItemStack stack) {
        soldier.setItemSlot(slot, stack);
        soldier.getInventory().setItem(soldier.getInventorySlotIndex(slot), stack.copy());
    }

    /**
     * A battle soldier is dying: empty its inventory first. Recruits drops the whole inventory after Forge's own
     * drops are collected, so cancelling those ({@code LivingDropsEvent}) doesn't stop it.
     */
    public static void onDeath(Entity entity) {
        if (entity instanceof AbstractRecruitEntity soldier && isOurs(soldier)) {
            soldier.getInventory().clearContent();
        }
    }

    /** A warhorse's armour: Epic Knights barding under the side's caparison, else iron (heavy) or leather in its colour. */
    private static ItemStack horseArmour(Side side, boolean heavy) {
        ItemStack barding = rafasconquest.gear.Armoury.barding(heavy, side.banner);
        if (barding != null) {
            return barding;
        }
        return heavy ? new ItemStack(Items.IRON_HORSE_ARMOR) : dyed(Items.LEATHER_HORSE_ARMOR, side.uniform);
    }

    private static ItemStack dyed(Item item, int rgb) {
        ItemStack stack = new ItemStack(item);
        if (stack.is(net.minecraft.tags.ItemTags.DYEABLE)) {
            stack.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(rgb & 0xFFFFFF, true));
        }
        return stack;
    }

    /** A general: Recruits' top level with every level's bonuses, with an iron sword. */
    private static void makeChampion(AbstractRecruitEntity soldier) {
        int max = RecruitsServerConfig.RecruitsMaxXpLevel.get();
        // Recruits grants a level's bonuses on reaching the next one, reading the level it is leaving.
        for (int level = soldier.getXpLevel(); level < max; level++) {
            soldier.setXpLevel(level);
            soldier.addLevelBuffs();
        }
        soldier.setXpLevel(max);
        equip(soldier, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
    }

    private BlockPos ground(Point p) {
        int x = Mth.floor(p.x());
        int z = Mth.floor(p.z());
        if (survey != null && field != null && field.siege() != null && field.siege().region(p) == rafasconquest.battle.Siege.Region.WALL) {
            return new BlockPos(x, SiegeSurvey.standNear(level, x, z, survey.walkYAt(p.x(), p.z())), z); // on its wall's walkway, under its roof
        }
        return new BlockPos(x, SiegeSurvey.stand(level, x, z), z);
    }

    // ---- orders, passed on to real soldiers ----

    /**
     * Passes a real block's orders on to its soldiers when they change: where to stand in line, whether to break
     * formation and fight, whether to hold back from fighting (withdrawing, carrying the standard, fleeing).
     */
    private void passOnOrders(Live l) {
        FieldBlock block = l.block;
        List<AbstractRecruitEntity> living = l.living();
        living.removeIf(s -> commanded.contains(s.getId())); // a player commands these
        if (living.isEmpty()) {
            return;
        }
        if (block.afloat()) {
            l.appliedDuty = null; // orders again once ashore
            l.appliedLine = null;
            l.appliedCharge = false;
            // They know the plan: nobody swims for the enemy. Once their ship is grappled, they board, or fight off
            // boarders, against the soldiers of the ships grappled to theirs; until then they hold their places on deck
            // (sail). Archers loose from the deck at any enemy in bow range, the ship their captain marks first; arrows
            // fly as the numbers say for those still figures.
            List<AbstractRecruitEntity> boarders = new ArrayList<>();
            for (FieldBlock foe : block.lashed()) {
                Live f = live.get(foe);
                if (f != null) {
                    boarders.addAll(f.living());
                }
            }
            boolean shooting = boarders.isEmpty() && block.arm().shoots() && mayFight(block.side());
            List<AbstractRecruitEntity> marked = shooting ? preyOf(block, List.of()) : List.of();
            List<AbstractRecruitEntity> anyone = shooting ? enemiesOf(block.side(), false) : List.of();
            for (AbstractRecruitEntity s : living) {
                if (boarders.isEmpty() && rafasconquest.content.MediumCannonEntity.crewing(s.getUUID()) && mayFight(block.side())) {
                    aimCannon(s, block); // stands at its gun, its target the cannon's, not its own
                    continue;
                }
                // Off its deck spot an archer holds its fire: with a target, Recruits' bow goal stops its walk back
                // every tick, so it stood while its ship sailed and turned away. Pinned again ({@link #pin}), it looses.
                if (shooting && pinned.containsKey(s.getId())) {
                    if (s.getState() != 0) {
                        s.setAggroState(0);
                    }
                    LivingEntity target = s.getTarget();
                    boolean keep = target != null && target.isAlive() && target.distanceTo(s) <= FieldRules.ARCHER_RANGE
                            && (marked.isEmpty() || marked.contains(target));
                    if (!keep) {
                        // The captain's mark if any of its soldiers are in range (it may have changed), else anyone in range.
                        AbstractRecruitEntity mark = nearestTo(s, marked).filter(f -> f.distanceTo(s) <= FieldRules.ARCHER_RANGE)
                                .or(() -> nearestTo(s, anyone).filter(f -> f.distanceTo(s) <= FieldRules.ARCHER_RANGE)).orElse(null);
                        s.setTarget(mark);
                    }
                } else if (boarders.isEmpty()) {
                    s.setTarget(null);
                    if (s.getState() != 3) {
                        s.setAggroState(3);
                    }
                } else {
                    if (s.getState() != 0 || s.isInFormation) {
                        s.setAggroState(0);
                        s.isInFormation = false;
                        s.holdFormation = false;
                        s.setFollowState(0);
                    }
                    hunt(s, boarders, block);
                }
            }
            return;
        }
        if (!mayFight(block.side())) {
            // Pulled back, resting, or the fighting over: nobody fights, whatever their duty.
            for (AbstractRecruitEntity s : living) {
                s.setTarget(null);
                if (s.getState() != 3) {
                    s.setAggroState(3);
                }
            }
            l.appliedDuty = null;
        }
        if (block.duty() != l.appliedDuty && mayFight(block.side())) {
            boolean passive = passive(block.duty());
            for (AbstractRecruitEntity s : living) {
                if (passive) {
                    s.setTarget(null);
                }
                s.setAggroState(passive ? 3 : 0);
            }
            l.appliedDuty = block.duty();
        }
        if (block.duty() == Duty.BEARER) {
            Live general = generalOf(block.side());
            if (general != null && !general.living().isEmpty()) {
                for (AbstractRecruitEntity s : living) {
                    s.setProtectUUID(Optional.of(general.living().get(0).getUUID()));
                    s.setFollowState(5); // stays by the general
                }
                return;
            }
        }
        if (block.charged() && block.duty() == Duty.GENERAL) {
            hold(living.get(0), block.line()); // in the fight, right behind the guard; never off alone
            return;
        }
        if (block.charged() && block.duty() != Duty.FLEEING) {
            if (!l.appliedCharge) {
                l.appliedCharge = true;
                List<AbstractRecruitEntity> prey = preyOf(block, enemiesOf(block.side(), block.arm().mounted()));
                living.forEach(s -> release(s, prey));
            }
            List<AbstractRecruitEntity> foes = preyOf(block, enemiesOf(block.side(), false));
            for (AbstractRecruitEntity s : living) {
                hunt(s, foes, block);
            }
            return;
        }
        if (l.appliedCharge) {
            // Recalled (spent cavalry): back into formation, to charge again later.
            l.appliedCharge = false;
            l.appliedLine = null;
        }
        if (l.appliedLine == null || l.appliedLine.distanceTo(block.line()) > 1 || l.appliedBraced != block.braced()) {
            l.appliedLine = block.line();
            l.appliedBraced = block.braced();
            FieldArmy army = field.army(block.side());
            if (block.real() < block.alive()) {
                // Part real, part figures: each real soldier takes its own place in the ranks, among the figures.
                for (int i = 0; i < l.soldiers.length; i++) {
                    AbstractRecruitEntity s = l.soldiers[i];
                    if (s != null && s.isAlive() && !commanded.contains(s.getId())) {
                        hold(s, slot(block, block.line(), i));
                        s.isInFormation = true;
                    }
                }
            } else if (living.size() == 1) {
                hold(living.get(0), block.line());
            } else if (block.braced()) {
                // A wall: closed up, a few files wide and deep, facing the cavalry.
                FormationUtils.lineFormation(new Vec3(block.facingX(), 0, block.facingZ()), new ArrayList<>(living),
                        Vec3.atBottomCenterOf(ground(block.line())), FieldRules.WALL_FILES, FieldRules.WALL_SPACING, true);
            } else {
                FormationUtils.lineFormation(new Vec3(block.facingX(), 0, block.facingZ()), new ArrayList<>(living),
                        Vec3.atBottomCenterOf(ground(block.line())), block.files(), BattlePlan.SPACING, true);
            }
        }
        faceTheEnemy(l, living);
    }

    /** The yaw a soldier looks along to face the direction (x, z). */
    private static float yawOf(Point direction) {
        return (float) Math.toDegrees(Math.atan2(-direction.x(), direction.z()));
    }

    /**
     * Soldiers standing in their places with nobody to fight turn to face their block's enemy (the block it fights,
     * else the nearest), rather than whichever way they last walked.
     */
    private void faceTheEnemy(Live l, List<AbstractRecruitEntity> living) {
        if (l.block.charged() || passive(l.block.duty())) {
            return;
        }
        float yaw = yawOf(field.enemyDirection(l.block));
        for (AbstractRecruitEntity s : living) {
            LivingEntity target = s.getTarget();
            if ((target == null || !target.isAlive()) && s.getNavigation().isDone()) {
                s.setYRot(yaw);
                s.setYBodyRot(yaw);
                s.setYHeadRot(yaw);
                if (s.getVehicle() instanceof LivingEntity horse) {
                    horse.setYRot(yaw);
                    horse.setYBodyRot(yaw);
                    horse.setYHeadRot(yaw);
                }
            }
        }
    }

    /** Soldiers on these duties hold back from fighting. */
    private static boolean passive(Duty duty) {
        return duty == Duty.WITHDRAWING || duty == Duty.BEARER || duty == Duty.FLEEING || duty == Duty.RALLYING || duty == Duty.ROUTED;
    }

    /**
     * Where real soldiers meet real enemies (its foe's, and those of any enemy block within {@link #ENGAGE_NEAR}), only
     * a block's front ranks fight, to spare the server: the {@link #FRONT_RANKS} ranks nearest the enemy (as many as
     * its ranks are wide, or a wall's {@link FieldRules#WALL_FILES}). Each goes after the nearest enemy within
     * {@link #FRONT_ROW_REACH} of its place, breaking formation to reach them, and comes back to its place once there is
     * none. The ranks behind hold their places, passive, until the front thins and they become it, but defend
     * themselves against an enemy within {@link #SELF_DEFENCE}. The numbers leave such a fight to Recruits.
     */
    private void frontRowFights(Live l) {
        FieldBlock block = l.block;
        if (block.afloat()) {
            return;
        }
        List<AbstractRecruitEntity> living = l.living();
        living.removeIf(s -> commanded.contains(s.getId()));
        // The real enemies at hand: its foe's, and every real enemy block near it.
        FieldBlock foe = block.contactFoe();
        List<AbstractRecruitEntity> foes = new ArrayList<>();
        FieldBlock toward = foe != null && live.containsKey(foe) ? foe : null;
        double nearestBlock = Double.MAX_VALUE;
        if (!block.arm().mounted() && !block.charged() && !passive(block.duty()) && mayFight(block.side())) {
            for (Live e : live.values()) {
                if (e.block.side() == block.side()) {
                    continue;
                }
                double d = e.block.pos().distanceTo(block.pos());
                if (e.block == foe || d <= ENGAGE_NEAR) {
                    foes.addAll(e.living());
                    if (toward == null && d < nearestBlock) {
                        nearestBlock = d;
                    }
                }
            }
            if (toward == null && !foes.isEmpty()) {
                for (Live e : live.values()) {
                    if (e.block.side() != block.side() && e.block.pos().distanceTo(block.pos()) == nearestBlock) {
                        toward = e.block;
                    }
                }
            }
        }
        boolean fighting = !foes.isEmpty() && toward != null;
        if (!fighting) {
            if (l.frontRow) {
                l.frontRow = false;
                for (AbstractRecruitEntity s : living) {
                    s.holdFormation = true;
                    s.setAggroState(passive(block.duty()) ? 3 : 0);
                }
            }
            return;
        }
        l.frontRow = true;
        double dx = toward.pos().x() - block.pos().x();
        double dz = toward.pos().z() - block.pos().z();
        List<AbstractRecruitEntity> ranked = new ArrayList<>(living);
        ranked.sort(Comparator.comparingDouble(s -> {
            Vec3 place = placeOf(s);
            return -(place.x * dx + place.z * dz);
        }));
        int front = Math.min((block.braced() ? FieldRules.WALL_FILES : block.files()) * FRONT_RANKS, ranked.size());
        double reachSqr = FRONT_ROW_REACH * FRONT_ROW_REACH;
        double defenceSqr = SELF_DEFENCE * SELF_DEFENCE;
        for (int i = 0; i < ranked.size(); i++) {
            AbstractRecruitEntity s = ranked.get(i);
            if (i >= front) {
                // Behind the front: holds its place, unless an enemy comes at it.
                LivingEntity attacker = foes.stream().filter(f -> f.distanceToSqr(s) <= defenceSqr)
                        .min(Comparator.comparingDouble(f -> f.distanceToSqr(s))).orElse(null);
                if (attacker == null) {
                    attacker = nearestEnemyPlayer(block.side(), s.position(), defenceSqr, s);
                }
                s.setTarget(attacker);
                s.setAggroState(attacker == null ? 3 : 0);
                s.holdFormation = attacker == null;
                continue;
            }
            s.setAggroState(0);
            Vec3 place = placeOf(s);
            LivingEntity target = s.getTarget();
            if (target == null || !target.isAlive() || target.distanceToSqr(place) > reachSqr) {
                target = foes.stream().filter(f -> f.distanceToSqr(place) <= reachSqr)
                        .min(Comparator.comparingDouble(f -> f.distanceToSqr(s))).orElse(null);
                LivingEntity player = nearestEnemyPlayer(block.side(), place, reachSqr, s);
                if (player != null && (target == null || player.distanceToSqr(s) < target.distanceToSqr(s))) {
                    target = player;
                }
                s.setTarget(target);
            }
            s.holdFormation = target == null;
        }
    }

    /** Where a soldier is ordered to stand, or where it is if it has no place. */
    private static Vec3 placeOf(AbstractRecruitEntity soldier) {
        Vec3 place = soldier.getHoldPos();
        return place != null ? place : soldier.position();
    }

    /**
     * Spent cavalry in melee is slowed, its horses pressing on at half pace or less, so it can't ride straight through
     * the enemy: from full speed with full momentum to half with none.
     */
    private void slowSpentHorses(Live l) {
        FieldBlock block = l.block;
        double factor = block.charged() && block.inMelee() ? 0.5 + 0.5 * block.momentum() : 1;
        for (AbstractRecruitEntity rider : l.living()) {
            if (rider.getVehicle() instanceof LivingEntity horse) {
                AttributeInstance speed = horse.getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed == null) {
                    continue;
                }
                speed.removeModifier(SPENT_HORSE);
                if (factor < 1) {
                    speed.addTransientModifier(new AttributeModifier(SPENT_HORSE, factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                }
            }
        }
    }

    /**
     * Whom a real cavalry block's riders are striking this second, for its momentum: the enemy block most of those
     * within striking distance of their target are fighting, if enough of them are; else nobody.
     */
    private void reportCavalryContact(Live l) {
        Map<FieldBlock, Integer> struck = new HashMap<>();
        List<AbstractRecruitEntity> riders = l.living();
        for (AbstractRecruitEntity rider : riders) {
            LivingEntity target = rider.getTarget();
            if (target == null || !target.isAlive() || rider.distanceTo(target) > STRIKING_DISTANCE) {
                continue;
            }
            Live foe = byEntity.get(target.getId());
            if (foe == null && !target.getPassengers().isEmpty()) {
                foe = byEntity.get(target.getPassengers().get(0).getId());
            }
            if (foe != null && foe.block.side() != l.block.side()) {
                struck.merge(foe.block, 1, Integer::sum);
            }
        }
        FieldBlock foe = struck.entrySet().stream().max(Map.Entry.comparingByValue())
                .filter(e -> e.getValue() >= Math.max(2, riders.size() / 5)).map(Map.Entry::getKey).orElse(null);
        l.block.setLiveContact(foe);
    }

    @Nullable
    private Live generalOf(int side) {
        FieldBlock commander = field.army(side).commander();
        return commander == null ? null : live.get(commander);
    }

    /** The soldiers of the block's prey, if it is real and any stand; else {@code otherwise}. */
    private List<AbstractRecruitEntity> preyOf(FieldBlock block, List<AbstractRecruitEntity> otherwise) {
        Live prey = block.prey() == null ? null : live.get(block.prey());
        List<AbstractRecruitEntity> soldiers = prey == null ? List.of() : prey.living();
        return soldiers.isEmpty() ? otherwise : soldiers;
    }

    /** What a gunner fires at: a soldier, else (null target) the hull of the ship its side's guns bear on; neither, nothing. */
    private record GunMark(@Nullable LivingEntity target, @Nullable BlockPos hull, boolean drawn) {
    }

    /** The cannons' crews' last marks, by soldier entity id, kept while they still may be fired at ({@link #gunMark}). */
    private final Map<Integer, LivingEntity> cannonMarks = new HashMap<>();

    /**
     * A Medium Cannon's crew is given its mark ({@link #gunMark}) each battle second (passOnOrders); the cannon itself
     * lays and fires ({@link rafasconquest.content.MediumCannonEntity}). Its shot is roundshot until
     * captains choose. (A gate on the soldier's id here, every tenth tick, met the once-a-second orders for only one
     * gunner in ten: the rest never had a mark.)
     */
    private void aimCannon(AbstractRecruitEntity s, FieldBlock block) {
        long now = level.getGameTime();
        GunMark m = gunMark(s, block, rafasconquest.content.MediumCannonEntity.reachOf(level, s.getUUID()), cannonMarks.get(s.getId())); // its own gun's or engine's
        if (m.target() == null) {
            cannonMarks.remove(s.getId());
        } else {
            cannonMarks.put(s.getId(), m.target());
        }
        Vec3 at = m.target() != null ? m.target().position().add(0, m.target().getBbHeight() * 0.5, 0)
                : m.hull() != null ? Vec3.atCenterOf(m.hull()) : null;
        if (at != null) {
            rafasconquest.content.MediumCannonEntity.order(s.getUUID(), at, rafasconquest.content.MediumCannonEntity.Shot.ROUNDSHOT, now);
        }
        // Diagnostic, each gunner each second: what it is laid on. A distant ship is drawn only, so it has no hull to strike.
        rafasconquest.content.CannonShots.note(m.target() != null ? "aimed at: a soldier" : m.hull() == null ? "aimed at: nothing in reach"
                : m.drawn() ? "aimed at: a distant (drawn) ship" : "aimed at: a real ship's hull");
    }

    /**
     * A gunship gunner's mark, as its broadside aims ({@link FieldBattle#broadside}): a gun on the side its ship's mark
     * lies on (the ship a player sent it at, else its captain's) aims only at that ship's soldiers; one on the other side
     * fires at will, at the nearest enemy off that side, within reach. With nobody real to shoot at there, the hull of the
     * ship its side's guns bear on ({@link FieldBattle#broadsideFoe}). {@code kept}: its last target, kept while it still may be.
     */
    private GunMark gunMark(AbstractRecruitEntity s, FieldBlock block, double reach, @Nullable LivingEntity kept) {
        FieldBlock holder = field.holder(block);
        double[] ship = SableLink.shipAt(block.shipId());
        Point centre = ship == null ? holder.pos() : new Point(ship[0], ship[1]);
        double fx = ship == null ? holder.facingX() : ship[2];
        double fz = ship == null ? holder.facingZ() : ship[3];
        java.util.function.ToIntFunction<Point> sideOf = p -> (p.x() - centre.x()) * -fz + (p.z() - centre.z()) * fx >= 0 ? 1 : -1;
        if (!holder.hull().gunsBow.isEmpty() && (s.getX() - centre.x()) * fx + (s.getZ() - centre.z()) * fz > holder.hull().length / 4.0) {
            return bowMark(s, block, holder, reach, kept); // a bow gunner (a broadside's guns stand over the middle half)
        }
        int side = sideOf.applyAsInt(new Point(s.getX(), s.getZ()));
        FieldBlock mark = block.prey();
        boolean marked = mark != null && mark.side() != block.side() && mark.alive() > 0 && mark.afloat()
                && sideOf.applyAsInt(mark.pos()) == side;
        // Only those its own cannon can swing onto: a side holds 180 degrees, a gun's arc far less, and one laid at its
        // arc's edge on a foe off the bow never fires.
        List<AbstractRecruitEntity> may = (marked ? preyOf(block, List.of())
                : enemiesOf(block.side(), false).stream().filter(e -> sideOf.applyAsInt(new Point(e.getX(), e.getZ())) == side).toList())
                .stream().filter(e -> rafasconquest.content.MediumCannonEntity.bears(level, s.getUUID(),
                        e.position().add(0, e.getBbHeight() * 0.5, 0))).toList();
        LivingEntity target = kept;
        if (!(target != null && target.isAlive() && target.distanceTo(s) <= reach && may.contains(target))) {
            target = nearestTo(s, may).filter(f -> f.distanceTo(s) <= reach).orElse(null);
        }
        if (target != null) {
            return new GunMark(target, null, false);
        }
        FieldBlock foe = field.broadsideFoe(holder, field.army(1 - block.side()), side);
        double[] afloat = foe == null ? null : SableLink.shipAt(foe.shipId());
        Point hull = foe == null ? null : afloat != null ? new Point(afloat[0], afloat[1]) : foe.pos(); // a far ship: where its sprite sails
        if (hull == null || hull.distanceTo(new Point(s.getX(), s.getZ())) > reach) {
            return new GunMark(null, null, false);
        }
        double y = afloat != null && !Double.isNaN(afloat[4]) ? afloat[4] : seaLine(foe) + 1; // a far ship: at its own layer
        return new GunMark(null, BlockPos.containing(hull.x(), y, hull.z()), afloat == null);
    }

    /**
     * A bow gunner's mark, as the ship's bow guns aim ({@link FieldBattle#bowGuns}): the soldiers of the ship it is going
     * for, else any enemy, that its gun can swing onto; with nobody real there, the hull of the ship its bow guns bear on.
     */
    private GunMark bowMark(AbstractRecruitEntity s, FieldBlock block, FieldBlock holder, double reach, @Nullable LivingEntity kept) {
        List<AbstractRecruitEntity> may = preyOf(block, enemiesOf(block.side(), false)).stream()
                .filter(e -> rafasconquest.content.MediumCannonEntity.bears(level, s.getUUID(), e.position().add(0, e.getBbHeight() * 0.5, 0)))
                .toList();
        LivingEntity target = kept;
        if (!(target != null && target.isAlive() && target.distanceTo(s) <= reach && may.contains(target))) {
            target = nearestTo(s, may).filter(f -> f.distanceTo(s) <= reach).orElse(null);
        }
        if (target != null) {
            return new GunMark(target, null, false);
        }
        FieldBlock foe = field.bowFoe(holder, field.army(1 - block.side()));
        double[] afloat = foe == null ? null : SableLink.shipAt(foe.shipId());
        Point hull = foe == null ? null : afloat != null ? new Point(afloat[0], afloat[1]) : foe.pos();
        if (hull == null || hull.distanceTo(new Point(s.getX(), s.getZ())) > reach) {
            return new GunMark(null, null, false);
        }
        double y = afloat != null && !Double.isNaN(afloat[4]) ? afloat[4] : seaLine(foe) + 1; // a far ship: at its own layer
        return new GunMark(null, BlockPos.containing(hull.x(), y, hull.z()), afloat == null);
    }

    /** The real soldiers fighting against {@code side}, its archers only if {@code archersFirst} and any are real. */
    private List<AbstractRecruitEntity> enemiesOf(int side, boolean archersFirst) {
        List<AbstractRecruitEntity> all = new ArrayList<>();
        List<AbstractRecruitEntity> archers = new ArrayList<>();
        for (Live l : live.values()) {
            if (l.block.side() != side && l.block.duty() != Duty.BEARER) {
                List<AbstractRecruitEntity> living = l.living();
                all.addAll(living);
                if (l.block.arm().shoots() && l.block.duty() == Duty.SUPPORT) {
                    archers.addAll(living);
                }
            }
        }
        return archersFirst && !archers.isEmpty() ? archers : all;
    }

    /** Orders one soldier to stand at a spot (keeping it if it is already ordered close to there). */
    private void hold(AbstractRecruitEntity soldier, Point spot) {
        Vec3 at = soldier.getHoldPos();
        if (at != null && Math.hypot(at.x - spot.x(), at.z - spot.z()) < 2) {
            return;
        }
        soldier.setHoldPos(Vec3.atBottomCenterOf(ground(spot)));
        soldier.setFollowState(3);
    }

    private static void release(AbstractRecruitEntity soldier, List<AbstractRecruitEntity> prey) {
        soldier.isInFormation = false;
        soldier.holdFormation = false;
        soldier.setFollowState(0);
        nearestTo(soldier, prey).ifPresent(soldier::setTarget);
    }

    /**
     * A charged soldier with no foe goes after the nearest real enemy; with none near, it walks toward its block's
     * prey as the numbers have it, which may still be only numbers.
     */
    private void hunt(AbstractRecruitEntity soldier, List<AbstractRecruitEntity> foes, FieldBlock block) {
        LivingEntity target = soldier.getTarget();
        if (target != null && target.isAlive()) {
            return;
        }
        Optional<AbstractRecruitEntity> foe = nearestTo(soldier, foes);
        if (foe.isPresent() && foe.get().distanceTo(soldier) < HUNT_REACH) {
            soldier.setTarget(foe.get());
            soldier.getNavigation().moveTo(foe.get(), 1.0);
        } else {
            FieldBlock prey = block.prey() != null && block.prey().alive() > 0 ? block.prey() : nearestEnemyBlock(block);
            if (prey != null) {
                soldier.getNavigation().moveTo(prey.pos().x(), soldier.getY(), prey.pos().z(), 1.0);
            }
        }
    }

    @Nullable
    private FieldBlock nearestEnemyBlock(FieldBlock block) {
        FieldBlock best = null;
        double bestDistance = Double.MAX_VALUE;
        for (FieldBlock e : field.army(1 - block.side()).blocks()) {
            if (e.alive() > 0 && e.pos().distanceTo(block.pos()) < bestDistance) {
                bestDistance = e.pos().distanceTo(block.pos());
                best = e;
            }
        }
        return best;
    }

    private static Optional<AbstractRecruitEntity> nearestTo(Entity soldier, List<AbstractRecruitEntity> candidates) {
        return candidates.stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(soldier)));
    }

    /**
     * Deals the numbers' damage to a real block: whole hits to random living soldiers, real ones past their armour,
     * those still numbers in the numbers.
     */
    private void dealDamage(Live l) {
        l.damageCarry += l.block.drainLiveDamage();
        float[] health = l.block.health();
        List<Integer> standing = new ArrayList<>();
        for (int i = 0; i < health.length; i++) {
            AbstractRecruitEntity s = l.soldiers[i];
            if (s != null ? s.isAlive() : health[i] > 0) {
                standing.add(i);
            }
        }
        while (l.damageCarry >= FieldRules.HIT && !standing.isEmpty()) {
            l.damageCarry -= FieldRules.HIT;
            int pick = level.random.nextInt(standing.size());
            int i = standing.get(pick);
            AbstractRecruitEntity s = l.soldiers[i];
            boolean fell;
            if (s != null) {
                s.hurt(level.damageSources().magic(), FieldRules.HIT);
                fell = !s.isAlive();
            } else {
                l.block.hurt(i, FieldRules.HIT);
                health[i] -= FieldRules.HIT;
                fell = health[i] <= 0;
            }
            if (fell) {
                standing.remove(pick);
            }
        }
        if (standing.isEmpty()) {
            l.damageCarry = 0;
        }
    }

    /** Recruits gives cavalry their horse on their first tick; dress each horse in the army's colour once. */
    private void armourHorses(Live l) {
        for (AbstractRecruitEntity rider : l.living()) {
            if (rider.getVehicle() instanceof Horse horse && ours.add(horse.getUUID())) {
                boolean iron = l.block.duty() == Duty.GUARD || l.block.duty() == Duty.GENERAL || l.block.arm().has("barded");
                horse.getSlot(401).set(horseArmour(sides[l.block.side()], iron)); // 401: the horse's armour slot
            }
        }
    }

    // ---- ticking ----

    public static void onServerTickStart() {
        if (current != null) {
            current.tickStart = System.nanoTime();
        }
    }

    public static void onServerTickEnd() {
        RecruitsBattle battle = current;
        if (battle == null) {
            return;
        }
        long ownStart = System.nanoTime();
        if (++battle.ticks % 20 == 0) {
            battle.second();
        } else if (battle.moreToSpawn) {
            long t = System.nanoTime();
            battle.switchLive();
            battle.switchNanos += System.nanoTime() - t;
        }
        // A watched battle: its soldiers who are only numbers walk and touch as bodies, which decide who fights whom.
        long b = System.nanoTime();
        battle.field.bodiesTick();
        battle.fieldNanos += System.nanoTime() - b;
        battle.sail();
        battle.fireDueShots();
        if (battle.works != null) {
            battle.works.tick();
        }
        battle.council.tick(battle.level.getServer(), battle.level.getGameTime());
        battle.turnToListeners();
        if (battle.ticks % 2 == 0) {
            battle.driveUnits();
        }
        if (battle.ticks % 4 == 0) {
            battle.trample();
        }
        battle.fadeSome();
        battle.pitchTents();
        boolean regular = ++battle.snapshotTicks % SNAPSHOT_TICKS == 0;
        if (regular) {
            battle.holdChunks();
        }
        // Between the regular snapshots, an early one when soldiers came or went, else a client would draw a new
        // soldier and its figure both until the next.
        if (regular || battle.swapped && battle.snapshotTicks % EARLY_SNAPSHOT_TICKS == 0) {
            battle.swapped = false;
            long t = System.nanoTime();
            Map<Integer, int[]> gear = new HashMap<>();
            List<FormationSnapshot> formations = battle.snapshots(regular, gear);
            ConquestNetwork.sendBattleSnapshot(battle.level.players(), formations, gear);
            battle.noteSnapshot();
            battle.snapshotNanos += System.nanoTime() - t;
        }
        battle.ownNanos += System.nanoTime() - ownStart;
        if (battle.tickStart != 0) {
            long nanos = System.nanoTime() - battle.tickStart;
            battle.whole.add(nanos);
            battle.window.add(nanos);
        }
    }

    /** A soldier sent aboard starts this far above the sea, to drop onto the deck (the keel sits a block under it). */
    /** Onto a ship's deck from just above it: its card's deck height and a little. */
    private static int deckDrop(FieldBlock block) {
        return block.hull().deck + 2;
    }
    /** A ship that has put its soldiers ashore stays moored where it landed this long, in battle seconds, then goes. */
    private static final int MOORED_SECONDS = 30;

    /** Where and when each formation came ashore, by its id. */
    private record Landing(Point at, int second) {
    }

    private final Map<Integer, Landing> landings = new HashMap<>();
    /** The formations that have been afloat this battle, by id: ashore again, they have landed. */
    private final Set<Integer> sailed = new HashSet<>();

    /**
     * Each tick of a battle at sea, or of an amphibious assault: a ship under each formation afloat near a player (and
     * those just landed, moored a while), sailing where the numbers send it: a real formation's ship carries it, so it
     * is the ship that moves it; one still only numbers is followed by its ship. Aboard, soldiers hold a long formation on deck until grappled.
     */
    private void sail() {
        if (!field.type().fleets() && field.type() != BattleType.AMPHIBIOUS) {
            return;
        }
        List<Point> watchers = new ArrayList<>(watchPoints);
        for (ServerPlayer player : level.players()) {
            watchers.add(new Point(player.getX(), player.getZ()));
        }
        List<Afloat> afloat = new ArrayList<>();
        List<CarrierWings.Gunner> gunners = new ArrayList<>();
        List<Vec3> players = level.players().stream().map(p -> p.position()).toList();
        List<Vec3> playerShips = AirshipLink.pilotedShips();
        for (int side = 0; side < 2; side++) {
            for (FieldBlock block : field.army(side).blocks()) {
                if (block.alive() == 0 || block != field.holder(block)) {
                    continue; // one ship to a unit, sailed by the block holding it (FieldBattle.holder)
                }
                if (block.afloat()) {
                    sailed.add(block.shipId());
                    knowHull(block, side);
                } else if (sailed.contains(block.shipId()) && !landings.containsKey(block.shipId())) {
                    landings.put(block.shipId(), new Landing(block.pos(), field.seconds()));
                }
                Landing landed = landings.get(block.shipId());
                boolean moored = !block.afloat() && landed != null && field.seconds() - landed.second() < MOORED_SECONDS;
                if (!block.afloat() && !moored) {
                    continue;
                }
                if (field.type() == BattleType.AIR && block.afloat() && block.hull() != null) {
                    tellCarrier(block, side);
                    rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(block.hull().id);
                    if (card != null && SableLink.shipAt(block.shipId()) == null) { // only numbers: its fire at fighters is too
                        gunners.add(new CarrierWings.Gunner(shipRun, block.shipId(), side, card,
                                new net.minecraft.world.phys.Vec3(block.pos().x(), seaLine(block) + block.hull().deck, block.pos().z())));
                    }
                }
                double near = Double.MAX_VALUE;
                for (Point w : watchers) {
                    near = Math.min(near, w.distanceTo(block.pos()));
                }
                // A ship sailing is kept a little further out than one is built, else a formation on the line has its ship
                // taken away and built again over and over: ships blinking near the player.
                double keep = SableLink.shipBuilt(block.shipId()) ? SHIPS_KEPT_PAST : 0; // one built this very tick too
                boolean real = field.crew(block).stream().anyMatch(live::containsKey);
                // real soldiers stand on it, or step across onto it: it must be there
                boolean boarded = real || block.lashed().stream().anyMatch(o -> field.crew(o).stream().anyMatch(live::containsKey))
                        || block.hookedTo() != null && field.crew(block.hookedTo()).stream().anyMatch(live::containsKey);
                // A real ship only for a player (the user's, 2026-11-28): the one they are on or about to board, the one
                // they fly, or one they are about to ram; every other ship, near or far, is its sprite. A ship moored
                // at a landing stays real near anyone, as before.
                boolean forPlayer = moored ? near <= SHIPS_WITHIN + keep : forPlayer(block, keep, players, playerShips);
                if (!forPlayer && !boarded) {
                    if (keep > 0) { // real now: it is taken away this tick, say why (ships built and gone in 2 s, 2026-12-02)
                        logTakenAway(block, keep, moored, near, players, playerShips);
                    }
                    continue;
                }
                boarded |= forPlayer;
                Point at = moored ? landed.at() : block.pos();
                Point to = moored ? landed.at() : real ? field.makingFor(block) : block.pos();
                Set<Integer> lashed = new HashSet<>();
                block.lashed().forEach(o -> lashed.add(o.shipId()));
                Set<Integer> hooked = block.hookedTo() == null ? Set.of() : Set.of(block.hookedTo().shipId());
                byId.put(block.shipId(), block);
                FactionBanner flag = FactionBanner.of(sides[side].faction.id());
                // There, it lies as its captain wants (a real formation's), or as its numbers do (one still only numbers).
                double faceX = real ? block.settleX() : block.facingX();
                double faceZ = real ? block.settleZ() : block.facingZ();
                afloat.add(new Afloat(new SableLink.Helm(block.shipId(), side, at.x(), at.z(), to.x(), to.z(), faceX, faceZ,
                        real ? FieldBattle.shipSpeed(block) : 2 * FieldBattle.shipSpeed(block), block.hull(), lashed, hooked, flag.base(),
                        flag.layers().isEmpty() ? flag.base() : flag.layers().get(0).color(), sides[side].faction.id(), field.wind(), airKeel(block),
                        real && field.type() == BattleType.AIR && !Double.isNaN(block.shelfY()) ? seaLine() + block.aimY() - 1 : airKeel(block),
                        field.type() == BattleType.AIR && field.airStyle(side) == rafasconquest.battle.AirStyle.LINE), near - keep, boarded));
            }
        }
        if (field.type() == BattleType.AIR) {
            CarrierWings.gunners(gunners, level.getGameTime());
        }
        // Sable floats every real ship block by block (about 0.8 ms a tick each): only the nearest few are real, the rest
        // drawn by the clients in their place (DistantShips). Boarded ones always, then the nearest, a sailing one first.
        // Only the ships players need are here (forPlayer), so each is real.
        List<SableLink.Helm> helms = new ArrayList<>();
        for (Afloat a : afloat) {
            helms.add(a.helm());
        }
        for (SableLink.Ram ram : SableLink.sailBattle(level, shipRun, helms)) {
            FieldBlock rammer = byId.get(ram.rammer());
            FieldBlock struck = byId.get(ram.struck());
            if (rammer == null || struck == null) {
                continue;
            }
            field.lash(rammer, struck);
            double[] crash = SableLink.shipAt(struck.shipId());
            if (crash != null) { // the crash of the bow going in, heard across the water
                level.playSound(null, crash[0], crash[4], crash[1], Holder.direct(SoundEvent.createVariableRangeEvent(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(rafasconquest.RafasConquest.MOD_ID, "battle.ram"))),
                        SoundSource.NEUTRAL, RAM_VOLUME, 0.9F + level.random.nextFloat() * 0.2F);
            }
            for (FieldBlock aboard : field.crew(struck)) {
                thrown.put(aboard, level.getGameTime() + THROWN_TICKS); // off their spots ({@link #pin}) to be thrown
                Live hit = live.get(aboard);
                if (hit != null && (ram.knockX() != 0 || ram.knockZ() != 0)) {
                    // Rammed in the side: the blow throws them across the deck, some over the rail.
                    for (AbstractRecruitEntity s : hit.living()) {
                        s.setDeltaMovement(s.getDeltaMovement().add(ram.knockX(), RAM_LIFT, ram.knockZ()));
                        s.hurtMarked = true;
                    }
                }
            }
        }
        byId.clear();
        Set<Integer> held = new HashSet<>();
        for (Live l : live.values()) {
            if (!l.block.afloat()) {
                continue;
            }
            double[] ship = SableLink.shipAt(l.block.shipId());
            if (ship != null) {
                l.block.steered(ship[2], ship[3]); // a real formation lies as its real ship does
                if (field.type() == BattleType.AIR && ship.length > 5 && !Double.isNaN(l.block.shelfY())) {
                    field.holder(l.block).flownAt(ship[5] + 1 - seaLine()); // and flies as high (airKeel's inverse)
                    l.block.flownAt(ship[5] + 1 - seaLine());
                }
            }
            if (level.getGameTime() % DECK_TICKS == 0) {
                keepDeck(l);
            }
            climb(l);
            if (l.block.lashed().stream().anyMatch(live::containsKey)) {
                board(l);
            } else if (!over) {
                pin(l, held);
            }
        }
        unpin(held);
        throwHooks();
    }

    /**
     * A carrier {@code block} of {@code side} told to its wing (CarrierWings.deck), real or only numbers, with the enemy
     * airship nearest it, so it launches and its fighters strike wherever it is (the user's, 2026-11-26).
     */
    private void tellCarrier(FieldBlock block, int side) {
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(block.hull().id);
        if (card == null || card.kind != rafasconquest.battle.AirCard.Kind.CARRIER) {
            return;
        }
        FieldBlock foe = null;
        for (FieldBlock e : field.army(1 - side).blocks()) {
            if (e.alive() > 0 && e.afloat() && e.hull() != null && e == field.holder(e) && (foe == null || e.pos().distanceTo(block.pos()) < foe.pos().distanceTo(block.pos()))) {
                foe = e;
            }
        }
        FactionBanner flag = FactionBanner.of(sides[side].faction.id());
        net.minecraft.world.phys.Vec3 at = new net.minecraft.world.phys.Vec3(block.pos().x(), seaLine(block) + block.hull().deck, block.pos().z());
        net.minecraft.world.phys.Vec3 foeAt = foe == null ? null
                : new net.minecraft.world.phys.Vec3(foe.pos().x(), seaLine(foe) + foe.hull().deck, foe.pos().z());
        CarrierWings.deck(level, shipRun, block.shipId(), side, card, at, foeAt, foe == null ? -1 : foe.shipId(), flag.base(),
                flag.layers().isEmpty() ? flag.base() : flag.layers().get(0).color());
    }

    /** A ship's shell lands this far (blocks, and a share of the range) off the middle of the ship it is aimed at. */
    private static final double SHELL_SPREAD = 3, SHELL_SPREAD_PER_BLOCK = 0.008;
    /** A ship's shell's fall (blocks a tick, a tick) and least muzzle speed; it is fired fast enough to reach its mark flat. */
    static final double SHELL_GRAVITY = 0.05, SHELL_SPEED_LEAST = 3.6, SHELL_SPEED_PAST_REACH = 1.44; // 4 and 1.6 until the user's 10% slower, 2026-12-02
    /** A sprite is struck this much (blocks) beyond its hull's own size: its drawn place lags its real one. */
    private static final double SPRITE_SLACK = 3;
    /** The share of a big shell's damage an autocannon round deals a far ship. shortcut: a guess, tune in game. */
    private static final double AUTO_ROUND_SHARE = 0.2;

    /** Whether a ship's shot from {@code from} at {@code at} flies as a real shell: either within a player's Medium Band. */
    static boolean inBand(FieldBlock from, FieldBlock at) {
        RecruitsBattle battle = current;
        if (battle == null) {
            return false;
        }
        for (ServerPlayer p : battle.level.players()) {
            if (Math.hypot(p.getX() - from.pos().x(), p.getZ() - from.pos().z()) <= rafasconquest.MediumBand.of(p)
                    || Math.hypot(p.getX() - at.pos().x(), p.getZ() - at.pos().z()) <= rafasconquest.MediumBand.of(p)) {
                return true;
            }
        }
        return false;
    }

    /**
     * This second's ship gunfire ({@link FieldBattle#gunShots}) as real shells (the user's, 2026-11-28: the numbers are
     * what really happens): each from the firing ship's own gun nearest its mark (one still standing: a ship whose guns
     * are shot away fires no more), where its sprite is drawn, aimed by the ballistics at the ship it fires on (the real
     * one, or its sprite), scattered by the range. It flies ({@link AutoRounds#shell}) and strikes, or misses.
     */
    private void fireGunShots() {
        // Each at its own tick of the coming second: not every ship's guns on one tick (a stall, and fleets firing as one).
        for (FieldBattle.GunShot shot : field.gunShots) {
            dueShots.add(new DueShot(shot, level.getGameTime() + level.getRandom().nextInt(20)));
        }
        field.gunShots.clear();
    }

    /** A ship's shot to fire at tick {@code at}. */
    private record DueShot(FieldBattle.GunShot shot, long at) {
    }

    private final List<DueShot> dueShots = new ArrayList<>();

    /** Each tick, the ships' shots due now: each flies from its gun, aimed exactly ({@link rafasconquest.battle.RoundFlight#launch}). */
    private void fireDueShots() {
        long now = level.getGameTime();
        var random = level.getRandom();
        dueShots.removeIf(due -> {
            if (due.at() > now) {
                return false;
            }
            FieldBlock from = due.shot().from(), at = due.shot().at();
            if (from.alive() == 0 || at.alive() == 0 || from.hull() == null || at.hull() == null) {
                return true; // sunk meanwhile
            }
            Vec3 target = shipPoint(at);
            Vec3 muzzle = muzzle(from, target);
            if (muzzle == null) {
                return true; // every gun shot away
            }
            double d = muzzle.distanceTo(target), spread = SHELL_SPREAD + d * SHELL_SPREAD_PER_BLOCK;
            double speed = Math.max(SHELL_SPEED_LEAST, Math.sqrt(d * SHELL_GRAVITY) * SHELL_SPEED_PAST_REACH);
            double[] l = rafasconquest.battle.RoundFlight.launch(muzzle.x, muzzle.y, muzzle.z,
                    target.x + (random.nextDouble() * 2 - 1) * spread, target.y + (random.nextDouble() * 2 - 1) * spread / 2,
                    target.z + (random.nextDouble() * 2 - 1) * spread, speed, SHELL_GRAVITY);
            if (l == null) {
                return true; // out of its reach
            }
            rafasconquest.battle.AirCard fromCard = rafasconquest.battle.AirCard.byId(from.hull().id);
            AutoRounds.shell(level, muzzle, new Vec3(l[0], l[1], l[2]), from.shipId(), due.shot().gun().damage, (int) Math.ceil(l[3] * 1.5) + 40,
                    fromCard == null ? 1 : fromCard.heavyClass);
            rafasconquest.net.LevititeNet.GunFired boom = new rafasconquest.net.LevititeNet.GunFired((float) muzzle.x, (float) muzzle.y,
                    (float) muzzle.z, rafasconquest.battle.Calibre.MEDIUM.ordinal() | rafasconquest.net.LevititeNet.GunFired.NUMBERS);
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(muzzle) <= (double) rafasconquest.MediumBand.of(p) * rafasconquest.MediumBand.of(p)) {
                    rafasconquest.net.LevititeNet.gunFired(p, boom); // heard near, or late as a rumble
                }
            }
            return true;
        });
    }

    /**
     * Where ship {@code ship}'s shell leaves from: its gun still standing nearest {@code target}, in the world as its
     * sprite is drawn (or its real one's middle, deck high, if it is real); null with every gun it had shot away.
     */
    @Nullable
    private Vec3 muzzle(FieldBlock ship, Vec3 target) {
        double[] off = dodge(ship);
        double fx = ship.facingX(), fz = ship.facingZ(), len = Math.max(1e-9, Math.hypot(fx, fz)), keel = seaLine(ship) - 1 + off[1];
        fx /= len;
        fz /= len;
        double x = ship.pos().x() + off[0], z = ship.pos().z() + off[2];
        List<Long> guns = gunCells.getOrDefault(ship.shipId(), List.of());
        if (guns.isEmpty()) {
            return new Vec3(x, keel + ship.hull().deck + 1, z);
        }
        Vec3 best = null;
        for (long g : guns) {
            int gx = rafasconquest.battle.ShipDamage.x(g), gy = rafasconquest.battle.ShipDamage.y(g), gz = rafasconquest.battle.ShipDamage.z(g);
            // the sprite's frame turned to its heading: +z to its bow, +x to (fz, -fx)
            Vec3 at = new Vec3(x + gx * fz + gz * fx, keel + gy + 0.5, z - gx * fx + gz * fz);
            if (best == null || at.distanceToSqr(target) < best.distanceToSqr(target)) {
                best = at;
            }
        }
        return best;
    }

    /** Where ship {@code ship} is to lay a gun on: its real one's middle, or its sprite's middle as it is drawn now. */
    private Vec3 shipPoint(FieldBlock ship) {
        Vec3 real = SableLink.shipMiddle(ship.shipId());
        if (real != null) {
            return real;
        }
        double[] off = dodge(ship);
        return new Vec3(ship.pos().x() + off[0], seaLine(ship) - 1 + off[1] + ship.hull().deck / 2.0, ship.pos().z() + off[2]);
    }

    /** Where formation {@code ship}'s nearest enemy ship is now, to lay its real guns on ({@link #shipPoint}); null with none. */
    @Nullable
    static Vec3 nearestFoeShip(int ship) {
        RecruitsBattle battle = current;
        FieldBlock me = battle == null || battle.field == null ? null : battle.shipBlock(ship);
        if (me == null) {
            return null;
        }
        FieldBlock best = null;
        double nearest = Double.MAX_VALUE;
        for (FieldBlock e : battle.field.army(1 - me.side()).blocks()) {
            double d = me.pos().distanceTo(e.pos());
            if (e.alive() > 0 && e.afloat() && e.hull() != null && e == battle.field.holder(e) && d < nearest) {
                nearest = d;
                best = e;
            }
        }
        return best == null ? null : battle.shipPoint(best);
    }

    /** Each kind of hull's gun cells (packed, in its frame), by hull and how it flies ({@link #knowHull}). */
    private final Map<String, List<Long>> hullCells = new HashMap<>();
    /** Each kind of hull's toughness when whole (ShipDamage.toughness summed over its blocks), by the same key as {@link #hullCells}. */
    private final Map<String, Double> hullToughness = new HashMap<>();

    /** Each ship's guns' blocks (packed, in its frame), by its formation: its shells leave from them ({@link #muzzle}). */
    private final Map<Integer, List<Long>> gunCells = new HashMap<>();

    /**
     * The first enemy ship drawn as its sprite (not real) that a real shot passes through between {@code from} and
     * {@code to}: {where it struck, its formation's ship id}; null for none. The shot is formation {@code fromShip}'s
     * (a sprite's shell; -1 for none) or Sable body {@code shooter}'s (a real battle ship's, or a player's own ship, which
     * may strike either side); anything else passes through. The sprite is its hull's box where it is drawn, a little larger.
     */
    @Nullable
    static Object[] farShipOnPath(Vec3 from, Vec3 to, @Nullable UUID shooter, int fromShip) {
        RecruitsBattle battle = current;
        if (battle == null || battle.field == null) {
            return null;
        }
        int mine = fromShip >= 0 ? fromShip : SableLink.shipIdOf(shooter);
        FieldBlock me = mine >= 0 ? battle.shipBlock(mine) : null;
        if (me == null && (shooter == null || !AirshipLink.piloted(shooter))) {
            return null;
        }
        Vec3 way = to.subtract(from), mid = from.add(way.scale(0.5));
        // The enemy sprites near this stretch of path (this tick's, worked out once: many rounds ask), each with where
        // it is drawn off its place now.
        List<FieldBlock> near = new ArrayList<>(2);
        List<double[]> offs = new ArrayList<>(2);
        double half = way.length() / 2;
        battle.shipsNow();
        for (FieldBlock e : battle.sprites) {
            if (me != null && e.side() == me.side() || e.shipId() == mine) {
                continue;
            }
            double[] off = battle.dodge(e);
            double reach = half + e.hull().length + SPRITE_SLACK;
            double dx = e.pos().x() + off[0] - mid.x, dz = e.pos().z() + off[2] - mid.z;
            if (dx * dx + dz * dz <= reach * reach) {
                near.add(e);
                offs.add(off);
            }
        }
        // half a block a step, nearest first: struck where it meets its sprite's box
        int steps = Math.max(1, (int) Math.ceil(way.length() * 2));
        for (int i = 0; i <= steps && !near.isEmpty(); i++) {
            Vec3 p = from.add(way.scale(i / (double) steps));
            for (int k = 0; k < near.size(); k++) {
                FieldBlock e = near.get(k);
                if (battle.inSprite(e, offs.get(k), p)) {
                    return new Object[]{p, near.get(k).shipId()};
                }
            }
        }
        return null;
    }

    /**
     * Whether {@code p} lies in far ship {@code e}'s sprite: its hull's box, along its heading, from its keel to over its
     * deck, where it is drawn now: {@code off} its place (a volley dancer's dodge carries its copy: {@link FieldBattle#drawnDodge}).
     */
    private boolean inSprite(FieldBlock e, double[] off, Vec3 p) {
        double dx = p.x - e.pos().x() - off[0], dz = p.z - e.pos().z() - off[2], keel = seaLine(e) - 1 + off[1];
        double along = dx * e.facingX() + dz * e.facingZ(), across = -dx * e.facingZ() + dz * e.facingX();
        return Math.abs(along) <= e.hull().length / 2.0 + SPRITE_SLACK && Math.abs(across) <= e.hull().width / 2.0 + SPRITE_SLACK
                && p.y >= keel - SPRITE_SLACK && p.y <= keel + e.hull().deck + 2 * SPRITE_SLACK;
    }

    /** How far (blocks) beyond its hull's half length a player is about to board a ship, across; and up or down off its deck. */
    private static final double BOARD_REACH = 24, BOARD_HEIGHT = 48;
    /** How far (blocks, beyond its half length) a ship is from a player's ship about to ram it: a few seconds' closing. */
    private static final double RAM_REACH = 120;

    /**
     * Whether ship {@code block} must be real for a player: its helm is theirs, or a player stands on it or is about to
     * board it (within {@link #BOARD_REACH} of its hull), or a player's ship is about to ram it (within {@link #RAM_REACH}).
     * {@code keep}: the slack a ship already real is kept by, across and up or down, so it doesn't blink between real and
     * sprite (an Anterres dropped with its player 48 under its deck, then came back, 2026-12-02).
     */
    private boolean forPlayer(FieldBlock block, double keep, List<Vec3> players, List<Vec3> playerShips) {
        if (block.hull() == null) {
            return false;
        }
        if (SableLink.pilotedShip(block.shipId())) {
            return true;
        }
        double half = block.hull().length / 2.0, deck = seaLine(block) + block.hull().deck;
        for (Vec3 p : players) {
            if (Math.hypot(p.x - block.pos().x(), p.z - block.pos().z()) <= half + BOARD_REACH + keep && Math.abs(p.y - deck) <= BOARD_HEIGHT + keep) {
                return true;
            }
        }
        for (Vec3 s : playerShips) {
            if (s.distanceTo(new Vec3(block.pos().x(), deck, block.pos().z())) <= half + RAM_REACH + keep) {
                return true;
            }
        }
        return false;
    }

    /** Diagnostic: why real ship {@code block} is no longer wanted: the nearest player against {@link #forPlayer}'s limits, and where the real ship really is. */
    private void logTakenAway(FieldBlock block, double keep, boolean moored, double near, List<Vec3> players, List<Vec3> playerShips) {
        double half = block.hull() == null ? 0 : block.hull().length / 2.0, deck = seaLine(block) + (block.hull() == null ? 0 : block.hull().deck);
        Vec3 nearest = null;
        double across = Double.MAX_VALUE;
        for (Vec3 p : players) {
            double d = Math.hypot(p.x - block.pos().x(), p.z - block.pos().z());
            if (d < across) {
                across = d;
                nearest = p;
            }
        }
        double ram = Double.MAX_VALUE;
        for (Vec3 s : playerShips) {
            ram = Math.min(ram, s.distanceTo(new Vec3(block.pos().x(), deck, block.pos().z())));
        }
        double[] real = SableLink.shipAt(block.shipId());
        RafasConquest.LOGGER.info("[battle] took away real ship {}{}: nearest player {} across (limit {}), {} off its deck height {} (limit {}); "
                        + "nearest player ship {} (limit {}); piloted {}; real ship at {}",
                block.shipId(), moored ? " (moored: " + (int) near + " off, limit " + (int) (SHIPS_WITHIN + keep) + ")" : "",
                nearest == null ? "none" : (int) across, (int) (half + BOARD_REACH + keep),
                nearest == null ? "-" : (int) Math.abs(nearest.y - deck), (int) deck, (int) (BOARD_HEIGHT + keep),
                ram == Double.MAX_VALUE ? "none" : (int) ram, (int) (half + RAM_REACH + keep), SableLink.pilotedShip(block.shipId()),
                real == null ? "?" : (int) real[0] + " " + (int) real[1] + ", deck " + (int) real[4]);
    }

    /**
     * Ship {@code block}'s gun cells, once: where its shells leave from, in its hull as its far copy is drawn (an
     * airship's as {@link SableLink#farAirship} lays it, a sea ship's its battle hull).
     */
    private void knowHull(FieldBlock block, int side) {
        if (block.hull() == null || gunCells.containsKey(block.shipId())) {
            return;
        }
        boolean air = field.type() == BattleType.AIR && rafasconquest.battle.AirCard.byId(block.hull().id) != null;
        boolean riding = air && rafasconquest.style.AirBalloons.of(sides[side].faction.id()) == rafasconquest.style.AirBalloons.Style.RIDING;
        // one of a kind (hull, riding or not) worked out once: a fleet's ships are many of a few kinds, all known at the start
        String key = block.hull().id + (air ? riding ? "/riding" : "/air" : "/sea");
        List<Long> cells = hullCells.computeIfAbsent(key, k -> {
            List<rafasconquest.style.ShipHulls.Part> parts = air
                    // no parked fighters: they come and go, and are no part of its hull; colours change no block's place
                    ? SableLink.farAirship(block.hull(), 0, 0, riding, 0)
                    : rafasconquest.style.ShipHulls.battle(block.hull(), net.minecraft.world.item.DyeColor.WHITE, net.minecraft.world.item.DyeColor.WHITE);
            List<Long> guns = new ArrayList<>();
            double toughness = 0;
            for (rafasconquest.style.ShipHulls.Part p : parts) {
                toughness += rafasconquest.battle.ShipDamage.toughness(p.state().getBlock().getExplosionResistance());
                long c = rafasconquest.battle.ShipDamage.pack(p.x(), p.y(), p.z());
                if (rafasconquest.style.ShipHulls.gunOf(p.state()) != null
                        || net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.state().getBlock()).getPath().contains("cannon")) {
                    guns.add(c); // its own guns and Big Cannons: its shells leave from them
                }
            }
            hullToughness.put(k, toughness);
            return List.copyOf(guns);
        });
        gunCells.put(block.shipId(), cells);
        field.knowHull(block.shipId(), hullToughness.getOrDefault(key, 0.0));
    }

    /** The standing block that sails formation {@code ship}'s ship, or null. */
    @Nullable
    private FieldBlock shipBlock(int ship) {
        shipsNow();
        return shipBlocks.get(ship);
    }

    /**
     * This tick's ships, worked out once (every round, shell and shot asks, many a tick): each standing ship's sailing
     * block by its formation, where each afloat one is drawn off its place ({@link FieldBattle#drawnDodge}), and those
     * drawn as sprites (not real).
     */
    private long shipsAt = Long.MIN_VALUE;
    private final Map<Integer, FieldBlock> shipBlocks = new HashMap<>();
    private final Map<Integer, double[]> dodges = new HashMap<>();
    private final List<FieldBlock> sprites = new ArrayList<>();

    private void shipsNow() {
        long now = level.getGameTime();
        if (shipsAt == now) {
            return;
        }
        shipsAt = now;
        shipBlocks.clear();
        dodges.clear();
        sprites.clear();
        for (int side = 0; side < 2; side++) {
            for (FieldBlock b : field.army(side).blocks()) {
                if (b.alive() == 0 || b != field.holder(b)) {
                    continue;
                }
                shipBlocks.putIfAbsent(b.shipId(), b);
                if (b.afloat() && b.hull() != null) {
                    // Drawn off its place by its glide (clients draw it a snapshot behind) and its dodge, both as clients work them.
                    double[] off = field.drawnDodge(b, now), at = glided(b, now);
                    dodges.put(b.shipId(), new double[]{at[0] - b.pos().x() + off[0], off[1], at[1] - b.pos().z() + off[2]});
                    if (SableLink.shipAt(b.shipId()) == null) {
                        sprites.add(b);
                    }
                }
            }
        }
    }

    /**
     * Each ship's glide as clients draw it ({@code client.DistantArmies}): from where it was drawn when the last snapshot
     * was sent to the place that snapshot gave, over {@link #GLIDE_TICKS}: {from x, from z, to x, to z}, by formation.
     */
    private Map<Integer, double[]> glides = new HashMap<>();
    private long glideAt;
    private static final double GLIDE_TICKS = 20;

    /** Where clients draw ship {@code b} now, {x, z}, gliding a snapshot behind its place (its place with none sent yet). */
    private double[] glided(FieldBlock b, long now) {
        double[] g = glides.get(b.shipId());
        if (g == null) {
            return new double[]{b.pos().x(), b.pos().z()};
        }
        double t = Math.clamp((now - glideAt) / GLIDE_TICKS, 0, 1);
        return new double[]{g[0] + (g[2] - g[0]) * t, g[1] + (g[3] - g[1]) * t};
    }

    /** A snapshot was sent: each ship glides on, as clients now draw it, from where it is drawn to the place just sent. */
    private void noteSnapshot() {
        long now = level.getGameTime();
        Map<Integer, double[]> next = new HashMap<>();
        for (int side = 0; side < 2; side++) {
            for (FieldBlock b : field.army(side).blocks()) {
                if (b.alive() > 0 && b.afloat() && b.hull() != null && b == field.holder(b)) {
                    double[] at = glided(b, now);
                    next.put(b.shipId(), new double[]{at[0], at[1], b.pos().x(), b.pos().z()});
                }
            }
        }
        glides = next;
        glideAt = now;
        shipsAt = Long.MIN_VALUE; // this tick's places again, from the new glide
    }

    /**
     * Where ship {@code b} is drawn off its place this tick, {x, y, z}: its glide's lag (clients draw it a snapshot
     * behind) and a volley dancer's dodge; none for one not afloat. Shots strike, leave and aim where it is seen.
     */
    private double[] dodge(FieldBlock b) {
        shipsNow();
        double[] off = dodges.get(b.shipId());
        return off != null ? off : new double[3];
    }

    /**
     * A real shot (formation {@code fromShip}'s shell, else Sable body {@code shooter}'s) struck ship {@code ship}'s sprite
     * ({@link #farShipOnPath}) at {@code at}: its hull carved there, and {@code damage} to its crew (negative: as its
     * shooter's own guns' average, else the struck ship's; an autocannon round's a share of that). {@code heavyClass}
     * (1 with none, an autocannon round's) widens a big shell's carve as its real blast would (ShipBlasts.explode's REACH
     * scales with its power the same way), so a far ship takes the same hole a real one would (the user's, 2026-11-30).
     */
    static void strikeFar(int ship, @Nullable UUID shooter, int fromShip, double damage, boolean auto, int heavyClass, Vec3 at) {
        RecruitsBattle battle = current;
        if (battle == null || battle.field == null) {
            return;
        }
        FieldBlock me = battle.shipBlock(fromShip >= 0 ? fromShip : SableLink.shipIdOf(shooter)), target = battle.shipBlock(ship);
        if (target == null) {
            return;
        }
        if (damage < 0) {
            FieldBlock guns = me != null && me.hull() != null ? me : target;
            double sum = 0;
            int n = 0;
            for (List<String> ids : List.of(guns.hull().gunsRight, guns.hull().gunsLeft, guns.hull().gunsBow)) {
                for (String id : ids) {
                    rafasconquest.battle.Machine m = rafasconquest.battle.Machine.byId(id);
                    if (m != null) {
                        sum += m.damage;
                        n++;
                    }
                }
            }
            damage = n == 0 ? 0 : sum / n * (auto ? AUTO_ROUND_SHARE : 1);
        }
        if (damage > 0) {
            battle.field.shellHit(me, target, damage);
        }
        // shortcut: a sprite hit's hull loss is a set guess at what the real blast would break; calibrate in game
        battle.field.hullHit(ship, auto ? SPRITE_ROUND_HULL : SPRITE_SHELL_HULL * Math.max(1, heavyClass));
    }

    /** Hull toughness a big shell through a sprite takes (about a real SHELL_POWER blast's broken planks and iron). */
    static final double SPRITE_SHELL_HULL = 30;
    /** Hull toughness an autocannon round through a sprite takes. */
    static final double SPRITE_ROUND_HULL = 3;

    /** A real blast broke {@code toughness} worth of Sable body {@code body}'s blocks: its battle ship's hull loses as much. */
    static void realHullHit(UUID body, double toughness) {
        RecruitsBattle battle = current;
        int ship = SableLink.shipIdOf(body);
        if (battle != null && battle.field != null && ship >= 0) {
            battle.field.hullHit(ship, toughness);
        }
    }

    /** A fighter's burst of {@code damage} on ship {@code ship} while it is only numbers (a real one takes the real rounds). */
    static void fighterStrike(int ship, double damage) {
        RecruitsBattle battle = current;
        if (battle == null || battle.field == null || ship < 0 || SableLink.shipAt(ship) != null) {
            return;
        }
        for (int side = 0; side < 2; side++) {
            for (FieldBlock b : battle.field.army(side).blocks()) {
                if (b.shipId() == ship && b.alive() > 0 && b == battle.field.holder(b)) {
                    battle.field.airStrike(b, damage);
                    return;
                }
            }
        }
    }

    /** Soldiers riding their ship on their deck spots ({@link #pin}), by entity id. */
    private final Map<Integer, AbstractRecruitEntity> pinned = new HashMap<>();
    /** Formations thrown by a ram, until the tick they may be pinned again. */
    private final Map<FieldBlock, Long> thrown = new HashMap<>();
    private static final int THROWN_TICKS = 40;
    /** How near (blocks) a free soldier walks to their deck spot before it takes them up again. */
    private static final double PIN_REACH = 2.0;

    /**
     * A formation holding its deck rides its ship as part of it: each soldier is put on their own deck spot every tick,
     * as the ship lies (turning, rolling and pitching with it), with no walking or colliding. Colliding every soldier with
     * every ship was a fifth of a large sea battle's slow ticks (Sable's), and the formation turned raggedly as each
     * bumped and caught up. In the water, climbing, thrown by a ram or under a player's command a soldier moves freely;
     * back near their spot, they are taken up again.
     */
    private void pin(Live l, Set<Integer> held) {
        if (thrown.getOrDefault(l.block, 0L) > level.getGameTime()) {
            return;
        }
        for (int i = 0; i < l.soldiers.length; i++) {
            AbstractRecruitEntity s = l.soldiers[i];
            if (s == null || !s.isAlive() || commanded.contains(s.getId()) || climbing.containsKey(s.getId()) || s.isInWater()) {
                continue;
            }
            // The spot keepDeck sends them to: a gunship gunner's is their post, which may stand above or below the deck.
            Point spot = shipSpot(l.block, i);
            double[] at = SableLink.onDeck(l.block.shipId(), spot.x(), spot.z());
            if (at == null) {
                return;
            }
            rafasconquest.core.SeaLanes.Size.Post post = post(l.block, i);
            if (post != null) {
                // onDeck is feet on the deck; a sea post's marker stands one over it, while an airship's post is its mount's
                // height less two (ShipHulls.airPosts, as deckY reads it): its crew's feet are level with the mount.
                at[1] += post.y() - l.block.hull().deck + (field.type() == BattleType.AIR ? 1 : -1);
            }
            if (!pinned.containsKey(s.getId()) && (Math.hypot(s.getX() - at[0], s.getZ() - at[2]) > PIN_REACH
                    || Math.abs(s.getY() - at[1]) > PIN_REACH)) {
                continue;
            }
            s.noPhysics = true;
            s.setDeltaMovement(Vec3.ZERO);
            // Over land not loaded yet (or loading) both would wait for it on the server thread (Spark tcu9VTsz15: 2.6 s):
            // a pinned soldier is held where they are till it's in. Clear above the land nothing waits (Airborne).
            boolean loaded = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(at[0]), SectionPos.blockToSectionCoord(at[2])) != null;
            if (!loaded && !Airborne.above(level, at[0], at[1], at[2])) {
                if (pinned.containsKey(s.getId())) {
                    held.add(s.getId());
                }
                continue;
            }
            s.setPos(at[0], at[1], at[2]);
            if (loaded) { // setOnGround looks for the block under them, and waits on a chunk still loading (Spark MwgaSpalwC: 11%)
                s.setOnGround(true);
            }
            s.fallDistance = 0;
            pinned.put(s.getId(), s);
            held.add(s.getId());
        }
    }

    /** Lets go of every pinned soldier not in {@code held}: they walk, fall and collide again. */
    private void unpin(Set<Integer> held) {
        pinned.entrySet().removeIf(e -> {
            if (held.contains(e.getKey())) {
                return false;
            }
            e.getValue().noPhysics = false;
            return true;
        });
    }

    /** Each boarding ship's grapple hooks, by its ship's id, while its lines are out. */
    private final Map<Integer, List<rafasconquest.content.GrappleHook>> hooks = new HashMap<>();
    /** How many of a boarding ship's crew throw a hook. */
    private static final int THROWERS = 6;

    /**
     * A real ship whose captain has its crew grapple an enemy's real ship ({@link FieldBlock#hookedTo}): the soldiers
     * aboard nearest the enemy throw grapple hooks onto its rail, each where it lies abreast of them, once; the lines
     * stay out while they haul and once the ships are grappled, and come in when the ship lets go.
     */
    private void throwHooks() {
        Set<Integer> out = new HashSet<>();
        for (int side = 0; side < 2; side++) {
            for (FieldBlock block : field.army(side).blocks()) {
                FieldBlock target = block.hookedTo();
                if (block.alive() == 0 || block != field.holder(block) || target == null) {
                    continue;
                }
                double[] theirs = SableLink.shipAt(target.shipId());
                if (theirs == null || SableLink.shipAt(block.shipId()) == null) {
                    continue;
                }
                List<AbstractRecruitEntity> crew = new ArrayList<>();
                for (FieldBlock aboard : field.crew(block)) {
                    Live l = live.get(aboard);
                    if (l != null) {
                        crew.addAll(l.living());
                    }
                }
                if (crew.isEmpty()) {
                    continue;
                }
                out.add(block.shipId());
                List<rafasconquest.content.GrappleHook> thrown = hooks.computeIfAbsent(block.shipId(), k -> new ArrayList<>());
                thrown.removeIf(Entity::isRemoved);
                if (!thrown.isEmpty()) {
                    continue; // thrown already: the lines are out
                }
                crew.sort(Comparator.comparingDouble(s -> Math.hypot(s.getX() - theirs[0], s.getZ() - theirs[1])));
                double reach = target.hull().length / 2.0 - 3;
                double rail = target.hull().width / 2.0 - 1;
                for (AbstractRecruitEntity s : crew.subList(0, Math.min(THROWERS, crew.size()))) {
                    // Onto the rail facing them, abreast of where they stand.
                    double ox = s.getX() - theirs[0];
                    double oz = s.getZ() - theirs[1];
                    double along = Math.max(-reach, Math.min(reach, ox * theirs[2] + oz * theirs[3]));
                    double across = (-ox * theirs[3] + oz * theirs[2]) >= 0 ? rail : -rail;
                    rafasconquest.content.GrappleHook hook = new rafasconquest.content.GrappleHook(level, s, target.shipId(), along, across);
                    level.addFreshEntity(hook);
                    s.swing(net.minecraft.world.InteractionHand.MAIN_HAND); // the throw
                    thrown.add(hook);
                }
            }
        }
        for (Iterator<Map.Entry<Integer, List<rafasconquest.content.GrappleHook>>> it = hooks.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, List<rafasconquest.content.GrappleHook>> e = it.next();
            if (!out.contains(e.getKey())) {
                e.getValue().forEach(Entity::discard); // let go: the lines come in
                it.remove();
            }
        }
    }

    /** Formations by id, while sail() matches rams to them. */
    private final Map<Integer, FieldBlock> byId = new HashMap<>();
    /** A deck's formation is set again this often, in ticks, as its ship moves under it. */
    private static final int DECK_TICKS = 5;
    /** Rammed in the side, soldiers are thrown up this much (blocks a tick) as well as across. */
    private static final double RAM_LIFT = 0.3;
    /** A soldier in the water this long, in ticks, climbs back aboard its own ship. */
    private static final int CLIMB_TICKS = 60;
    /** Since when each soldier has been in the water, by entity id. */
    private final Map<Integer, Long> overboard = new HashMap<>();

    /**
     * Soldier i's place on its unit's ship's deck, in its block's section ({@link FieldBattle#deckSpot}). Where its ship
     * isn't sailing yet, about the ship's place (the formation's) facing its way.
     */
    private Point deckSpot(FieldBlock block, int i) {
        double[] ship = SableLink.shipAt(block.shipId());
        Point centre = ship == null ? block.pos() : new Point(ship[0], ship[1]);
        double dirX = ship == null ? block.facingX() : ship[2];
        double dirZ = ship == null ? block.facingZ() : ship[3];
        Point spot = shipSpot(block, i);
        return BattlePlan.place(centre, dirX, dirZ, spot.x(), spot.z());
    }

    /** Soldier i's deck spot in its ship's frame, {right, back} of its middle: a gunship gunner's post, else its section's. */
    private Point shipSpot(FieldBlock block, int i) {
        rafasconquest.core.SeaLanes.Size.Post post = post(block, i);
        // A hull's right (seen from astern) is its -x, and astern its -z.
        return post != null ? new Point(-post.x(), -post.z()) : field.deckSpot(block, i);
    }

    /**
     * Soldier i's post on its ship (its hull's Character Markers, in its unit's crew order, block by block): a gunship's
     * gunners, a Cannon Galley's bow gunners, a Fighting Tower Galley's tower archers. Null past the last post: on a
     * gunship they stay below decks ({@link #makeReal} doesn't spawn them), on any other ship they stand on its deck.
     */
    @org.jetbrains.annotations.Nullable
    private static rafasconquest.core.SeaLanes.Size.Post post(FieldBlock block, int i) {
        if (block.ship() == null) {
            return null;
        }
        List<rafasconquest.core.SeaLanes.Size.Post> posts = block.hull().posts;
        int n = block.berth() * BattlePlan.SOLDIERS_PER_FORMATION + i;
        return n < posts.size() ? posts.get(n) : null;
    }

    /** The height soldier i is put aboard at: their post's, else just above the deck. */
    private double deckY(FieldBlock block, int i) {
        rafasconquest.core.SeaLanes.Size.Post post = post(block, i);
        // An airship's crew came aboard with their heads in its deck: put on two higher (the user's, 2026-11-25).
        return seaLine(block) + (post != null ? post.y() + 1 : deckDrop(block)) + (field.type() == BattleType.AIR ? 2 : 0);
    }

    /**
     * Keeps a formation aboard its ship: not boarding, they stand in their section of the deck ({@link #deckSpot}), set
     * again as the ship moves; anyone who has been in the water a while climbs back aboard.
     */
    private void keepDeck(Live l) {
        double[] ship = SableLink.shipAt(l.block.shipId());
        if (ship == null) {
            return;
        }
        long now = level.getGameTime();
        boolean boarding = l.block.lashed().stream().anyMatch(live::containsKey);
        for (int i = 0; i < l.soldiers.length; i++) {
            AbstractRecruitEntity s = l.soldiers[i];
            if (s == null || !s.isAlive() || commanded.contains(s.getId()) || BigGuns.crewman(s.getUUID())) {
                continue; // a gun's crew are held at its posts by BigGuns (a turret's turn with it)
            }
            Point spot = deckSpot(l.block, i);
            if (field.type() == BattleType.AIR && s.getY() < deckY(l.block, i) - FELL_OFF) {
                s.teleportTo(spot.x(), deckY(l.block, i), spot.z()); // off an airship's side: back on deck, as a sea crew climbs back
                s.resetFallDistance();
            } else if (!s.isInWater()) {
                overboard.remove(s.getId());
            } else if (now - overboard.computeIfAbsent(s.getId(), k -> now) >= CLIMB_TICKS && !climbing.containsKey(s.getId())) {
                if (seenReal(s)) {
                    climbing.put(s.getId(), now); // swims to its ship's side and climbs it ({@link #climb})
                } else {
                    s.teleportTo(spot.x(), deckY(l.block, i), spot.z()); // a sprite to everyone: no climb to see
                    overboard.remove(s.getId());
                }
            }
            if (!boarding) {
                // Each to their own place on deck, the same one they were put aboard at. (Recruits' lineFormation spaces
                // ranks 1.75 times wider than files, which ran the column off the stern.)
                s.setHoldPos(new Vec3(spot.x(), s.getY(), spot.z()));
                s.setFollowState(3);
                s.isInFormation = true;
                s.holdFormation = true;
            }
        }
    }

    /** A soldier this far under their airship's deck has gone over its side. */
    private static final double FELL_OFF = 6;

    /** Soldiers climbing back aboard their own ship, by entity id, with the tick they started. */
    private final Map<Integer, Long> climbing = new HashMap<>();
    /** A climber still not aboard after this many ticks is put on deck. */
    private static final int CLIMB_GIVE_UP = 400;
    /** How fast a climber goes up the hull, blocks a tick (a ladder's pace is 0.2). */
    private static final double CLIMB_SPEED = 0.2;

    // shortcut: a player within the soldier's tracking range sees it real; the client's handover can be nearer (DH fade), upgrade if teleports show.
    private boolean seenReal(AbstractRecruitEntity s) {
        double range = s.getType().clientTrackingRange() * 16.0;
        return level.getNearestPlayer(s, range) != null;
    }

    /**
     * Every tick, a soldier who went overboard ({@link #keepDeck}) swims to the nearest side of its own ship and climbs
     * up it onto the deck; aboard (out of the water, on its feet) it is done.
     */
    private void climb(Live l) {
        double[] ship = SableLink.shipAt(l.block.shipId());
        long now = level.getGameTime();
        for (int i = 0; i < l.soldiers.length; i++) {
            AbstractRecruitEntity s = l.soldiers[i];
            Long since = s == null ? null : climbing.get(s.getId());
            if (since == null) {
                continue;
            }
            if (!s.isAlive() || ship == null || now - since > CLIMB_GIVE_UP) {
                if (s.isAlive()) {
                    Point spot = deckSpot(l.block, i);
                    s.teleportTo(spot.x(), deckY(l.block, i), spot.z());
                }
                climbing.remove(s.getId());
                overboard.remove(s.getId());
                continue;
            }
            if (!s.isInWater() && s.onGround() && s.getY() > level.getSeaLevel() + 1) {
                climbing.remove(s.getId()); // aboard
                overboard.remove(s.getId());
                continue;
            }
            // In the ship's frame: along its heading, and across to its left.
            rafasconquest.core.SeaLanes.Size hull = field.holder(l.block).hull();
            double ox = s.getX() - ship[0];
            double oz = s.getZ() - ship[1];
            double along = Math.max(-(hull.length / 2.0 - 1), Math.min(hull.length / 2.0 - 1, ox * ship[2] + oz * ship[3]));
            double across = (-ox * ship[3] + oz * ship[2]) >= 0 ? hull.width / 2.0 : -hull.width / 2.0;
            double railX = ship[0] + along * ship[2] - across * ship[3];
            double railZ = ship[1] + along * ship[3] + across * ship[2];
            double inX = (ship[0] + along * ship[2]) - railX;
            double inZ = (ship[1] + along * ship[3]) - railZ;
            double in = Math.hypot(inX, inZ);
            if (Math.hypot(s.getX() - railX, s.getZ() - railZ) > 1.5 && !s.horizontalCollision) {
                s.getMoveControl().setWantedPosition(railX, s.getY(), railZ, 1.0); // swim to the side
                continue;
            }
            // At the side: up the hull, pressed against it, and over the rail onto the deck.
            s.setDeltaMovement(inX / in * 0.1, CLIMB_SPEED, inZ / in * 0.1);
            s.hurtMarked = true;
        }
    }

    /**
     * Boarding: each soldier of a grappled ship who has someone to fight walks straight at them, over the rails and
     * across onto the enemy's deck. Every tick, since ships' decks aren't the world's blocks and paths can't be found
     * over them.
     */
    private void board(Live l) {
        for (AbstractRecruitEntity s : l.living()) {
            LivingEntity target = s.getTarget();
            if (commanded.contains(s.getId()) || climbing.containsKey(s.getId()) || target == null || !target.isAlive() || s.distanceTo(target) < 1.5) {
                continue;
            }
            s.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), 1.1);
            if (s.horizontalCollision && s.onGround()) {
                s.getJumpControl().jump(); // the rail
            }
        }
    }

    /**
     * One second: real soldiers report in, the numeric battle runs its second (orders, blocks that are only numbers
     * move, fights with them are worked out), the orders and damage are passed on to real soldiers, and blocks switch
     * between real and numbers as players move.
     */
    private void second() {
        clock++;
        if (works != null) {
            siegeWorks();
        }
        switch (phase) {
            case DEPLOYMENT -> {
                deployment();
                return;
            }
            case PULLBACK, NIGHT -> {
                night();
                return;
            }
            case PURSUIT, AFTERMATH -> {
                aftermath();
                return;
            }
            case DONE -> {
                for (Live l : new ArrayList<>(live.values())) {
                    readBack(l);
                    passOnOrders(l);
                }
                switchLive();
                return;
            }
            default -> {
            }
        }
        for (Live l : new ArrayList<>(live.values())) {
            readBack(l);
        }
        if (!over) {
            measure();
        }
        for (Live l : live.values()) {
            if (l.block.arm().mounted()) {
                reportCavalryContact(l);
            }
        }
        long t = System.nanoTime();
        field.ticks = level.getGameTime(); // the clock far dodges are worked by, the clients' own (Temperament.dodge)
        field.second();
        fieldNanos += System.nanoTime() - t;
        fireGunShots();
        sendVolleys();
        sendChargeHits();
        for (FieldBattle.Order order : field.takeCalls()) {
            soundHorn(order.side(), switch (order.call()) {
                case CAVALRY_RECALL, BAIT -> HornCall.RETREATING;
                case WALL -> HornCall.MOVING;
                default -> HornCall.ATTACKING;
            });
            if (order.call() == FieldBattle.Call.ADVANCE) {
                announce(order.side(), say("orders.charge"));
            }
        }
        for (FieldBlock lost : field.takeSunk()) {
            // Where it went down, to every player here: a captain locked on it hears "kill confirmed" (client.CaptainMode).
            Vec3 at = shipPoint(lost);
            for (ServerPlayer p : level.players()) {
                rafasconquest.net.LevititeNet.shipLost(p, new rafasconquest.net.LevititeNet.ShipLost((float) at.x, (float) at.y, (float) at.z));
            }
        }
        for (FieldBattle.Event event : field.takeEvents()) {
            Side side = sides[event.side()];
            // The order itself in the nation's colour, so it stands out from the reports.
            String who = say("report", "seconds", field.seconds(), "nation", side.faction.name(), "title", chief(), "general", side.general.name());
            TextColor color = color(event.side());
            broadcast(who + event.text(), Component.literal(who).append(Component.literal(event.text()).withStyle(style -> style.withColor(color))));
        }
        for (Live l : new ArrayList<>(live.values())) {
            dealDamage(l);
            passOnOrders(l);
            frontRowFights(l);
            raiseShields(l);
            if (l.block.arm().mounted()) {
                armourHorses(l);
                slowSpentHorses(l);
            }
        }
        supportOrders();
        updateEnlisted();
        t = System.nanoTime();
        switchLive();
        switchNanos += System.nanoTime() - t;
        if (!over) {
            announce();
            if (field.seconds() % REPORT_SECONDS == 0) {
                report();
            }
            if (field.over()) {
                end();
            } else if (field.type() != BattleType.AIR && evening() && clock - phaseSince >= MIN_BATTLE_SECONDS) { // airships fight on through the night (the user's, 2026-11-26)
                beginPullback();
            }
        }
    }

    /** A siege's strategems and gates in the world, for this second ({@link SiegeWorks}). */
    private void siegeWorks() {
        List<List<AbstractRecruitEntity>> bySide = List.of(new ArrayList<>(), new ArrayList<>());
        for (Live l : live.values()) {
            bySide.get(l.block.side()).addAll(l.living());
        }
        works.second(b -> {
            Live l = live.get(b);
            return l == null ? List.of() : l.living();
        }, bySide.get(0), bySide.get(1));
    }

    /**
     * Before the fighting: blocks near players become real and stand where they are placed, and nothing else
     * happens (no orders, no fighting) until the battle is started.
     */
    private void prepare() {
        for (Live l : new ArrayList<>(live.values())) {
            readBack(l);
            passOnOrders(l);
        }
        switchLive();
    }

    /**
     * {@code /pve debug battle ground}: for up to 10 blocks drawn from the numbers on ground the server hasn't loaded,
     * to the log: the height last sent, the cached generator reading for its chunk, the survey's, and the generator's
     * own at the spot (ocean floor and surface).
     */
    public static String debugGround() {
        RecruitsBattle battle = current;
        if (battle == null) {
            return "No battle";
        }
        ServerLevel level = battle.level;
        var generator = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        int shown = 0;
        for (int side = 0; side < 2 && shown < 10; side++) {
            for (FieldBlock block : battle.field.army(side).blocks()) {
                Point p = block.pos();
                int bx = Mth.floor(p.x());
                int bz = Mth.floor(p.z());
                if (block.alive() == 0 || block.afloat() || battle.live.containsKey(block) || level.hasChunk(bx >> 4, bz >> 4)) {
                    continue;
                }
                RafasConquest.LOGGER.info("[ground] block {} at {}, {}: sent {}, cached {}, surveyed {}, generator floor {} surface {}",
                        block.id(), bx, bz, battle.lastGround.get(block.id()), battle.groundCache.get(ChunkPos.asLong(bx >> 4, bz >> 4)),
                        battle.terrain == null ? null : battle.terrain.surveyed(p.x(), p.z()),
                        generator.getBaseHeight(bx, bz, Heightmap.Types.OCEAN_FLOOR_WG, level, random),
                        generator.getBaseHeight(bx, bz, Heightmap.Types.WORLD_SURFACE_WG, level, random));
                if (++shown == 10) {
                    break;
                }
            }
        }
        return shown + " far blocks' heights logged as [ground]";
    }

    /** Starts the fighting of the battle being prepared. */
    public static String startFighting() {
        RecruitsBattle battle = current;
        if (battle == null) {
            return "No battle to start";
        }
        if (battle.started) {
            return "The battle has already begun";
        }
        battle.enlist(); // anyone who joined a side since
        battle.field.formed();
        battle.hideDeploymentBars();
        for (Enlisted e : battle.enlisted.values()) {
            e.marching = false;
            battle.removeMessenger(e);
        }
        battle.started = true;
        battle.clearTimes();
        battle.dismissCouncil();
        battle.setPhase(Phase.BATTLE);
        battle.broadcast(say("begins_day", "day", battle.day));
        return "The battle begins";
    }

    // ---- for the battle map (dev/BattleMap) ----

    @Nullable
    public static RecruitsBattle current() {
        return current;
    }

    public FieldBattle field() {
        return field;
    }

    public boolean started() {
        return started;
    }

    public boolean isOver() {
        return over;
    }

    public String factionName(int side) {
        return sides[side].faction.name();
    }

    /** The side's uniform colour, as RGB. */
    public int uniform(int side) {
        return sides[side].uniform;
    }

    public GameCharacter general(int side) {
        return sides[side].general;
    }

    /** The latest lines told to everyone, oldest first. */
    public List<String> recentLines() {
        return List.copyOf(lines);
    }

    /** A side's named groups of blocks, by block id. */
    public Map<String, List<Integer>> groups(int side) {
        return groups.get(side);
    }

    // ---- enlisted players ----

    /**
     * At the start, each player on one of the battle's teams (by /team join) is enlisted with that side: they are put
     * in the front block nearest the middle of the line (the first to charge), teleported to its front, and given the
     * soldiers of their block and the blocks beside it to command, as many as their rank leads (officers command
     * theirs from the strategy view), following them.
     */
    private void enlist() {
        Set<FieldBlock> taken = new HashSet<>();
        Ranks ranks = Ranks.get(level.getServer());
        for (ServerPlayer player : level.players()) {
            if (player.getTeam() == null) {
                continue;
            }
            for (int side = 0; side < 2; side++) {
                if (!player.getTeam().getName().equals(sides[side].team.getName())) {
                    continue;
                }
                if (enlisted.containsKey(player.getUUID())) {
                    continue; // enlisted already, for the day
                }
                rafasconquest.peerage.CityManager.muster(player); // out of the city manager first, back as they were
                FieldArmy army = field.army(side);
                Job job = ranks.job(player.getUUID());
                BattleRole role = dayRoles.containsKey(player.getUUID()) ? dayRoles.get(player.getUUID()).role()
                        : ranks.role(player.getUUID());
                List<FieldBlock> front = unitPool(army, role, taken);
                if (front.isEmpty()) {
                    continue;
                }
                FieldBlock home = front.get(0);
                Rank rank = ranks.of(player.getUUID());
                int leads = rank.leads();
                List<FieldBlock> blocks = new ArrayList<>(List.of(home));
                boolean afloat = home.afloat();
                if (afloat && rank.officer()) {
                    // At sea an officer commands whole ships, nearest first, by rank: Major 1, Colonel 3, Marshal 9, Grand Marshal 27.
                    blocks = new ArrayList<>(field.crew(home));
                    List<FieldBlock> others = allArms(army, taken, home).stream()
                            .filter(b -> b.shipId() != home.shipId() && b == field.holder(b)).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
                    others.sort(Comparator.comparingDouble(b -> b.pos().distanceTo(home.pos())));
                    int ships = (int) Math.pow(3, rank.number() - 5);
                    for (int i = 0; i < others.size() && i + 1 < ships; i++) {
                        blocks.addAll(field.crew(others.get(i)));
                    }
                } else if (!afloat) {
                    List<FieldBlock> beside = rank.officer() ? allArms(army, taken, home) : new ArrayList<>(front.subList(1, front.size()));
                    beside.sort(Comparator.comparingDouble(b -> b.pos().distanceTo(home.pos())));
                    for (FieldBlock b : beside) {
                        if (blocks.size() * BattlePlan.SOLDIERS_PER_FORMATION >= leads) {
                            break;
                        }
                        blocks.add(b);
                    }
                }
                taken.addAll(blocks);
                Enlisted e = new Enlisted(player.getUUID(), side, rank, home, blocks, leads - 1);
                e.job = job;
                e.role = role;
                for (FieldBlock b : blocks) {
                    if (afloat && !rank.officer()) {
                        break; // enlisted at sea are crew: their ship's captain (or an officer) sails it, not they
                    }
                    boolean roleTask = b == home || !rank.officer() && role != BattleRole.BAIT;
                    field.assign(b, roleTask ? task(role) : FieldBlock.Task.NONE);
                    field.lead(b); // the player's from now on: the general gives it no orders (steerNumbers)
                }
                e.formYaw = yawOf(new Point(army.facingX(), army.facingZ()));
                CommandEvents.saveFormation(player, SQUARE_FORMATION);
                enlisted.put(player.getUUID(), e);
                if (rank.officer() && phase == Phase.DEPLOYMENT) {
                    rafasconquest.net.ConquestNetwork.openBattleScreen(player); // officers deploy from the strategy view
                }
                for (FieldBlock b : blocks) {
                    unitFor(e, b, player); // every formation on the dash from the start, before its soldiers are real
                }
                RafasConquest.LOGGER.info("[enlist] {} ({}, leads {}): {} of {} blocks, {} ships, by wing {}", player.getName().getString(), rank,
                        leads, blocks.size(), army.blocks().size(), blocks.stream().filter(b -> b.afloat() && b == field.holder(b)).count(),
                        blocks.stream().collect(java.util.stream.Collectors.groupingBy(FieldBlock::wing, java.util.TreeMap::new,
                                java.util.stream.Collectors.counting())));
                WarCamp camp = tentCamps.computeIfAbsent(player.getUUID(), id -> campOf(e.side, home.wing()));
                e.tentCamp = camp;
                e.tent = tents.computeIfAbsent(player.getUUID(), id -> {
                    int used = camp == null ? 0 : tentsTaken.getOrDefault(camp, 0);
                    if (camp == null || used >= camp.tents()) {
                        return -1;
                    }
                    tentsTaken.put(camp, used + 1);
                    return used;
                });
                if (field.type() == BattleType.AIR || rafasconquest.peerage.PlayerStats.teleportAtMuster(player)) { // no walking up to an airship
                    // Each day, straight to their place (unless they chose to walk out of camp with their unit).
                    Point spot = home.line();
                    player.teleportTo(level, spot.x(), groundY(home, spot.x(), spot.z()), spot.z(),
                            yawOf(new Point(army.facingX(), army.facingZ())), 0);
                    if (field.type() == BattleType.AIR) {
                        // Onto their airship's deck, which is built once they are near it (within a second): they drift down onto it.
                        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 20 * 15));
                    }
                }
                kitPlayer(player, e);
                player.sendSystemMessage(Component.literal(say("your_part", "nation", sides[side].faction.name(), "rank", rank.title(),
                        "job", job.title(), "role", roleTitle(role), "count", leads)).withStyle(style -> style.withColor(color(e.side))));
            }
        }
    }

    /**
     * The blocks a player's unit is drawn from, by their role: the front line for frontline and bait (the block nearest
     * the middle first), the reserves behind it for support and kill squads (nearest the middle and the front first),
     * the reserves of a wing for flankers (the outermost first). Only infantry blocks no one else has taken; the front
     * line if the reserves are empty.
     */
    private static List<FieldBlock> unitPool(FieldArmy army, BattleRole role, Set<FieldBlock> taken) {
        boolean reserve = role == BattleRole.SUPPORT || role == BattleRole.FLANKER || role == BattleRole.KILL_SQUAD;
        List<FieldBlock> pool = new ArrayList<>();
        for (int pass = 0; pass < 2 && pool.isEmpty(); pass++) {
            Duty duty = reserve && pass == 0 ? Duty.LINE : Duty.FRONT;
            for (FieldBlock b : army.blocks()) {
                if (b.duty() == duty && b.alive() > 0 && b.arm().infantry() && b.task() == FieldBlock.Task.NONE && !taken.contains(b)) {
                    pool.add(b);
                }
            }
        }
        // An army without infantry (a grand strategy army of shooters and engines): any fighting block will do.
        for (FieldBlock b : pool.isEmpty() ? army.blocks() : List.<FieldBlock>of()) {
            if (b.alive() > 0 && b.task() == FieldBlock.Task.NONE && !taken.contains(b)
                    && b.duty() != Duty.GENERAL && b.duty() != Duty.GUARD && b.duty() != Duty.BEARER) {
                pool.add(b);
            }
        }
        Comparator<FieldBlock> order = Comparator.comparingDouble(b -> {
            Point at = BattlePlan.offset(army.origin(), army.facingX(), army.facingZ(), b.line());
            return role == BattleRole.FLANKER ? -Math.abs(at.x()) + Math.abs(at.z()) * 0.5 : Math.abs(at.x()) + Math.abs(at.z()) * 0.5;
        });
        pool.sort(order);
        return pool;
    }

    /**
     * An officer's command beyond their own formation: every arm (infantry of every line, archers, cavalry) not yet
     * given to another player, nearest the officer's formation first. Never the general, the guard or the bearer.
     */
    private static List<FieldBlock> allArms(FieldArmy army, Set<FieldBlock> taken, FieldBlock home) {
        List<FieldBlock> pool = new ArrayList<>();
        for (FieldBlock b : army.blocks()) {
            if (b != home && b.alive() > 0 && b.task() == FieldBlock.Task.NONE && !taken.contains(b)
                    && b.duty() != Duty.GENERAL && b.duty() != Duty.GUARD && b.duty() != Duty.BEARER) {
                pool.add(b);
            }
        }
        return pool;
    }

    /** Where a player's unit fights, as told them at the start. */
    private static String roleTitle(BattleRole role) {
        return switch (role) {
            case FRONTLINE -> say("roles.frontline");
            case BAIT -> say("roles.bait");
            case SUPPORT -> say("roles.support");
            case FLANKER -> say("roles.flanker");
            case KILL_SQUAD -> say("roles.kill_squad");
        };
    }

    private static String capitalised(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static FieldBlock.Task task(BattleRole role) {
        return switch (role) {
            case BAIT -> FieldBlock.Task.BAIT;
            case SUPPORT -> FieldBlock.Task.SUPPORT;
            case FLANKER -> FieldBlock.Task.FLANK;
            case KILL_SQUAD -> FieldBlock.Task.KILL;
            case FRONTLINE -> FieldBlock.Task.NONE;
        };
    }

    /** What a player's soldiers are, by the player's job. */
    private static EntityType<? extends AbstractRecruitEntity> jobType(Job job) {
        return switch (job) {
            case CAVALRY -> ModEntityTypes.HORSEMAN.get();
            case FOOTMAN -> ModEntityTypes.RECRUIT.get();
            case ARCHER -> ModEntityTypes.BOWMAN.get();
            case SHIELDMAN -> ModEntityTypes.RECRUIT_SHIELDMAN.get();
            // With Epic Knights they wield a zweihÃ¤nder in both hands, and carry no shield.
            case HEAVY_INFANTRY -> rafasconquest.gear.Armoury.available() ? ModEntityTypes.RECRUIT.get() : ModEntityTypes.RECRUIT_SHIELDMAN.get();
        };
    }

    private static net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment(ServerLevel level,
            net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key) {
        return level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(key);
    }

    /** A shield bearing the nation's banner. */
    private static ItemStack bannerShield(Side side) {
        ItemStack shield = new ItemStack(Items.SHIELD);
                DyeColor base = side.banner.getItem() instanceof BannerItem banner ? banner.getColor() : DyeColor.WHITE;
        shield.set(net.minecraft.core.component.DataComponents.BANNER_PATTERNS,
                side.banner.getOrDefault(net.minecraft.core.component.DataComponents.BANNER_PATTERNS, net.minecraft.world.level.block.entity.BannerPatternLayers.EMPTY));
        shield.set(net.minecraft.core.component.DataComponents.BASE_COLOR, base);
        return shield;
    }

    /**
     * The player's own kit for their job, taken back when the battle ends: a horse to ride (cavalry), an iron sword
     * with Sweeping Edge (footman), a bow with Infinity and Unbreaking II (archer), the nation's shield (shieldman),
     * iron armour, an axe and the nation's shield (heavy infantry; with Epic Knights a sallet, knightly harness and an iron zweihÃ¤nder); and a glaive in support.
     */
    private void kitPlayer(ServerPlayer player, Enlisted e) {
        Side side = sides[e.side];
        List<ItemStack> kit = new ArrayList<>();
        switch (e.job) {
            case CAVALRY -> {
                Horse horse = EntityType.HORSE.create(level);
                if (horse != null) {
                    horse.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
                    horse.setTamed(true);
                    horse.setOwnerUUID(player.getUUID());
                    horse.equipSaddle(new ItemStack(Items.SADDLE), null);
                    horse.getSlot(401).set(horseArmour(side, false)); // 401: the armour slot
                    horse.setPersistenceRequired();
                    level.addFreshEntity(horse);
                    player.startRiding(horse, true);
                    e.horse = horse.getUUID();
                }
            }
            case FOOTMAN -> {
                ItemStack sword = new ItemStack(Items.IRON_SWORD);
                sword.enchant(enchantment(level, Enchantments.SWEEPING_EDGE), 3);
                kit.add(sword);
            }
            case ARCHER -> {
                ItemStack bow = new ItemStack(Items.BOW);
                bow.enchant(enchantment(level, Enchantments.INFINITY), 1);
                bow.enchant(enchantment(level, Enchantments.UNBREAKING), 2);
                kit.add(bow);
                kit.add(new ItemStack(Items.ARROW));
            }
            case SHIELDMAN -> kit.add(bannerShield(side));
            case HEAVY_INFANTRY -> {
                rafasconquest.gear.Armoury.Outfit knight = rafasconquest.gear.Armoury.outfit(rafasconquest.gear.Armoury.Kit.ZWEIHANDLER,
                        rafasconquest.gear.Armoury.style(ConquestRuntime.map(), side.faction.id()), side.uniform, side.banner);
                if (!knight.isEmpty()) {
                    // With Epic Knights: a sallet, knightly harness and an iron zweihÃ¤nder.
                    knight.slots().values().stream().filter(s -> !s.isEmpty()).forEach(s -> kit.add(s.copy()));
                } else {
                    kit.add(new ItemStack(Items.IRON_AXE));
                    kit.add(bannerShield(side));
                    kit.add(new ItemStack(Items.IRON_HELMET));
                    kit.add(new ItemStack(Items.IRON_CHESTPLATE));
                    kit.add(new ItemStack(Items.IRON_LEGGINGS));
                    kit.add(new ItemStack(Items.IRON_BOOTS));
                }
            }
        }
        ItemStack glaive = e.role == BattleRole.SUPPORT ? rafasconquest.gear.Armoury.glaive() : null;
        if (glaive != null) {
            kit.add(glaive); // support fights with glaives
        }
        kit.add(WarHorn.make(side.horn)); // every enlisted player commands their units with it
        for (ItemStack stack : kit) {
            rafasconquest.gear.ItemFlags.set(stack, KIT_TAG);
            player.getInventory().add(stack);
        }
    }

    /** The battle is over for an enlisted player: their kit is taken back and their horse led away. */
    private void unkitPlayer(@Nullable ServerPlayer player, Enlisted e) {
        if (e.horse != null) {
            Entity horse = level.getEntity(e.horse);
            if (horse != null) {
                horse.ejectPassengers();
                horse.discard();
            }
        }
        if (player == null) {
            return;
        }
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (rafasconquest.gear.ItemFlags.has(stack, KIT_TAG)) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    /**
     * Cavalry momentum for a cavalry player and their riders, as for cavalry blocks: gathered riding (full after
     * {@link FieldRules#RUN_UP} blocks), spent each second in melee (more against cavalry, all of it against a braced
     * shield struck from the front), and while spent in melee their horses slow to half pace.
     */
    private void cavalryMomentum(Enlisted e, ServerPlayer player) {
        Entity mount = player.getVehicle();
        if (mount == null) {
            e.momentum = 0;
            e.lastRide = null;
        } else {
            Vec3 at = mount.position();
            double moved = e.lastRide == null ? 0 : Math.hypot(at.x - e.lastRide.x, at.z - e.lastRide.z);
            e.lastRide = at;
            e.momentum = nextMomentum(e.momentum, moved, e.playerContact, e.playerContactCavalry);
            slow(mount, e.playerContact ? 0.5 + 0.5 * e.momentum : 1);
        }
        List<AbstractRecruitEntity> riders = soldiersOf(e);
        double x = 0;
        double z = 0;
        int n = 0;
        for (AbstractRecruitEntity rider : riders) {
            Entity horse = rider.getVehicle();
            if (horse == null) {
                continue;
            }
            if (horse instanceof Horse h && ours.add(h.getUUID())) {
                h.getSlot(401).set(horseArmour(sides[e.side], false));
            }
            x += horse.getX();
            z += horse.getZ();
            n++;
        }
        if (n > 0) {
            Point centre = new Point(x / n, z / n);
            double moved = e.lastUnitCentre == null ? 0 : centre.distanceTo(e.lastUnitCentre);
            e.lastUnitCentre = centre;
            e.unitMomentum = nextMomentum(e.unitMomentum, moved, e.unitContact, e.unitContactCavalry);
            double factor = e.unitContact ? 0.5 + 0.5 * e.unitMomentum : 1;
            for (AbstractRecruitEntity rider : riders) {
                if (rider.getVehicle() != null) {
                    slow(rider.getVehicle(), factor);
                }
            }
        }
        e.playerContact = false;
        e.playerContactCavalry = false;
        e.unitContact = false;
        e.unitContactCavalry = false;
    }

    private static double nextMomentum(double momentum, double moved, boolean contact, boolean againstCavalry) {
        if (contact) {
            return Math.max(0, momentum - (againstCavalry ? FieldRules.MOMENTUM_LOSS_CAVALRY : FieldRules.MOMENTUM_LOSS_INFANTRY));
        }
        return Math.min(1, momentum + moved / FieldRules.RUN_UP);
    }

    private static void slow(Entity horse, double factor) {
        if (!(horse instanceof LivingEntity living)) {
            return;
        }
        AttributeInstance speed = living.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        speed.removeModifier(SPENT_HORSE);
        if (factor < 1) {
            speed.addTransientModifier(new AttributeModifier(SPENT_HORSE, factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** The enlisted player whose soldier this is, or null. */
    @Nullable
    private Enlisted commanderOf(Entity soldier) {
        if (!commanded.contains(soldier.getId())) {
            return null;
        }
        for (Enlisted e : enlisted.values()) {
            if (e.given.contains(soldier.getId())) {
                return e;
            }
        }
        return null;
    }

    /**
     * Whether a rider strikes at a gallop: its horse covered at least {@link #GALLOP} blocks in the last tick. A
     * charge's momentum tells only at impact; a rider standing in the melee hacks like anyone else.
     */
    private static boolean galloping(Entity rider) {
        Entity horse = rider.getVehicle();
        return horse != null && Math.hypot(horse.getX() - horse.xo, horse.getZ() - horse.zo) >= GALLOP;
    }

    /** Whether {@code attacker} stands in front of {@code defender}, as the defender faces. */
    private static boolean inFront(Entity defender, Entity attacker) {
        double yaw = Math.toRadians(defender.getYRot());
        return FieldRules.side(-Math.sin(yaw), Math.cos(yaw), attacker.getX() - defender.getX(), attacker.getZ() - defender.getZ())
                == FieldRules.Side.FRONT;
    }

    /**
     * The players' units' rules on a blow: a cavalry player's or their riders' charge does 1 + {@link
     * FieldRules#CHARGE_BONUS} x their momentum times as much, and puts them in melee; a soldier of a player's unit with
     * its shield up (Recruits' Shields command) is braced like a wall against riders striking its front: it takes
     * {@link FieldRules#BRACED_TAKES} of the blow and the rider's charge is spent, and it deals {@link
     * FieldRules#BRACED_DEALS} times as much to riders in front of it.
     */
    private float unitRules(Entity victim, Entity attacker, float amount) {
        Live of = byEntity.get(victim.getId());
        boolean victimRides = victim.getVehicle() != null;
        Enlisted rider = null;
        boolean player = false;
        for (Enlisted e : enlisted.values()) {
            if (e.job == Job.CAVALRY && attacker.getUUID().equals(e.player) && attacker.getVehicle() != null) {
                rider = e;
                player = true;
            }
        }
        if (rider == null && attacker.getVehicle() != null) {
            Enlisted e = commanderOf(attacker);
            if (e != null && e.job == Job.CAVALRY) {
                rider = e;
            }
        }
        if (rider != null) {
            boolean cavalry = victimRides || of != null && of.block.arm().mounted();
            if (galloping(attacker)) {
                amount *= (float) (1 + FieldRules.CHARGE_BONUS * (player ? rider.momentum : rider.unitMomentum));
            }
            if (player) {
                rider.playerContact = true;
                rider.playerContactCavalry |= cavalry;
            } else {
                rider.unitContact = true;
                rider.unitContactCavalry |= cavalry;
            }
        }
        for (Enlisted e : enlisted.values()) {
            boolean struck = victim.getUUID().equals(e.player) && byEntity.containsKey(attacker.getId());
            if (struck || attacker.getUUID().equals(e.player) && byEntity.containsKey(victim.getId())) {
                e.lastCombat = level.getGameTime();
            }
            if (e.job == Job.CAVALRY && struck) {
                e.playerContact = true; // struck in melee: the charge is spent all the same
            }
        }
        Enlisted shielded = commanderOf(victim);
        if (shielded != null && victim instanceof AbstractRecruitEntity s && s.getShouldBlock() && attacker.getVehicle() != null
                && inFront(victim, attacker)) {
            amount *= (float) FieldRules.BRACED_TAKES;
            Live by = byEntity.get(attacker.getId());
            if (by != null && by.block.arm().mounted()) {
                field.breakCharge(by.block);
            }
            if (rider != null) {
                if (player) {
                    rider.momentum = 0;
                } else {
                    rider.unitMomentum = 0;
                }
            }
        }
        Enlisted bracing = commanderOf(attacker);
        if (bracing != null && attacker instanceof AbstractRecruitEntity s && s.getShouldBlock() && victimRides && inFront(attacker, victim)) {
            amount *= (float) FieldRules.BRACED_DEALS;
        }
        return amount;
    }

    /** Each second: enlisted players get their soldiers as they become real, their ring, and their orders. */
    private void updateEnlisted() {
        for (Enlisted e : enlisted.values()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (player == null) {
                continue;
            }
            if (giveSoldiers(e, player) && RecruitEvents.recruitsGroupsManager != null) {
                RecruitEvents.recruitsGroupsManager.broadCastGroupsToPlayer(player);
            }
            campLife(e, player);
            unitOrders(e);
            steerNumbers(e, player);
            strikeFigures(e, player);
            if (e.job == Job.CAVALRY) {
                cavalryMomentum(e, player);
            }
            markers(e, player);
            ordersFor(e, player);
        }
    }

    /**
     * The player's soldiers, from their block and those beside it as they become real: owned by them and in a group
     * of theirs, so Recruits' command screen lists them. Returns whether any were given.
     */
    private boolean giveSoldiers(Enlisted e, ServerPlayer player) {
        if (e.home.afloat() && !e.rank.officer()) {
            return false; // at sea the enlisted are crew, with no one to command
        }
        boolean any = false;
        for (FieldBlock b : e.blocks) {
            Live l = live.get(b);
            if (l == null) {
                continue;
            }
            for (int i = 0; i < l.soldiers.length; i++) {
                AbstractRecruitEntity s = l.soldiers[i];
                if (s == null || !s.isAlive() || commanded.contains(s.getId())) {
                    continue;
                }
                if (b.afloat() && post(b, i) != null) {
                    continue; // a gunship's gunner stays at their gun: an officer commands the ship, not its gun crews
                }
                if (e.given.size() >= e.quota) {
                    return any;
                }
                // Given as the army made them: the player's rank sets how many, never what they are.
                if (commanded.add(s.getId())) {
                    e.given.add(s.getId());
                    any = true;
                    s.setOwnerUUID(Optional.of(e.player));
                    s.setIsOwned(true);
                    s.setAggroState(0);
                    s.setTarget(null);
                    Unit u = unitFor(e, b, player);
                    u.ids.add(s.getId());
                    if (u.group != null) {
                        s.setGroupUUID(u.group);
                        RecruitEvents.recruitsGroupsManager.addMember(u.group, s.getUUID(), level);
                    }
                }
            }
        }
        return any;
    }

    /** The player's soldiers that are still alive. */
    private List<AbstractRecruitEntity> soldiersOf(Enlisted e) {
        List<AbstractRecruitEntity> soldiers = new ArrayList<>();
        for (Unit u : e.units) {
            soldiers.addAll(soldiersOf(u));
        }
        return soldiers;
    }

    /**
     * Soldiers with shields raise them within reach of enemy archers, or near enemies they aren't themselves striking,
     * so long as they're near their place (a soldier with its shield up walks at half pace or less). A soldier
     * striking, charging or in a passive duty lowers it, leaving Recruits' own blocking between blows. Soldiers whose
     * player has taken them over are left alone.
     */
    private void raiseShields(Live l) {
        FieldBlock block = l.block;
        boolean archers = false;
        for (FieldBlock enemy : field.army(1 - block.side()).blocks()) {
            if (enemy.arm().shoots() && enemy.alive() > 0 && enemy.pos().distanceTo(block.pos()) < ARROW_REACH) {
                archers = true;
                break;
            }
        }
        for (AbstractRecruitEntity s : l.living()) {
            if (!s.getOffhandItem().canPerformAction(ItemAbilities.SHIELD_BLOCK) || commanded.contains(s.getId())) {
                // A player's soldiers raise their shields at the player's order (Recruits' Shields command).
                continue;
            }
            LivingEntity target = s.getTarget();
            boolean striking = target != null && target.isAlive() && target.distanceToSqr(s) < 9;
            Vec3 hold = s.getHoldPos();
            boolean inPlace = hold == null || hold.distanceToSqr(s.position()) < 9;
            boolean threatened = archers || enemyWithin(block, s, MELEE_SHIELD_REACH);
            boolean raise = threatened && inPlace && !striking && !block.charged() && !passive(block.duty());
            if (raise != s.getShouldBlock()) {
                s.setShouldBlock(raise);
            }
        }
    }

    /** Whether a real enemy soldier stands within reach of a soldier (looking only at its block's foe and nearby blocks). */
    private boolean enemyWithin(FieldBlock block, AbstractRecruitEntity s, double reach) {
        FieldBlock foe = block.contactFoe();
        if (foe == null) {
            return false;
        }
        Live enemy = live.get(foe);
        if (enemy == null) {
            return false;
        }
        double sq = reach * reach;
        for (AbstractRecruitEntity f : enemy.living()) {
            if (f.distanceToSqr(s) < sq) {
                return true;
            }
        }
        return false;
    }

    /**
     * An enlisted player's orders: above the hotbar, in their faction's colour, what their block is doing (Charge!,
     * Pullback!, Rotate!, Retreat!); in the middle of the screen, what their Marshal or general orders (hold the wing,
     * target a block, kill an officer).
     */
    private void ordersFor(Enlisted e, ServerPlayer player) {
        FieldBlock b = e.home;
        String now = null;
        if (b.duty() == Duty.ROUTED) {
            now = "Retreat!";
        } else if (b.duty() == Duty.WITHDRAWING) {
            now = "Pullback!";
        } else if (e.lastDuty == Duty.FRONT && b.duty() != Duty.FRONT) {
            now = "Rotate!";
        } else if ((b.duty() == Duty.FRONT || b.strikeAt() != null) && b.fighting()) {
            now = "Charge!";
        }
        e.lastDuty = b.duty();
        if (now != null && !now.equals(e.order)) {
            e.order = now;
            e.orderSince = field.seconds();
        }
        if (!e.order.isEmpty() && field.seconds() - e.orderSince < ORDER_SHOWN_SECONDS) {
            player.displayClientMessage(Component.literal(e.order).withStyle(style -> style.withColor(color(e.side)).withBold(true)), true);
        }
        FieldArmy army = field.army(e.side);
        if (!e.toldHold && army.holding(b.wing())) {
            e.toldHold = true;
            title(e, say("orders.hold", "where", wingTitle(b.wing(), army.winged())));
        }
        FieldBlock strike = b.strikeAt();
        if (strike != null && strike != e.lastStrike && strike.alive() > 0 && strike == field.army(1 - e.side).commander()) {
            title(e, say("orders.kill_general", "title", chief(), "general", sides[1 - e.side].general.name()));
        } else if (strike != null && strike != e.lastStrike && strike.alive() > 0) {
            title(e, say("orders.target", "nation", sides[1 - e.side].faction.name(), "where", wingTitle(strike.wing(), field.army(1 - e.side).winged())));
        }
        e.lastStrike = strike;
        FieldBlock prey = b.prey();
        if (!e.toldKill && prey != null && prey.duty() == Duty.GENERAL && (b.charged() || b.approaching())) {
            e.toldKill = true;
            title(e, say("orders.kill_general", "title", chief(), "general", sides[1 - e.side].general.name()));
        }
        showTitle(e, player);
    }

    /** A Marshal's or general's order, in big letters in the middle of the screen of every player enlisted with a side. */
    private void announce(int side, String text) {
        for (Enlisted e : enlisted.values()) {
            if (e.side == side) {
                title(e, text);
            }
        }
    }

    /** Queues an officer's order for an enlisted player; {@link #showTitle} shows it when the last is old enough. */
    private static void title(Enlisted e, String text) {
        e.pendingTitle = text;
    }

    private void showTitle(Enlisted e, ServerPlayer player) {
        if (e.pendingTitle == null || field.seconds() - e.titleAt < OFFICER_ORDER_SECONDS) {
            return;
        }
        String text = e.pendingTitle;
        int side = e.side;
        e.pendingTitle = null;
        e.titleAt = field.seconds();
        player.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 15));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(text).withStyle(style -> style.withColor(color(side)))));
    }

    private static String wingTitle(int wing, boolean winged) {
        if (!winged) {
            return say("wings.line");
        }
        return say("wings." + FieldArmy.wingKey(wing));
    }

    /** A side's colour for its orders: its faction's main colour. */
    private TextColor color(int side) {
        return TextColor.fromRgb(mainColor(sides[side].faction));
    }

    /** The nearest player enlisted against {@code side}, within reach of a soldier's place, or null. */
    @Nullable
    private LivingEntity nearestEnemyPlayer(int side, Vec3 place, double reachSqr, AbstractRecruitEntity soldier) {
        LivingEntity best = null;
        for (Enlisted e : enlisted.values()) {
            if (e.side == side) {
                continue;
            }
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (player == null || !player.isAlive() || player.isSpectator() || player.isCreative() || player.level() != level
                    || player.distanceToSqr(place) > reachSqr) {
                continue;
            }
            if (best == null || player.distanceToSqr(soldier) < best.distanceToSqr(soldier)) {
                best = player;
            }
        }
        return best;
    }

    // ---- a player's units: one per block, moved with the player or by the war horn's orders ----

    /**
     * How a player's unit moves: in formation with the player (moving as they move, turning as they turn until they
     * fight), held where it stands, sent to a place, let loose on the enemy, or left to the orders the player gave it in
     * Recruits' own command screen.
     */
    public enum UnitMode {
        FOLLOW, HOLD, MOVE, CHARGE, RECRUITS
    }

    /** A card's formation: a square, a line, a wedge (point forward) or a V (wide row forward). */
    public enum Shape {
        SQUARE, LINE, WEDGE, V
    }

    /** An order given in the battle screen (the war horn's or the strategy board's). New ones go last: the client sends ordinals. */
    public enum UnitOrder {
        FOLLOW, HOLD, MOVE, CHARGE, SQUARE, LINE, SHIELDS_UP, SHIELDS_DOWN, WEDGE, V, BRACE, GO, REFORM, RALLY, LEAD_CHARGE,
        /** Sent twice in a row, at the start and the end of a line dragged on the ground: the cards stand along it. */
        LINE_UP,
        /** At sea: the ships ram the enemy ship there, bow first, and board it over the bow. */
        RAM
    }

    /** Space between cards stood along a dragged line, at the least. */
    private static final double LINE_GAP = 2;

    /** How near a right-click must fall to an enemy block's middle to attack it rather than move there. */
    public static final double ATTACK_PICK = 10;
    private static final double RALLY_REACH = 24;
    private static final int RALLY_COOLDOWN = 60 * 20;
    private static final int LEAD_COOLDOWN = 45 * 20;

    /**
     * A card in the battle screen: some of a player's units standing as one formation, where it holds and which way it
     * faces, and whom it was sent to attack. A card split off another remembers it ({@code parent}), to reform with it.
     */
    static final class Card {
        final int id;
        int parent;
        Shape shape = Shape.SQUARE;
        @Nullable
        Vec3 at;
        float yaw;
        @Nullable
        FieldBlock target;
        /** Its ship rams {@code target} rather than boarding it abreast. */
        boolean ram;
        /** Ordered during deployment: put straight in its place when next placed, not marched there. */
        boolean snap;

        Card(int id, int parent) {
            this.id = id;
            this.parent = parent;
        }
    }

    /** One block's worth of a player's soldiers: its own group in Recruits, its own orders, in a {@link Card}. */
    static final class Unit {
        final FieldBlock block;
        final int number;
        @Nullable
        UUID group;
        final Set<Integer> ids = new LinkedHashSet<>();
        UnitMode mode = UnitMode.HOLD; // they hold where the battle placed them until ordered
        boolean shields;
        Card card;
        /** Where the battle last put each soldier, to tell the player's own Recruits orders from ours. */
        final Map<Integer, Vec3> placed = new HashMap<>();
        /** Soldiers whose places must be set again (new, or the unit was given another order). */
        boolean replace = true;

        Unit(FieldBlock block, int number) {
            this.block = block;
            this.number = number;
        }
    }

    /** The unit a block's soldiers make for a player, made (with its own Recruits group) the first time. */
    private Unit unitFor(Enlisted e, FieldBlock block, ServerPlayer player) {
        for (Unit u : e.units) {
            if (u.block == block) {
                return u;
            }
        }
        Unit u = new Unit(block, e.units.size() + 1);
        u.card = cardFor(e, block);
        for (Unit o : e.units) {
            if (o.card == u.card) { // join the card as its units stand
                u.mode = o.mode;
                u.shields = o.shields;
                break;
            }
        }
        if (RecruitEvents.recruitsGroupsManager != null) {
            RecruitsGroup group = new RecruitsGroup(u.block.arm().title() + " " + u.number, player, 0);
            RecruitEvents.recruitsGroupsManager.addOrUpdateGroup(level, player, group);
            u.group = group.getUUID();
        }
        e.units.add(u);
        return u;
    }

    /** A unit's soldiers still standing, in the order they joined. */
    private List<AbstractRecruitEntity> soldiersOf(Unit u) {
        List<AbstractRecruitEntity> soldiers = new ArrayList<>();
        Live l = live.get(u.block);
        if (l != null) {
            for (AbstractRecruitEntity s : l.soldiers) {
                if (s != null && s.isAlive() && u.ids.contains(s.getId())) {
                    soldiers.add(s);
                }
            }
        }
        return soldiers;
    }

    /** The card a new unit joins: one card for each platoon ({@link BattlePlan#platoons}), unsplit; a block of none stands alone. */
    private static Card cardFor(Enlisted e, FieldBlock block) {
        for (Unit o : e.units) {
            if (block.platoon() >= 0 && o.card.parent < 0 && o.block.platoon() == block.platoon()) {
                return o.card;
            }
        }
        return new Card(e.nextCard++, -1);
    }

    /** How many files a unit stands in, following its player (wedges and Vs follow as squares). */
    private static int files(Unit u, int soldiers) {
        return u.card.shape == Shape.LINE ? Math.max(1, Math.min(soldiers, LINE_FILES)) : Math.max(1, (int) Math.ceil(Math.sqrt(soldiers)));
    }

    /** Soldier {@code j} of {@code n}'s place in a formation, in spacings: {right of the middle, back from the front}. */
    static double[] slot(Shape shape, int j, int n) {
        switch (shape) {
            case LINE -> {
                int files = Math.max(Math.min(n, LINE_FILES), (int) Math.ceil(n / 4.0));
                return new double[]{j % files - (files - 1) / 2.0, j / files};
            }
            case WEDGE -> { // row r holds 2r + 1, the point in front
                int r = (int) Math.sqrt(j);
                return new double[]{j - r * r - r, r};
            }
            case V -> { // the same rows turned about: the widest in front
                int rows = (int) Math.ceil(Math.sqrt(n));
                int r = (int) Math.sqrt(j);
                return new double[]{j - r * r - r, rows - 1 - r};
            }
            default -> {
                int files = Math.max(1, (int) Math.ceil(Math.sqrt(n)));
                return new double[]{j % files - (files - 1) / 2.0, j / files};
            }
        }
    }

    private static double spacing(Enlisted e) {
        return e.job == Job.CAVALRY ? BattlePlan.SPACING * 1.8 : BattlePlan.SPACING;
    }

    /**
     * Each couple of ticks: units in formation with their player stand side by side behind them, and move as they move
     * (each soldier walked straight to its place, not pathed after the player, so they keep up), turning as the player
     * turns unless the player has fought in the last few seconds. A soldier fighting an enemy at hand is left to it.
     */
    private void driveUnits() {
        long now = level.getGameTime();
        for (Enlisted e : enlisted.values()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (player == null || !player.isAlive()) {
                continue;
            }
            if (now - e.lastCombat >= COMBAT_TICKS) {
                e.formYaw = player.getYRot();
            }
            double yaw = Math.toRadians(e.formYaw);
            double fx = -Math.sin(yaw);
            double fz = Math.cos(yaw);
            double sp = spacing(e);
            List<Unit> following = new ArrayList<>();
            List<List<AbstractRecruitEntity>> soldiers = new ArrayList<>();
            double total = 0;
            for (Unit u : e.units) {
                List<AbstractRecruitEntity> s = soldiersOf(u);
                if (u.mode == UnitMode.FOLLOW && !s.isEmpty()) {
                    following.add(u);
                    soldiers.add(s);
                    total += (files(u, s.size()) - 1) * sp;
                }
            }
            total += Math.max(0, following.size() - 1) * UNIT_GAP;
            double left = -total / 2;
            for (int k = 0; k < following.size(); k++) {
                Unit u = following.get(k);
                List<AbstractRecruitEntity> s = soldiers.get(k);
                int files = files(u, s.size());
                double width = (files - 1) * sp;
                for (int j = 0; j < s.size(); j++) {
                    double right = left + (j % files) * sp;
                    double back = FOLLOW_BEHIND + (j / files) * sp;
                    double x = player.getX() - fz * right - fx * back;
                    double z = player.getZ() + fx * right - fz * back;
                    double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
                    drive(u, s.get(j), new Vec3(x, y, z), now);
                }
                left += width + UNIT_GAP;
            }
        }
    }

    /**
     * Each second, the player's orders for the numbers battle, which leads none of their blocks itself: a held or sent
     * card's units stand in its shape where it was told (each unit at the middle of its share of the card's places), a
     * charging unit charges (at its card's target), a following one stands behind the player, side by side with the
     * others. Units taken over in Recruits' screen, and cards never placed, keep their last orders.
     */
    private void steerNumbers(Enlisted e, ServerPlayer player) {
        Map<Card, List<Unit>> cards = new LinkedHashMap<>();
        List<Unit> following = new ArrayList<>();
        for (Unit u : e.units) {
            switch (u.mode) {
                case HOLD, MOVE -> {
                    if (u.card.at != null) {
                        cards.computeIfAbsent(u.card, c -> new ArrayList<>()).add(u);
                    }
                }
                case CHARGE -> field.steer(u.block, u.block.pos(), u.block.facingX(), u.block.facingZ(), true,
                        u.card.target != null && u.card.target.alive() > 0 ? u.card.target : null, u.card.ram);
                case FOLLOW -> following.add(u);
                default -> {
                }
            }
        }
        double sp = spacing(e);
        for (Map.Entry<Card, List<Unit>> entry : cards.entrySet()) {
            Card c = entry.getKey();
            double yaw = Math.toRadians(c.yaw);
            double fx = -Math.sin(yaw);
            double fz = Math.cos(yaw);
            int total = 0;
            for (Unit u : entry.getValue()) {
                total += Math.max(1, u.block.alive());
            }
            int j = 0;
            for (Unit u : entry.getValue()) {
                int n = Math.max(1, u.block.alive());
                double right = 0;
                double back = 0;
                for (int k = 0; k < n; k++) {
                    double[] slot = slot(c.shape, j + k, total);
                    right += slot[0] / n;
                    back += slot[1] / n;
                }
                j += n;
                Point at = new Point(c.at.x - fz * right * sp - fx * back * sp, c.at.z + fx * right * sp - fz * back * sp);
                field.steer(u.block, at, fx, fz, false, null);
                if (c.snap && phase == Phase.DEPLOYMENT) {
                    field.snap(u.block, at, fx, fz);
                }
            }
            c.snap = false; // its real soldiers were put in place by unitOrders, just before
        }
        if (!following.isEmpty()) {
            double yaw = Math.toRadians(e.formYaw);
            double fx = -Math.sin(yaw);
            double fz = Math.cos(yaw);
            double total = 0;
            for (Unit u : following) {
                total += 2 * u.block.halfWidth();
            }
            total += (following.size() - 1) * UNIT_GAP;
            double left = -total / 2;
            for (Unit u : following) {
                double right = left + u.block.halfWidth();
                Point at = new Point(player.getX() - fz * right - fx * FOLLOW_BEHIND, player.getZ() + fx * right - fz * FOLLOW_BEHIND);
                field.steer(u.block, at, fx, fz, false, null);
                left += 2 * u.block.halfWidth() + UNIT_GAP;
            }
        }
    }

    /** Walks a soldier of a following unit straight to its place, unless it is fighting, or the player took it over. */
    private void drive(Unit u, AbstractRecruitEntity s, Vec3 place, long now) {
        LivingEntity target = s.getTarget();
        if (target != null && target.isAlive() && target.distanceToSqr(s) < 25) {
            return; // fighting what's at hand
        }
        if (takenOver(u, s)) {
            return;
        }
        s.setHoldPos(place);
        if (s.getFollowState() != 3) {
            s.setFollowState(3);
        }
        s.holdFormation = false;
        u.placed.put(s.getId(), place);
        Entity mover = s.getVehicle() != null ? s.getVehicle() : s;
        double d = Math.hypot(mover.getX() - place.x, mover.getZ() - place.z);
        if (d < 0.4) {
            return;
        }
        double speed = Math.min(1.7, 1.0 + d * 0.12);
        if (s.getVehicle() != null || d > 8) {
            if (now % 10 == 0 || s.getNavigation().isDone()) {
                s.getNavigation().moveTo(place.x, place.y, place.z, speed);
            }
        } else {
            s.getNavigation().stop();
            s.getMoveControl().setWantedPosition(place.x, place.y, place.z, speed);
        }
    }

    /**
     * Whether the player has given this soldier an order of their own in Recruits' command screen (it no longer holds
     * where the battle put it); then its unit is theirs until the war horn orders it again.
     */
    private boolean takenOver(Unit u, AbstractRecruitEntity s) {
        if (u.mode == UnitMode.RECRUITS) {
            return true;
        }
        Vec3 placed = u.placed.get(s.getId());
        Vec3 hold = s.getHoldPos();
        if (placed != null && (s.getFollowState() != 3 || hold == null || hold.distanceToSqr(placed) > 1)) {
            u.mode = UnitMode.RECRUITS;
            return true;
        }
        return false;
    }

    /**
     * Each second, for units not following: a held or sent card stands in its formation where it was told (placed
     * again when soldiers join it, all its units as one); a charging unit goes after its card's target, or the nearest
     * enemy; every unit's shields are as ordered.
     */
    private void unitOrders(Enlisted e) {
        Set<Card> placedCards = new HashSet<>();
        for (Unit u : e.units) {
            List<AbstractRecruitEntity> soldiers = soldiersOf(u);
            if (soldiers.isEmpty()) {
                continue;
            }
            for (AbstractRecruitEntity s : soldiers) {
                if (s.getOffhandItem().canPerformAction(ItemAbilities.SHIELD_BLOCK) && s.getShouldBlock() != u.shields
                        && u.mode != UnitMode.RECRUITS) {
                    s.setShouldBlock(u.shields);
                }
            }
            switch (u.mode) {
                case HOLD, MOVE -> {
                    Card c = u.card;
                    if (c.at == null) {
                        holdWherePlaced(e, c);
                    }
                    if (!placedCards.add(c)) {
                        continue;
                    }
                    List<Unit> members = new ArrayList<>();
                    List<List<AbstractRecruitEntity>> each = new ArrayList<>();
                    int total = 0;
                    boolean replace = false;
                    for (Unit o : e.units) {
                        if (o.card == c && (o.mode == UnitMode.HOLD || o.mode == UnitMode.MOVE)) {
                            List<AbstractRecruitEntity> s = soldiersOf(o);
                            members.add(o);
                            each.add(s);
                            total += s.size();
                            replace |= o.replace || s.stream().anyMatch(x -> !o.placed.containsKey(x.getId()));
                        }
                    }
                    if (!replace) {
                        for (int k = 0; k < members.size(); k++) {
                            for (AbstractRecruitEntity s : each.get(k)) {
                                if (takenOver(members.get(k), s)) {
                                    break;
                                }
                            }
                        }
                        continue;
                    }
                    double sp = spacing(e);
                    double yaw = Math.toRadians(c.yaw);
                    double fx = -Math.sin(yaw);
                    double fz = Math.cos(yaw);
                    int j = 0;
                    for (int k = 0; k < members.size(); k++) {
                        Unit o = members.get(k);
                        o.replace = false;
                        for (AbstractRecruitEntity s : each.get(k)) {
                            double[] slot = slot(c.shape, j++, total);
                            double right = slot[0] * sp;
                            double back = slot[1] * sp;
                            double x = c.at.x - fz * right - fx * back;
                            double z = c.at.z + fx * right - fz * back;
                            double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
                            Vec3 place = new Vec3(x, y, z);
                            s.setHoldPos(place);
                            s.setFollowState(3);
                            s.holdFormation = false;
                            o.placed.put(s.getId(), place);
                            if (c.snap && phase == Phase.DEPLOYMENT) {
                                Entity mover = s.getRootVehicle();
                                mover.teleportTo(x, y, z); // takes its rider along
                                mover.setYRot(c.yaw);
                                s.setYHeadRot(c.yaw);
                                s.setYBodyRot(c.yaw);
                                s.getNavigation().stop();
                            }
                        }
                    }
                }
                case CHARGE -> {
                    List<AbstractRecruitEntity> foes = enemiesOf(u.block.side(), true);
                    FieldBlock target = u.card.target != null && u.card.target.alive() > 0 ? u.card.target : null;
                    // Archers loose at the target rather than charging it: they walk only until it is within bow range.
                    boolean bow = u.block.arm().shoots();
                    double bowReach = FieldRules.ARCHER_RANGE * FieldBattle.LOOSE_AT;
                    for (AbstractRecruitEntity s : soldiers) {
                        LivingEntity aimed = s.getTarget();
                        if (aimed != null && aimed.isAlive()) {
                            if (bow && s.distanceTo(aimed) <= bowReach) {
                                s.getNavigation().stop(); // in range: stand and shoot
                            }
                            continue;
                        }
                        if (target == null) {
                            nearestTo(s, foes).filter(f -> f.distanceTo(s) <= (bow ? FieldRules.ARCHER_RANGE : CHARGE_REACH)).ifPresent(f -> {
                                s.setTarget(f);
                                if (!bow) {
                                    s.getNavigation().moveTo(f, 1.2);
                                }
                            });
                            continue;
                        }
                        // Sent at one formation: the nearest of its foes standing about it, else on to where it stands.
                        double tx = target.pos().x();
                        double tz = target.pos().z();
                        AbstractRecruitEntity best = null;
                        double bestD = ATTACK_PICK * ATTACK_PICK;
                        for (AbstractRecruitEntity f : foes) {
                            double d = (f.getX() - tx) * (f.getX() - tx) + (f.getZ() - tz) * (f.getZ() - tz);
                            if (d < bestD) {
                                bestD = d;
                                best = f;
                            }
                        }
                        if (best != null) {
                            s.setTarget(best);
                            if (!bow || s.distanceTo(best) > bowReach) {
                                s.getNavigation().moveTo(best, bow ? 1.0 : 1.2);
                            }
                        } else if (bow && Math.hypot(s.getX() - tx, s.getZ() - tz) <= bowReach) {
                            s.getNavigation().stop(); // its soldiers out of sight: wait in range for them
                        } else {
                            double ty = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(tx), Mth.floor(tz));
                            s.getNavigation().moveTo(tx, ty, tz, 1.2);
                        }
                    }
                }
                default -> {
                }
            }
        }
    }

    /**
     * Orders given in the battle screen to some of a player's units, each order to its own units; the horn blows. Units
     * ordered apart from the rest of their card split off into a card of their own.
     */
    public static void hornOrders(ServerPlayer player, List<int[]> units, List<UnitOrder> orders, List<Vec3> places) {
        AirshipLink.hornOrders(player, units, orders, places); // airships answering to their Strategy Board, battle or none
        RecruitsBattle battle = current;
        if (battle == null) {
            return;
        }
        Enlisted e = battle.enlisted.get(player.getUUID());
        if (e == null || orders.isEmpty()) {
            return;
        }
        HornCall call = HornCall.MOVING;
        for (int k = 0; k < orders.size(); k++) {
            HornCall blown = switch (orders.get(k)) {
                case CHARGE, LEAD_CHARGE, RAM -> HornCall.ATTACKING;
                case GO -> places.get(k) != null && battle.enemyBlockAt(e.side, places.get(k)) != null ? HornCall.ATTACKING : HornCall.MOVING;
                case RALLY, REFORM -> HornCall.RALLYING;
                case FOLLOW -> HornCall.RETREATING; // falling back on the player
                default -> HornCall.MOVING;
            };
            if (blown.ordinal() > call.ordinal()) {
                call = blown;
            }
        }
        for (int k = 0; k < orders.size(); k++) {
            List<Unit> us = new ArrayList<>();
            for (int number : units.get(k)) {
                if (number >= 1 && number <= e.units.size() && !us.contains(e.units.get(number - 1))) {
                    us.add(e.units.get(number - 1));
                }
            }
            if (orders.get(k) == UnitOrder.LINE_UP) {
                if (k + 1 < orders.size() && orders.get(k + 1) == UnitOrder.LINE_UP && !us.isEmpty()) {
                    battle.lineUp(e, battle.split(e, us), places.get(k), places.get(k + 1));
                }
                k++; // the line's end is the next entry
                continue;
            }
            battle.command(e, us, orders.get(k), places.get(k), player);
        }
        battle.level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), hornSound(battle.sides[e.side], call),
                SoundSource.RECORDS, HORN_VOLUME, 1);
    }

    private void command(Enlisted e, List<Unit> us, UnitOrder order, Vec3 place, ServerPlayer player) {
        if (order == UnitOrder.RALLY) {
            rally(e, player);
            return;
        }
        if (order == UnitOrder.REFORM) {
            reform(e, us);
            return;
        }
        if (us.isEmpty()) {
            return;
        }
        if (order == UnitOrder.RAM && (enemyBlockAt(e.side, place) == null || !enemyBlockAt(e.side, place).afloat())) {
            return; // only a ship is rammed
        }
        List<Card> cards = split(e, us);
        switch (order) {
            case GO, LEAD_CHARGE, RAM -> {
                if (order == UnitOrder.LEAD_CHARGE && !lead(e, us, player)) {
                    return;
                }
                FieldBlock target = enemyBlockAt(e.side, place);
                if (target == null) {
                    move(e, cards, place);
                } else {
                    for (Unit u : us) {
                        order(e, u, UnitOrder.CHARGE, player); // clears each card's target and ram
                    }
                    cards.forEach(c -> {
                        c.target = target;
                        c.ram = order == UnitOrder.RAM;
                    });
                }
            }
            case MOVE -> move(e, cards, place);
            case BRACE -> {
                for (Unit u : us) {
                    order(e, u, UnitOrder.HOLD, player);
                    u.shields = true;
                }
            }
            case SQUARE, LINE, WEDGE, V -> {
                Shape shape = Shape.valueOf(order.name());
                for (Card c : cards) {
                    c.shape = shape;
                    c.snap |= phase == Phase.DEPLOYMENT;
                }
                us.forEach(u -> u.replace = true);
            }
            default -> {
                for (Unit u : us) {
                    order(e, u, order, player);
                }
            }
        }
    }

    /** The cards these units make: whole cards stay as they are, the rest split off their cards into new ones. */
    private List<Card> split(Enlisted e, List<Unit> us) {
        Map<Card, List<Unit>> byCard = new LinkedHashMap<>();
        for (Unit u : us) {
            byCard.computeIfAbsent(u.card, c -> new ArrayList<>()).add(u);
        }
        List<Card> cards = new ArrayList<>();
        for (Map.Entry<Card, List<Unit>> entry : byCard.entrySet()) {
            Card old = entry.getKey();
            if (e.units.stream().filter(o -> o.card == old).allMatch(us::contains)) {
                cards.add(old);
                continue;
            }
            Card card = new Card(e.nextCard++, old.id);
            card.shape = old.shape;
            card.at = old.at;
            card.yaw = old.yaw;
            card.target = old.target;
            card.ram = old.ram;
            entry.getValue().forEach(u -> u.card = card);
            e.units.stream().filter(o -> o.card == old).forEach(o -> o.replace = true); // the rest close up
            cards.add(card);
        }
        return cards;
    }

    /** Split cards go back into the cards they split from, standing and fighting as those do. */
    private void reform(Enlisted e, List<Unit> us) {
        Set<Card> cards = new LinkedHashSet<>();
        us.forEach(u -> cards.add(u.card));
        for (Card c : cards) {
            if (c.parent < 0) {
                continue;
            }
            Unit into = e.units.stream().filter(o -> o.card.id == c.parent).findFirst().orElse(null);
            if (into == null) {
                c.parent = -1; // its old card is gone: it stands on its own now
                continue;
            }
            for (Unit u : e.units) {
                if (u.card == c) {
                    u.card = into.card;
                    u.mode = into.mode;
                    u.shields = into.shields;
                    u.placed.clear();
                }
                if (u.card == into.card) {
                    u.replace = true;
                }
            }
        }
    }

    /** Cards sent to a place, each keeping where it stands from the others; all face the way they go. */
    private void move(Enlisted e, List<Card> cards, Vec3 place) {
        List<Vec3> centres = new ArrayList<>();
        double mx = 0;
        double mz = 0;
        for (Card c : cards) {
            Vec3 centre = centreOf(cardSoldiers(e, c), place);
            centres.add(centre);
            mx += centre.x / cards.size();
            mz += centre.z / cards.size();
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-(place.x - mx), place.z - mz));
        for (int k = 0; k < cards.size(); k++) {
            sendCard(e, cards.get(k), new Vec3(place.x + centres.get(k).x - mx, place.y, place.z + centres.get(k).z - mz), yaw);
        }
    }

    /** A card marches to {@code at} and stands there facing {@code yaw}, in the shape it has. */
    private void sendCard(Enlisted e, Card c, Vec3 at, float yaw) {
        c.at = at;
        c.yaw = yaw;
        c.target = null;
        c.snap = phase == Phase.DEPLOYMENT;
        for (Unit u : e.units) {
            if (u.card == c) {
                u.mode = c.snap ? UnitMode.HOLD : UnitMode.MOVE;
                u.replace = true;
                u.placed.clear();
                soldiersOf(u).forEach(s -> s.setAggroState(0));
            }
        }
    }

    /**
     * Cards stood side by side along the line from {@code from} to {@code to}, facing square to it (forward is to the
     * left of the line as drawn, as in Total War: dragged left to right, they face away from the one dragging). They keep
     * their shapes and their order across the line; the line's ends are the outer cards' outer flanks, but cards never
     * stand closer than {@link #LINE_GAP}. A line too short to point anywhere is a plain move.
     */
    private void lineUp(Enlisted e, List<Card> cards, Vec3 from, Vec3 to) {
        double len = Math.hypot(to.x - from.x, to.z - from.z);
        if (len < 1) {
            move(e, cards, from);
            return;
        }
        double ux = (to.x - from.x) / len;
        double uz = (to.z - from.z) / len;
        float yaw = (float) Math.toDegrees(Math.atan2(-uz, -ux)); // facing (uz, -ux): the line's left, Minecraft's yaw
        List<Card> order = new ArrayList<>(cards);
        Map<Card, Double> widths = new HashMap<>();
        Map<Card, Double> across = new HashMap<>();
        for (Card c : order) {
            List<AbstractRecruitEntity> soldiers = cardSoldiers(e, c);
            Vec3 centre = centreOf(soldiers, c.at != null ? c.at : from);
            across.put(c, (centre.x - from.x) * ux + (centre.z - from.z) * uz);
            widths.put(c, frontage(e, c, soldiers, centre));
        }
        order.sort(Comparator.comparingDouble(across::get));
        double total = 0;
        for (Card c : order) {
            total += widths.get(c);
        }
        double gap = order.size() > 1 ? Math.max(LINE_GAP, (len - total) / (order.size() - 1)) : 0;
        double along = len / 2 - (total + gap * (order.size() - 1)) / 2; // centred on the line's middle
        for (Card c : order) {
            double mid = along + widths.get(c) / 2;
            sendCard(e, c, new Vec3(from.x + ux * mid, from.y, from.z + uz * mid), yaw);
            along += widths.get(c) + gap;
        }
    }

    /** How wide a card stands across its own front: its real soldiers' spread, else its blocks' widths laid side by side. */
    private static double frontage(Enlisted e, Card c, List<AbstractRecruitEntity> soldiers, Vec3 centre) {
        if (!soldiers.isEmpty()) {
            double r = Math.toRadians(c.yaw);
            double rx = -Math.cos(r); // the card's right, for Minecraft's yaw
            double rz = -Math.sin(r);
            double half = 0;
            for (AbstractRecruitEntity s : soldiers) {
                half = Math.max(half, Math.abs((s.getX() - centre.x) * rx + (s.getZ() - centre.z) * rz));
            }
            return 2 * half + 1;
        }
        double width = 0;
        for (Unit u : e.units) {
            if (u.card == c) {
                width += 2 * u.block.halfWidth() + 1;
            }
        }
        return Math.max(width, 1);
    }

    /** A card not yet given a place holds where the battle put its blocks: the middle of their lines, facing as they face. */
    private void holdWherePlaced(Enlisted e, Card c) {
        double x = 0;
        double z = 0;
        double fx = 0;
        double fz = 0;
        int n = 0;
        for (Unit u : e.units) {
            if (u.card == c) {
                x += u.block.line().x();
                z += u.block.line().z();
                fx += u.block.facingX();
                fz += u.block.facingZ();
                n++;
            }
        }
        x /= n;
        z /= n;
        c.at = new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z)), z);
        c.yaw = (float) Math.toDegrees(Math.atan2(-fx, fz));
    }

    private List<AbstractRecruitEntity> cardSoldiers(Enlisted e, Card c) {
        List<AbstractRecruitEntity> soldiers = new ArrayList<>();
        for (Unit u : e.units) {
            if (u.card == c) {
                soldiers.addAll(soldiersOf(u));
            }
        }
        return soldiers;
    }

    /**
     * The living enemy block whose middle is nearest a place, if one is within {@link #ATTACK_PICK}; at sea, the enemy
     * ship whose hull the place is on (sending a ship there boards it).
     */
    @Nullable
    private FieldBlock enemyBlockAt(int side, Vec3 place) {
        FieldBlock best = null;
        double bestD = ATTACK_PICK;
        Point at = new Point(place.x, place.z);
        for (FieldBlock b : field.army(1 - side).blocks()) {
            if (b.alive() > 0 && b.afloat() && b == field.holder(b)
                    && FieldBattle.onHull(at, b.pos(), b.facingX(), b.facingZ(), b.hull())) {
                return b;
            }
        }
        for (FieldBlock b : field.army(1 - side).blocks()) {
            double d = b.pos().distanceTo(at);
            if (b.alive() > 0 && d <= bestD) {
                bestD = d;
                best = b;
            }
        }
        return best;
    }

    /** Rally: every soldier of the player's side about them takes heart, and the blocks about them can't rout a while. */
    private void rally(Enlisted e, ServerPlayer player) {
        long now = level.getGameTime();
        if (now < e.rallyAt) {
            player.displayClientMessage(Component.literal(say("rally_wait", "seconds", (e.rallyAt - now) / 20)), true);
            return;
        }
        e.rallyAt = now + RALLY_COOLDOWN;
        hearten(e.side, player.position(), RALLY_REACH);
        player.displayClientMessage(Component.literal(say("rally")), true);
    }

    /** Lead charge, off cooldown: these units take heart and can't rout a while, and the player gets a burst of speed. */
    private boolean lead(Enlisted e, List<Unit> us, ServerPlayer player) {
        long now = level.getGameTime();
        if (now < e.leadAt) {
            player.displayClientMessage(Component.literal(say("lead_wait", "seconds", (e.leadAt - now) / 20)), true);
            return false;
        }
        e.leadAt = now + LEAD_COOLDOWN;
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, 200, 1));
        for (Unit u : us) {
            u.block.rally(field.seconds() + FieldRules.RALLIED_SECONDS);
            soldiersOf(u).forEach(s -> s.setMoral(100));
        }
        player.displayClientMessage(Component.literal(say("lead")), true);
        return true;
    }

    /** The side's soldiers (real ones in morale, every block by its middle) within reach of a place take heart. */
    private void hearten(int side, Vec3 at, double reach) {
        for (Live l : live.values()) {
            if (l.block.side() != side) {
                continue;
            }
            for (AbstractRecruitEntity s : l.soldiers) {
                if (s != null && s.isAlive() && s.position().distanceTo(at) <= reach) {
                    s.setMoral(Math.min(100, s.getMorale() + 40));
                }
            }
        }
        for (FieldBlock b : field.army(side).blocks()) {
            if (b.alive() > 0 && b.pos().distanceTo(new Point(at.x, at.z)) <= reach) {
                b.rally(field.seconds() + FieldRules.RALLIED_SECONDS);
            }
        }
    }

    private void order(Enlisted e, Unit u, UnitOrder order, ServerPlayer player) {
        List<AbstractRecruitEntity> soldiers = soldiersOf(u);
        if (order != UnitOrder.SHIELDS_UP && order != UnitOrder.SHIELDS_DOWN) {
            u.card.target = null;
            u.card.ram = false;
        }
        switch (order) {
            case FOLLOW -> {
                u.mode = UnitMode.FOLLOW;
                u.placed.clear();
            }
            case HOLD -> {
                if (u.mode != UnitMode.HOLD || u.card.at == null) {
                    u.card.at = centreOf(cardSoldiers(e, u.card), player.position());
                    u.card.yaw = u.mode == UnitMode.MOVE ? u.card.yaw : e.formYaw;
                }
                u.mode = UnitMode.HOLD;
                u.replace = true;
                u.placed.clear();
            }
            case CHARGE -> {
                u.mode = UnitMode.CHARGE;
                u.placed.clear();
                for (AbstractRecruitEntity s : soldiers) {
                    s.setFollowState(0);
                    s.holdFormation = false;
                    s.isInFormation = false;
                    s.setAggroState(1);
                }
            }
            case SHIELDS_UP, SHIELDS_DOWN -> u.shields = order == UnitOrder.SHIELDS_UP;
            default -> {
            }
        }
        if (u.mode != UnitMode.CHARGE) {
            for (AbstractRecruitEntity s : soldiers) {
                s.setAggroState(0);
            }
        }
    }

    private static Vec3 centreOf(List<AbstractRecruitEntity> soldiers, Vec3 otherwise) {
        if (soldiers.isEmpty()) {
            return otherwise;
        }
        double x = 0;
        double z = 0;
        for (AbstractRecruitEntity s : soldiers) {
            x += s.getX();
            z += s.getZ();
        }
        return new Vec3(x / soldiers.size(), soldiers.get(0).getY(), z / soldiers.size());
    }

    /** What the battle screen shows of a player's units: number, size, where, how, and their card. */
    /** The wind's way in the battle now (toward, as an angle), if it is fought with ships; NaN otherwise. */
    public static float wind() {
        RecruitsBattle battle = current;
        return battle == null || battle.field.type() != BattleType.OCEAN && battle.field.type() != BattleType.AMPHIBIOUS
                ? Float.NaN : (float) battle.field.wind();
    }

    public static List<ConquestNetwork.UnitInfo> unitInfo(ServerPlayer player) {
        RecruitsBattle battle = current;
        List<ConquestNetwork.UnitInfo> info = new ArrayList<>();
        Enlisted e = battle == null ? null : battle.enlisted.get(player.getUUID());
        if (e == null) {
            info.addAll(AirshipLink.unitInfo(player)); // its board's airships, battle or none
            return info;
        }
        for (Unit u : e.units) {
            List<AbstractRecruitEntity> soldiers = battle.soldiersOf(u);
            // Before its soldiers are real (or given), a unit is shown as its block: where it stands, how many it has.
            boolean real = !u.ids.isEmpty();
            Vec3 c = centreOf(soldiers, new Vec3(u.block.pos().x(), player.getY(), u.block.pos().z()));
            boolean fighting = u.block.inMelee() || soldiers.stream().anyMatch(s -> s.getTarget() != null && s.getTarget().isAlive()
                    && s.getTarget().distanceToSqr(s) < 16);
            boolean tired = u.block.fightSeconds() >= FieldRules.ROTATE_SECONDS / 2;
            info.add(new ConquestNetwork.UnitInfo(u.number, real ? soldiers.size() : u.block.alive(), real ? u.ids.size() : u.block.started(), c.x, c.z, u.mode.ordinal(),
                    u.card.shape.ordinal(), u.shields, battle.mainColorOf(e.side), u.card.id, u.card.parent >= 0, u.block.wing(),
                    u.block.arm().ordinal(), fighting, tired, soldiers.stream().mapToInt(AbstractRecruitEntity::getId).toArray(), u.block.id(),
                    battle.field.moraleOf(u.block), Double.NaN, "", new float[0]));
        }
        info.addAll(AirshipLink.unitInfo(player)); // last: the screen takes its army colour from the first unit
        return info;
    }

    private int mainColorOf(int side) {
        return mainColor(sides[side].faction);
    }

    // ---- blows on figures: soldiers that are only numbers ----

    /** Soldier {@code i} of an enemy block, standing at {@code at} as a figure. */
    private record Figure(FieldBlock block, int index, Point at) {
    }

    /** Enemy blocks near a point (by where they stand), to look for figures among. */
    private List<FieldBlock> enemyBlocksNear(int side, Vec3 at, double reach) {
        List<FieldBlock> near = new ArrayList<>();
        if (faded[1 - side]) {
            return near;
        }
        for (FieldBlock b : field.army(1 - side).blocks()) {
            if (b.alive() > 0 && b.pos().distanceTo(new Point(at.x, at.z)) <= reach + BLOCK_REACH) {
                near.add(b);
            }
        }
        return near;
    }

    /** The nearest enemy figure (not a real soldier) within {@code reach} of a point, among {@code blocks}. */
    @Nullable
    private Figure nearestFigure(List<FieldBlock> blocks, Vec3 at, double reach) {
        Figure best = null;
        double bestDistance = reach;
        for (FieldBlock b : blocks) {
            float[] health = b.health();
            Point front = front(b, health);
            Live l = live.get(b);
            for (int i = 0; i < health.length; i++) {
                if (health[i] <= 0 || l != null && l.soldiers[i] != null) {
                    continue;
                }
                Point p = slot(b, front, i);
                double d = Math.hypot(p.x() - at.x, p.z() - at.z);
                if (d <= bestDistance) {
                    bestDistance = d;
                    best = new Figure(b, i, p);
                }
            }
        }
        return best;
    }

    /**
     * Each second: a player's soldiers with nobody real at hand strike an enemy figure within their reach, as hard as
     * they hit (a cavalry player's riders harder at a gallop, with their momentum).
     */
    private void strikeFigures(Enlisted e, ServerPlayer player) {
        if (!mayFight(e.side)) {
            return;
        }
        List<FieldBlock> near = enemyBlocksNear(e.side, player.position(), FIGURE_SEARCH);
        if (near.isEmpty()) {
            return;
        }
        for (Unit u : e.units) {
            for (AbstractRecruitEntity s : soldiersOf(u)) {
                LivingEntity target = s.getTarget();
                if (target != null && target.isAlive() && target.distanceToSqr(s) < 9) {
                    continue;
                }
                Figure f = nearestFigure(near, s.position(), SOLDIER_REACH);
                if (f == null) {
                    continue;
                }
                float damage = (float) s.getAttributeValue(Attributes.ATTACK_DAMAGE);
                if (e.job == Job.CAVALRY && galloping(s)) {
                    damage *= (float) (1 + FieldRules.CHARGE_BONUS * e.unitMomentum);
                    e.unitContact = true;
                }
                field.strikeFigure(f.block(), f.index(), damage);
                s.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(f.at().x(), s.getEyeY(), f.at().z()));
                s.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }
    }

    /** Every few ticks: a cavalry player riding at a gallop tramples the enemy figures their horse runs into. */
    private void trample() {
        long now = level.getGameTime();
        for (Enlisted e : enlisted.values()) {
            if (e.job != Job.CAVALRY || !mayFight(e.side)) {
                continue;
            }
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (player == null || player.getVehicle() == null || !galloping(player)) {
                continue;
            }
            List<FieldBlock> near = enemyBlocksNear(e.side, player.position(), TRAMPLE_REACH);
            Figure f = nearestFigure(near, player.getVehicle().position(), TRAMPLE_REACH);
            if (f == null || now - e.lastTrample < TRAMPLE_TICKS) {
                continue;
            }
            e.lastTrample = now;
            field.strikeFigure(f.block(), f.index(), (float) (TRAMPLE_DAMAGE * (1 + FieldRules.CHARGE_BONUS * e.momentum)));
            e.playerContact = true;
            e.lastCombat = now;
        }
    }

    /**
     * A player struck at a figure of formation {@code formation} near ({@code x}, {@code z}) (the client saw the swing
     * meet it): the nearest figure of that block there takes the blow, as hard as the player hits (with their charge,
     * for a cavalry player at a gallop), if it is an enemy within reach.
     */
    public static void playerStrikesFigure(ServerPlayer player, int formation, double x, double z) {
        RecruitsBattle battle = current;
        if (battle == null) {
            return;
        }
        Enlisted e = battle.enlisted.get(player.getUUID());
        int side = e != null ? e.side : -1;
        if (side < 0 || !battle.mayFight(side) || Math.hypot(player.getX() - x, player.getZ() - z) > PLAYER_FIGURE_REACH) {
            return;
        }
        FieldBlock block = null;
        for (FieldBlock b : battle.field.army(1 - side).blocks()) {
            if (b.id() == formation) {
                block = b;
            }
        }
        if (block == null || block.alive() == 0) {
            return;
        }
        Figure f = battle.nearestFigure(List.of(block), new Vec3(x, player.getY(), z), 2.5);
        if (f == null) {
            return;
        }
        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * player.getAttackStrengthScale(0.5F);
        player.resetAttackStrengthTicker();
        if (e.job == Job.CAVALRY && player.getVehicle() != null && galloping(player)) {
            damage *= (float) (1 + FieldRules.CHARGE_BONUS * e.momentum);
            e.playerContact = true;
        }
        e.lastCombat = battle.level.getGameTime();
        battle.field.strikeFigure(f.block(), f.index(), damage);
    }

    /**
     * An enlisted player's ring and beacon. The ring is their place: in their block, or in the evening and at night
     * their tent. The beacon shows the way to where an order sends them: their place while the armies deploy (whenever
     * they are more than {@link #BEACON_NEAR} from it); their tent in the pullback; the blocks they were sent to save, or
     * the block their own is sent against, in the battle. For an order, the beacon shows if the player is more than
     * {@link #BEACON_NEAR} away when it is given, goes once they get there, and shows again if they wander more than
     * {@link #BEACON_FAR} away while the order stands.
     */
    private void markers(Enlisted e, ServerPlayer player) {
        FieldBlock home = e.home;
        if (field.type() == BattleType.AIR && home.alive() > 0 && !player.isSpectator() && player.getY() < seaLine() - FELL_OFF) {
            // Gone over an airship's side: back on their own ship's deck, drifting down onto it, not 200 blocks to the ground.
            double[] ship = SableLink.shipAt(home.shipId()); // where it really is: {x, z, dirX, dirZ, deckY}
            Point spot = ship != null ? new Point(ship[0], ship[1]) : home.pos();
            double y = ship != null && !Double.isNaN(ship[4]) ? ship[4] + 1 : groundY(home, spot.x(), spot.z());
            player.teleportTo(level, spot.x(), y, spot.z(), player.getYRot(), 0);
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 20 * 5));
            player.resetFallDistance();
        }
        Vec3 ring = null;
        Vec3 beaconAt = null;
        Object key = null;
        boolean always = false;
        if ((phase == Phase.PULLBACK || phase == Phase.NIGHT) && e.tentCamp != null && e.tent >= 0) {
            ring = e.tentCamp.tentDoor(e.tent);
            if (phase == Phase.PULLBACK) {
                beaconAt = ring;
                key = TENT_ORDER;
            }
        } else if (home.alive() > 0) {
            Point spot = home.line();
            ring = new Vec3(spot.x(), groundY(home, spot.x(), spot.z()), spot.z());
            if (phase == Phase.DEPLOYMENT) {
                beaconAt = ring;
                always = true;
            } else if (phase == Phase.BATTLE && !e.support.isEmpty()) {
                Point at = middle(e.support);
                beaconAt = new Vec3(at.x(), groundY(e.support.get(0), at.x(), at.z()), at.z());
                key = e.supportKey;
            } else if (phase == Phase.BATTLE && home.strikeAt() != null && home.strikeAt().alive() > 0) {
                FieldBlock target = home.strikeAt();
                beaconAt = new Vec3(target.pos().x(), groundY(target, target.pos().x(), target.pos().z()), target.pos().z());
                key = target;
            }
        }
        boolean show = false;
        if (beaconAt != null) {
            double away = Math.hypot(player.getX() - beaconAt.x, player.getZ() - beaconAt.z);
            if (always) {
                show = away > BEACON_NEAR;
            } else {
                if (key != e.beaconKey) {
                    e.beaconKey = key;
                    e.beaconShown = away > BEACON_NEAR; // a new order: a beacon if they're not there already
                } else if (e.beaconShown && away <= BEACON_NEAR) {
                    e.beaconShown = false; // they got there
                } else if (!e.beaconShown && away > BEACON_FAR) {
                    e.beaconShown = true; // they wandered off
                }
                show = e.beaconShown;
            }
        } else {
            e.beaconKey = null;
        }
        if (ring == null) {
            ConquestNetwork.sendBattleSpot(player, false, 0, 0, 0, show, show ? beaconAt.x : 0, show ? beaconAt.y : 0, show ? beaconAt.z : 0);
        } else {
            ConquestNetwork.sendBattleSpot(player, true, ring.x, ring.y, ring.z, show, show ? beaconAt.x : 0, show ? beaconAt.y : 0,
                    show ? beaconAt.z : 0);
        }
    }

    /** The middle of some blocks, where they stand. */
    private static Point middle(List<FieldBlock> blocks) {
        double x = 0;
        double z = 0;
        for (FieldBlock b : blocks) {
            x += b.pos().x();
            z += b.pos().z();
        }
        return new Point(x / blocks.size(), z / blocks.size());
    }

    /**
     * Orders to save blocks about to break: once a second in the battle, a player with no such order (and none for the
     * last {@link #SUPPORT_REST} seconds) is sent to a block of their army within {@link #SUPPORT_REACH} that is
     * {@link #SUPPORT_RISK} of the way to routing, not one of their own. An enlisted player is told to support that
     * block; an officer is told by the wing's Marshal to save the wing's line there: that block and those beside it
     * about to break too. The order stands until the blocks steady (under {@link #SUPPORT_SAFE}), break, or
     * {@link #SUPPORT_SECONDS} pass.
     */
    private void supportOrders() {
        for (Enlisted e : enlisted.values()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (player == null) {
                continue;
            }
            if (!e.support.isEmpty()) {
                boolean broke = e.support.stream().allMatch(b -> b.alive() == 0 || b.duty() == Duty.ROUTED || b.duty() == Duty.FLEEING);
                double worst = e.support.stream().mapToDouble(field::routRisk).max().orElse(0);
                if (broke) {
                    player.sendSystemMessage(Component.literal(say("too_late")).withStyle(style -> style.withColor(color(e.side))));
                } else if (worst < SUPPORT_SAFE) {
                    player.sendSystemMessage(Component.literal(say("held")).withStyle(style -> style.withColor(color(e.side))));
                } else if (clock - e.supportSince <= SUPPORT_SECONDS) {
                    continue;
                }
                e.support.clear();
                e.supportEnded = clock;
                continue;
            }
            if (clock - e.supportEnded < SUPPORT_REST) {
                continue;
            }
            Point at = new Point(player.getX(), player.getZ());
            List<FieldBlock> risky = new ArrayList<>();
            for (FieldBlock b : field.army(e.side).blocks()) {
                if (!e.blocks.contains(b) && b.alive() > 0 && b.pos().distanceTo(at) <= SUPPORT_REACH && field.routRisk(b) >= SUPPORT_RISK) {
                    risky.add(b);
                }
            }
            if (risky.isEmpty()) {
                continue;
            }
            risky.sort(Comparator.comparingDouble(b -> b.pos().distanceTo(at)));
            FieldBlock first = risky.get(0);
            boolean winged = field.army(e.side).winged();
            String where = wingTitle(first.wing(), winged);
            if (e.rank.officer()) {
                for (FieldBlock b : risky) {
                    if (b.wing() == first.wing() && b.pos().distanceTo(first.pos()) <= SAVE_REACH) {
                        e.support.add(b);
                    }
                }
                String marshal = sides[e.side].marshals[Math.max(0, Math.min(2, first.wing()))];
                title(e, say("orders.save", "where", where));
                player.sendSystemMessage(Component.literal(say("marshal_says", "name", marshal)).withStyle(style -> style.withColor(color(e.side)))
                        .append(Component.literal(say("save_marshal", "rank", e.rank.title(), "count", e.support.size(), "where", where)).withStyle(net.minecraft.ChatFormatting.WHITE)));
            } else {
                e.support.add(first);
                title(e, say("orders.support", "where", where));
                player.sendSystemMessage(Component.literal(say("save_soldier", "where", where))
                        .withStyle(style -> style.withColor(color(e.side))));
            }
            e.supportKey = new Object();
            e.supportSince = clock;
        }
    }

    /** The battle is over or cleared: enlisted players lose their ring. */
    private void dismissEnlisted() {
        for (Enlisted e : enlisted.values()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (player != null) {
                ConquestNetwork.sendBattleSpot(player, false, 0, 0, 0);
            }
            unkitPlayer(player, e);
            removeMessenger(e);
            if (RecruitEvents.recruitsGroupsManager != null) {
                for (Unit u : e.units) {
                    if (u.group != null) {
                        RecruitEvents.recruitsGroupsManager.removeGroup(u.group);
                    }
                }
                if (player != null) {
                    RecruitEvents.recruitsGroupsManager.broadCastGroupsToPlayer(player);
                }
            }
        }
        enlisted.clear();
        commanded.clear();
    }

    /** A real block's soldiers report to the numbers: where the block stands and each soldier's health. */
    private void readBack(Live l) {
        FieldBlock block = l.block;
        float[] health = new float[l.soldiers.length];
        float[] known = block.health();
        // Where the front stands, as each real soldier has it from its place in the ranks; the block's position is
        // the middle of all its soldiers, real or not (just their middle, when all are real).
        double x = 0;
        double z = 0;
        int n = 0;
        boolean lost = false;
        for (int i = 0; i < l.soldiers.length; i++) {
            AbstractRecruitEntity s = l.soldiers[i];
            if (s == null || s.isRemoved() && s.isAlive()) {
                // Never spawned, or gone without dying (unloaded): keep what the numbers last knew.
                health[i] = known[i];
                lost |= s != null;
                continue;
            }
            if (s.isAlive()) {
                health[i] = s.getHealth();
                Entity feet = s.getVehicle() != null ? s.getVehicle() : s;
                Point front = BattlePlan.place(new Point(feet.getX(), feet.getZ()), block.facingX(), block.facingZ(),
                        -slotRight(block, i), -slotBack(block, i));
                x += front.x();
                z += front.z();
                n++;
            }
        }
        Point pos = block.pos();
        if (n > 0) {
            double right = 0;
            double back = 0;
            int all = 0;
            for (int i = 0; i < health.length; i++) {
                if (health[i] > 0) {
                    right += slotRight(block, i);
                    back += slotBack(block, i);
                    all++;
                }
            }
            pos = BattlePlan.place(new Point(x / n, z / n), block.facingX(), block.facingZ(), right / Math.max(1, all), back / Math.max(1, all));
        }
        double[] ship = block.afloat() ? SableLink.shipAt(block.shipId()) : null;
        if (ship != null) {
            pos = new Point(ship[0], ship[1]); // aboard, where its ship is: its unit's blocks share it, each on its own part of the deck
        }
        field.sync(block, pos, health);
        block.setReal(n);
        if (lost) {
            dematerialise(l);
        }
    }

    /**
     * The arrows archers loosed as numbers this second, for clients to draw in flight. A block part real shoots real
     * arrows from its real archers; only its figures' share is drawn.
     */
    /**
     * A far airship's shots at a real ship near a player become real Big Cannons shells for their last {@link
     * rafasconquest.battle.FieldRules#SHELL_HANDOFF} blocks: fired from there along the line of fire at a spot on its
     * hull, so they strike as real shells do. The client stops drawing the drawn shell at the same point.
     */
    private void realShells(FieldBlock archers, FieldBlock target, int shots) {
        FieldBlock ship = field.holder(target);
        double[] at = SableLink.onDeck(ship.shipId(), 0, 0);
        double[] them = SableLink.shipAt(archers.shipId());
        Point shooter = them != null ? new Point(them[0], them[1]) : archers.pos();
        if (at == null || level.getNearestPlayer(at[0], at[1], at[2], rafasconquest.battle.FieldRules.SHELL_SEEN, false) == null) {
            return; // nobody near enough to see it: drawn only
        }
        double dx = shooter.x() - at[0], dz = shooter.z() - at[2], d = Math.max(1, Math.hypot(dx, dz));
        Vec3 from = new Vec3(at[0] + dx / d * rafasconquest.battle.FieldRules.SHELL_HANDOFF, at[1] + 2,
                at[2] + dz / d * rafasconquest.battle.FieldRules.SHELL_HANDOFF);
        for (int s = 0; s < shots; s++) {
            // Somewhere along its hull, as the drawn shots fall over a ship's length.
            double[] hit = SableLink.onDeck(ship.shipId(), (level.random.nextDouble() - 0.5) * ship.hull().width,
                    (level.random.nextDouble() - 0.5) * ship.hull().length);
            if (hit != null) {
                CannonLink.strike(level, from, Vec3.ZERO, new Vec3(hit[0], hit[1], hit[2]), false, 1);
            }
        }
    }

    private void sendVolleys() {
        List<FieldBattle.Volley> volleys = field.volleys();
        if (volleys.isEmpty() || level.players().isEmpty()) {
            return;
        }
        int[] from = new int[volleys.size()];
        int[] to = new int[volleys.size()];
        int[] shots = new int[volleys.size()];
        int[] arms = new int[volleys.size()];
        int n = 0;
        for (FieldBattle.Volley v : volleys) {
            FieldBlock archers = v.archers();
            int figures = archers.alive() - (archers.live() ? archers.real() : 0);
            // An engine's few shots are drawn whole unless its crew is all real (then Siegeworks itself shoots).
            int drawn = archers.alive() == 0 ? 0 : archers.machine() != null ? (figures > 0 ? v.shots() : 0)
                    : (int) Math.round(v.shots() * (double) figures / archers.alive());
            if (drawn > 0 && FieldBattle.airship(archers)) {
                realShells(archers, v.target(), drawn);
            }
            // A real airship's own crews fire (0 drawn), but its far copy still lays its guns and turrets at the target.
            if (drawn > 0 || FieldBattle.airship(archers)) {
                from[n] = archers.id();
                to[n] = v.target().id();
                shots[n] = drawn;
                arms[n] = (v.gun() != null ? BattlePlan.Arm.of(v.gun()) : archers.arm()).ordinal(); // a gunship's broadside: its gun's
                n++;
            }
        }
        if (n > 0) {
            ConquestNetwork.sendVolleys(level.players(), new ConquestNetwork.Volleys(java.util.Arrays.copyOf(from, n),
                    java.util.Arrays.copyOf(to, n), java.util.Arrays.copyOf(shots, n), java.util.Arrays.copyOf(arms, n)));
        }
    }

    /**
     * Charging cavalry that struck foot soldiers this second with momentum to spare (its charge not broken on a braced
     * wall), for clients to throw some of the struck figures through the air.
     */
    private void sendChargeHits() {
        if (level.players().isEmpty()) {
            return;
        }
        List<Integer> cavalry = new ArrayList<>();
        List<Integer> struck = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            for (FieldBlock b : field.army(side).blocks()) {
                FieldBlock foe = b.contactFoe();
                if (b.arm().mounted() && b.charged() && !b.afloat() && b.momentum() > 0 && foe != null
                        && !foe.arm().mounted() && foe.alive() > 0) {
                    cavalry.add(b.id());
                    struck.add(foe.id());
                }
            }
        }
        if (!cavalry.isEmpty()) {
            ConquestNetwork.sendChargeHits(level.players(), new ConquestNetwork.ChargeHits(
                    cavalry.stream().mapToInt(Integer::intValue).toArray(), struck.stream().mapToInt(Integer::intValue).toArray()));
        }
    }

    /**
     * The general sounds the horn for a big decision (the advance, a cavalry charge or recall, a wall, the general
     * charging, the final charge): the faction's own goat horn, heard far across the field. At most one every
     * {@link #HORN_SECONDS}; a fallen general sounds none.
     */
    private void soundHorn(int side, HornCall call) {
        FieldBlock commander = field.army(side).commander();
        if (commander == null || commander.alive() == 0 || field.seconds() - lastHorn[side] < HORN_SECONDS) {
            return;
        }
        lastHorn[side] = field.seconds();
        Live real = live.get(commander);
        List<AbstractRecruitEntity> soldiers = real == null ? List.of() : real.living();
        double x = soldiers.isEmpty() ? commander.pos().x() : soldiers.get(0).getX();
        double z = soldiers.isEmpty() ? commander.pos().z() : soldiers.get(0).getZ();
        double y = soldiers.isEmpty() ? groundY(commander, x, z) + 2 : soldiers.get(0).getEyeY();
        level.playSound(null, x, y, z, hornSound(sides[side], call), SoundSource.RECORDS, HORN_VOLUME, 1);
    }

    /** What a horn blow means; a nation's horn style has its own blows for each (most urgent last). */
    public enum HornCall {
        MOVING, RETREATING, RALLYING, ATTACKING
    }

    /** A ram's crash carries 16 times this many blocks. */
    private static final float RAM_VOLUME = 6;

    /** The horn styles shipped, each a folder of sounds/horns with a sounds.json event per {@link HornCall}. */
    public static final List<String> HORN_STYLES = List.of("kraven");

    /** The side's horn for the call: its nation's horn style, or its goat horn call when it has none. */
    private static Holder<SoundEvent> hornSound(Side side, HornCall call) {
        String style = side.faction.hornStyle();
        if (style.isEmpty()) {
            return SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(side.horn);
        }
        return Holder.direct(SoundEvent.createVariableRangeEvent(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                rafasconquest.RafasConquest.MOD_ID, "horn." + style + "." + call.name().toLowerCase(java.util.Locale.ROOT))));
    }

    /**
     * A battle soldier is hurt by another: a charging rider hits harder with its block's momentum
     * ({@link FieldRules#CHARGE_BONUS}), and a braced wall takes less from cavalry striking its front and gives it more
     * back ({@link FieldRules#BRACED_TAKES}, {@link FieldRules#BRACED_DEALS}). Soldiers near their general leading an
     * Unrelenting Charge take less ({@link FieldRules#RESOLVE_TAKES}). A horse is hurt for its rider's block.
     */
    public static float adjustDamage(LivingEntity victim, @Nullable Entity attacker, float amount) {
        RecruitsBattle battle = current;
        if (battle == null || attacker == null) {
            return amount;
        }
        Entity rider = victim.getPassengers().isEmpty() ? victim : victim.getPassengers().get(0);
        if (!battle.enlisted.isEmpty()) {
            amount = battle.unitRules(rider, attacker, amount);
        }
        Live by = battle.byEntity.get(attacker.getId());
        Live of = battle.byEntity.get(rider.getId());
        if (by != null && of != null && by.block.side() != of.block.side()) {
            battle.lastRealHurt[of.block.side()] = battle.field.seconds();
        }
        if (by == null || of == null || by.block.side() == of.block.side()) {
            return amount;
        }
        boolean byCavalry = by.block.arm().mounted();
        if (byCavalry && by.block.charged() && galloping(attacker)) {
            amount *= 1 + FieldRules.CHARGE_BONUS * by.block.momentum();
            boolean wallHolds = of.block.braced() && FieldRules.side(of.block.facingX(), of.block.facingZ(),
                    attacker.getX() - victim.getX(), attacker.getZ() - victim.getZ()) == FieldRules.Side.FRONT;
            if (!of.block.arm().mounted() && victim == rider && !wallHolds && by.block.momentum() > 0) {
                battle.throwBy(victim, attacker.getVehicle());
            }
        }
        if (byCavalry && of.block.braced() && FieldRules.side(of.block.facingX(), of.block.facingZ(),
                attacker.getX() - victim.getX(), attacker.getZ() - victim.getZ()) == FieldRules.Side.FRONT) {
            amount *= FieldRules.BRACED_TAKES;
        }
        if (by.block.braced() && of.block.arm().mounted() && FieldRules.side(by.block.facingX(), by.block.facingZ(),
                victim.getX() - attacker.getX(), victim.getZ() - attacker.getZ()) == FieldRules.Side.FRONT) {
            amount *= FieldRules.BRACED_DEALS;
        }
        if (battle.field.resolute(of.block)) {
            amount *= FieldRules.RESOLVE_TAKES;
        }
        return amount;
    }

    /** Foot soldiers struck this tick by a galloping charge, by entity id: how they fly ({@link #thrown}). */
    private final Map<Integer, Vec3> throwing = new HashMap<>();
    private long throwingTick;

    /** A galloping horse struck a foot soldier: it flies up and on, the way the horse was going. */
    private void throwBy(LivingEntity victim, Entity horse) {
        if (throwingTick != level.getGameTime()) {
            throwing.clear();
            throwingTick = level.getGameTime();
        }
        double dx = horse.getX() - horse.xo;
        double dz = horse.getZ() - horse.zo;
        double length = Math.hypot(dx, dz);
        net.minecraft.util.RandomSource random = level.getRandom();
        double on = 0.9 + random.nextDouble() * 0.6; // about 4 to 10 blocks on
        double up = 0.7 + random.nextDouble() * 0.4; // about 3 to 7 blocks up
        throwing.put(victim.getId(), new Vec3(dx / length * on, up, dz / length * on));
    }

    /**
     * How a soldier struck this tick by a galloping charge flies, in place of the game's knockback (which would keep
     * it on the ground); null if it wasn't.
     */
    @Nullable
    public static Vec3 thrown(LivingEntity victim) {
        RecruitsBattle battle = current;
        if (battle == null || battle.throwingTick != battle.level.getGameTime()) {
            return null;
        }
        return battle.throwing.remove(victim.getId());
    }

    /** Tells everyone when a general charges, or the lines stall. */
    private void announce() {
        for (int side = 0; side < 2; side++) {
            FieldArmy army = field.army(side);
            FieldBlock commander = army.commander();
            if (!chargeAnnounced[side] && commander != null && commander.charged()) {
                chargeAnnounced[side] = true;
                broadcast(sides[side].faction.name() + "'s " + chief() + " charges");
            }
        }
        if (!meleeAnnounced && field.finalMelee()) {
            meleeAnnounced = true;
            broadcast(say("stalled", "seconds", field.seconds()));
        }
    }

    private void report() {
        int liveSoldiers = 0;
        int frontRows = 0;
        for (Live l : live.values()) {
            liveSoldiers += l.living().size();
            frontRows += l.frontRow ? 1 : 0;
        }
        broadcast(String.format(Locale.ROOT,
                "[battle %ds] %s %d alive (%d reliefs), %s %d alive (%d reliefs) | %d real soldiers in %d blocks, %d fighting front to front | %s, of which battle %.1f ms/tick (numbers %.1f, switching %.1f, snapshots %.1f)",
                field.seconds(), sides[0].faction.name(), field.army(0).alive(), field.army(0).reliefs(), sides[1].faction.name(),
                field.army(1).alive(), field.army(1).reliefs(), liveSoldiers, live.size(), frontRows, window.describe(),
                perTick(ownNanos), perTick(fieldNanos), perTick(switchNanos), perTick(snapshotNanos)));
        if (field.type() == BattleType.OCEAN || field.type() == BattleType.AMPHIBIOUS) {
            // shortcut: told in the report only; give it a compass on the battle HUD if players need it at a glance.
            broadcast("[battle wind] from the " + rafasconquest.battle.Wind.from(field.wind()) + ", turning "
                    + (field.windTurn() > 0 ? "clockwise" : "anticlockwise"));
        }
        // what the battle and Sable's steps leave of the tick, for the systems line to share out
        double rest = perTick(window.total) - perTick(ownNanos) - perTick(SablePhysics.buoyancyNanos + SablePhysics.stepNanos);
        broadcast("[battle systems] " + SystemTimes.report(window.count, rest));
        String sable = SablePhysics.report(level, window.count);
        if (!sable.isEmpty()) {
            broadcast("[battle sable] " + sable);
        }
        clearTimes();
    }

    /** Starts the report's times afresh: at each report, and when the fighting begins (deployment's ticks blurred the first). */
    private void clearTimes() {
        SystemTimes.clear();
        SablePhysics.buoyancyNanos = 0;
        SablePhysics.stepNanos = 0;
        window.clear();
        ownNanos = 0;
        fieldNanos = 0;
        switchNanos = 0;
        snapshotNanos = 0;
    }

    /** Nanoseconds spent since the last report, as milliseconds a tick. */
    private double perTick(long nanos) {
        return window.count == 0 ? 0 : nanos / 1e6 / window.count;
    }

    private void end() {
        over = true;
        unpin(Set.of());
        DistantGeneration.resume();
        FieldBattle.Outcome outcome = field.outcome();
        for (Live l : live.values()) {
            l.living().forEach(s -> s.setTarget(null));
        }
        String result;
        if (outcome.winner() < 0) {
            result = outcome.result();
        } else if (!field.army(1 - outcome.winner()).generalAlive()) {
            Side loser = sides[1 - outcome.winner()];
            result = say("result_general_fell", "winner", describe(outcome.winner()), "nation", loser.faction.name(),
                    "title", chief(), "general", loser.general.name());
        } else {
            result = say("result_routs", "winner", describe(outcome.winner()), "loser", describe(1 - outcome.winner()));
        }
        broadcast(say("over", "name", name, "seconds", outcome.seconds(), "result", result,
                "nation_a", sides[0].faction.name(), "alive_a", field.army(0).alive(), "started_a", field.army(0).started(),
                "nation_b", sides[1].faction.name(), "alive_b", field.army(1).alive(), "started_b", field.army(1).started(), "whole", whole.describe()));
        for (int side = 0; side < 2; side++) {
            FieldArmy army = field.army(side);
            broadcast(say("over_side", "title", chief(), "side", describe(side), "general", say(army.generalAlive() ? "general_survived" : "general_fell"),
                    "standard", say(army.standardAlive() ? "standard_flies" : "standard_fell")));
        }
        reportCalibration();
        merits(outcome);
        victory(outcome);
        rafasconquest.politics.Wars.battleOver(sides[0].faction.id(), sides[1].faction.id(), outcome.winner(),
                field.army(0).alive() / (double) Math.max(1, field.army(0).started()), field.army(1).alive() / (double) Math.max(1, field.army(1).started()));
        if (whenOver != null) {
            whenOver.accept(outcome);
        }
    }

    /** Told the outcome once the battle is over: the grand strategy map's armies take their losses. */
    @Nullable
    private Consumer<FieldBattle.Outcome> whenOver;

    public void whenOver(Consumer<FieldBattle.Outcome> then) {
        whenOver = then;
    }

    /**
     * Each enlisted player on the winning side, still alive, earns a merit: this battle, where, for which nation, and
     * which of its nobles commanded in it (its general and Marshals). A noble can reward it with land
     * ({@link rafasconquest.peerage.LandGrants}).
     */
    private void merits(FieldBattle.Outcome outcome) {
        if (outcome.winner() < 0) {
            return;
        }
        Side won = sides[outcome.winner()];
        List<String> officers = new ArrayList<>(List.of(won.general.name()));
        officers.addAll(List.of(won.marshals));
        rafasconquest.peerage.Peerage peerage = rafasconquest.peerage.Peerage.get(level.getServer());
        for (Enlisted e : enlisted.values()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (e.side != outcome.winner() || player == null || !player.isAlive()) {
                continue;
            }
            peerage.of(e.player).merits.add(new rafasconquest.peerage.Peerage.Merit(name, (int) Math.round(centre.x()), (int) Math.round(centre.z()),
                    won.faction.id().toString(), List.copyOf(officers)));
            peerage.changed();
            player.sendSystemMessage(Component.literal(say("remembered", "name", name, "nation", won.faction.name())));
        }
    }

    // ---- the phases of a battle: deployment, battle, evening pullback, night, then victory ----

    /**
     * Where a battle is in its day: deployment (the armies form up before their camps, and the war council meets),
     * the battle, the evening pullback to the camps, the night in camp, and once it is won the pursuit or the aftermath
     * (the fighting over, the beaten army about to leave the field), then done.
     */
    public enum Phase {
        DEPLOYMENT, BATTLE, PULLBACK, NIGHT, PURSUIT, AFTERMATH, DONE
    }

    public Phase phase() {
        return phase;
    }

    public int day() {
        return day;
    }

    private void setPhase(Phase next) {
        phase = next;
        phaseSince = clock;
    }

    /** The time of day, 0 (sunrise) to 23999. */
    private long dayTime() {
        return level.getDayTime() % 24000;
    }

    /** Evening: sunset has begun. */
    private boolean evening() {
        long t = dayTime();
        return t >= EVENING && t < DAWN;
    }

    private boolean nightfall() {
        long t = dayTime();
        return t >= NIGHTFALL && t < DAWN;
    }

    private boolean morning() {
        return !evening();
    }

    /** Whether a side's soldiers may fight now: anyone in battle, and the winner in a pursuit. */
    private boolean mayFight(int side) {
        return phase == Phase.BATTLE || phase == Phase.PURSUIT && side == winner;
    }

    /**
     * Each army's camp behind its side of the field: its command tent {@link #CAMP_GAP} behind the rearmost of its
     * blocks, with tents for its size behind that, in the colour nearest its uniform.
     */
    /** Where a wing's camp stands (the army's, if it has no wings): behind its rearmost block, across from its middle. */
    @Nullable
    private static Point campAt(FieldArmy army, int wing) {
        double rear = 0;
        double right = 0;
        int n = 0;
        for (FieldBlock b : army.blocks()) {
            if (army.winged() && b.wing() != wing) {
                continue;
            }
            Point at = BattlePlan.offset(army.origin(), army.facingX(), army.facingZ(), b.line());
            rear = Math.max(rear, at.z());
            right += at.x();
            n++;
        }
        return n == 0 ? null : BattlePlan.place(army.origin(), army.facingX(), army.facingZ(), right / n, rear + CAMP_GAP);
    }

    /**
     * The battle's parts for choosing its site ({@link BattleSite}): each army's wings (or the whole army, if it has
     * none), each with its blocks' places and its camp.
     */
    private static List<BattleSite.Part> siteParts(FieldBattle field) {
        List<BattleSite.Part> parts = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            FieldArmy army = field.army(side);
            int[] wings = army.winged() ? new int[]{FieldArmy.CENTRE, FieldArmy.LEFT, FieldArmy.RIGHT} : new int[]{FieldArmy.CENTRE};
            for (int wing : wings) {
                List<Point> places = new ArrayList<>();
                for (FieldBlock b : army.blocks()) {
                    if (!army.winged() || b.wing() == wing) {
                        places.add(b.line());
                    }
                }
                Point camp = campAt(army, wing);
                if (camp != null) {
                    places.add(camp);
                    parts.add(new BattleSite.Part(side, places));
                }
            }
        }
        return parts;
    }

    /** The world map's water (sea and river), in its pixels, for choosing a battle's site; off the map counts as water. */
    private static BattleSite.Water mapWater(BaseMap map) {
        int bpp = map.blocksPerPixel();
        return new BattleSite.Water() {
            @Override
            public int cell() {
                return bpp;
            }

            @Override
            public boolean wet(int cellX, int cellZ) {
                int i = map.pixelAt(cellX * bpp + bpp / 2.0, cellZ * bpp + bpp / 2.0);
                return i < 0 || map.wet()[i];
            }
        };
    }

    /**
     * The world map's land, as {@link BattleSite} sees water, for a sea battle's site: rivers count as land (only the
     * sea is in no province), and so does off the map.
     */
    private static BattleSite.Water mapLand(BaseMap map) {
        int bpp = map.blocksPerPixel();
        return new BattleSite.Water() {
            @Override
            public int cell() {
                return bpp;
            }

            @Override
            public boolean wet(int cellX, int cellZ) {
                int i = map.pixelAt(cellX * bpp + bpp / 2.0, cellZ * bpp + bpp / 2.0);
                return i < 0 || !map.wet()[i] || map.provinces()[i] != rafasconquest.core.ProvinceMap.WATER;
            }
        };
    }

    private void buildCamps() {
        for (int side = 0; side < 2; side++) {
            if (field.afloat(side) || field.type() == BattleType.AIR) {
                continue; // a fleet (or an air fleet) has no camp: it sleeps aboard
            }
            if (side == 1 && works != null) {
                continue; // a besieged garrison sleeps in its own walls
            }
            if (works != null) {
                buildSiegeCamps();
                continue;
            }
            FieldArmy army = field.army(side);
            int[] wings = army.winged() ? new int[]{FieldArmy.CENTRE, FieldArmy.LEFT, FieldArmy.RIGHT} : new int[]{FieldArmy.CENTRE};
            for (int wing : wings) {
                Point at = campAt(army, wing);
                if (at == null) {
                    continue;
                }
                int tents = tentsFor(army, wing);
                loadGround(at);
                // its tents go up over the next ticks ({@link #pitchTents}): their ground stays held till then
                for (Point p : WarCamp.ground(at, army.facingX(), army.facingZ(), tents, wing == FieldArmy.CENTRE)) {
                    groundReady(p);
                }
                WarCamp camp = WarCamp.build(level, at, army.facingX(), army.facingZ(), tents, nearestDye(sides[side].uniform),
                        sides[side].banner, wing == FieldArmy.CENTRE);
                if (wing == FieldArmy.CENTRE) {
                    camps[side] = camp;
                } else {
                    wingCamps[side][wing] = camp;
                }
                spawnGuards(side, camp);
            }
        }
        handCamps();
    }

    /**
     * A besieging army camps behind each of its forces at the walls ({@link rafasconquest.battle.Siege.Front}), facing
     * its wall: the main attack's camp holds the command tent.
     */
    private void buildSiegeCamps() {
        List<rafasconquest.battle.Siege.Front> fronts = field.siege().fronts();
        for (int i = 0; i < fronts.size(); i++) {
            rafasconquest.battle.Siege.Front f = fronts.get(i);
            Point at = f.campSpot(CAMP_GAP);
            if (at == null) {
                continue;
            }
            int tents = tentsFor(f);
            boolean command = i == 0;
            loadGround(at);
            for (Point p : WarCamp.ground(at, -f.outX(), -f.outZ(), tents, command)) {
                groundReady(p);
            }
            WarCamp camp = WarCamp.build(level, at, -f.outX(), -f.outZ(), tents, nearestDye(sides[0].uniform), sides[0].banner, command);
            if (command) {
                camps[0] = camp;
            } else {
                frontCamps.put(i, camp);
            }
            spawnGuards(0, camp);
        }
    }

    /** How many small tents a besieging force's camp has, as {@link #tentsFor(FieldArmy, int)}. */
    private static int tentsFor(rafasconquest.battle.Siege.Front f) {
        int soldiers = f.blocks().stream().mapToInt(FieldBlock::started).sum();
        return Math.max(MIN_TENTS, Math.min(MAX_TENTS, soldiers / SOLDIERS_PER_TENT));
    }

    /** How many small tents a wing's camp has: one per {@link #SOLDIERS_PER_TENT} soldiers, within bounds. */
    private static int tentsFor(FieldArmy army, int wing) {
        int soldiers = 0;
        for (FieldBlock b : army.blocks()) {
            if (!army.winged() || b.wing() == wing) {
                soldiers += b.started();
            }
        }
        return Math.max(MIN_TENTS, Math.min(MAX_TENTS, soldiers / SOLDIERS_PER_TENT));
    }

    /** Puts up one more small tent in each camp still pitching. */
    private void pitchTents() {
        for (int side = 0; side < 2; side++) {
            if (camps[side] != null) {
                camps[side].pitchTents(1);
            }
            for (WarCamp camp : wingCamps[side]) {
                if (camp != null) {
                    camp.pitchTents(1);
                }
            }
        }
        for (WarCamp camp : frontCamps.values()) {
            camp.pitchTents(1);
        }
    }

    /** Tells the field where each camp stands: its shattered blocks retreat there. */
    private void handCamps() {
        for (int side = 0; side < 2; side++) {
            for (int wing = 0; wing < 3; wing++) {
                WarCamp camp = wing == FieldArmy.CENTRE ? camps[side] : wingCamps[side][wing];
                if (camp != null) {
                    Vec3 at = camp.entrance();
                    field.setCamp(side, wing, new Point(at.x, at.z));
                }
            }
        }
        if (field.siege() != null) {
            // Each besieging force falls back to its own camp.
            List<rafasconquest.battle.Siege.Front> fronts = field.siege().fronts();
            for (int i = 0; i < fronts.size(); i++) {
                WarCamp camp = i == 0 ? camps[0] : frontCamps.get(i);
                if (camp != null) {
                    Vec3 at = camp.entrance();
                    fronts.get(i).setCamp(new Point(at.x, at.z));
                }
            }
        }
    }

    /** The way into a faction's command tent in the battle on now; null if it has no camp up. */
    @Nullable
    public static Vec3 commandTent(UUID faction) {
        if (current == null || current.over) {
            return null;
        }
        for (int side = 0; side < 2; side++) {
            if (current.sides[side].faction.id().equals(faction) && current.camps[side] != null) {
                return current.camps[side].entrance();
            }
            if (side == 1 && current.hall != null && current.sides[side].faction.id().equals(faction)) {
                return current.hall;
            }
        }
        return null;
    }

    /** Whether a player stands in a command tent where the war council meets, in the battle on now. */
    public static boolean inCouncilTent(ServerPlayer player) {
        if (current == null || current.over || player.level() != current.level) {
            return false;
        }
        for (WarCamp camp : current.camps) {
            if (camp != null && camp.inCouncilTent(player.blockPosition())) {
                return true;
            }
        }
        return current.hall != null && player.position().distanceTo(current.hall) <= HALL_REACH;
    }

    /** In a siege, a player this close to where the defenders' council stands is at it. */
    private static final double HALL_REACH = 6;

    /**
     * Where the defenders' council stands in a siege: on the ground floor of the hall the survey names (the barracks,
     * or the castle's keep): going down from its roof, the lowest open place before solid ground; null in other battles.
     */
    @Nullable
    private Vec3 hallFloor() {
        if (survey == null) {
            return null;
        }
        Point at = survey.plan().hall();
        loadGround(at);
        BlockPos top = ground(at);
        BlockPos lowest = top;
        int solid = 0;
        for (BlockPos p = top; p.getY() > level.getMinBuildHeight() + 1 && solid < 4; p = p.below()) {
            boolean open = level.getBlockState(p).getCollisionShape(level, p).isEmpty();
            solid = open ? 0 : solid + 1;
            if (open && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                    && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
                lowest = p;
            }
        }
        return Vec3.atBottomCenterOf(lowest);
    }

    /** The camp a player of a wing sleeps in: their wing's, else the general's. */
    @Nullable
    private WarCamp campOf(int side, int wing) {
        WarCamp camp = wing >= 0 && wing < 3 ? wingCamps[side][wing] : null;
        return camp != null ? camp : camps[side];
    }

    /** The dye colour nearest an RGB colour, for a camp's wool. */
    private static DyeColor nearestDye(int rgb) {
        DyeColor best = DyeColor.WHITE;
        double bestDistance = Double.MAX_VALUE;
        for (DyeColor d : DyeColor.values()) {
            int c = d.getFireworkColor();
            double dr = (c >> 16 & 255) - (rgb >> 16 & 255);
            double dg = (c >> 8 & 255) - (rgb >> 8 & 255);
            double db = (c & 255) - (rgb & 255);
            double distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = d;
            }
        }
        return best;
    }

    /** Ten heavy infantry stand guard at the command tent's entrance, facing out, as long as the camp stands. */
    private void spawnGuards(int side, WarCamp camp) {
        for (Vec3 at : camp.guardSpots()) {
            AbstractRecruitEntity guard = campFigure(ModEntityTypes.RECRUIT_SHIELDMAN.get(), side, Role.SOLDIER, at, camp.yaw(0),
                    null);
            if (guard != null) {
                equip(guard, EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                equip(guard, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                equip(guard, EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
                equip(guard, EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
                equip(guard, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
                equip(guard, EquipmentSlot.OFFHAND, bannerShield(sides[side]));
                wear(guard, sides[side], rafasconquest.gear.Armoury.Kit.GUARD);
                campFolk.computeIfAbsent(side, s -> new ArrayList<>()).add(guard.getUUID());
            }
        }
    }

    /**
     * The war council stands in each command tent while the armies deploy: the general behind the command table,
     * the Marshals of the left and right wings either side of it, facing it.
     */
    private void spawnCouncil() {
        dismissCouncil();
        council.onSpeak = this::spoke;
        for (int side = 0; side < 2; side++) {
            WarCamp camp = camps[side];
            if (camp == null) {
                continue;
            }
            Side s = sides[side];
            AbstractRecruitEntity general = campFigure(ModEntityTypes.RECRUIT.get(), side, Role.GENERAL, camp.generalSpot(),
                    camp.yaw(0), say("camp_general", "name", s.general.name()));
            AbstractRecruitEntity left = campFigure(ModEntityTypes.RECRUIT.get(), side, Role.GUARD, camp.leftMarshalSpot(),
                    camp.yaw(1), say("camp_marshal", "name", s.marshals[0]));
            AbstractRecruitEntity right = campFigure(ModEntityTypes.RECRUIT.get(), side, Role.GUARD, camp.rightMarshalSpot(),
                    camp.yaw(3), say("camp_marshal", "name", s.marshals[2]));
            String[] roles = {"general", "left", "right"};
            AbstractRecruitEntity[] council = {general, left, right};
            for (int i = 0; i < council.length; i++) {
                if (council[i] != null) {
                    councillors.put(council[i].getUUID(), side);
                    councilRoles.put(council[i].getUUID(), roles[i]);
                }
            }
            vassalOfficers(side, camp);
        }
        // A besieged garrison pitches no camp: its council meets in its hall, the general in the middle.
        hall = hallFloor();
        if (hall != null) {
            Side s = sides[1];
            String[] roles = {"general", "left", "right"};
            Vec3[] spots = {hall, hall.add(2, 0, 0), hall.add(-2, 0, 0)};
            String[] names = {say("camp_general", "name", s.general.name()), say("camp_marshal", "name", s.marshals[0]),
                    say("camp_marshal", "name", s.marshals[2])};
            for (int i = 0; i < 3; i++) {
                AbstractRecruitEntity figure = campFigure(ModEntityTypes.RECRUIT.get(), 1, i == 0 ? Role.GENERAL : Role.GUARD, spots[i],
                        i == 0 ? 0 : i == 1 ? 90 : -90, names[i]);
                if (figure != null) {
                    councillors.put(figure.getUUID(), 1);
                    councilRoles.put(figure.getUUID(), roles[i]);
                }
            }
        }
    }

    /** How many vassal officers stand in a command tent, in a row facing the general from the entrance side. */
    private static final int VASSAL_OFFICERS = 9;

    /**
     * The officers among the vassals of this side's players (a town's lord or higher: Major to Marshal) stand in its
     * command tent with the council, each as their job's kind of soldier. Enlisted vassals (castle lords, Captains) lead
     * in the field and are not here.
     */
    private void vassalOfficers(int side, WarCamp camp) {
        rafasconquest.map.BaseMap map = ConquestRuntime.map();
        if (map == null) {
            return;
        }
        rafasconquest.peerage.Peerage peerage = rafasconquest.peerage.Peerage.get(level.getServer());
        int n = 0;
        for (ServerPlayer player : level.players()) {
            if (player.getTeam() == null || !player.getTeam().getName().equals(sides[side].team.getName())) {
                continue;
            }
            rafasconquest.peerage.Peerage.Peer peer = peerage.of(player.getUUID());
            for (int v : peer.vassals) {
                if (v < 0 || v >= map.realm().people().size() || n >= VASSAL_OFFICERS) {
                    continue;
                }
                Rank rank = rafasconquest.peerage.Retinues.rank(map.realm(), v);
                if (!rank.officer()) {
                    continue;
                }
                Job job = peer.vassalJobs.getOrDefault(v, Job.HEAVY_INFANTRY);
                int r = n - VASSAL_OFFICERS / 2; // -4 .. 4, a block apart
                AbstractRecruitEntity officer = campFigure(jobType(job), side, Role.GUARD, camp.spot(r, 3), camp.yaw(2),
                        rank.title() + " " + map.realm().people().get(v).name());
                if (officer != null) {
                    councillors.put(officer.getUUID(), side);
                    councilRoles.put(officer.getUUID(), "vassal:" + v + ":" + player.getUUID());
                    n++;
                }
            }
        }
    }

    /** How long one of the council keeps looking at a player who spoke to them, in ticks, and how near they must stay. */
    private static final int LISTEN_TICKS = 600;
    private static final double LISTEN_REACH = 8;
    /** How long the council keeps looking at whoever last spoke at the meeting, in ticks. */
    private static final int SPEAKING_TICKS = 100;

    /** A player begins a talk with one of the council, one on one: only they look at the player. */
    private void listen(Entity figure, ServerPlayer player) {
        Integer side = councillors.get(figure.getUUID());
        if (side != null) {
            speaking.remove(side);
        }
        listening.put(figure.getUUID(), new Object[]{player.getUUID(), level.getGameTime() + LISTEN_TICKS});
    }

    /**
     * One of the council said a line to a player. Their own one-on-one talk goes on as it was; anyone else speaking
     * makes it a meeting: the speaker looks at the player, and the rest of the council at the speaker.
     */
    private void spoke(ServerPlayer player, int entity) {
        Entity figure = level.getEntity(entity);
        Integer side = figure == null ? null : councillors.get(figure.getUUID());
        if (side == null) {
            return; // not one of the council (a messenger)
        }
        Object[] one = listening.get(figure.getUUID());
        if (one != null && one[0].equals(player.getUUID())) {
            one[1] = level.getGameTime() + LISTEN_TICKS;
            return;
        }
        listening.keySet().removeIf(id -> side.equals(councillors.get(id)));
        speaking.put(side, new Object[]{figure.getUUID(), player.getUUID(), level.getGameTime() + SPEAKING_TICKS});
    }

    /** The entity id of the council figure of {@code side} whose role starts so ("general", "vassal:12:"), or -1. */
    private int figure(int side, String role) {
        for (Map.Entry<UUID, String> r : councilRoles.entrySet()) {
            Entity e = r.getValue().startsWith(role) && Integer.valueOf(side).equals(councillors.get(r.getKey())) ? level.getEntity(r.getKey()) : null;
            if (e != null) {
                return e.getId();
            }
        }
        return -1;
    }

    /**
     * Where each of the council looks: one in a talk with a player, at them; at a meeting, the speaker at the player
     * and the rest at the speaker; otherwise at the map on the command table between them.
     */
    private void turnToListeners() {
        long now = level.getGameTime();
        speaking.values().removeIf(s -> now > (long) s[2]);
        for (Map.Entry<UUID, Integer> c : councillors.entrySet()) {
            Entity figure = level.getEntity(c.getKey());
            WarCamp camp = camps[c.getValue()];
            if (figure == null || camp == null) {
                continue;
            }
            Vec3 target = null;
            Object[] one = listening.get(c.getKey());
            if (one != null) {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer((UUID) one[0]);
                if (player == null || now > (long) one[1] || player.distanceTo(figure) > LISTEN_REACH) {
                    listening.remove(c.getKey());
                } else {
                    target = player.getEyePosition();
                }
            }
            Object[] meeting = speaking.get(c.getValue());
            if (target == null && meeting != null) {
                if (meeting[0].equals(c.getKey())) {
                    ServerPlayer player = level.getServer().getPlayerList().getPlayer((UUID) meeting[1]);
                    target = player == null ? null : player.getEyePosition();
                } else {
                    Entity speaker = level.getEntity((UUID) meeting[0]);
                    target = speaker == null ? null : speaker.getEyePosition();
                }
            }
            if (target == null) {
                target = camp.spot(0, 0).add(0, 1, 0); // the map on the command table
            }
            lookAt(figure, target);
        }
    }

    private static void lookAt(Entity figure, Vec3 target) {
        double dx = target.x - figure.getX();
        double dz = target.z - figure.getZ();
        double dy = target.y - figure.getEyeY();
        if (dx * dx + dz * dz < 0.01) {
            return;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        figure.setYRot(yaw);
        figure.setYHeadRot(yaw);
        figure.setYBodyRot(yaw);
        figure.setXRot(pitch);
    }

    private void dismissCouncil() {
        for (UUID id : councillors.keySet()) {
            Entity e = level.getEntity(id);
            if (e != null) {
                e.discard();
            }
        }
        councillors.clear();
        councilRoles.clear();
        listening.clear();
        speaking.clear();
        council.adjourn();
    }

    /**
     * Someone of the camp, standing still where put: not a battle soldier, never hurt, kept out of the numbers.
     * {@code name}, if given, shows above them.
     */
    @Nullable
    private AbstractRecruitEntity campFigure(EntityType<? extends AbstractRecruitEntity> type, int side, Role role, Vec3 at, float yaw,
                                            @Nullable String name) {
        AbstractRecruitEntity figure = spawn(type, sides[side], role, new Point(at.x, at.z), yaw);
        if (figure == null) {
            return null;
        }
        figure.teleportTo(at.x, at.y, at.z);
        figure.setYRot(yaw);
        figure.setYBodyRot(yaw);
        figure.setYHeadRot(yaw);
        figure.setNoAi(true);
        figure.setInvulnerable(true);
        figure.setAggroState(3);
        if (name != null) {
            figure.setCustomName(Component.literal(name).withStyle(style -> style.withColor(color(side))));
            figure.setCustomNameVisible(true);
        }
        return figure;
    }

    /** What the war council of {@code side} knows: its officers, its plan, and the enemy and their weaknesses. */
    private WarCouncil.Facts councilFacts(int side) {
        Side s = sides[side];
        Side e = sides[1 - side];
        FieldArmy enemy = field.army(1 - side);
        return new WarCouncil.Facts(side, color(side), markColor(s.faction), s.faction.name(),
                new WarCouncil.Officer("General", s.general.name(), s.traits[0], figure(side, "general")),
                new WarCouncil.Officer("Marshal", s.marshals[0], s.traits[1], figure(side, "left")),
                new WarCouncil.Officer("Marshal", s.marshals[2], s.traits[3], figure(side, "right")),
                s.general.plan(), field.army(side).alive(), e.faction.name(), e.general.name(), e.general.plan(), enemy.alive(),
                weaknesses(enemy, e.general.plan()), day, person -> figure(side, "vassal:" + person + ":"));
    }

    /** What the scouts make of the enemy: a thin wing, few horse or archers, no shield wall. */
    private static List<String> weaknesses(FieldArmy enemy, rafasconquest.battle.WarPlan plan) {
        int all = 0;
        int cavalry = 0;
        int archers = 0;
        for (FieldBlock b : enemy.blocks()) {
            if (fights(b)) {
                all += b.alive();
                cavalry += b.arm().mounted() ? b.alive() : 0;
                archers += b.arm().shoots() ? b.alive() : 0;
            }
        }
        List<String> lines = new ArrayList<>();
        String thin = thinWing(enemy);
        if (thin != null) {
            lines.add(thin);
        }
        if (all > 0 && cavalry < all * 0.1) {
            lines.add(say("weaknesses.few_horse"));
        }
        if (all > 0 && archers < all * 0.1) {
            lines.add(say("weaknesses.few_archers"));
        }
        if (!plan.has(rafasconquest.battle.Doctrine.Formation.GREAT_SHIELD)) {
            lines.add(say("weaknesses.no_shield_wall"));
        }
        return lines;
    }

    private static boolean fights(FieldBlock b) {
        return b.alive() > 0 && b.duty() != Duty.GENERAL && b.duty() != Duty.GUARD && b.duty() != Duty.BEARER;
    }

    /** What the scouts say of the enemy's thinner wing of foot, if it is thin enough to strike; null if not. */
    private static String thinWing(FieldArmy enemy) {
        int[] wing = new int[3];
        for (FieldBlock b : enemy.blocks()) {
            if (fights(b) && !b.arm().mounted() && !b.arm().shoots()) {
                wing[b.wing()] += b.alive();
            }
        }
        int infantry = wing[0] + wing[1] + wing[2];
        int thin = wing[FieldArmy.LEFT] <= wing[FieldArmy.RIGHT] ? FieldArmy.LEFT : FieldArmy.RIGHT;
        if (!enemy.winged() || infantry == 0 || wing[thin] >= infantry * 0.28) {
            return null;
        }
        return say("weaknesses.thin_wing", "wing", say("weaknesses." + FieldArmy.wingKey(thin)), "count", wing[thin]);
    }

    /**
     * For testing, ends the day's battle at once: {@code general}: that side's general falls (its army retreats);
     * {@code surrender}: that side surrenders.
     */
    public static String debugEnd(String how, int side) {
        RecruitsBattle battle = current;
        if (battle == null || battle.phase != Phase.BATTLE) {
            return "No battle being fought";
        }
        if (how.equals("general")) {
            battle.field.killGeneral(side);
            return battle.sides[side].faction.name() + "'s general falls";
        }
        battle.field.concede(side);
        return battle.sides[side].faction.name() + " gives up";
    }

    /** A player right-clicked one of the battle's people: a council member hears them out. */
    public static void onInteract(ServerPlayer player, Entity target) {
        RecruitsBattle battle = current;
        if (battle == null || battle.phase != Phase.DEPLOYMENT) {
            return;
        }
        Enlisted mine = battle.enlisted.get(player.getUUID());
        if (mine != null && target.getUUID().equals(mine.messenger) && !mine.briefed) {
            battle.hearMessenger(mine, player);
            return;
        }
        Integer side = battle.councillors.get(target.getUUID());
        if (side == null) {
            return;
        }
        boolean sameArmy = player.getTeam() != null && player.getTeam().getName().equals(battle.sides[side].team.getName());
        battle.listen(target, player);
        battle.council.approach(player, battle.councilFacts(side), sameArmy, battle.level.getGameTime(),
                battle.councilRoles.getOrDefault(target.getUUID(), "general"));
    }

    /** A player chose something at the war council ({@code /council <topic>}). */
    public static String councilTopic(ServerPlayer player, String topic) {
        RecruitsBattle battle = current;
        if (battle == null || battle.phase != Phase.DEPLOYMENT) {
            return "The war council meets only while the armies deploy";
        }
        for (int side = 0; side < 2; side++) {
            if (player.getTeam() != null && player.getTeam().getName().equals(battle.sides[side].team.getName())) {
                battle.council.topic(player, battle.councilFacts(side), topic, battle.level.getGameTime());
                return "";
            }
        }
        return "You're in neither army";
    }

    /**
     * Deployment: on the first day the armies stand in formation before their camps; on later mornings they march out
     * of camp to their places, and enlisted players lead their units out to theirs. When the countdown runs out
     * ({@link #countDown}) they charge.
     */
    private void deployment() {
        if (day == 1) {
            prepare();
            updateEnlisted();
            countDown();
            return;
        }
        for (Live l : new ArrayList<>(live.values())) {
            readBack(l);
        }
        if (field.forming()) {
            field.second();
        }
        for (Live l : new ArrayList<>(live.values())) {
            passOnOrders(l);
        }
        updateEnlisted();
        switchLive();
        countDown();
    }

    /**
     * The deployment's countdown, at the top of every player's screen in their nation's colour (a neutral one for
     * players in neither army): {@link #FIRST_DEPLOYMENT} on the first day, {@link #MORNING_DEPLOYMENT} on later
     * mornings. At 0 the battle begins.
     */
    private void countDown() {
        int total = day == 1 ? FIRST_DEPLOYMENT : MORNING_DEPLOYMENT;
        int left = Math.max(0, total - (clock - phaseSince));
        String time = String.format(Locale.ROOT, "%d:%02d", left / 60, left % 60);
        for (int side = 0; side < 3; side++) {
            ServerBossEvent bar = deploymentBars[side];
            if (bar == null) {
                bar = side < 2
                        ? new ServerBossEvent(Component.empty(), barColour(mainColor(sides[side].faction)), BossEvent.BossBarOverlay.PROGRESS)
                        : new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
                deploymentBars[side] = bar;
            }
            String text = side < 2 ? say("deploy_bar", "name", name, "day", day, "nation", sides[side].faction.name(), "time", time)
                    : say("deploy_bar_both", "name", name, "day", day, "time", time);
            int s = side;
            bar.setName(side < 2 ? Component.literal(text).withStyle(style -> style.withColor(color(s))) : Component.literal(text));
            bar.setProgress((float) left / total);
        }
        for (ServerPlayer player : level.players()) {
            int side = 2;
            for (int i = 0; i < 2; i++) {
                if (player.getTeam() != null && player.getTeam().getName().equals(sides[i].team.getName())) {
                    side = i;
                }
            }
            for (int i = 0; i < 3; i++) {
                if (i == side) {
                    deploymentBars[i].addPlayer(player);
                } else {
                    deploymentBars[i].removePlayer(player);
                }
            }
        }
        if (left == 0) {
            startFighting();
        }
    }

    private void hideDeploymentBars() {
        for (ServerBossEvent bar : deploymentBars) {
            if (bar != null) {
                bar.removeAllPlayers();
            }
        }
    }

    /** The boss bar colour nearest a nation's colour. */
    private static BossEvent.BossBarColor barColour(int rgb) {
        int[][] colours = {{0xEC00B8}, {0x00B7EC}, {0xEC0000}, {0x00EC00}, {0xECEC00}, {0x7B00EC}, {0xECECEC}};
        BossEvent.BossBarColor[] bars = {BossEvent.BossBarColor.PINK, BossEvent.BossBarColor.BLUE, BossEvent.BossBarColor.RED,
                BossEvent.BossBarColor.GREEN, BossEvent.BossBarColor.YELLOW, BossEvent.BossBarColor.PURPLE, BossEvent.BossBarColor.WHITE};
        BossEvent.BossBarColor best = BossEvent.BossBarColor.WHITE;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < bars.length; i++) {
            int c = colours[i][0];
            double dr = (c >> 16 & 255) - (rgb >> 16 & 255);
            double dg = (c >> 8 & 255) - (rgb >> 8 & 255);
            double db = (c & 255) - (rgb & 255);
            double distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = bars[i];
            }
        }
        return best;
    }

    /** A task the general gives a player for the day, and why. */
    private record GeneralTask(BattleRole role, String reason) {
    }

    /**
     * Whether the general gives a player another task than their own this morning, from how the battle stands and the
     * general's trait: hunt the enemy general who leads their own charge, support when outnumbered, flank a thin wing,
     * bait for a cunning general, lead the charge for a bold one with the numbers. Not always, even with a reason.
     */
    @Nullable
    private GeneralTask generalTask(int side, BattleRole own) {
        Side s = sides[side];
        Side enemy = sides[1 - side];
        FieldArmy ours = field.army(side);
        FieldArmy theirs = field.army(1 - side);
        List<GeneralTask> reasons = new ArrayList<>();
        if (enemy.general.plan().has(Strategy.UNRELENTING_CHARGE) && s.traits[0] != Trait.CAUTIOUS) {
            reasons.add(new GeneralTask(BattleRole.KILL_SQUAD, say("tasks.kill_squad", "general", enemy.general.name())));
        }
        if (ours.alive() < theirs.alive() * 0.85) {
            reasons.add(new GeneralTask(BattleRole.SUPPORT, say("tasks.support")));
        }
        String thin = thinWing(theirs);
        if (thin != null) {
            reasons.add(new GeneralTask(BattleRole.FLANKER, say("tasks.flanker", "weakness", thin)));
        }
        if (s.traits[0] == Trait.CUNNING) {
            reasons.add(new GeneralTask(BattleRole.BAIT, say("tasks.bait")));
        }
        if (s.traits[0] == Trait.BOLD && ours.alive() >= theirs.alive()) {
            reasons.add(new GeneralTask(BattleRole.FRONTLINE, say("tasks.frontline")));
        }
        reasons.removeIf(r -> r.role() == own);
        if (reasons.isEmpty() || level.random.nextDouble() >= NEW_TASK_CHANCE) {
            return null;
        }
        return reasons.get(level.random.nextInt(reasons.size()));
    }

    /**
     * The morning: each enlisted player wakes in camp, enlisted anew with their unit, and heads out to their place,
     * their soldiers following; unless the general has given them another task, and then a messenger waits at their
     * tent to tell them.
     */
    private void morningMuster() {
        dayRoles.clear();
        Ranks ranks = Ranks.get(level.getServer());
        for (ServerPlayer player : level.players()) {
            for (int side = 0; side < 2; side++) {
                if (player.getTeam() != null && player.getTeam().getName().equals(sides[side].team.getName())) {
                    GeneralTask task = generalTask(side, ranks.role(player.getUUID()));
                    if (task != null) {
                        dayRoles.put(player.getUUID(), task);
                    }
                }
            }
        }
        enlist();
        for (Enlisted e : enlisted.values()) {
            e.marching = true;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
            if (player == null) {
                continue;
            }
            boolean placed = rafasconquest.peerage.PlayerStats.teleportAtMuster(player);
            if (dayRoles.containsKey(e.player) && placed) {
                hearMessenger(e, player); // already at their place: the general's word reaches them there
                title(e, say("orders.in_position"));
            } else if (dayRoles.containsKey(e.player)) {
                spawnMessenger(e, player);
                title(e, say("orders.messenger_waits"));
            } else if (placed) {
                title(e, say("orders.in_position"));
            } else {
                title(e, say("orders.form_up"));
                player.sendSystemMessage(Component.literal(say("dawn_form_up"))
                        .withStyle(style -> style.withColor(color(e.side))));
            }
        }
    }

    /** A messenger stands at the player's tent (or beside them, if they have none), facing in. */
    private void spawnMessenger(Enlisted e, ServerPlayer player) {
        WarCamp camp = e.tentCamp;
        Vec3 at = camp != null && e.tent >= 0 ? camp.tentDoor(e.tent) : player.position().add(1.5, 0, 0);
        float yaw = camp != null ? camp.intoTent() : player.getYRot() + 180;
        AbstractRecruitEntity messenger = campFigure(ModEntityTypes.RECRUIT.get(), e.side, Role.SOLDIER, at, yaw, say("messenger_name"));
        if (messenger != null) {
            e.messenger = messenger.getUUID();
        }
    }

    /** The messenger gives a player the general's orders for the day, then leaves. */
    private void hearMessenger(Enlisted e, ServerPlayer player) {
        GeneralTask task = dayRoles.get(e.player);
        e.briefed = true;
        e.messengerLeaves = clock + 12;
        if (task == null) {
            return;
        }
        Entity m = e.messenger == null ? null : level.getEntity(e.messenger);
        // Not beside them (the word reached them at their place): the box alone, no one to turn to.
        int who = m != null && m.distanceTo(player) <= 8 ? m.getId() : -1;
        List<WarCouncil.Said> lines = new ArrayList<>();
        for (String text : List.of(say("messenger.word", "title", chief(), "rank", e.rank.title(), "general", sides[e.side].general.name()),
                say("messenger.orders", "title", chief(), "role", task.role().title()), task.reason(), say("messenger.ring"))) {
            lines.add(new WarCouncil.Said(who, say("messenger_name"), sides[e.side].faction.name(), mainColor(sides[e.side].faction),
                    markColor(sides[e.side].faction), text));
        }
        council.deliver(player, lines, level.getGameTime());
    }

    private void removeMessenger(Enlisted e) {
        if (e.messenger != null) {
            Entity m = level.getEntity(e.messenger);
            if (m != null) {
                m.discard();
            }
            e.messenger = null;
        }
    }

    /**
     * Each second for an enlisted player out of the fight: their ring points to their tent in the evening and at
     * night; in the morning, their soldiers follow them out of camp until they reach their place, and a messenger, if
     * any, gives them the general's orders when they come near.
     */
    private void campLife(Enlisted e, ServerPlayer player) {
        if (e.messenger != null) {
            Entity m = level.getEntity(e.messenger);
            if (!e.briefed && m != null && player.distanceTo(m) <= MESSENGER_REACH) {
                hearMessenger(e, player);
            } else if (e.briefed && clock >= e.messengerLeaves) {
                if (m != null) {
                    level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, m.getX(), m.getY() + 1, m.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
                }
                removeMessenger(e);
            }
        }
        if (e.marching) {
            Point spot = e.home.line();
            if (Math.hypot(player.getX() - spot.x(), player.getZ() - spot.z()) <= IN_POSITION) {
                e.marching = false;
                title(e, say("orders.in_position"));
            }
        }
    }

    /** Evening: the fighting stops, and both armies march back to their camps before nightfall. */
    private void beginPullback() {
        setPhase(Phase.PULLBACK);
        // Each block marches back by the same distance, so the army re-forms just short of its camp.
        double back = CAMP_GAP - PULLBACK_SHORT_OF_CAMP;
        // A besieged garrison stays on and behind its walls; the attackers take their strategems back to camp.
        field.pullBack(new double[]{back, works != null ? 0 : back});
        for (Live l : live.values()) {
            l.living().forEach(s -> s.setTarget(null));
        }
        broadcast(say("evening", "day", day));
        announce(0, say("orders.pull_back"));
        announce(1, say("orders.pull_back"));
    }

    /** The pullback and the night: the blocks march to their camps, then rest there until dawn. */
    private void night() {
        for (Live l : new ArrayList<>(live.values())) {
            readBack(l);
        }
        field.second();
        for (Live l : new ArrayList<>(live.values())) {
            passOnOrders(l);
        }
        updateEnlisted();
        switchLive();
        // Morning already (a bed skipped the night): the pullback ends now, or the battle waits a whole day for nightfall.
        if (phase == Phase.PULLBACK && (field.arrived() || nightfall() || morning())) {
            setPhase(Phase.NIGHT);
            for (Enlisted e : enlisted.values()) {
                title(e, say("orders.night"));
            }
            broadcast(say("night", "day", day));
        }
        if (phase == Phase.NIGHT && morning()) {
            regroup();
        }
    }

    /**
     * Dawn: each army's survivors regroup into fresh blocks (the wounded recovered overnight), and both deploy anew from
     * what is left, under the same generals and plans. The war council meets again.
     */
    private void regroup() {
        int[] survivors = new int[2];
        int[][] byArm = new int[2][BattlePlan.Arm.values().length];
        for (int side = 0; side < 2; side++) {
            for (FieldBlock b : field.army(side).blocks()) {
                // The general, their guard and the standard come back as they are; the rest are regrouped.
                Duty home = b.homeDuty();
                if (home != Duty.GENERAL && home != Duty.GUARD && home != Duty.BEARER) {
                    survivors[side] += b.alive();
                    byArm[side][b.arm().ordinal()] += b.alive();
                }
            }
        }
        // An army that came with its own mix of arms (a grand strategy army) regroups into the same arms.
        int[][] mixes = new int[2][];
        for (int side = 0; side < 2; side++) {
            if (field.mixed(side)) {
                mixes[side] = new int[byArm[side].length];
                for (int a = 0; a < byArm[side].length; a++) {
                    mixes[side][a] = Math.round(byArm[side][a] / (float) BattlePlan.SOLDIERS_PER_FORMATION);
                }
                mixes[side] = java.util.Arrays.stream(mixes[side]).sum() > 0 ? mixes[side] : null;
            }
        }
        for (Live l : live.values()) {
            discard(l);
        }
        live.clear();
        lastHealth.clear();
        lastCentre.clear();
        everReal.clear();
        dismissEnlisted();
        BattleType type = field.type();
        field = new FieldBattle(BattlePlan.blocks(survivors[0]), BattlePlan.blocks(survivors[1]), centre, axisX, axisZ,
                level.random.nextLong(), rafasconquest.battle.FieldRules.RATES, sides[0].general.plan(), sides[1].general.plan(),
                mixes[0], mixes[1]);
        field.setType(type); // a sea battle stays at sea the next day
        equipTrains(field, sides, survey == null ? null : survey.plan().engines());
        handCamps(); // the camps stand where they were; a night there mends the shattered
        if (works != null && survey != null) {
            field.besiege(survey.plan()); // the strategems are brought out again, the walls manned afresh
            works.rebind(field.siege());
        } else if (terrain != null) {
            GroundPlan.deploy(field, terrain);
        }
        started = false;
        day++;
        setPhase(Phase.DEPLOYMENT);
        morningMuster();
        // The armies rested in camp: they start the day there and march out to their places.
        field.formUp(CAMP_GAP - PULLBACK_SHORT_OF_CAMP);
        broadcast(say("dawn", "day", day, "nation_a", sides[0].faction.name(), "count_a", field.army(0).started(),
                "nation_b", sides[1].faction.name(), "count_b", field.army(1).started()));
        spawnCouncil();
    }

    /**
     * After the numbers decide the battle: a general's fall makes their army retreat, and the winner may pursue it
     * for up to a day (a bold or hard-charging general does; a cautious one doesn't; else it is a coin toss). An army
     * worn down with its general alive surrenders instead: the fighting stops where it stands.
     */
    private void victory(FieldBattle.Outcome outcome) {
        winner = outcome.winner();
        if (winner < 0) {
            setPhase(Phase.DONE);
            restoreRelations();
            broadcast(say("clear_hint"));
            return;
        }
        int loser = 1 - winner;
        Side w = sides[winner];
        if (!field.army(loser).generalAlive()) {
            boolean outnumbered = field.army(winner).alive() < field.army(loser).alive() * PURSUE_ONLY_UNDER;
            Trait trait = w.traits[0];
            boolean pursue = !outnumbered && (trait == Trait.BOLD || trait != Trait.CAUTIOUS && (w.general.plan().has(Strategy.UNRELENTING_CHARGE)
                    || w.general.plan().has(Strategy.DECAPITATE) || level.random.nextBoolean()));
            if (pursue) {
                field.pursue();
                setPhase(Phase.PURSUIT);
                broadcast(say("pursues", "title", chief(), "general", w.general.name(), "nation", sides[loser].faction.name()));
                announce(winner, say("orders.pursue"));
            } else {
                field.standDown(false);
                setPhase(Phase.AFTERMATH);
                broadcast(say("lets_go", "title", chief(), "general", w.general.name(), "nation", sides[loser].faction.name()));
            }
        } else {
            surrendered = true;
            field.standDown(true);
            setPhase(Phase.AFTERMATH);
            broadcast(say("surrenders", "nation", sides[loser].faction.name()));
            announce(winner, say("orders.they_surrender"));
            announce(loser, say("orders.we_surrender"));
        }
        aftermathSince = field.seconds();
        for (Live l : live.values()) {
            l.appliedDuty = null;
        }
    }

    /**
     * The pursuit or the aftermath: the beaten army runs (or mills about, surrendered) until none of it has been
     * harmed by the winner for {@link #QUIET_SECONDS}, or a pursuit has lasted a day; then it fades away, with its camp.
     */
    private void aftermath() {
        for (Live l : new ArrayList<>(live.values())) {
            readBack(l);
        }
        field.second();
        for (Live l : new ArrayList<>(live.values())) {
            dealDamage(l);
            passOnOrders(l);
            frontRowFights(l);
        }
        updateEnlisted();
        switchLive();
        int loser = 1 - winner;
        int seconds = field.seconds();
        int hurt = Math.max(field.lastHurt(loser), lastRealHurt[loser]);
        boolean quiet = seconds - Math.max(hurt, aftermathSince) >= QUIET_SECONDS;
        boolean dayGone = phase == Phase.PURSUIT && seconds - aftermathSince >= PURSUIT_SECONDS;
        if (quiet || dayGone) {
            fadeOut(loser);
        }
    }

    /**
     * The beaten army leaves the field: its soldiers fade away a few at a time, its figures are gone from the field,
     * and its camp is struck. The factions' old relations come back.
     */
    private void fadeOut(int side) {
        faded[side] = true;
        for (Live l : new ArrayList<>(live.values())) {
            if (l.block.side() == side) {
                for (AbstractRecruitEntity s : l.living()) {
                    fading.add(s.getUUID());
                }
                for (int i = 0; i < l.soldiers.length; i++) {
                    if (l.soldiers[i] != null) {
                        byEntity.remove(l.soldiers[i].getId());
                        l.soldiers[i] = null;
                    }
                }
                l.block.setReal(0);
                live.remove(l.block);
            }
        }
        strikeCamp(side);
        restoreRelations();
        setPhase(Phase.DONE);
        broadcast(say(surrendered ? "left_field_surrendered" : "left_field_fled", "nation", sides[side].faction.name()));
        broadcast(say("clear_hint"));
    }

    /** A camp is struck: its guards and council go, and its tents come down. */
    private void strikeCamp(int side) {
        for (UUID id : campFolk.getOrDefault(side, List.of())) {
            Entity e = level.getEntity(id);
            if (e != null) {
                e.discard();
            }
        }
        campFolk.remove(side);
        for (Map.Entry<UUID, Integer> c : new ArrayList<>(councillors.entrySet())) {
            if (c.getValue() == side) {
                Entity e = level.getEntity(c.getKey());
                if (e != null) {
                    e.discard();
                }
                councillors.remove(c.getKey());
            }
        }
        if (camps[side] != null) {
            camps[side].restore();
            camps[side] = null;
        }
        for (int wing = 0; wing < 3; wing++) {
            if (wingCamps[side][wing] != null) {
                wingCamps[side][wing].restore();
                wingCamps[side][wing] = null;
            }
        }
        if (side == 0) {
            frontCamps.values().forEach(WarCamp::restore);
            frontCamps.clear();
        }
    }

    /** Each tick: a few of a fading army's soldiers vanish in a puff, with their horses. */
    private void fadeSome() {
        for (int n = 0; n < FADE_PER_TICK && !fading.isEmpty(); n++) {
            UUID id = fading.remove(fading.size() - 1);
            Entity e = level.getEntity(id);
            if (e == null) {
                continue;
            }
            Entity horse = e.getVehicle();
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, e.getX(), e.getY() + 1, e.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
            if (horse != null) {
                horse.discard();
            }
            e.discard();
        }
    }

    // ---- measuring real soldiers fighting real soldiers, to calibrate the numbers ----

    /**
     * One second's measurements for {@link Calibration}, among real blocks only: the health each lost and who was
     * striking it, decided by the numeric battle's own rules (a formed block strikes the nearest enemy block within
     * its reach, archers shoot the nearest within range; a charged soldier strikes the target it is next to), and
     * how fast blocks walk.
     */
    private void measure() {
        Map<Integer, Live> blockOf = new HashMap<>();
        Map<Live, List<AbstractRecruitEntity>> living = new HashMap<>();
        for (Live l : live.values()) {
            List<AbstractRecruitEntity> soldiers = l.living();
            living.put(l, soldiers);
            for (AbstractRecruitEntity s : soldiers) {
                blockOf.put(s.getId(), l);
            }
        }
        Map<Live, double[]> strikers = new HashMap<>();
        for (Live l : live.values()) {
            List<AbstractRecruitEntity> soldiers = living.get(l);
            Duty duty = l.block.duty();
            if (soldiers.isEmpty() || duty == Duty.WITHDRAWING || duty == Duty.BEARER || duty == Duty.FLEEING) {
                continue;
            }
            FieldArmy enemy = field.army(1 - l.block.side());
            if (l.block.charged()) {
                Calibration.Striker kind = melee(l.block.arm());
                for (AbstractRecruitEntity s : soldiers) {
                    LivingEntity target = s.getTarget();
                    Live struck = target == null || !target.isAlive() ? null : blockOf.get(target.getId());
                    if (struck != null && struck.block.side() != l.block.side() && s.distanceTo(target) <= STRIKING_DISTANCE) {
                        strike(strikers, struck, kind, FieldRules.meleeFactor(sideOf(enemy, struck, new Point(s.getX(), s.getZ())), struck.block.arm()));
                    }
                }
                continue;
            }
            Point centre = centre(soldiers);
            FieldArmy army = field.army(l.block.side());
            Live foe = null;
            double best = Double.MAX_VALUE;
            for (Live e : live.values()) {
                List<AbstractRecruitEntity> enemySoldiers = living.get(e);
                if (e.block.side() != l.block.side() && !enemySoldiers.isEmpty()) {
                    double d = frontDistance(army, centre, enemy, centre(enemySoldiers), e.block.started());
                    if (d < best) {
                        best = d;
                        foe = e;
                    }
                }
            }
            if (foe == null) {
                continue;
            }
            if (best <= FieldRules.HOLDING_REACH) {
                strike(strikers, foe, melee(l.block.arm()),
                        soldiers.size() * FieldRules.meleeFactor(sideOf(enemy, foe, centre), foe.block.arm()));
            // shortcut: musket hits are left out (no Striker for shot), so calibrate with armies of no musketeers until one is added.
            } else if (l.block.arm().missile() == Arm.Missile.ARROWS && arrows(soldiers) > 0) {
                Live shot = null;
                double nearest = FieldRules.ARCHER_RANGE;
                for (Live e : live.values()) {
                    List<AbstractRecruitEntity> enemySoldiers = living.get(e);
                    if (e.block.side() != l.block.side() && !enemySoldiers.isEmpty() && centre(enemySoldiers).distanceTo(centre) <= nearest) {
                        nearest = centre(enemySoldiers).distanceTo(centre);
                        shot = e;
                    }
                }
                if (shot != null) {
                    strike(strikers, shot, Calibration.Striker.ARROWS,
                            soldiers.size() * FieldRules.arrowFactor(sideOf(enemy, shot, centre), shot.block.arm()));
                }
            }
        }
        for (Live l : live.values()) {
            List<AbstractRecruitEntity> soldiers = living.get(l);
            double health = 0;
            for (AbstractRecruitEntity s : soldiers) {
                health += s.getHealth();
            }
            Double before = lastHealth.put(l.block, health);
            double[] struck = strikers.get(l);
            if (before != null && (struck != null || before > health)) {
                calibration.addDamage(Math.max(0, before - health), struck == null ? new double[Calibration.Striker.values().length] : struck);
            }
            if (soldiers.isEmpty()) {
                continue;
            }
            Point centre = centre(soldiers);
            Point was = lastCentre.put(l.block, centre);
            if (was != null && !l.block.charged() && centre.distanceTo(l.block.line()) >= 8) {
                calibration.addSpeed(l.block.arm().mounted(), centre.distanceTo(was));
            }
        }
    }

    private static Point centre(List<AbstractRecruitEntity> soldiers) {
        double x = 0;
        double z = 0;
        for (AbstractRecruitEntity s : soldiers) {
            x += s.getX();
            z += s.getZ();
        }
        return soldiers.isEmpty() ? new Point(0, 0) : new Point(x / soldiers.size(), z / soldiers.size());
    }

    private static Calibration.Striker melee(Arm arm) {
        return arm.infantry() ? Calibration.Striker.INFANTRY : arm.mounted() ? Calibration.Striker.CAVALRY : Calibration.Striker.ARCHER_MELEE;
    }

    private static void strike(Map<Live, double[]> strikers, Live struck, Calibration.Striker kind, double weight) {
        strikers.computeIfAbsent(struck, k -> new double[Calibration.Striker.values().length])[kind.ordinal()] += weight;
    }

    /** Where a blow from {@code from} falls on a block of the army {@code defenders}, which faces the army's way. */
    private static FieldRules.Side sideOf(FieldArmy defenders, Live struck, Point from) {
        Point at = centre(struck.living());
        return FieldRules.side(defenders.facingX(), defenders.facingZ(), from.x() - at.x(), from.z() - at.z());
    }

    /** How far apart two blocks' front ranks are, each standing square to its army's facing. */
    private static double frontDistance(FieldArmy army, Point at, FieldArmy enemy, Point enemyAt, int enemySoldiers) {
        double hw = FieldRules.BLOCK_HALF_WIDTH;
        double ehw = enemySoldiers > 1 ? FieldRules.BLOCK_HALF_WIDTH : FieldRules.LONE_HALF_WIDTH;
        return FieldRules.segmentDistance(
                at.x() - army.facingZ() * hw, at.z() + army.facingX() * hw, at.x() + army.facingZ() * hw, at.z() - army.facingX() * hw,
                enemyAt.x() - enemy.facingZ() * ehw, enemyAt.z() + enemy.facingX() * ehw,
                enemyAt.x() + enemy.facingZ() * ehw, enemyAt.z() - enemy.facingX() * ehw);
    }

    /** Arrows the soldiers carry, all together. */
    private static int arrows(List<AbstractRecruitEntity> soldiers) {
        int n = 0;
        for (AbstractRecruitEntity s : soldiers) {
            for (int i = 0; i < s.getInventory().getContainerSize(); i++) {
                ItemStack stack = s.getInventory().getItem(i);
                if (stack.is(Items.ARROW)) {
                    n += stack.getCount();
                }
            }
        }
        return n;
    }

    /**
     * Fights the same battle only as numbers a few times (each army's size as here, different luck), so its end can
     * be set beside this one's.
     */
    private static String predict(int aBlocks, int bBlocks, Side[] sides, Point centre, double axisX, double axisZ) {
        if (aBlocks + bBlocks > PREDICT_UP_TO_BLOCKS) {
            return "not worked out (too big to fight through at the start)";
        }
        int runs = Math.max(2, Math.min(20, 400 / (aBlocks + bBlocks)));
        int[] wins = new int[3];
        long seconds = 0;
        long leftA = 0;
        long leftB = 0;
        for (int i = 0; i < runs; i++) {
            FieldBattle battle = new FieldBattle(aBlocks, bBlocks, centre, axisX, axisZ, i, sides[0].general.plan(), sides[1].general.plan());
            equipTrains(battle, sides, null);
            FieldBattle.Outcome outcome = battle.run(BattlePlan.TIME_LIMIT_SECONDS);
            wins[outcome == null || outcome.winner() < 0 ? 2 : outcome.winner()]++;
            seconds += battle.seconds();
            leftA += battle.army(0).alive();
            leftB += battle.army(1).alive();
        }
        return String.format(Locale.ROOT, "%s wins %d of %d, %s %d, draws %d; about %d s; %d and %d left",
                sides[0].faction.name(), wins[0], runs, sides[1].faction.name(), wins[1], wins[2], seconds / runs, leftA / runs, leftB / runs);
    }

    /** Reports what this battle measured, and everything measured since the server started. */
    private void reportCalibration() {
        SESSION_CALIBRATION.addAll(calibration);
        broadcast("[calibration] this battle: " + calibration.fit().describe());
        broadcast("[calibration] all battles so far: " + SESSION_CALIBRATION.fit().describe());
        broadcast("[calibration] only as numbers: " + prediction.exceptionally(e -> "couldn't be worked out: " + e.getMessage())
                .getNow("still being worked out"));
    }

    // ---- keeping the ground loaded ----

    /**
     * Keeps the chunks around every real soldier loaded and running, wherever the players are, and lets go of the
     * rest. Blocks that are only numbers need no ground.
     */
    private void holdChunks() {
        Set<Long> wanted = new HashSet<>();
        for (Live l : live.values()) {
            for (AbstractRecruitEntity soldier : l.living()) {
                ChunkPos at = soldier.chunkPosition();
                for (int dx = -HELD_RADIUS; dx <= HELD_RADIUS; dx++) {
                    for (int dz = -HELD_RADIUS; dz <= HELD_RADIUS; dz++) {
                        wanted.add(ChunkPos.asLong(at.x + dx, at.z + dz));
                    }
                }
            }
        }
        if (works != null) {
            works.gates().forEach(g -> wanted.add(ChunkPos.asLong(g))); // the real gates stay there to fight for
        }
        groundUntil.values().removeIf(until -> until < ticks);
        wanted.addAll(groundUntil.keySet());
        for (long chunk : wanted) {
            hold(chunk);
        }
        heldChunks.removeIf(chunk -> {
            if (wanted.contains(chunk)) {
                return false;
            }
            ChunkPos pos = new ChunkPos(chunk);
            level.getChunkSource().removeRegionTicket(BATTLE_TICKET, pos, 2, pos, true);
            return true;
        });
    }

    private void hold(long chunk) {
        if (heldChunks.add(chunk)) {
            ChunkPos pos = new ChunkPos(chunk);
            // Distance 2 makes the chunk itself entity-ticking, as /forceload does; forcing ticks (a Forge addition)
            // lets its soldiers run with no player within simulation distance.
            level.getChunkSource().addRegionTicket(BATTLE_TICKET, pos, 2, pos, true);
        }
    }

    /** Loads, and holds, the ground a block is about to stand on, before its soldiers are spawned. */
    private void loadGround(Point at) {
        int cx = Mth.floor(at.x()) >> 4;
        int cz = Mth.floor(at.z()) >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                hold(ChunkPos.asLong(cx + dx, cz + dz));
                level.getChunk(cx + dx, cz + dz); // loads it now, not when the ticket is processed
            }
        }
    }

    /** How long ground loaded ahead of a block is held for it, in ticks, renewed while the block is still coming. */
    private static final int GROUND_HELD_TICKS = 100;

    /**
     * Whether the ground a block would stand on is loaded; if not, holds it (for {@link #GROUND_HELD_TICKS}) so it
     * loads in the background.
     */
    private boolean groundReady(Point at) {
        int cx = Mth.floor(at.x()) >> 4;
        int cz = Mth.floor(at.z()) >> 4;
        boolean ready = true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                hold(ChunkPos.asLong(cx + dx, cz + dz));
                groundUntil.put(ChunkPos.asLong(cx + dx, cz + dz), ticks + GROUND_HELD_TICKS);
                ready &= level.getChunkSource().getChunkNow(cx + dx, cz + dz) != null;
            }
        }
        return ready;
    }

    /** Holds the ground under each point, as {@link #loadGround} does, without waiting on the server thread. */
    private CompletableFuture<Void> loadGroundAsync(List<Point> points) {
        it.unimi.dsi.fastutil.longs.LongOpenHashSet chunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (Point at : points) {
            int cx = Mth.floor(at.x()) >> 4;
            int cz = Mth.floor(at.z()) >> 4;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    hold(ChunkPos.asLong(cx + dx, cz + dz));
                    chunks.add(ChunkPos.asLong(cx + dx, cz + dz));
                }
            }
        }
        // Not getChunkFuture: on the server thread it waits there for each chunk (2.6 s for a siege's camps).
        return ChunkWait.load(level, chunks);
    }

    /** Where {@link #buildCamps} and {@link #hallFloor} will load ground: every wing's camp, and a besieged hall. */
    private List<Point> campGround() {
        List<Point> ground = new ArrayList<>();
        if (field.type() == BattleType.AIR) {
            return ground; // no camps aloft, and nothing else stands there: generating that ground took ~30 s
        }
        for (int side = 0; side < 2; side++) {
            FieldArmy army = field.army(side);
            if (side == 0 && field.siege() != null) {
                // A besieging army's camps, one behind each of its forces at the walls.
                for (rafasconquest.battle.Siege.Front f : field.siege().fronts()) {
                    Point at = f.campSpot(CAMP_GAP);
                    if (at != null) {
                        ground.addAll(WarCamp.ground(at, -f.outX(), -f.outZ(), tentsFor(f), f.main()));
                    }
                }
                continue;
            }
            int[] wings = army.winged() ? new int[]{FieldArmy.CENTRE, FieldArmy.LEFT, FieldArmy.RIGHT} : new int[]{FieldArmy.CENTRE};
            for (int wing : wings) {
                Point at = campAt(army, wing);
                if (at != null && !field.afloat(side) && field.type() != BattleType.AIR) {
                    ground.addAll(WarCamp.ground(at, army.facingX(), army.facingZ(), tentsFor(army, wing), wing == FieldArmy.CENTRE));
                } else if (at != null) {
                    ground.add(at);
                }
            }
        }
        if (survey != null) {
            ground.add(survey.plan().hall());
        }
        return ground;
    }

    private void releaseChunks() {
        for (long chunk : heldChunks) {
            ChunkPos pos = new ChunkPos(chunk);
            level.getChunkSource().removeRegionTicket(BATTLE_TICKET, pos, 2, pos, true);
        }
        heldChunks.clear();
        groundUntil.clear();
    }

    /**
     * The ground's height at a spot, for drawing blocks that are only numbers: from the world where it is loaded,
     * else from the world generator (as Distant Horizons draws it), without loading anything. At most
     * {@link #GROUND_LOOKUPS_PER_SECOND} new generator lookups a second; past that, a block keeps the height it last
     * had, so a huge battle's first seconds don't stall the server.
     */
    private int groundY(FieldBlock block, double x, double z) {
        if (block.afloat()) {
            return (int) Math.round(seaLine(block)) + deckDrop(block); // onto its ship's deck, from just above it
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int y;
        rafasconquest.battle.Siege.Region region = survey == null || field.siege() == null ? null
                : field.siege().region(new Point(x, z));
        if (level.hasChunk(bx >> 4, bz >> 4)) {
            y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        } else if (region == rafasconquest.battle.Siege.Region.WALL) {
            y = survey.walkYAt(x, z); // the generator knows nothing of the city: its walls and plate are built later
        } else if (region == rafasconquest.battle.Siege.Region.IN && hall != null) {
            // shortcut: the city climbs the land in tiles now, so its hall's floor is only near the ground; read the terrain plan if far figures float or sink.
            y = Mth.floor(hall.y);
        } else {
            long chunk = ChunkPos.asLong(bx >> 4, bz >> 4);
            Integer known = groundCache.get(chunk);
            if (known == null && groundLookups < GROUND_LOOKUPS_PER_SECOND && groundAsked.add(chunk)) {
                groundLookups++;
                // Off the server thread, as Terrain's survey reads it: with ReTerraForged, 40 lookups here took 18 ms a tick.
                int gx = (bx & ~15) + 8;
                int gz = (bz & ~15) + 8;
                // A world-generation heightmap, as every other reading of the generator: asked for one only built chunks
                // have (MOTION_BLOCKING_NO_LEAVES), ReTerraForged answers the world's floor, and far figures sank to it.
                CompletableFuture.supplyAsync(() -> level.getChunkSource().getGenerator().getBaseHeight(gx, gz,
                                Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState()),
                        net.minecraft.Util.backgroundExecutor()).whenCompleteAsync((h, e) -> {
                    groundAsked.remove(chunk);
                    if (h != null && h > level.getMinBuildHeight()) { // the floor is never a battlefield: keep the survey's height
                        groundCache.put(chunk, h);
                    }
                }, level.getServer());
            }
            if (known == null) {
                Double surveyed = terrain == null ? null : terrain.surveyed(x, z);
                known = surveyed == null ? null : (int) Math.round(surveyed); // till the generator answers
            }
            y = known != null ? known : lastGround.getOrDefault(block.id(), level.getSeaLevel());
        }
        lastGround.put(block.id(), y);
        return y;
    }

    // ---- the distant view ----

    /**
     * Every block still standing, for clients to draw beyond the range at which they see soldiers: real blocks from
     * where their soldiers stand (with their entity ids), the others from the numbers. Only a {@code regular} one (once
     * a second) starts a new second's ground lookups and riding measure; an early one shares the second's. What each
     * block wears goes into {@code gear}, by formation id.
     */
    private List<FormationSnapshot> snapshots(boolean regular, Map<Integer, int[]> gear) {
        if (regular) {
            groundLookups = 0;
        }
        List<FormationSnapshot> all = new ArrayList<>();
        Map<FieldBlock, rafasconquest.battle.Siege.Work> carried = new HashMap<>();
        if (field.siege() != null) {
            for (rafasconquest.battle.Siege.Work w : field.siege().works()) {
                FieldBlock carrier = w.carrier();
                if (carrier != null) {
                    carried.put(carrier, w);
                }
            }
        }
        for (int side = 0; side < 2; side++) {
            if (faded[side]) {
                continue;
            }
            FieldArmy army = field.army(side);
            Side s = sides[side];
            for (FieldBlock block : army.blocks()) {
                if (block.alive() == 0) {
                    continue;
                }
                gear.put(block.id(), gear(block));
                FormationSnapshot.Kind kind = block.duty() == Duty.GENERAL ? FormationSnapshot.Kind.GENERAL
                        : block.duty() == Duty.BEARER ? FormationSnapshot.Kind.BEARER : FormationSnapshot.Kind.of(block.arm());
                double[] face = faceOf(block, regular);
                Live l = live.get(block);
                List<AbstractRecruitEntity> living = l == null ? List.of() : l.living();
                if (!living.isEmpty()) {
                    FormationSnapshot snap = liveSnapshot(block, kind, s, face, l, living, shipOf(block));
                    all.add(snap.withEngine(engineOf(block, carried.get(block), snap)));
                    continue;
                }
                boolean lone = block.started() == 1;
                if (block.afloat()) {
                    // Aboard: in its section of its ship's deck, DECK_FILES abreast. The block sailing the ship stands
                    // where the ship is, so its hull is drawn there.
                    int shown = block.alive();
                    int ranks = (Math.max(1, shown) + FieldBattle.DECK_FILES - 1) / FieldBattle.DECK_FILES;
                    Point section = field.deckSection(block);
                    // With a real ship, where it really lies and heads: the field's own numbers only catch up each second.
                    double[] ship = SableLink.shipAt(block.shipId());
                    Point centre = ship != null ? new Point(ship[0], ship[1]) : block.pos();
                    double fx = ship != null ? ship[2] : block.facingX();
                    double fz = ship != null ? ship[3] : block.facingZ();
                    // A gunship's crew stands at its posts about the ship's middle (FormationSnapshot.layout).
                    Point at = block == field.holder(block) || gunCrew(block) ? centre : BattlePlan.place(centre, fx, fz, section.x(), section.z());
                    all.add(new FormationSnapshot(block.id(), kind, s.uniform, s.mark, shown, at.x(),
                            seaLine(block) + block.hull().deck, at.z(), fx, fz, // feet on the deck: keel a block under the sea, deck DECK + 1 over it
                            lone ? 0 : FieldBattle.DECK_FILES * FieldBattle.DECK_SPACING / 2, lone ? 0 : ranks * FieldBattle.DECK_SPACING / 2,
                            block.fighting(), block.captainAlive(), new int[0], -1, shipOf(block)));
                    continue;
                }
                Point middle = BattlePlan.place(block.pos(), block.facingX(), block.facingZ(), 0, lone ? 0 : BattlePlan.SPACING);
                FormationSnapshot snap = new FormationSnapshot(block.id(), kind, s.uniform, s.mark, block.alive(), middle.x(),
                        groundY(block, middle.x(), middle.z()), middle.z(), face[0], face[1],
                        lone ? 0 : block.halfWidth(), lone ? 0 : BattlePlan.SPACING, block.fighting(),
                        block.captainAlive(), new int[0], -1, null);
                all.add(snap.withEngine(engineOf(block, carried.get(block), snap)));
            }
        }
        return all;
    }

    /**
     * The siege engine a block works or carries, for the client to draw past where the real ones are seen: the tower it
     * pushes, the ram or ladder it carries (or has stood against the wall or the gate), or its train's engines, among its
     * crew. Null for a block with none.
     */
    @Nullable
    private FormationSnapshot.Engine engineOf(FieldBlock block, @Nullable rafasconquest.battle.Siege.Work work, FormationSnapshot snap) {
        if (work != null && survey != null) {
            double inX = -work.outX(); // facing its own wall
            double inZ = -work.outZ();
            boolean up = work.state() != rafasconquest.battle.Siege.State.CARRIED;
            switch (work.kind()) {
                case TOWERS -> {
                    Point at = work.at();
                    return new FormationSnapshot.Engine(rafasconquest.battle.Machine.SIEGE_TOWER.ordinal(), at.x(), snap.y(), at.z(), inX, inZ, up);
                }
                case RAMS -> {
                    // Carried round the walls the way its crew walks; at the gate, facing in through it.
                    rafasconquest.battle.Siege.Gate gate = field.siege().gates().get(work.gate()).gate();
                    Point at = up ? work.foot() : new Point(snap.x(), snap.z());
                    return new FormationSnapshot.Engine(rafasconquest.battle.Machine.BATTERING_RAM.ordinal(), at.x(), snap.y(), at.z(),
                            up ? -gate.outX() : snap.facingX(), up ? -gate.outZ() : snap.facingZ(), up);
                }
                case LADDERS -> {
                    // On its carriers' shoulders, along the way they face; once up, stood against the wall.
                    Point at = up ? work.foot() : new Point(snap.x(), snap.z());
                    double y = up ? groundY(block, at.x(), at.z()) : snap.y();
                    return new FormationSnapshot.Engine(FormationSnapshot.LADDER, at.x(), y, at.z(),
                            up ? inX : snap.facingX(), up ? inZ : snap.facingZ(), up);
                }
            }
        }
        rafasconquest.battle.Machine m = block.machine();
        return m == null ? null : new FormationSnapshot.Engine(m.ordinal(), Double.NaN, snap.y(), Double.NaN, snap.facingX(), snap.facingZ(), false);
    }

    /** Less than this far since the last snapshot (a second) and cavalry is standing, not riding. */
    private static final double RIDING = 0.5;

    /**
     * Which way a block's figures face, a unit vector: cavalry on the move the way it rides; a block in melee toward
     * the block it fights; otherwise the way it stands, toward the enemy from deployment on. A ship, its heading.
     */
    private double[] faceOf(FieldBlock block, boolean regular) {
        Point was = regular ? snappedAt.put(block.id(), block.pos()) : snappedAt.get(block.id());
        Point from = block.pos();
        Point to = null;
        if (block.afloat()) {
            return new double[]{block.facingX(), block.facingZ()};
        }
        if (block.arm().mounted() && was != null && was.distanceTo(from) > RIDING) {
            to = from;
            from = was;
        } else if (block.contactFoe() != null) {
            to = block.contactFoe().pos();
        }
        double dx = to == null ? 0 : to.x() - from.x();
        double dz = to == null ? 0 : to.z() - from.z();
        double length = Math.hypot(dx, dz);
        return length < 1e-6 ? new double[]{block.facingX(), block.facingZ()} : new double[]{dx / length, dz / length};
    }

    /** A formation's ship, as the client is told of it: built as its real one is (sail()); null ashore. */
    @Nullable
    private FormationSnapshot.Ship shipOf(FieldBlock block) {
        if (!block.afloat()) {
            return null;
        }
        FactionBanner flag = FactionBanner.of(sides[block.side()].faction.id());
        return new FormationSnapshot.Ship(flag.base(), flag.layers().isEmpty() ? flag.base() : flag.layers().get(0).color(),
                block == field.holder(block) ? block.hull().ordinal() : -1, gunCrew(block) ? block.hull().ordinal() : -1, block.berth(),
                SableLink.shipUuid(block.shipId()), field.type() == BattleType.AIR
                && rafasconquest.style.AirBalloons.of(sides[block.side()].faction.id()) == rafasconquest.style.AirBalloons.Style.RIDING,
                carrier(block) ? CarrierWings.parked(CarrierWings.deckId(shipRun, block.shipId())) : 0,
                block == field.holder(block) ? field.hullStage(block.shipId()) : 0);
    }

    /** Whether {@code block} sails a battle's carrier, its ship's holder. */
    private boolean carrier(FieldBlock block) {
        rafasconquest.battle.AirCard card = block.hull() == null || block != field.holder(block) ? null : rafasconquest.battle.AirCard.byId(block.hull().id);
        return card != null && card.kind == rafasconquest.battle.AirCard.Kind.CARRIER;
    }

    /** Whether a block is a gunship's crew, at its posts (post): its far figures stand there too (FormationSnapshot.layout). */
    private static boolean gunCrew(FieldBlock block) {
        return block.afloat() && block.ship() == FieldBlock.ShipKind.GUNSHIP && !block.hull().posts.isEmpty();
    }

    /**
     * A real block, from where its real soldiers stand (with their entity ids) and, for a block only part real, where
     * the rest stand in its ranks (with no id, so the client draws them as figures there), in the order of the ranks.
     */
    private FormationSnapshot liveSnapshot(FieldBlock block, FormationSnapshot.Kind kind, Side side, double[] face, Live l,
                                           List<AbstractRecruitEntity> soldiers, @Nullable FormationSnapshot.Ship ship) {
        if (gunCrew(block)) {
            return gunCrewSnapshot(block, kind, side, l, ship);
        }
        float[] health = block.health();
        Point front = front(block, health);
        double groundY = 0;
        for (AbstractRecruitEntity s : soldiers) {
            groundY += (s.getVehicle() != null ? s.getVehicle() : s).getY();
        }
        groundY /= soldiers.size();
        List<double[]> at = new ArrayList<>();
        List<Integer> idList = new ArrayList<>();
        for (int i = 0; i < health.length; i++) {
            AbstractRecruitEntity s = l.soldiers[i];
            if (s != null && s.isAlive()) {
                // A rider stands on the ground where their horse does, not up in the saddle.
                Entity feet = s.getVehicle() != null ? s.getVehicle() : s;
                at.add(new double[]{feet.getX(), feet.getY(), feet.getZ()});
                idList.add(s.getId());
            } else if (s == null && health[i] > 0) {
                // Aboard, on its ship's deck where it will be put: about the field's own place it lay ahead of the ship
                // chasing it, and the client's ships and figures parted.
                Point p = block.afloat() ? deckSpot(block, i) : slot(block, front, i);
                at.add(new double[]{p.x(), groundY, p.z()});
                idList.add(-1);
            }
        }
        // Aboard a sailing ship, facing its bow, as when it is only numbers: the ranks are laid along its deck.
        double[] sailing = block.afloat() ? SableLink.shipAt(block.shipId()) : null;
        double faceX = sailing != null ? sailing[2] : face[0];
        double faceZ = sailing != null ? sailing[3] : face[1];
        int n = at.size();
        double[] xs = new double[n];
        double[] ys = new double[n];
        double[] zs = new double[n];
        int[] ids = new int[n];
        int leaderId = -1;
        int captain = block.captain();
        for (int i = 0; i < n; i++) {
            xs[i] = at.get(i)[0];
            ys[i] = at.get(i)[1];
            zs[i] = at.get(i)[2];
            ids[i] = idList.get(i);
        }
        if (captain >= 0 && block.captainAlive()) {
            AbstractRecruitEntity c = l.soldiers[captain];
            leaderId = c != null && c.isAlive() ? c.getId() : -1;
        }
        return FormationSnapshot.of(block.id(), kind, side.uniform, side.mark, xs, ys, zs, faceX, faceZ,
                block.fighting(), leaderId >= 0, ids, leaderId, ship);
    }

    /**
     * A real gunship crew: at its ship's middle, facing its bow, each soldier at their post in order (the real ones with
     * their ids, the rest drawn at their posts by the client, FormationSnapshot.layout); those below decks aren't drawn.
     */
    private FormationSnapshot gunCrewSnapshot(FieldBlock block, FormationSnapshot.Kind kind, Side side, Live l,
                                              @Nullable FormationSnapshot.Ship ship) {
        double[] at = SableLink.shipAt(block.shipId());
        Point centre = at != null ? new Point(at[0], at[1]) : block.pos();
        double fx = at != null ? at[2] : block.facingX();
        double fz = at != null ? at[3] : block.facingZ();
        float[] health = block.health();
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < health.length && post(block, i) != null; i++) {
            AbstractRecruitEntity s = l.soldiers[i];
            if (s != null && s.isAlive()) {
                ids.add(s.getId());
            } else if (s == null && health[i] > 0) {
                ids.add(-1); // not real yet: at its post as a figure
            }
        }
        AbstractRecruitEntity c = block.captain() >= 0 && block.captainAlive() ? l.soldiers[block.captain()] : null;
        int leaderId = c != null && c.isAlive() ? c.getId() : -1;
        return new FormationSnapshot(block.id(), kind, side.uniform, side.mark, ids.size(), centre.x(),
                seaLine(block) + block.hull().deck, centre.z(), fx, fz, 0, 0, block.fighting(), leaderId >= 0,
                ids.stream().mapToInt(Integer::intValue).toArray(), leaderId, ship);
    }

    /** Tells everyone in the level that the battle's formations are gone. */
    private void clearSnapshots() {
        ConquestNetwork.sendBattleSnapshot(level.players(), List.of());
    }

    /** To every player; the server log gets it too. */
    /** What the battle calls a side's commander: Admiral at sea, General elsewhere. */
    private String chief() {
        return say(field.type().fleets() ? "title_admiral" : "title_general");
    }

    /** A battle line from {@code dialogue/battle.toml}. */
    private static String say(String key, Object... vars) {
        return rafasconquest.data.Dialogue.say("battle." + key, vars);
    }

    private void broadcast(String line) {
        broadcast(line, Component.literal(line));
    }

    /** To every player as {@code shown}; the server log and the battle's lines get it as plain text. */
    private void broadcast(String line, Component shown) {
        lines.add(line);
        if (lines.size() > 60) {
            lines.remove(0);
        }
        level.getServer().getPlayerList().broadcastSystemMessage(shown, false);
    }
}
