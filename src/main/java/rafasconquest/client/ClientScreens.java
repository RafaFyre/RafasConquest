package rafasconquest.client;

import com.talhanation.recruits.client.gui.faction.FactionMainScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import rafasconquest.client.map.ClientMapCache;
import rafasconquest.client.map.FactionMapScreen;
import rafasconquest.net.FactionInfo;

import java.util.List;

/** Client-only entry points the common code reaches through DistExecutor. */
public final class ClientScreens {
    private ClientScreens() {
    }

    /** The Recruits faction menu, as Recruits' own faction key opens it. */
    public static void openFactionMenu(Player player) {
        Minecraft.getInstance().setScreen(new FactionMainScreen(player));
    }

    /**
     * A conversation (a recruiter, a noble, the war council): what follows in one already open, or a new one, unless the
     * player is busy in another screen (they came near while in their inventory, say).
     */
    public static void openTalk(List<rafasconquest.peerage.Talk.View> pages) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DialogueScreen talk) {
            talk.show(pages);
        } else if (mc.screen == null) {
            mc.setScreen(new DialogueScreen(pages));
        }
    }

    /** The player's stats, over the screen they were asked from (the inventory), which closing them goes back to. */
    public static void openStats(rafasconquest.peerage.PlayerStats.View view) {
        Minecraft.getInstance().setScreen(new StatsScreen(Minecraft.getInstance().screen, view));
    }

    /** A Gate Block's door boxes, to edit. */
    public static void openGate(net.minecraft.core.BlockPos pos, int[] left, int[] right) {
        Minecraft.getInstance().setScreen(new GateScreen(pos, left, right));
    }

    /** The server's unit cards; in single player its cards are already this game's own. */
    public static void unitCards(java.util.List<String[]> files) {
        if (!Minecraft.getInstance().hasSingleplayerServer()) {
            rafasconquest.battle.UnitCards.replace(files.stream().filter(f -> !f[0].equals("hulls")).toList());
            rafasconquest.style.ShipHulls.replace(files.stream().filter(f -> f[0].equals("hulls")).toList());
        }
    }

    /** A Character Marker's settings, to edit. */
    public static void openMarker(net.minecraft.core.BlockPos pos, rafasconquest.style.MarkerSpec spec) {
        Minecraft.getInstance().setScreen(new MarkerScreen(pos, spec));
    }

    /** A Dock Block's docking box. */
    public static void openDock(net.minecraft.core.BlockPos pos, boolean sky, int[] box) {
        Minecraft.getInstance().setScreen(new DockScreen(pos, sky, box));
    }

    /** A quest board's notices. */
    public static void openBoard(rafasconquest.peerage.Boards.View view) {
        Minecraft.getInstance().setScreen(new BoardScreen(view));
    }

    /** The world map, opened from the World Map item; closing it goes back to the game. */
    public static void openWorldMap() {
        Minecraft.getInstance().setScreen(new FactionMapScreen(null));
    }

    /** Rafa's guide book. */
    public static void openGuide() {
        Minecraft.getInstance().setScreen(new GuideScreen());
    }

    /** The newspaper. */
    public static void openNewspaper() {
        Minecraft.getInstance().setScreen(new NewspaperScreen());
    }

    /** The grand strategy screen: the world map with the player's fief over it. */
    public static void openGrandStrategy(rafasconquest.peerage.GrandStrategy.View view) {
        rafasconquest.client.map.GrandStrategyScreen open = rafasconquest.client.map.GrandStrategyScreen.shown();
        if (open != null) {
            open.refresh(view); // an army order's answer: keep the camera where it is (and any menu over the map)
            return;
        }
        Minecraft.getInstance().setScreen(new rafasconquest.client.map.GrandStrategyScreen(view));
    }

    /** The server called the player out of the city manager (a battle muster). */
    public static void closeCityManager() {
        if (CityManagerScreen.behind != null) {
            Minecraft.getInstance().setScreen(CityManagerScreen.behind); // back under the court or idea tree first, so closing it puts the camera back
        }
        if (Minecraft.getInstance().screen instanceof CityManagerScreen) {
            Minecraft.getInstance().setScreen(null);
        }
    }

    public static void openFirstStone(rafasconquest.net.ConquestNetwork.FirstStoneView view) {
        Minecraft.getInstance().setScreen(new FirstStoneScreen(view));
    }

    /** The city manager over a founded city, which the client's world map doesn't have. */
    public static void openFoundedCity(rafasconquest.net.ConquestNetwork.CityOpen open) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            mc.setScreen(new CityManagerScreen(rafasconquest.peerage.FirstStone.city(open.x(), open.z(), open.province()), open.name()));
        }
    }

    /** The server has the player in the character creator (asked again until it is up). */
    public static void openCreator(boolean titles, boolean magic, int[] schools, net.minecraft.core.BlockPos room) {
        Minecraft mc = Minecraft.getInstance();
        // not over the pause menu (and its settings) the player went to from the creator
        if (mc.player != null && !(mc.screen instanceof CharacterCreatorScreen) && CharacterCreatorScreen.paused == null) {
            LoadingSpawnScreen.stage(0); // a refused Finalize: back to the creator
            mc.setScreen(new CharacterCreatorScreen(titles, magic, schools, room));
        }
    }

    /** The server has the player in a court hall, out of session; or ({@code back}) over their city again. */
    public static void openCourtView(boolean back) {
        if (!back) {
            Minecraft.getInstance().setScreen(new CourtViewScreen());
        } else if (CourtViewScreen.city != null) {
            Minecraft.getInstance().setScreen(new CityManagerScreen(CourtViewScreen.city, CourtViewScreen.cityName));
        }
    }

    public static void receiveFactionInfo(List<FactionInfo> factions) {
        if (Minecraft.getInstance().screen instanceof FactionInfoScreen screen) {
            screen.setFactions(factions);
        } else if (Minecraft.getInstance().screen instanceof FactionMapScreen screen) {
            screen.setFactions(factions);
        }
    }

    public static void receiveBaseMapPart(int index, int count, byte[] bytes) {
        if (ClientMapCache.accept(index, count, bytes) && Minecraft.getInstance().screen instanceof FactionMapScreen screen) {
            screen.onBaseMap();
        }
    }
}
