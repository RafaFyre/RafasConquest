package rafasconquest.style;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rafasconquest.content.ConquestContent;
import rafasconquest.content.HelmBlock;
import rafasconquest.content.OarBlock;
import rafasconquest.content.SailBlock;
import rafasconquest.core.SeaLanes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The blocks of a ship, in its own frame: x across, y up from its keel, z from stern to bow (bow towards +z), centred on
 * x = z = 0. A ship card ({@link SeaLanes.Size}) names its hull, a structure {@code .nbt} in
 * {@code mods/RafasConquest/units/ships} (its warship and battle hull, and a merchant one for the lanes); the built-in
 * cards' plain hulls are written there when missing, so they can be edited or swapped. A lane ship may also come from
 * the default style's {@code ships/warships|merchant/<card id>} slot, which wins. The server builds the real ship from
 * these blocks and Distant Horizons draws them as its far version, so both look alike.
 */
public final class ShipHulls {
    public record Part(int x, int y, int z, BlockState state) {
    }

    /** The plain hull's deck height above its keel; soldiers stand a block above it. A card's own is {@link SeaLanes.Size#deck}. */
    public static final int DECK = 4;

    private static final Map<StructureTemplate, List<Part>> READ = new WeakHashMap<>();
    /** The hull files read, by file name, and their bytes (gzipped NBT) to send a client. */
    private static final Map<String, List<Part>> FILES = new ConcurrentHashMap<>();
    private static final Map<String, byte[]> BYTES = new ConcurrentHashMap<>();
    /** Each hull file's Character Markers: where its crew stand (a gunship's), by file name. */
    private static final Map<String, List<SeaLanes.Size.Post>> POSTS = new ConcurrentHashMap<>();
    /** Plain hulls made for cards with no file read, by card id and "/m" for the merchant one. */
    private static final Map<String, List<Part>> MADE = new ConcurrentHashMap<>();

    private ShipHulls() {
    }

    public static List<Part> of(SeaLanes.Ship ship) {
        String slot = (ship.warship() ? "ships/warships/" : "ships/merchant/") + ship.size().slot();
        String file = StyleLibrary.pickIn(StyleLibrary.DEFAULT, slot, ship.id().hashCode());
        // shortcut: a ship file wider than one style tile (32 blocks) is not read, and the card's hull sails instead.
        StructureTemplate template = file == null ? null : StyleLibrary.template(file);
        if (template == null) {
            return hull(ship.size(), !ship.warship());
        }
        synchronized (READ) {
            return READ.computeIfAbsent(template, t -> read(t.save(new CompoundTag()), new ArrayList<>()));
        }
    }

    /** A card's hull: its file's, else (none read) a plain one of its size, rowed unless {@code merchant}. */
    public static List<Part> hull(SeaLanes.Size size, boolean merchant) {
        String name = merchant && !size.merchant.isBlank() ? size.merchant : size.hull;
        List<Part> read = name.isBlank() ? null : FILES.get(name);
        if (read != null) {
            return read;
        }
        return MADE.computeIfAbsent(size.id + (merchant ? "/m" : ""), k -> made(size, merchant));
    }

    private static List<Part> made(SeaLanes.Size size, boolean merchant) {
        Integer guns = SIDE_GUNS.get(size);
        if (guns != null) {
            return manOWar(size, guns);
        }
        // A galley steps its mast amidships; a merchant, and a rowed hull carded to sail (the Gunship), near the stern.
        boolean galley = !merchant && size.propulsionSet != SeaLanes.Propulsion.SAIL;
        List<Part> plain = plain(size.length, size.width, galley ? 0 : -(size.length / 2) + 2);
        if (merchant) {
            return plain;
        }
        List<Part> rowed = rowed(plain, size.length, size.width);
        return size.gunship() ? gunned(rowed, size)
                : size.bowGuns > 0 ? bowGuns(rowed, size)
                : size == SeaLanes.Size.TOWER_GALLEY ? fightingTower(rowed, size)
                : rowed;
    }

    /** plain()'s half-beam at {@code z}: full over the middle, narrowing over the last quarter at each end. */
    private static int beamAt(int z, int length, int width) {
        int half = length / 2;
        return Math.min(width / 2, (half - Math.abs(z)) * 2 * (width / 2) / Math.max(1, half / 2));
    }

    /** The furthest row forward where the deck is at least {@code room} blocks either side of the middle. */
    private static int bowRow(int length, int width, int room) {
        int z = length / 2;
        while (z > 0 && beamAt(z, length, width) < room) {
            z--;
        }
        return z;
    }

