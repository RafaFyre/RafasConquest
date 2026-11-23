package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rafasconquest.RafasConquest;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.people.Succession;
import rafasconquest.sim.ConquestServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Death, as Deepwoken's. A character who dies is Stained and wakes in the Nether, in the colosseum at its middle; they
 * can't leave until they win its waves of mobs, which brings them back to life. The stain clears then, or after a year
 * (24 days). Dying while Stained, or dying in the Nether at all, wipes the character: a real death for every system,
 * after which the player makes a new one in the creator.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class Stain {
    /** The settings keys: the day the stain began; and that the next respawn goes to the colosseum. */
    private static final String STAINED = "stainedDay", TO_NETHER = "toColosseum";
    /** The colosseum: its floor's middle in the Nether, its radius and its height inside. */
    private static final BlockPos CENTRE = new BlockPos(0, 70, 0);
    private static final int RADIUS = 20, HEIGHT = 14;
    /** Where the waves come in from, out from the middle. */
    private static final int SPAWN_RING = 15;
    private static final int WAVE_DELAY = 100;
    // shortcut: the waves are a first mix (how many, which mobs); tune once fought in game
    private static final List<List<EntityType<? extends Mob>>> WAVES = List.of(
            List.of(EntityType.MAGMA_CUBE, EntityType.MAGMA_CUBE, EntityType.MAGMA_CUBE),
            List.of(EntityType.WITHER_SKELETON, EntityType.WITHER_SKELETON, EntityType.WITHER_SKELETON),
            List.of(EntityType.BLAZE, EntityType.BLAZE, EntityType.WITHER_SKELETON, EntityType.WITHER_SKELETON),
            List.of(EntityType.HOGLIN, EntityType.PIGLIN_BRUTE, EntityType.PIGLIN_BRUTE),
            List.of(EntityType.PIGLIN_BRUTE, EntityType.PIGLIN_BRUTE, EntityType.BLAZE, EntityType.BLAZE, EntityType.WITHER_SKELETON));

    /** A stained player's fight: the wave under way (-1 before the first), its mobs, and ticks until the next wave. */
    private static final class Fight {
        int wave = -1;
        final List<Mob> mobs = new ArrayList<>();
        int wait = WAVE_DELAY;
    }

    private static final Map<UUID, Fight> FIGHTS = new HashMap<>();

    private Stain() {
    }

    public static boolean stained(ServerPlayer player) {
        return PlayerStats.settings(player).contains(STAINED);
    }

    private static long day(ServerPlayer player) {
        return player.server.overworld().getDayTime() / 24000L;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PlayerStats.created(player)) {
            return;
        }
        endFight(player);
        if (stained(player) || player.level().dimension() == Level.NETHER) {
            wipe(player);
        } else {
            PlayerStats.edit(player, s -> {
                s.putLong(STAINED, day(player));
                s.putBoolean(TO_NETHER, true);
            });
            player.sendSystemMessage(Component.literal("You are Stained. Win the colosseum in the Nether to live again; die once more and you are gone."));
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isEndConquered()) {
            return;
        }
        if (!PlayerStats.created(player)) {
            CharacterCreation.open(player); // wiped: a new character
        } else if (PlayerStats.settings(player).getBoolean(TO_NETHER)) {
            PlayerStats.edit(player, s -> s.remove(TO_NETHER));
            ServerLevel nether = player.server.getLevel(Level.NETHER);
            if (nether != null) {
                build(nether);
                SpawnHold.travel(player, nether, CENTRE.getX() + 0.5, CENTRE.getY(), CENTRE.getZ() + 0.5, null);
            }
        }
    }

    /** Stained but out of the Nether (left mid-trip): back to the colosseum. */
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && stained(player) && player.level().dimension() != Level.NETHER) {
            ServerLevel nether = player.server.getLevel(Level.NETHER);
            if (nether != null) {
                build(nether);
                SpawnHold.travel(player, nether, CENTRE.getX() + 0.5, CENTRE.getY(), CENTRE.getZ() + 0.5, null);
            }
        }
    }

    /** A fight left half way starts again from the first wave. */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            endFight(player);
        }
    }

    /** No leaving the Nether while Stained, but by winning. */
    @SubscribeEvent
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && stained(player) && player.level().dimension() == Level.NETHER
                && event.getDimension() != Level.NETHER) {
            event.setCanceled(true);
            player.displayClientMessage(Component.literal("The stain holds you here. Win the colosseum."), true);
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !stained(player)) {
            return;
        }
        if (player.tickCount % 100 == 0 && day(player) - PlayerStats.settings(player).getLong(STAINED) >= Succession.YEAR_DAYS) {
            player.sendSystemMessage(Component.literal("A year has passed: the stain fades."));
            revive(player);
            return;
        }
        if (player.level().dimension() != Level.NETHER || !inArena(player)) {
            return;
        }
        Fight fight = FIGHTS.computeIfAbsent(player.getUUID(), k -> new Fight());
        fight.mobs.removeIf(m -> !m.isAlive());
        if (!fight.mobs.isEmpty()) {
            return;
        }
        if (fight.wave == WAVES.size() - 1) {
            player.sendSystemMessage(Component.literal("The colosseum is won. You live again."));
            revive(player);
            return;
        }
        if (fight.wait == WAVE_DELAY) {
            player.sendSystemMessage(Component.literal("Wave " + (fight.wave + 2) + " of " + WAVES.size() + " comes in 5 seconds."));
        }
        if (--fight.wait > 0) {
            return;
        }
        fight.wait = WAVE_DELAY;
        fight.wave++;
        ServerLevel level = player.serverLevel();
        List<EntityType<? extends Mob>> wave = WAVES.get(fight.wave);
        for (int i = 0; i < wave.size(); i++) {
            double a = 2 * Math.PI * i / wave.size() + player.getRandom().nextDouble();
            BlockPos at = CENTRE.offset((int) (Math.cos(a) * SPAWN_RING), 0, (int) (Math.sin(a) * SPAWN_RING));
            Mob mob = wave.get(i).spawn(level, at, MobSpawnType.EVENT);
            if (mob != null) {
                mob.setPersistenceRequired();
                mob.setTarget(player);
                fight.mobs.add(mob);
            }
        }
    }

    private static boolean inArena(ServerPlayer player) {
        return Math.abs(player.getX() - CENTRE.getX()) <= RADIUS && Math.abs(player.getZ() - CENTRE.getZ()) <= RADIUS
                && player.getY() >= CENTRE.getY() - 2 && player.getY() <= CENTRE.getY() + HEIGHT;
    }

    private static void endFight(ServerPlayer player) {
        Fight fight = FIGHTS.remove(player.getUUID());
        if (fight != null) {
            fight.mobs.forEach(Mob::discard);
        }
    }

    /** Back to life: the stain cleared, back home (their bed, else the world's spawn). */
    private static void revive(ServerPlayer player) {
        endFight(player);
        PlayerStats.edit(player, s -> {
            s.remove(STAINED);
            s.remove(TO_NETHER);
        });
        if (player.level().dimension() != Level.NETHER) {
            return;
        }
        ServerLevel overworld = player.server.overworld();
        BlockPos home = player.getRespawnDimension() == Level.OVERWORLD && player.getRespawnPosition() != null
                ? player.getRespawnPosition().above() : overworld.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, overworld.getSharedSpawnPos());
        SpawnHold.travel(player, overworld, home.getX() + 0.5, home.getY(), home.getZ() + 0.5, null);
    }

    /**
     * The character's real death: their land, title, vassals, retinue, quests, ranks, nation, faction ranks, scores and
     * picks are gone. Their county stays without its character, as when one dies with no player to follow.
     */
    static void wipe(ServerPlayer player) {
        UUID id = player.getUUID();
        Peerage peerage = Peerage.get(player.server);
        Peerage.Peer peer = peerage.of(id);
        int hold = peer.hold;
        peerage.release(id);
        if (hold >= 0) {
            peerage.fates().put(hold, "died");
        }
        peerage.peers().remove(id);
        peerage.changed();
        rafasconquest.data.Ranks ranks = rafasconquest.data.Ranks.get(player.server);
        ranks.set(id, rafasconquest.character.Rank.SOLDIER);
        ConquestServer server = ConquestServer.get();
        if (server != null) {
            server.recruits().leave(player);
        }
        String name = PlayerStats.characterName(player);
        PlayerStats.wipe(player);
        PeerageSync.toAll(player.server);
        ConquestNetwork.sendLooks(player.server, id, new int[0]);
        player.server.getPlayerList().broadcastSystemMessage(Component.literal(name + " is dead."), false);
    }

    /** The colosseum, built the first time anyone is sent there: a walled, roofed nether-brick ring cut into the rock. */
    private static void build(ServerLevel nether) {
        if (nether.getBlockState(CENTRE.below()).is(Blocks.CHISELED_NETHER_BRICKS)) {
            return;
        }
        BlockState floor = Blocks.NETHER_BRICKS.defaultBlockState();
        BlockState wall = Blocks.RED_NETHER_BRICKS.defaultBlockState();
        BlockState roof = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        BlockState light = Blocks.GLOWSTONE.defaultBlockState();
        for (int x = -RADIUS - 1; x <= RADIUS + 1; x++) {
            for (int z = -RADIUS - 1; z <= RADIUS + 1; z++) {
                boolean edge = Math.max(Math.abs(x), Math.abs(z)) == RADIUS + 1;
                for (int y = -1; y <= HEIGHT + 1; y++) {
                    BlockState state = y == -1 ? floor : y == HEIGHT + 1 ? (x % 6 == 0 && z % 6 == 0 ? light : roof)
                            : edge ? wall : Blocks.AIR.defaultBlockState();
                    nether.setBlock(CENTRE.offset(x, y, z), state, 2);
                }
            }
        }
        nether.setBlock(CENTRE.below(), Blocks.CHISELED_NETHER_BRICKS.defaultBlockState(), 2);
    }
}
