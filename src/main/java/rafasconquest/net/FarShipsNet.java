package rafasconquest.net;

import net.minecraft.server.level.ServerPlayer;
import rafasconquest.net.SimpleChannel.NetworkDirection;

/**
 * Far Sable bodies of any build (ids 138 on): each one's real shape, sent once a player, and where they all are, a few
 * times a second, so the client draws them far off as they are built ({@code bridge.FarBodies}, {@code client.FarBodies}).
 */
public final class FarShipsNet {
    /** The most blocks a shape carries, and the most bodies a feed: past these a packet would outgrow the game's limit. */
    public static final int MOST_PARTS = 60_000, MOST_BODIES = 4096;
    private static SimpleChannel channel;

    private FarShipsNet() {
    }

    /**
     * Server → client: a body's shape, by its hash: each block's x, y, z (three shorts a block, in its own frame: x and
     * z off its middle column, y off its lowest block) and its block state's id.
     */
    public record ShipShape(long hash, short[] xyz, int[] states) {
    }

    /**
     * Server → client: every far body near enough to see, 14 numbers a body in {@code rows} (its id's two halves as
     * bits, its shape's hash as bits, then x, y, z of its middle column's foot, its turn as a quaternion x, y, z, w, and
     * its velocity x, y, z, blocks a second).
     */
    public record FarFeed(double[] rows) {
        public static final int ROW = 14;
    }

    static void register(SimpleChannel ch) {
        channel = ch;
        ch.messageBuilder(ShipShape.class, 138, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeLong(m.hash());
                    b.writeVarInt(m.states().length);
                    for (int i = 0; i < m.states().length; i++) {
                        b.writeShort(m.xyz()[i * 3]).writeShort(m.xyz()[i * 3 + 1]).writeShort(m.xyz()[i * 3 + 2]);
                        b.writeVarInt(m.states()[i]);
                    }
                })
                .decoder(b -> {
                    long hash = b.readLong();
                    int n = b.readVarInt();
                    if (n < 0 || n > MOST_PARTS) {
                        throw new IllegalArgumentException("A far ship's shape of " + n + " blocks");
                    }
                    short[] xyz = new short[n * 3];
                    int[] states = new int[n];
                    for (int i = 0; i < n; i++) {
                        xyz[i * 3] = b.readShort();
                        xyz[i * 3 + 1] = b.readShort();
                        xyz[i * 3 + 2] = b.readShort();
                        states[i] = b.readVarInt();
                    }
                    return new ShipShape(hash, xyz, states);
                })
                .consumerMainThread((m, c) -> rafasconquest.client.FarBodies.shape(m))
                .add();
        ch.messageBuilder(FarFeed.class, 139, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeVarInt(m.rows().length / FarFeed.ROW);
                    for (int i = 0; i < m.rows().length; i += FarFeed.ROW) {
                        for (int k = 0; k < 3; k++) {
                            b.writeLong(Double.doubleToRawLongBits(m.rows()[i + k])); // ids and hash, bit for bit
                        }
                        for (int k = 3; k < 6; k++) {
                            b.writeDouble(m.rows()[i + k]);
                        }
                        for (int k = 6; k < FarFeed.ROW; k++) {
                            b.writeFloat((float) m.rows()[i + k]);
                        }
                    }
                })
                .decoder(b -> {
                    int n = b.readVarInt();
                    if (n < 0 || n > MOST_BODIES) {
                        throw new IllegalArgumentException("A far ship feed of " + n + " bodies");
                    }
                    double[] rows = new double[n * FarFeed.ROW];
                    for (int i = 0; i < rows.length; i += FarFeed.ROW) {
                        for (int k = 0; k < 3; k++) {
                            rows[i + k] = Double.longBitsToDouble(b.readLong());
                        }
                        for (int k = 3; k < 6; k++) {
                            rows[i + k] = b.readDouble();
                        }
                        for (int k = 6; k < FarFeed.ROW; k++) {
                            rows[i + k] = b.readFloat();
                        }
                    }
                    return new FarFeed(rows);
                })
                .consumerMainThread((m, c) -> rafasconquest.client.FarBodies.feed(m))
                .add();
    }

    public static void shape(ServerPlayer player, ShipShape shape) {
        channel.send(player, shape);
    }

    public static void feed(ServerPlayer player, FarFeed feed) {
        channel.send(player, feed);
    }
}
