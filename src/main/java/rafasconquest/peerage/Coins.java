package rafasconquest.peerage;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rafasconquest.content.ConquestContent;

/**
 * The mod's money: copper, silver, gold and platinum coins, worth 1, 10, 100 and 1000 copper. Treasuries and bank
 * accounts count in copper; prices are said in gold (100 copper).
 */
public final class Coins {
    /** Each coin's worth in copper, in the order of {@link ConquestContent#COINS}. */
    static final long[] WORTH = {1, 10, 100, 1000};
    public static final int GOLD = 100;
    /** What one emerald of an old reward is worth now: a silver. */
    public static final int PER_EMERALD = 10;

    private Coins() {
    }

    static Item coin(int i) {
        return ConquestContent.COINS.get(i).get();
    }

    /** A stack's worth in copper, 0 if it is no coin. */
    static long worth(ItemStack stack) {
        for (int i = 0; i < WORTH.length; i++) {
            if (stack.is(coin(i))) {
                return WORTH[i] * stack.getCount();
            }
        }
        return 0;
    }

    /** Takes every coin the player carries; their worth in copper. */
    static long takeAll(ServerPlayer player) {
        long sum = 0;
        var inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            long w = worth(inv.getItem(slot));
            if (w > 0) {
                sum += w;
                inv.setItem(slot, ItemStack.EMPTY);
            }
        }
        return sum;
    }

    /** Takes up to {@code copper} worth of the player's coins, giving change; what was taken. */
    public static long take(ServerPlayer player, long copper) {
        long had = takeAll(player);
        long paid = Math.min(had, copper);
        give(player, had - paid);
        return paid;
    }

    /** Gives {@code copper} as the fewest coins, dropping what the inventory cannot hold. */
    public static void give(ServerPlayer player, long copper) {
        for (int i = WORTH.length - 1; i >= 0 && copper > 0; i--) {
            long n = copper / WORTH[i];
            copper -= n * WORTH[i];
            while (n > 0) {
                int put = (int) Math.min(n, 64);
                n -= put;
                ItemStack stack = new ItemStack(coin(i), put);
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
            }
        }
    }

    /** Copper as gold, to two places: "12.05 gold". */
    public static String describe(long copper) {
        return (copper < 0 ? "-" : "") + Math.abs(copper) / GOLD + "." + String.format("%02d", Math.abs(copper) % GOLD) + " gold";
    }
}
