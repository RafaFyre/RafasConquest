package rafasconquest.net;

import net.minecraft.server.level.ServerPlayer;
import rafasconquest.net.SimpleChannel.NetworkDirection;

/** The Levitite Age's messages (ids 130 on): a pilot's keys and their helm's readout. */
public final class LevititeNet {
    private static SimpleChannel channel;

    private LevititeNet() {
    }

    /** Client â server: the keys a pilot holds ({@code battle.LevititeHelm} bits). */
    public record HelmKeys(int keys) {
    }

    /**
     * Server → client: battle ship {@code ship}'s destroyed blocks, every one, packed in its own frame
     * ({@link rafasconquest.battle.ShipDamage#pack}); ship -1 (a new battle): none damaged.
     */
    public record ShipDamageSeen(int ship, long[] gone) {
    }

    /** Client → server: Levitite Captain Mode's cursor, where it points in the world, and whether fire is held. */
    public record HelmAim(double x, double y, double z, float vx, float vy, float vz, boolean main, boolean auto, java.util.UUID lock) {
    }

    /**
     * Server â client: the ship a player flies (none: {@link #NONE}): its card's name, engine heat (0 to 1), seconds its
     * engines stay cut out, fire-suppression charges left, height, climb, speed, whether the afterburner is lit, and its
     * autocannons' rounds left in their magazines, all told, how many autocannons, and its big guns' rounds and what
     * their magazines hold, all told.
     */
    public record HelmState(boolean flying, String ship, float heat, float cutoff, int charges, float y, float climb, float speed,
                            boolean burner, int autoRounds, int autoGuns, int mainRounds, int mainCap) {
        public static final HelmState NONE = new HelmState(false, "", 0, 0, 0, 0, 0, 0, false, 0, 0, 0, 0);
    }

    /**
     * Server â client: each ship's guns near the player, five floats a ship (x, y, z over it, the share of its guns
     * loaded, its top calibre's ordinal), and six a red aim beam (from a muzzle to its mark).
     */
    public record GunCues(float[] ships, float[] beams) {
    }

    private static void floats(net.minecraft.network.RegistryFriendlyByteBuf b, float[] fs) {
        b.writeVarInt(fs.length);
        for (float f : fs) {
            b.writeFloat(f);
        }
    }

    private static float[] floats(net.minecraft.network.RegistryFriendlyByteBuf b, int most) {
        float[] fs = new float[Math.min(most, b.readVarInt())];
        for (int i = 0; i < fs.length; i++) {
            fs[i] = b.readFloat();
        }
        return fs;
    }

    /**
     * Server â client: a pilot's corner monitors: their ship and their target's from the side ({@code battle.Silhouette}
     * cells, length Ã height, row by row from the top), each by its id (so damage shows against how it first was), and
     * the fires burning aboard their own.
     */
    public record HelmView(java.util.UUID own, int ownLength, int ownHeight, byte[] ownCells,
                           java.util.UUID foe, int foeLength, int foeHeight, byte[] foeCells, int fires) {
    }

    /** Server â client: a gun of calibre {@code calibre} (Calibre's ordinal) fired at (x, y, z): heard near, or late as a rumble. */
    public record GunFired(float x, float y, float z, int calibre) {
        /** Or'd into calibre: a far ship's Medium Band shot (RecruitsBattle.fireDueShots), not a real gun's. */
        public static final int NUMBERS = 8;
    }

    /** Server → client: the nearest jet's roar, heard from (x, y, z), of tier {@code tier} (client.JetHum), at {@code volume}. */
    public record JetHumHeard(float x, float y, float z, int tier, float volume) {
    }

    public static void jetHum(ServerPlayer player, JetHumHeard hum) {
        channel.send(player, hum);
    }

    /**
     * Server â client: every missile near the player, five floats each (x, y, z, kind: 0 heat-seeker / 1 anti-air, state:
     * 0 flying / 1 lured by flares / 2 on its rail); the nearest heat-seeker locked on the player's own ship (-1: none);
     * and their ship's missiles, anti-air missiles and flares left.
     */
    public record MissileView(float[] missiles, float lockedAt, int left, int aaLeft, int flaresLeft) {
    }

