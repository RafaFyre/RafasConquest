package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.Nullable;
import rafasconquest.battle.FormationSnapshot;
import rafasconquest.bridge.Sea;
import rafasconquest.core.Swell;
import rafasconquest.client.map.ClientMapCache;
import rafasconquest.core.SeaLanes;
import rafasconquest.map.BaseMap;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The ships the client draws, beyond the real ones: the sea lanes', and a battle's (one under each formation afloat).
 * Going away from the camera, each is first the real Sable ship the server sails, then a level of detail, then a sprite:
 * <ul>
 * <li>near, the real ship, drawn by Sable;</li>
 * <li>from {@link #REAL_WITHIN} (or wherever the client has no real ship), out to {@link #SPRITE_PAST}, its 3D level of
 * detail: a box for each block, laid over the world every frame like a soldier's figure, right where the real ship is
 * and turned as it is;</li>
 * <li>past that, a flat sprite.</li>
 * </ul>
 * Both are drawn by {@link DistantArmyRenderer#renderShips}, instanced like the soldiers.
 */
final class DistantShips {
    static final double SPRITE_PAST = 2000;
    /**
     * The Medium Band (the user's, 2026-11-28): a battle's ships are drawn as their sprites out to this (blocks, across)
     * from the camera; past it they are only numbers, not drawn.
     */
    static double band() { return rafasconquest.MediumBand.mine(); }
    /** A real ship this close to where a ship should be, centre to centre, is that ship. */
    private static final double OWN_SHIP = 16;
    /** Within this many blocks (flat) a ship the client has is always the real Sable ship, drawn in full. */
    static final double REAL_WITHIN = 900;
    /** Whether battle ships have been drawn yet this session (logged once, so a test can tell they are). */
    private static boolean announced;

    private DistantShips() {
    }

    /**
     * A ship to draw: the middle of its hull, its heading (a turn about the up axis taking +z to its bow), its size, and
     * whether the client has the real ship there (and so where it really is). A sea lane's ship has its {@code lane}; a
     * battle's, its formation's {@code battle} ship. It floats as the real one does: its deck rising {@code fore} a block
     * toward the bow and {@code port} toward its left, its waterline {@code lift} off the still sea. Its left and right
     * oars row {@code rowLeft} and {@code rowRight} ({@link OarFigures.Rowing}). It was {@code want}ed where its lane or
     * formation has it, which for a real ship is behind where it really is.
     */
    record Far(double x, double z, double yaw, SeaLanes.Size size, boolean real, @Nullable SeaLanes.Ship lane,
               @Nullable FormationSnapshot.Ship battle, double fore, double port, double lift, float rowLeft, float rowRight,
               @Nullable Want want, @Nullable FarBodies.Body body) {
        boolean warship() {
            return lane == null || lane.warship();
        }

        /** Where its keel lies on a still sea, or an air battle's airship's keel in the air. */
        double keelY() {
            return body != null ? body.pose()[5] : want != null && want.airship() ? want.air() : keel();
        }

        /** Its hull's blocks, in its own frame, as the real one is built; a battle's ship cratered to its damage stage. */
        List<ShipHulls.Part> parts() {
            return damaged(whole()).parts();
        }

        private List<ShipHulls.Part> whole() {
            return body != null ? body.hull().parts() : want != null && want.airship() ? airship(size, battle).hull() : lane != null ? laneHull(lane)
                    : ShipHulls.battle(size,DyeColor.byId(battle.sail()), DyeColor.byId(battle.stripe()));
        }

        /** Its hull as its far sprite shows it: an airship's with its deck guns and turrets in place. */
        List<ShipHulls.Part> sprite() {
            return body == null && want != null && want.airship() ? damaged(airship(size, battle).whole()).parts() : parts();
        }

        /** Its damage stage, 0 whole (and for any ship not a battle's). */
        int damage() {
            return battle == null ? 0 : battle.damage();
        }

        /** Its hull's craters, biggest first (Craters.Baked): where it burns. None while whole. */
        List<double[]> craters() {
            return damage() <= 0 ? List.of() : damaged(whole()).craters();
        }

        private rafasconquest.battle.Craters.Baked<ShipHulls.Part> damaged(List<ShipHulls.Part> whole) {
            return cratered(whole, damage());
        }

        /** Its lean toward its holes ({port, fore}, Craters.lean), added to its swell's. */
        private double[] lean() {
            return rafasconquest.battle.Craters.lean(craters(), damage());
        }

        /** An airship's deck guns, drawn apart from its hull to turn to their aim ({@link OarFigures#farGuns}); none for any other ship. */
        List<Gun> guns() {
            return want != null && want.airship() ? airship(size, battle).guns() : List.of();
        }

        /**
         * Whether Sable's real ship shows for itself, {@code distance} blocks from the camera ({@code flat} of them across):
         * the client has it, within {@link #REAL_WITHIN}, and all of it nearer than the game's far plane. Sable draws with
         * the game's projection, which clips at 4x the render distance (768 blocks at 12 chunks): past that the real ship
         * was cut away and, still "real", got no copy either, so nothing showed till 900 blocks.
         */
        boolean shownReal(double flat, double distance) {
            return real && flat < REAL_WITHIN
                    && distance + length() / 2.0 < Minecraft.getInstance().gameRenderer.getDepthFar();
        }

        /** Its length, bow to stern: its card's, or a fed body's own (along its z). */
        int length() {
            return body != null ? body.hull().length() : size.length;
        }

        /** How far its deck at world (x, z) stands off where it would on a still sea: its lift, and its pitch and roll there. */
        double deckLift(double x, double z) {
            double dx = x - this.x;
            double dz = z - this.z;
            double sin = Math.sin(yaw);
            double cos = Math.cos(yaw);
            // Into its own frame (as OarFigures shears the hull): +z to the bow, +x to port.
            double[] lean = lean();
            return lift + (dx * sin + dz * cos) * (fore + lean[1]) + (dx * cos - dz * sin) * (port + lean[0]);
        }

        /**
         * Its deck's tilt, in the world's frame: the least turn taking up to its deck's normal, so it leans and pitches as
         * the real one does (its masts, balloons and turrets with it), not sheared level-sided. Its deck is that of
         * {@link #deckLift}: in its own frame it rises {@code fore} along +z and {@code port} along +x.
         */
        org.joml.Quaterniond tilt() {
            double[] lean = lean();
            org.joml.Vector3d n = new org.joml.Vector3d(-(port + lean[0]), 1, -(fore + lean[1])).rotateY(yaw);
            return new org.joml.Quaterniond().rotationTo(0, 1, 0, n.x, n.y, n.z);
        }

        /** Its whole turn as drawn: to its heading (+z to its bow), then tilted ({@link #tilt}). */
        org.joml.Quaterniond turn() {
            return tilt().mul(new org.joml.Quaterniond().rotationY(yaw));
        }

        /**
         * A figure laid out about where this ship was wanted (its formation, which the client has a second or two late:
         * {@link DistantArmies}), moved and turned with the ship onto where it is drawn now, and lifted as its deck lies there.
         */
        FigureMotion.Placed carry(FigureMotion.Placed p) {
            double turn = yaw - want.yaw();
            double sin = Math.sin(turn);
            double cos = Math.cos(turn);
            double dx = p.x() - want.x();
            double dz = p.z() - want.z();
            // Turned as Quaterniond.rotationY turns, +z toward +x.
            double x = this.x + dx * cos + dz * sin;
            double z = this.z - dx * sin + dz * cos;
            return new FigureMotion.Placed(x, p.y() + deckLift(x, z), z, p.fx() * cos + p.fz() * sin, p.fz() * cos - p.fx() * sin,
                    p.leader(), false, p.swing(), p.amount());
        }
    }

    /**
     * Carries the figures of each block afloat on the ship drawn under them ({@link Far#carry}), so they sail, heave,
     * pitch and roll with it rather than trailing it by the formation's lag. Real soldiers already stand on the real deck.
     */
    static void rideDecks(List<FormationSnapshot> formations, List<List<FigureMotion.Placed>> figures, List<Far> ships) {
        for (int f = 0; f < formations.size(); f++) {
            FormationSnapshot formation = formations.get(f);
            Far ship = formation.afloat() ? shipUnder(formation, ships) : null;
            if (ship == null) {
                continue;
            }
            List<FigureMotion.Placed> list = figures.get(f);
            for (int i = 0; i < list.size(); i++) {
                FigureMotion.Placed p = list.get(i);
                if (!p.real()) {
                    list.set(i, ship.carry(p));
                }
            }
        }
    }

    /**
     * The battle ship a formation afloat is aboard: the one of the Sable ship the server named, else (none named) the
     * one whose deck it is on, both where the formations have them, which the real ship may be well ahead of: the
     * nearest within half its length (and a block); null if none.
     */
    @Nullable
    private static Far shipUnder(FormationSnapshot formation, List<Far> ships) {
        UUID sub = formation.ship().sub();
        for (Far s : ships) {
            if (sub != null && s.battle() != null && sub.equals(s.battle().sub())) {
                return s;
            }
        }
        double x = formation.x();
        double z = formation.z();
        Far best = null;
        double nearest = Double.MAX_VALUE;
        for (Far s : ships) {
            if (s.battle() == null) {
                continue;
            }
            double d = Math.hypot(s.want().x() - x, s.want().z() - z);
            if (d < nearest && d <= s.size().length / 2.0 + 1) {
                best = s;
                nearest = d;
            }
        }
        return best;
    }

    /**
     * A sea-lane ship's hull, kept a while: finding it looks through the style folder on disk, too slow to do for every
     * ship every frame. Forgotten every {@link #HULLS_KEPT_MILLIS}, so an edited ship file still shows. Client thread only.
     */
    private static final Map<String, List<ShipHulls.Part>> LANE_HULLS = new HashMap<>();
    private static final long HULLS_KEPT_MILLIS = 10_000;
    private static long hullsSince;

    private static List<ShipHulls.Part> laneHull(SeaLanes.Ship ship) {
        long now = net.minecraft.Util.getMillis();
        if (now - hullsSince > HULLS_KEPT_MILLIS) {
            hullsSince = now;
            LANE_HULLS.clear();
        }
        return LANE_HULLS.computeIfAbsent(ship.id(), id -> ShipHulls.of(ship));
    }

    /** The sea lanes' ships, where the lanes have them now. */
    static List<SeaLanes.Ship> lanes(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        BaseMap map = ClientMapCache.map();
        if (map == null || mc.level == null) {
            return List.of();
        }
        return SeaLanes.at(map.roads().shipping(), mc.level.getGameTime() + partialTick);
    }

    /** Every ship to draw beyond the real ones, each matched to the real one the client has there, if any. */
    static List<Far> all(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return List.of();
        }
        Map<UUID, double[]> real = SableSeen.ships(mc.level, partialTick);
        List<Want> wants = new ArrayList<>();
        for (SeaLanes.Ship s : lanes(partialTick)) {
            wants.add(new Want(s.id(), s.x(), s.z(), s.yaw(), s.size(), s, null, Double.NaN));
        }
        for (FormationSnapshot f : DistantArmies.now()) {
            if (f.ship() != null && f.ship().hull() >= 0) { // one hull to a ship, drawn by the block sailing it
                SeaLanes.Size size = SeaLanes.Size.get(f.ship().hull());
                // An airship's keel: its formation stands on its deck (snapshot y = the battle's line + deck), a block over the keel line.
                double air = rafasconquest.battle.AirCard.byId(size.id) != null ? f.y() - size.deck - 1 : Double.NaN;
                wants.add(new Want(f.id(), f.x(), f.z(), Math.atan2(f.facingX(), f.facingZ()), size, null, f.ship(), air));
            }
        }
        double[][] owns = match(wants, real);
        double ticks = mc.level.getGameTime() + partialTick;
        for (int i = 0; i < wants.size(); i++) {
            Want w = wants.get(i);
            double[] d = owns[i] == null && w.airship() ? dodge(w, ticks) : null; // a real one dodges for itself
            if (d != null) {
                wants.set(i, new Want(w.key, w.x + d[0], w.z + d[2], w.yaw, w.size, w.lane, w.battle, w.air + d[1]));
            }
        }
        List<Far> ships = new ArrayList<>();
        RIDES.values().forEach(r -> r.seen = false);
        net.minecraft.world.phys.Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        int battle = 0;
        int battleReal = 0;
        for (int i = 0; i < wants.size(); i++) {
            Want w = wants.get(i);
            Far ship = far(owns[i], eye, w);
            ships.add(ship);
            if (w.battle != null) {
                battle++;
                battleReal += ship.real() ? 1 : 0;
            }
        }
        RIDES.values().removeIf(r -> !r.seen);
        // Every other Sable body (a player's own build, of any shape), as the server feeds it ({@link FarBodies}).
        for (FarBodies.Body b : FarBodies.now(real)) {
            double[] p = b.pose();
            ships.add(new Far(p[0], p[1], p[2], null, b.real(), null, null, p[3], p[4], 0, 0, 0, null, b));
        }
        if (!announced && battle > 0) {
            announced = true;
            rafasconquest.RafasConquest.LOGGER.info("Drawing a battle's {} ships beyond the real ones ({} of them real on this client, {} Sable ships in all)",
                    battle, battleReal, real.size());
        }
        return ships;
    }

    /**
     * A far volley dancer's dodge, {x, y, z} off its place (the user's, 2026-11-27: far Lightnings weave too, and the far
     * shells, aimed where it was, go past): as a real one jinks (BattleShips.steerAir), across the line to its nearest
     * foe at up to 0.7 of its battle pace, the side changed every 1.5 s, and up and down out of step. Null for a pacer,
     * one not fighting, or one with no foe in sight. shortcut: it weaves the whole fight, as the client doesn't know when
     * its guns reload; the battle's numbers still count the far shells' hits.
     */
    @Nullable
    private static double[] dodge(Want w, double ticks) {
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(w.size.id);
        if (w.battle == null || !(w.key instanceof Integer id) || card == null || !card.levitite()
                || rafasconquest.battle.Temperament.of(card, w.battle.sub()) != rafasconquest.battle.Temperament.VOLLEY_DANCER) {
            return null;
        }
        FormationSnapshot me = DistantArmies.at(id), foe = nearestFoe(id);
        if (me == null || foe == null || !me.fighting()) {
            return null;
        }
        double dx = foe.x() - me.x(), dz = foe.z() - me.z(), d = Math.max(1e-6, Math.hypot(dx, dz));
        // As the server's numbers dodge it (FieldBattle): by formation id, so far shells miss where they are seen to.
        double[] off = rafasconquest.battle.Temperament.dodge(ticks, id, rafasconquest.battle.FieldBattle.SHIP_SPEED * w.size.speed, card);
        return new double[]{-dz / d * off[0], off[1], dx / d * off[0]};
    }

    /**
     * The nearest ship of another side to formation {@code id}, or null. shortcut: sides told by their colour ({@code rgb}),
     * as the server sends no side; two sides in one colour would see none of each other.
     */
    @Nullable
    static FormationSnapshot nearestFoe(int id) {
        FormationSnapshot me = DistantArmies.at(id);
        if (me == null) {
            return null;
        }
        FormationSnapshot best = null;
        double nearest = Double.MAX_VALUE;
        for (FormationSnapshot f : DistantArmies.now()) {
            double d = Math.hypot(f.x() - me.x(), f.z() - me.z());
            if (f.ship() != null && f.rgb() != me.rgb() && d < nearest) {
                nearest = d;
                best = f;
            }
        }
        return best;
    }

    /**
     * A ship that should be at (x, z): where the client's real one is and lying as it lies, if it has one there; else
     * where it should be, riding the swell as the server rides the real ones ({@link Swell.Ride}). {@code key} names it
     * from frame to frame (a lane ship's id, a battle formation's). {@code air}: an air battle's airship's keel height,
     * flown level there; NaN for a ship on the sea.
     */
    record Want(Object key, double x, double z, double yaw, SeaLanes.Size size, @Nullable SeaLanes.Ship lane,
                        @Nullable FormationSnapshot.Ship battle, double air) {
        boolean airship() {
            return !Double.isNaN(air) && battle != null;
        }
    }

    /** An air battle's airships' blocks, by kind, sail, stripe and style: as the server builds them (BattleShips.buildAirship). Client thread only. */
    private static final Map<OutfitKey, Outfit> AIRSHIPS = new HashMap<>();

    /** An outfit's look-up: a record, not a joined string, as it is looked up for every far airship several times a frame. */
    private record OutfitKey(String size, int sail, int stripe, boolean riding, int parked) {
    }

    /** A far airship: its hull without its deck guns' cannons, and those guns. */
    record Outfit(List<ShipHulls.Part> hull, List<Gun> guns, List<ShipHulls.Part> whole) {
    }

    /**
     * A deck gun: its mount's block at (x, y, z) in the hull's frame, its turn at rest ({@code rest}, radians, as a ship's
     * heading: 0 to the bow), and its cannon's blocks laid to the bow about its pivot block, the one over the mount's axle.
     */
    record Gun(int x, int y, int z, double rest, List<ShipHulls.Part> cannon, boolean turret) {
    }

    private static Outfit airship(SeaLanes.Size size, FormationSnapshot.Ship ship) {
        return AIRSHIPS.computeIfAbsent(new OutfitKey(size.id, ship.sail(), ship.stripe(), ship.riding(), ship.parked()), k -> {
            rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(size.id);
            List<rafasconquest.battle.AirGuns.Gun> guns = card == null ? List.of()
                    : rafasconquest.battle.AirGuns.of(card).stream().filter(g -> g.big() || !card.style.isEmpty()).toList();
            boolean handBuilt = card != null && ShipHulls.handBuilt(card.hull); // its deck, missiles and jets its builder's
            List<ShipHulls.Part> parts = rafasconquest.bridge.SableLink.farAirship(size, ship.sail(), ship.stripe(), ship.riding(), ship.parked());
            // Each deck gun's cannon comes out of the hull, drawn turned to its aim; its mount block stays.
            List<Gun> out = new ArrayList<>();
            java.util.Set<Long> cannonCells = new java.util.HashSet<>();
            for (rafasconquest.battle.AirGuns.Gun g : guns) {
                // Laid as SableLink.outfit lays it.
                net.minecraft.core.Direction along = g.facing() == rafasconquest.battle.AirGuns.Facing.BOW ? net.minecraft.core.Direction.SOUTH
                        : g.x() > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST;
                int y = ShipHulls.DECK + 1 + g.up();
                List<ShipHulls.Part> laid = g.big() ? rafasconquest.bridge.CannonLink.bigCannon(g.x(), y, g.z(), along)
                        : rafasconquest.bridge.CannonLink.autocannon(g.x(), y, g.z(), along);
                List<ShipHulls.Part> toBow = g.big() ? rafasconquest.bridge.CannonLink.bigCannon(0, -2, 0, net.minecraft.core.Direction.SOUTH)
                        : rafasconquest.bridge.CannonLink.autocannon(0, -2, 0, net.minecraft.core.Direction.SOUTH);
                if (laid.isEmpty()) {
                    continue; // no Big Cannons
                }
                laid.stream().filter(p -> p.y() == y + 2).forEach(p -> cannonCells.add(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())));
                out.add(new Gun(g.x(), y, g.z(), along == net.minecraft.core.Direction.SOUTH ? 0 : along == net.minecraft.core.Direction.EAST ? Math.PI / 2 : -Math.PI / 2,
                        toBow.stream().filter(p -> p.y() == 0).toList(), false));
            }
            List<ShipHulls.Part> whole = List.copyOf(parts); // its side-on sprite (HullSprite) keeps guns and turrets
            if (handBuilt) { // a builder's turrets come out of the hull too, each turned whole about its marker to its aim
                for (ShipHulls.Turret t : ShipHulls.turrets(size)) {
                    if (t.mounting() != null) {
                        continue; // shortcut: a Dorsal or Sponson turret is drawn far at rest, not turned about its own axis
                    }
                    out.add(new Gun(t.x(), t.y(), t.z(), t.restYaw(), parts.stream().filter(p -> t.cells().contains(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())))
                            .map(p -> new ShipHulls.Part(p.x() - t.x(), p.y() - t.y(), p.z() - t.z(), p.state())).toList(), true));
                    cannonCells.addAll(t.cells());
                }
            }
            parts.removeIf(p -> cannonCells.contains(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())));
            return new Outfit(parts, out, whole);
        });
    }

    /**
     * Each wanted ship's real one, or null. A battle ship the server named the Sable ship of has that one or none: by
     * distance its formation, a second or two late, lay nearer the hull of the ship astern in a line than its own.
     * The rest by distance, nearest pairs first, each real ship given to one ship at most. Else, in a packed fleet,
     * two ships both took one real ship, one of them was hidden with its own real hull elsewhere, and as they drifted
     * the claim swapped back and forth: ships blinking out right by the player.
     */
    static double[][] match(List<Want> wants, Map<UUID, double[]> seen) {
        double[][] owns = new double[wants.size()][];
        List<double[]> real = new ArrayList<>(seen.values());
        boolean[] taken = new boolean[real.size()];
        boolean[] named = new boolean[wants.size()];
        for (int i = 0; i < wants.size(); i++) {
            UUID sub = wants.get(i).battle == null ? null : wants.get(i).battle.sub();
            if (sub != null) {
                named[i] = true;
                owns[i] = seen.get(sub);
                if (owns[i] != null) {
                    taken[real.indexOf(owns[i])] = true;
                }
            }
        }
        List<double[]> pairs = new ArrayList<>(); // {distance, want, real}
        for (int i = 0; i < wants.size(); i++) {
            for (int j = 0; j < real.size() && !named[i]; j++) {
                double dx = real.get(j)[0] - wants.get(i).x;
                double dz = real.get(j)[1] - wants.get(i).z;
                double d = dx * dx + dz * dz; // squared: it only ranks the pairs
                if (d <= OWN_SHIP * OWN_SHIP) {
                    pairs.add(new double[]{d, i, j});
                }
            }
        }
        pairs.sort((a, b) -> Double.compare(a[0], b[0]));
        for (double[] p : pairs) {
            int i = (int) p[1];
            int j = (int) p[2];
            if (owns[i] == null && !taken[j]) {
                owns[i] = real.get(j);
                taken[j] = true;
            }
        }
        return owns;
    }

    private static Far far(@Nullable double[] own, net.minecraft.world.phys.Vec3 eye, Want w) {
        double x = own != null ? own[0] : w.x;
        double z = own != null ? own[1] : w.z;
        double yaw = own != null ? own[2] : w.yaw;
        SeaLanes.Size size = w.size;
        SeaLanes.Ship lane = w.lane;
        FormationSnapshot.Ship battle = w.battle;
        // Only a ship drawn as a level of detail shows its float: a sprite is too far, and Sable floats the real one.
        // Floating every lane ship in the world was a sixth of a sea battle's frame.
        double flat = Math.hypot(x - eye.x, z - eye.z);
        // A real ship lies as Sable has it: heaved off where its keel sits on a still sea, so its deck's figures ride with it.
        // (An airship's lowest block is a riding balloon's, under its keel; it flies level at its height, no swell, no oars.)
        double bottom = w.airship() && w.battle.riding() ? rafasconquest.style.AirBalloons.below(rafasconquest.style.AirBalloons.Style.RIDING) : 0;
        double heave = own != null ? own[5] + bottom - (w.airship() ? w.air : keel()) : 0;
        if (w.airship() && own == null && rafasconquest.battle.AirCard.byId(size.id) instanceof rafasconquest.battle.AirCard card && card.levitite()) {
            // No real one here: it leans as the server leans the real one, from where it is drawn.
            double[] slope = lean(w.key, x, z);
            double sin = Math.sin(yaw), cos = Math.cos(yaw);
            return new Far(x, z, yaw, size, false, lane, battle, slope[0] * sin + slope[1] * cos, slope[0] * cos - slope[1] * sin, 0, 0, 0, w, null);
        }
        if (flat > SPRITE_PAST || own != null && flat < REAL_WITHIN || w.airship()) {
            return new Far(x, z, yaw, size, own != null, lane, battle, own != null ? own[3] : 0, own != null ? own[4] : 0, heave, 0, 0, w, null);
        }
        Riding r = ride(w.key, x, z, yaw, size);
        Swell.Ride ride = r.ride;
        return own != null ? new Far(x, z, yaw, size, true, lane, battle, own[3], own[4], heave, r.rowLeft, r.rowRight, w, null)
                : new Far(x, z, yaw, size, false, lane, battle, ride.fore(), ride.port(), ride.offset(), r.rowLeft, r.rowRight, w, null);
    }

    /**
     * A far ship's float on the swell, and the game tick it was last ticked to; where it lay then, and how its left and
     * right oars row ({@link OarFigures.Rowing}). Client thread only.
     */
    private static final class Riding {
        final Swell.Ride ride = new Swell.Ride();
        long tick = Long.MIN_VALUE / 2;
        boolean seen;
        double x, z, yaw, forward, turn;
        float rowLeft, rowRight;
        /** A far Levitite airship's: its smoothed velocity (blocks a second) and its deck's slope {x, z} ({@link #lean}). */
        boolean moving;
        double vx, vz, leanX, leanZ;
        long leanAt;
        double[] slope = {0, 0};
    }

    /** Seconds a far Levitite ship's measured velocity takes to come most of the way round: smooths out its once-a-second snapshots. */
    private static final double LEAN_SMOOTH = 0.6;

    /**
     * A far Levitite airship's deck slope {x, z}, as the server leans the real one ({@link rafasconquest.battle.AirHelm#lean}):
     * to the change in its motion where it is drawn now. Every frame, timed by the wall clock as its position glides
     * (DistantArmies): timing it by game ticks made each uneven tick a lurch, so it jittered (the user's, 2026-11-28).
     * Its first motion only primes it, not a lurch.
     */
    private static double[] lean(Object key, double x, double z) {
        Riding r = RIDES.computeIfAbsent(key, k -> new Riding());
        r.seen = true;
        long now = System.nanoTime();
        double dt = (now - r.leanAt) / 1e9;
        if (dt < 1e-3) {
            return r.slope; // drawn twice this frame
        }
        if (r.leanAt != 0 && dt <= SETTLE_TICKS / 20.0) {
            double[] had = {r.vx, 0, r.vz};
            double vx = (x - r.leanX) / dt, vz = (z - r.leanZ) / dt;
            double k = r.moving ? 1 - Math.exp(-dt / LEAN_SMOOTH) : 1;
            r.vx += (vx - r.vx) * k;
            r.vz += (vz - r.vz) * k;
            if (r.moving) {
                // The server's ease a tick, as a share of this frame's time.
                double ease = 1 - Math.pow(1 - rafasconquest.battle.AirHelm.LEAN_EASE, dt * 20);
                r.slope = rafasconquest.battle.AirHelm.lean(r.slope, had, new double[]{r.vx, 0, r.vz}, dt, ease);
            }
            r.moving = true;
        }
        r.leanX = x;
        r.leanZ = z;
        r.leanAt = now;
        return r.slope;
    }

    private static final Map<Object, Riding> RIDES = new HashMap<>();
    /** A ship first seen floats this many ticks before it is drawn, enough for its springs to settle. */
    private static final int SETTLE_TICKS = 40;

    // shortcut: ticks once a game tick, so the bob steps at 20 a second; interpolate with partialTick if it shows up close.
    private static Riding ride(Object key, double x, double z, double yaw, SeaLanes.Size size) {
        Minecraft mc = Minecraft.getInstance();
        Riding r = RIDES.computeIfAbsent(key, k -> new Riding());
        r.seen = true;
        long now = mc.level.getGameTime();
        double dirX = Math.sin(yaw);
        double dirZ = Math.cos(yaw);
        var calm = Sea.calm(mc.level);
        for (long t = Math.max(r.tick, now - SETTLE_TICKS) + 1; t <= now; t++) {
            r.ride.tick(x, z, dirX, dirZ, size.length / 2.0, size.width / 2.0, t, calm);
        }
        long ticks = now - r.tick;
        if (ticks > 0 && ticks <= SETTLE_TICKS) { // not on the tick it is first seen: it has no motion yet
            // Smoothed: a battle's ships come in uneven steps.
            r.forward += (((x - r.x) * dirX + (z - r.z) * dirZ) / ticks - r.forward) * 0.3;
            r.turn += (Math.IEEEremainder(yaw - r.yaw, 2 * Math.PI) / ticks - r.turn) * 0.3;
            r.rowLeft = OarFigures.Rowing.ease(r.rowLeft, OarFigures.Rowing.target(r.forward, r.turn, false));
            r.rowRight = OarFigures.Rowing.ease(r.rowRight, OarFigures.Rowing.target(r.forward, r.turn, true));
        }
        if (ticks > 0) {
            r.x = x;
            r.z = z;
            r.yaw = yaw;
        }
        r.tick = now;
        return r;
    }

    /**
     * A hull's blocks as a key for its model, equal for equal hulls, with their hash worked out once: hashing a ship's
     * every block for every ship every frame was a thirtieth of a sea battle's frame.
     */
    private static final class HullKey {
        final List<ShipHulls.Part> parts;
        final int hash;

        HullKey(List<ShipHulls.Part> parts) {
            this.parts = parts;
            this.hash = parts.hashCode();
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof HullKey k && (k.parts == parts || k.hash == hash && k.parts.equals(parts));
        }
    }

    /** Each hull list's key, by the list itself; and the one key kept for each hull, so a look-up meets the very same key. */
    private static final Map<List<ShipHulls.Part>, HullKey> HULL_KEYS = new java.util.IdentityHashMap<>();
    private static final Map<HullKey, HullKey> HULLS_KNOWN = new HashMap<>();

    /** Each whole hull list's cratered stages (Craters), by the list itself: baked when a ship first shows that stage, then the same list. */
    private static final Map<List<ShipHulls.Part>, List<rafasconquest.battle.Craters.Baked<ShipHulls.Part>>> CRATERED = new java.util.IdentityHashMap<>();
    private static final net.minecraft.world.level.block.state.BlockState SCORCHED = net.minecraft.world.level.block.Blocks.BLACKSTONE.defaultBlockState();

    /** Hull {@code whole} at damage stage {@code stage}: its own list every frame, so its model is baked once (OarFigures, HullSprite). */
    static rafasconquest.battle.Craters.Baked<ShipHulls.Part> cratered(List<ShipHulls.Part> whole, int stage) {
        if (stage <= 0) {
            return new rafasconquest.battle.Craters.Baked<>(whole, List.of());
        }
        if (CRATERED.size() > 256) {
            CRATERED.clear(); // shortcut: battle hull lists are kept, so this stays small; a weak identity map if it ever fills
        }
        List<rafasconquest.battle.Craters.Baked<ShipHulls.Part>> stages = CRATERED.computeIfAbsent(whole, k -> new ArrayList<>(java.util.Collections.nCopies(4, null)));
        int s = Math.min(stage, stages.size() - 1);
        rafasconquest.battle.Craters.Baked<ShipHulls.Part> baked = stages.get(s);
        if (baked == null) {
            // shortcut: baked on the render thread; one hull's craters are a few ms, once per stage; move off-thread if it hitches
            baked = rafasconquest.battle.Craters.cratered(whole, s, PLACE, p -> p.state().isSolidRender(
                    net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO)
                    ? new ShipHulls.Part(p.x(), p.y(), p.z(), SCORCHED) : p);
            stages.set(s, baked);
        }
        return baked;
    }

    private static final rafasconquest.battle.Craters.Place<ShipHulls.Part> PLACE = new rafasconquest.battle.Craters.Place<>() {
        public int x(ShipHulls.Part p) {
            return p.x();
        }

        public int y(ShipHulls.Part p) {
            return p.y();
        }

        public int z(ShipHulls.Part p) {
            return p.z();
        }
    };

    static Object hullKey(List<ShipHulls.Part> parts) {
        if (HULL_KEYS.size() > 1024) {
            HULL_KEYS.clear(); // shortcut: lane hull lists are made anew every 10 s and the old ones stay here; a weak identity map if this ever shows
        }
        return HULL_KEYS.computeIfAbsent(parts, p -> HULLS_KNOWN.computeIfAbsent(new HullKey(p), k -> k));
    }

    /** Where a ship's keel sits: a block down in the water, as the server holds the real ones. */
    static double keel() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 62 : mc.level.getSeaLevel() - 1;
    }
}
