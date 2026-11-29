package rafasconquest.client;

import rafasconquest.people.CityFactions;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rafasconquest.core.CityPlates;
import rafasconquest.core.SeatCities;
import rafasconquest.peerage.CityStock;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.components.Button;
import org.jetbrains.annotations.Nullable;
import rafasconquest.net.ConquestNetwork;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;

/**
 * The city manager, opened from the fief menu on a city the player owns. The server holds the player, unseen, above the
 * city ({@link rafasconquest.peerage.CityManager}); here the view leaves them for a camera circling the city's middle:
 * drag to turn it around, scroll to come nearer or draw back. Esc goes back to the game, a click on the city's name to the
 * fief menu.
 * <p>
 * Over it, Frostpunk 2's HUD: painted by {@link CityHud} at the window's own pixels into one texture (repainted when the
 * window or the day changes); the council's figures are drawn
 * over the city each frame.
 */
public class CityManagerScreen extends Screen {
    private static final double TURN = 0.4;
    private static final ResourceLocation HUD = ResourceLocation.fromNamespaceAndPath("rafasconquest", "city_hud");

    private final SeatCities.City city;
    private Marker camera;
    private boolean hidGui;
    private boolean left;
    private double yaw = 45;
    private double pitch = 40;
    private double radius;
    /** How far the point the camera circles has been moved (WASD) from the city's middle. */
    private double panX;
    private double panZ;
    private double groundY = Double.NaN;
    private final List<AbstractRecruitEntity> council = new ArrayList<>();
    /** A faction's Info scene over the city, opened by its icon at the bottom; its lit figure kept while the screen lasts. */
    private final FactionPoster poster;
    /** The city's four or five groups, as they stand on the rail. */
    private final CityFactions.Lineup lineup;
    private List<CityHud.Spot> spots = List.of();
    private String hudKey = "";
    /** The last city state the server sent; {@link #mine()} says whether it is this city's. */
    @Nullable
    private static ConquestNetwork.CityState state;
    /** Picking plates to flatten or build on: a click toggles one, a drag paints, a right-drag turns the view. */
    private int mode;
    private static final int NONE = 0;
    private static final int FLATTEN = 1;
    private static final int DISTRICT = 2;
    private static final int ROAD = 3;
    private static final int SPECIAL = 4;
    /** The special building being put down (index into the state's files), how it is turned, those placed but not confirmed. */
    private int special;
    private int turns;
    private final List<ConquestNetwork.SpecialOrder> orders = new ArrayList<>();
    @Nullable
    private int[] spot;
    @Nullable
    private Button pick;
    @Nullable
    private Button turn;
    /** Roads drawn and not yet confirmed, and the one being dragged out ({x1, z1, x2, z2}), or null. */
    private final List<int[]> drafts = new ArrayList<>();
    @Nullable
    private int[] drag;
    /** The district kind being placed, a {@link CityStock.District} ordinal. */
    private int kind;
    /** The district (one of its plates) or special building (by index, else -1) whose panel is open, from a right-click. */
    @Nullable
    private Long panelPlate;
    private int panelSpecial = -1;
    private static final int PANEL_W = 236;
    private static final int PANEL_H = 84;
    /** The panel's buttons: labels and the worker change each sends. */
    private static final String[] STAFF_LABELS = {"None", "-100", "-10", "+10", "+100", "Full"};
    private static final int[] STAFF_DELTAS = {Integer.MIN_VALUE, -100, -10, 10, 100, Integer.MAX_VALUE};
    private final List<Button> kinds = new ArrayList<>();
    private boolean paintAdd;
    private final Set<Long> selection = new LinkedHashSet<>();
    @Nullable
    private Long hover;
    @Nullable
    private Button confirm;
    @Nullable
    private Button cancel;

    public CityManagerScreen(SeatCities.City city, String name) {
        super(Component.literal(name));
        this.city = city;
        this.radius = city.size() * 0.9;
        this.lineup = CityFactions.lineup(city, name);
        this.poster = new FactionPoster(lineup);
    }

    @Override
    protected void init() {
        behind = null;
        if (camera == null && minecraft != null) {
            ConquestNetwork.cityView(city.province());
            hidGui = minecraft.options.hideGui;
            minecraft.options.hideGui = true;
            DistantHorizonsLink.lodOnly(true); // the whole city as Distant Horizons draws it, no vanilla chunks
            aim();
        }
        addButtons();
        if (council.isEmpty() && minecraft != null && minecraft.level != null) {
            // One figure per faction (peasantry, merchant guilds, great houses): their own skins, coats and hoods dyed apart.
            for (int f = 0; f < lineup.size(); f++) {
                AbstractRecruitEntity e = FactionPoster.figure(minecraft, lineup, f);
                if (e != null) {
                    council.add(e);
                }
            }
        }
    }

