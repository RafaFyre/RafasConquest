package rafasconquest.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.people.Looks;
import rafasconquest.people.Race;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Players wear no skin of their own: each is a Recruits skin of their race's land (its skin tone), with the eyes, hair
 * and beard recoloured as made in the character creator and their facial marking painted on. The skins share one
 * template, so the parts are told apart by place and colour: skin is near the tone of the bare arms; on the face's eye
 * row the rest are eye whites or irises; below it, and under the head, it is beard; the rest of the head is hair.
 */
public final class CharacterSkins {
    /** Each player's looks ({@code CharacterPicks.looks()}), as the server sent them, and the creator's preview copy. */
    public static final Map<UUID, int[]> LOOKS = new ConcurrentHashMap<>();
    // shortcut: every look painted is kept for the session (64×64 each); free unused ones if players change looks often
    private static final Map<String, ResourceLocation> PAINTED = new HashMap<>();
    private static final Map<Integer, NativeImage> BASES = new HashMap<>();
    /** What {@link EyesLayer} needs of a skin it moves the eyes on: its tone (the lids), iris, and lifted brows' colour (0: none). */
    record Face(int tone, int iris, int brow) {
    }

    /** The faces of our skins (painted, and Recruits' with the brows lifted); a skin not here gets no moving eyes. */
    static final Map<ResourceLocation, Face> FACES = new ConcurrentHashMap<>();
    private static final Map<Integer, ResourceLocation> BROWLESS = new HashMap<>();
    private static final int SKIN = 1, WHITE = 2, IRIS = 3, HAIR = 4, BEARD = 5;
    /** How far (RGB) a pixel may be from the arms' tone and still be skin. */
    private static final double SKIN_NEAR = 48;

    private CharacterSkins() {
    }

    /** The skin to draw a player in: their painted look, else a Recruits skin picked by their id. */
    public static PlayerSkin skin(UUID player, PlayerSkin own) {
        int[] looks = LOOKS.get(player);
        ResourceLocation texture = looks != null ? painted(looks) : browless(Math.floorMod(player.hashCode(), Looks.SKINS));
        return texture == null ? own : new PlayerSkin(texture, null, own.capeTexture(), own.elytraTexture(), PlayerSkin.Model.WIDE, false);
    }

    private static ResourceLocation recruits(int skin) {
        return ResourceLocation.fromNamespaceAndPath("recruits", "textures/entity/human/human_" + skin + ".png");
    }