    /**
     * Server → client: this tick's autocannon and machine-gun rounds (bridge.AutoRounds), {x y z vx vy vz fighter} each fired
     * (blocks, blocks a tick), {x y z kind} each ended (0 struck, 1 flak burst, 2 spent).
     */
    public record Rounds(float[] fired, float[] ended) {
    }

    public static void rounds(ServerPlayer player, Rounds rounds) {
        channel.send(player, rounds);
    }

    static void register(SimpleChannel ch) {
        ch.messageBuilder(Rounds.class, 136, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    floats(b, m.fired());
                    floats(b, m.ended());
                })
                .decoder(b -> new Rounds(floats(b, 6 * 20000), floats(b, 4 * 20000)))
                .consumerMainThread((m, c) -> rafasconquest.client.FarSmoke.rounds(m.fired(), m.ended()))
                .add();
        channel = ch;
        ch.messageBuilder(MissileView.class, 135, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    floats(b, m.missiles());
                    b.writeFloat(m.lockedAt()).writeVarInt(m.left()).writeVarInt(m.aaLeft()).writeVarInt(m.flaresLeft());
                })
                .decoder(b -> new MissileView(floats(b, 5 * 2000), b.readFloat(), b.readVarInt(), b.readVarInt(), b.readVarInt()))
                .consumerMainThread((m, c) -> rafasconquest.client.LevititeCues.missiles(m))
                .add();
        ch.messageBuilder(JetHumHeard.class, 137, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeFloat(m.x()).writeFloat(m.y()).writeFloat(m.z()).writeByte(m.tier()).writeFloat(m.volume()))
                .decoder(b -> new JetHumHeard(b.readFloat(), b.readFloat(), b.readFloat(), b.readByte(), b.readFloat()))
                .consumerMainThread((m, c) -> rafasconquest.client.JetHum.heard(m.x(), m.y(), m.z(), m.tier(), m.volume()))
                .add();
        ch.messageBuilder(GunFired.class, 134, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeFloat(m.x()).writeFloat(m.y()).writeFloat(m.z()).writeByte(m.calibre()))
                .decoder(b -> new GunFired(b.readFloat(), b.readFloat(), b.readFloat(), b.readByte()))
                .consumerMainThread((m, c) -> rafasconquest.client.LevititeSounds.fired(m.x(), m.y(), m.z(), m.calibre()))
                .add();
        ch.messageBuilder(HullHit.class, 143, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeFloat(m.x()).writeFloat(m.y()).writeFloat(m.z()))
                .decoder(b -> new HullHit(b.readFloat(), b.readFloat(), b.readFloat()))
                .consumerMainThread((m, c) -> rafasconquest.client.LevititeSounds.hullHit(m.x(), m.y(), m.z()))
                .add();
        ch.messageBuilder(ShipLost.class, 142, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeFloat(m.x()).writeFloat(m.y()).writeFloat(m.z()))
                .decoder(b -> new ShipLost(b.readFloat(), b.readFloat(), b.readFloat()))
                .consumerMainThread((m, c) -> rafasconquest.client.CaptainMode.shipLost(new net.minecraft.world.phys.Vec3(m.x(), m.y(), m.z())))
                .add();
        ch.messageBuilder(HelmView.class, 133, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeUUID(m.own()).writeVarInt(m.ownLength()).writeVarInt(m.ownHeight()).writeByteArray(m.ownCells());
                    b.writeUUID(m.foe()).writeVarInt(m.foeLength()).writeVarInt(m.foeHeight()).writeByteArray(m.foeCells());
                    b.writeVarInt(m.fires());
                })
                .decoder(b -> new HelmView(b.readUUID(), b.readVarInt(), b.readVarInt(), b.readByteArray(1 << 14),
                        b.readUUID(), b.readVarInt(), b.readVarInt(), b.readByteArray(1 << 14), b.readVarInt()))
                .consumerMainThread((m, c) -> rafasconquest.client.LevititeHud.view(m))
                .add();
        ch.messageBuilder(GunCues.class, 132, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    floats(b, m.ships());
                    floats(b, m.beams());
                })
                .decoder(b -> new GunCues(floats(b, 5 * 2000), floats(b, 6 * 4000)))
                .consumerMainThread((m, c) -> rafasconquest.client.LevititeCues.cues(m))
                .add();
        ch.messageBuilder(HelmKeys.class, 130, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeVarInt(m.keys()))
                .decoder(b -> new HelmKeys(b.readVarInt()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.bridge.AirshipLink.helmKeys(player, m.keys());
                    }
                })
                .add();
        ch.messageBuilder(ShipDamageSeen.class, 141, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeVarInt(m.ship()).writeLongArray(m.gone()))
                .decoder(b -> new ShipDamageSeen(b.readVarInt(), b.readLongArray(null, 1 << 16)))
                .consumerMainThread((m, c) -> rafasconquest.client.ShipDamageSeen.heard(m.ship(), m.gone()))
                .add();
        ch.messageBuilder(HelmAim.class, 140, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeDouble(m.x()).writeDouble(m.y()).writeDouble(m.z())
                        .writeFloat(m.vx()).writeFloat(m.vy()).writeFloat(m.vz()).writeBoolean(m.main()).writeBoolean(m.auto()).writeUUID(m.lock()))
                .decoder(b -> new HelmAim(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(),
                        b.readBoolean(), b.readBoolean(), b.readUUID()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.bridge.AirshipLink.helmAim(player, new net.minecraft.world.phys.Vec3(m.x(), m.y(), m.z()),
                                new net.minecraft.world.phys.Vec3(m.vx(), m.vy(), m.vz()), m.main(), m.auto(), m.lock());
                    }
                })
                .add();
        ch.messageBuilder(HelmState.class, 131, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeBoolean(m.flying());
                    b.writeUtf(m.ship());
                    b.writeFloat(m.heat()).writeFloat(m.cutoff()).writeByte(m.charges());
                    b.writeFloat(m.y()).writeFloat(m.climb()).writeFloat(m.speed()).writeBoolean(m.burner());
                    b.writeVarInt(m.autoRounds()).writeVarInt(m.autoGuns()).writeVarInt(m.mainRounds()).writeVarInt(m.mainCap());
                })
                .decoder(b -> new HelmState(b.readBoolean(), b.readUtf(64), b.readFloat(), b.readFloat(), b.readByte(),
                        b.readFloat(), b.readFloat(), b.readFloat(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()))
                .consumerMainThread((m, c) -> rafasconquest.client.LevititeHud.helm(m))
                .add();
    }

    public static void helmKeys(int keys) {
        channel.sendToServer(new HelmKeys(keys));
    }

    public static void helmAim(double x, double y, double z, net.minecraft.world.phys.Vec3 motion, boolean main, boolean auto, java.util.UUID lock) {
        channel.sendToServer(new HelmAim(x, y, z, (float) motion.x, (float) motion.y, (float) motion.z, main, auto, lock));
    }

    public static void helmState(ServerPlayer player, HelmState state) {
        channel.send(player, state);
    }

    public static void missiles(ServerPlayer player, MissileView view) {
        channel.send(player, view);
    }

    public static void gunFired(ServerPlayer player, GunFired shot) {
        channel.send(player, shot);
    }

    /** Server → client: a battle ship was lost at (x, y, z), its middle: a captain locked on it has a kill. */
    public record ShipLost(float x, float y, float z) {
    }

    /** Server → client: a big shell struck the hull of the ship the player is aboard, at (x, y, z). */
    public record HullHit(float x, float y, float z) {
    }

    public static void hullHit(ServerPlayer player, net.minecraft.world.phys.Vec3 at) {
        channel.send(player, new HullHit((float) at.x, (float) at.y, (float) at.z));
    }

    public static void shipLost(ServerPlayer player, ShipLost lost) {
        channel.send(player, lost);
    }

    public static void shipDamage(ServerPlayer player, int ship, long[] gone) {
        channel.send(player, new ShipDamageSeen(ship, gone));
    }

    public static void helmView(ServerPlayer player, HelmView view) {
        channel.send(player, view);
    }

    public static void gunCues(ServerPlayer player, GunCues cues) {
        channel.send(player, cues);
    }
}
