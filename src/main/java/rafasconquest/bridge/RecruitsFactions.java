package rafasconquest.bridge;

import com.talhanation.recruits.FactionEvents;
import com.talhanation.recruits.config.RecruitsServerConfig;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.entities.BowmanEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import com.talhanation.recruits.world.RecruitsFaction;
import com.talhanation.recruits.world.RecruitsFactionManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.faction.Faction;
import rafasconquest.faction.FactionBanner;
import rafasconquest.faction.FactionBannerNbt;
import rafasconquest.faction.FactionType;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Registers this mod's factions as Recruits factions, so they show in the Recruits faction menu: a scoreboard team
 * (Recruits factions are teams) plus a {@link RecruitsFaction} with the faction's name, colour and banner.
 * <p>
 * A Recruits faction made here has no player leader. Its leader id is our faction's id, which identifies it as ours,
 * and its leader name is the faction type ("Empire", "City-state"). Recruits saves these with the world.
 */
public class RecruitsFactions implements RecruitsBridge {
    /** Dye id → nearest chat colour, used for the team colour. */
    private static final ChatFormatting[] CHAT_COLORS = {
            ChatFormatting.WHITE, ChatFormatting.GOLD, ChatFormatting.LIGHT_PURPLE, ChatFormatting.AQUA,
            ChatFormatting.YELLOW, ChatFormatting.GREEN, ChatFormatting.LIGHT_PURPLE, ChatFormatting.DARK_GRAY,
            ChatFormatting.GRAY, ChatFormatting.DARK_AQUA, ChatFormatting.DARK_PURPLE, ChatFormatting.BLUE,
            ChatFormatting.GOLD, ChatFormatting.DARK_GREEN, ChatFormatting.RED, ChatFormatting.BLACK};

    /** Recruits' follow state for "hold your position". */
    private static final int HOLD_POSITION = 2;

    private final ServerLevel overworld;

    public RecruitsFactions(ServerLevel overworld) {
        this.overworld = overworld;
    }

    @Override
    public void onFactionCreated(Faction faction) {
        if (register(faction)) {
            publish();
        }
    }

    @Override
    public void syncAll(Collection<Faction> factions) {
        int added = 0;
        for (Faction faction : factions) {
            if (register(faction)) {
                added++;
            }
        }
        if (added > 0) {
            publish();
            RafasConquest.LOGGER.info("Registered {} factions with Recruits", added);
        }
    }

    /** Returns true if a new Recruits faction was created. */
    private boolean register(Faction faction) {
        RecruitsFactionManager manager = FactionEvents.recruitsFactionManager;
        if (manager == null) {
            return false; // Recruits hasn't started yet; syncAll on server start catches up
        }
        String id = teamId(manager, faction);
        if (id == null) {
            return false; // already registered
        }
        FactionBanner banner = FactionBanner.of(faction.id());
        ChatFormatting color = CHAT_COLORS[banner.base()];
        ServerScoreboard scoreboard = overworld.getServer().getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(id);
        if (team == null) {
            team = scoreboard.addPlayerTeam(id);
        }
        team.setDisplayName(Component.literal(faction.name()));
        team.setColor(color);
        applyTeamRules(team);
        manager.addTeam(id, faction.name(), faction.id(), typeName(faction.type()),
                (net.minecraft.nbt.CompoundTag) FactionBannerNbt.item(overworld.registryAccess(), banner).save(overworld.registryAccess()), (byte) banner.base(), color);
        return true;
    }

