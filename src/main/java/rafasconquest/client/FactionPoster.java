package rafasconquest.client;

import rafasconquest.people.CityFactions;
import com.mojang.blaze3d.systems.RenderSystem;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import rafasconquest.gear.Armoury;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A city faction's poster over the screen, as Frostpunk 2's, in one of its two scenes.
 * <p>
 * Info scene (from its icon at the bottom of the City Manager): a tall panel in haze. Three depths of figures, all dressed
 * in the faction's colours: a crowd of silhouettes far back (drawn small and stretched, so soft), two figures behind and a
 * little lower, and one in front, seen from the upper thigh up. Over them their emblem ({@link FactionEmblem}: symbol,
 * relationship bar, memories), a header (how they feel, the name, their share of the city, arrows to the next faction) and
 * their story at the bottom.
 * <p>
 * Court scene (from their figure in the city court): one figure, turned the other way on the right, and what they ask.
 * <p>
 * "I see", a click beside, or Esc puts either away.
 */
final class FactionPoster {
    private static final ResourceLocation EMBLEM = ResourceLocation.fromNamespaceAndPath("rafasconquest", "poster_emblem");
    /** The haze the Info scene stands in, and how much of it lies over the crowd and over the two behind. */
    private static final int HAZE = 0x5C5F64;
    private static final int OVER_CROWD = 0xB4;
    private static final int OVER_MIDDLE = 0x46;
    private static final int CROWD = 9;
    // shortcut: every group starts with no memories; read them from the city's state once factions keep them
    private static final int[] NO_MEMORIES = new int[3];

    /** The city's groups; the one shown (a slot of the lineup), or -1; and whether in its Court scene. */
    private final CityFactions.Lineup lineup;
    private int faction = -1;
    private boolean court;
    @Nullable
    private PosterFigure figure;
    @Nullable
    private PosterFigure middle;
    @Nullable
    private PosterFigure crowd;
    /** The Info scene's figures, made when first shown: front, the two behind, then the crowd. */
    private final List<List<AbstractRecruitEntity>> people = new ArrayList<>();
    private String emblemKey = "";
    /** The poster's box, its "I see" line and its arrows, as last drawn: {x, y, w, h}. */
    private int[] box = new int[4];
    private int[] close = new int[4];
    private int[] back = new int[4];
    private int[] next = new int[4];

    FactionPoster(CityFactions.Lineup lineup) {
        this.lineup = lineup;
    }

    /**
     * A figure of slot {@code slot}'s group: skin {@code variant}, in the group's outfit (its leader's, if {@code leader}),
     * dyed its colours, near the camera.
     */
    @Nullable
    static AbstractRecruitEntity figure(Minecraft mc, CityFactions.Lineup lineup, int slot, boolean leader, int variant) {
        AbstractRecruitEntity e = mc.level == null ? null : ModEntityTypes.RECRUIT.get().create(mc.level);
        if (e != null) {
            CityFactions.Group g = lineup.group(slot);
            CityFactions.Outfit o = leader ? g.lead() : g.wear();
            e.setVariant(variant);
            String[] decorations = new String[o.decorations().length];
            for (int i = 0; i < decorations.length; i++) {
                decorations[i] = lineup.piece(o.decorations()[i]);
            }
            Armoury.wearPieces(e, lineup.dyes()[slot], g.trim(), lineup.piece(o.head()), lineup.piece(o.chest()), lineup.piece(o.legs()),
                    lineup.piece(o.feet()), o.hand(), decorations);
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            e.setPos(eye.x, eye.y, eye.z); // animated models (EMF) idle only near the camera
            e.setOnGround(true);
        }
        return e;
    }

    /** Slot {@code slot}'s leader, as on the City Manager's rail and in the city court. */
    @Nullable
    static AbstractRecruitEntity figure(Minecraft mc, CityFactions.Lineup lineup, int slot) {
        return figure(mc, lineup, slot, true, lineup.group(slot).skin());
    }

    boolean shown() {
        return faction >= 0;
    }

    int faction() {
        return faction;
    }

