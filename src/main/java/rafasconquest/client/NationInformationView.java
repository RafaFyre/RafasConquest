package rafasconquest.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import rafasconquest.faction.FactionBanner;
import rafasconquest.faction.FactionBannerNbt;
import rafasconquest.map.BaseMap;
import rafasconquest.people.Homeland;
import rafasconquest.people.Person;
import rafasconquest.people.Realm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The Nation Information View: a nation as a little 3D scene behind the nation and character pages, in the way Create's Ponder shows its
 * scenes: the hall of {@link NationHall} in the style of the nation's land, a carpet of its colour, and its people on
 * their podiums, the ruler at the top. A camera looks on, from far enough back to see them all, and glides in on whoever
 * is chosen (and back out). Kept by the pages as they open one another, so the camera carries on where it was.
 */
final class NationInformationView {
    /** How much of the screen's height the hall fills, seen whole; and a person, seen up close. */
    private static final float WHOLE = 1 / 17F;
    private static final float CLOSE = 1 / 3.4F;
    /** How fast the camera closes on where it is going (per second, of what is left). */
    private static final float GLIDE = 5F;
    /** The middle of the whole scene, looked at from afar. */
    private static final Vector3f MIDDLE = new Vector3f(0, 4.2F, -5);

    final BaseMap base;
    final int nation;
    private final DyeColor colour;
    private final NationHall set;
    /**
     * The scene's light, as the posters': one for whichever of these scenes is shown (the Nation Information View, the city
     * court), put away by {@link #tick} once none has been drawn for a second (its layers cost the world while on, and
     * pages hand a scene on to one another).
     */
    @Nullable
    private static PosterFigure light;
    private static long lit;
    private final List<Figure> figures = new ArrayList<>();
    /** People of the nation with no seat (beyond the room on the podiums). */
    final int unseated;

    /** Where the camera looks, how close (screen heights per block), its turn and tilt, and where on the screen that point sits. */
    private final Camera now = new Camera();
    private final Camera goal = new Camera();
    private long lastFrame;
    /** The scene's transform as last drawn: from the scene to the screen. */
    @Nullable
    private Matrix4f drawn;
    private float drawnScale;
    private int focus = -1;

    private record Figure(int person, NationHall.Seat seat, @Nullable net.minecraft.world.entity.LivingEntity entity) {
    }

    private static final class Camera {
        final Vector3f at = new Vector3f(MIDDLE);
        float zoom = WHOLE;
        float yaw;
        float pitch = 14;
        float anchorX = 0.5F;
        float anchorY = 0.55F;

        void set(Camera o) {
            at.set(o.at);
            zoom = o.zoom;
            yaw = o.yaw;
            pitch = o.pitch;
            anchorX = o.anchorX;
            anchorY = o.anchorY;
        }
    }