    /**
     * A galley with its card's {@code bow_guns} of its {@code gun_block} on the foredeck, pointing over the bow, as the
     * galleys of Lepanto carried guns and Roman ones engines, each with its crew's Character Marker behind it: one on the
     * centreline, or two side by side (a cannon's carriage a block either side, an engine's frame two). An engine stands
     * further back, its Siegeworks model reaching past its block. Its card's hull is longer than a plain galley's for them.
     */
    private static List<Part> bowGuns(List<Part> rowed, SeaLanes.Size size) {
        BlockState gun = gunBlock(size).setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH); // the bow is +z
        boolean engine = gun.getBlock() instanceof rafasconquest.content.ShipEngineBlock;
        int z = engine ? bowRow(size.length, size.width, 4) - 3 : bowRow(size.length, size.width, 3) - 1;
        int apart = engine ? 2 : 1;
        int[] xs = size.bowGuns == 1 ? new int[]{0} : new int[]{-apart, apart};
        List<Part> parts = new ArrayList<>();
        for (Part p : rowed) {
            boolean taken = false;
            for (int x : xs) {
                taken |= p.y() == DECK + 1 && p.x() == x && (p.z() == z || p.z() == z - 1);
            }
            if (!taken) {
                parts.add(p);
            }
        }
        for (int x : xs) {
            parts.add(new Part(x, DECK + 1, z, gun));
            parts.add(new Part(x, DECK + 1, z - 1, ConquestContent.MARKER.get().defaultBlockState()));
        }
        return List.copyOf(parts);
    }

    /** How high a Fighting Tower Galley's platform stands over its deck. */
    static final int TOWER_HEIGHT = 7;

    /**
     * A Fighting Tower Galley: a wooden tower on the foredeck, seven blocks square, four log posts holding a planked
     * platform {@link #TOWER_HEIGHT} over the deck behind a fence, a ladder up a fifth post at its back, and a Character Marker on each
     * of its inner 25 blocks for its archers, who shoot down on enemy decks from it. Its card's hull is longer for it.
     */
    private static List<Part> fightingTower(List<Part> rowed, SeaLanes.Size size) {
        int front = bowRow(size.length, size.width, 3);
        int zc = front - 3;
        int top = DECK + TOWER_HEIGHT;
        BlockState post = Blocks.SPRUCE_LOG.defaultBlockState();
        BlockState floor = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState fence = Blocks.SPRUCE_FENCE.defaultBlockState();
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.NORTH);
        Map<Long, Part> at = new java.util.LinkedHashMap<>();
        for (Part p : rowed) {
            at.put(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()), p);
        }
        for (int x = -3; x <= 3; x++) {
            for (int z = zc - 3; z <= zc + 3; z++) {
                boolean corner = Math.abs(x) == 3 && Math.abs(z - zc) == 3;
                if (corner) {
                    for (int y = DECK + 1; y < top; y++) {
                        put(at, x, y, z, post);
                    }
                }
                put(at, x, top, z, floor);
                if (Math.abs(x) == 3 || Math.abs(z - zc) == 3) {
                    if (!(x == 0 && z == zc - 3)) { // a gap in the fence over the ladder
                        put(at, x, top + 1, z, fence);
                    }
                } else {
                    put(at, x, top + 1, z, ConquestContent.MARKER.get().defaultBlockState());
                }
            }
        }
        for (int y = DECK + 1; y <= top; y++) {
            if (y < top) {
                put(at, 0, y, zc - 3, post); // a middle post on the tower's back, for the ladder to hang on
            }
            put(at, 0, y, zc - 4, ladder); // facing aft; up it, over the fence's gap onto the platform
        }
        return List.copyOf(at.values());
    }

    /**
     * A card's guns and crew posts, from its hull: each gun block's engine on the side it stands (right -x, left
     * +x, both on the centreline; one laid over the bow, ahead), and its hull file's Character Markers, each a post for as many soldiers as it says;
     * a post beside a gun block (within a block) works that gun, the first post there only.
     */
    private static void fit(SeaLanes.Size size) {
        List<Part> parts = hull(size, false);
        List<String> right = new ArrayList<>();
        List<String> left = new ArrayList<>();
        List<String> bow = new ArrayList<>();
        // shortcut: no engine block yet, so steam only by the card's "propulsion"; read an engine block in stage 4.
        size.propulsion = size.propulsionSet != null ? size.propulsionSet
                : parts.stream().anyMatch(p -> p.state().getBlock() instanceof OarBlock) ? SeaLanes.Propulsion.OARS : SeaLanes.Propulsion.SAIL;
        for (Part p : parts) {
            String gun = gunOf(p.state());
            if (gun != null && p.state().getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) == Direction.SOUTH) {
                bow.add(gun); // laid over the bow (+z): it fires ahead, not in a broadside
            } else if (gun != null) {
                if (p.x() <= 0) {
                    right.add(gun);
                }
                if (p.x() >= 0) {
                    left.add(gun);
                }
            }
        }
        size.gunsRight = List.copyOf(right);
        size.gunsLeft = List.copyOf(left);
        size.gunsBow = List.copyOf(bow);
        List<SeaLanes.Size.Post> posts = new ArrayList<>();
        Set<Part> manned = new HashSet<>();
        for (SeaLanes.Size.Post post : POSTS.getOrDefault(size.hull, List.of())) {
            String gun = "";
            for (Part p : parts) {
                if (gunOf(p.state()) != null && !manned.contains(p)
                        && Math.abs(p.x() - post.x()) <= 1 && Math.abs(p.z() - post.z()) <= 1 && Math.abs(p.y() - post.y()) <= 1) {
                    gun = gunOf(p.state());
                    manned.add(p);
                    break;
                }
            }
            posts.add(new SeaLanes.Size.Post(post.x(), post.y(), post.z(), gun));
        }
        size.posts = List.copyOf(posts);
        fitAirship(size);
    }

    /**
     * An air battle's airship (a card of the same id, {@link rafasconquest.battle.AirCard}): its guns are its card's Big
     * Cannons, each counted in the numbers as a Medium Cannon (shortcut: no Big Cannon engine card yet; give it its own
     * once its numbers are tuned), and a styled ship's autocannons as Autocannons; and its crew two at each, the gunner two blocks behind the breech and the loader beside
     * him, where {@code bridge.BigGuns} holds them.
     */
    private static void fitAirship(SeaLanes.Size size) {
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(size.id);
        if (card == null || card.hull.isEmpty() || card.kind == rafasconquest.battle.AirCard.Kind.FIGHTER) {
            return; // a fighter's guns are FighterHull's, never crewed
        }
        String gun =rafasconquest.battle.Machine.MEDIUM_CANNON.id;
        List<String> right = new ArrayList<>(), left = new ArrayList<>(), bow = new ArrayList<>();
        List<SeaLanes.Size.Post> posts = new ArrayList<>();
        SeaLanes.Size built = SeaLanes.Size.byId(card.hull);
        if (built != null && handBuilt(card.hull)) {
            fitHandBuilt(hull(built, false), turrets(built), consoles(built), gun, right, left, bow, posts);
            size.gunsRight = List.copyOf(right);
            size.gunsLeft = List.copyOf(left);
            size.gunsBow = List.copyOf(bow);
            size.posts = List.copyOf(posts);
            return;
        }
        boolean styled = !card.style.isEmpty(); // a broadside's or turreted ship's autocannons are built and crewed too
        for (rafasconquest.battle.AirGuns.Gun g : rafasconquest.battle.AirGuns.of(card)) {
            if (!g.big() && !styled) {
                continue;
            }
            Direction along = g.facing() == rafasconquest.battle.AirGuns.Facing.BOW ? Direction.SOUTH : g.x() > 0 ? Direction.EAST : Direction.WEST;
            // Autocannons count in the numbers too, as their own engine (the user's, 2026-11-26).
            (along == Direction.SOUTH ? bow : g.x() > 0 ? left : right).add(g.big() ? gun : rafasconquest.battle.Machine.AUTOCANNON.id);
            // Feet where its mount stands (RecruitsBattle.deckY puts a post's crewman at post.y + 2 over the keel).
            airPosts(posts, g.x(), DECK + 1 + g.up(), g.z(), along, g.big() ? gun : "");
        }
        // A turret's two men at its lead gun (as bridge.SkyShips.lead picks it: one whose loader stands clear of its walls);
        // its Big Cannons turn, so each counts on both sides.
        for (rafasconquest.battle.AirGuns.Turret t : rafasconquest.battle.AirGuns.turrets(card)) {
            Direction along = t.facing() == rafasconquest.battle.AirGuns.Facing.AFT ? Direction.NORTH : Direction.SOUTH;
            int lead = Integer.MAX_VALUE;
            for (int x : t.gunXs()) {
                if (Math.abs(x + along.getClockWise().getStepX()) < t.halfWidth() && Math.abs(x) < Math.abs(lead)) {
                    lead = x; // the middlemost whose loader stands inside the walls
                }
            }
            for (int i = 0; i < t.gunXs().length; i++) {
                right.add(t.auto() ? rafasconquest.battle.Machine.AUTOCANNON.id : gun);
                left.add(t.auto() ? rafasconquest.battle.Machine.AUTOCANNON.id : gun);
            }
            airPosts(posts, lead, DECK + 2 + t.raise(), t.z(), along, t.auto() ? "" : gun);
        }
        size.gunsRight = List.copyOf(right);
        size.gunsLeft = List.copyOf(left);
        size.gunsBow = List.copyOf(bow);
        size.posts = List.copyOf(posts);
    }

    /**
     * A hand-built hull's guns in the battle's numbers, from its own Big Cannons mounts: a deck gun on the side it faces
     * (over the bow, or aft or abeam on both sides), a turret's on both sides as it turns; an autocannon (its gun two over
     * its mount is one) as an Autocannon. Two posts behind each deck gun, and two inside a turret behind each of its guns.
     */
    static void fitHandBuilt(List<Part> hull, List<Turret> turrets, List<Part> consoles, String gun, List<String> right, List<String> left,
                             List<String> bow, List<SeaLanes.Size.Post> posts) {
        Map<Long, Part> at = new java.util.HashMap<>();
        hull.forEach(p -> at.put(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()), p));
        for (Part p : hull) {
            if (!anyMount(p.state())) {
                continue;
            }
            Turret on = turrets.stream().filter(t -> t.cells().contains(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()))).findFirst().orElse(null);
            // Its gun lies two out from it the way it stands: up from a deck mount, down from a hung one, out of a sponson.
            Direction up = on != null ? on.up() : p.state().getBlock() instanceof rafasconquest.content.DorsalMountBlock ? Direction.DOWN : Direction.UP;
            Part above = at.get(net.minecraft.core.BlockPos.asLong(p.x() + 2 * up.getStepX(), p.y() + 2 * up.getStepY(), p.z() + 2 * up.getStepZ()));
            boolean auto = above != null && BuiltInRegistries.BLOCK.getKey(above.state().getBlock()).getPath().contains("autocannon");
            String engine = auto ? rafasconquest.battle.Machine.AUTOCANNON.id : gun;
            Direction along = p.state().getBlock() instanceof rafasconquest.content.SponsonMountBlock ? p.state().getValue(rafasconquest.content.SponsonMountBlock.GUN)
                    : p.state().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                    ? p.state().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING) : Direction.SOUTH;
            if (on != null) {
                right.add(engine);
                left.add(engine);
                if (turrets.indexOf(on) < consoles.size()) {
                    continue; // worked from its Weapons Console: its posts are there (below)
                }
                // Two men to each of its guns, inside it (the user's, 2026-11-27): the gunner two behind the mount, the loader
                // between (as BigGuns.turret holds them); a block lower than a deck gun's posts, as a turret's room is two high.
                // A Dorsal or Sponson turret's as its upright body has them, turned onto its hull as it is.
                String crew = auto ? "" : gun;
                org.joml.Quaterniond q = on.mounting();
                org.joml.Quaterniond back = q == null ? null : new org.joml.Quaterniond(q).conjugate();
                Direction gunUp = back == null ? along : turn(back, along);
                Part mountUp = back == null ? p : turned(List.of(p), back, on.x(), on.y(), on.z()).get(0);
                for (int k = 1; k <= 2; k++) {
                    Part post = new Part(mountUp.x() - gunUp.getStepX() * k, mountUp.y() - 3, mountUp.z() - gunUp.getStepZ() * k, p.state());
                    if (q != null) {
                        post = turned(List.of(post), q, on.x(), on.y(), on.z()).get(0);
                    }
                    posts.add(new SeaLanes.Size.Post(post.x(), post.y(), post.z(), crew));
                }
                continue;
            }
            if (p.state().getBlock() instanceof rafasconquest.content.SponsonMountBlock) {
                continue; // out of a turret: no gun it can be (realMounts)
            }
            switch (along) {
                case SOUTH -> bow.add(engine);
                case EAST -> left.add(engine); // +x is its left
                case WEST -> right.add(engine);
                default -> { // aft: either side's numbers
                    right.add(engine);
                    left.add(engine);
                }
            }
            airPosts(posts, p.x(), p.y(), p.z(), along, auto ? "" : gun);
        }
        // A turret with a Weapons Console: its two men there, the gunner behind it and his loader beside him (BigGuns.console).
        for (int i = 0; i < Math.min(consoles.size(), turrets.size()); i++) {
            String crew = turrets.get(i).auto() ? "" : gun;
            for (Part spot : List.of(crew(consoles.get(i), false), crew(consoles.get(i), true))) {
                posts.add(new SeaLanes.Size.Post(spot.x(), spot.y() - 2, spot.z(), crew));
            }
        }
    }

    /** A gun's two posts, its mount at (x, mountY, z) pointing {@code along}: its gunner two behind it, his loader beside him. */
    private static void airPosts(List<SeaLanes.Size.Post> posts, int x, int mountY, int z, Direction along, String gun) {
        int gx = x - along.getStepX() * 2, gz = z - along.getStepZ() * 2;
        Direction beside = along.getClockWise();
        posts.add(new SeaLanes.Size.Post(gx, mountY - 2, gz, gun));
        posts.add(new SeaLanes.Size.Post(gx + beside.getStepX(), mountY - 2, gz + beside.getStepZ(), gun));
    }

    /** The engine a gun block holds, by id (the Medium Cannon: ships carry only our own guns); null for any other block. */
    @org.jetbrains.annotations.Nullable
    public static String gunOf(BlockState state) {
        return state.getBlock() instanceof rafasconquest.content.MediumCannonBlock gun ? gun.machine().id : null; // an engine block's own card
    }

    private static void fitAll() {
        for (SeaLanes.Size size : SeaLanes.Size.values()) {
            fit(size);
        }
    }

    /**
     * Reads every card's hull files in {@code dir}, first writing the built-in cards' made hulls where theirs are missing or
     * still as an older jar wrote them ({@link rafasconquest.data.BuiltInFiles}). A file that can't be read is left out (logged): its card sails a plain hull of its size.
     */
    public static void load(Path dir) {
        clear();
        rafasconquest.data.BuiltInFiles kept = rafasconquest.data.BuiltInFiles.in(dir);
        for (SeaLanes.Size size : SeaLanes.Size.values()) {
            for (boolean merchant : new boolean[]{false, true}) {
                String name = merchant ? size.merchant : size.hull;
                if (name.isBlank() || FILES.containsKey(name)) {
                    continue;
                }
                Path file = dir.resolve(name);
                try {
                    if (size.builtIn()) { // written, or brought up to this jar's hull unless edited: a hand-built one in the jar, else made
                        byte[] fresh;
                        try (java.io.InputStream in = ShipHulls.class.getResourceAsStream("/rafasconquest_units/ships/" + name)) {
                            fresh = in == null ? null : in.readAllBytes();
                        }
                        if (fresh == null) {
                            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                            NbtIo.writeCompressed(structure(made(size, merchant)), bytes);
                            fresh = bytes.toByteArray();
                        }
                        kept.keep(name, fresh);
                    }
                    if (Files.exists(file)) {
                        put(name, Files.readAllBytes(file));
                    } else {
                        rafasconquest.RafasConquest.LOGGER.warn("Ship cards: {} has no hull file {}; it sails a plain hull", size.id, file);
                    }
                } catch (IOException | RuntimeException e) {
                    rafasconquest.RafasConquest.LOGGER.warn("Ship cards: couldn't read {}; {} sails a plain hull", file, size.id, e);
                }
            }
        }
        kept.save();
        fitAll();
    }

    /** The hull files read, {"hulls", file name, base64 of its bytes}, to send a client. */
    public static List<String[]> texts() {
        List<String[]> out = new ArrayList<>();
        BYTES.forEach((name, bytes) -> out.add(new String[]{"hulls", name, Base64.getEncoder().encodeToString(bytes)}));
        return out;
    }

    /** A server's hull files ({@link #texts}) in place of this game's own. */
    public static void replace(List<String[]> files) {
        clear();
        for (String[] f : files) {
            try {
                put(f[1], Base64.getDecoder().decode(f[2]));
            } catch (IOException | RuntimeException e) {
                rafasconquest.RafasConquest.LOGGER.warn("Ship cards: the server's hull {} couldn't be read", f[1], e);
            }
        }
        fitAll();
    }

    private static void clear() {
        FILES.clear();
        POSTS.clear();
        BYTES.clear();
        MADE.clear();
        BATTLE.clear();
        TURRETS.clear();
        RACKS.clear();
        CONSOLES.clear();
        HAND_BUILT.clear();
    }

    private static void put(String name, byte[] bytes) throws IOException {
        List<SeaLanes.Size.Post> posts = new ArrayList<>();
        List<Part> parts = read(NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap()), posts);
        FILES.put(name, parts);
        POSTS.put(name, List.copyOf(posts));
        BYTES.put(name, bytes);
        List<Turret> turrets = turretsOf(parts, name);
        TURRETS.put(name, turrets);
        List<Rack> racks = racksOf(parts, name);
        RACKS.put(name, racks);
        parts = consoles(parts, turrets, racks, name);
        FILES.put(name, parts);
        if (!turrets.isEmpty() || !racks.isEmpty() || parts.stream().anyMatch(p -> anyMount(p.state()))) {
            HAND_BUILT.add(name);
        }
    }

    /**
     * A turret in a hand-built hull file (the user's, 2026-11-27): its {@link rafasconquest.content.TurretMarkerBlock} at
     * (x, y, z), the middle of its floor and the point it turns about; which way its guns point at rest; a main or an
     * autocannon turret; and its blocks' cells, every block joined to its marker at or above the marker's height.
     */
    public record Turret(int x, int y, int z, Direction facing, boolean auto, Set<Long> cells, Direction up) {
        /** Its guns' rest bearing from its ship's bow, as {@code bridge.AirTurrets} takes it (0 forward, pi aft, +x its left). */
        public double restYaw() {
            return Math.atan2(facing.getStepX(), facing.getStepZ());
        }

        /** How it stands on its hull, upright built ({@link #upright}); null for a deck turret. */
        @org.jetbrains.annotations.Nullable
        public org.joml.Quaterniond mounting() {
            return ShipHulls.mounting(up, facing);
        }
    }

    /**
     * The turn standing an upright turret, its guns at rest {@code facing}, out of its hull {@code up} (the user's,
     * 2026-11-29: Dorsal turrets hung under the hull, Sponson ones out of its side): about {@code facing}, so its guns' rest
     * bearing holds. Null for a deck turret (or one whose guns would point along its axis).
     */
    @org.jetbrains.annotations.Nullable
    public static org.joml.Quaterniond mounting(Direction up, Direction facing) {
        if (up == Direction.UP || up.getAxis() == facing.getAxis()) {
            return null;
        }
        return up == Direction.DOWN ? new org.joml.Quaterniond().rotationAxis(Math.PI, facing.getStepX(), facing.getStepY(), facing.getStepZ())
                : new org.joml.Quaterniond().rotationTo(0, 1, 0, up.getStepX(), up.getStepY(), up.getStepZ());
    }

    /** {@code d} turned by {@code q} (a quarter-turn's multiple). */
    public static Direction turn(org.joml.Quaterniondc q, Direction d) {
        org.joml.Vector3d v = q.transform(new org.joml.Vector3d(d.getStepX(), d.getStepY(), d.getStepZ()));
        return Direction.getNearest(v.x, v.y, v.z);
    }

    private static int[] turn(org.joml.Quaterniondc q, int x, int y, int z) {
        org.joml.Vector3d v = q.transform(new org.joml.Vector3d(x, y, z));
        return new int[]{(int) Math.round(v.x), (int) Math.round(v.y), (int) Math.round(v.z)};
    }

    /**
     * Block state {@code s} turned by {@code q}: its directions and axis, and a half (stair, slab, trapdoor) flipped when
     * it turns upside down. shortcut: a turn a property can't take keeps it (a slab or stair laid on its side, a sideways
     * Big Cannons mount), and fences and walls keep the joins they had; turn those by hand if a turret's look needs them.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState turn(BlockState s, org.joml.Quaterniondc q) {
        boolean flipped = turn(q, Direction.UP) == Direction.DOWN;
        for (net.minecraft.world.level.block.state.properties.Property<?> p : s.getProperties()) {
            if (p instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dp) {
                Direction d = turn(q, s.getValue(dp));
                if (dp.getPossibleValues().contains(d)) {
                    s = s.setValue(dp, d);
                }
            } else if (p.getValueClass() == Direction.Axis.class) {
                var ap = (net.minecraft.world.level.block.state.properties.Property) p;
                Direction.Axis a = turn(q, Direction.fromAxisAndDirection((Direction.Axis) s.getValue(ap), Direction.AxisDirection.POSITIVE)).getAxis();
                if (ap.getPossibleValues().contains(a)) {
                    s = (BlockState) s.setValue(ap, a);
                }
            } else if (flipped && p == net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF) {
                var half = s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF);
                s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF,
                        half == net.minecraft.world.level.block.state.properties.Half.TOP ? net.minecraft.world.level.block.state.properties.Half.BOTTOM
                                : net.minecraft.world.level.block.state.properties.Half.TOP);
            } else if (flipped && p == net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE) {
                var type = s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE);
                s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE,
                        type == net.minecraft.world.level.block.state.properties.SlabType.TOP ? net.minecraft.world.level.block.state.properties.SlabType.BOTTOM
                                : type == net.minecraft.world.level.block.state.properties.SlabType.BOTTOM ? net.minecraft.world.level.block.state.properties.SlabType.TOP : type);
            }
        }
        return s;
    }

    /** {@code parts} turned by {@code q} about the middle of block (x, y, z). */
    public static List<Part> turned(List<Part> parts, org.joml.Quaterniondc q, int x, int y, int z) {
        List<Part> out = new ArrayList<>();
        for (Part p : parts) {
            int[] at = turn(q, p.x() - x, p.y() - y, p.z() - z);
            out.add(new Part(x + at[0], y + at[1], z + at[2], turn(p.state(), q)));
        }
        return out;
    }

    /**
     * Turret {@code t}'s blocks ({@code group}, cut from its hull) stood upright about its marker and raised {@code lift}
     * blocks, its Dorsal or Sponson Cannon Mounts made Big Cannons' own, upright: so its body is built as a deck turret is,
     * and Big Cannons works in it, and only its body is turned onto the hull ({@code bridge.AirTurrets}). A deck turret's
     * are as they are.
     */
    public static List<Part> upright(Turret t, List<Part> group, int lift) {
        org.joml.Quaterniond q = t.mounting();
        if (q == null) {
            return group;
        }
        List<Part> out = new ArrayList<>();
        for (Part p : turned(group, q.conjugate(), t.x(), t.y(), t.z())) {
            BlockState s = p.state();
            if (s.getBlock() instanceof rafasconquest.content.DorsalMountBlock) {
                s = bigMount(s.getValue(rafasconquest.content.DorsalMountBlock.FACING), Direction.DOWN, s);
            } else if (s.getBlock() instanceof rafasconquest.content.SponsonMountBlock) {
                Direction gun = s.getValue(rafasconquest.content.SponsonMountBlock.GUN);
                s = bigMount(gun.getAxis().isHorizontal() ? gun : t.facing(), Direction.DOWN, s);
            }
            out.add(new Part(p.x(), p.y() + lift, p.z(), s));
        }
        return out;
    }

    /**
     * Each Dorsal or Sponson turret of {@code turrets} stood upright in {@code groups} (its blocks, in the same order:
     * {@link #upright}), raised clear over {@code hull} and every group, each over the last raised: they are built in the
     * world all at once, so none may share a block. The lift each was raised by (0 for a deck turret's, left as it is).
     */
    public static int[] uprightAll(List<Turret> turrets, List<List<Part>> groups, List<Part> hull) {
        int[] lifts = new int[turrets.size()];
        int top = hull.stream().mapToInt(Part::y).max().orElse(0);
        for (List<Part> g : groups) {
            top = Math.max(top, g.stream().mapToInt(Part::y).max().orElse(top));
        }
        for (int i = 0; i < turrets.size() && i < groups.size(); i++) {
            if (turrets.get(i).mounting() == null) {
                continue;
            }
            List<Part> stood = upright(turrets.get(i), groups.get(i), 0);
            lifts[i] = top + 3 - stood.stream().mapToInt(Part::y).min().orElse(0);
            List<Part> raised = upright(turrets.get(i), groups.get(i), lifts[i]);
            groups.set(i, raised);
            top = raised.stream().mapToInt(Part::y).max().orElse(top);
        }
        return lifts;
    }

    /**
     * A hull's own Dorsal Cannon Mounts (not in a turret) made Big Cannons' mounts hung upside down, as Big Cannons can.
     * A Sponson Cannon Mount out of a turret has no Big Cannons mount it can be: it stays a block, its gun unbuilt.
     */
    public static List<Part> realMounts(List<Part> parts) {
        List<Part> out = new ArrayList<>(parts.size());
        for (Part p : parts) {
            out.add(p.state().getBlock() instanceof rafasconquest.content.DorsalMountBlock
                    ? new Part(p.x(), p.y(), p.z(), bigMount(p.state().getValue(rafasconquest.content.DorsalMountBlock.FACING), Direction.UP, p.state())) : p);
        }
        return out;
    }

    /** Big Cannons' mount pointing {@code along}, standing ({@code vertical} DOWN) or hung (UP); {@code otherwise} without Big Cannons. */
    private static BlockState bigMount(Direction along, Direction vertical, BlockState otherwise) {
        BlockState m = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "cannon_mount")).defaultBlockState();
        var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        var updown = net.minecraft.world.level.block.state.properties.BlockStateProperties.VERTICAL_DIRECTION;
        return m.hasProperty(facing) && m.hasProperty(updown) ? m.setValue(facing, along).setValue(updown, vertical) : otherwise;
    }

    /** Hull files' turrets, by file name; and the files built armed by hand (turrets, racks or Big Cannons of their own). */
    private static final Map<String, List<Turret>> TURRETS = new ConcurrentHashMap<>();
    private static final Set<String> HAND_BUILT = ConcurrentHashMap.newKeySet();
    /** More blocks than any turret holds: a fill this big has run into the hull (no air gap round the turret). */
    static final int MOST_TURRET_BLOCKS = 6000;

    /** Each Turret Marker's turret in {@code parts} ({@link #fill}). */
    static List<Turret> turretsOf(List<Part> parts, String file) {
        Map<Long, Part> at = cells(parts);
        List<Turret> out = new ArrayList<>();
        for (Part marker : parts) {
            if (marker.state().getBlock() instanceof rafasconquest.content.TurretMarkerBlock) {
                boolean auto = marker.state().getValue(rafasconquest.content.TurretMarkerBlock.AUTO);
                Direction facing = marker.state().getValue(rafasconquest.content.TurretMarkerBlock.FACING);
                Direction up = marker.state().getValue(rafasconquest.content.TurretMarkerBlock.UP);
                if (up != Direction.UP && mounting(up, facing) == null) {
                    rafasconquest.RafasConquest.LOGGER.warn("Hull {}: the turret at {},{},{} stands out {} but its guns point along that: taken as a deck turret",
                            file, marker.x(), marker.y(), marker.z(), up);
                    up = Direction.UP;
                }
                String what = (up == Direction.DOWN ? "a dorsal " : up != Direction.UP ? "a sponson " : "a ") + (auto ? "autocannon turret" : "main turret");
                Set<Long> cells = fill(at, marker, file, what, false, up);
                if (cells != null) {
                    out.add(new Turret(marker.x(), marker.y(), marker.z(), facing, auto, cells, up));
                }
            }
        }
        return List.copyOf(out);
    }

    /**
     * Each Missile or Jet Marker's rack in {@code parts}. A jet is what its builder built (the user's, 2026-11-27: it keeps
     * its build, as a turret does), flood-filled with its corners ({@link #fill}); a missile's placeholder is the cells its
     * shape fills there ({@link #missileParts}), the real one built there at spawn.
     */
    static List<Rack> racksOf(List<Part> parts, String file) {
        Map<Long, Part> at = cells(parts);
        List<Rack> out = new ArrayList<>();
        for (Part marker : parts) {
            if (marker.state().getBlock() instanceof rafasconquest.content.RackMarkerBlock rack) {
                Rack where = new Rack(marker.x(), marker.y(), marker.z(),
                        marker.state().getValue(rafasconquest.content.RackMarkerBlock.FACING), rack.jet, Set.of());
                Set<Long> cells;
                if (rack.jet) {
                    cells = fill(at, marker, file, "a jet", true, Direction.UP);
                    if (cells == null) {
                        continue;
                    }
                } else {
                    cells = new HashSet<>();
                    for (Part p : missileParts(where)) {
                        long cell = net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z());
                        if (at.containsKey(cell)) {
                            cells.add(cell);
                        }
                    }
                }
                out.add(new Rack(where.x(), where.y(), where.z(), where.facing(), rack.jet, Set.copyOf(cells)));
            }
        }
        return List.copyOf(out);
    }

    private static Map<Long, Part> cells(List<Part> parts) {
        Map<Long, Part> at = new java.util.HashMap<>();
        parts.forEach(p -> at.put(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()), p));
        return at;
    }

    /** A block's six face neighbours, and all 26 (edges and corners too: a jet's tailplanes touch it only at corners). */
    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[][] AROUND = java.util.stream.IntStream.range(0, 27).filter(i -> i != 13)
            .mapToObj(i -> new int[]{i % 3 - 1, i / 3 % 3 - 1, i / 9 - 1}).toArray(int[][]::new);

    /**
     * The blocks a marker stands for (a turret, a jet): flood-filled from it (faces touching, or with {@code corners} edges
     * and corners too) through every block level with it or past it {@code up} (above it; under it for a Dorsal turret, out
     * past it for a Sponson one), so it is whatever its builder made it, of any size. One that runs into another marker, a
     * helm, or past {@link #MOST_TURRET_BLOCKS} (it touches the hull: it needs a block of air round it) stays part of the
     * hull: null, logged.
     */
    @org.jetbrains.annotations.Nullable
    private static Set<Long> fill(Map<Long, Part> at, Part marker, String file, String what, boolean corners, Direction up) {
        Set<Long> cells = new HashSet<>();
        java.util.ArrayDeque<Part> open = new java.util.ArrayDeque<>(List.of(marker));
        cells.add(net.minecraft.core.BlockPos.asLong(marker.x(), marker.y(), marker.z()));
        String fault = null;
        while (!open.isEmpty() && fault == null) {
            Part p = open.poll();
            for (int[] d : corners ? AROUND : FACES) {
                long cell = net.minecraft.core.BlockPos.asLong(p.x() + d[0], p.y() + d[1], p.z() + d[2]);
                Part next = at.get(cell);
                int past = (next == null ? 0 : (next.x() - marker.x()) * up.getStepX() + (next.y() - marker.y()) * up.getStepY()
                        + (next.z() - marker.z()) * up.getStepZ());
                if (next == null || past < 0 || !cells.add(cell)) {
                    continue;
                }
                var block = next.state().getBlock();
                if (block instanceof rafasconquest.content.TurretMarkerBlock || block instanceof rafasconquest.content.RackMarkerBlock) {
                    fault = "it touches the marker at " + next.x() + "," + next.y() + "," + next.z() + ": leave a block of air between";
                } else if (block instanceof HelmBlock) {
                    fault = "it touches the bridge (its helm): leave a block of air round it";
                } else if (cells.size() > MOST_TURRET_BLOCKS) {
                    fault = "it runs into the hull (leave a block of air round it)";
                }
                open.add(next);
            }
        }
        if (fault != null) {
            rafasconquest.RafasConquest.LOGGER.warn("Hull {}: {} at {},{},{} stays fixed: {}", file, what, marker.x(), marker.y(), marker.z(), fault);
            return null;
        }
        rafasconquest.RafasConquest.LOGGER.info("Hull {}: {} at {},{},{}, {} blocks", file, what, marker.x(), marker.y(), marker.z(), cells.size());
        return Set.copyOf(cells);
    }

    /** Weapons Consoles' order, in a hull file and its ship's plot alike (a plot is the file moved, not turned). */
    public static final java.util.Comparator<net.minecraft.core.Vec3i> CONSOLE_ORDER = java.util.Comparator
            .comparingInt(net.minecraft.core.Vec3i::getX).thenComparingInt(net.minecraft.core.Vec3i::getZ).thenComparingInt(net.minecraft.core.Vec3i::getY);
    /** How far from its Levitite helm a hull's Weapons Consoles go. */
    static final int BRIDGE = 10;

    /**
     * A Levitite hull file with turrets given a Weapons Console for each (the user's, 2026-12-02): its bridge's lecterns
     * (within {@link #BRIDGE} of its green helm) made consoles nearest the helm first; then, for turrets still without one,
     * a console on the nearest floor to the helm, a block of air from any other console and room behind it for its two
     * men, under a roof if the bridge has lecterns, else ahead of the helm if it can. Console i (in {@link #CONSOLE_ORDER})
     * works turret i. Others are left as they are.
     */
    static List<Part> consoles(List<Part> parts, List<Turret> turrets, List<Rack> racks, String file) {
        Part helm = parts.stream().filter(p -> p.state().is(rafasconquest.content.ConquestContent.LEVITITE_HELM.get())).findFirst().orElse(null);
        if (helm == null || turrets.isEmpty()) {
            return parts;
        }
        Map<Long, Part> at = cells(parts);
        Set<Long> busy = new java.util.HashSet<>();
        turrets.forEach(t -> busy.addAll(t.cells()));
        racks.forEach(r -> busy.addAll(r.cells()));
        Direction front = HelmBlock.front(helm.state());
        java.util.function.ToIntFunction<Part> away = p -> (p.x() - helm.x()) * (p.x() - helm.x()) + (p.y() - helm.y()) * (p.y() - helm.y()) + (p.z() - helm.z()) * (p.z() - helm.z());
        List<Part> placed = new ArrayList<>();
        Set<Long> held = new java.util.HashSet<>(); // the helmsman's spot and each console's crew spots
        held.add(net.minecraft.core.BlockPos.asLong(helm.x() - front.getStepX(), helm.y(), helm.z() - front.getStepZ()));
        List<Part> lecterns = parts.stream().filter(p -> p.state().is(Blocks.LECTERN) && !busy.contains(key(p)) && away.applyAsInt(p) <= BRIDGE * BRIDGE)
                .sorted(java.util.Comparator.comparingInt(away)).toList();
        for (Part l : lecterns.subList(0, Math.min(lecterns.size(), turrets.size()))) {
            // A lectern faces its reader; a console faces the way its crewman looks.
            placed.add(new Part(l.x(), l.y(), l.z(), console(l.state().getValue(net.minecraft.world.level.block.LecternBlock.FACING).getOpposite())));
        }
        placed.forEach(c -> crewSpots(c, held));
        if (placed.size() < turrets.size()) {
            List<Part> spots = new ArrayList<>();
            for (int dx = -BRIDGE; dx <= BRIDGE; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dz = -BRIDGE; dz <= BRIDGE; dz++) {
                        Part c = new Part(helm.x() + dx, helm.y() + dy, helm.z() + dz, console(front));
                        if (away.applyAsInt(c) <= BRIDGE * BRIDGE && standable(at, busy, c) && standable(at, busy, crew(c, false)) && standable(at, busy, crew(c, true))
                                && (lecterns.isEmpty() || roofed(at, c))) {
                            spots.add(c);
                        }
                    }
                }
            }
            // With no bridge, ahead of the helm first.
            java.util.Comparator<Part> order = java.util.Comparator.comparingInt(away);
            if (lecterns.isEmpty()) {
                order = java.util.Comparator.<Part>comparingInt(c -> (c.x() - helm.x()) * front.getStepX() + (c.z() - helm.z()) * front.getStepZ() > 0 ? 0 : 1).thenComparing(order);
            }
            spots.sort(order);
            for (Part c : spots) {
                if (placed.size() == turrets.size()) {
                    break;
                }
                boolean clear = !held.contains(key(c)) && !held.contains(key(crew(c, false))) && !held.contains(key(crew(c, true)))
                        && Math.max(Math.abs(c.x() - helm.x()), Math.abs(c.z() - helm.z())) >= 2
                        && placed.stream().allMatch(o -> Math.max(Math.abs(c.x() - o.x()), Math.abs(c.z() - o.z())) >= 2 || Math.abs(c.y() - o.y()) >= 2);
                if (clear) {
                    placed.add(c);
                    crewSpots(c, held);
                }
            }
        }
        if (placed.size() < turrets.size()) {
            rafasconquest.RafasConquest.LOGGER.warn("Hull {}: room near its helm for {} Weapons Consoles of {}; the rest of its turrets are crewed inside", file, placed.size(), turrets.size());
        }
        Map<Long, Part> swap = new java.util.HashMap<>();
        placed.forEach(c -> swap.put(key(c), c));
        List<Part> out = new ArrayList<>(parts.size() + placed.size());
        parts.forEach(p -> out.add(swap.getOrDefault(key(p), p))); // its lecterns made consoles, in its order
        placed.stream().filter(c -> !at.containsKey(key(c))).forEach(out::add);
        placed.sort((a, b) -> CONSOLE_ORDER.compare(new net.minecraft.core.Vec3i(a.x(), a.y(), a.z()), new net.minecraft.core.Vec3i(b.x(), b.y(), b.z())));
        CONSOLES.put(file, List.copyOf(placed));
        return List.copyOf(out);
    }

    /** Hull files' Weapons Consoles, by file name, in {@link #CONSOLE_ORDER}. */
    private static final Map<String, List<Part>> CONSOLES = new ConcurrentHashMap<>();

    /** Ship card {@code size}'s Weapons Consoles: the i-th works its i-th turret. */
    public static List<Part> consoles(SeaLanes.Size size) {
        return size.hull.isBlank() ? List.of() : CONSOLES.getOrDefault(size.hull, List.of());
    }

    private static BlockState console(Direction looks) {
        return rafasconquest.content.ConquestContent.WEAPONS_CONSOLE.get().defaultBlockState().setValue(rafasconquest.content.WeaponsConsoleBlock.FACING, looks);
    }

    /** Where console {@code c}'s gunner stands (behind it), or ({@code loader}) his loader, beside him clockwise, as BigGuns.console. */
    private static Part crew(Part c, boolean loader) {
        Direction looks = c.state().getValue(rafasconquest.content.WeaponsConsoleBlock.FACING);
        Direction side = loader ? looks.getClockWise() : looks;
        return new Part(c.x() - looks.getStepX() + (loader ? side.getStepX() : 0), c.y(), c.z() - looks.getStepZ() + (loader ? side.getStepZ() : 0), c.state());
    }

    private static void crewSpots(Part c, Set<Long> held) {
        held.add(key(c));
        held.add(key(crew(c, false)));
        held.add(key(crew(c, true)));
    }

    /** Whether a block and the one over it are air, on a floor of the hull's own (not a turret's or rack's). */
    private static boolean standable(Map<Long, Part> at, Set<Long> busy, Part p) {
        long below = net.minecraft.core.BlockPos.asLong(p.x(), p.y() - 1, p.z());
        Part floor = at.get(below);
        return !at.containsKey(key(p)) && !at.containsKey(net.minecraft.core.BlockPos.asLong(p.x(), p.y() + 1, p.z()))
                && floor != null && !busy.contains(below) && floor.state().isSolid();
    }

    /** Whether a hull block hangs over {@code p} within a few blocks: it is inside a room. */
    private static boolean roofed(Map<Long, Part> at, Part p) {
        for (int up = 2; up <= 5; up++) {
            if (at.containsKey(net.minecraft.core.BlockPos.asLong(p.x(), p.y() + up, p.z()))) {
                return true;
            }
        }
        return false;
    }

    private static long key(Part p) {
        return net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z());
    }

    /** Ship card {@code size}'s hand-built turrets (none for a made hull, or a file without Turret Markers). */
    public static List<Turret> turrets(SeaLanes.Size size) {
        return size.hull.isBlank() ? List.of() : TURRETS.getOrDefault(size.hull, List.of());
    }

    /**
     * Whether ship card {@code sizeId}'s hull file was armed by its builder (Turret, Missile or Jet Markers, or Big Cannons of
     * its own): its guns, turrets, missiles and jets are its own, so none are laid out for it ({@code AirGuns},
     * {@code MissileRacks}, {@code CarrierDeck}), nor refitted to its card's calibre.
     */
    public static boolean handBuilt(String sizeId) {
        SeaLanes.Size size = SeaLanes.Size.byId(sizeId);
        return size != null && !size.hull.isBlank() && HAND_BUILT.contains(size.hull);
    }

    /** Takes each set of {@code cells}' blocks out of {@code parts} (as they are now: cased, refitted); each set's blocks. */
    public static List<List<Part>> cut(List<Part> parts, List<Set<Long>> cells) {
        List<List<Part>> out = new ArrayList<>();
        for (Set<Long> c : cells) {
            List<Part> taken = new ArrayList<>();
            parts.removeIf(p -> c.contains(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())) && taken.add(p));
            out.add(taken);
        }
        return out;
    }

    /**
     * A rack's place in a hand-built hull file: its {@link rafasconquest.content.RackMarkerBlock} at (x, y, z), a Light
     * Missile standing on it or (a jet) a parked jet about it, its nose {@code facing}; its cells, cut away at spawn: a
     * missile's placeholder for the real one ({@link #missileParts}), a jet's own blocks for its body ({@link #body}).
     */
    public record Rack(int x, int y, int z, Direction facing, boolean jet, Set<Long> cells) {
        /** Its nose's bearing in its ship's frame, as a turret's rest bearing ({@link Turret#restYaw}). */
        public double nose() {
            return Math.atan2(facing.getStepX(), facing.getStepZ());
        }
    }

    private static final Map<String, List<Rack>> RACKS = new ConcurrentHashMap<>();
    /** A Light Missile's height, standing on its marker (bridge.MissileRacks). */
    public static final int MISSILE_HEIGHT = 3;

    /** Ship card {@code size}'s hand-placed missiles and parked jets (none for a made hull). */
    public static List<Rack> racks(SeaLanes.Size size) {
        return size.hull.isBlank() ? List.of() : RACKS.getOrDefault(size.hull, List.of());
    }

    /** A Light Missile's blocks on rack {@code r}: netherite, upright from its marker. */
    public static List<Part> missileParts(Rack r) {
        List<Part> out = new ArrayList<>();
        for (int y = 0; y < MISSILE_HEIGHT; y++) {
            out.add(new Part(r.x(), r.y() + y, r.z(), Blocks.NETHERITE_BLOCK.defaultBlockState()));
        }
        return out;
    }

    /**
     * A fighter facing {@code facing}, its bottom middle block (where a Jet item puts its marker) at (0, 0, 0): the lowest
     * of its blocks nearest its middle.
     */
    public static List<Part> jetParts(Direction facing, DyeColor sail, DyeColor stripe) {
        List<Part> one = FighterHull.of(sail, stripe);
        int low = one.stream().mapToInt(Part::y).min().orElse(0);
        Part anchor = one.stream().filter(p -> p.y() == low)
                .min(java.util.Comparator.comparingInt(p -> Math.abs(p.x()) + Math.abs(p.z()))).orElseThrow();
        return turned(one.stream().map(p -> new Part(p.x() - anchor.x(), p.y() - low, p.z() - anchor.z(), p.state())).toList(), facing);
    }

    /** The first {@code count} of {@code racks} that are jets (or missiles). */
    public static List<Rack> pick(List<Rack> racks, boolean jets, int count) {
        return racks.stream().filter(r -> r.jet() == jets).limit(count).toList();
    }

    /**
     * Rack {@code r}'s body's blocks: a missile's built new on its marker; a jet's own, as its builder built it, from {@code
     * cut} (each of {@code racks}' blocks as {@link #cut} took them, in order).
     */
    public static List<Part> body(Rack r, List<Rack> racks, List<List<Part>> cut) {
        return r.jet() ? cut.get(racks.indexOf(r)) : missileParts(r);
    }

    /**
     * A hand-built hull as drawn whole (a battle's craft, or far off): its missiles' placeholders swapped for them, and its
     * jets past the first {@code jets} (those parked) taken away. Nothing for any other hull.
     */
    public static void dressRacks(List<Part> parts, SeaLanes.Size size, int jets) {
        List<Rack> racks = racks(size);
        List<List<Part>> cut = cut(parts, racks.stream().map(Rack::cells).toList());
        pick(racks, false, Integer.MAX_VALUE).forEach(r -> parts.addAll(missileParts(r)));
        pick(racks, true, jets).forEach(r -> parts.addAll(body(r, racks, cut)));
    }

    /** {@code parts} moved so their middle across and along is (0, 0) and their lowest at y 0: a body built on its own. */
    public static List<Part> centred(List<Part> parts) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Part p : parts) {
            minX = Math.min(minX, p.x());
            maxX = Math.max(maxX, p.x());
            minY = Math.min(minY, p.y());
            minZ = Math.min(minZ, p.z());
            maxZ = Math.max(maxZ, p.z());
        }
        int dx = (minX + maxX) / 2, dy = minY, dz = (minZ + maxZ) / 2;
        return parts.stream().map(p -> new Part(p.x() - dx, p.y() - dy, p.z() - dz, p.state())).toList();
    }

    /**
     * {@code parts} built facing south (bow +z) turned to face {@code facing}, as {@link #read} turns a hull: each quarter
     * clockwise takes (x, z) to (-z, x), facing blocks turned with them.
     */
    public static List<Part> turned(List<Part> parts, Direction facing) {
        net.minecraft.world.level.block.Rotation turn = switch (facing) {
            case WEST -> net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
            case NORTH -> net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
            case EAST -> net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;
            default -> net.minecraft.world.level.block.Rotation.NONE;
        };
        List<Part> out = new ArrayList<>();
        for (Part p : parts) {
            int x = p.x(), z = p.z();
            for (int i = 0; i < turn.ordinal(); i++) {
                int was = x;
                x = -z;
                z = was;
            }
            out.add(new Part(x, p.y(), z, p.state().rotate(turn)));
        }
        return out;
    }

    /** A Big Cannons mount (a Big Cannon's or an autocannon's). */
    public static boolean mount(BlockState state) {
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return "createbigcannons".equals(key.getNamespace()) && key.getPath().equals("cannon_mount");
    }

    /** A Big Cannons mount, or a Dorsal or Sponson Cannon Mount standing for one in a hull file. */
    public static boolean anyMount(BlockState state) {
        return mount(state) || state.getBlock() instanceof rafasconquest.content.DorsalMountBlock
                || state.getBlock() instanceof rafasconquest.content.SponsonMountBlock;
    }

    /**
     * A structure's solid blocks, turned so its longer side runs along z. Its Character Markers aren't built: each is a
     * crew post (into {@code posts}), as many as the soldiers it is set for.
     */
    private static List<Part> read(CompoundTag tag, List<SeaLanes.Size.Post> posts) {
        List<BlockState> palette = new ArrayList<>();
        for (Tag t : tag.getList("palette", Tag.TAG_COMPOUND)) {
            palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) t));
        }
        ListTag size = tag.getList("size", Tag.TAG_INT);
        int sx = size.getInt(0);
        int sz = size.getInt(2);
        net.minecraft.world.level.block.Rotation turn = turn(tag, palette, sx, sz);
        List<Part> parts = new ArrayList<>();
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            BlockState state = palette.get(b.getInt("state"));
            if (state.isAir() || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.STRUCTURE_BLOCK)) {
                continue;
            }
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            int x = pos.getInt(0) - sx / 2;
            int z = pos.getInt(2) - sz / 2;
            // Quarter turns clockwise (not a mirror), (x, z) to (-z, x) each, so facing blocks turn with the hull.
            for (int i = 0; i < turn.ordinal(); i++) {
                int was = x;
                x = -z;
                z = was;
            }
            if (state.getBlock() instanceof MarkerBlock) {
                int count = b.contains("nbt") ? MarkerSpec.load(b.getCompound("nbt").getCompound("marker")).count() : 1;
                for (int i = 0; i < Math.max(1, count); i++) {
                    posts.add(new SeaLanes.Size.Post(x, pos.getInt(1), z, ""));
                }
                continue;
            }
            parts.add(new Part(x, pos.getInt(1), z, state.rotate(turn)));
        }
        return parts.isEmpty() ? made(SeaLanes.Size.MEDIUM, true) : List.copyOf(parts);
    }

    /**
     * How a hull file is turned to sail bow +z: so its Helm (red or the Levitite Age's green) faces the bow, the way its
     * builder set it (the user's, 2026-11-27); with no helm, a quarter turn if it is longer east to west than north to south.
     */
    static net.minecraft.world.level.block.Rotation turn(CompoundTag tag, List<BlockState> palette, int sx, int sz) {
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            BlockState state = palette.get(((CompoundTag) t).getInt("state"));
            if (state.getBlock() instanceof HelmBlock) {
                return switch (HelmBlock.front(state)) {
                    case EAST -> net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
                    case NORTH -> net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
                    case WEST -> net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;
                    default -> net.minecraft.world.level.block.Rotation.NONE;
                };
            }
        }
        return sx > sz ? net.minecraft.world.level.block.Rotation.CLOCKWISE_90 : net.minecraft.world.level.block.Rotation.NONE;
    }

    /** Parts as a structure file's tag, the keel at y 0, centred as {@link #read} centres them back. */
    static CompoundTag structure(List<Part> parts) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Part p : parts) {
            minX = Math.min(minX, p.x());
            minY = Math.min(minY, p.y());
            minZ = Math.min(minZ, p.z());
            maxX = Math.max(maxX, p.x());
            maxY = Math.max(maxY, p.y());
            maxZ = Math.max(maxZ, p.z());
        }
        // read() takes size / 2 off: keep the hull's middle there (its parts are centred on 0, odd beams and lengths).
        int sx = Math.max(maxX, -minX) * 2 + 1;
        int sz = Math.max(maxZ, -minZ) * 2 + 1;
        List<BlockState> palette = new ArrayList<>();
        ListTag blocks = new ListTag();
        for (Part p : parts) {
            int i = palette.indexOf(p.state());
            if (i < 0) {
                i = palette.size();
                palette.add(p.state());
            }
            CompoundTag b = new CompoundTag();
            b.put("pos", ints(p.x() + sx / 2, p.y() - minY, p.z() + sz / 2));
            b.putInt("state", i);
            blocks.add(b);
        }
        ListTag paletteTag = new ListTag();
        palette.forEach(s -> paletteTag.add(NbtUtils.writeBlockState(s)));
        CompoundTag tag = new CompoundTag();
        tag.put("size", ints(sx, maxY - minY + 1, sz));
        tag.put("palette", paletteTag);
        tag.put("blocks", blocks);
        tag.put("entities", new ListTag());
        tag.putInt("DataVersion", net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        return tag;
    }

    private static ListTag ints(int... values) {
        ListTag list = new ListTag();
        for (int v : values) {
            list.add(IntTag.valueOf(v));
        }
        return list;
    }

    /**
     * A battle ship's hull: its card's hull, its sails in its side's flag: {@code sail}'s dye with a band of {@code stripe}'s
     * across each sheet's middle row (a column's own run of sail blocks, so stacked sails and mast flags each get one). Each kind is built once and the same list handed out after, so the client can keep its shape by the list.
     */
    public static List<Part> battle(SeaLanes.Size size, DyeColor sail, DyeColor stripe) {
        return BATTLE.computeIfAbsent(new BattleKind(size, sail, stripe), k -> buildBattle(k.size(), k.sail(), k.stripe()));
    }

    private record BattleKind(SeaLanes.Size size, DyeColor sail, DyeColor stripe) {
    }

    private static final Map<BattleKind, List<Part>> BATTLE = new ConcurrentHashMap<>();

    private static List<Part> buildBattle(SeaLanes.Size size, DyeColor sail, DyeColor stripe) {
        List<Part> hull = hull(size, false);
        Set<Long> sails = new HashSet<>();
        for (Part p : hull) {
            if (p.state().getBlock() instanceof SailBlock) {
                sails.add(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()));
            }
        }
        List<Part> parts = new ArrayList<>();
        for (Part p : hull) {
            if (!(p.state().getBlock() instanceof SailBlock && p.state().hasProperty(SailBlock.COLOR))) {
                parts.add(p);
                continue;
            }
            int low = p.y();
            int high = p.y();
            while (sails.contains(net.minecraft.core.BlockPos.asLong(p.x(), low - 1, p.z()))) {
                low--;
            }
            while (sails.contains(net.minecraft.core.BlockPos.asLong(p.x(), high + 1, p.z()))) {
                high++;
            }
            parts.add(new Part(p.x(), p.y(), p.z(), p.state().setValue(SailBlock.COLOR, p.y() == (low + high) / 2 ? stripe : sail)));
        }
        return List.copyOf(parts);
    }

    /**
     * A warship made a gunship: over its full-beam middle, every third plank of the deck rail down both sides a Medium
     * Cannon facing out, and a Character Marker
     * inboard of each for its gunner. The card's {@code gun_block} names the gun block (a Medium Cannon).
     */
    private static List<Part> gunned(List<Part> rowed, SeaLanes.Size size) {
        int beam = size.width / 2;
        int half = size.length / 2;
        BlockState gun = gunBlock(size);
        Set<Long> guns = new java.util.LinkedHashSet<>(); // in order, so the file and its posts come out the same each time
        Integer first = null;
        for (int z = -half; z <= half; z++) {
            // plain()'s beam at z: full only over the middle.
            if (Math.min(beam, (half - Math.abs(z)) * 2 * beam / Math.max(1, half / 2)) < beam) {
                continue;
            }
            first = first == null ? z : first;
            if ((z - first) % 3 == 0) { // two rail planks between guns: cover for their gunners
                guns.add(net.minecraft.core.BlockPos.asLong(-beam, DECK + 1, z));
                guns.add(net.minecraft.core.BlockPos.asLong(beam, DECK + 1, z));
            }
        }
        List<Part> parts = new ArrayList<>();
        for (Part p : rowed) {
            if (!guns.contains(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()))) {
                parts.add(p);
            }
        }
        for (long g : guns) {
            int x = net.minecraft.core.BlockPos.getX(g);
            int z = net.minecraft.core.BlockPos.getZ(g);
            parts.add(new Part(x, DECK + 1, z, gun
                    .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, x < 0 ? Direction.WEST : Direction.EAST)));
            parts.add(new Part(x - Integer.signum(x), DECK + 1, z, ConquestContent.MARKER.get().defaultBlockState()));
        }
        return List.copyOf(parts);
    }

    /** The card's {@code gun_block}, if it names a gun block; else the Medium Cannon. */
    private static BlockState gunBlock(SeaLanes.Size size) {
        net.minecraft.world.level.block.Block named = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .get(net.minecraft.resources.ResourceLocation.tryParse(size.gunBlock));
        return (gunOf(named.defaultBlockState()) != null ? named : ConquestContent.MEDIUM_CANNON.get()).defaultBlockState();
    }

    /**
     * The Man O' War, a three-decker: a dark hull, a pale band along each gun row, a rounded bow and a square stern, its
     * bottom curving up to both, cabin windows along the quarterdeck's sides;
     * two closed gun decks under its open weather deck ({@code size.deck}), each deck a row of guns down both sides over
     * the middle at gunned()'s spacing, a gunner's Character Marker inboard of each. A forecastle, a raised
     * quarterdeck with the Helm, a bowsprit, and three masts (the main four blocks taller than the fore and mizzen), each
     * with three sails under yards and a medium flag at its head, held on the mast's aft side and flying astern.
     */
    private static List<Part> manOWar(SeaLanes.Size size, int sideGuns) {
        BlockState keel = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState side = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        BlockState band = Blocks.BIRCH_PLANKS.defaultBlockState();
        BlockState floor = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState mast = Blocks.SPRUCE_LOG.defaultBlockState();
        BlockState yard = mast.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X);
        BlockState sprit = mast.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z);
        BlockState sail = ConquestContent.SAIL.get().defaultBlockState().setValue(SailBlock.FACING, Direction.SOUTH);
        BlockState flag = ConquestContent.FLAGS.get(1).get().defaultBlockState() // medium_flag
                .setValue(rafasconquest.content.FlagBlock.FACING, Direction.NORTH);
        BlockState gun = gunBlock(size);
        BlockState marker = ConquestContent.MARKER.get().defaultBlockState();
        BlockState window = Blocks.GLASS_PANE.defaultBlockState();
        int beam = size.width / 2;
        int half = size.length / 2;
        int top = size.deck;
        int gap = top / 3; // the bigger rates' decks stand further apart
        int[] decks = {top - 2 * gap, top - gap, top}; // the lower and upper gun decks, then the weather deck
        // Each deck a row of a third of the side's guns, rounded up, the weather deck's foremost left out for the rest:
        // 15/15/15 the Man O' War, 17/17/16 the 3rd Rate, 20s the 2nd, 24/24/22 the 1st, 27/27/26 the Flagship.
        int row = (sideGuns + 2) / 3;
        int topRow = sideGuns - 2 * row;
        int firstGun = -(3 * (row - 1)) / 2; // the rows centred, two planks between guns as gunned()'s
        int grow = beam - 8; // masts and sails grow with the beam over the Man O' War's
        Map<Long, Part> at = new java.util.LinkedHashMap<>(); // a later block replaces an earlier one in its spot
        for (int z = -half; z <= half; z++) {
            int end = half - Math.abs(z);
            // From above: a rounded bow and a square stern with rounded corners (BOW_BEAM, STERN_BEAM).
            int[] plan = z > 0 ? BOW_BEAM : STERN_BEAM;
            // past the plan, a block wider each step to the full beam (the Man O' War's reaches it at once)
            int w = Math.min(beam, end < plan.length ? plan[end] : plan[plan.length - 1] + end - plan.length + 1);
            boolean forecastle = z > 0 && end <= 9;
            boolean quarterdeck = z < 0 && end <= 10; // both clear of the middle, where the guns are
            int rail = top + 1 + (forecastle ? 3 : quarterdeck ? 4 : 0);
            // The bottom curves up to bow and stern (BOW, STERN: its height by blocks from the end).
            int[] curve = z > 0 ? BOW : STERN;
            int bottom = end < curve.length ? curve[end] : 0;
            for (int x = -w; x <= w; x++) {
                put(at, x, bottom, z, keel);
                for (int d : decks) {
                    if (d > bottom) {
                        put(at, x, d, z, floor);
                    }
                }
                if (rail > top + 1) {
                    put(at, x, rail - 1, z, floor);
                }
                if (Math.abs(x) == w || end == 0) {
                    for (int y = bottom + 1; y <= rail; y++) {
                        put(at, x, y, z, y == decks[0] + 1 || y == decks[1] + 1 || y == decks[2] + 1 ? band : side);
                    }
                }
                if (quarterdeck && Math.abs(x) == w && w > 1 && z % 2 == 0) {
                    put(at, x, top + 2, z, window); // the captain's cabin's windows, under the quarterdeck
                }
            }
            int gunAt = z - firstGun;
            if (gunAt >= 0 && gunAt % 3 == 0 && gunAt / 3 < row) {
                for (int d : decks) {
                    if (d == top && gunAt / 3 >= topRow) {
                        continue;
                    }
                    put(at, -beam, d + 1, z, gun.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.WEST));
                    put(at, beam, d + 1, z, gun.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.EAST));
                    put(at, -beam + 1, d + 1, z, marker);
                    put(at, beam - 1, d + 1, z, marker);
                }
            }
        }
        // Fore, main, mizzen: where each stands, then its course's, topsail's and topgallant's heights.
        // On a bigger rate each mast stands further out and every sail is taller, the topgallant by half as much.
        int out = (half * 3 + 2) / 5; // the Man O' War's 20
        int[][] masts = {{out, 5 + grow, 5 + grow, 3 + grow / 2}, {0, 7 + grow, 7 + grow, 3 + grow / 2},
                {-out, 5 + grow, 5 + grow, 3 + grow / 2}};
        for (int[] m : masts) {
            int z = m[0];
            int y = top + 5; // the course's foot, clear of the crews on deck
            for (int i = 0; i < 3; i++) {
                int w = beam - 2 * i;
                for (int x = -w; x <= w; x++) {
                    for (int r = 0; r < m[i + 1]; r++) {
                        put(at, x, y + r, z + 1, sail); // hung before the mast, as plain()'s
                    }
                    put(at, x, y + m[i + 1], z + 1, yard); // and parts it from the sail above: three sheets, not one
                }
                y += m[i + 1] + 1;
            }
            for (int h = 1; h <= y; h++) {
                put(at, 0, h, z, mast);
            }
            put(at, 0, y, z - 1, flag);
        }
        for (int z = half; z <= half + 5 + grow; z++) {
            put(at, 0, top + 3 + (z - half) / 3, z, sprit);
        }
        put(at, 0, top + 5, -half + 2, ConquestContent.HELM.get().defaultBlockState().setValue(HelmBlock.FACING, Direction.SOUTH));
        return List.copyOf(at.values());
    }

    /** The Man O' War's bottom above its keel line, by blocks back from the stem: aft to fore, run 2 up 1, run 2 up 1, run 1 up 1, run 1 up 1, run 1 up 2. */
    private static final int[] BOW = {7, 5, 4, 3, 2, 2, 1, 1};
    /** The same by blocks forward from the stern: fore to aft, run 1 up 2, run 1 up 2, run 1 up 1, run 1 up 1, run 2 up 1. */
    private static final int[] STERN = {7, 6, 6, 5, 4, 2};
    /** Its half-beam by blocks back from the stem, and by blocks forward from the stern; full past these. */
    private static final int[] BOW_BEAM = {1, 3, 4, 5, 6, 6, 7, 7, 7, 7};
    private static final int[] STERN_BEAM = {5, 6, 7, 7, 7, 7};
    /** The made three-deckers and their guns a side; their lengths (the cards') keep the gun rows 12+ blocks from either end, clear of forecastle and quarterdeck. */
    private static final Map<SeaLanes.Size, Integer> SIDE_GUNS = Map.of(SeaLanes.Size.MAN_O_WAR, 45, SeaLanes.Size.THIRD_RATE, 50,
            SeaLanes.Size.SECOND_RATE, 60, SeaLanes.Size.FIRST_RATE, 70, SeaLanes.Size.GRAND_FLAGSHIP, 80);

    private static void put(Map<Long, Part> at, int x, int y, int z, BlockState state) {
        at.put(net.minecraft.core.BlockPos.asLong(x, y, z), new Part(x, y, z, state));
    }

    /**
     * A plain hull made a warship: a Helm at the back middle of its deck facing the bow, and oars along both flat sides,
     * every other side plank of the row above the keel, right oars on the right (-x, the bow being +z), left on the left.
     */
    private static List<Part> rowed(List<Part> plain, int length, int width) {
        int beam = width / 2;
        BlockState left = ConquestContent.OAR_LEFT.get().defaultBlockState().setValue(OarBlock.FACING, Direction.SOUTH);
        BlockState right = ConquestContent.OAR_RIGHT.get().defaultBlockState().setValue(OarBlock.FACING, Direction.SOUTH);
        List<Part> parts = new ArrayList<>();
        for (Part p : plain) {
            boolean oar = p.y() == 1 && Math.abs(p.x()) == beam && p.z() % 2 == 0 && p.state().is(Blocks.SPRUCE_PLANKS);
            parts.add(oar ? new Part(p.x(), p.y(), p.z(), p.x() < 0 ? right : left) : p);
        }
        // plain()'s stern row is only the rail; one in, the deck's middle block is open between the rails.
        parts.add(new Part(0, DECK + 1, -(length / 2) + 1,
                ConquestContent.HELM.get().defaultBlockState().setValue(HelmBlock.FACING, Direction.SOUTH)));
        return List.copyOf(parts);
    }

    /**
     * A plain flat-topped boat, six blocks tall: a keel, planked sides up to a flat deck narrowing to bow and stern, a rail one block high round the
     * deck's edge, and one mast with a sail stepped at row {@code mastZ} (0 amidships, a galley's; near the stern, a merchant's).
     */
    private static List<Part> plain(int length, int width, int mastZ) {
        BlockState keel = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState deck = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState mast = Blocks.SPRUCE_LOG.defaultBlockState();
        BlockState sail = ConquestContent.SAIL.get().defaultBlockState().setValue(SailBlock.FACING, Direction.SOUTH); // the bow is +z
        List<Part> parts = new ArrayList<>();
        int half = length / 2;
        for (int z = -half; z <= half; z++) {
            // The beam narrows over the last quarter at each end.
            int end = half - Math.abs(z);
            int w = Math.min(width / 2, end * 2 * (width / 2) / Math.max(1, half / 2));
            for (int x = -w; x <= w; x++) {
                parts.add(new Part(x, 0, z, keel));
                parts.add(new Part(x, DECK, z, deck));
                if (Math.abs(x) == w || end == 0) {
                    for (int y = 1; y < DECK; y++) {
                        parts.add(new Part(x, y, z, keel)); // the hull's planked side, keel to deck
                    }
                    parts.add(new Part(x, DECK + 1, z, keel));
                }
            }
        }
        int top = DECK + 2 + length / 2;
        for (int y = DECK + 1; y <= top; y++) {
            parts.add(new Part(0, y, mastZ, mast));
        }
        int sailHalf = width / 2 + 1;
        for (int y = DECK + 4; y < top; y++) {
            for (int x = -sailHalf; x <= sailHalf; x++) {
                parts.add(new Part(x, y, mastZ + 1, sail)); // hung before the mast, so it is one sheet
            }
        }
        return List.copyOf(parts);
    }
}