    void show(int faction, boolean court) {
        this.faction = faction;
        this.court = court;
        windSide = java.util.concurrent.ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
    }

    /** Which way the Info scene's wind blows across the screen: 1 left to right, -1 right to left (picked each time it opens). */
    private float windSide = 1;
    private static final int FLECKS = 70;

    /**
     * Battle wind on the figures' cloth, across the screen: as strong as the wind over a battle on a cloak's wool, rising
     * and falling a little. Their frame is turned as the camera is, so gravity is righted too, to fall down the poster.
     */
    private void blow(List<AbstractRecruitEntity> them, Minecraft mc, float t) {
        org.joml.Quaternionf turn = mc.gameRenderer.getMainCamera().rotation();
        Vector3f right = turn.transform(new Vector3f(1, 0, 0));
        Vector3f down = turn.transform(new Vector3f(0, -1, 0));
        double push = rafasconquest.client.cloth.Wind.BATTLE * rafasconquest.client.cloth.BannerArt.CAPE_WOOL.wind()
                * (0.75 + 0.25 * (0.5 + 0.5 * Mth.sin(1.3F * t) * Mth.sin(0.37F * t + 1))) * windSide;
        double[] wind = {right.x * push, right.y * push, right.z * push};
        double g = 9.81;
        double[] fix = {down.x * g, down.y * g + g, down.z * g}; // the poster's down, less the world's the cloth already falls by
        for (AbstractRecruitEntity e : them) {
            rafasconquest.client.cloth.ClothRenderer.far(e.getId(), new rafasconquest.client.cloth.ClothRenderer.Far(1, wind, fix));
        }
    }

    /** Flecks blown across the panel with the wind: thin streaks, fast near, slower far. */
    private void flecks(GuiGraphics g, int px, int py, int pw, int ph, float t) {
        Random r = new Random(17);
        g.enableScissor(px, py, px + pw, py + ph);
        for (int i = 0; i < FLECKS; i++) {
            float depth = 0.35F + 0.65F * r.nextFloat();
            float speed = pw * (0.9F + 0.8F * r.nextFloat()) * depth; // a panel's width in about a second, near
            float x = (r.nextFloat() * pw * 1.2F + t * speed) % (pw * 1.2F) - pw * 0.1F;
            if (windSide < 0) {
                x = pw - x;
            }
            float y = r.nextFloat() * ph + 6 * Mth.sin(t * 2 + i);
            int len = Math.max(2, Math.round(10 * depth));
            int alpha = Math.round(30 + 70 * depth);
            int x0 = px + Math.round(x);
            g.fill(x0, py + Math.round(y), x0 + len, py + Math.round(y) + 1, alpha << 24 | 0xE8ECEF);
        }
        g.disableScissor();
    }

    void hide() {
        faction = -1;
    }

    /** A click while it is shown: an arrow turns to the next faction; "I see", or beside the poster, puts it away; nothing under it is clicked. */
    void click(double x, double y, int button) {
        if (button != 0) {
            return;
        }
        int n = lineup.size();
        if (!court && inside(back, x, y)) {
            faction = (faction + n - 1) % n;
        } else if (!court && inside(next, x, y)) {
            faction = (faction + 1) % n;
        } else if (inside(close, x, y) || !inside(box, x, y)) {
            hide();
        }
    }

    void free() {
        for (PosterFigure p : new PosterFigure[]{figure, middle, crowd}) {
            if (p != null) {
                p.free();
            }
        }
        figure = middle = crowd = null;
        for (List<AbstractRecruitEntity> them : people) {
            for (AbstractRecruitEntity e : them) {
                rafasconquest.client.cloth.ClothRenderer.far(e.getId(), null);
            }
        }
        Minecraft.getInstance().getTextureManager().release(EMBLEM);
        emblemKey = "";
    }

