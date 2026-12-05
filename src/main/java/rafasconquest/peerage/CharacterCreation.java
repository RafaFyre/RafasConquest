package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.core.Dojos;
import rafasconquest.core.SeatCities;
import rafasconquest.core.TitleMap;
import rafasconquest.data.CreatorUnlocks;
import rafasconquest.faction.Faction;
import rafasconquest.data.Ranks;
import rafasconquest.gear.Armoury;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.people.CityFactions;
import rafasconquest.people.Organization;
import rafasconquest.people.Personality;
import rafasconquest.people.Race;
import rafasconquest.people.Stat;
import rafasconquest.sim.ConquestServer;
import rafasconquest.worldgen.ConquestRuntime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The character creator, server side. A player without a finalized character (new, wiped, or sent back by an op) has
 * the creator open, and stands frozen and unhurt where they were until they finalize. The client only sends picks; this
 * side checks every one against the rules and the world before saving them, then sets the character up: their scores,
 * nation, place, title, ranks, weapon and ornaments.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class CharacterCreation {
    /** Keys of the character's picks in the player's settings ({@link PlayerStats}). */
    static final String NAME = "characterName";
    private static final String RACE = "race", FEMALE = "female", TRAITS = "traits", WEAPON = "startWeapon", SCHOOL = "attunement",
            LOOKS = "looks", NATION = "originNation", PLACE = "originPlace", ORGANIZATION = "organization",
            FACTION = "cityFaction", FACTION_RANK = "cityFactionRank";
    /** Players in the creator, and where they are held. */
    private static final Map<UUID, Vec3> CREATING = new HashMap<>();
    /** Each player's spawn room, by slot ({@link SpawnRoom#origin}); and the highest slot built since the rooms were last taken down. */
    private static final Map<UUID, Integer> ROOMS = new HashMap<>();
    private static int highestRoom = -1;

    private CharacterCreation() {
    }

    /** Opens the creator for the player in their own spawn room, held still until they finalize. */
    public static void open(ServerPlayer player) {
        ServerLevel rooms = player.server.getLevel(SpawnRoom.DIMENSION);
        if (rooms == null) {
            CREATING.put(player.getUUID(), player.position()); // no rooms dimension: held where they are
            send(player);
            return;
        }
        int slot = ROOMS.computeIfAbsent(player.getUUID(), k -> {
            int free = 0;
            while (ROOMS.containsValue(free)) {
                free++;
            }
            return free;
        });
        highestRoom = Math.max(highestRoom, slot);
        BlockPos o = SpawnRoom.origin(slot);
        SpawnRoom.build(rooms, o);
        Vec3 at = SpawnRoom.player(o);
        player.teleportTo(rooms, at.x, at.y, at.z, 0, 0); // facing south, toward the camera
        CREATING.put(player.getUUID(), at);
        send(player);
    }

    private static void send(ServerPlayer player) {
        CreatorUnlocks unlocks = CreatorUnlocks.get(player.server);
        Integer slot = ROOMS.get(player.getUUID());
        ConquestNetwork.openCreator(player, unlocks.titles(), rafasconquest.core.WorldFeatures.mantraSchools(), unlocks.schools().stream().mapToInt(Enum::ordinal).toArray(),
                slot == null ? BlockPos.ZERO : SpawnRoom.origin(slot));
    }

    /** The player is done with their room; with nobody left in the creator, every room comes down (their fires and lights with them). */
    private static void leaveRoom(net.minecraft.server.MinecraftServer server, UUID player) {
        ROOMS.remove(player);
        ServerLevel rooms = server.getLevel(SpawnRoom.DIMENSION);
        if (!ROOMS.isEmpty() || rooms == null) {
            return;
        }
        // Rooms built before a restart are found by their mark, from the first on.
        for (int slot = 0; slot <= highestRoom || SpawnRoom.built(rooms, SpawnRoom.origin(slot)); slot++) {
            SpawnRoom.clear(rooms, SpawnRoom.origin(slot));
        }
        highestRoom = -1;
    }

    /** Off to the place their character came from (else the world's spawn), through the loading screen. */
    private static void goHome(ServerPlayer player) {
        BaseMap map = ConquestRuntime.map();
        SeatCities.City city = map == null || !PlayerStats.settings(player).contains(PLACE) ? null : city(map, PlayerStats.settings(player).getInt(PLACE));
        ServerLevel overworld = player.server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        UUID id = player.getUUID();
        // A city faction's member starts in its HQ's briefing room there.
        int slot = PlayerStats.settings(player).getInt(FACTION);
        if (city != null && PlayerStats.settings(player).contains(FACTION) && slot >= 0) {
            CityFactions.Lineup lineup = CityFactions.lineup(city, "");
            int[] room = slot < lineup.size() ? rafasconquest.style.FactionHalls.briefing(city, lineup.groups()[slot]) : null;
            if (room != null) {
                int group = lineup.groups()[slot];
                int rank = Math.max(1, PlayerStats.settings(player).getInt(FACTION_RANK));
                SpawnHold.travel(player, overworld, room[0] + 0.5, room[2] == 1 ? SpawnHold.INDOORS : SpawnHold.GROUND, room[1] + 0.5, () -> {
                    leaveRoom(player.server, id);
                    rafasconquest.bridge.Briefings.arrive(player, city, group, rank, room);
                });
                return;
            }
        }
        SpawnHold.travel(player, overworld, (city == null ? spawn.getX() : city.x()) + 0.5, SpawnHold.GROUND,
                (city == null ? spawn.getZ() : city.z()) + 0.5, () -> leaveRoom(player.server, id));
    }

    /** The player's standing in their city faction, earned by its tasks. */
    private static final String FACTION_STANDING = "cityFactionStanding";

    /**
     * Adds to the player's standing in their city faction.
     * shortcut: standing only counts up; rank-ups wait on the user's thresholds
     */
    public static void earnStanding(ServerPlayer player, int by) {
        CompoundTag s = PlayerStats.settings(player);
        s.putInt(FACTION_STANDING, s.getInt(FACTION_STANDING) + by);
    }

    public static boolean creating(ServerPlayer player) {
        return CREATING.containsKey(player.getUUID());
    }

    /** The client's Finalize: checked, then saved, only for a player the server has in the creator. */
    public static void finish(ServerPlayer player, CharacterPicks picks) {
        if (!creating(player)) {
            return;
        }
        String problem = problem(player, picks);
        if (problem != null) {
            player.sendSystemMessage(Component.literal("Character not made: " + problem));
            send(player); // back into the creator
            return;
        }
        CREATING.remove(player.getUUID());
        apply(player, picks);
        PlayerStats.setCreated(player);
        ConquestNetwork.sendLooks(player.server, player.getUUID(), picks.looks());
        goHome(player);
    }

    /** What's wrong with the picks in this world; null if nothing. */
    @Nullable
    static String problem(ServerPlayer player, CharacterPicks picks) {
        CreatorUnlocks unlocks = CreatorUnlocks.get(player.server);
        boolean magic = rafasconquest.core.WorldFeatures.mantraSchools();
        String problem = picks.problem(unlocks.titles(), magic);
        if (problem != null) {
            return problem;
        }
        if (magic && (picks.school() >= Dojos.School.values().length || !unlocks.schools().contains(Dojos.School.values()[picks.school()]))) {
            return "That attunement hasn't been found in this world.";
        }
        BaseMap map = ConquestRuntime.map();
        if (map == null) {
            return "The world has no map yet.";
        }
        if (picks.nation() >= map.nations().size() || faction(map, picks.nation()) == null) {
            return "No such nation.";
        }
        SeatCities.City city = city(map, picks.place());
        if (city == null || map.holders()[picks.place()] != picks.nation()) {
            return "That place isn't in your nation.";
        }
        if (picks.title() == CharacterPicks.TITLE_HOLD) {
            String hold = holdProblem(map, Peerage.get(player.server), city, unlocks.titles());
            if (hold != null) {
                return hold;
            }
        }
        if (picks.organization() >= 0 && (picks.organization() >= map.realm().organizations().size()
                || map.realm().organizations().get(picks.organization()).nation() != picks.nation())) {
            return "That sword sanctum isn't in your nation.";
        }
        if (picks.faction() >= CityFactions.lineup(city, map.names().get(picks.place())).size()) {
            return "No such city faction there.";
        }
        if (!picks.headOrnament().isEmpty() && !Armoury.decorations().get(0).contains(picks.headOrnament())
                || !picks.bodyOrnament().isEmpty() && !Armoury.decorations().get(1).contains(picks.bodyOrnament())) {
            return "No such ornament.";
        }
        return null;
    }

    /** Why the player can't start holding this place: towns only at the start, held by a character, not already a player's. */
    @Nullable
    public static String holdProblem(BaseMap map, @Nullable Peerage peerage, SeatCities.City city, boolean unlocked) {
        if (!unlocked && city.tier() != TitleMap.Tier.COUNTY) {
            return "Only a town can be held at the start.";
        }
        if (map.realm().holderOf(city.province()) < 0 || peerage != null && peerage.replaced(city.province())) {
            return "That place has no lord whose place you could take.";
        }
        return null;
    }

    @Nullable
    public static SeatCities.City city(BaseMap map, int province) {
        return map.cities().stream().filter(c -> c.province() == province).findFirst().orElse(null);
    }

    @Nullable
    private static Faction faction(BaseMap map, int nation) {
        ConquestServer server = ConquestServer.get();
        return server == null || nation < 0 || nation >= map.nations().size() ? null : server.data().faction(map.nations().get(nation).id());
    }

    private static void apply(ServerPlayer player, CharacterPicks picks) {
        BaseMap map = ConquestRuntime.map();
        PlayerStats.edit(player, s -> {
            s.putString(NAME, picks.fullName());
            s.putInt(RACE, picks.race());
            s.putBoolean(FEMALE, picks.female());
            s.putIntArray(TRAITS, picks.traits());
            s.putInt(WEAPON, picks.weapon());
            s.putInt(SCHOOL, rafasconquest.core.WorldFeatures.mantraSchools() ? picks.school() : -1); // no magic system: no attunement
            s.putIntArray(LOOKS, picks.looks());
            s.putInt(NATION, picks.nation());
            s.putInt(PLACE, picks.place());
            s.putInt(ORGANIZATION, picks.organization());
            s.putInt(FACTION, picks.faction());
            s.putInt(FACTION_RANK, picks.factionRank());
        });
        for (int i = 0; i < picks.points().length; i++) {
            PlayerStats.setScore(player, CharacterPicks.POINT_NAMES[i], picks.points()[i]);
        }
        Peerage peerage = Peerage.get(player.server);
        Peerage.Peer peer = peerage.of(player.getUUID());
        peer.name = picks.fullName();
        Ranks.get(player.server).set(player.getUUID(), rafasconquest.character.Rank.of(picks.militaryRank()));
        if (picks.title() == CharacterPicks.TITLE_HOLD) {
            Talk.takePlace(player, map.realm().holderOf(picks.place()));
        } else {
            peerage.release(player.getUUID());
            peer.title = picks.title() == CharacterPicks.TITLE_KNIGHT ? NobleTitle.KNIGHT : NobleTitle.NONE;
            Faction team = faction(map, picks.nation());
            ConquestServer server = ConquestServer.get();
            if (team != null && server != null) {
                server.recruits().join(player, team);
            }
        }
        peerage.changed();
        PeerageSync.toAll(player.server);

        ItemStack weapon = Armoury.startingWeapon(Race.values()[picks.race()].homeland(), PlayerStats.WEAPONS[picks.weapon()]);
        give(player, weapon, null);
        give(player, new ItemStack(rafasconquest.content.ConquestContent.GUIDE_BOOK.get()), null); // the tutorial book
        give(player, new ItemStack(rafasconquest.content.ConquestContent.NEWSPAPER.get()), null);
        if (!picks.headOrnament().isEmpty()) {
            give(player, Armoury.decorated("minecraft:leather_helmet", picks.headOrnament()), EquipmentSlot.HEAD);
        }
        if (!picks.bodyOrnament().isEmpty()) {
            give(player, Armoury.decorated("minecraft:leather_chestplate", picks.bodyOrnament()), EquipmentSlot.CHEST);
        }
    }

    /** Worn in {@code slot} if it is free, else into the pack (dropped if full). */
    private static void give(ServerPlayer player, @Nullable ItemStack stack, @Nullable EquipmentSlot slot) {
        if (stack == null) {
            return;
        }
        if (slot != null && player.getItemBySlot(slot).isEmpty()) {
            player.setItemSlot(slot, stack);
        } else if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** The character's own rows in the stats window. */
    static List<String[]> rows(ServerPlayer player) {
        CompoundTag s = PlayerStats.settings(player);
        List<String[]> rows = new ArrayList<>();
        if (!PlayerStats.created(player)) {
            return rows;
        }
        int race = s.getInt(RACE);
        rows.add(new String[]{"Race", (race >= 0 && race < Race.values().length ? Race.values()[race].title() : "?")
                + ", " + (s.getBoolean(FEMALE) ? "feminine" : "masculine")});
        int[] traits = s.getIntArray(TRAITS);
        rows.add(new String[]{"Own traits", String.join(", ", Arrays.stream(traits).filter(t -> t >= 0 && t < Personality.values().length)
                .mapToObj(t -> Personality.values()[t].title()).toList())});
        List<String> skills = new ArrayList<>();
        for (Stat stat : Stat.values()) {
            int bonus = 0;
            for (int t : traits) {
                bonus += t >= 0 && t < Personality.values().length ? Personality.values()[t].modifies(stat) : 0;
            }
            skills.add(stat.title() + " " + Math.max(0, s.getInt(stat.title()) + bonus));
        }
        rows.add(new String[]{"Skills", String.join(", ", skills)});
        int school = s.getInt(SCHOOL);
        rows.add(new String[]{"Attunement", school >= 0 && school < Dojos.School.values().length ? Dojos.School.values()[school].title() : "None"});
        BaseMap map = ConquestRuntime.map();
        int org = s.getInt(ORGANIZATION);
        if (map != null && org >= 0 && org < map.realm().organizations().size()) {
            Organization o = map.realm().organizations().get(org);
            rows.add(new String[]{"Organization", o.name()});
        }
        SeatCities.City city = map == null ? null : city(map, s.getInt(PLACE));
        int faction = s.getInt(FACTION);
        if (city != null && faction >= 0) {
            CityFactions.Lineup lineup = CityFactions.lineup(city, map.names().get(city.province()));
            if (faction < lineup.size()) {
                rows.add(new String[]{"City faction", lineup.names()[faction] + " (rank " + s.getInt(FACTION_RANK) + ", standing "
                        + s.getInt(FACTION_STANDING) + ")"});
            }
        }
        return rows;
    }

    /** What others see of the player's character ({@link CharacterPicks#looks}; empty before one is made). */
    public static int[] looks(ServerPlayer player) {
        return PlayerStats.settings(player).getIntArray(LOOKS);
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // Everyone's looks to the newcomer, and theirs to everyone.
        for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
            ConquestNetwork.sendLooks(player, other.getUUID(), looks(other));
        }
        ConquestNetwork.sendLooks(player.server, player.getUUID(), looks(player));
        if (!PlayerStats.created(player)) {
            open(player);
        } else if (player.level().dimension() == SpawnRoom.DIMENSION) {
            goHome(player); // left mid-loading: on to their place
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CREATING.remove(player.getUUID());
            leaveRoom(player.server, player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Vec3 at = CREATING.get(player.getUUID());
            if (at == null) {
                return;
            }
            if (player.position().distanceToSqr(at) > 0.01 && (!ROOMS.containsKey(player.getUUID()) || player.level().dimension() == SpawnRoom.DIMENSION)) {
                player.teleportTo(at.x, at.y, at.z);
            }
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            // The loading screen closes whatever opened under it on join: ask again until the client has it up.
            if (player.tickCount % 40 == 0) {
                send(player);
            }
        }
    }

    @SubscribeEvent
    public static void onHurt(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && creating(player)) {
            event.setCanceled(true);
        }
    }
}