    /**
     * The Recruits id for a faction: its name in lower case. Returns null if this faction is already registered;
     * if another faction (ours or a player's) holds the name, a numeric suffix is added.
     */
    private static String teamId(RecruitsFactionManager manager, Faction faction) {
        String base = faction.name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "");
        for (int n = 1; ; n++) {
            String id = n == 1 ? base : base + n;
            RecruitsFaction existing = manager.getFactionByStringID(id);
            if (existing == null) {
                return id;
            }
            if (faction.id().equals(existing.getTeamLeaderUUID())) {
                return null;
            }
        }
    }

    /**
     * The team rules Recruits gives its own factions: no friendly fire (unless the server's Recruits config turns it
     * on), so members' arrows pass through each other. A new scoreboard team allows friendly fire, and Recruits only
     * resets it for every team when the server starts, so a team made mid-game needs it set here.
     */
    private static void applyTeamRules(PlayerTeam team) {
        boolean global = RecruitsServerConfig.GlobalTeamSetting.get();
        team.setAllowFriendlyFire(global && RecruitsServerConfig.GlobalTeamFriendlyFireSetting.get());
        team.setSeeFriendlyInvisibles(global && RecruitsServerConfig.GlobalTeamSeeFriendlyInvisibleSetting.get());
    }

    private static String typeName(FactionType type) {
        return switch (type) {
            case EMPIRE -> "Empire";
            case CITY_STATE -> "City-state";
            case BANDIT -> "Bandits";
        };
    }

    /**
     * A bowman set up the way Recruits sets up its own patrol bowmen (chainmail, a bow, arrows, never despawns), on the
     * owner's team, told to hold its post.
     */
    @Override
    public boolean spawnWallGuard(Faction owner, BlockPos feet, float yaw) {
        PlayerTeam team = team(owner);
        BowmanEntity bowman = ModEntityTypes.BOWMAN.get().create(overworld);
        if (team == null || bowman == null) {
            return false;
        }
        Vec3 post = Vec3.atBottomCenterOf(feet);
        bowman.moveTo(post.x, post.y, post.z, yaw, 0);
        bowman.finalizeSpawn(overworld, overworld.getCurrentDifficultyAt(feet), MobSpawnType.STRUCTURE, null);
        bowman.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
        bowman.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.CHAINMAIL_LEGGINGS));
        bowman.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.CHAINMAIL_BOOTS));
        bowman.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        // With Epic Knights, in the owner's land's infantry harness, its colour and banner (keeping the bow).
        rafasconquest.gear.Armoury.dress(bowman, rafasconquest.gear.Armoury.Kit.ARCHER_GUARD, rafasconquest.worldgen.ConquestRuntime.map(), owner.id());
        bowman.getInventory().addItem(new ItemStack(Items.ARROW, 64));
        AbstractRecruitEntity.applyBiomeAndVariant(bowman);
        bowman.setPersistenceRequired();
        bowman.setHunger(100);
        bowman.setMoral(100);
        // Hold this spot on the wall.
        bowman.setHoldPos(post);
        bowman.setShouldHoldPos(true);
        bowman.setFollowState(HOLD_POSITION);
        overworld.addFreshEntity(bowman);
        FactionEvents.addRecruitToTeam(bowman, team, overworld);
        return true;
    }

    /** A swordsman in iron, on the owner's team, standing guard at a barracks. */
    @Override
    public boolean spawnPostGuard(Faction owner, BlockPos feet, float yaw) {
        PlayerTeam team = team(owner);
        AbstractRecruitEntity guard = ModEntityTypes.RECRUIT.get().create(overworld);
        if (team == null || guard == null) {
            return false;
        }
        Vec3 post = Vec3.atBottomCenterOf(feet);
        guard.moveTo(post.x, post.y, post.z, yaw, 0);
        guard.setYHeadRot(yaw);
        guard.finalizeSpawn(overworld, overworld.getCurrentDifficultyAt(feet), MobSpawnType.STRUCTURE, null);
        guard.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        guard.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        guard.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        guard.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        rafasconquest.gear.Armoury.dress(guard, rafasconquest.gear.Armoury.Kit.GUARD, rafasconquest.worldgen.ConquestRuntime.map(), owner.id());
        AbstractRecruitEntity.applyBiomeAndVariant(guard);
        guard.setPersistenceRequired();
        guard.setHunger(100);
        guard.setMoral(100);
        guard.setHoldPos(post);
        guard.setShouldHoldPos(true);
        guard.setFollowState(HOLD_POSITION);
        overworld.addFreshEntity(guard);
        FactionEvents.addRecruitToTeam(guard, team, overworld);
        return true;
    }

    /**
     * A soldier set by a Character Marker: a bowman, shieldman, knight (a footman) or cavalryman (mounted) of the nation,
     * in a kit of its land's style: 1 levy, 2 heavy infantry, 3 elite (knight's harness), 4 officer; standing guard at
     * its place, or patrolling about it. No character: one of the nation's many soldiers.
     */
    public boolean spawnMarkerSoldier(Faction owner, String type, int kit, BlockPos feet, float yaw, boolean patrol) {
        PlayerTeam team = team(owner);
        var entityType = switch (type) {
            case "BOWMAN" -> ModEntityTypes.BOWMAN.get();
            case "SHIELDMAN" -> ModEntityTypes.RECRUIT_SHIELDMAN.get();
            case "CAVALRY" -> ModEntityTypes.HORSEMAN.get();
            default -> ModEntityTypes.RECRUIT.get();
        };
        AbstractRecruitEntity soldier = entityType.create(overworld);
        if (team == null || soldier == null) {
            return false;
        }
        Vec3 post = Vec3.atBottomCenterOf(feet);
        soldier.moveTo(post.x, post.y, post.z, yaw, 0);
        soldier.setYHeadRot(yaw);
        soldier.finalizeSpawn(overworld, overworld.getCurrentDifficultyAt(feet), MobSpawnType.STRUCTURE, null);
        ItemStack held = soldier.getMainHandItem().copy();
        rafasconquest.gear.Armoury.dressTier(soldier, kit, rafasconquest.worldgen.ConquestRuntime.map(), owner.id());
        if (type.equals("BOWMAN")) {
            soldier.setItemSlot(EquipmentSlot.MAINHAND, held.isEmpty() ? new ItemStack(Items.BOW) : held); // keeps its bow
            soldier.getInventory().setItem(soldier.getInventorySlotIndex(EquipmentSlot.MAINHAND), soldier.getMainHandItem().copy());
        }
        AbstractRecruitEntity.applyBiomeAndVariant(soldier);
        soldier.setPersistenceRequired();
        soldier.setHunger(100);
        soldier.setMoral(100);
        soldier.setHoldPos(post);
        soldier.setShouldHoldPos(!patrol);
        soldier.setFollowState(patrol ? 0 : HOLD_POSITION); // 0: wanders about
        overworld.addFreshEntity(soldier);
        if (type.equals("CAVALRY")) {
            net.minecraft.world.entity.animal.horse.Horse horse = net.minecraft.world.entity.EntityType.HORSE.create(overworld);
            if (horse != null) {
                horse.moveTo(post.x, post.y, post.z, yaw, 0);
                horse.setTamed(true);
                horse.equipSaddle(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SADDLE), null);
                horse.setPersistenceRequired();
                overworld.addFreshEntity(horse);
                soldier.startRiding(horse, true);
            }
        }
        FactionEvents.addRecruitToTeam(soldier, team, overworld);
        return true;
    }

    /** Leaves the player's faction, if another, then joins them to the nation's, as Recruits adds a member. */
    @Override
    public boolean join(net.minecraft.server.level.ServerPlayer player, Faction nation) {
        PlayerTeam team = team(nation);
        if (team == null) {
            return false;
        }
        if (player.getTeam() != null && !player.getTeam().getName().equals(team.getName())) {
            FactionEvents.leaveTeam(false, player, player.getTeam().getName(), overworld, false);
        }
        if (player.getTeam() == null || !player.getTeam().getName().equals(team.getName())) {
            FactionEvents.addPlayerToTeam(player, overworld, team.getName(), player.getName().getString());
        }
        return player.getTeam() != null && player.getTeam().getName().equals(team.getName());
    }

    @Override
    public void leave(net.minecraft.server.level.ServerPlayer player) {
        if (player.getTeam() != null) {
            FactionEvents.leaveTeam(false, player, player.getTeam().getName(), overworld, false);
        }
    }

    /**
     * The faction's scoreboard team, registering the faction with Recruits first if needed, with its team rules
     * applied (which also covers teams registered before these rules were set). Null if Recruits isn't ready.
     */
    @Nullable
    PlayerTeam team(Faction faction) {
        RecruitsFactionManager manager = FactionEvents.recruitsFactionManager;
        if (manager == null) {
            return null;
        }
        if (registeredId(manager, faction) == null) {
            onFactionCreated(faction);
        }
        String id = registeredId(manager, faction);
        PlayerTeam team = id == null ? null : overworld.getServer().getScoreboard().getPlayerTeam(id);
        if (team != null) {
            applyTeamRules(team);
        }
        return team;
    }

    /**
     * A temporary team for one lord's men in a feud's skirmish against a lord of their own nation (whose men keep the
     * nation's team): registered with Recruits like a faction, under the nation's banner, until {@link #removeFeudTeam}.
     */
    @Nullable
    public PlayerTeam feudTeam(Faction nation, String displayName) {
        RecruitsFactionManager manager = FactionEvents.recruitsFactionManager;
        if (manager == null) {
            return null;
        }
        String id = "feud_" + Long.toHexString(System.nanoTime() & 0xFFFFFFL);
        FactionBanner banner = FactionBanner.of(nation.id());
        ChatFormatting color = CHAT_COLORS[banner.base()];
        ServerScoreboard scoreboard = overworld.getServer().getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam(id);
        team.setDisplayName(Component.literal(displayName));
        team.setColor(color);
        applyTeamRules(team);
        manager.addTeam(id, displayName, java.util.UUID.randomUUID(), typeName(nation.type()),
                (net.minecraft.nbt.CompoundTag) FactionBannerNbt.item(overworld.registryAccess(), banner).save(overworld.registryAccess()),
                (byte) banner.base(), color);
        publish();
        return team;
    }

    /** Takes a feud's temporary team away again, once its skirmish is over. */
    public void removeFeudTeam(String id) {
        RecruitsFactionManager manager = FactionEvents.recruitsFactionManager;
        if (manager != null && manager.getFactionByStringID(id) != null) {
            manager.removeTeam(id);
            publish();
        }
        ServerScoreboard scoreboard = overworld.getServer().getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(id);
        if (team != null) {
            scoreboard.removePlayerTeam(team);
        }
    }

    /** The Recruits id this mod registered for a faction, or null. */
    private static String registeredId(RecruitsFactionManager manager, Faction faction) {
        for (RecruitsFaction rf : manager.getFactions()) {
            if (faction.id().equals(rf.getTeamLeaderUUID())) {
                return rf.getStringID();
            }
        }
        return null;
    }

    private void publish() {
        RecruitsFactionManager manager = FactionEvents.recruitsFactionManager;
        manager.save(overworld);
        manager.broadcastFactionsToAll(overworld);
    }

    /** For tests and debugging: the Recruits factions this mod created. */
    public static List<RecruitsFaction> ours(Collection<Faction> factions) {
        RecruitsFactionManager manager = FactionEvents.recruitsFactionManager;
        if (manager == null) {
            return List.of();
        }
        return manager.getFactions().stream()
                .filter(rf -> factions.stream().anyMatch(f -> f.id().equals(rf.getTeamLeaderUUID())))
                .toList();
    }
}
