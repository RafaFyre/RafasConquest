package rafasconquest.bridge;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rafasconquest.RafasConquest;
import rafasconquest.core.CityLayout;
import rafasconquest.core.SeatCities;
import rafasconquest.data.Dialogue;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.CourtIssues;
import rafasconquest.peerage.PlayerStats;
import rafasconquest.peerage.SpawnHold;
import rafasconquest.peerage.Talk;
import rafasconquest.people.CityFactions;
import rafasconquest.worldgen.ConquestRuntime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * A new city faction member's first briefing ({@code dialogue/briefing.toml}): in the briefing room of their faction's
 * HQ in their city, an officer one rank above them across the table and a partner of their own rank beside them. Once
 * the world has loaded around them the officer asks whether they got that; whichever way they answer, it comes round to
 * the task "from the top", then their questions.
 * shortcut: the briefing is held in memory only (gone if they log out mid-way); the pair stay in the room afterwards.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class Briefings {
    static final String TAG = "rafasconquest_briefing";
    static final String OF = "rafasconquest_briefing_of:";
    /** On the officer who briefed a player (with {@link #OF} that player). */
    static final String BRIEFER = "rafasconquest_briefer";

    /** A briefing: who speaks, the filled-in values, the group's dialogue key, the player's rank, and the questions asked. */
    private static final class Brief {
        final int briefer;
        final String speaker;
        final String title;
        final int colour;
        final int accent;
        final String key;
        final int rank;
        final Object[] vars;
        final List<String> asked = new ArrayList<>();
        boolean open;

        Brief(int briefer, String speaker, String title, int colour, int accent, String key, int rank, Object[] vars) {
            this.briefer = briefer;
            this.speaker = speaker;
            this.title = title;
            this.colour = colour;
            this.accent = accent;
            this.key = key;
            this.rank = rank;
            this.vars = vars;
        }
    }

    private static final Map<UUID, Brief> BRIEFS = new HashMap<>();

    private Briefings() {
    }

    /**
     * The player has been put in the briefing room ({@code room}: {@link rafasconquest.style.FactionHalls#briefing}) of
     * group {@code group}'s HQ in {@code city}, at faction rank {@code rank}: seats the officer and the partner, turns
     * the player to the officer, and holds the briefing until the world has come in around them.
     */
    public static void arrive(ServerPlayer player, SeatCities.City city, int group, int rank, int[] room) {
        BaseMap map = ConquestRuntime.map();
        ServerLevel level = player.serverLevel();
        clear(level, player);
        String cityName = map.names().get(city.province());
        CityFactions.Lineup lineup = CityFactions.lineup(city, cityName);
        Random r = new Random(player.getUUID().getLeastSignificantBits() ^ city.province());
        String brieferName = orElse(CourtEnvoys.name(city.province(), r), "Officer");
        String partnerName = orElse(CourtEnvoys.name(city.province(), r), "Partner");
        String contact = orElse(CourtEnvoys.name(city.province(), r), "the steward");
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        int ux = room[3];
        int uz = room[4];
        // The officer across the table, the partner a step toward the door (back along the hall's depth).
        AbstractRecruitEntity briefer = member(level, lineup, group, Math.min(rafasconquest.peerage.CharacterPicks.MAX_FACTION_RANK, rank + 1), brieferName, player);
        AbstractRecruitEntity partner = member(level, lineup, group, rank, partnerName, player);
        if (briefer == null || partner == null) {
            return;
        }
        float toBriefer = yaw(ux, uz);
        stand(level, briefer, x + 2 * ux, y, z + 2 * uz, toBriefer + 180);
        stand(level, partner, x + uz, y, z - ux, toBriefer); // a step toward the door: back along the depth is (-uz, ux)
        player.teleportTo(level, x, y, z, toBriefer, 0);

        String groupName = CityFactions.fill(CityFactions.ALL.get(group).name(), city.province(), cityName,
                net.minecraft.world.item.DyeColor.byName(lineup.colour(), net.minecraft.world.item.DyeColor.WHITE));
        String hq = (groupName.startsWith("The ") ? "the " + groupName.substring(4) : "the " + groupName) + "'s "
                + switch (room[5]) {
                    case 5 -> "international hq";
                    case 4 -> "national hq";
                    default -> "regional hq";
                };
        String key = CourtIssues.KEYS.get(group);
        briefer.addTag(BRIEFER);
        int dye = CityFactions.ALL.get(group).dye() >= 0 ? CityFactions.ALL.get(group).dye()
                : net.minecraft.world.item.DyeColor.byName(lineup.colour(), net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        String title = groupName + ", rank " + (rank + 1);
        // The Chartered Company's task is a real ship of this port, moored at the gate pier; else a name and a port for the telling.
        String[] voyage = key.equals("chartered_company")
                ? Escorts.begin(player, city, lineup, group, rank, partnerName, partner.getUUID(), brieferName, title, dye, CityFactions.trim(group, rank + 1))
                : null;
        Object[] vars = {"player", PlayerStats.characterName(player), "briefer", brieferName, "partner", partnerName, "npc", contact,
                "faction", groupName, "hq", hq, "city", cityName, "direction", direction(map, city, group, x, z),
                "deadline", Dialogue.say("briefing." + key + ".deadline"), "ship", voyage != null ? voyage[0] : Dialogue.say("briefing.ship_names"),
                "destination", voyage != null ? voyage[1] : destination(map, city, r)};
        BRIEFS.put(player.getUUID(), new Brief(briefer.getId(), brieferName, title, dye, CityFactions.trim(group, rank + 1), key, rank, vars));
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Brief b = BRIEFS.get(player.getUUID());
        if (b != null && !b.open && !SpawnHold.holding(player)) {
            b.open = true; // the world is in: the officer turns to them
            page(player, b, List.of(line(b, "did_you_get_that")),
                    List.of(option("repeat", "repeat"), option("yes", "yes")));
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        BRIEFS.remove(event.getEntity().getUUID());
    }

    /** The player's choice in the briefing ({@code brief:<choice>}). */
    public static void choose(ServerPlayer player, String choice) {
        Brief b = BRIEFS.get(player.getUUID());
        Entity briefer = b == null ? null : player.serverLevel().getEntity(b.briefer);
        if (b == null || briefer == null || briefer.distanceTo(player) > 8) {
            return;
        }
        switch (choice) {
            case "yes" -> page(player, b, List.of(line(b, "dont_believe")), List.of(option("sorry", "sorry")));
            case "repeat", "sorry" -> {
                List<String> lines = new ArrayList<>();
                lines.add(line(b, "from_the_top") + " " + line(b, b.key + ".task"));
                if (b.rank >= 2) {
                    lines.add(line(b, "rank2"));
                }
                page(player, b, lines, questions(b));
            }
            case "where", "ask" -> {
                if (!b.asked.contains(choice)) {
                    b.asked.add(choice);
                }
                page(player, b, List.of(line(b, choice.equals("where") ? "where" : b.key + ".answer")), questions(b));
            }
            default -> {
            }
        }
    }

    /** The questions not yet asked, then the way out. */
    private static List<Talk.Option> questions(Brief b) {
        List<Talk.Option> options = new ArrayList<>();
        if (!b.asked.contains("where")) {
            options.add(option("where", "where"));
        }
        if (!b.asked.contains("ask")) {
            options.add(new Talk.Option("brief:ask", Dialogue.say("briefing." + b.key + ".ask", b.vars)));
        }
        options.add(new Talk.Option("bye", Dialogue.say("briefing.options.understood")));
        return options;
    }

    private static Talk.Option option(String choice, String label) {
        return new Talk.Option("brief:" + choice, Dialogue.say("briefing.options." + label));
    }

    private static String line(Brief b, String key) {
        return Dialogue.say("briefing." + key, b.vars);
    }

    private static void page(ServerPlayer player, Brief b, List<String> lines, List<Talk.Option> options) {
        ConquestNetwork.sendTalk(player, List.of(new Talk.View(b.briefer, b.speaker, b.title, b.colour, b.accent, lines, options)));
    }

    /** A member of the group at a rank, dressed for it, named, and marked as this player's briefing. */
    static AbstractRecruitEntity member(ServerLevel level, CityFactions.Lineup lineup, int group, int rank, String name, ServerPlayer player) {
        AbstractRecruitEntity e = ModEntityTypes.RECRUIT.get().create(level);
        if (e == null) {
            return null;
        }
        CityFactions.Group g = CityFactions.ALL.get(group);
        int dye = g.dye() >= 0 ? g.dye() : net.minecraft.world.item.DyeColor.byName(lineup.colour(), net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        CityFactions.Outfit o = CityFactions.outfit(group, rank);
        String[] decorations = new String[o.decorations().length];
        for (int i = 0; i < decorations.length; i++) {
            decorations[i] = lineup.piece(o.decorations()[i]);
        }
        rafasconquest.gear.Armoury.wearPieces(e, dye, CityFactions.trim(group, rank), lineup.piece(o.head()), lineup.piece(o.chest()),
                lineup.piece(o.legs()), lineup.piece(o.feet()), o.hand(), decorations);
        e.setCustomName(Component.literal(name));
        e.addTag(TAG);
        if (player != null) {
            e.addTag(OF + player.getUUID());
        }
        return e;
    }

    static final String OUTFITS = "rafasconquest_outfits";

    /**
     * Stands one still member of {@code group} per faction rank in a row before the player, facing them, dressed as
     * briefings dress them; clears the row this command made before.
     * shortcut: a white city colour stands in for the city's own ("{colour}" pieces); take the nearest city's if it matters.
     */
    public static void showOutfits(ServerPlayer player, int group) {
        ServerLevel level = player.serverLevel();
        level.getEntities((Entity) null, player.getBoundingBox().inflate(32), e -> e.getTags().contains(OUTFITS)).forEach(Entity::discard);
        CityFactions.Lineup lineup = new CityFactions.Lineup(0, "", new int[0], new String[0], new int[0], new int[0], "white");
        net.minecraft.world.phys.Vec3 look = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot());
        net.minecraft.world.phys.Vec3 side = new net.minecraft.world.phys.Vec3(-look.z, 0, look.x);
        int ranks = rafasconquest.peerage.CharacterPicks.MAX_FACTION_RANK;
        for (int rank = 1; rank <= ranks; rank++) {
            AbstractRecruitEntity e = member(level, lineup, group, rank, "Rank " + rank, null);
            if (e == null) {
                return;
            }
            e.addTag(OUTFITS);
            net.minecraft.world.phys.Vec3 at = player.position().add(look.scale(5)).add(side.scale((rank - (ranks + 1) / 2.0) * 2));
            stand(level, e, at.x, player.getY(), at.z, player.getYRot() + 180);
        }
    }

    static void stand(ServerLevel level, AbstractRecruitEntity e, double x, double y, double z, float yaw) {
        e.moveTo(x, y, z, yaw, 0);
        e.setYHeadRot(yaw);
        e.setYBodyRot(yaw);
        e.setNoAi(true); // they stand at the table
        e.setInvulnerable(true);
        e.setPersistenceRequired();
        level.addFreshEntity(e);
    }

    /** Clears this player's earlier briefing pair, if any stand near. */
    private static void clear(ServerLevel level, ServerPlayer player) {
        String mine = OF + player.getUUID();
        AABB near = player.getBoundingBox().inflate(16);
        level.getEntities((Entity) null, near, e -> e.getTags().contains(mine)).forEach(Entity::discard);
    }

    /** The Minecraft yaw facing along (dx, dz). */
    static float yaw(int dx, int dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** The way to head: the Chartered Company to the docks, everyone else out of the city, away from its middle. */
    private static String direction(BaseMap map, SeatCities.City city, int group, double x, double z) {
        if (CourtIssues.KEYS.get(group).equals("chartered_company") && city.port()) {
            return CityLayout.Side.values()[city.harbour()].name().toLowerCase(java.util.Locale.ROOT);
        }
        double dx = x - city.x();
        double dz = z - city.z();
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx > 0 ? "east" : "west";
        }
        return dz > 0 ? "south" : "north";
    }

    /** Another port's name, else "the next port". */
    private static String destination(BaseMap map, SeatCities.City city, Random r) {
        List<SeatCities.City> ports = map.cities().stream().filter(c -> c.port() && c != city).toList();
        return ports.isEmpty() ? "the next port" : map.names().get(ports.get(r.nextInt(ports.size())).province());
    }

    private static String orElse(String s, String fallback) {
        return s != null ? s : fallback;
    }
}