    private void addButtons() {
        confirm = addRenderableWidget(Button.builder(Component.literal("Confirm"), b -> confirm()).bounds(10, height - 80, 90, 20).build());
        cancel = addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> toggle(mode)).bounds(105, height - 80, 70, 20).build());
        kinds.clear();
        CityStock.District[] all = CityStock.District.values();
        for (int i = 0; i < all.length; i++) {
            int k = i;
            kinds.add(addRenderableWidget(Button.builder(Component.literal(all[i].label), b -> {
                kind = k;
                showButtons();
            }).bounds(10 + i * 76, height - 104, 72, 20).build()));
        }
        pick = addRenderableWidget(Button.builder(Component.empty(), b -> {
            special++;
            showButtons();
        }).bounds(10, height - 104, 200, 20).build());
        turn = addRenderableWidget(Button.builder(Component.literal("Turn (R)"), b -> turns++).bounds(215, height - 104, 80, 20).build());
        showButtons();
    }

    /** The special buildings this city's style offers (style files). */
    private List<String> specialFiles() {
        return mine() ? state.specialFiles() : List.of();
    }

    /** A style file's name to show: its file name without the folders or ".nbt". */
    private static String shown(String file) {
        String name = file.substring(file.lastIndexOf('/') + 1);
        return name.endsWith(".nbt") ? name.substring(0, name.length() - 4) : name;
    }

    /** An order's footprint {minX, minZ, maxX, maxZ}, or null if its file is no longer offered. */
    @Nullable
    private int[] footprint(ConquestNetwork.SpecialOrder o) {
        int i = state.specialFiles().indexOf(o.file());
        if (i < 0) {
            return null;
        }
        int[] size = state.specialSizes().get(i);
        return CityPlates.footprint(o.x(), o.z(), size[0], size[1], o.turns());
    }

    /** Why a special building may not stand on {@code box} beside those placed and {@code before}, or null. */
    @Nullable
    private String specialProblem(int[] box, List<int[]> before) {
        List<int[]> specials = new ArrayList<>(state.specials());
        specials.addAll(before);
        return state.plates().specialProblem(box, new HashSet<>(state.flat()), state.districts().keySet(), state.roads(), specials);
    }

    /** The special buildings placed so far that may stand, each beside those before it; up to the first that may not. */
    private List<ConquestNetwork.SpecialOrder> ordersAccepted() {
        List<int[]> boxes = new ArrayList<>();
        List<ConquestNetwork.SpecialOrder> ok = new ArrayList<>();
        for (ConquestNetwork.SpecialOrder o : orders) {
            int[] box = footprint(o);
            if (box == null || specialProblem(box, boxes) != null) {
                break;
            }
            boxes.add(box);
            ok.add(o);
        }
        return ok;
    }

    /** The building under the mouse, as it would be placed: an order, or null if there is none or no ground. */
    @Nullable
    private ConquestNetwork.SpecialOrder hoverOrder() {
        List<String> files = specialFiles();
        if (spot == null || files.isEmpty()) {
            return null;
        }
        return new ConquestNetwork.SpecialOrder(files.get(Math.floorMod(special, files.size())), spot[0], spot[1], Math.floorMod(turns, 4));
    }

    /** Why the building under the mouse may not stand there, or null (also null with no ground under the mouse). */
    @Nullable
    private String hoverProblem() {
        ConquestNetwork.SpecialOrder o = hoverOrder();
        int[] box = o == null ? null : footprint(o);
        return box == null ? null : specialProblem(box, ordersAccepted().stream().map(this::footprint).toList());
    }

    /** Plates no district may go on: those with a district or under a special building. */
    private Set<Long> taken() {
        Set<Long> t = new HashSet<>(state.districts().keySet());
        t.addAll(state.plates().platesUnder(state.specials()));
        return t;
    }

    private boolean mine() {
        return state != null && state.province() == city.province();
    }

    /** The server's last word on the player's own city (also read from the court's Book of Decrees), or null. */
    @Nullable
    public static ConquestNetwork.CityState ownState() {
        return state;
    }

    /** This view's city's state, if it is the player's own, else null. */
    @Nullable
    public ConquestNetwork.CityState own() {
        return mine() ? state : null;
    }

    /** The server's word on a city: its stockpile and plates. */
    public static void state(ConquestNetwork.CityState s) {
        state = s;
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof CityManagerScreen screen && screen.mine()) {
            if (screen.mode == DISTRICT) { // picked plates are flat: only those now built on are done with
                screen.selection.removeAll(s.districts().keySet());
            } else {
                screen.selection.removeAll(s.flat());
                screen.selection.removeAll(s.pending());
            }
        }
    }

    /** Into mode {@code m}, or out of it if already there (Cancel passes the mode it is in). */
    private void toggle(int m) {
        mode = mode == m || !mine() ? NONE : m;
        selection.clear();
        drafts.clear();
        drag = null;
        orders.clear();
        showButtons();
    }

    /** The roads drawn so far that may be laid, each checked beside those before it; up to the first that may not. */
    private List<int[]> roadsAccepted() {
        List<int[]> roads = new ArrayList<>(state.roads());
        List<int[]> ok = new ArrayList<>();
        for (int[] r : drafts) {
            if (state.plates().roadProblem(r, roads, state.districts().keySet(), state.specials()) != null) {
                break;
            }
            roads.add(r);
            ok.add(r);
        }
        return ok;
    }

    /** Why the road being dragged may not be laid, or null. */
    @Nullable
    private String dragProblem() {
        List<int[]> roads = new ArrayList<>(state.roads());
        roads.addAll(roadsAccepted());
        return state.plates().roadProblem(drag, roads, state.districts().keySet(), state.specials());
    }

    private void showButtons() {
        if (confirm == null) {
            return;
        }
        confirm.visible = cancel.visible = mode != NONE;
        for (int i = 0; i < kinds.size(); i++) {
            kinds.get(i).visible = mode == DISTRICT;
            kinds.get(i).active = i != kind; // the kind being placed shows pressed
        }
        List<String> files = specialFiles();
        pick.visible = turn.visible = mode == SPECIAL && !files.isEmpty();
        if (!files.isEmpty()) {
            pick.setMessage(Component.literal(shown(files.get(Math.floorMod(special, files.size()))) + "  (click: next)"));
        }
    }

    /** Plates flat or being levelled: what new ones may grow from. */
    private Set<Long> reach() {
        Set<Long> r = new HashSet<>(state.flat());
        r.addAll(state.pending());
        return r;
    }

    /** The selected plates that may be flattened, or built on in district mode. */
    private List<Long> accepted() {
        return mode == DISTRICT ? state.plates().acceptDistricts(selection, new HashSet<>(state.flat()), taken(),
                state.plates().roadPlates(state.roads())) : state.plates().accept(selection, reach());
    }

    /** Whether one more plate, beside those already accepted, may be picked. */
    private boolean allowed(long k, List<Long> ok) {
        if (mode == DISTRICT) {
            Set<Long> districts = taken();
            districts.addAll(ok);
            return !state.plates().acceptDistricts(List.of(k), new HashSet<>(state.flat()), districts, state.plates().roadPlates(state.roads())).isEmpty();
        }
        Set<Long> reach = reach();
        reach.addAll(ok);
        return !state.plates().accept(List.of(k), reach).isEmpty();
    }

    private void confirm() {
        if (mode == SPECIAL) {
            List<ConquestNetwork.SpecialOrder> ok = ordersAccepted();
            if (!ok.isEmpty()) {
                ConquestNetwork.citySpecial(city.province(), ok);
            }
            orders.clear();
            return;
        }
        if (mode == ROAD) {
            List<int[]> roads = roadsAccepted();
            if (!roads.isEmpty()) {
                ConquestNetwork.cityRoads(city.province(), roads);
            }
            drafts.clear();
            return;
        }
        List<Long> ok = accepted();
        if (!ok.isEmpty()) {
            if (mode == DISTRICT) {
                ConquestNetwork.cityDistrict(city.province(), kind, ok);
            } else {
                ConquestNetwork.cityFlatten(city.province(), ok);
            }
        }
        selection.clear();
    }

    /** The ground under a point of the screen, marched along the camera's ray over the loaded chunks; null over the sky. */
    @Nullable
    private Vec3 ground(double mx, double my) {
        if (camera == null || minecraft.level == null) {
            return null;
        }
        double yawR = Math.toRadians(yaw);
        Vec3 f = forward();
        Vec3 right = new Vec3(-Math.cos(yawR), 0, -Math.sin(yawR));
        Vec3 up = right.cross(f);
        double tan = Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2);
        Vec3 dir = f.add(right.scale((2 * mx / width - 1) * tan * width / height)).add(up.scale((1 - 2 * my / height) * tan)).normalize();
        Vec3 from = camera.position();
        for (double t = 0; t < 600; t += 0.5) {
            Vec3 q = from.add(dir.scale(t));
            int x = Mth.floor(q.x);
            int z = Mth.floor(q.z);
            // Past the loaded chunks, Distant Horizons' terrain (what is drawn there), else the view's ground height while it is read.
            double h;
            if (minecraft.level.hasChunkAt(x, z)) {
                h = minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            } else {
                h = DistantHorizonsLink.ground(x, z);
                if (Double.isNaN(h)) {
                    h = groundY;
                }
            }
            if (q.y <= h) {
                return q;
            }
        }
        return null;
    }

    @Nullable
    private Long plateAt(double mx, double my) {
        Vec3 at = mine() ? ground(mx, my) : null;
        return at == null ? null : state.plates().at(at.x, at.z);
    }

    /**
     * The plates' outlines over the world while picking: flat green, being levelled blue, districts in their kind's
     * colour, picked gold (red: not allowed), the one under the mouse white.
     */
    public static void renderWorld(PoseStack pose, Camera cam) {
        if (!(net.minecraft.client.Minecraft.getInstance().screen instanceof CityManagerScreen s) || !s.mine()) {
            return;
        }
        CityPlates p = state.plates();
        Vec3 c = cam.getPosition();
        if (s.mode == NONE) { // only the district or building whose panel is open
            if (s.panelOpen()) {
                RenderSystem.disableDepthTest();
                if (s.panelSpecial >= 0) {
                    int[] b = state.specials().get(s.panelSpecial);
                    box(pose, c, height(p.at((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)), b, 0x30FFFFFF, 0xFFFFFFFF);
                } else {
                    for (long k : CityPlates.group(state.districts(), s.panelPlate)) {
                        plate(pose, c, p, k, height(k), 0x30FFFFFF, 0xFFFFFFFF);
                    }
                }
                RenderSystem.enableDepthTest();
            }
            return;
        }
        List<Long> ok = s.accepted();
        RenderSystem.disableDepthTest(); // the city is Distant Horizons' terrain, not in the depth buffer
        for (long k : state.flat()) {
            Integer d = state.districts().get(k);
            if (d == null) {
                plate(pose, c, p, k, height(k), 0, 0xA060C060);
            } else {
                int rgb = CityStock.District.values()[d].rgb;
                boolean up = !state.building().containsKey(k); // still going up: faint
                plate(pose, c, p, k, height(k), (up ? 0x50000000 : 0x18000000) | rgb, (up ? 0xE0000000 : 0x80000000) | rgb);
            }
        }
        for (long k : state.pending()) {
            plate(pose, c, p, k, height(k), 0x3060A0E0, 0xE060A0E0);
        }
        // Picked plates, at their own height.
        for (long k : s.selection) {
            boolean good = ok.contains(k);
            plate(pose, c, p, k, height(k), good ? 0x40E0B040 : 0x40D8402C, good ? 0xFFE0B040 : 0xFFD8402C);
        }
        if (s.mode != ROAD && s.hover != null && !s.selection.contains(s.hover)) {
            plate(pose, c, p, s.hover, height(s.hover), 0, s.allowed(s.hover, ok) ? 0xFFFFFFFF : 0xFFD8402C);
        }
        for (int[] r : state.roads()) {
            road(pose, c, p, r, 0x70FFFFFF);
        }
        for (int[] b : state.specials()) {
            box(pose, c, height(p.at((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)), b, 0x30B080E0, 0xC0B080E0);
        }
        if (s.mode == SPECIAL) {
            List<ConquestNetwork.SpecialOrder> good = s.ordersAccepted();
            for (ConquestNetwork.SpecialOrder o : s.orders) {
                int[] b = s.footprint(o);
                if (b != null) {
                    box(pose, c, height(p.at((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)), b, good.contains(o) ? 0x40E0B040 : 0x40D8402C, good.contains(o) ? 0xFFE0B040 : 0xFFD8402C);
                }
            }
            ConquestNetwork.SpecialOrder o = s.hoverOrder();
            int[] b = o == null ? null : s.footprint(o);
            if (b != null) {
                box(pose, c, height(p.at((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)), b, 0, s.hoverProblem() == null ? 0xFFFFFFFF : 0xFFD8402C);
            }
        }
        if (s.mode == ROAD) {
            List<int[]> good = s.roadsAccepted();
            for (int[] r : s.drafts) {
                road(pose, c, p, r, good.contains(r) ? 0xC0E0B040 : 0xC0D8402C);
            }
            if (s.drag != null) {
                road(pose, c, p, s.drag, s.dragProblem() == null ? 0xC0FFFFFF : 0xC0D8402C);
            }
        }
        RenderSystem.enableDepthTest();
    }

    /** A road's band on the ground, 5 wide, in 4-block pieces on the client's land (the city's height on its flat ground). */
    private static void road(PoseStack pose, Vec3 cam, CityPlates p, int[] r, int argb) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        int n = Math.max(1, (int) Math.ceil(CityPlates.length(r) / 4));
        Vec3 last = null;
        for (int k = 0; k <= n; k++) {
            double x = r[0] + 0.5 + (r[2] - r[0]) * (double) k / n;
            double z = r[1] + 0.5 + (r[3] - r[1]) * (double) k / n;
            int bx = Mth.floor(x);
            int bz = Mth.floor(z);
            boolean flat = p.inBoxArea(bx, bz) || state.flat().contains(p.at(bx, bz));
            double y = flat || level == null || !level.hasChunkAt(bx, bz) ? heightAt(bx, bz) + 1 : level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            Vec3 at = new Vec3(x, y, z);
            if (last != null) {
                BattleSpotRing.strip(pose, cam, last, at, (float) CityPlates.ROAD_HALF, argb);
            }
            last = at;
        }
    }

    /** One plate at the height it is levelled to: a fill (none if 0) and its outline. */
    private static void plate(PoseStack pose, Vec3 cam, CityPlates p, long k, int y, int fill, int line) {
        int x0 = p.minX(CityPlates.i(k));
        int z0 = p.minZ(CityPlates.j(k));
        box(pose, cam, y, new int[]{x0, z0, x0 + CityPlates.PLATE - 1, z0 + CityPlates.PLATE - 1}, fill, line);
    }

    // --- The panel of a district or special building: its workers, Frostpunk 2 style. ---

    private boolean panelOpen() {
        return mine() && (panelPlate != null && state.districts().containsKey(panelPlate)
                || panelSpecial >= 0 && panelSpecial < state.specials().size());
    }

    /** Opens the panel of the special building or district under the mouse; closes it over anything else. */
    private void openPanel(double mx, double my) {
        panelPlate = null;
        panelSpecial = -1;
        Vec3 at = ground(mx, my);
        if (at == null) {
            return;
        }
        for (int i = 0; i < state.specials().size(); i++) {
            int[] b = state.specials().get(i);
            if (at.x >= b[0] && at.x < b[2] + 1 && at.z >= b[1] && at.z < b[3] + 1) {
                panelSpecial = i;
                return;
            }
        }
        long k = state.plates().at(at.x, at.z);
        if (state.districts().containsKey(k)) {
            panelPlate = k;
        }
    }

    private int panelX() {
        return width - PANEL_W - 12;
    }

    private int panelY() {
        return height / 2 - panelH() / 2;
    }

    /** The methods the open panel's district may pick (none for a special building, housing or logistics). */
    private List<rafasconquest.peerage.Production.Method> panelMethods() {
        return panelSpecial >= 0 || panelPlate == null ? List.of()
                : rafasconquest.peerage.Production.Method.of(CityStock.District.values()[state.districts().get(panelPlate)]);
    }

    /** The panel's height: taller by an output line and a row of method buttons for each four methods. */
    private int panelH() {
        int n = panelMethods().size();
        return n == 0 ? PANEL_H : PANEL_H + 14 + (n + 3) / 4 * 20;
    }

    /** The method the panel's district works by: its first plate's, else the first it may pick (as the server reckons it). */
    private rafasconquest.peerage.Production.Method panelMethod() {
        List<rafasconquest.peerage.Production.Method> may = panelMethods();
        Integer m = state.methods().get(CityPlates.group(state.districts(), panelPlate).get(0));
        return m != null && m >= 0 && m < rafasconquest.peerage.Production.Method.values().length
                && may.contains(rafasconquest.peerage.Production.Method.values()[m]) ? rafasconquest.peerage.Production.Method.values()[m] : may.get(0);
    }

    /** The {@code i}th method button's top-left corner. */
    private int[] methodButton(int i) {
        return new int[]{panelX() + 6 + i % 4 * 57, panelY() + 62 + i / 4 * 20};
    }

    /** A click on the open panel: a staffing button, or its close box. True if it was on the panel. */
    private boolean panelClick(double mx, double my, int button) {
        int x = panelX();
        int y = panelY();
        if (mx < x || my < y || mx >= x + PANEL_W || my >= y + panelH()) {
            return false;
        }
        if (button == 0 && mx >= x + PANEL_W - 14 && my < y + 14) {
            panelPlate = null;
            panelSpecial = -1;
            return true;
        }
        List<rafasconquest.peerage.Production.Method> methods = panelMethods();
        for (int i = 0; i < methods.size(); i++) {
            int[] at = methodButton(i);
            if (button == 0 && mx >= at[0] && mx < at[0] + 55 && my >= at[1] && my < at[1] + 18) {
                ConquestNetwork.cityMethod(city.province(), panelPlate, methods.get(i).ordinal());
            }
        }
        for (int b = 0; b < STAFF_LABELS.length; b++) {
            int bx = x + 6 + b * 38;
            int by = y + panelH() - 24;
            if (button == 0 && mx >= bx && mx < bx + 36 && my >= by && my < by + 18 && !panelBuilding()) {
                ConquestNetwork.cityStaff(city.province(), panelPlate == null ? 0 : panelPlate, panelSpecial, STAFF_DELTAS[b]);
            }
        }
        return true;
    }

    /** Whether the panel's district or building is still all going up (nothing to staff yet). */
    private boolean panelBuilding() {
        if (panelSpecial >= 0) {
            return state.specialBuilding().get(panelSpecial) > 0;
        }
        return CityPlates.group(state.districts(), panelPlate).stream().allMatch(state.building()::containsKey);
    }

    private void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        int x = panelX();
        int y = panelY();
        int panelH = panelH();
        g.fill(x, y, x + PANEL_W, y + panelH, 0xE0201D18);
        g.renderOutline(x, y, PANEL_W, panelH, 0xFF8A7A50);
        g.drawString(font, "x", x + PANEL_W - 10, y + 3, 0xFFA89F90, false);
        String title;
        int staffed;
        int need;
        int buildingLeft; // ticks till the last part is up, or 0
        int parts = 1;
        int partsBuilding = 0;
        if (panelSpecial >= 0) {
            title = shown(state.specialNames().get(panelSpecial));
            staffed = state.specialStaff().get(panelSpecial);
            need = CityStock.STAFF_PER_TILE;
            buildingLeft = state.specialBuilding().get(panelSpecial);
            partsBuilding = buildingLeft > 0 ? 1 : 0;
            need = buildingLeft > 0 ? 0 : need;
        } else {
            List<Long> group = CityPlates.group(state.districts(), panelPlate);
            parts = group.size();
            title = CityStock.District.values()[state.districts().get(panelPlate)].label + " district · " + parts + " tile" + (parts == 1 ? "" : "s");
            staffed = group.stream().mapToInt(k -> state.staff().getOrDefault(k, 0)).sum();
            partsBuilding = (int) group.stream().filter(state.building()::containsKey).count();
            need = (parts - partsBuilding) * CityStock.STAFF_PER_TILE;
            buildingLeft = group.stream().mapToInt(k -> state.building().getOrDefault(k, 0)).max().orElse(0);
        }
        g.drawString(font, title, x + 6, y + 5, 0xFFE0C060, false);
        int free = state.res()[CityStock.Resource.WORKERS.ordinal()] - state.busy();
        g.drawString(font, "Workers: " + staffed + " / " + need + "   (free in the city: " + Math.max(0, free) + ")", x + 6, y + 20,
                staffed < need ? 0xFFE08060 : 0xFFE8E0D0, false);
        if (partsBuilding > 0) {
            g.drawString(font, (partsBuilding == parts ? "Being built" : partsBuilding + " of " + parts + " tiles being built") + ": "
                    + (buildingLeft + 19) / 20 + " s left (" + partsBuilding * CityStock.BUILD_WORKERS + " builders)", x + 6, y + 34, 0xFF60A0E0, false);
        }
        List<rafasconquest.peerage.Production.Method> methods = panelMethods();
        if (!methods.isEmpty()) {
            rafasconquest.peerage.Production.Method m = panelMethod();
            int land = state.land()[m.land.ordinal()];
            int made = (int) Math.round(m.out * Math.min(staffed, need) / (double) CityStock.STAFF_PER_TILE * land / 100.0);
            String from = java.util.Arrays.stream(m.inputs).map(gd -> gd.label).collect(java.util.stream.Collectors.joining(", "));
            g.drawString(font, "Makes " + made + " " + m.good.label.toLowerCase() + " a day" + (m.inputs.length > 0 ? " from " + from.toLowerCase()
                    : " (" + m.land.label.toLowerCase() + " " + land + "%)"), x + 6, y + 48, 0xFFB0D890, false);
            for (int i = 0; i < methods.size(); i++) {
                int[] at = methodButton(i);
                boolean picked = methods.get(i) == m;
                boolean over = mouseX >= at[0] && mouseX < at[0] + 55 && mouseY >= at[1] && mouseY < at[1] + 18;
                g.fill(at[0], at[1], at[0] + 55, at[1] + 18, picked ? 0xFF6A5A30 : over ? 0xFF5A5040 : 0xFF3A342A);
                g.renderOutline(at[0], at[1], 55, 18, picked ? 0xFFE0C060 : 0xFF8A7A50);
                g.drawCenteredString(font, font.plainSubstrByWidth(methods.get(i).label.replace(" works", ""), 53), at[0] + 28, at[1] + 5, 0xFFE8E0D0);
            }
        }
        boolean active = !panelBuilding();
        for (int b = 0; b < STAFF_LABELS.length; b++) {
            int bx = x + 6 + b * 38;
            int by = y + panelH - 24;
            boolean over = active && mouseX >= bx && mouseX < bx + 36 && mouseY >= by && mouseY < by + 18;
            g.fill(bx, by, bx + 36, by + 18, !active ? 0xFF2A2620 : over ? 0xFF5A5040 : 0xFF3A342A);
            g.renderOutline(bx, by, 36, 18, 0xFF8A7A50);
            g.drawCenteredString(font, STAFF_LABELS[b], bx + 18, by + 5, active ? 0xFFE8E0D0 : 0xFF6A6460);
        }
    }

    /** Why the city can't pay for {@code n} picked plates (flattening or districts), or null if it can. */
    @Nullable
    private String shortfall(int n) {
        int[] res = state.res();
        int gold = res[CityStock.Resource.GOLD.ordinal()];
        if (mode == DISTRICT) {
            int raw = res[CityStock.Resource.RAW.ordinal()];
            if (gold < n * CityStock.DISTRICT_GOLD || raw < n * CityStock.DISTRICT_RAW) {
                return n + " district" + (n == 1 ? "" : "s") + " need " + n * CityStock.DISTRICT_GOLD + " gold and " + n * CityStock.DISTRICT_RAW
                        + " raw materials: the city has " + gold + " gold and " + raw;
            }
            int free = res[CityStock.Resource.WORKERS.ordinal()] - state.busy();
            if (free < n * CityStock.BUILD_WORKERS) {
                return n + " district" + (n == 1 ? "" : "s") + " need " + n * CityStock.BUILD_WORKERS + " free workers to build: the city has " + Math.max(0, free);
            }
        } else if (mode == SPECIAL) {
            int free = res[CityStock.Resource.WORKERS.ordinal()] - state.busy();
            if (free < n * CityStock.BUILD_WORKERS) {
                return n + " building" + (n == 1 ? "" : "s") + " need " + n * CityStock.BUILD_WORKERS + " free workers to build: the city has " + Math.max(0, free);
            }
        } else if (mode == FLATTEN) {
            int free = res[CityStock.Resource.WORKERS.ordinal()] - state.busy();
            if (gold < n * CityStock.FLATTEN_GOLD || free < n * CityStock.FLATTEN_WORKERS) {
                return "Flattening " + n + " plates needs " + n * CityStock.FLATTEN_GOLD + " gold and " + n * CityStock.FLATTEN_WORKERS
                        + " free workers: the city has " + gold + " gold and " + free + " free";
            }
        }
        return null;
    }

    /** The height a flat (or levelling) plate is levelled to at its middle; the city's own for any other. */
    private static int height(long k) {
        CityPlates p = state.plates();
        return heightAt(p.minX(CityPlates.i(k)) + CityPlates.PLATE / 2, p.minZ(CityPlates.j(k)) + CityPlates.PLATE / 2);
    }

    /** The level of the ground under (x, z) on the city's box and flat plates (by height tile); the city's own elsewhere. */
    private static int heightAt(int x, int z) {
        CityPlates p = state.plates();
        return p.inBoxArea(x, z) ? p.plateY() : state.heights().getOrDefault(p.tileAt(x, z), p.plateY());
    }

    /** A block box {minX, minZ, maxX, maxZ} on ground at {@code plateY}: a fill (none if 0) and its outline. */
    private static void box(PoseStack pose, Vec3 cam, int plateY, int[] b, int fill, int line) {
        double x0 = b[0];
        double z0 = b[1];
        double x1 = b[2] + 1;
        double z1 = b[3] + 1;
        double y = plateY + 1;
        if (fill != 0) {
            BattleSpotRing.strip(pose, cam, new Vec3(x0, y, (z0 + z1) / 2), new Vec3(x1, y, (z0 + z1) / 2), (float) (z1 - z0) / 2, fill);
        }
        float half = 0.6F;
        BattleSpotRing.strip(pose, cam, new Vec3(x0 - half, y, z0), new Vec3(x1 + half, y, z0), half, line);
        BattleSpotRing.strip(pose, cam, new Vec3(x1, y, z0), new Vec3(x1, y, z1), half, line);
        BattleSpotRing.strip(pose, cam, new Vec3(x1 + half, y, z1), new Vec3(x0 - half, y, z1), half, line);
        BattleSpotRing.strip(pose, cam, new Vec3(x0, y, z1), new Vec3(x0, y, z0), half, line);
    }

    /** Puts the camera on its circle about the city's middle, looking at it. */
    private void aim() {
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        // A fresh camera if there is none, or the world was swapped under it.
        if (camera == null || camera.level() != minecraft.level) {
            camera = new Marker(EntityType.MARKER, minecraft.level);
            place();
            camera.setOldPosAndRot();
        }
        if (minecraft.getCameraEntity() != camera) {
            minecraft.setCameraEntity(camera);
        }
        camera.setOldPosAndRot();
        place();
    }

    /** Moves the point the camera circles with WASD, along the ground as the camera faces; faster the further out it is. */
    private void pan() {
        long window = minecraft.getWindow().getWindow();
        int ahead = (down(window, org.lwjgl.glfw.GLFW.GLFW_KEY_W) ? 1 : 0) - (down(window, org.lwjgl.glfw.GLFW.GLFW_KEY_S) ? 1 : 0);
        int side = (down(window, org.lwjgl.glfw.GLFW.GLFW_KEY_D) ? 1 : 0) - (down(window, org.lwjgl.glfw.GLFW.GLFW_KEY_A) ? 1 : 0);
        if (ahead == 0 && side == 0) {
            return;
        }
        double step = Math.max(1, radius * 0.04);
        double yawR = Math.toRadians(yaw);
        panX += (-Math.sin(yawR) * ahead - Math.cos(yawR) * side) * step;
        panZ += (Math.cos(yawR) * ahead - Math.sin(yawR) * side) * step;
        // Kept within a city's width of its middle, where the server has its chunks loaded.
        double most = city.size();
        panX = Mth.clamp(panX, -most, most);
        panZ = Mth.clamp(panZ, -most, most);
    }

    private static boolean down(long window, int key) {
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(window, key);
    }

    private void place() {
        int fx = (int) Math.floor(city.x() + panX);
        int fz = (int) Math.floor(city.z() + panZ);
        if (minecraft.level.hasChunkAt(fx, fz)) {
            groundY = minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING, fx, fz);
        } else if (Double.isNaN(groundY) && minecraft.player != null) {
            groundY = minecraft.player.getY() - 40; // the server holds the player 40 above the ground
        }
        Vec3 f = forward();
        camera.setPos(city.x() + panX + 0.5 - f.x * radius, groundY - f.y * radius, city.z() + panZ + 0.5 - f.z * radius);
        camera.setYRot((float) yaw);
        camera.setXRot((float) pitch);
    }

    /** Minecraft's look direction for the camera's (yaw, pitch). */
    private Vec3 forward() {
        double yawR = Math.toRadians(yaw);
        double pitchR = Math.toRadians(pitch);
        return new Vec3(-Math.sin(yawR) * Math.cos(pitchR), -Math.sin(pitchR), Math.cos(yawR) * Math.cos(pitchR));
    }

    @Override
    public void tick() {
        if (minecraft != null) {
            pan();
        }
        aim();
    }

    // --- Units: window pixels for drawing; the reference screenshot's units (2000 wide) for the layout. ---

    private double guiScale() {
        return minecraft.getWindow().getGuiScale();
    }

    /** Window pixels per reference unit. */
    private float s() {
        return minecraft.getWindow().getWidth() / CityHud.REF_W;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // No background: the city itself is the view.
        int w = minecraft.getWindow().getWidth();
        int h = minecraft.getWindow().getHeight();
        repaint(w, h);
        g.pose().pushPose();
        g.pose().scale((float) (1 / guiScale()), (float) (1 / guiScale()), 1);
        RenderSystem.enableBlend();
        g.blit(HUD, 0, 0, 0, 0, w, h, w, h);
        RenderSystem.disableBlend();
        g.pose().popPose();
        drawCouncil(g, h);
        float k = s() / (float) guiScale(); // GUI units per reference unit
        String name = font.plainSubstrByWidth(title.getString().toUpperCase(), 170); // 340 reference units of the panel, in the font's own units at this size
        centred(g, name, 6 * k, 18 * k / 9, 0xFFC4CCD2);
        centred(g, date(), 31 * k, 14 * k / 9, 0xFF8A949C);
        // The map's five speed buttons, its colours, the speed now in gold.
        int speed = rafasconquest.client.map.GrandStrategyScreen.speed();
        for (int i = 0; i < 5; i++) {
            float x0 = (CityHud.SPEED_X + i * CityHud.SPEED_W) * k;
            float y0 = CityHud.SPEED_Y * k;
            int x = Math.round(x0), y = Math.round(y0), x2 = Math.round(x0 + CityHud.SPEED_W * k), y2 = Math.round(y0 + CityHud.SPEED_H * k);
            boolean over = mouseX >= x && mouseX < x2 && mouseY >= y && mouseY < y2;
            g.fill(x, y, x2, y2, i == speed ? 0xFFE0C060 : 0xFF1A1A1A);
            g.fill(x + 1, y + 1, x2 - 1, y2 - 1, over ? 0xFF6A6A6A : i == speed ? 0xFF2E2E2E : 0xFF4A4A4A);
            g.pose().pushPose();
            g.pose().translate((x + x2) / 2F, (y + y2) / 2F - 7 * (14 * k / 9) / 2, 0); // half a digit's 7-pixel height at this size
            g.pose().scale(14 * k / 9, 14 * k / 9, 1);
            g.drawCenteredString(font, String.valueOf(i + 1), 0, 0, i == speed ? 0xFFE0C060 : 0xFFF4EEDC);
            g.pose().popPose();
        }
        if (mode != NONE && mine() && confirm != null) {
            hover = mode == ROAD || mode == SPECIAL ? null : plateAt(mouseX, mouseY);
            Vec3 at = mode == SPECIAL ? ground(mouseX, mouseY) : null;
            spot = at == null ? null : new int[]{Mth.floor(at.x), Mth.floor(at.z)};
            int n = mode == SPECIAL ? ordersAccepted().size() : mode == ROAD ? roadsAccepted().size() : accepted().size();
            String d = CityStock.District.values()[kind].label;
            String problem = mode == ROAD && drag != null ? dragProblem() : mode == SPECIAL ? hoverProblem() : null;
            String line = mode == SPECIAL
                    ? problem != null ? problem
                    : n > 0 ? "Put down " + n + " building" + (n == 1 ? "" : "s") + " (" + CityStock.STORE_HOUSE_GOLD + " gold, "
                            + CityStock.STORE_HOUSE_RAW + " raw materials each; style monuments free for now)"
                    : specialFiles().size() > 0 && specialFiles().get(Math.floorMod(special, specialFiles().size())).equals(CityStock.STORE_HOUSE)
                    ? "Store House: holds " + CityStock.STORE_HOUSE_HOLDS + " more of each good. R turns it"
                    : "Click to put it down: R turns it, right-drag turns the view"
                    : mode == ROAD
                    ? drag != null ? problem != null ? problem : Math.round(CityPlates.length(drag)) + " blocks"
                    : n == 0 ? "Drag a main road out from the city's edge or another road: right-drag to turn"
                    : "Lay " + n + " main road" + (n == 1 ? "" : "s") + " (free for now)"
                    : mode == DISTRICT
                    ? n == 0 ? "Click flat plates touching the city or a district: drag to paint, right-drag to turn"
                    : "Place " + n + " " + d + " district" + (n == 1 ? "" : "s") + ": " + n * CityStock.DISTRICT_GOLD + " gold, "
                    + n * CityStock.DISTRICT_RAW + " raw materials"
                    : (n == 0 ? "Click plates to flatten: drag to paint, right-drag to turn"
                    : "Flatten " + n + " plates: " + n * CityStock.FLATTEN_GOLD + " gold, " + n * CityStock.FLATTEN_WORKERS + " workers")
                    + "  ·  the ground carries on from the city, following the land";
            // What the city can't pay for, said here: the server's refusal goes to chat, which the view hides.
            String cost = n == 0 ? null : shortfall(n);
            if (cost != null) {
                line = cost;
            }
            g.drawString(font, line, 10, height - 118, problem != null || cost != null ? 0xFFD8402C : 0xFFE6D7A6);
            confirm.active = n > 0 && cost == null;
            confirm.render(g, mouseX, mouseY, partialTick); // not super.render: that would dim the city behind
            cancel.render(g, mouseX, mouseY, partialTick);
            for (Button b : kinds) {
                b.render(g, mouseX, mouseY, partialTick);
            }
            pick.render(g, mouseX, mouseY, partialTick);
            turn.render(g, mouseX, mouseY, partialTick);
        }
        if (mode == NONE && panelOpen()) {
            drawPanel(g, mouseX, mouseY);
        }

        if (poster.shown()) {
            poster.draw(g, font, width, height, mouseX, mouseY, poster.faction() < council.size() ? council.get(poster.faction()) : null);
            return; // no tooltips from under it
        }
        double rx = mouseX * guiScale() / s();
        double ry = mouseY * guiScale() / s();
        for (CityHud.Spot sp : spots) {
            if (sp.over(rx, ry)) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 400);
                g.renderComponentTooltip(font, sp.tip(), mouseX, mouseY);
                g.pose().popPose();
                break;
            }
        }
    }

    /** Text in Minecraft's font, centred on the screen, its top at {@code top}, scaled by {@code size}. */
    private void centred(GuiGraphics g, String text, float top, float size, int colour) {
        g.pose().pushPose();
        g.pose().translate(width / 2F, top, 0);
        g.pose().scale(size, size, 1);
        g.drawCenteredString(font, text, 0, 0, colour);
        g.pose().popPose();
    }

    /** Paints the HUD texture again if the window or the day has changed. */
    private void repaint(int w, int h) {
        long day = day();
        String key = w + "x" + h + ":" + day + ":" + rafasconquest.client.map.GrandStrategyScreen.speed() + ":" + (mine() ? java.util.Arrays.toString(state.res()) + state.busy() + "/" + state.capacity() + java.util.Arrays.toString(state.approval()) + java.util.Arrays.toString(state.fervour()) + state.tension() + "/" + state.ultimatum() / 1200 + state.riots()
                + java.util.Arrays.toString(state.goods()) + state.copper() + "/" + state.upkeep() + java.util.Arrays.toString(state.daily()) + java.util.Arrays.toString(state.people()) + java.util.Arrays.toString(state.sol()) : "");
        if (key.equals(hudKey) || w <= 0 || h <= 0) {
            return;
        }
        hudKey = key;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] res = mine() ? state.res().clone() : null;
        spots = CityHud.paint(img, title.getString(), date(), day, this::back, res, mine() ? state.capacity() : 0, mine() ? state.busy() : 0,() -> toggle(FLATTEN), () -> toggle(DISTRICT), () -> toggle(ROAD),
                () -> toggle(SPECIAL), this::back, this::callCourt, () -> over(new IdeaTreeScreen(this)),
                () -> { if (mine()) rafasconquest.net.ConquestNetwork.treasuryAct(state.province(), rafasconquest.peerage.Treasury.OPEN, 0); },
                () -> { if (mine()) over(new GoodsScreen(this)); },
                mine() ? rafasconquest.peerage.CityApproval.shares(lineup, state.people()) : lineup, f -> poster.show(f, false), mine() ? state : null);
        minecraft.getTextureManager().register(HUD, upload(img));
    }

    static DynamicTexture upload(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int[] px = img.getRGB(0, 0, w, h, null, 0, w);
        NativeImage n = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = px[y * w + x];
                n.setPixelRGBA(x, y, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16)); // ARGB to ABGR
            }
        }
        return new DynamicTexture(n);
    }

    /** The council's figures along the rail, head and shoulders above it, cut off at the bottom. */
    private void drawCouncil(GuiGraphics g, int h) {
        float gs = (float) guiScale();
        float s = s();
        float refH = h / s;
        float headTop = (refH - (CityHud.REF_H - 1026)) * s / gs;
        float clipTop = (refH - (CityHud.REF_H - 975)) * s / gs;
        float clipBottom = (refH - (CityHud.REF_H - 1106)) * s / gs;
        float scale = 74 * s / gs; // GUI units per block: head to waist spans about 80 reference units
        float[] turn = {20, -12, 15, -18, 10};
        for (int i = 0; i < council.size(); i++) {
            AbstractRecruitEntity e = council.get(i);
            Portraits.animate(e);
            float cx = CityHud.slotX(council.size(), i) * s / gs;
            float half = 60 * s / gs;
            e.yBodyRot = e.yBodyRotO = 180 + turn[i];
            e.setYRot(180 + turn[i]);
            e.yHeadRot = e.yHeadRotO = 180 + turn[i] * 0.5F;
            e.setXRot(0);
            e.xRotO = 0;
            float feet = headTop + e.getBbHeight() * scale;
            g.enableScissor(Math.round(cx - half), Math.round(clipTop), Math.round(cx + half), Math.round(clipBottom));
            InventoryScreen.renderEntityInInventory(g, cx, feet - e.getBbHeight() * scale / 2, scale / e.getScale(),
                    new Vector3f(0, e.getBbHeight() / 2, 0), new Quaternionf().rotateZ((float) Math.PI), null, e);
            g.disableScissor();
        }
    }

    private long day() {
        return minecraft.level == null ? 0 : minecraft.level.getDayTime() / 24000L;
    }

    private String date() {
        return rafasconquest.client.map.GrandStrategyScreen.date(day()).toUpperCase();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (poster.shown()) {
            poster.click(mouseX, mouseY, button);
            return true;
        }
        if (button == 0) {
            double rx = mouseX * guiScale() / s();
            double ry = mouseY * guiScale() / s();
            for (CityHud.Spot sp : spots) {
                if (sp.click() != null && sp.over(rx, ry)) {
                    sp.click().run();
                    return true;
                }
            }
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (panelOpen() && panelClick(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 1 && mode == NONE && mine()) { // right-click a district or special building: its panel
            openPanel(mouseX, mouseY);
            return true;
        }
        if (mode == SPECIAL && button == 0) {
            ConquestNetwork.SpecialOrder o = hoverOrder();
            if (o != null) {
                orders.add(o);
            }
            return true;
        }
        if (mode == ROAD && button == 0) {
            Vec3 at = mine() ? ground(mouseX, mouseY) : null;
            if (at != null) {
                drag = new int[]{Mth.floor(at.x), Mth.floor(at.z), Mth.floor(at.x), Mth.floor(at.z)};
            }
            return true;
        }
        Long k = button == 0 && mode != NONE ? plateAt(mouseX, mouseY) : null;
        if (k != null) {
            paintAdd = selection.add(k);
            if (!paintAdd) {
                selection.remove(k);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (poster.shown()) {
            return true;
        }
        if (mode == ROAD && button == 0) {
            Vec3 at = drag == null ? null : ground(mouseX, mouseY);
            if (at != null) {
                drag[2] = Mth.floor(at.x);
                drag[3] = Mth.floor(at.z);
            }
            return true;
        }
        if (mode == SPECIAL && button == 0) {
            return true;
        }
        if (mode != NONE && button == 0) {
            Long k = plateAt(mouseX, mouseY);
            if (k != null) {
                if (paintAdd) {
                    selection.add(k);
                } else {
                    selection.remove(k);
                }
            }
            return true;
        }
        if (button == 0 || mode != NONE && button == 1) {
            yaw += dx * TURN;
            pitch = Mth.clamp(pitch + dy * TURN, 10, 85);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (mode == ROAD && button == 0 && drag != null) {
            if (CityPlates.length(drag) >= CityPlates.ROAD_MIN) {
                drafts.add(drag);
            }
            drag = null;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double delta) {
        if (poster.shown()) {
            return true;
        }
        // Out to a city and a half across, so the start (0.9 of its width) is never past the limit.
        radius = Mth.clamp(radius * Math.pow(0.85, delta), 15, Math.max(500, city.size() * 3.0));
        return true;
    }

    /** Back to the fief menu: the server puts the player back and sends the menu, which replaces this screen. */
    /** The Court button: the server takes the player into the city's court hall, to the Court View, and shuts this. */
    private void callCourt() {
        if (!left) {
            left = true;
            CourtViewScreen.city = city; // for Esc in the Court View, back to here
            CourtViewScreen.cityName = title.getString();
            ConquestNetwork.courtCall(city.province());
        }
    }

    private void back() {
        if (!left) {
            left = true;
            ConquestNetwork.cityView(ConquestNetwork.CITY_BACK);
        }
    }

    /** The city manager under a screen opened over it (the court, the idea tree), which goes back to it; else null. */
    @Nullable
    static CityManagerScreen behind;

    /** Opens a screen over this one, keeping the city view (camera, chunks, HUD) for when it comes back. */
    void over(Screen screen) {
        behind = this;
        minecraft.setScreen(screen);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (poster.shown()) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                poster.hide();
            }
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_R) {
            if (mode == SPECIAL) {
                turns++; // putting down a special building: R turns it
            } else {
                over(new IdeaTreeScreen(this));
            }
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        if (behind == this) {
            return; // a screen over this one; this comes back
        }
        if (!left) {
            left = true;
            ConquestNetwork.cityView(ConquestNetwork.CITY_LEAVE);
        }
        if (minecraft != null) {
            minecraft.setCameraEntity(minecraft.player);
            minecraft.options.hideGui = hidGui;
            DistantHorizonsLink.lodOnly(false);
            minecraft.getTextureManager().release(HUD);
        }
        poster.free();
    }

    @Override
    public boolean isPauseScreen() {
        return false; // the server must go on, to send the city's chunks
    }
}