    @Nullable
    private static ResourceLocation painted(int[] looks) {
        String key = Arrays.toString(looks);
        ResourceLocation done = PAINTED.get(key);
        if (done != null) {
            return done;
        }
        int race = Math.floorMod(looks[0], Race.values().length);
        NativeImage base = base(Looks.skin(Race.values()[race], looks[2]));
        if (base == null) {
            return null;
        }
        NativeImage image = new NativeImage(64, 64, true);
        image.copyFrom(base);
        paint(image, looks[1] == 1, looks[3], looks[4], looks[5]);
        int brow = liftBrows(image);
        mark(image, looks[6]);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "skins/" + Integer.toHexString(key.hashCode()) + "_" + PAINTED.size());
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        FACES.put(id, new Face(tone(image), Looks.EYES[Math.floorMod(looks[3], Looks.EYES.length)], brow));
        PAINTED.put(key, id);
        return id;
    }

    /** Recruits' human skin {@code skin} with its brows lifted, for character NPCs' moving eyes ({@link EyesLayer}). */
    public static ResourceLocation browless(int skin) {
        return BROWLESS.computeIfAbsent(skin, s -> {
            NativeImage base = base(s);
            if (base == null) {
                return recruits(s);
            }
            NativeImage image = new NativeImage(64, 64, true);
            image.copyFrom(base);
            int iris = argb(image.getPixelRGBA(10, 12)) & 0xFFFFFF; // the eye's inner pixel
            int brow = liftBrows(image);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "skins/recruit_" + s);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            FACES.put(id, new Face(tone(image), iris, brow));
            return id;
        });
    }

    /** Takes the brows (face row 11, two pixels over each eye) off the skin, for {@link EyesLayer} to move; their colour, 0 if none. */
    private static int liftBrows(NativeImage image) {
        int tone = tone(image);
        long r = 0, g = 0, b = 0, n = 0;
        for (int x : new int[]{9, 10, 13, 14}) {
            int c = argb(image.getPixelRGBA(x, 11));
            if (kind(c, x, 11, tone) == HAIR) {
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
                n++;
                image.setPixelRGBA(x, 11, abgr(0xFF000000 | tone));
            }
        }
        return n == 0 ? 0 : (int) (0xFF000000L | r / n << 16 | g / n << 8 | b / n);
    }

    @Nullable
    private static NativeImage base(int skin) {
        return BASES.computeIfAbsent(skin, s -> {
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(recruits(s))) {
                return NativeImage.read(in);
            } catch (IOException e) {
                RafasConquest.LOGGER.warn("No Recruits skin {}: {}", s, e.toString());
                return null;
            }
        });
    }

    /** Recolours the head's eyes, hair and beard, keeping each pixel's shading. */
    static void paint(NativeImage image, boolean feminine, int eye, int hair, int beard) {
        int tone = tone(image);
        int[][] kinds = new int[64][16];
        double[] light = new double[6];
        int[] count = new int[6];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 64; x++) {
                int c = argb(image.getPixelRGBA(x, y));
                int kind = kind(c, x, y, tone);
                kinds[x][y] = kind;
                light[kind] += luma(c);
                count[kind]++;
            }
        }
        int beardColour = feminine || beard == Looks.CLEAN_SHAVEN ? -1 : Looks.HAIR[(beard - 1) % Looks.HAIR.length];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 64; x++) {
                int kind = kinds[x][y];
                int c = argb(image.getPixelRGBA(x, y));
                int to = switch (kind) {
                    case IRIS -> shade(Looks.EYES[eye % Looks.EYES.length], c, light[IRIS] / count[IRIS]);
                    case HAIR -> shade(Looks.HAIR[hair % Looks.HAIR.length], c, light[HAIR] / count[HAIR]);
                    // shaven: the beard's skin shows (the mouth, near the tone, stays)
                    case BEARD -> beardColour >= 0 ? shade(beardColour, c, light[BEARD] / count[BEARD])
                            : x >= 32 ? 0 : dist(c, tone) < 100 ? c : 0xFF000000 | tone;
                    default -> c;
                };
                image.setPixelRGBA(x, y, abgr(to));
            }
        }
    }

    /** The commonest colour of the bare arms. */
    private static int tone(NativeImage image) {
        Map<Integer, int[]> buckets = new HashMap<>();
        for (int y = 20; y < 32; y++) {
            for (int x = 40; x < 56; x++) {
                int c = argb(image.getPixelRGBA(x, y));
                if (c >>> 24 != 0) {
                    int[] sum = buckets.computeIfAbsent(c & 0xF0F0F0, k -> new int[4]);
                    sum[0] += c >> 16 & 255;
                    sum[1] += c >> 8 & 255;
                    sum[2] += c & 255;
                    sum[3]++;
                }
            }
        }
        int[] best = buckets.values().stream().max((a, b) -> Integer.compare(a[3], b[3])).orElse(new int[]{200, 160, 130, 1});
        return best[0] / best[3] << 16 | best[1] / best[3] << 8 | best[2] / best[3];
    }

    static int kind(int c, int x, int y, int tone) {
        if (c >>> 24 == 0) {
            return 0;
        }
        boolean face = x >= 8 && x < 16 && y >= 8 && y < 16;
        if (x < 32 && dist(c, tone) < SKIN_NEAR) {
            return SKIN;
        }
        if (face && y == 12) {
            return Math.min(c >> 16 & 255, Math.min(c >> 8 & 255, c & 255)) > 170 ? WHITE : IRIS;
        }
        // below the eyes on the face, under the chin, and the hat layer's face below the eyes
        if (face && y >= 13 || x >= 16 && x < 24 && y < 8 || x >= 48 && x < 56 && y < 8 || x >= 40 && x < 48 && y >= 13) {
            return BEARD;
        }
        return HAIR;
    }

    /** The colour {@code to}, as light or dark as {@code c} is against its part's average lightness. */
    private static int shade(int to, int c, double average) {
        double k = average <= 0 ? 1 : luma(c) / average;
        int r = (int) Math.min(255, (to >> 16 & 255) * k);
        int g = (int) Math.min(255, (to >> 8 & 255) * k);
        int b = (int) Math.min(255, (to & 255) * k);
        return c & 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static double luma(int c) {
        return 0.299 * (c >> 16 & 255) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255);
    }

    private static double dist(int a, int b) {
        int dr = (a >> 16 & 255) - (b >> 16 & 255), dg = (a >> 8 & 255) - (b >> 8 & 255), db = (a & 255) - (b & 255);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** NativeImage keeps ABGR; these swap red and blue. */
    private static int argb(int abgr) {
        return abgr & 0xFF00FF00 | (abgr >> 16 & 0xFF) | (abgr & 0xFF) << 16;
    }

    private static int abgr(int argb) {
        return argb(argb);
    }

    // shortcut: placeholder pixel-art markings on the face (8..15, 8..15); real ones replace these later
    private static void mark(NativeImage image, int marking) {
        switch (marking) {
            case 1 -> { // warpaint: a band across the eyes
                for (int x = 8; x < 16; x++) {
                    dots(image, 0xFF283C8C, x, 11);
                }
                dots(image, 0xFF283C8C, 8, 12, 15, 12, 8, 13, 15, 13);
            }
            case 2 -> dots(image, 0xFFB06A6A, 9, 9, 10, 10, 11, 11, 12, 12, 12, 13, 13, 14); // a scar
            case 3 -> dots(image, 0xFF204030, 11, 9, 12, 9, 10, 10, 13, 10, 11, 15, 12, 15); // a tattoo
            default -> {
            }
        }
    }

    private static void dots(NativeImage image, int argb, int... xy) {
        for (int i = 0; i + 1 < xy.length; i += 2) {
            image.setPixelRGBA(xy[i], xy[i + 1], abgr(argb));
        }
    }
}
