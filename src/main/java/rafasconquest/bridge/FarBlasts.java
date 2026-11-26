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
        // No spent casings: what Big Cannons throws out of a gun of ours as it fires never lands.
        if (BigGuns.firing && e instanceof net.minecraft.world.entity.item.ItemEntity item
                && BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).getNamespace().equals("createbigcannons")) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level) || !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("createbigcannons")
                || e instanceof net.minecraft.world.entity.item.ItemEntity) {
            return;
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
