package rafasconquest.net;

import net.minecraft.server.level.ServerPlayer;
import rafasconquest.net.SimpleChannel.NetworkDirection;

/** The Levitite Age's messages (ids 130 on): a pilot's keys and their helm's readout. */
public final class LevititeNet {
    private static SimpleChannel channel;

    private LevititeNet() {
    }

    /** Client → server: the keys a pilot holds ({@code battle.LevititeHelm} bits). */
    public record HelmKeys(int keys) {
    }

    /**
     * Server → client: the ship a player flies (none: {@link #NONE}): its card's name, engine heat (0 to 1), seconds its
     * engines stay cut out, fire-suppression charges left, height, climb, speed, and whether the afterburner is lit.
     */
    public record HelmState(boolean flying, String ship, float heat, float cutoff, int charges, float y, float climb, float speed,
                            boolean burner) {
        public static final HelmState NONE = new HelmState(false, "", 0, 0, 0, 0, 0, 0, false);
    }

    static void register(SimpleChannel ch) {
        channel = ch;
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
        ch.messageBuilder(HelmState.class, 131, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeBoolean(m.flying());
                    b.writeUtf(m.ship());
                    b.writeFloat(m.heat()).writeFloat(m.cutoff()).writeByte(m.charges());
                    b.writeFloat(m.y()).writeFloat(m.climb()).writeFloat(m.speed()).writeBoolean(m.burner());
                })
                .decoder(b -> new HelmState(b.readBoolean(), b.readUtf(64), b.readFloat(), b.readFloat(), b.readByte(),
                        b.readFloat(), b.readFloat(), b.readFloat(), b.readBoolean()))
                .consumerMainThread((m, c) -> rafasconquest.client.LevititeHud.helm(m))
                .add();
    }

    public static void helmKeys(int keys) {
        channel.sendToServer(new HelmKeys(keys));
    }

    public static void helmState(ServerPlayer player, HelmState state) {
        channel.send(player, state);
    }
}