    /** Draws it over the screen; {@code e} is the faction's one figure, for the Court scene. */
    void draw(GuiGraphics g, Font font, int width, int height, int mouseX, int mouseY, @Nullable LivingEntity e) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 400); // over whatever figures the screen drew
        g.fill(0, 0, width, height, 0xB0080A0C);
        if (court) {
            drawCourt(g, font, width, height, mouseX, mouseY, e);
        } else {
            drawInfo(g, font, width, height, mouseX, mouseY);
        }
        g.pose().popPose();
    }

    private void drawInfo(GuiGraphics g, Font font, int width, int height, int mouseX, int mouseY) {
        int f = faction;
        int ph = height - 16;
        int pw = Math.min(width - 16, (int) (ph * 0.8));
        int px = (width - pw) / 2;
        int py = 8;
        box = new int[]{px, py, pw, ph};
        g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF3A4048);
        g.fillGradient(px, py, px + pw, py + ph, 0xFF000000 | HAZE, 0xFF26282C);

        // shortcut: no figures without Veil (it comes inside Sable); draw flat ones here if Sable ever goes optional in play
        Minecraft mc = Minecraft.getInstance();
        List<AbstractRecruitEntity> them = people(mc, f);
        if (PosterFigure.available() && them.size() == 3 + CROWD) {
            if (figure == null) {
                figure = new PosterFigure();
                middle = new PosterFigure();
                crowd = new PosterFigure();
            }
            double gs = mc.getWindow().getGuiScale();
            int w = Math.max(4, (int) Math.round(pw * gs));
            int h = Math.max(4, (int) Math.round(ph * gs));
            Vector3f key = new Vector3f(-0.55F, 0.45F, 0.7F);
            Vector3f fill = PosterFigure.fill(lineup.dyes()[f]);
            float t = Util.getMillis() / 1000F;
            // The lens: 5.6 blocks off, so the front figure shows from the knees to well over the head (the
            // lens tilts up 8°, lifting what it sees by distance × tan 8°, so it aims that much lower).
            float distance = 5.6F;
            float lookY = 1.47F - distance * 0.1405F;
            blow(them, mc, t);

            Random spots = new Random(f * 31L + 7);
            List<PosterFigure.Placed> far = new ArrayList<>();
            for (int i = 0; i < CROWD; i++) {
                AbstractRecruitEntity c = them.get(3 + i);
                float x = -2.8F + 5.6F * (i + 0.2F + 0.6F * spots.nextFloat()) / CROWD;
                face(c, (spots.nextFloat() - 0.5F) * 50, t, i);
                far.add(new PosterFigure.Placed(c, x, -0.2F * spots.nextFloat(), -3.6F - 2.5F * spots.nextFloat()));
            }
            // The crowd at a quarter of the size, stretched smooth: soft, as if out of focus.
            PosterFigure.show(g, crowd.draw(g, far, w / 4, h / 4, lookY, distance, key, fill), px, py, pw, ph);
            g.fill(px, py, px + pw, py + ph, OVER_CROWD << 24 | HAZE);

            face(them.get(1), -12, t, 1);
            face(them.get(2), 14, t, 2);
            List<PosterFigure.Placed> mid = List.of(new PosterFigure.Placed(them.get(1), -0.95F, -0.3F, -1.3F),
                    new PosterFigure.Placed(them.get(2), 0.95F, -0.3F, -1.3F));
            PosterFigure.show(g, middle.draw(g, mid, w, h, lookY, distance, key, fill), px, py, pw, ph);
            g.fill(px, py, px + pw, py + ph, OVER_MIDDLE << 24 | HAZE);

            face(them.get(0), 0, t, 0);
            PosterFigure.show(g, figure.draw(g, them.get(0), w, h, lookY, distance, key, fill), px, py, pw, ph);
        }
        flecks(g, px, py, pw, ph, Util.getMillis() / 1000F);

        // The header: how they feel, their name, their share of the city; arrows to the others either side.
        int muted = 0xFF000000 | CityHud.MUTED_RGB;
        int hh = Math.max(34, ph / 9);
        g.fillGradient(px, py, px + pw, py + hh, 0xA0101418, 0x40101418);
        g.fill(px + 24, py + hh, px + pw - 24, py + hh + 1, 0x80D2DAE0);
        g.drawString(font, lineup.group(f).relation().toUpperCase(), px + 34, py + 8, 0xFFE4E9EE);
        String share = lineup.shares()[f] + "% OF THE CITY";
        g.drawString(font, share, px + pw - 34 - font.width(share), py + 8, 0xFFE4E9EE);
        String name = lineup.names()[f].toUpperCase();
        g.pose().pushPose();
        g.pose().translate(px + pw / 2F - font.width(name), py + hh - 20, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, name, 0, 0, 0xFFE0B040);
        g.pose().popPose();
        back = new int[]{px + 6, py + 4, 20, hh - 8};
        next = new int[]{px + pw - 26, py + 4, 20, hh - 8};
        arrow(g, font, "<", back, mouseX, mouseY);
        arrow(g, font, ">", next, mouseX, mouseY);

        // Their emblem, just above their story.
        int es = (int) (pw * 0.18);
        emblem(mc, f);
        RenderSystem.enableBlend();
        g.blit(EMBLEM, px + (pw - es) / 2, py + (int) (ph * 0.69) - 8 - es, es, es, 0, 0, 256, 256, 256, 256);
        RenderSystem.disableBlend();

        // Their story, over a darkening at the bottom.
        String[] story = CityFactions.story(lineup, f);
        int top = py + (int) (ph * 0.69);
        g.fillGradient(px, top - 20, px + pw, py + ph, 0x00101418, 0xD0101418);
        int tw = pw - 48;
        float scale = 1;
        for (; scale > 0.5F; scale -= 0.05F) { // as large as fits above "I see"
            int total = 0;
            for (String para : story) {
                total += font.wordWrapHeight(para, (int) (tw / scale)) + 7;
            }
            if (total * scale <= py + ph - 22 - top) {
                break;
            }
        }
        g.pose().pushPose();
        g.pose().translate(px + 24, top, 0);
        g.pose().scale(scale, scale, 1);
        int y = 0;
        for (String para : story) {
            g.drawWordWrap(font, Component.literal(para), 0, y, (int) (tw / scale), 0xFFE8ECEF);
            y += font.wordWrapHeight(para, (int) (tw / scale)) + 7;
        }
        g.pose().popPose();

        String line = "-   I SEE   -";
        int cw = font.width(line);
        int cx = px + pw / 2 - cw / 2;
        int cy = py + ph - 14;
        close = new int[]{cx - 10, cy - 6, cw + 20, 20};
        g.drawString(font, line, cx, cy, inside(close, mouseX, mouseY) ? 0xFFFFFFFF : 0xFFE0B040);
        g.drawString(font, CityHud.SAMPLE, px + 8, py + ph - 14, muted);
    }

    /** Faction {@code f}'s Info figures, made the first time: their land's skins, none twice in a row. */
    private List<AbstractRecruitEntity> people(Minecraft mc, int f) {
        while (people.size() <= f) {
            people.add(new ArrayList<>());
        }
        List<AbstractRecruitEntity> them = people.get(f);
        if (them.isEmpty() && mc.level != null) {
            Random skins = new Random(f * 101L + 3);
            for (int i = 0; i < 3 + CROWD; i++) {
                AbstractRecruitEntity e = figure(mc, lineup, f, i == 0, i == 0 ? lineup.group(f).skin() : skins.nextInt(15));
                if (e != null) {
                    them.add(e);
                }
            }
        }
        return them;
    }

    /** Turns a figure to {@code yaw} (0 at the lens), swaying a little and glancing about now and then. */
    private static void face(LivingEntity e, float yaw, float t, int i) {
        float body = yaw + 3 * Mth.sin(0.3F * t + i * 1.9F);
        float head = body + 8 * Mth.sin(0.21F * t + i * 2.7F);
        e.setYRot(body);
        e.yRotO = body;
        e.setYBodyRot(body);
        e.yBodyRotO = body;
        e.setYHeadRot(head);
        e.yHeadRotO = head;
        e.setXRot(2);
        e.xRotO = 2;
    }

    /** Paints faction {@code f}'s emblem into its texture, when it is not the one already there. */
    private void emblem(Minecraft mc, int f) {
        String key = lineup.group(f).symbol() + ":" + lineup.group(f).liking() + ":" + java.util.Arrays.toString(NO_MEMORIES);
        if (!key.equals(emblemKey)) {
            emblemKey = key;
            DynamicTexture texture = CityManagerScreen.upload(FactionEmblem.cluster(lineup.group(f).symbol(), lineup.group(f).liking(), NO_MEMORIES, 256));
            texture.setFilter(true, false);
            mc.getTextureManager().register(EMBLEM, texture);
        }
    }

    private static void arrow(GuiGraphics g, Font font, String a, int[] r, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(r[0] + r[2] / 2F - font.width(a), r[1] + r[3] / 2F - 8, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, a, 0, 0, inside(r, mouseX, mouseY) ? 0xFFFFFFFF : 0xFFC4CCD2);
        g.pose().popPose();
    }

    private void drawCourt(GuiGraphics g, Font font, int width, int height, int mouseX, int mouseY, @Nullable LivingEntity e) {
        int f = faction;
        int bw = (int) Math.min(width * 0.82, height * 1.4);
        int bh = (int) Math.min(height - 30, bw * 0.62);
        int bx = (width - bw) / 2;
        int by = (height - bh) / 2;
        box = new int[]{bx, by, bw, bh};
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF3A4048);
        g.fill(bx, by, bx + bw, by + bh, 0xF0101418);

        int fw = (int) (bw * 0.42);
        int fx = bx + bw - fw;
        // shortcut: no figure without Veil (it comes inside Sable); draw a flat one here if Sable ever goes optional in play
        if (e != null && PosterFigure.available()) {
            e.yBodyRot = e.yBodyRotO = -14; // turned, with their key light, the other way from the Info scene
            e.setYRot(-14);
            e.yHeadRot = e.yHeadRotO = -6;
            e.setXRot(4);
            e.xRotO = 4;
            if (figure == null) {
                figure = new PosterFigure();
            }
            double gs = Minecraft.getInstance().getWindow().getGuiScale();
            int texture = figure.draw(g, e, Math.max(1, (int) Math.round(fw * gs)), Math.max(1, (int) Math.round(bh * gs)),
                    1.25F, 2.6F, new Vector3f(0.55F, 0.45F, 0.7F), PosterFigure.fill(lineup.dyes()[f]));
            PosterFigure.show(g, texture, fx, by, fw, bh);
        }

        int tx = bx + 16;
        int tw = bw - fw - 32;
        int y = by + 18;
        int muted = 0xFF000000 | CityHud.MUTED_RGB;
        g.drawString(font, "BEFORE THE COURT", tx, y, muted);
        y += 14;
        g.pose().pushPose();
        g.pose().translate(tx, y, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, lineup.names()[f], 0, 0, 0xFFE0B040);
        g.pose().popPose();
        y += 24;
        g.drawString(font, lineup.group(f).relation().toUpperCase() + "   ·   FERVOUR " + lineup.group(f).fervour() + " OF 3", tx, y, 0xFFC4CCD2);
        y += 14;
        g.fill(tx, y, tx + tw, y + 1, 0x60D2DAE0);
        y += 10;
        g.drawWordWrap(font, Component.literal(lineup.group(f).about()), tx, y, tw, 0xFFE8ECEF);
        y += font.wordWrapHeight(lineup.group(f).about(), tw) + 14;
        g.drawString(font, "They ask of you:", tx, y, 0xFFE6D7A6);
        g.drawString(font, "Nothing yet", tx + 10, y + 12, muted);
        y += 34;
        g.drawString(font, "No votes here: your word is final.", tx, y, muted);
        g.drawString(font, CityHud.SAMPLE, tx, by + bh - 40, muted);

        String line = "-   I SEE   -";
        int cw = font.width(line);
        int cx = tx + tw / 2 - cw / 2;
        int cy = by + bh - 20;
        close = new int[]{cx - 10, cy - 6, cw + 20, 20};
        g.drawString(font, line, cx, cy, inside(close, mouseX, mouseY) ? 0xFFFFFFFF : 0xFFE0B040);
    }

    private static boolean inside(int[] r, double x, double y) {
        return x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3];
    }
}
