package rafasconquest.bridge;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rafasconquest.RafasConquest;
import rafasconquest.net.ConquestNetwork;

import java.util.ArrayList;
import java.util.List;

/**
 * Big Cannons' explosions and shells for far players ({@code client.FarSmoke} draws them). Big Cannons sends its
 * explosions out to about 513 blocks and its shells as far as entities are tracked, but its smoke and trails are plain
 * particles the game drops past 32 blocks from the camera: we send each blast, and each big shell fired, to every
 * player within {@link #FAR}, and the client draws them past 32 blocks. Touches Big Cannons only by name.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class FarBlasts {
    /** How far a blast or a shell is sent. */
    static final double FAR = 2048;
    /** Big Cannons' own tag of the casings its guns eject. */
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> SPENT_CASINGS = net.minecraft.tags.ItemTags.create(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "spent_autocannon_casings"));
    /** Big Cannons entities logged spawning so far (diagnostic, 2026-11-25: flak unseen). shortcut: first 30; take out with BigGuns.traceRound. */
    private static int logged;

    private FarBlasts() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplosion(ExplosionEvent.Start event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || !event.getExplosion().getClass().getName().startsWith("rbasamoyai.createbigcannons")) {
            return;
        }
        Vec3 at = event.getExplosion().center();
        Entity by = event.getExplosion().getDirectSourceEntity();
        boolean flak = by != null && path(by).contains("flak");
        ConquestNetwork.FarBlast msg = new ConquestNetwork.FarBlast(at.x, at.y, at.z, event.getExplosion().radius(), flak ? 1 : 0);
        for (ServerPlayer p : near(level, at, 0)) {
            ConquestNetwork.sendFarBlast(p, msg);
        }
    }

    /** Big Cannons shells fired in a ship's plot, by the body they were fired from: they spare that ship (the user's, 2026-11-29). */
    private static final java.util.Map<Entity, java.util.UUID> SHOT_FROM = new java.util.WeakHashMap<>();

    /** Whether {@code pos} (a plot block) is of the ship that fired {@code shell} (ShellOwnShipMixin). */
    public static boolean ownShipAt(Entity shell, ServerLevel level, net.minecraft.core.BlockPos pos) {
        java.util.UUID from = SHOT_FROM.get(shell), at = from == null ? null : SableLink.bodyAt(level, pos);
        return at != null && AirshipLink.shipBodies(from).contains(at);
    }

    /** A Big Cannons shell's own blast spares the ship that fired it; a big shell's rings the hulls it strikes. */
    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        Entity by = event.getExplosion().getDirectSourceEntity();
        if (by == null || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        java.util.UUID from = SHOT_FROM.get(by);
        if (from != null) {
            java.util.Set<java.util.UUID> own = AirshipLink.shipBodies(from);
            event.getAffectedBlocks().removeIf(pos -> {
                java.util.UUID at = SableLink.bodyAt(level, pos);
                return at != null && own.contains(at);
            });
        }
        String shell = path(by);
        if (BuiltInRegistries.ENTITY_TYPE.getKey(by.getType()).getNamespace().equals("createbigcannons")
                && !shell.contains("autocannon") && !shell.contains("flak") && !shell.contains("machine_gun") && !shell.contains("smoke")) {
            ShipBlasts.hullStruck(level, event.getAffectedBlocks(), event.getExplosion().center());
            int heavyClass = from == null ? 1 : AirshipLink.heavyClass(from);
            if (heavyClass > 1) { // a class 2-3 heavy shell (AirCard.heavyClass): our wider, piercing blast on top of Big Cannons' own
                ShipBlasts.explode(level, event.getExplosion().center(), AutoRounds.SHELL_POWER * heavyClass, false,
                        AirshipLink.shipBodies(from), heavyClass);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        // No spent casings: the empty cartridges any autocannon or machine gun throws out never land.
        // Nor, in an air battle, any drop no player threw: shattered hull blocks fall hundreds of blocks and Sable
        // loads every chunk they pass through on the server thread (Spark 2026-11-26: 43% of the tick, 26 s stalls).
        if (e instanceof net.minecraft.world.entity.item.ItemEntity item && (item.getItem().is(SPENT_CASINGS)
                || RecruitsBattle.airborne() && !(item.getOwner() instanceof net.minecraft.world.entity.player.Player))) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level) || !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("createbigcannons")
                || e instanceof net.minecraft.world.entity.item.ItemEntity) {
            return;
        }
        // An autocannon or machine-gun round: ours from here (AutoRounds), Big Cannons' entity never joins.
        if (!event.isCanceled() && AutoRounds.take(level, e)) {
            event.setCanceled(true);
            return;
        }
        if (!event.isCanceled() && e instanceof net.minecraft.world.entity.projectile.Projectile) {
            Object[] out = AutoRounds.shotOut(level, e);
            java.util.UUID body = (java.util.UUID) out[2]; // the ship's plot it was fired in
            if (body != null && AirshipLink.captainedBody(body)) { // a captain's shell: ours from here, to fly on past the loaded land
                AutoRounds.captainShell(level, e, body);
                event.setCanceled(true);
                return;
            }
            if (body != null) {
                SHOT_FROM.put(e, body);
            }
            if (body != null && (SableLink.shipIdOf(body) >= 0 || AirshipLink.piloted(body))) { // a battle ship's or a player's
                playerShells.add(new PlayerShell(e, body, (Vec3) out[0]));
            }
        }
        if (logged < 30) {
            logged++;
            RafasConquest.LOGGER.info("[guns] Big Cannons entity {} joined at {}{}, moving {}", path(e), e.blockPosition().toShortString(),
                    event.isCanceled() ? " (CANCELLED)" : "", e.getDeltaMovement());
        }
        // A big shell's trail, or an autocannon tracer's streak (a round that isn't a tracer shows nothing far off).
        boolean auto = path(e).contains("autocannon");
        if (event.isCanceled() || !(e instanceof net.minecraft.world.entity.projectile.Projectile) || auto && !CannonLink.isTracer(e)) {
            return;
        }
        // Players within its tracking range see the round itself and draw from it.
        Vec3 v = e.getDeltaMovement();
        ConquestNetwork.FarShell msg = new ConquestNetwork.FarShell(e.getX(), e.getY(), e.getZ(), v.x, v.y, v.z, auto);
        for (ServerPlayer p : near(level, e.position(), e.getType().clientTrackingRange() * 16)) {
            ConquestNetwork.sendFarShell(p, msg);
        }
    }

    /** A big shell a player's ship fired (Sable body {@code shooter}), where it was last tick (in the world), and its age. */
    private static final class PlayerShell {
        final Entity shell;
        final java.util.UUID shooter;
        Vec3 last;
        int age;

        PlayerShell(Entity shell, java.util.UUID shooter, Vec3 at) {
            this.shell = shell;
            this.shooter = shooter;
            this.last = at;
        }
    }

    private static final List<PlayerShell> playerShells = new ArrayList<>();
    /** Ticks a player's shell is followed: long past any gun's reach. */
    private static final int SHELL_LIFE = 600;

    /**
     * Each tick, players' ships' big shells: one passing through a far ship's sprite (it has no blocks to strike) hits it
     * by the numbers ({@link RecruitsBattle#strikeFar}), bursts there for everyone to see, and is gone.
     */
    @SubscribeEvent
    public static void onTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || playerShells.isEmpty()) {
            return;
        }
        playerShells.removeIf(s -> {
            if (s.shell.level() != level) {
                return false; // another level's: its own tick
            }
            if (s.shell.isRemoved() || ++s.age > SHELL_LIFE) {
                return true;
            }
            Vec3 now = (Vec3) SableLink.roundOut(level, s.shell.position(), s.shell.getDeltaMovement())[0];
            Object[] far = RecruitsBattle.farShipOnPath(s.last, now, s.shooter, -1);
            s.last = now;
            if (far == null) {
                return false;
            }
            RecruitsBattle.strikeFar((Integer) far[1], s.shooter, -1, -1, false, 1, (Vec3) far[0]);
            Vec3 at = (Vec3) far[0];
            ConquestNetwork.FarBlast msg = new ConquestNetwork.FarBlast(at.x, at.y, at.z, 3, 0);
            for (ServerPlayer p : near(level, at, 0)) {
                ConquestNetwork.sendFarBlast(p, msg);
            }
            s.shell.discard();
            return true;
        });
    }

    /** The level's players within {@link #FAR} of {@code at}, and further than {@code beyond}. */
    private static List<ServerPlayer> near(ServerLevel level, Vec3 at, double beyond) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            double d = p.distanceToSqr(at);
            if (d <= FAR * FAR && d > beyond * beyond) {
                out.add(p);
            }
        }
        return out;
    }

    private static String path(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }
}
