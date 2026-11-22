package rafasconquest.client;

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
    private double groundY = Double.NaN;
    private final List<AbstractRecruitEntity> council = new ArrayList<>();
    /** The faction whose poster is open over the city (a {@link CityHud#FACTIONS} index), or -1; its lit figure, kept while the screen lasts. */
    private int poster = -1;
    @Nullable
    private PosterFigure posterFigure;
    /** The poster's box and its "I see" line, as last drawn: {x, y, w, h}. */
    private int[] posterBox = new int[4];
    private int[] posterClose = new int[4];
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
            int[][] looks = {{6, 4, CityHud.FACTION_DYE[0]}, {1, 0, CityHud.FACTION_DYE[1]}, {11, 3, CityHud.FACTION_DYE[2]}};
            for (int[] look : looks) {
                AbstractRecruitEntity e = ModEntityTypes.RECRUIT.get().create(minecraft.level);
                if (e != null) {
                    e.setBiome((byte) look[1]);
                    e.setVariant(look[0]);
                    e.setItemSlot(EquipmentSlot.HEAD, dyed(Items.LEATHER_HELMET, look[2]));
                    e.setItemSlot(EquipmentSlot.CHEST, dyed(Items.LEATHER_CHESTPLATE, look[2]));
                    Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
                    e.setPos(eye.x, eye.y, eye.z); // animated models (EMF) idle only near the camera
                    e.setOnGround(true);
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
            if (minecraft.level.hasChunkAt(x, z) && q.y <= minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)) {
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
        if (!(net.minecraft.client.Minecraft.getInstance().screen instanceof CityManagerScreen s) || s.mode == NONE || !s.mine()) {
            return;
        }
        CityPlates p = state.plates();
        Vec3 c = cam.getPosition();
        List<Long> ok = s.accepted();
        RenderSystem.disableDepthTest(); // the city is Distant Horizons' terrain, not in the depth buffer
        for (long k : state.flat()) {
            Integer d = state.districts().get(k);
            if (d == null) {
                plate(pose, c, p, k, 0, 0xA060C060);
            } else {
                int rgb = CityStock.District.values()[d].rgb;
                plate(pose, c, p, k, 0x50000000 | rgb, 0xE0000000 | rgb);
            }
        }
        for (long k : state.pending()) {
            plate(pose, c, p, k, 0x3060A0E0, 0xE060A0E0);
        }
        for (long k : s.selection) {
            boolean good = ok.contains(k);
            plate(pose, c, p, k, good ? 0x40E0B040 : 0x40D8402C, good ? 0xFFE0B040 : 0xFFD8402C);
        }
        if (s.mode != ROAD && s.hover != null && !s.selection.contains(s.hover)) {
            plate(pose, c, p, s.hover, 0, s.allowed(s.hover, ok) ? 0xFFFFFFFF : 0xFFD8402C);
        }
        for (int[] r : state.roads()) {
            road(pose, c, p, r, 0x70FFFFFF);
        }
        for (int[] b : state.specials()) {
            box(pose, c, p.plateY(), b, 0x30B080E0, 0xC0B080E0);
        }
        if (s.mode == SPECIAL) {
            List<ConquestNetwork.SpecialOrder> good = s.ordersAccepted();
            for (ConquestNetwork.SpecialOrder o : s.orders) {
                int[] b = s.footprint(o);
                if (b != null) {
                    box(pose, c, p.plateY(), b, good.contains(o) ? 0x40E0B040 : 0x40D8402C, good.contains(o) ? 0xFFE0B040 : 0xFFD8402C);
                }
            }
            ConquestNetwork.SpecialOrder o = s.hoverOrder();
            int[] b = o == null ? null : s.footprint(o);
            if (b != null) {
                box(pose, c, p.plateY(), b, 0, s.hoverProblem() == null ? 0xFFFFFFFF : 0xFFD8402C);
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
            double y = flat || level == null || !level.hasChunkAt(bx, bz) ? p.plateY() + 1 : level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            Vec3 at = new Vec3(x, y, z);
            if (last != null) {
                BattleSpotRing.strip(pose, cam, last, at, (float) CityPlates.ROAD_HALF, argb);
            }
            last = at;
        }
    }

    /** One plate at the height it is levelled to: a fill (none if 0) and its outline. */
    private static void plate(PoseStack pose, Vec3 cam, CityPlates p, long k, int fill, int line) {
        int x0 = p.minX(CityPlates.i(k));
        int z0 = p.minZ(CityPlates.j(k));
        box(pose, cam, p.plateY(), new int[]{x0, z0, x0 + CityPlates.PLATE - 1, z0 + CityPlates.PLATE - 1}, fill, line);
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

    private static ItemStack dyed(net.minecraft.world.item.Item item, int rgb) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb, false));
        return s;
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

    private void place() {
        if (minecraft.level.hasChunkAt(city.x(), city.z())) {
            groundY = minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING, city.x(), city.z());
        } else if (Double.isNaN(groundY) && minecraft.player != null) {
            groundY = minecraft.player.getY() - 40; // the server holds the player 40 above the ground
        }
        Vec3 f = forward();
        camera.setPos(city.x() + 0.5 - f.x * radius, groundY - f.y * radius, city.z() + 0.5 - f.z * radius);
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
        if (mode != NONE && mine() && confirm != null) {
            hover = mode == ROAD || mode == SPECIAL ? null : plateAt(mouseX, mouseY);
            Vec3 at = mode == SPECIAL ? ground(mouseX, mouseY) : null;
            spot = at == null ? null : new int[]{Mth.floor(at.x), Mth.floor(at.z)};
            int n = mode == SPECIAL ? ordersAccepted().size() : mode == ROAD ? roadsAccepted().size() : accepted().size();
            String d = CityStock.District.values()[kind].label;
            String problem = mode == ROAD && drag != null ? dragProblem() : mode == SPECIAL ? hoverProblem() : null;
            String line = mode == SPECIAL
                    ? specialFiles().isEmpty() ? "No special buildings in this city's style yet: add .nbt files to its " + CityStock.SPECIALS + " folder"
                    : problem != null ? problem
                    : n > 0 ? "Put down " + n + " building" + (n == 1 ? "" : "s") + " (free for now)"
                    : "Click to put it down: R turns it, right-drag turns the view"
                    : mode == ROAD
                    ? drag != null ? problem != null ? problem : Math.round(CityPlates.length(drag)) + " blocks"
                    : n == 0 ? "Drag a main road out from the city's edge or another road: right-drag to turn"
                    : "Lay " + n + " main road" + (n == 1 ? "" : "s") + " (free for now)"
                    : mode == DISTRICT
                    ? n == 0 ? "Click flat plates touching the city or a district: drag to paint, right-drag to turn"
                    : "Place " + n + " " + d + " district" + (n == 1 ? "" : "s") + ": " + n * CityStock.DISTRICT_GOLD + " gold, "
                    + n * CityStock.DISTRICT_RAW + " raw materials"
                    : n == 0 ? "Click plates to flatten: drag to paint, right-drag to turn"
                    : "Flatten " + n + " plates: " + n * CityStock.FLATTEN_GOLD + " gold, " + n * CityStock.FLATTEN_WORKERS + " workers";
            g.drawString(font, line, 10, height - 118, problem != null ? 0xFFD8402C : 0xFFE6D7A6);
            confirm.active = n > 0;
            confirm.render(g, mouseX, mouseY, partialTick); // not super.render: that would dim the city behind
            cancel.render(g, mouseX, mouseY, partialTick);
            for (Button b : kinds) {
                b.render(g, mouseX, mouseY, partialTick);
            }
            pick.render(g, mouseX, mouseY, partialTick);
            turn.render(g, mouseX, mouseY, partialTick);
        }

        if (poster >= 0) {
            drawPoster(g, mouseX, mouseY);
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

    /** Paints the HUD texture again if the window or the day has changed. */
    private void repaint(int w, int h) {
        long day = day();
        String key = w + "x" + h + ":" + day + ":" + (mine() ? java.util.Arrays.toString(state.res()) + state.busy() : "");
        if (key.equals(hudKey) || w <= 0 || h <= 0) {
            return;
        }
        hudKey = key;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        spots = CityHud.paint(img, title.getString(), date(), day, this::back, mine() ? state.res() : null, mine() ? state.busy() : 0, () -> toggle(FLATTEN), () -> toggle(DISTRICT), () -> toggle(ROAD),
                () -> toggle(SPECIAL), this::back, () -> over(new CityCourtScreen(this, title.getString(), city.province(), -1)), () -> over(new TechTreeScreen(this)),
                f -> poster = f);
        minecraft.getTextureManager().register(HUD, upload(img));
    }

    private static DynamicTexture upload(BufferedImage img) {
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
        for (int i = 0; i < CityHud.FACTION_X.length && i < council.size(); i++) {
            AbstractRecruitEntity e = council.get(i);
            Portraits.animate(e);
            float cx = CityHud.FACTION_X[i] * s / gs;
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

    /**
     * A faction's poster over the city, as Frostpunk 2's: the city dimmed, their figure from the waist up on the left, lit
     * by {@link PosterFigure} (a warm key, a cold rim, a fill in their colour), their name and page on the right, and
     * "I see" to put it away.
     */
    private void drawPoster(GuiGraphics g, int mouseX, int mouseY) {
        int f = poster;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400); // over the council's figures
        g.fill(0, 0, width, height, 0xB0080A0C);
        int bw = (int) Math.min(width * 0.82, height * 1.4);
        int bh = (int) Math.min(height - 30, bw * 0.62);
        int bx = (width - bw) / 2;
        int by = (height - bh) / 2;
        posterBox = new int[]{bx, by, bw, bh};
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF3A4048);
        g.fill(bx, by, bx + bw, by + bh, 0xF0101418);

        int fw = (int) (bw * 0.42);
        // shortcut: no figure without Veil (it comes inside Sable); draw a flat one here if Sable ever goes optional in play
        if (f < council.size() && PosterFigure.available()) {
            AbstractRecruitEntity e = council.get(f);
            e.yBodyRot = e.yBodyRotO = 14;
            e.setYRot(14);
            e.yHeadRot = e.yHeadRotO = 6;
            e.setXRot(4);
            e.xRotO = 4;
            if (posterFigure == null) {
                posterFigure = new PosterFigure();
            }
            int dye = CityHud.FACTION_DYE[f];
            Vector3f fill = new Vector3f(dye >> 16 & 0xFF, dye >> 8 & 0xFF, dye & 0xFF);
            fill.mul(0.55F / Math.max(1, Math.max(fill.x, Math.max(fill.y, fill.z)))); // their hue, at a fill's strength
            int texture = posterFigure.draw(g, e, Math.max(1, (int) Math.round(fw * guiScale())), Math.max(1, (int) Math.round(bh * guiScale())),
                    1.25F, 2.6F, new Vector3f(-0.55F, 0.45F, 0.7F), fill);
            PosterFigure.show(g, texture, bx, by, fw, bh);
        }

        int tx = bx + fw + 16;
        int tw = bw - fw - 32;
        int y = by + 18;
        g.drawString(font, "FACTION", tx, y, 0xFF000000 | CityHud.MUTED_RGB);
        y += 14;
        g.pose().pushPose();
        g.pose().translate(tx, y, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, CityHud.FACTIONS[f], 0, 0, 0xFFE0B040);
        g.pose().popPose();
        y += 24;
        g.drawString(font, CityHud.RELATION[f].toUpperCase() + "   ·   FERVOUR " + CityHud.FERVOUR[f] + " OF 3", tx, y, 0xFFC4CCD2);
        y += 14;
        g.fill(tx, y, tx + tw, y + 1, 0x60D2DAE0);
        y += 10;
        g.drawWordWrap(font, Component.literal(CityHud.ABOUT[f]), tx, y, tw, 0xFFE8ECEF);
        y += font.wordWrapHeight(CityHud.ABOUT[f], tw) + 14;
        g.drawString(font, "Their manifest:", tx, y, 0xFFE6D7A6);
        g.drawString(font, "Not written yet", tx + 10, y + 12, 0xFF000000 | CityHud.MUTED_RGB);
        y += 34;
        g.drawString(font, "They seek to pass:", tx, y, 0xFFE6D7A6);
        g.drawString(font, "Nothing yet", tx + 10, y + 12, 0xFF000000 | CityHud.MUTED_RGB);
        g.drawString(font, CityHud.SAMPLE, tx, by + bh - 40, 0xFF000000 | CityHud.MUTED_RGB);

        String close = "-   I SEE   -";
        int cw = font.width(close);
        int cx = tx + tw / 2 - cw / 2;
        int cy = by + bh - 20;
        posterClose = new int[]{cx - 10, cy - 6, cw + 20, 20};
        g.drawString(font, close, cx, cy, inside(posterClose, mouseX, mouseY) ? 0xFFFFFFFF : 0xFFE0B040);
        g.pose().popPose();
    }

    private static boolean inside(int[] r, double x, double y) {
        return x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3];
    }

    private long day() {
        return minecraft.level == null ? 0 : minecraft.level.getDayTime() / 24000L;
    }

    private String date() {
        return rafasconquest.client.map.GrandStrategyScreen.date(day()).toUpperCase();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (poster >= 0) {
            // "I see", or a click beside the poster, puts it away; nothing under it is clicked
            if (button == 0 && (inside(posterClose, mouseX, mouseY) || !inside(posterBox, mouseX, mouseY))) {
                poster = -1;
            }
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
        if (poster >= 0) {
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
        if (poster >= 0) {
            return true;
        }
        radius = Mth.clamp(radius * Math.pow(0.85, delta), 15, 250);
        return true;
    }

    /** Back to the fief menu: the server puts the player back and sends the menu, which replaces this screen. */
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
    private void over(Screen screen) {
        behind = this;
        minecraft.setScreen(screen);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (poster >= 0) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                poster = -1;
            }
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_R) {
            if (mode == SPECIAL) {
                turns++; // putting down a special building: R turns it
            } else {
                over(new TechTreeScreen(this));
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
        if (posterFigure != null) {
            posterFigure.free();
            posterFigure = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false; // the server must go on, to send the city's chunks
    }
}
