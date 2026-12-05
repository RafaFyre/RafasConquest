package rafasconquest.client;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import rafasconquest.map.BaseMap;
import rafasconquest.people.Honours;
import rafasconquest.people.Person;
import rafasconquest.people.Personality;
import rafasconquest.people.Race;
import rafasconquest.people.Realm;
import rafasconquest.people.Stat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * A character's page, opened from a hold on the world map or a figure on a nation's page. Over their Nation Information View
 * ({@link NationInformationView}), the camera on them where they stand on the left (gliding there from wherever it was): their name
 * and title at the top, with their culture, faith, race, marriage, sex and age under it; their nation's banner on the
 * right; their traits, titles and feats as icons (hovering over one names it and says what it means); a description of
 * them, with their liege, friends and rivals; their skills; and their retainers (vassals) along the bottom. Any person
 * shown, in the view too, opens their own page; the arrow at the top left goes back, the cross closes every page.
 */
public class CharacterScreen extends Screen {
    private static final int TEXT = Portraits.TEXT;
    private static final int MUTED = Portraits.MUTED;
    private static final int GOLD = Portraits.GOLD;
    private static final int GOOD = 0xFF7FC97F;
    private static final int BAD = 0xFFE07A6A;
    private static final int LINK = 0xFFB8D8F8;
    /** Each skill's diamond, as the skills are ordered. */
    private static final int[] STAT_COLOURS = {0xFF3CC26A, 0xFFC01818, 0xFF3A6CC8, 0xFF7A48D8, 0xFFF0A020, 0xFFF4F4F4};
    private static final int BAR = 0xFF1C1D1F;
    private static final int BAR_EDGE = 0xFF555658;
    /** Where they stand on the screen (the middle of them), and how close the camera is: as tall as most of the screen. */
    private static final float MODEL_X = 0.199F;
    private static final float MODEL_Y = 0.62F;
    private static final float MODEL_ZOOM = 0.31F;

    private final Screen parent;
    private final BaseMap base;
    private final int index;
    /** Their view, with the camera on them (handed on from the page that opened this one, so it glides). */
    @Nullable
    private NationInformationView view;
    @Nullable
    private Portraits.Banner banner;
    private final List<Retainer> retainers = new ArrayList<>();
    private int unseenRetainers;
    /** Whether the bottom shows their retinue (else their vassals). */
    private boolean showRetinue;
    /** What can be hovered (icons) or clicked (people), laid out as the page is drawn. */
    private final List<Spot> spots = new ArrayList<>();

    /** A vassal standing along the bottom: their index, where their feet are, how big, and their model. */
    private record Retainer(int person, int x, int feet, int scale, @Nullable AbstractRecruitEntity entity) {
        boolean contains(double mx, double my) {
            return Math.abs(mx - x) <= scale / 2.0 && my >= feet - scale * 2 && my <= feet;
        }
    }

    /** A place on the page: hovering shows its name and description; if it is a person, a click opens their page. */
    private record Spot(int x, int y, int w, int h, String name, String description, int person) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public CharacterScreen(Screen parent, BaseMap base, int index) {
        this(parent, base, index, null);
    }

    public CharacterScreen(Screen parent, BaseMap base, int index, @Nullable NationInformationView view) {
        super(Component.literal(base.realm().people().get(index).name()));
        this.parent = parent;
        this.base = base;
        this.index = index;
        this.view = view;
    }

    /**
     * What a character is called with their hold: "Duke Aldric Valcourt of Shukai", with their sword title after it if
     * their prowess earns one ("..., Sword Saint"). A sanctum's ruler is styled by their sword title alone.
     */
    public static String styled(BaseMap base, Person p) {
        return rafasconquest.peerage.Names.styled(base, p);
    }

