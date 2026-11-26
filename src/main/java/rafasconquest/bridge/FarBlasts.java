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
