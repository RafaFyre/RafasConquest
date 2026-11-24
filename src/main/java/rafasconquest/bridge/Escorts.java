package rafasconquest.bridge;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rafasconquest.RafasConquest;
import rafasconquest.core.CityLayout;
import rafasconquest.core.SeaLanes;
import rafasconquest.core.SeatCities;
import rafasconquest.core.TitleMap;
import rafasconquest.data.Dialogue;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.PlayerStats;
import rafasconquest.peerage.Talk;
import rafasconquest.people.CityFactions;
import rafasconquest.worldgen.ConquestRuntime;
import rafasconquest.worldgen.Harbour;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Chartered Company's first task ({@code dialogue/escort.toml}): accompany one of the port's real lane ships
 * ({@link SeaLanes}) to the far port of its voyage and back. The ship waits moored at the end of the sea gate's pier
 * ({@link SableShips#PIER}); its galleyman stands there and lets the player aboard (with their partner) on seeing their
 * boarding pass. They must stay aboard the whole voyage; once she is home they report to the officer who briefed them,
 * by the next morning, for faction standing and the word on what comes next.
 * shortcut: escorts are held in memory only (gone on logout or restart); persist them with the faction quests.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class Escorts {
    private static final String PASS = "rafasconquest_pass";
    private static final String GALLEYMAN = "rafasconquest_galleyman";
    /** Blocks out to the side of the pier's middle the ship lies, past half her beam. */
    private static final double ALONGSIDE = 4;
    /** Blocks from the ship a player may stray before they have left her. */
    private static final double ABOARD = 48;
    /** How near a port's middle the ship must come to have reached it. */
    private static final double REACHED = 400;

    private enum Phase { BOARD, OUT, BACK, REPORT, FAILED }

    private static final class Escort {
        final String ship;
        final String shipName;
        final String home;
        final String destination;
        final int[] pier;
        final CityFactions.Lineup lineup;
        final int group;
        final int rank;
        final String partnerName;
        UUID partner;
        final String briefer;
        final String title;
        final int colour;
        final int accent;
        final long deadline;
        Phase phase = Phase.BOARD;
        UUID galleyman;

        Escort(String ship, String shipName, String home, String destination, int[] pier, CityFactions.Lineup lineup, int group, int rank,
               String partnerName, UUID partner, String briefer, String title, int colour, int accent, long deadline) {
            this.ship = ship;
            this.shipName = shipName;
            this.home = home;
            this.destination = destination;
            this.pier = pier;
            this.lineup = lineup;
            this.group = group;
            this.rank = rank;
            this.partnerName = partnerName;
            this.partner = partner;
            this.briefer = briefer;
            this.title = title;
            this.colour = colour;
            this.accent = accent;
            this.deadline = deadline;
        }

        Object[] vars(ServerPlayer player) {
            return new Object[]{"player", PlayerStats.characterName(player), "ship", shipName, "destination", destination,
                    "city", home, "partner", partnerName, "briefer", briefer};
        }
    }

    private static final Map<UUID, Escort> ESCORTS = new HashMap<>();

    private Escorts() {
    }

    /**
     * Sets the player's escort going: the moored ship of their port that stays longest, sent to wait at the gate pier,
     * and their boarding pass. {ship name, destination}, or null if the port has no gate pier or no ship moored.
     */
    static String[] begin(ServerPlayer player, SeatCities.City city, CityFactions.Lineup lineup, int group, int rank, String partnerName,
                          UUID partner, String briefer, String title, int colour, int accent) {
        BaseMap map = ConquestRuntime.map();
        if (map == null || !city.port()) {
            return null;
        }
        int[] pier = Harbour.gatePier(new CityLayout.Site(city.x(), city.z(), city.tier().ordinal() >= TitleMap.Tier.KINGDOM.ordinal(), city.districts()));
        if (pier == null) {
            return null;
        }
        String home = map.names().get(city.province());
        long time = player.serverLevel().getGameTime();
        SeaLanes.Ship best = null;
        SeaLanes.Voyaging bestVoyage = null;
        for (SeaLanes.Ship s : SeaLanes.at(map.roads().shipping(), time)) {
            if (!s.home().equals(home) || s.lane() != null || s.vx() != 0 || s.vz() != 0 || SableShips.PIER.containsKey(s.id())) {
                continue;
            }
            SeaLanes.Voyaging v = SeaLanes.voyaging(map.roads().shipping(), s.id(), time);
            if (v != null && (bestVoyage == null || v.leavesIn() > bestVoyage.leavesIn())) {
                best = s;
                bestVoyage = v;
            }
        }
        if (best == null) {
            return null;
        }
        end(player.getUUID());
        String[] ends = bestVoyage.lane().split(">");
        String destination = ends[0].equals(home) ? ends[1] : ends[0];
        String shipName = Dialogue.line(new java.util.Random(best.id().hashCode()), "briefing.ship_names");
        // She lies alongside the pier, her middle at its end, bow out to sea.
        double side = 2.5 + best.size().width / 2.0 + ALONGSIDE;
        SableShips.PIER.put(best.id(), new double[]{pier[0] + 0.5 - pier[3] * side, pier[1] + 0.5 + pier[2] * side, pier[2], pier[3]});
        long day = player.serverLevel().getDayTime();
        Escort e = new Escort(best.id(), shipName, home, destination, pier, lineup, group, rank, partnerName, partner, briefer, title,
                colour, accent, (day / 24000 + 1) * 24000); // the next sunrise
        ESCORTS.put(player.getUUID(), e);
        ItemStack pass = new ItemStack(Items.PAPER);
        pass.set(DataComponents.CUSTOM_NAME, Component.literal(Dialogue.say("escort.pass", e.vars(player))));
        CompoundTag tag = new CompoundTag();
        tag.putString(PASS, best.id());
        pass.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        player.getInventory().add(pass);
        return new String[]{shipName, destination};
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        BaseMap map = ConquestRuntime.map();
        if (map == null || ESCORTS.isEmpty() || server.overworld().getGameTime() % 20 != 0) {
            return;
        }
        ServerLevel level = server.overworld();
        List<SeaLanes.Ship> ships = SeaLanes.at(map.roads().shipping(), level.getGameTime());
        for (Map.Entry<UUID, Escort> entry : List.copyOf(ESCORTS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Escort e = entry.getValue();
            SeaLanes.Ship ship = ships.stream().filter(s -> s.id().equals(e.ship)).findFirst().map(SableShips::atPier).orElse(null);
            if (player == null || ship == null || player.level() != level) {
                continue;
            }
            double toShip = Math.hypot(player.getX() - ship.x(), player.getZ() - ship.z());
            switch (e.phase) {
                case BOARD -> {
                    if (ship.lane() != null) {
                        fail(player, e, "escort.missed");
                    } else if (e.galleyman == null && Math.hypot(player.getX() - e.pier[0], player.getZ() - e.pier[1]) < 64) {
                        galleyman(level, e);
                    }
                }
                case OUT -> {
                    if (toShip > ABOARD) {
                        fail(player, e, "escort.left");
                    } else if (near(map, e.destination, ship)) {
                        e.phase = Phase.BACK;
                        tell(player, "escort.reached", e);
                    }
                }
                case BACK -> {
                    if (toShip > ABOARD) {
                        fail(player, e, "escort.left");
                    } else if (ship.lane() == null && near(map, e.home, ship)) {
                        e.phase = Phase.REPORT;
                        SableShips.PIER.remove(e.ship);
                        tell(player, "escort.home", e);
                    }
                }
                default -> {
                }
            }
        }
    }

    /** No Recruits menus on the briefing pair or the galleyman: the galleyman checks a pass; the officer hears the report. */
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        Entity target = event.getTarget();
        if (!target.getTags().contains(Briefings.TAG) && !target.getTags().contains(GALLEYMAN)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Escort e = ESCORTS.get(player.getUUID());
        if (target.getTags().contains(GALLEYMAN)) {
            board(player, e);
        } else if (target.getTags().contains(Briefings.BRIEFER) && target.getTags().contains(Briefings.OF + player.getUUID()) && e != null) {
            report(player, e, target);
        }
    }

    @SubscribeEvent
    public static void onInteractAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getTarget().getTags().contains(Briefings.TAG) || event.getTarget().getTags().contains(GALLEYMAN)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        end(event.getEntity().getUUID());
    }

    /** The galleyman sees the pass in the player's hand and puts them, and their partner, on her deck. */
    private static void board(ServerPlayer player, Escort e) {
        if (e == null || e.phase != Phase.BOARD) {
            say(player, "escort.galleyman.no_business", null);
            return;
        }
        CustomData data = player.getMainHandItem().get(DataComponents.CUSTOM_DATA);
        if (data == null || !e.ship.equals(data.copyTag().getString(PASS))) {
            say(player, "escort.galleyman.no_pass", e);
            return;
        }
        double[] deck = SableShips.deck(e.ship);
        if (deck == null) {
            say(player, "escort.galleyman.not_here", e);
            return;
        }
        say(player, "escort.galleyman.aboard", e);
        ServerLevel level = player.serverLevel();
        player.teleportTo(level, deck[0], deck[1], deck[2], player.getYRot(), player.getXRot());
        // The partner comes along: whoever stood in the briefing room goes, and steps aboard beside the player.
        Entity old = e.partner == null ? null : level.getEntity(e.partner);
        if (old != null) {
            old.discard();
        }
        AbstractRecruitEntity partner = Briefings.member(level, e.lineup, e.group, e.rank, e.partnerName, player);
        if (partner != null) {
            Briefings.stand(level, partner, deck[0] + 1, deck[1], deck[2], player.getYRot());
            e.partner = partner.getUUID();
        }
        e.phase = Phase.OUT;
    }

    /** The report to the officer: standing and the word on what comes next if she is home by morning, else a dressing-down. */
    private static void report(ServerPlayer player, Escort e, Entity briefer) {
        String said;
        if (e.phase == Phase.REPORT) {
            boolean late = player.serverLevel().getDayTime() > e.deadline;
            if (!late) {
                rafasconquest.peerage.CharacterCreation.earnStanding(player, 1);
            }
            said = late ? "escort.report.late" : "escort.report.done";
        } else if (e.phase == Phase.FAILED) {
            said = "escort.report.failed";
        } else {
            said = "escort.report.not_yet";
        }
        List<String> lines = new java.util.ArrayList<>(List.of(Dialogue.say(said, e.vars(player))));
        if (said.equals("escort.report.done")) {
            lines.add(Dialogue.say("escort.report.next", e.vars(player)));
        }
        ConquestNetwork.sendTalk(player, List.of(new Talk.View(briefer.getId(), e.briefer, e.title, e.colour, e.accent, lines,
                List.of(new Talk.Option("bye", Dialogue.say("briefing.options.understood"))))));
        if (e.phase == Phase.REPORT || e.phase == Phase.FAILED) {
            end(player.getUUID());
        }
    }

    private static void galleyman(ServerLevel level, Escort e) {
        if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(e.pier[0], 0, e.pier[1]))) {
            return;
        }
        AbstractRecruitEntity g = Briefings.member(level, e.lineup, e.group, 1, Dialogue.say("escort.galleyman.name"), null);
        if (g == null) {
            return;
        }
        g.addTag(GALLEYMAN);
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, e.pier[0], e.pier[1]);
        // At the pier's end, facing across to the ship.
        Briefings.stand(level, g, e.pier[0] + 0.5, y, e.pier[1] + 0.5, Briefings.yaw(-e.pier[3], e.pier[2]));
        e.galleyman = g.getUUID();
    }

    private static boolean near(BaseMap map, String port, SeaLanes.Ship ship) {
        for (SeatCities.City c : map.cities()) {
            if (map.names().get(c.province()).equals(port)) {
                return Math.hypot(ship.x() - c.x(), ship.z() - c.z()) < REACHED + c.size() / 2.0;
            }
        }
        return false;
    }

    private static void fail(ServerPlayer player, Escort e, String key) {
        e.phase = Phase.FAILED;
        SableShips.PIER.remove(e.ship);
        tell(player, key, e);
    }

    private static void tell(ServerPlayer player, String key, Escort e) {
        player.sendSystemMessage(Component.literal(Dialogue.say(key, e.vars(player))));
    }

    private static void say(ServerPlayer player, String key, Escort e) {
        String line = e == null ? Dialogue.say(key) : Dialogue.say(key, e.vars(player));
        player.sendSystemMessage(Component.literal("<" + Dialogue.say("escort.galleyman.name") + "> " + line));
    }

    /** Ends a player's escort: their ship moors where lane ships do again, and the galleyman goes. */
    private static void end(UUID player) {
        Escort e = ESCORTS.remove(player);
        if (e == null) {
            return;
        }
        SableShips.PIER.remove(e.ship);
        MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        Entity g = server == null || e.galleyman == null ? null : server.overworld().getEntity(e.galleyman);
        if (g != null) {
            g.discard();
        }
    }
}