    /** {@code people} are people of the realm, or {@link #rep}s standing for {@code reps[i]}. */
    private NationInformationView(BaseMap base, int nation, Homeland homeland, DyeColor colour, List<Integer> people, int[] rows, int unseated,
                      List<? extends net.minecraft.world.entity.LivingEntity> reps) {
        this.base = base;
        this.nation = nation;
        this.unseated = unseated;
        this.colour = colour;
        this.set = NationHall.build(homeland, colour, rows);
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < Math.min(people.size(), set.seats.size()); i++) {
            int person = people.get(i);
            figures.add(new Figure(person, set.seats.get(i), person < -1 ? reps.get(-2 - person) : standIn(mc, base, person)));
        }
        goal.set(now);
    }

    /** The id {@link #pick} gives a city faction's figure (never a person's, nor -1); and back. */
    static int rep(int faction) {
        return -2 - faction;
    }

    static int faction(int picked) {
        return -2 - picked;
    }

    /**
     * A city's court: its holder on top, the city's factions below, each as {@code reps.get(faction)}, in the hall of the
     * land of the nation holding it.
     */
    static NationInformationView ofCity(BaseMap base, int province, List<? extends net.minecraft.world.entity.LivingEntity> reps) {
        Realm realm = base.realm();
        int holder = realm.holderOf(province);
        int nation = base.holders()[province];
        List<Integer> people = new ArrayList<>();
        if (holder >= 0) {
            people.add(holder);
        }
        for (int f = 0; f < reps.size(); f++) {
            people.add(rep(f));
        }
        int culture = nation >= 0 && nation < realm.nationCulture().length ? realm.nationCulture()[nation]
                : holder >= 0 ? realm.people().get(holder).culture() : 0;
        DyeColor colour = nation >= 0 ? FactionBannerNbt.baseColor(FactionBanner.of(base.nations().get(nation).id())) : DyeColor.GRAY;
        return new NationInformationView(base, nation, realm.cultures().get(culture).homeland(), colour, people, NationHall.pyramid(people.size()), 0, reps);
    }

    /**
     * Who stands on a person's podium: the player holding their hold now (a copy, in their skin and armour, so turning
     * it never turns the real player), else the person's own model.
     */
    @Nullable
    private static net.minecraft.world.entity.LivingEntity standIn(Minecraft mc, BaseMap base, int person) {
        Person p = base.realm().people().get(person);
        java.util.UUID id = ClientPeerage.replaced(p) ? ClientPeerage.holderId(p.hold().province()) : null;
        if (id == null || mc.level == null) {
            return Portraits.model(mc, base, person);
        }
        net.minecraft.world.entity.player.Player online = mc.level.getPlayerByUUID(id);
        var copy = new net.minecraft.client.player.RemotePlayer(mc.level,
                online != null ? online.getGameProfile() : new com.mojang.authlib.GameProfile(id, "Player"));
        if (online != null) {
            // Their armour, and in hand the weapon in their first hotbar slot (the client knows only its own player's
            // inventory; another player shows what they hold).
            for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
                if (slot.isArmor()) {
                    copy.setItemSlot(slot, online.getItemBySlot(slot).copy());
                }
            }
            copy.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                    (online == mc.player ? online.getInventory().getItem(0) : online.getMainHandItem()).copy());
        }
        copy.setPos(0, -10_000, 0); // far from the camera, so no name tag floats over the podium
        Portraits.ownAnimation(copy);
        return copy;
    }

    /** A nation's view: its ruler, then its nobles, most powerful first, as many as there is room for. */
    static NationInformationView ofNation(BaseMap base, int nation) {
        return ofNation(base, nation, -1);
    }

    /** A nation's view, with room kept for {@code also} (one of its people) even if they would not otherwise have a seat. */
    static NationInformationView ofNation(BaseMap base, int nation, int also) {
        Realm realm = base.realm();
        int ruler = realm.ruler(nation);
        List<Integer> nobles = new ArrayList<>();
        for (int i = 0; i < realm.people().size(); i++) {
            Person p = realm.people().get(i);
            // Not those whose hold has been conquered: they have lost their place among its nobles.
            if (i != ruler && p.nation() == nation && base.holders()[p.hold().province()] == nation) {
                nobles.add(i);
            }
        }
        nobles.sort(Comparator.comparingInt((Integer i) -> NationScreen.power(realm, i)).reversed());
        List<Integer> people = new ArrayList<>();
        if (ruler >= 0) {
            people.add(ruler);
        }
        people.addAll(nobles);
        int seated = Math.min(people.size(), NationHall.MAX_SEATS);
        if (also >= 0 && people.indexOf(also) >= seated) {
            people.remove((Integer) also);
            people.add(seated - 1, also);
        }
        Homeland homeland = realm.cultures().get(realm.nationCulture()[nation]).homeland();
        DyeColor colour = FactionBannerNbt.baseColor(FactionBanner.of(base.nations().get(nation).id()));
        return new NationInformationView(base, nation, homeland, colour, people.subList(0, seated), NationHall.pyramid(seated), people.size() - seated, List.of());
    }

    /**
     * A sword sanctum's view: its Sword God on top, its Sword Kings in the wide row beneath, its Sword Saints in the two
     * rows below (the strongest first); in the hall of its nation's land.
     */
    static NationInformationView ofOrganization(BaseMap base, rafasconquest.people.Organization o) {
        Realm realm = base.realm();
        List<Integer> people = new ArrayList<>();
        int head = o.head() >= 0 ? 1 : 0;
        if (o.head() >= 0) {
            people.add(o.head());
        }
        int kings = Math.min(o.kings().size(), NationHall.WIDE_ROW);
        people.addAll(o.kings().subList(0, kings));
        int saints = Math.min(o.saints().size(), NationHall.ROW_SEATS[2] + NationHall.ROW_SEATS[3]);
        people.addAll(o.saints().subList(0, saints));
        int[] rows = {head, kings, Math.min(saints, NationHall.ROW_SEATS[2]), Math.max(0, saints - NationHall.ROW_SEATS[2])};
        Homeland homeland = realm.cultures().get(realm.nationCulture()[o.nation()]).homeland();
        DyeColor colour = FactionBannerNbt.baseColor(FactionBanner.of(base.nations().get(o.nation()).id()));
        return new NationInformationView(base, o.nation(), homeland, colour, people, rows, o.members().size() - people.size(), List.of());
    }

    /** One person on their own podium in a hall of their own land: for someone of no nation. */
    static NationInformationView ofOne(BaseMap base, int person) {
        Person p = base.realm().people().get(person);
        Homeland homeland = base.realm().cultures().get(p.culture()).homeland();
        return new NationInformationView(base, -1, homeland, DyeColor.GRAY, List.of(person), NationHall.pyramid(1), 0, List.of());
    }

    /** The view a page about {@code person} shows: theirs, or {@code current} if they already stand in it. */
    static NationInformationView of(BaseMap base, int person, @Nullable NationInformationView current) {
        if (current != null && current.has(person)) {
            return current;
        }
        int nation = base.realm().people().get(person).nation();
        return nation >= 0 ? ofNation(base, nation, person) : ofOne(base, person);
    }

    boolean has(int person) {
        return figures.stream().anyMatch(f -> f.person() == person);
    }

    /** The colour behind the hall. */
    int sky() {
        return set.style.sky();
    }

    /** Who the camera is on, or -1 for the whole scene. */
    int focus() {
        return focus;
    }

    /** Glides out to the whole scene, its middle at (anchorX, anchorY) of the screen. */
    void showWhole(float anchorX, float anchorY) {
        focus = -1;
        goal.at.set(MIDDLE);
        goal.zoom = WHOLE;
        goal.yaw = 0;
        goal.pitch = 14;
        goal.anchorX = anchorX;
        goal.anchorY = anchorY;
    }

    /** Glides in on a person, standing at (anchorX, anchorY) of the screen, {@code zoom} screen heights per block. */
    void showPerson(int person, float anchorX, float anchorY) {
        showPerson(person, anchorX, anchorY, CLOSE);
    }

    void showPerson(int person, float anchorX, float anchorY, float zoom) {
        for (Figure f : figures) {
            if (f.person() == person) {
                focus = person;
                NationHall.Seat s = f.seat();
                goal.at.set((float) s.x(), (float) s.y() + 1.0F, (float) s.z());
                goal.zoom = zoom;
                // A little from the side, as a portrait is painted, and from their own height.
                goal.yaw = s.x() > 0.5 ? -18 : 18;
                goal.pitch = 6;
                goal.anchorX = anchorX;
                goal.anchorY = anchorY;
                return;
            }
        }
    }

    /** Puts the camera where it is going at once, with no glide (for a page opened afresh). */
    void arrive() {
        now.set(goal);
    }

    /**
     * Draws the scene over the whole screen, lit as the posters are (a warm key, a cold rim, a fill in its colour) when
     * Veil is in, then clears the depth so the page draws over it.
     */
    void render(GuiGraphics g, int width, int height, int mouseX, int mouseY, float partialTick) {
        glide();
        g.fill(0, 0, width, height, sky());
        // shortcut: no Veil, the scene as the game lights it; Veil comes inside Sable
        if (PosterFigure.available()) {
            if (light == null) {
                light = new PosterFigure();
            }
            lit = Util.getMillis();
            com.mojang.blaze3d.platform.Window window = Minecraft.getInstance().getWindow();
            // twice the screen's pixels, shown smoothed down: edges without stairs (the long side kept within 4096)
            float sample = Math.min(2, 4096F / Math.max(1, Math.max(window.getWidth(), window.getHeight())));
            int texture = light.draw(g, Math.round(window.getWidth() * sample), Math.round(window.getHeight() * sample), () -> scene(g, width, height, mouseX),
                    new Vector3f(-0.55F, 0.45F, 0.7F), PosterFigure.fill(colour.getTextureDiffuseColor()));
            PosterFigure.show(g, texture, 0, 0, width, height);
        } else {
            scene(g, width, height, mouseX);
        }
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /** Puts the light away once none of these scenes has been drawn for a second. */
    static void tick() {
        if (light != null && Util.getMillis() - lit > 1000) {
            light.free();
            light = null;
        }
    }

    /** The hall and its people, as the game lights them, into whatever is bound. */
    private void scene(GuiGraphics g, int width, int height, int mouseX) {
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = g.pose();
        float scale = now.zoom * height;
        pose.pushPose();
        pose.translate(now.anchorX * width, now.anchorY * height, 1500);
        pose.last().pose().mul(new Matrix4f().scaling(scale, -scale, scale)); // the pose only: 1.21 mulPose would flip the normals too, lighting the hall from below
        pose.mulPose(Axis.XP.rotationDegrees(now.pitch));
        pose.mulPose(Axis.YP.rotationDegrees(now.yaw));
        pose.translate(-now.at.x(), -now.at.y(), -now.at.z());
        drawn = new Matrix4f(pose.last().pose());
        drawnScale = scale;

        FogRenderer.setupNoFog(); // the world's fog would wash the scene out to its colour: it is thousands of GUI units "away"
        RenderSystem.enableDepthTest();
        hallLights();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        for (Map.Entry<BlockPos, BlockState> e : set.blocks.entrySet()) {
            BlockPos at = e.getKey();
            pose.pushPose();
            pose.translate(at.getX(), at.getY(), at.getZ());
            blocks.renderSingleBlock(e.getValue(), pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        buffers.endBatch();

        EntityRenderDispatcher entities = mc.getEntityRenderDispatcher();
        entities.setRenderShadow(false);
        Lighting.setupForEntityInInventory();
        for (Figure f : figures) {
            net.minecraft.world.entity.LivingEntity e = f.entity();
            if (e == null) {
                continue;
            }
            // Facing the hall's front, swaying, and now and then glancing at another on the podiums (the model's pupils lead the
            // head, so the eyes slide over first); the one looked at turns their head toward the mouse instead.
            float t = Util.getMillis() / 1000F;
            float beat = f.person() * 1.7F;
            float body = 5 * Mth.sin(0.31F * t + beat);
            float head;
            float look;
            if (f.person() == focus) {
                head = Math.max(-40, Math.min(40, (mouseX - now.anchorX * width) / width * 90));
                look = 0;
            } else {
                float[] gaze = gaze(f, t, beat, body);
                head = gaze[0];
                look = gaze[1];
            }
            e.setYRot(body);
            e.yRotO = body;
            e.setYBodyRot(body);
            e.yBodyRotO = body;
            e.setYHeadRot(head);
            e.yHeadRotO = head;
            e.setXRot(look);
            e.xRotO = look;
            NationHall.Seat s = f.seat();
            float tick = Portraits.animate(e);
            pose.pushPose();
            pose.translate(s.x(), s.y(), s.z());
            pose.mulPose(Axis.ZP.rotationDegrees(1.5F * Mth.sin(0.5F * t + beat))); // a slow lean from the feet
            RenderSystem.runAsFancy(() -> entities.render(e, 0, 0, 0, 0, tick, pose, buffers, LightTexture.FULL_BRIGHT));
            pose.popPose();
        }
        buffers.endBatch();
        entities.setRenderShadow(true);
        pose.popPose();
        Lighting.setupFor3DItems();
    }

    private static final float GLANCE = 3.5F;

    /** Where a figure looks at {@code t} seconds, as head yaw and pitch: it picks a new mark every few seconds and turns to it smoothly. */
    private float[] gaze(Figure f, float t, float beat, float body) {
        float clock = t + beat * 2;
        long slot = (long) Math.floor(clock / GLANCE);
        float turn = Math.min(1, (clock - slot * GLANCE) / 0.6F);
        turn = turn * turn * (3 - 2 * turn);
        float[] from = mark(f, slot - 1, t, beat, body);
        float[] to = mark(f, slot, t, beat, body);
        return new float[]{Mth.lerp(turn, from[0], to[0]), Mth.lerp(turn, from[1], to[1])};
    }

    /** A figure's mark for one glance: idly about the hall, or at the head of another on the podiums. */
    private float[] mark(Figure f, long slot, float t, float beat, float body) {
        java.util.Random pick = new java.util.Random(f.person() * 1_000_003L + slot);
        if (figures.size() < 2 || pick.nextInt(100) < 40) {
            return new float[]{body + 28 * Mth.sin(0.23F * t + 2 * beat) + 12 * Mth.sin(0.67F * t + beat), 7 * Mth.sin(0.41F * t + 3 * beat)};
        }
        Figure other = figures.get(pick.nextInt(figures.size() - 1));
        if (other == f) {
            other = figures.get(figures.size() - 1);
        }
        NationHall.Seat a = f.seat();
        NationHall.Seat b = other.seat();
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double dz = b.z() - a.z();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)); // Minecraft's yaw: 0 faces +z, 90 faces -x
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return new float[]{body + Mth.clamp(Mth.wrapDegrees(yaw - body), -70, 70), Mth.clamp(pitch, -30, 30)};
    }

    /**
     * 1.20.1's GUI 3D lights: 1.20.5 turned them for its new item look, which leaves the hall's floors and podium tops
     * unlit, so the view sets the old ones (vanilla's level light directions, turned as 1.20.1 turned them).
     */
    private static void hallLights() {
        Matrix4f turn = new Matrix4f().scaling(1.0F, -1.0F, 1.0F).rotateYXZ((float) (-Math.PI / 8), (float) (Math.PI * 3.0 / 4.0), 0.0F);
        RenderSystem.setShaderLights(turn.transformDirection(new Vector3f(0.2F, 1.0F, -0.7F).normalize()),
                turn.transformDirection(new Vector3f(-0.2F, 1.0F, 0.7F).normalize()));
    }

    /** The person under the mouse (the nearest, if several), or -1. */
    int pick(double mouseX, double mouseY) {
        if (drawn == null) {
            return -1;
        }
        int best = -1;
        float nearest = -Float.MAX_VALUE;
        for (Figure f : figures) {
            NationHall.Seat s = f.seat();
            Vector3f feet = drawn.transformPosition(new Vector3f((float) s.x(), (float) s.y(), (float) s.z()));
            Vector3f head = drawn.transformPosition(new Vector3f((float) s.x(), (float) s.y() + 1.9F, (float) s.z()));
            float half = drawnScale * 0.4F;
            if (Math.abs(mouseX - feet.x()) <= half && mouseY <= feet.y() && mouseY >= head.y() && feet.z() > nearest) {
                nearest = feet.z();
                best = f.person();
            }
        }
        return best;
    }

    /** Where a person's head is on the screen, as last drawn, or null if they have no seat. */
    @Nullable
    float[] headOnScreen(int person) {
        if (drawn == null) {
            return null;
        }
        for (Figure f : figures) {
            if (f.person() == person) {
                NationHall.Seat s = f.seat();
                Vector3f head = drawn.transformPosition(new Vector3f((float) s.x(), (float) s.y() + 2.1F, (float) s.z()));
                return new float[]{head.x(), head.y()};
            }
        }
        return null;
    }

    /** Moves the camera toward where it is going, by how long since the last frame. */
    private void glide() {
        long time = System.nanoTime();
        float seconds = lastFrame == 0 ? 0 : Math.min(0.1F, (time - lastFrame) / 1e9F);
        lastFrame = time;
        float k = 1 - (float) Math.exp(-GLIDE * seconds);
        now.at.lerp(goal.at, k);
        now.zoom += (goal.zoom - now.zoom) * k;
        now.yaw += (goal.yaw - now.yaw) * k;
        now.pitch += (goal.pitch - now.pitch) * k;
        now.anchorX += (goal.anchorX - now.anchorX) * k;
        now.anchorY += (goal.anchorY - now.anchorY) * k;
    }
}
