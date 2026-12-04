package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rafasconquest.client.map.ClientMapCache;
import rafasconquest.core.Dojos;
import rafasconquest.core.SeatCities;
import rafasconquest.core.TitleMap;
import rafasconquest.gear.Armoury;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.CharacterCreation;
import rafasconquest.peerage.CharacterPicks;
import rafasconquest.peerage.PlayerStats;
import rafasconquest.people.CityFactions;
import rafasconquest.people.Culture;
import rafasconquest.people.Looks;
import rafasconquest.people.Organization;
import rafasconquest.people.Personality;
import rafasconquest.people.Race;
import rafasconquest.people.Stat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * The character creator, laid out as Deepwoken's: the sections as tabs down the left, the player standing in the middle,
 * the chosen section's options on the right, and the name with Finalize Character under the player. Opened by the server
 * (first join, after a wipe, or an op's {@code /pve creator}); it stays up until Finalize. Rerolls are free; the server
 * checks every pick again.
 */
final class CharacterCreatorScreen extends Screen {
    static final String[] TABS = {"Race & Body Type", "Names", "Face", "Facial Markings", "Ornaments", "Starting Weapons",
            "Attunement", "Core Attributes", "Boons & Flaws", "Origins", "Echoes"};
    private static final String[] ABOUT = {
            "Your race decides your culture: the sounds of your names and the look of your gear.",
            "Rolled from your culture's names. Rerolls are free, or type your own.",
            "Your skin, from your race's land, and the colour of your eyes, hair and beard.",
            "Warpaint, scars and tattoos.",
            "A decoration for your head and one for your body. The grandest are locked for now.",
            "Your first weapon: light, medium or heavy, in your land's look.",
            "Your school. More are found in this world at dojos and through quests.",
            CharacterPicks.POINTS + " points across your attributes and skills. Traits add to skills on top.",
            "Pick one boon to start. Each boon after it brings a flaw, up to " + CharacterPicks.MAX_BOONS + " boons.",
            "Where you come from: your nation, a place in it, your title and your standing.",
            ""};
    private static final String[] ORIGIN_PARTS = {"Nation", "Place", "Title", "Rank", "Sanctum", "Faction"};
    private static final int ATTUNEMENT_TAB = 6;
    private static final int TAB_W = 112;
    private static final int TAB_H = 18;
    private static final int TAB_GAP = 3;
    private static final int ROW = 17;
    private static final int PANEL_FILL = 0xC0101214;
    private static final int PANEL_EDGE = 0xFF555658;
    private static final int BAD = 0xFFE07A6A;

    /** The picks of the last creator opened this session, so a creator sent back (a refused Finalize) keeps them. */
    @Nullable
    private static CharacterPicks last;

    private final boolean unlocked;
    /** The world has the magic system; without it there is no Attunement tab and none is needed. */
    private final boolean magic;
    private final boolean[] schools = new boolean[Dojos.School.values().length];
    private final Random random = new Random();
    private final List<Button> tabs = new ArrayList<>();
    private final Map<String, Integer> pages = new HashMap<>();
    private CharacterPicks picks;
    private int tab;
    private int originPart;
    private boolean bodyOrnaments;
    /** The Face tab's part: skin, eyes, hair, beard. */
    private int facePart;
    /** The player drawn in the panel when there is no spawn room to show them in. */
    @Nullable
    private RemotePlayer guiFigure;
    private final net.minecraft.core.BlockPos room;
    private Button finalize;
    private int panelX;
    private int panelW;
    private int contentTop;

    CharacterCreatorScreen(boolean unlocked, boolean magic, int[] schools, net.minecraft.core.BlockPos room) {
        super(Component.literal("Character Creator"));
        this.unlocked = unlocked;
        this.magic = magic;
        this.room = room;
        for (int s : schools) {
            if (s >= 0 && s < this.schools.length) {
                this.schools[s] = true;
            }
        }
        picks = last != null ? last : CharacterPicks.blank(random.nextInt(Race.values().length), random.nextBoolean());
    }

    @Nullable
    private static BaseMap map() {
        return ClientMapCache.map();
    }

    @Override
    protected void init() {
        if (map() == null) {
            ConquestNetwork.requestBaseMap();
        }
        tabs.clear();
        int shownTabs = TABS.length - (magic ? 0 : 1);
        int top = Math.max(8, (height - shownTabs * (TAB_H + TAB_GAP)) / 2);
        int row = 0;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            Button b = addRenderableWidget(Button.builder(Component.literal(TABS[i]), x -> {
                tab = index;
                rebuildWidgets();
            }).bounds(10, top + row * (TAB_H + TAB_GAP), TAB_W, TAB_H).build());
            b.active = i != tab;
            b.visible = magic || i != ATTUNEMENT_TAB;
            row += b.visible ? 1 : 0;
            tabs.add(b);
        }
        panelW = Math.min(230, width / 3);
        panelX = width - panelW - 10;
        contentTop = 66;
        finalize = addRenderableWidget(Button.builder(Component.literal("Finalize Character"), b -> {
            last = picks;
            ConquestNetwork.finalizeCreator(picks);
            LoadingSpawnScreen.stage(1); // black until the place is loaded; a refusal brings the creator back
        }).bounds(width / 2 - 60, height - 26, 120, 20).build());
        switch (tab) {
            case 0 -> race();
            case 1 -> names();
            case 2 -> face();
            case 3 -> choice("marking", Looks.MARKINGS, picks.marking(), i -> picks = picks.withFace(picks.skin(), picks.eye(), picks.hair(), picks.beard(), i));
            case 4 -> ornaments();
            case 5 -> weapons();
            case ATTUNEMENT_TAB -> attunement();
            case 7 -> attributes();
            case 8 -> traits();
            case 9 -> origins();
            default -> {
            }
        }
        dressFigure();
        finalize.active = problem() == null;
    }

    // --- The sections ---

    /** Skin (the race's land's tones), eyes, hair and beard (none on a feminine body), each with a free Reroll. */
    private void face() {
        String[] parts = picks.female() ? new String[]{"Skin", "Eyes", "Hair"} : new String[]{"Skin", "Eyes", "Hair", "Beard"};
        facePart = Math.min(facePart, parts.length - 1);
        int w = (panelW - 12 - (parts.length - 1) * 4) / parts.length;
        for (int i = 0; i < parts.length; i++) {
            int index = i;
            button(parts[i], panelX + 6 + i * (w + 4), contentTop, w, () -> facePart = index).active = i != facePart;
        }
        int top = contentTop + ROW + 4;
        List<String> options = new ArrayList<>();
        int chosen;
        switch (facePart) {
            case 0 -> {
                for (int i = 1; i <= Looks.skinCount(Race.values()[picks.race()]); i++) {
                    options.add("Skin " + i);
                }
                chosen = picks.skin();
            }
            case 1 -> {
                options.addAll(List.of(Looks.EYE_NAMES));
                chosen = picks.eye();
            }
            case 2 -> {
                options.addAll(List.of(Looks.HAIR_NAMES));
                chosen = picks.hair();
            }
            default -> {
                options.add("Clean-shaven");
                options.addAll(List.of(Looks.HAIR_NAMES));
                chosen = picks.beard();
            }
        }
        IntConsumer pick = i -> picks = switch (facePart) {
            case 0 -> picks.withFace(i, picks.eye(), picks.hair(), picks.beard(), picks.marking());
            case 1 -> picks.withFace(picks.skin(), i, picks.hair(), picks.beard(), picks.marking());
            case 2 -> picks.withFace(picks.skin(), picks.eye(), i, picks.beard(), picks.marking());
            default -> picks.withFace(picks.skin(), picks.eye(), picks.hair(), i, picks.marking());
        };
        int y = list("face" + facePart, options, chosen, i -> true, pick, top);
        int count = options.size();
        button("Reroll", panelX + 6, y + 6, panelW - 12, () -> pick.accept(random.nextInt(count)));
    }

    private void race() {
        List<String> races = Arrays.stream(Race.values()).map(Race::title).toList();
        int y = list("race", races, picks.race(), i -> true, i -> {
            // a new land's skin tones: its first skin
            picks = picks.withRace(i, picks.female()).withFace(0, picks.eye(), picks.hair(), picks.beard(), picks.marking());
            rollNames(true, true);
        }, contentTop);
        int half = (panelW - 16) / 2;
        Button m = button("Masculine", panelX + 6, y + 6, half, () -> {
            picks = picks.withRace(picks.race(), false);
            rollNames(true, false);
        });
        m.active = picks.female();
        Button f = button("Feminine", panelX + 10 + half, y + 6, half, () -> {
            picks = picks.withRace(picks.race(), true);
            rollNames(true, false);
        });
        f.active = !picks.female();
    }

    private void names() {
        int w = panelW - 12 - 54;
        EditBox given = addRenderableWidget(new EditBox(font, panelX + 6, contentTop + 10, w, 16, Component.literal("Given name")));
        given.setMaxLength(24);
        given.setValue(picks.given());
        given.setResponder(v -> {
            picks = picks.withNames(v, picks.family());
            finalize.active = problem() == null;
        });
        button("Reroll", panelX + 10 + w, contentTop + 10, 50, () -> rollNames(true, false));
        EditBox family = addRenderableWidget(new EditBox(font, panelX + 6, contentTop + 42, w, 16, Component.literal("Family name")));
        family.setMaxLength(24);
        family.setValue(picks.family());
        family.setResponder(v -> {
            picks = picks.withNames(picks.given(), v);
            finalize.active = problem() == null;
        });
        button("Reroll", panelX + 10 + w, contentTop + 42, 50, () -> rollNames(false, true));
        button("Reroll both", panelX + 6, contentTop + 66, panelW - 12, () -> rollNames(true, true));
    }

    /** A plain choice from a few, with a free Reroll. */
    private void choice(String key, String[] options, int chosen, IntConsumer pick) {
        int y = list(key, List.of(options), chosen, i -> true, pick, contentTop);
        button("Reroll", panelX + 6, y + 6, panelW - 12, () -> {
            pick.accept(random.nextInt(options.length));
            rebuildWidgets();
        });
    }

    private void ornaments() {
        int half = (panelW - 16) / 2;
        button("Head", panelX + 6, contentTop, half, () -> bodyOrnaments = false).active = bodyOrnaments;
        button("Body", panelX + 10 + half, contentTop, half, () -> bodyOrnaments = true).active = !bodyOrnaments;
        List<String> ids = new ArrayList<>();
        ids.add("");
        ids.addAll(Armoury.decorations().get(bodyOrnaments ? 1 : 0));
        String now = bodyOrnaments ? picks.bodyOrnament() : picks.headOrnament();
        List<String> labels = ids.stream().map(id -> id.isEmpty() ? "None" : itemName(id) + (CharacterPicks.lockedOrnament(id) ? " (locked)" : "")).toList();
        list(bodyOrnaments ? "body" : "head", labels, ids.indexOf(now), i -> !CharacterPicks.lockedOrnament(ids.get(i)), i -> {
            String id = ids.get(i);
            picks = bodyOrnaments ? picks.withOrnaments(picks.headOrnament(), id) : picks.withOrnaments(id, picks.bodyOrnament());
        }, contentTop + ROW + 4);
    }

    private void weapons() {
        list("weapon", List.of(PlayerStats.WEAPONS), picks.weapon(), i -> true, i -> picks = picks.withWeapon(i), contentTop);
    }

    private void attunement() {
        List<Dojos.School> shown = Arrays.stream(Dojos.School.values()).filter(s -> schools[s.ordinal()] || !s.hidden()).toList();
        List<String> labels = shown.stream().map(s -> s.title() + (schools[s.ordinal()] ? "" : " (not found)")).toList();
        int chosen = picks.school() < 0 ? -1 : shown.indexOf(Dojos.School.values()[picks.school()]);
        list("school", labels, chosen, i -> schools[shown.get(i).ordinal()], i -> picks = picks.withSchool(shown.get(i).ordinal()), contentTop);
    }

    /** Two columns: the six attributes, then the six skills, each with − and +. */
    private void attributes() {
        int col = (panelW - 16) / 2;
        int half = PlayerStats.ATTRIBUTES.length;
        for (int i = 0; i < CharacterPicks.POINT_NAMES.length; i++) {
            int index = i;
            int x = panelX + 6 + (i < half ? 0 : col + 4);
            int y = contentTop + 12 + (i % half) * ROW;
            button("-", x + col - 30, y, 14, () -> spend(index, -1)).active = picks.points()[i] > 0;
            button("+", x + col - 14, y, 14, () -> spend(index, 1)).active = picks.spent() < CharacterPicks.POINTS;
        }
    }

    private void spend(int index, int by) {
        int[] points = picks.points().clone();
        points[index] = Math.max(0, points[index] + by);
        picks = picks.withPoints(points);
    }

    /** Each opposed pair as a row: the boon, then the flaw. */
    private void traits() {
        Personality[] all = Personality.values();
        int rows = all.length / 2;
        int perPage = Math.max(1, (height - 40 - contentTop) / ROW);
        int page = Math.min(pages.getOrDefault("traits", 0), (rows - 1) / perPage);
        int half = (panelW - 16) / 2;
        for (int r = page * perPage; r < Math.min(rows, (page + 1) * perPage); r++) {
            int y = contentTop + (r - page * perPage) * ROW;
            for (int side = 0; side < 2; side++) {
                Personality t = all[r * 2 + side];
                boolean has = has(t);
                Button b = button((has ? "> " : "") + t.title(), panelX + 6 + side * (half + 4), y, half, () -> toggle(t));
                b.active = has || !has(t.opposite());
            }
        }
        pager("traits", page, (rows - 1) / perPage);
    }

    private boolean has(Personality t) {
        return Arrays.stream(picks.traits()).anyMatch(i -> i == t.ordinal());
    }

    private void toggle(Personality t) {
        picks = picks.withTraits(has(t) ? Arrays.stream(picks.traits()).filter(i -> i != t.ordinal()).toArray()
                : java.util.stream.IntStream.concat(Arrays.stream(picks.traits()), java.util.stream.IntStream.of(t.ordinal())).toArray());
    }

    private void origins() {
        int third = (panelW - 20) / 3;
        for (int i = 0; i < ORIGIN_PARTS.length; i++) {
            int index = i;
            button(ORIGIN_PARTS[i], panelX + 6 + (i % 3) * (third + 4), contentTop + (i / 3) * ROW, third, () -> originPart = index).active = i != originPart;
        }
        int top = contentTop + 2 * ROW + 6;
        BaseMap map = map();
        if (map == null) {
            return;
        }
        switch (originPart) {
            case 0 -> {
                List<Integer> nations = nations(map);
                list("nation", nations.stream().map(n -> map.nations().get(n).name()).toList(), nations.indexOf(picks.nation()), i -> true,
                        i -> picks = picks.withOrigin(nations.get(i), -1, CharacterPicks.TITLE_NONE, picks.militaryRank(), -1, -1, 0), top);
            }
            case 1 -> {
                List<SeatCities.City> places = places(map, picks.nation());
                list("place", places.stream().map(c -> map.names().get(c.province()) + " (" + kind(c) + ")").toList(),
                        places.stream().map(SeatCities.City::province).toList().indexOf(picks.place()), i -> true,
                        i -> picks = picks.withOrigin(picks.nation(), places.get(i).province(), CharacterPicks.TITLE_NONE, picks.militaryRank(), picks.organization(), -1, 0), top);
            }
            case 2 -> {
                SeatCities.City city = picks.place() < 0 ? null : CharacterCreation.city(map, picks.place());
                List<String> titles = new ArrayList<>(List.of("None", "Knight"));
                String problem = city == null ? "Pick a place first." : CharacterCreation.holdProblem(map, null, city, unlocked);
                if (city != null) {
                    int holder = map.realm().holderOf(city.province());
                    titles.add(map.titleName(city.tier(), city.province()) + (holder >= 0 ? ", in " + map.realm().people().get(holder).name() + "'s place" : ""));
                }
                list("title", titles, picks.title(), i -> i < CharacterPicks.TITLE_HOLD || problem == null,
                        i -> picks = picks.withOrigin(picks.nation(), picks.place(), i, picks.militaryRank(), picks.organization(), picks.faction(), picks.factionRank()), top);
            }
            case 3 -> {
                List<String> ranks = new ArrayList<>();
                for (int r = 1; r <= 8; r++) {
                    ranks.add(r + ". " + rafasconquest.character.Rank.of(r).title());
                }
                list("rank", ranks, picks.militaryRank() - 1, i -> unlocked || i < CharacterPicks.START_MILITARY_RANK,
                        i -> picks = picks.withOrigin(picks.nation(), picks.place(), picks.title(), i + 1, picks.organization(), picks.faction(), picks.factionRank()), top);
            }
            case 4 -> {
                List<Integer> orgs = new ArrayList<>(List.of(-1));
                List<Organization> all = map.realm().organizations();
                for (int i = 0; i < all.size(); i++) {
                    if (all.get(i).nation() == picks.nation()) {
                        orgs.add(i);
                    }
                }
                list("sanctum", orgs.stream().map(o -> o < 0 ? "None" : all.get(o).name()).toList(), orgs.indexOf(picks.organization()), i -> true,
                        i -> picks = picks.withOrigin(picks.nation(), picks.place(), picks.title(), picks.militaryRank(), orgs.get(i), picks.faction(), picks.factionRank()), top);
            }
            default -> {
                SeatCities.City city = picks.place() < 0 ? null : CharacterCreation.city(map, picks.place());
                List<String> groups = new ArrayList<>(List.of("None"));
                if (city != null) {
                    groups.addAll(List.of(CityFactions.lineup(city, map.names().get(city.province())).names()));
                }
                int y = list("faction", groups, picks.faction() + 1, i -> true, i -> picks = picks.withOrigin(picks.nation(), picks.place(), picks.title(),
                        picks.militaryRank(), picks.organization(), i - 1, i == 0 ? 0 : Math.max(1, picks.factionRank())), top);
                if (picks.faction() >= 0) {
                    int n = unlocked ? CharacterPicks.MAX_FACTION_RANK : CharacterPicks.START_FACTION_RANK;
                    int w = (panelW - 12 - (n - 1) * 4) / n;
                    for (int r = 1; r <= n; r++) {
                        int rank = r;
                        button("Rank " + r, panelX + 6 + (r - 1) * (w + 4), y + 6, w, () -> picks = picks.withOrigin(picks.nation(), picks.place(),
                                picks.title(), picks.militaryRank(), picks.organization(), picks.faction(), rank)).active = r != picks.factionRank();
                    }
                }
            }
        }
    }

    /** Nations with at least one place to start in. */
    private static List<Integer> nations(BaseMap map) {
        List<Integer> nations = new ArrayList<>();
        for (int n = 0; n < map.nations().size(); n++) {
            if (!places(map, n).isEmpty()) {
                nations.add(n);
            }
        }
        return nations;
    }

    private static List<SeatCities.City> places(BaseMap map, int nation) {
        return map.cities().stream().filter(c -> nation >= 0 && c.province() < map.holders().length && map.holders()[c.province()] == nation).toList();
    }

    private static String kind(SeatCities.City c) {
        return c.tier() == TitleMap.Tier.COUNTY ? "town" : c.tier() == TitleMap.Tier.DUCHY ? "city" : "capital";
    }

    // --- Widgets ---

    private Button button(String label, int x, int y, int w, Runnable press) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> {
            press.run();
            rebuildWidgets();
        }).bounds(x, y, w, ROW - 2).build());
    }

    /** A list of choices, a page at a time; the chosen one shown pressed. Returns the y under it. */
    private int list(String key, List<String> labels, int chosen, IntPredicate open, IntConsumer pick, int top) {
        int perPage = Math.max(1, (height - 60 - top) / ROW);
        int end = Math.max(0, (labels.size() - 1) / perPage);
        int page = Math.min(pages.getOrDefault(key, chosen >= 0 ? chosen / perPage : 0), end);
        int y = top;
        for (int i = page * perPage; i < Math.min(labels.size(), (page + 1) * perPage); i++) {
            int index = i;
            button(labels.get(i), panelX + 6, y, panelW - 12, () -> pick.accept(index)).active = i != chosen && open.test(i);
            y += ROW;
        }
        if (end > 0) {
            pager(key, page, end);
            y += ROW;
        }
        return y;
    }

    private void pager(String key, int page, int last) {
        int y = height - 40;
        button("<", panelX + 6, y, 20, () -> pages.put(key, Math.max(0, page - 1))).active = page > 0;
        button(">", panelX + panelW - 26, y, 20, () -> pages.put(key, Math.min(last, page + 1))).active = page < last;
    }

    // --- Rolling and checking ---

    private void rollNames(boolean given, boolean family) {
        BaseMap map = map();
        List<Culture> cultures = map == null ? List.of() : map.realm().cultures();
        int culture = Race.values()[picks.race()].homeland().ordinal();
        if (culture >= cultures.size()) {
            return;
        }
        Culture c = cultures.get(culture);
        picks = picks.withNames(given ? c.givenName(picks.female(), random) : picks.given(), family ? c.familyName(random) : picks.family());
    }

    @Nullable
    private String problem() {
        String problem = picks.problem(unlocked, magic);
        if (problem == null && magic && picks.school() >= 0 && !schools[picks.school()]) {
            return "That attunement hasn't been found.";
        }
        return problem;
    }

    @Override
    public void tick() {
        // Names roll once the world map (and its cultures) has come.
        if (picks.given().isEmpty() && picks.family().isEmpty() && map() != null) {
            rollNames(true, true);
            rebuildWidgets();
        }
        // The room, once this client has it (the creator can open before the dimension has loaded).
        if (!SpawnRoomView.active() && !room.equals(net.minecraft.core.BlockPos.ZERO)) {
            SpawnRoomView.start(room);
            if (SpawnRoomView.active()) {
                dressFigure();
            }
        }
    }

    // --- The figure ---

    /** The figure shown: the player's stand-in in the room, else one drawn in the panel. */
    @Nullable
    private RemotePlayer figure() {
        if (SpawnRoomView.active()) {
            return SpawnRoomView.figure();
        }
        Minecraft mc = Minecraft.getInstance();
        if (guiFigure == null && mc.player != null && mc.level != null) {
            guiFigure = new RemotePlayer(mc.level, mc.player.getGameProfile());
            guiFigure.setPos(0, -10_000, 0); // no name tag
            Portraits.ownAnimation(guiFigure);
        }
        return guiFigure;
    }

    private void dressFigure() {
        Minecraft mc = Minecraft.getInstance();
        RemotePlayer figure = figure();
        if (figure == null || mc.player == null) {
            return;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            figure.setItemSlot(slot, mc.player.getItemBySlot(slot).copy());
        }
        if (!picks.headOrnament().isEmpty()) {
            ItemStack head = Armoury.decorated("minecraft:leather_helmet", picks.headOrnament());
            figure.setItemSlot(EquipmentSlot.HEAD, head == null ? ItemStack.EMPTY : head);
        }
        if (!picks.bodyOrnament().isEmpty()) {
            ItemStack body = Armoury.decorated("minecraft:leather_chestplate", picks.bodyOrnament());
            figure.setItemSlot(EquipmentSlot.CHEST, body == null ? ItemStack.EMPTY : body);
        }
        if (tab == 5) {
            ItemStack weapon = weapon();
            figure.setItemSlot(EquipmentSlot.MAINHAND, weapon == null ? ItemStack.EMPTY : weapon);
        }
        CharacterSkins.LOOKS.put(figure.getUUID(), picks.looks());
    }

    @Nullable
    private ItemStack weapon() {
        return Armoury.startingWeapon(Race.values()[picks.race()].homeland(), PlayerStats.WEAPONS[picks.weapon()]);
    }

    private static String itemName(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription().getString();
    }

    // --- Drawing ---

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!SpawnRoomView.active()) { // no room: the player in the panel, over the dimmed world
            renderBackground(g, mouseX, mouseY, partialTick);
            RemotePlayer figure = figure();
            if (figure != null) {
                int size = (int) (height * 0.3F);
                InventoryScreen.renderEntityInInventoryFollowsMouse(g, width / 2 - size, 20, width / 2 + size, height - 56,
                        size, 0.0625F, mouseX, mouseY, figure);
            }
        }
        g.fill(panelX - 1, 9, panelX + panelW + 1, height - 15, PANEL_EDGE);
        g.fill(panelX, 10, panelX + panelW, height - 16, PANEL_FILL);
        g.drawString(font, TABS[tab], panelX + 6, 16, Portraits.GOLD);
        g.drawWordWrap(font, Component.literal(tab == TABS.length - 1 ? "Left empty for now." : ABOUT[tab]), panelX + 6, 30, panelW - 12, Portraits.MUTED);
        // The panel under the widgets, then the lines that go beside them.
        renderables.forEach(r -> r.render(g, mouseX, mouseY, partialTick));
        details(g);
        String name = picks.fullName().isEmpty() && minecraft != null && minecraft.player != null
                ? minecraft.player.getGameProfile().getName() : picks.fullName();
        g.drawCenteredString(font, name, width / 2, height - 40, Portraits.TEXT);
        String problem = problem();
        if (problem != null) {
            g.drawCenteredString(font, problem, width / 2, height - 52, BAD);
        }
    }

    /** Lines that go with the section's buttons. */
    private void details(GuiGraphics g) {
        BaseMap map = map();
        int x = panelX + 6;
        switch (tab) {
            case 0 -> {
                int culture = Race.values()[picks.race()].homeland().ordinal();
                if (map != null && culture < map.realm().cultures().size()) {
                    g.drawString(font, "Culture: " + map.realm().cultures().get(culture).name(), x, height - 56, Portraits.TEXT);
                }
            }
            case 1 -> {
                g.drawString(font, "Given name", x, contentTop, Portraits.MUTED);
                g.drawString(font, "Family name", x, contentTop + 32, Portraits.MUTED);
                if (map == null) {
                    g.drawString(font, "Waiting for the world map...", x, contentTop + 88, Portraits.MUTED);
                }
            }
            case 5 -> {
                ItemStack weapon = weapon();
                g.drawWordWrap(font, Component.literal("You start with: " + (weapon == null ? "nothing (no Epic Knights)" : weapon.getHoverName().getString())),
                        x, contentTop + 3 * ROW + 6, panelW - 12, Portraits.TEXT);
            }
            case 7 -> {
                g.drawString(font, "Points left: " + (CharacterPicks.POINTS - picks.spent()), x, contentTop, Portraits.TEXT);
                int col = (panelW - 16) / 2;
                int half = PlayerStats.ATTRIBUTES.length;
                for (int i = 0; i < CharacterPicks.POINT_NAMES.length; i++) {
                    int cx = x + (i < half ? 0 : col + 4);
                    int y = contentTop + 12 + (i % half) * ROW + 4;
                    String value = String.valueOf(picks.points()[i]);
                    if (i >= half) {
                        Stat stat = Stat.values()[i - half];
                        int total = picks.skill(stat);
                        value = total == picks.points()[i] ? value : value + " (" + total + ")";
                    }
                    g.drawString(font, CharacterPicks.POINT_NAMES[i].substring(0, Math.min(5, CharacterPicks.POINT_NAMES[i].length())) + " " + value, cx, y, Portraits.TEXT);
                }
            }
            case 8 -> g.drawString(font, "Boons " + picks.boons() + ", flaws " + (picks.traits().length - picks.boons()), x, height - 56, Portraits.TEXT);
            case 9 -> {
                if (map == null) {
                    g.drawString(font, "Waiting for the world map...", x, contentTop + 2 * ROW + 6, Portraits.MUTED);
                } else if (originPart == 1 && picks.nation() < 0 || originPart == 5 && picks.place() < 0) {
                    g.drawString(font, "Pick a " + (originPart == 1 ? "nation" : "place") + " first.", x, contentTop + 2 * ROW + 6, Portraits.MUTED);
                }
            }
            default -> {
            }
        }
    }

    @Override
    public void removed() {
        if (guiFigure != null) {
            CharacterSkins.LOOKS.remove(guiFigure.getUUID());
        }
        SpawnRoomView.stop();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    /** The creator left for the pause menu; it comes back as soon as no screen is up ({@link SpawnRoomView}). */
    @Nullable
    static CharacterCreatorScreen paused;

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && minecraft != null) {
            paused = this;
            minecraft.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
