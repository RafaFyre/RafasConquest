package rafasconquest.bridge;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rafasconquest.battle.Calibre;
import rafasconquest.battle.Missiles;
import rafasconquest.net.LevititeNet;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * The Levitite Age's missiles in the world ({@link Missiles} flies them): our airships launch heat-seekers between their
 * volleys and anti-air missiles at what comes at them; a pilot fires both (G, C) and pops flares (F). Each ship's own
 * guns shoot missiles down, its autocannons best. A hit bursts on the target ship; players near are sent where every
 * missile is, and a pilot whether one is locked on them.
 */
final class LevititeMissiles {
    private static final Missiles MISSILES = new Missiles();
    private static final Random RANDOM = new Random();
    /** Ticks between an AI ship's heat-seekers, and between its anti-air missiles; how near (blocks) an incoming one draws its AA. */
    private static final int HEAT_EVERY = 20 * 15, AA_EVERY = 20 * 4;
    private static final double AA_REACH = 320, LAUNCH_REACH = 700;
    /** A hit's blast (as TNT is 4). shortcut: a guess; Sable's bodies take world explosions as Big Cannons' shells do. */
    private static final float BLAST = 3.5f;

    private LevititeMissiles() {
    }

    static void tick(ServerLevel level) {
        long now = level.getGameTime();
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            if (c.last == null || !c.card.levitite()) {
                continue;
            }
            if (c.pilot == null) {
                ai(level, c, now);
            }
        }
        if (MISSILES.flying().isEmpty()) {
            return;
        }
        List<Missiles.Defence> defence = new ArrayList<>();
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            if (c.last != null) {
                int[] guns = guns(c.id);
                defence.add(new Missiles.Defence(c.id, c.last.x, c.last.y, c.last.z, guns[0], guns[1]));
            }
        }
        for (Missiles.Event e : MISSILES.step(1 / 20.0, LevititeMissiles::where, defence, LevititeMissiles::sameSide, RANDOM)) {
            Missiles.Missile m = e.missile();
            switch (e.what()) {
                case "hit" -> {
                    level.explode(null, m.x, m.y, m.z, BLAST, Level.ExplosionInteraction.BLOCK);
                }
                case "shot down", "burst" -> {
                    level.sendParticles(ParticleTypes.EXPLOSION, m.x, m.y, m.z, 1, 0, 0, 0, 0);
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, m.x, m.y, m.z, 8, 1, 1, 1, 0.02);
                    level.playSound(null, m.x, m.y, m.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 2, 1.4f);
                }
                default -> {
                }
            }
        }
        if (now % 2 == 0) {
            send(level);
        }
    }

    /** An AI levitite ship with a foe: a heat-seeker between volleys, an anti-air missile at whatever comes for it. */
    private static void ai(ServerLevel level, AirshipLink.Craft c, long now) {
        if (c.target != null && c.missilesLeft > 0 && now >= c.nextMissile && BigGuns.reloading(c.id)) {
            AirshipLink.Craft foe = AirshipLink.crafts.get(c.target);
            if (foe != null && foe.last != null && foe.last.distanceTo(c.last) < LAUNCH_REACH) {
                launch(level, c, Missiles.Kind.HEAT, foe.id);
                c.nextMissile = now + HEAT_EVERY;
            }
        }
        if (c.aaLeft > 0 && now >= c.nextAa) {
            Missiles.Missile incoming = incoming(c);
            if (incoming != null) {
                launch(level, c, Missiles.Kind.AA, incoming);
                c.nextAa = now + AA_EVERY;
            }
        }
    }

    /** The nearest heat-seeker coming at {@code c} within its AA's reach, or null. */
    private static Missiles.Missile incoming(AirshipLink.Craft c) {
        Missiles.Missile best = null;
        double near = AA_REACH * AA_REACH;
        for (Missiles.Missile m : MISSILES.flying()) {
            if (m.kind == Missiles.Kind.HEAT && c.id.equals(m.target) && !m.decoyed) {
                double d = c.last.distanceToSqr(m.x, m.y, m.z);
                if (d < near) {
                    near = d;
                    best = m;
                }
            }
        }
        return best;
    }

    private static void launch(ServerLevel level, AirshipLink.Craft c, Missiles.Kind kind, Object target) {
        Vec3 v = Airships.velocity(level, c.body);
        MISSILES.launch(kind, c.id, target, c.last.x, c.last.y + 2, c.last.z, v == null ? 0 : v.x, v == null ? 0 : v.y, v == null ? 0 : v.z);
        if (kind == Missiles.Kind.HEAT) {
            c.missilesLeft--;
        } else {
            c.aaLeft--;
        }
        level.playSound(null, c.last.x, c.last.y, c.last.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 4, 0.6f);
    }

    /** A pilot's missile keys: G a heat-seeker at their target (else the nearest ship), C an anti-air missile, F flares. */
    static void keys(ServerLevel level, AirshipLink.Craft c, int keys) {
        if (c.last == null) {
            return;
        }
        if ((keys & rafasconquest.battle.LevititeHelm.MISSILE) != 0 && c.missilesLeft > 0) {
            UUID foe = c.target != null ? c.target : nearest(c);
            if (foe != null) {
                launch(level, c, Missiles.Kind.HEAT, foe);
            }
        }
        if ((keys & rafasconquest.battle.LevititeHelm.AA) != 0 && c.aaLeft > 0) {
            Missiles.Missile incoming = incoming(c);
            if (incoming != null) {
                launch(level, c, Missiles.Kind.AA, incoming);
            }
        }
        if ((keys & rafasconquest.battle.LevititeHelm.FLARE) != 0 && c.flaresLeft > 0) {
            c.flaresLeft--;
            MISSILES.flares(c.id, new double[]{c.last.x, c.last.y, c.last.z});
            level.sendParticles(ParticleTypes.FIREWORK, c.last.x, c.last.y - 2, c.last.z, 40, 3, 2, 3, 0.15);
            level.sendParticles(ParticleTypes.FLAME, c.last.x, c.last.y - 2, c.last.z, 20, 4, 2, 4, 0.05);
            level.playSound(null, c.last.x, c.last.y, c.last.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 3, 0.8f);
        }
    }

    private static UUID nearest(AirshipLink.Craft c) {
        UUID best = null;
        double near = LAUNCH_REACH * LAUNCH_REACH;
        for (AirshipLink.Craft o : AirshipLink.crafts.values()) {
            if (o != c && o.last != null && o.last.distanceToSqr(c.last) < near) {
                near = o.last.distanceToSqr(c.last);
                best = o.id;
            }
        }
        return best;
    }

    /** Where a missile's target is: a ship by its id, or another missile; null once gone. */
    private static double[] where(Object target) {
        if (target instanceof UUID id) {
            AirshipLink.Craft c = AirshipLink.crafts.get(id);
            return c == null || c.last == null ? null : new double[]{c.last.x, c.last.y, c.last.z};
        }
        if (target instanceof Missiles.Missile m) {
            return MISSILES.flying().contains(m) ? new double[]{m.x, m.y, m.z} : null;
        }
        return null;
    }

    /**
     * Whether two ships are one side, so neither shoots the other's missiles down (guns or shrapnel): the same ship, or
     * both answering to one Strategy Board (as {@code AirshipLink.enemyNear} tells friend from foe), or one squadron's.
     */
    static boolean sameSide(Object owner, Object shooter) {
        if (owner.equals(shooter)) {
            return true;
        }
        AirshipLink.Craft a = AirshipLink.crafts.get(owner), b = AirshipLink.crafts.get(shooter);
        return a != null && b != null && (a.board != null && a.board.equals(b.board) || a.leader != null && a.leader.equals(b.leader));
    }

    /** Ship {@code ship}'s point defence: its light guns (autocannons) and its heavier ones, manned. */
    private static int[] guns(UUID ship) {
        int[] n = new int[2];
        for (BigGuns.Gun g : BigGuns.guns.values()) {
            if (g.ship.equals(ship) && g.gunner != null) {
                n[g.calibre == Calibre.LIGHT ? 0 : 1]++;
            }
        }
        return n;
    }

    /** Every missile to players near one, and each pilot whether one is locked on them and how near. */
    private static void send(ServerLevel level) {
        List<Missiles.Missile> flying = MISSILES.flying();
        float[] rows = new float[flying.size() * 5];
        int i = 0;
        for (Missiles.Missile m : flying) {
            rows[i++] = (float) m.x;
            rows[i++] = (float) m.y;
            rows[i++] = (float) m.z;
            rows[i++] = m.kind.ordinal();
            rows[i++] = m.decoyed ? 1 : m.rail > 0 ? 2 : 0;
        }
        for (ServerPlayer p : level.players()) {
            AirshipLink.Craft mine = AirshipLink.pilotOf(p.getUUID());
            float nearest = -1;
            if (mine != null && mine.last != null) {
                for (Missiles.Missile m : flying) {
                    if (m.kind == Missiles.Kind.HEAT && mine.id.equals(m.target) && !m.decoyed) {
                        float d = (float) mine.last.distanceTo(new Vec3(m.x, m.y, m.z));
                        nearest = nearest < 0 ? d : Math.min(nearest, d);
                    }
                }
            }
            boolean near = nearest >= 0;
            for (int k = 0; k < rows.length && !near; k += 5) {
                near = p.distanceToSqr(rows[k], rows[k + 1], rows[k + 2]) < 800 * 800;
            }
            if (near) {
                LevititeNet.missiles(p, new LevititeNet.MissileView(rows, nearest,
                        mine == null ? 0 : mine.missilesLeft, mine == null ? 0 : mine.aaLeft, mine == null ? 0 : mine.flaresLeft));
            }
        }
    }
}
