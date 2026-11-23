package rafasconquest.peerage;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import rafasconquest.tech.IdeaTree;

import java.util.List;
import java.util.Map;

/**
 * A city's ideas, after Frostpunk 2: an idea is developed, a technology's way is then researched, and a way is put in
 * force by decree (a law's ways skip research; one way of a law is in force at once). One idea or way in hand at a time,
 * sped by each built hall of learning. Kept in the city's {@link CityStock.Stock}.
 */
public final class CityIdeas {
    public static final char DEVELOP = 'd';
    public static final char RESEARCH = 'r';
    public static final char DECREE = 'k';
    /** Ticks to develop an idea and to research a way, per tier (column) of the tree, before halls of learning speed it. */
    public static final int DEVELOP_TICKS = 20 * 20;
    public static final int RESEARCH_TICKS = 20 * 40;
    /** Gold to research a way, per tier. */
    public static final int RESEARCH_GOLD = 25;
    /** The special buildings that speed ideas: each built one adds the base speed again. */
    public static final List<String> LEARNING = List.of("Schoolhouse", "Library", "Grand Library", "University", "College of Engineering",
            "College of Navigation", "College of Masonry", "College of Blackpowder", "College of Steam", "Research Institute");

    private CityIdeas() {
    }

    /** A player orders {@code action} on an idea (develop) or a way key (research, decree) in the city seating {@code province}: only their own. */
    public static void act(ServerPlayer player, int province, char action, String key) {
        rafasconquest.core.SeatCities.City c = CityStock.city(province);
        if (c == null || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = CityStock.get(player.server);
        CityStock.Stock s = data.stock(province);
        String problem = switch (action) {
            case DEVELOP -> develop(s, key);
            case RESEARCH -> research(s, c, key);
            case DECREE -> decree(s, c, key);
            default -> "Unknown order";
        };
        if (problem != null) {
            player.sendSystemMessage(Component.literal(problem + "."));
        }
        data.setDirty();
        CityStock.send(player, province);
    }

    private static String develop(CityStock.Stock s, String id) {
        IdeaTree.Idea i = IdeaTree.get(id);
        if (i == null || s.developed.contains(id)) {
            return i == null ? "No such idea" : i.name() + " is already developed";
        }
        if (!s.developed.containsAll(i.needs().stream().filter(n -> IdeaTree.get(n) != null).toList())) {
            return i.name() + " needs the ideas before it developed first";
        }
        if (s.task != null) {
            return "The city is busy with " + taskName(s.task);
        }
        start(s, id, DEVELOP_TICKS * i.tier());
        return null;
    }

    private static String research(CityStock.Stock s, rafasconquest.core.SeatCities.City c, String way) {
        IdeaTree.Idea i = IdeaTree.ofWay(way);
        if (i == null || i.law() || !s.developed.contains(i.id()) || s.researched.contains(way)) {
            return i == null ? "No such way" : i.law() ? "A law has nothing to research" : s.researched.contains(way) ? "Already researched"
                    : i.name() + " must be developed first";
        }
        if (s.task != null) {
            return "The city is busy with " + taskName(s.task);
        }
        int gold = RESEARCH_GOLD * i.tier();
        if (s.res[CityStock.Resource.GOLD.ordinal()] < gold) {
            return "Researching " + IdeaTree.wayName(way) + " needs " + gold + " gold";
        }
        s.res[CityStock.Resource.GOLD.ordinal()] -= gold;
        start(s, way, RESEARCH_TICKS * i.tier());
        CityApproval.way(s, c, way, CityApproval.RESEARCHED);
        return null;
    }

    private static String decree(CityStock.Stock s, rafasconquest.core.SeatCities.City c, String way) {
        IdeaTree.Idea i = IdeaTree.ofWay(way);
        if (i == null || !s.developed.contains(i.id())) {
            return i == null ? "No such way" : i.name() + " must be developed first";
        }
        if (s.decreed.contains(way)) {
            return IdeaTree.wayName(way) + " is already in force";
        }
        if (!i.law() && !s.researched.contains(way)) {
            return IdeaTree.wayName(way) + " must be researched first";
        }
        if (i.law()) { // one way of a law at a time: the new decree repeals the old
            for (int k = 0; k < i.ways().size(); k++) {
                s.decreed.remove(i.way(k));
            }
        }
        if (s.decreed.add(way)) {
            CityApproval.way(s, c, way, CityApproval.DECREED);
        }
        return null;
    }

    private static void start(CityStock.Stock s, String task, int ticks) {
        s.task = task;
        s.taskTotal = ticks;
        s.taskLeft = ticks;
    }

    /** The Units tab idea for a unit card, by the card's id: "unit_" and the id. */
    public static String unitIdea(String card) {
        return "unit_" + card;
    }

    /**
     * Why a city may not muster a unit card, or null if it may: a card the Units tab names is free when its idea needs
     * nothing (a root of the tree), else once its way is decreed; cards the tree does not name are always free.
     */
    @org.jetbrains.annotations.Nullable
    static String unitLock(CityStock.Stock s, String card) {
        IdeaTree.Idea i = IdeaTree.get(unitIdea(card));
        if (i == null || i.needs().isEmpty() || s.decreed.contains(i.way(0))) {
            return null;
        }
        return "Decree " + i.ways().get(0) + " first (Idea Tree, Units)";
    }

    /** An idea's or way's name, for messages. */
    public static String taskName(String task) {
        if (task.indexOf(':') >= 0) {
            return IdeaTree.wayName(task);
        }
        IdeaTree.Idea i = IdeaTree.get(task);
        return i == null ? task : i.name();
    }

    /** How many times the base speed the city works on ideas: once, and once more per built hall of learning. */
    static int speed(CityStock.Stock s) {
        int n = 1;
        for (int k = 0; k < s.specials.size(); k++) {
            if (LEARNING.contains(s.specials.get(k).file()) && !s.specialBuilding.containsKey(k)) {
                n++;
            }
        }
        return n;
    }

    /** Works each city's idea or way in hand; called each server tick. */
    static void tick(MinecraftServer server, CityStock data) {
        for (Map.Entry<Integer, CityStock.Stock> e : data.cities.entrySet()) {
            CityStock.Stock s = e.getValue();
            if (s.task == null || s.riots) { // rioters work on no ideas
                continue;
            }
            s.taskLeft -= speed(s);
            if (s.taskLeft <= 0) {
                (s.task.indexOf(':') >= 0 ? s.researched : s.developed).add(s.task);
                String done = taskName(s.task);
                s.task = null;
                data.setDirty();
                CityManager.viewers(server, e.getKey()).forEach(pl -> {
                    pl.sendSystemMessage(Component.literal(done + " is ready."));
                    CityStock.send(pl, e.getKey());
                });
            } else if (server.getTickCount() % 20 == 0) {
                CityManager.viewers(server, e.getKey()).forEach(pl -> CityStock.send(pl, e.getKey())); // the progress bar, once a second
            }
        }
    }
}