    @Override
    protected void init() {
        Portraits.buttons(this, width, this::onClose, this::addRenderableWidget);
        // Vassals or retinue along the bottom: this swaps them.
        addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.literal(showRetinue ? "Show vassals" : "Show retinue"), b -> {
            showRetinue = !showRetinue;
            rebuildWidgets();
        }).bounds((int) (width * 0.333) + 70, (int) (height * 0.726) - 5, 80, 16).build());
        Person p = base.realm().people().get(index);
        NationInformationView shown = NationInformationView.of(base, index, view);
        boolean fresh = shown != view;
        view = shown;
        view.showPerson(index, MODEL_X, MODEL_Y, MODEL_ZOOM);
        if (fresh) {
            view.arrive();
        }
        banner = p.nation() >= 0 ? new Portraits.Banner(minecraft, base.nations().get(p.nation()).id()) : null;
        layOutRetainers();
    }

    /** The vassals, most powerful first, along the bottom between the description and the banner. */
    private void layOutRetainers() {
        retainers.clear();
        Realm realm = base.realm();
        List<Integer> vassals;
        if (showRetinue) {
            vassals = rafasconquest.peerage.Retinues.of(base, index); // in their order: a Sword God first, then the best fighters
        } else {
            vassals = new ArrayList<>(realm.vassals(index));
            vassals.sort(Comparator.comparingInt((Integer i) -> NationScreen.power(realm, i)).reversed());
        }
        int scale = Math.max(10, (int) (height * 0.17 / 1.95));
        int spacing = Math.max(scale * 2, (int) (width * 0.15));
        int feet = (int) (height * 0.955);
        int x = (int) (width * 0.427);
        int shown = 0;
        for (int v : vassals) {
            if (x > width * 0.80) {
                break;
            }
            retainers.add(new Retainer(v, x, feet, scale, Portraits.model(minecraft, base, v)));
            x += spacing;
            shown++;
        }
        unseenRetainers = vassals.size() - shown;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        view.render(g, width, height, mouseX, mouseY, partialTick);
        // The view shows plainly behind them on the left, dimmed behind the page on the right.
        g.fill((int) (width * 0.31), 0, width, height, 0xC8000000 | view.sky() & 0xFFFFFF);
        spots.clear();
        Realm realm = base.realm();
        Person p = realm.people().get(index);
        BaseMap.Nation nation = p.nation() >= 0 ? base.nations().get(p.nation()) : null;
        boolean ruler = nation != null && realm.ruler(p.nation()) == index;
        String place = base.names().get(p.hold().province());

        // The name, in its box.
        int nameX = (int) (width * 0.103);
        int nameY = (int) (height * 0.027);
        int nameW = (int) (width * 0.43);
        int nameH = Math.max(16, (int) (height * 0.074));
        Portraits.box(g, nameX, nameY, nameW, nameH);
        String name = header(p, nation, ruler, place, base.titles().rank(p.hold().province()));
        float size = Math.min(1.5F, (nameW - 10F) / Math.max(1, font.width(name)));
        g.pose().pushPose();
        g.pose().translate(nameX + nameW / 2F - font.width(name) * size / 2, nameY + nameH / 2F - 4 * size, 0);
        g.pose().scale(size, size, 1);
        g.drawString(font, name, 0, 0, TEXT, false);
        g.pose().popPose();

        // Under it, who they are.
        int infoY = (int) (height * 0.125);
        int x = (int) (width * 0.143);
        String faith = realm.faiths().get(p.faith()).name();
        boolean ownFaith = nation == null || realm.nationFaith()[p.nation()] == p.faith();
        String hold = realm.holdName(p.hold().province());
        rafasconquest.core.TitleMap.Tier seated = base.titles().seatOf(p.hold().province());
        if (!hold.isEmpty() && seated != null && p.hold().kind() != Person.Kind.LORD && p.hold().kind() != Person.Kind.RETAINER) {
            int fief = base.titles().fief(p.hold().province()).size();
            x = info(g, x, infoY, hold, "character/hold", "Hold", "Holds " + hold + ", seat of the " + base.titleName(seated, p.hold().province())
                    + ": a fief of " + fief + (fief == 1 ? " province." : " provinces."));
        }
        x = info(g, x, infoY, realm.cultures().get(p.culture()).name(), Portraits.iconKey("culture", realm.cultures().get(p.culture()).homeland()), "Culture", "Of the " + realm.cultures().get(p.culture()).name()
                + " culture, of the " + realm.cultures().get(p.culture()).homeland().title().toLowerCase(Locale.ROOT) + " lands."
                + (realm.cultures().get(p.culture()).rooted() ? " They put down roots: taking a greater hold, they keep its family there and marry it into their own."
                : " They don't put down roots: taking a greater hold, they move in and put its family out."));
        x = info(g, x, infoY, faith, Portraits.faithIcon(realm.faiths().get(p.faith())), "Faith", ownFaith ? "Keeps the faith of " + faith + "."
                : "Keeps the faith of " + faith + ", not the nation's (" + realm.faiths().get(realm.nationFaith()[p.nation()]).name() + ").");
        Race race = Race.values()[p.race()];
        x = info(g, x, infoY, race.title(), Portraits.iconKey("race", race), "Race", "Of the " + race.title() + ", the people of the "
                + race.homeland().title().toLowerCase(Locale.ROOT) + " lands.");
        String spouse = p.spouse() >= 0 && p.spouse() < realm.people().size() ? realm.people().get(p.spouse()).name() : null;
        x = p.married(realm.people()) ? info(g, x, infoY, "Married", "character/married", "Marriage", "Married to " + spouse + ".")
                : spouse != null ? info(g, x, infoY, p.female() ? "Widow" : "Widower", "character/widowed", "Marriage", "Widowed: " + spouse + " has died.")
                : info(g, x, infoY, "Unmarried", "character/unmarried", "Marriage", "Not married.");
        info(g, x, infoY, (p.female() ? "Female, " : "Male, ") + p.age(), p.female() ? "character/female" : "character/male", "Age", p.age() + " years old.");

        // They stand in the Nation Information View on the left (drawn above); their nation's banner on the right.
        int bannerX = (int) (width * 0.853);
        int bannerW = (int) (width * 0.077);
        int bannerH = (int) (height * 0.398);
        if (banner != null) {
            banner.draw(g, bannerX, nameY, bannerW, bannerH);
        }

        // Traits, titles and feats: an icon each.
        int icon = Math.max(10, (int) (height * 0.047));
        int gap = Math.max(3, icon / 3);
        int middleX = (int) (width * 0.333);
        int rightX = (int) (width * 0.57);
        label(g, "TRAITS", middleX, (int) (height * 0.165));
        int iy = (int) (height * 0.186);
        for (int i = 0; i < p.traits().size(); i++) {
            Personality t = p.traits().get(i);
            square(g, Portraits.iconKey("traits", t), middleX + i * (icon + gap), iy, icon, new Spot(middleX + i * (icon + gap), iy, icon, icon, t.title(), t.description(), -1), mouseX, mouseY);
        }
        label(g, "TITLES", rightX, (int) (height * 0.037));
        List<Honours.Honour> titles = Honours.titles(p, base.titles().seatOf(p.hold().province()), place, nation == null ? null : nation.name(), ruler);
        iy = (int) (height * 0.057);
        for (int i = 0; i < titles.size(); i++) {
            Honours.Honour h = titles.get(i);
            square(g, h.icon(), rightX + i * (icon + gap), iy, icon, new Spot(rightX + i * (icon + gap), iy, icon, icon, h.name(), h.description(), -1), mouseX, mouseY);
        }
        if (titles.isEmpty()) {
            g.drawString(font, "None", rightX, iy + icon / 2 - 4, MUTED, false);
        }
        label(g, "FEATS", rightX, (int) (height * 0.122));
        List<Honours.Honour> feats = Honours.feats(p);
        iy = (int) (height * 0.138);
        for (int i = 0; i < feats.size(); i++) {
            Honours.Honour h = feats.get(i);
            Spot spot = new Spot(rightX + i * (icon + gap), iy, icon, icon, h.name(), h.description(), -1);
            spots.add(spot);
            Portraits.icon(g, h.icon(), spot.x(), iy, icon);
        }
        if (feats.isEmpty()) {
            g.drawString(font, "None yet", rightX, iy + icon / 2 - 4, MUTED, false);
        }

        // The description, with the people around them.
        label(g, "DESCRIPTION", middleX, (int) (height * 0.247));
        int boxTop = (int) (height * 0.274);
        int boxBottom = (int) (height * 0.703);
        int descW = (int) (width * 0.552) - middleX;
        Portraits.box(g, middleX, boxTop, descW, boxBottom - boxTop);
        g.enableScissor(middleX + 1, boxTop + 1, middleX + descW - 1, boxBottom - 1);
        describe(g, p, nation, place, middleX + 6, boxTop + 6, descW - 12, mouseX, mouseY);
        g.disableScissor();

        // The skills.
        label(g, "STATS", rightX, (int) (height * 0.206));
        int statsTop = (int) (height * 0.227);
        int statsW = (int) (width * 0.809) - rightX;
        Portraits.box(g, rightX, statsTop, statsW, boxBottom - statsTop);
        int row = (boxBottom - statsTop - 8) / Stat.values().length;
        int sy = statsTop + 6;
        for (Stat s : Stat.values()) {
            int v = p.stat(s);
            String tier = s == Stat.PROWESS ? Stat.superhumanTier(v) : "";
            int r = Math.max(4, Math.min(8, row / 3));
            Portraits.icon(g, Portraits.iconKey("stats", s), rightX + 8, sy + row / 2 - 1 - r, 2 * r + 1);
            int textX = rightX + 16 + 2 * r;
            g.drawString(font, s.title().toUpperCase(Locale.ROOT), textX, sy + 1, TEXT, false);
            String value = v + " / " + s.max() + (tier.isEmpty() ? "" : "  " + tier);
            g.drawString(font, value, rightX + statsW - 10 - font.width(value), sy + 1, tier.isEmpty() ? MUTED : GOLD, false);
            int barY = sy + 11;
            int barW = rightX + statsW - 10 - textX;
            int barH = Math.max(4, Math.min(8, row - 14));
            g.fill(textX, barY, textX + barW, barY + barH, BAR);
            g.renderOutline(textX, barY, barW, barH, BAR_EDGE);
            g.fill(textX + 1, barY + 1, textX + 1 + (barW - 2) * v / s.max(), barY + barH - 1, tier.isEmpty() ? STAT_COLOURS[s.ordinal()] : GOLD);
            sy += row;
        }

        // The retainers, along the bottom.
        label(g, showRetinue ? "RETINUE (" + rafasconquest.peerage.Retinues.size(rafasconquest.peerage.Retinues.level(base.realm(), index)) + ")" : "VASSALS",
                middleX, (int) (height * 0.726));
        Retainer hovered = null;
        for (Retainer r : retainers) {
            if (r.contains(mouseX, mouseY)) {
                hovered = r;
            }
            if (r.entity() != null) {
                Portraits.animate(r.entity());
                BattleScreen.inventoryFigure(g, r.x(), r.feet(), (int) r.scale(), mouseX, mouseY, r.entity());
            }
        }
        if (retainers.isEmpty()) {
            g.drawString(font, "None", middleX, (int) (height * 0.726) + 12, MUTED, false);
        }
        if (unseenRetainers > 0) {
            String more = "and " + unseenRetainers + " more";
            g.drawString(font, more, (int) (width * 0.82), height - 12, MUTED, false);
        }

        for (net.minecraft.client.gui.components.Renderable widget : renderables) { // the widgets only: 1.21 Screen.render would paint the background over what is drawn above
            widget.render(g, mouseX, mouseY, partialTick);
        }

        // What the mouse is over, named while it stays there.
        if (hovered != null) {
            Person v = realm.people().get(hovered.person());
            g.renderComponentTooltip(font, List.of(Component.literal(styled(base, v)),
                    Component.literal("What they think of " + p.given() + ": " + signed(realm.opinion(hovered.person(), index)) + " (click)")
                            .withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
            return;
        }
        for (Spot s : spots) {
            if (s.contains(mouseX, mouseY)) {
                List<FormattedCharSequence> lines = new ArrayList<>();
                lines.add(Component.literal(s.name()).withStyle(ChatFormatting.GOLD).getVisualOrderText());
                lines.addAll(font.split(Component.literal(s.description()), 200));
                g.renderTooltip(font, lines, mouseX, mouseY);
                return;
            }
        }
    }

    /** "EMPRESS CALANTHE OF ULDARESH": their title, given name and where they hold; a sanctum's ruler by their sword. */
    private static String header(Person p, @Nullable BaseMap.Nation nation, boolean ruler, String place, @Nullable rafasconquest.core.TitleMap.Tier rank) {
        String sword = Stat.superhumanTier(p.stat(Stat.PROWESS));
        String title = nation != null && nation.sanctum() && ruler && !sword.isEmpty() ? sword
                : Realm.title(p, rank);
        String where = ruler && nation != null && !nation.sanctum()
                ? nation.name().endsWith(" Empire") ? nation.name().substring(0, nation.name().length() - " Empire".length()) : nation.name()
                : place;
        return (title + " " + p.given() + " of " + where).toUpperCase(Locale.ROOT);
    }

    /** One of the items under the name: an icon and a word; returns where the next goes. */
    private int info(GuiGraphics g, int x, int y, String text, String icon, String what, String description) {
        String shown = text.toUpperCase(Locale.ROOT);
        Portraits.icon(g, icon, x, y - 1, 11);
        g.drawString(font, shown, x + 15, y, TEXT, false);
        int w = 15 + font.width(shown);
        spots.add(new Spot(x, y - 2, w, 12, what, description, -1));
        return x + w + 14;
    }

    private void label(GuiGraphics g, String text, int x, int y) {
        g.drawString(font, text, x, y, TEXT, false);
    }

    /** A square icon, outlined while hovered. */
    private void square(GuiGraphics g, String icon, int x, int y, int size, Spot spot, int mouseX, int mouseY) {
        spots.add(spot);
        Portraits.icon(g, icon, x, y, size);
        if (spot.contains(mouseX, mouseY)) {
            g.renderOutline(x - 1, y - 1, size + 2, size + 2, 0xFFE8FCFF);
        }
    }

    /** Who they are, in words, then their liege, friends and rivals as names to click, each with what they think of them. */
    private void describe(GuiGraphics g, Person p, @Nullable BaseMap.Nation nation, String place, int x, int y, int w, int mouseX, int mouseY) {
        Realm realm = base.realm();
        StringBuilder text = new StringBuilder(p.name()).append(' ').append(hold(p)).append(' ').append(place);
        text.append(nation != null ? ", serving " + nation.name() + "." : ", answering to no nation.");
        String sword = Stat.superhumanTier(p.stat(Stat.PROWESS));
        if (!sword.isEmpty()) {
            text.append(" A ").append(sword).append(": ").append(Stat.superhumanMeaning(p.stat(Stat.PROWESS))).append('.');
        }
        int owner = base.holders()[p.hold().province()];
        if (p.nation() >= 0 && owner != p.nation()) {
            text.append(" Lost ").append(place).append(owner >= 0 ? " to " + base.nations().get(owner).name() : "").append(" in war.");
        }
        int school = realm.organizationOf(index);
        if (school >= 0) {
            rafasconquest.people.Organization o = realm.organizations().get(school);
            text.append(o.head() == index ? " Heads the " : " Trained at the ").append(o.name()).append('.');
        }
        if (p.away()) {
            text.append(" Away from ").append(place).append('.');
        }
        String fate = ClientPeerage.fate(p.hold().province());
        String successor = ClientPeerage.holder(p.hold().province());
        if (fate != null || successor != null) {
            text.append(' ').append("died".equals(fate) ? "Died" : "dismissed".equals(fate) ? "Dismissed" : "No longer holds it")
                    .append(successor != null ? "; it is now held by " + successor : "").append('.');
        }
        for (FormattedCharSequence line : font.split(Component.literal(text.toString()), w)) {
            g.drawString(font, line, x, y, TEXT, false);
            y += 10;
        }
        y += 4;
        if (p.liege() >= 0) {
            y = people(g, p.hold().kind().heir() ? "Heir to" : "Liege", List.of(p.liege()), x, y, w, mouseX, mouseY);
        }
        if (p.spouse() >= 0) {
            y = people(g, p.married(realm.people()) ? "Spouse" : "Late spouse", List.of(p.spouse()), x, y, w, mouseX, mouseY);
        }
        y = people(g, "Line of succession", realm.line(index), x, y, w, mouseX, mouseY);
        y = people(g, "Friends", realm.bonded(index, Realm.Bond.Kind.FRIEND), x, y, w, mouseX, mouseY);
        y = people(g, "Rivals", realm.bonded(index, Realm.Bond.Kind.RIVAL), x, y, w, mouseX, mouseY);
        // Hooks, both ways: those they know a secret of or are owed a favour by, and those who have such a hold on them.
        List<rafasconquest.people.Hook> hooks = ClientPolitics.succession().hooks(realm.people());
        for (rafasconquest.people.Hook.Kind kind : rafasconquest.people.Hook.Kind.values()) {
            List<Integer> on = hooks.stream().filter(h -> h.kind() == kind && h.holder() == index).map(rafasconquest.people.Hook::target).toList();
            List<Integer> by = hooks.stream().filter(h -> h.kind() == kind && h.target() == index).map(rafasconquest.people.Hook::holder).toList();
            y = people(g, kind == rafasconquest.people.Hook.Kind.SECRET ? "Knows a secret of" : "Is owed a favour by", on, x, y, w, mouseX, mouseY);
            y = people(g, kind == rafasconquest.people.Hook.Kind.SECRET ? "Their secret is known to" : "Owes a favour to", by, x, y, w, mouseX, mouseY);
        }
    }

    /** A heading and a name to click for each person, with what this character thinks of them. */
    private int people(GuiGraphics g, String heading, List<Integer> who, int x, int y, int w, int mouseX, int mouseY) {
        if (who.isEmpty()) {
            return y;
        }
        g.drawString(font, heading, x, y, MUTED, false);
        y += 10;
        for (int other : who) {
            Person o = base.realm().people().get(other);
            int opinion = base.realm().opinion(index, other);
            String score = signed(opinion);
            String name = font.plainSubstrByWidth(o.name(), w - 8 - font.width(score) - 6);
            Spot spot = new Spot(x + 6, y - 1, font.width(name), 10, styled(base, o), "What " + base.realm().people().get(index).given()
                    + " thinks of them: " + score + ". Click to see their page.", other);
            spots.add(spot);
            boolean over = spot.contains(mouseX, mouseY);
            g.drawString(font, Component.literal(name).withStyle(over ? ChatFormatting.UNDERLINE : ChatFormatting.RESET), x + 6, y, LINK, false);
            g.drawString(font, score, x + w - font.width(score), y, opinion > 0 ? GOOD : opinion < 0 ? BAD : MUTED, false);
            y += 10;
        }
        return y + 3;
    }

    private static String signed(int value) {
        return (value > 0 ? "+" : "") + value;
    }

    private static String hold(Person p) {
        return switch (p.hold().kind()) {
            case CAPITAL -> "holds the capital,";
            case CITY -> "holds the city of";
            case TOWN -> "holds the town of";
            case CASTLE -> "holds the castle of";
            case LORD -> "lord of the city of";
            case RETAINER -> "lives at the sanctum of";
            case CHILD -> "a child of the holder of";
            case SIBLING -> "a sibling of the holder of";
            case SPOUSE -> "married to the holder of";
            case EXILE -> "was put out of";
            case DEAD -> "is dead; they lived at";
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            // Someone else in the view, where it shows plainly on the left.
            int other = mouseX < width * 0.31 ? view.pick(mouseX, mouseY) : -1;
            if (other >= 0 && other != index) {
                minecraft.setScreen(new CharacterScreen(this, base, other, view));
                return true;
            }
            for (Retainer r : retainers) {
                if (r.contains(mouseX, mouseY)) {
                    minecraft.setScreen(new CharacterScreen(this, base, r.person(), view));
                    return true;
                }
            }
            for (Spot s : spots) {
                if (s.person() >= 0 && s.contains(mouseX, mouseY)) {
                    minecraft.setScreen(new CharacterScreen(this, base, s.person(), view));
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
