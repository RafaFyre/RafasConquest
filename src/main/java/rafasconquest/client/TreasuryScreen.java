package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.Coins;
import rafasconquest.peerage.Treasury;

/**
 * A treasury's window: at a Treasury block, the player's own account (coins in and out) and paying the city; for the
 * city's holder, also the city's treasury (coins in and out). Redrawn on each word from the server.
 */
public class TreasuryScreen extends Screen {
    private static final int W = 300;
    /** Amounts offered, in copper: a silver, a gold, a platinum, ten platinum. */
    private static final long[] OUT = {10, 100, 1000, 10000};
    private static final String[] OUT_NAMES = {"1 silver", "1 gold", "1 platinum", "10 platinum"};
    /** Payments to the city offered, in copper: 1, 10 and 100 gold. */
    private static final long[] PAY = {100, 1000, 10000};
    private static final String[] PAY_NAMES = {"1 gold", "10 gold", "100 gold"};

    @Nullable
    private final Screen parent;
    private ConquestNetwork.TreasuryView view;

    private TreasuryScreen(@Nullable Screen parent, ConquestNetwork.TreasuryView view) {
        super(Component.literal("Treasury"));
        this.parent = parent;
        this.view = view;
    }

    /** The server's word: opens the window, or redraws it if open. */
    public static void show(ConquestNetwork.TreasuryView view) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TreasuryScreen open) {
            open.view = view;
            open.rebuildWidgets();
        } else if (mc.screen instanceof CityManagerScreen city) {
            city.over(new TreasuryScreen(city, view));
        } else {
            mc.setScreen(new TreasuryScreen(null, view));
        }
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return Math.max(10, height / 2 - 110);
    }

    /** Where the city's treasury starts: under the account, if shown. */
    private int cityTop() {
        return top() + (view.atBlock() ? 140 : 18);
    }

    @Override
    protected void init() {
        int x = left();
        int y = top();
        if (view.atBlock()) {
            button(x, y + 30, W, "Bank all your coins", Treasury.BANK_IN, 0);
            row(x, y + 66, OUT, OUT_NAMES, Treasury.BANK_OUT);
            if (view.province() >= 0) {
                row(x, y + 102, PAY, PAY_NAMES, Treasury.PAY_CITY);
            }
        }
        if (view.owner()) {
            int cy = cityTop();
            button(x, cy + 14, W, "Put all your coins in the city's treasury", Treasury.CITY_IN, 0);
            row(x, cy + 50, OUT, OUT_NAMES, Treasury.CITY_OUT);
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds((width - 80) / 2, height - 30, 80, 20).build());
    }

    private void row(int x, int y, long[] amounts, String[] names, char action) {
        int w = W / amounts.length;
        for (int i = 0; i < amounts.length; i++) {
            button(x + i * w, y, w - 2, names[i], action, amounts[i]);
        }
    }

    private void button(int x, int y, int w, String label, char action, long copper) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> ConquestNetwork.treasuryAct(view.province(), action, copper))
                .bounds(x, y, w, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = left();
        int y = top();
        g.drawCenteredString(font, view.province() >= 0 ? "Treasury of " + view.name() : "Treasury", width / 2, y, 0xE0B040);
        if (view.atBlock()) {
            g.drawString(font, "Your account: " + Coins.describe(view.bank()), x, y + 16, 0xFFFFFF);
            g.drawString(font, "Take out of your account:", x, y + 56, 0xA0A0A0);
            if (view.province() >= 0) {
                g.drawString(font, "Pay the city from your account:", x, y + 92, 0xA0A0A0);
            }
        }
        if (view.owner()) {
            int cy = cityTop();
            g.drawString(font, "The city's treasury: " + Coins.describe(view.city()) + (view.city() < 0 ? " (in debt)" : ""), x, cy,
                    view.city() < 0 ? 0xE05050 : 0xFFFFFF);
            g.drawString(font, "Take out of the treasury:", x, cy + 40, 0xA0A0A0);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
