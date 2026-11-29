package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.worldgen.ConquestRuntime;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Money in and out: at a Treasury block anyone keeps their own bank account (coins in, coins out) and pays the city
 * it stands in; a city's holder also puts coins into, or takes them from, the city's treasury, there or from the
 * city manager.
 */
public final class Treasury {
    /** Bank: coins in, out; pay the city from the account. City (holder only): coins in, out. */
    public static final char BANK_IN = 'D';
    public static final char BANK_OUT = 'W';
    public static final char PAY_CITY = 'P';
    public static final char CITY_IN = 'd';
    public static final char CITY_OUT = 'w';
    public static final char OPEN = 'o';
    /** How near the Treasury block a player must stand to bank at it. */
    private static final double REACH = 8;

    /** The Treasury block each player last opened. */
    private static final Map<UUID, BlockPos> AT = new HashMap<>();

    private Treasury() {
    }

    /** A player right-clicks a Treasury block. */
    public static void openAt(ServerPlayer player, BlockPos pos) {
        AT.put(player.getUUID(), pos.immutable());
        send(player, provinceAt(pos), true);
    }

    /** The city seating the province {@code pos} is in, or -1. */
    private static int provinceAt(BlockPos pos) {
        BaseMap map = ConquestRuntime.map();
        int province = map == null ? -1 : map.provinceIndexAt(pos.getX(), pos.getZ());
        return province >= 0 && CityStock.city(province) != null ? province : -1;
    }

    /** The Treasury block the player stands at, or null if they have walked off or it is gone. */
    @Nullable
    private static BlockPos at(ServerPlayer player) {
        BlockPos pos = AT.get(player.getUUID());
        return pos != null && player.position().closerThan(pos.getCenter(), REACH)
                && player.serverLevel().getBlockState(pos).is(rafasconquest.content.ConquestContent.TREASURY.get()) ? pos : null;
    }

    private static boolean holds(ServerPlayer player, int province) {
        return province >= 0 && Peerage.get(player.server).of(player.getUUID()).hold == province;
    }

    /** Does what the player asked: {@code amount} in copper for the "out" and "pay" actions. */
    public static void act(ServerPlayer player, int province, char action, long amount) {
        BlockPos pos = at(player);
        if (pos != null && (action == BANK_IN || action == BANK_OUT || action == PAY_CITY || province < 0)) {
            province = provinceAt(pos); // at the block, it is that city's
        }
        Peerage peerage = Peerage.get(player.server);
        Peerage.Peer peer = peerage.of(player.getUUID());
        amount = Math.max(0, amount);
        String said = null;
        switch (action) {
            case BANK_IN -> {
                if (pos != null) {
                    long in = Coins.takeAll(player);
                    peer.bank += in;
                    said = in == 0 ? "You carry no coins." : "Banked " + Coins.describe(in) + ".";
                }
            }
            case BANK_OUT -> {
                if (pos != null) {
                    long out = Math.min(amount, peer.bank);
                    peer.bank -= out;
                    Coins.give(player, out);
                }
            }
            case PAY_CITY -> {
                if (pos != null && province >= 0) {
                    long paid = Math.min(amount, peer.bank);
                    peer.bank -= paid;
                    CityStock.addTreasury(player.server, province, paid);
                    said = "You paid " + Coins.describe(paid) + " to the city.";
                }
            }
            case CITY_IN -> {
                if (holds(player, province)) {
                    long in = Coins.takeAll(player);
                    CityStock.addTreasury(player.server, province, in);
                    said = in == 0 ? "You carry no coins." : "Put " + Coins.describe(in) + " into the treasury.";
                }
            }
            case CITY_OUT -> {
                if (holds(player, province)) {
                    long out = Math.min(amount, Math.max(0, CityStock.treasury(player.server, province))); // nothing out of a debt
                    CityStock.addTreasury(player.server, province, -out);
                    Coins.give(player, out);
                }
            }
            default -> {
            }
        }
        peerage.changed();
        if (said != null) {
            player.sendSystemMessage(Component.literal(said));
        }
        send(player, province, pos != null);
    }

    private static void send(ServerPlayer player, int province, boolean atBlock) {
        BaseMap map = ConquestRuntime.map();
        String name = province < 0 || map == null ? "" : map.names().get(province);
        boolean owner = holds(player, province);
        ConquestNetwork.treasuryView(player, new ConquestNetwork.TreasuryView(province, name, atBlock, owner,
                Peerage.get(player.server).of(player.getUUID()).bank, owner ? CityStock.treasury(player.server, province) : 0));
    }

    /** Per world. */
    public static void clear() {
        AT.clear();
    }
}
