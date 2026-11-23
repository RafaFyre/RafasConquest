package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rafasconquest.bridge.CourtEnvoys;
import rafasconquest.core.SeatCities;
import rafasconquest.data.Dialogue;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.people.CityFactions;
import rafasconquest.worldgen.ConquestRuntime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * A day's court business: 3 to 5 issues ({@link CourtIssues}), the same for the city all day. For each, the people
 * involved come in at the great doors, walk up the rug and bow at the dais's foot; the Herald bids them state their
 * business; one rises and pleads, then the next. As they speak the envoys may speak up for a judgement their faction
 * favours; a third within {@link #CROWDED} seconds and the Herald silences them all for {@link #HUSHED} seconds, then
 * bids the petitioner go on. The player judges (the dialogue's options); the petitioners take it gladly or not, turn
 * and leave, and the next come in.
 */
final class CourtSession {
    private static final int MIN = 3;
    private static final int MAX = 5;
    private static final int START = 100;
    private static final int ARRIVE = 400;
    private static final int BOW = 40;
    private static final int EMOTE = 60;
    private static final int LEAVE = 300;
    private static final int GAP = 100;
    /** The chance an envoy speaks up after a petitioner's line, once {@link #HEARD_FIRST} of the plea has been heard. */
    private static final double INTERJECT = 0.225;
    /** The share of the petitioners' lines heard out before any envoy may speak up, rounded up to a whole line. */
    private static final double HEARD_FIRST = 0.8;
    private static final int CROWDED = 30;
    private static final int HUSHED = 60;
    /** How far into the day's issues each city's court has got, by "province:day". */
    private static final Map<String, Integer> DONE = new HashMap<>();
    private static final Map<UUID, CourtSession> SESSIONS = new HashMap<>();

    private enum Phase { WAIT, ARRIVE, BOW, PLEA, EMOTE, LEAVE, OVER }

    private final int province;
    private final BlockPos o;
    private final int size;
    private final CityFactions.Lineup lineup;
    private final String city;
    private final String dayKey;
    private final List<CourtIssues.Issue> issues;
    private final Random random;
    private int at;
    private Phase phase = Phase.WAIT;
    private int ticks;
    private final List<Entity> petitioners = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private Set<Integer> glad = Set.of();
    private final List<Boolean> angry = new ArrayList<>();
    /** The player left the issue's dialogue part way: the throne takes it up again ({@link #resume}). */
    private boolean paused;
    /** A word with someone in the hall is on screen, not the plea: leaving it pauses nothing. */
    private boolean chatting;

    private CourtSession(int province, BlockPos o, int size, CityFactions.Lineup lineup, String city, String dayKey, List<CourtIssues.Issue> issues, Random random) {
        this.province = province;
        this.o = o;
        this.size = size;
        this.lineup = lineup;
        this.city = city;
        this.dayKey = dayKey;
        this.issues = issues;
        this.random = random;
        this.at = DONE.getOrDefault(dayKey, 0);
    }

    /** Court opens for {@code player}: today's issues for the city, from where the day's court left off. */
    static void start(ServerPlayer player, int province, BlockPos o, int size) {
        BaseMap map = ConquestRuntime.map();
        SeatCities.City c = map == null ? null : map.cities().stream().filter(x -> x.province() == province).findFirst().orElse(null);
        if (c == null) {
            return;
        }
        String city = map.names().get(province);
        CityFactions.Lineup lineup = CityFactions.lineup(c, city);
        long day = player.server.overworld().getDayTime() / 24000L;
        Random pick = new Random(province * 1_000_003L + day * 7_919L);
        SESSIONS.put(player.getUUID(), new CourtSession(province, o, size, lineup, city, province + ":" + day, today(lineup, pick), new Random()));
    }

    static void stop(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 3 to 5 issues the city's groups allow, weighted, none twice. */
    private static List<CourtIssues.Issue> today(CityFactions.Lineup lineup, Random r) {
        Set<String> here = new HashSet<>();
        for (int g : lineup.groups()) {
            here.add(CourtIssues.KEYS.get(g));
        }
        List<CourtIssues.Issue> pool = new ArrayList<>(CourtIssues.all().stream().filter(i -> i.weight() > 0 && here.containsAll(i.needs())).toList());
        int n = Math.min(pool.size(), MIN + r.nextInt(MAX - MIN + 1));
        List<CourtIssues.Issue> picked = new ArrayList<>();
        while (picked.size() < n) {
            int total = pool.stream().mapToInt(CourtIssues.Issue::weight).sum();
            int roll = r.nextInt(total);
            for (CourtIssues.Issue i : pool) {
                roll -= i.weight();
                if (roll < 0) {
                    picked.add(i);
                    pool.remove(i);
                    break;
                }
            }
        }
        return picked;
    }

    static void tick(ServerPlayer player, ServerLevel court) {
        CourtSession s = SESSIONS.get(player.getUUID());
        if (s != null) {
            s.step(player, court);
        }
    }

    private void step(ServerPlayer player, ServerLevel court) {
        ticks++;
        switch (phase) {
            case WAIT -> {
                if (ticks >= (at == 0 ? START : GAP)) {
                    if (at >= issues.size()) {
                        say(player, court, List.of(herald(court, Dialogue.say("court.done"))));
                        phase = Phase.OVER;
                    } else {
                        bringIn(court);
                    }
                }
            }
            case ARRIVE -> {
                boolean all = true;
                for (int i = 0; i < petitioners.size(); i++) {
                    Vec3 to = CourtEnvoys.standAt(o, size, i, petitioners.size());
                    if (petitioners.get(i).position().distanceTo(to) > 1.2) {
                        all = false;
                    }
                }
                if (all || ticks >= ARRIVE) {
                    for (int i = 0; i < petitioners.size(); i++) {
                        CourtEnvoys.arrive(petitioners.get(i), CourtEnvoys.standAt(o, size, i, petitioners.size()));
                        CourtEnvoys.bow(petitioners.get(i), true);
                    }
                    next(Phase.BOW);
                }
            }
            case BOW -> {
                if (ticks >= BOW) {
                    petitioners.forEach(p -> CourtEnvoys.bow(p, false));
                    plead(player, court);
                    next(Phase.PLEA);
                }
            }
            case PLEA -> {
                // Waiting on the player's judgement.
            }
            case EMOTE -> {
                for (int i = 0; i < petitioners.size(); i++) {
                    CourtEnvoys.emote(petitioners.get(i), glad.contains(i + 1), angry.get(i), ticks);
                }
                if (ticks >= EMOTE) {
                    Vec3 door = new Vec3(o.getX() + size / 2 + 0.5, o.getY() + 1, o.getZ() + size + 3);
                    petitioners.forEach(p -> {
                        CourtEnvoys.bow(p, false);
                        CourtEnvoys.walk(p, door);
                    });
                    next(Phase.LEAVE);
                }
            }
            case LEAVE -> {
                petitioners.removeIf(p -> {
                    boolean out = p.getZ() > o.getZ() + size + 1 || ticks >= LEAVE;
                    if (out) {
                        p.discard();
                    }
                    return out;
                });
                if (petitioners.isEmpty()) {
                    at++;
                    DONE.put(dayKey, at);
                    next(Phase.WAIT);
                }
            }
            case OVER -> {
            }
        }
    }

    private void next(Phase p) {
        phase = p;
        ticks = 0;
    }

    private CourtIssues.Issue issue() {
        return issues.get(at);
    }

    /** The issue's people come in at the doors, named in the city's culture, and walk up to the throne. */
    private void bringIn(ServerLevel court) {
        petitioners.clear();
        names.clear();
        angry.clear();
        CourtIssues.Issue issue = issue();
        int n = issue.petitioners().size();
        for (int i = 0; i < n; i++) {
            CourtIssues.Petitioner p = issue.petitioners().get(i);
            String name = name();
            Entity e = CourtEnvoys.petitioner(court, o, size, lineup, p.look(), name, i, n, random.nextInt(15));
            if (e != null) {
                petitioners.add(e);
                names.add(name);
                angry.add(random.nextBoolean());
            }
        }
        if (petitioners.size() < n) { // someone could not be made: skip the issue
            petitioners.forEach(Entity::discard);
            petitioners.clear();
            at++;
            next(Phase.WAIT);
            return;
        }
        next(Phase.ARRIVE);
    }

    private String name() {
        String n = CourtEnvoys.name(province, random);
        return n == null ? "Petitioner" : n;
    }

    /**
     * The plea, as the dialogue's pages: the Herald's call, each petitioner's lines, and between lines the envoys
     * speaking up; the pages' times as the dialogue paces them, so "within 30 seconds" is as the player hears it.
     */
    private void plead(ServerPlayer player, ServerLevel court) {
        CourtIssues.Issue issue = issue();
        List<Talk.View> pages = new ArrayList<>();
        double t = 0;
        pages.add(herald(court, Dialogue.say("court.state", "ruler", player.getName().getString())));
        t += seconds(pages.get(0));
        List<Double> spoke = new ArrayList<>();
        double hushedUntil = -1;
        int lastEnvoy = -1;
        int lines = 0;
        for (int p = 0; p < petitioners.size(); p++) {
            lines += issue.petitioners().get(p).says().size();
        }
        int quietFor = heardFirst(lines);
        int heard = 0;
        for (int p = 0; p < petitioners.size(); p++) {
            List<String> says = issue.petitioners().get(p).says();
            for (int l = 0; l < says.size(); l++) {
                Talk.View page = petitioner(p, fill(says.get(l)));
                pages.add(page);
                t += seconds(page);
                heard++;
                if (heard < quietFor || t < hushedUntil || random.nextDouble() >= INTERJECT) {
                    continue;
                }
                Talk.View envoy = interjection(court, issue, lastEnvoy);
                if (envoy == null) {
                    continue;
                }
                lastEnvoy = envoy.entity();
                pages.add(envoy);
                t += seconds(envoy);
                double now = t;
                spoke.add(now);
                spoke.removeIf(when -> when < now - CROWDED);
                if (spoke.size() > 2) { // too many at once: the Herald calls for silence
                    Talk.View hush = herald(court, Dialogue.say("court.silence"));
                    pages.add(hush);
                    t += seconds(hush);
                    // Bid to go on with nothing left to say: they say so, and the Herald moves on.
                    List<Talk.View> after = l == says.size() - 1
                            ? List.of(petitioner(p, Dialogue.say("court.finished")), herald(court, Dialogue.say("court.understood")))
                            : List.of(herald(court, Dialogue.say("court.resume", "name", names.get(p))));
                    for (Talk.View v : after) {
                        pages.add(v);
                        t += seconds(v);
                    }
                    hushedUntil = t + HUSHED;
                    spoke.clear();
                }
            }
        }
        pages.add(judge(court, player));
        say(player, court, pages);
    }

    /** How many of a plea's {@code lines} are heard before an envoy may speak up: {@link #HEARD_FIRST} of them, rounded up. */
    static int heardFirst(int lines) {
        return (int) Math.ceil(lines * HEARD_FIRST - 1e-9); // 5 lines × 0.8 is 4.000…1 in doubles: still 4
    }

    /** An envoy speaks up for the judgement their faction likes best (one they like at all), not the one who spoke last. */
    private Talk.View interjection(ServerLevel court, CourtIssues.Issue issue, int lastEnvoy) {
        List<Integer> slots = new ArrayList<>();
        for (int s = 0; s < lineup.size(); s++) {
            slots.add(s);
        }
        java.util.Collections.shuffle(slots, random);
        for (int s : slots) {
            Entity envoy = CourtEnvoys.envoy(court, o, size, s);
            if (envoy == null || envoy.getId() == lastEnvoy) {
                continue;
            }
            CourtIssues.Judgement best = null;
            int bestFeeling = 0;
            for (CourtIssues.Judgement j : issue.judgements()) {
                int f = j.feeling(lineup.groups()[s]);
                if (f > bestFeeling) {
                    best = j;
                    bestFeeling = f;
                }
            }
            if (best != null) {
                return envoyPage(envoy, s, Dialogue.say("court.interject", "suggestion", fill(best.text())));
            }
        }
        return null;
    }

    private Talk.View judge(ServerLevel court, ServerPlayer player) {
        List<Talk.Option> options = new ArrayList<>();
        List<CourtIssues.Judgement> js = issue().judgements();
        for (int i = 0; i < js.size(); i++) {
            CourtIssues.Judgement j = js.get(i);
            options.add(new Talk.Option("court:" + i, fill(j.text()) + (j.gold() > 0 ? " (" + j.gold() + " gold)" : "")));
        }
        Talk.View h = herald(court, Dialogue.say("court.judge", "ruler", player.getName().getString()));
        return new Talk.View(h.entity(), h.name(), h.title(), h.colour(), h.accent(), h.lines(), options);
    }

    /**
     * A court choice from the dialogue: "pause" (the player left it part way: they ask for a moment and rise), "again"
     * or "judge" (back on the throne: the issue from the top, or straight to judgement), or a judgement's number.
     */
    static void choose(ServerPlayer player, String key) {
        CourtSession s = SESSIONS.get(player.getUUID());
        ServerLevel court = player.server.getLevel(Court.DIMENSION);
        if (s == null || court == null || s.phase != Phase.PLEA) {
            return;
        }
        switch (key) {
            case "pause" -> {
                if (s.chatting) { // only a word with someone in the hall was left: the plea goes on
                    s.chatting = false;
                    return;
                }
                s.paused = true;
                ConquestNetwork.sendBark(player, List.of(player.getName().getString()), List.of(Dialogue.say("court.pause")));
                player.stopRiding();
            }
            case "again" -> s.plead(player, court);
            case "judge" -> s.say(player, court, List.of(s.judge(court, player)));
            default -> {
                try {
                    s.judgement(player, court, Integer.parseInt(key));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    /** The player's judgement: paid for, its end found, announced; the envoys most pleased and most angered say so. */
    private void judgement(ServerPlayer player, ServerLevel court, int index) {
        CourtSession s = this;
        if (index < 0 || index >= s.issue().judgements().size()) {
            return;
        }
        CourtIssues.Judgement j = s.issue().judgements().get(index);
        if (j.gold() > 0 && !CityStock.spend(player.server, s.province, j.gold())) {
            s.say(player, court, List.of(s.herald(court, Dialogue.say("court.poor")), s.judge(court, player)));
            return;
        }
        CityApproval.judged(player.server, s.province, j);
        boolean first = s.random.nextDouble() < j.chance();
        String result = s.fill(first || j.otherwise().isEmpty() ? j.result() : j.otherwise());
        s.glad = new HashSet<>(first || j.otherwise().isEmpty() ? j.glad() : j.otherwiseGlad());
        List<Talk.View> pages = new ArrayList<>();
        pages.add(s.herald(court, Dialogue.say("court.announce", "ruler", player.getName().getString(), "result", result)));
        int most = -1;
        int least = -1;
        for (int slot = 0; slot < s.lineup.size(); slot++) {
            int f = j.feeling(s.lineup.groups()[slot]);
            if (f > 0 && (most < 0 || f > j.feeling(s.lineup.groups()[most]))) {
                most = slot;
            }
            if (f < 0 && (least < 0 || f < j.feeling(s.lineup.groups()[least]))) {
                least = slot;
            }
        }
        for (int[] react : new int[][]{{most, 1}, {least, 0}}) {
            Entity envoy = react[0] < 0 ? null : CourtEnvoys.envoy(court, s.o, s.size, react[0]);
            if (envoy != null) {
                pages.add(s.envoyPage(envoy, react[0], Dialogue.say((s.lineup.groups()[react[0]] == CourtEnvoys.SPIED ? "court.spymaster_" : "court.") + (react[1] == 1 ? "approve" : "grumble"))));
            }
        }
        s.say(player, court, pages);
        s.petitioners.forEach(p -> CourtEnvoys.face(p, Direction.SOUTH.toYRot())); // they turn to go
        s.next(Phase.EMOTE);
    }

    /**
     * Back on the throne (or a petitioner right-clicked) after leaving an issue part way: the Herald asks whether they
     * should put their case again from the top, or the court go straight to judgement.
     */
    static void resume(ServerPlayer player) {
        CourtSession s = SESSIONS.get(player.getUUID());
        ServerLevel court = player.server.getLevel(Court.DIMENSION);
        if (s == null || court == null || s.phase != Phase.PLEA || !s.paused) {
            return;
        }
        s.paused = false;
        Talk.View h = s.herald(court, Dialogue.say("court.again"));
        s.say(player, court, List.of(new Talk.View(h.entity(), h.name(), h.title(), h.colour(), h.accent(), h.lines(),
                List.of(new Talk.Option("court:again", Dialogue.say("court.again_yes")), new Talk.Option("court:judge", Dialogue.say("court.again_no"))))));
    }

    /**
     * A word with someone in the hall, right-clicked: an envoy or follower says what they think of the issue at hand
     * (the judgement their faction wants), or pushes their faction or themselves forward; a guard keeps to their post.
     */
    static void chatter(ServerPlayer player, Entity who) {
        CourtSession s = SESSIONS.get(player.getUUID());
        if (s == null) {
            return;
        }
        String name = who.getName().getString();
        Talk.View page;
        if (CourtEnvoys.isGuard(who)) {
            page = new Talk.View(who.getId(), name, Dialogue.say("court.guard_title", "city", s.city), 0x3A3A44, 0xB8B8C8,
                    List.of(Dialogue.say("court.guard", "ruler", player.getName().getString())), List.of());
        } else {
            int slot = CourtEnvoys.factionOf(who);
            if (slot < 0 || slot >= s.lineup.size()) {
                return;
            }
            boolean envoy = CourtEnvoys.isEnvoy(who);
            String faction = s.lineup.names()[slot];
            String line = null;
            boolean issueAtHand = s.at < s.issues.size() && (s.phase == Phase.ARRIVE || s.phase == Phase.BOW || s.phase == Phase.PLEA);
            if (issueAtHand && s.random.nextBoolean()) {
                CourtIssues.Judgement best = null;
                CourtIssues.Judgement worst = null;
                for (CourtIssues.Judgement j : s.issue().judgements()) {
                    int f = j.feeling(s.lineup.groups()[slot]);
                    if (f > 0 && (best == null || f > best.feeling(s.lineup.groups()[slot]))) {
                        best = j;
                    }
                    if (f < 0 && (worst == null || f < worst.feeling(s.lineup.groups()[slot]))) {
                        worst = j;
                    }
                }
                line = best != null ? Dialogue.say("court.opinion_for", "suggestion", s.fill(best.text()), "faction", faction)
                        : worst != null ? Dialogue.say("court.opinion_against", "suggestion", s.fill(worst.text()), "faction", faction)
                        : Dialogue.say("court.opinion_none", "faction", faction);
            }
            if (line == null) {
                // Their faction's own aims (ideas, buildings, decrees, techs wanted or banned), the faction in general, or themselves.
                int roll = s.random.nextInt(3);
                String key = roll == 0 ? "court.aim_" + CourtIssues.KEYS.get(s.lineup.groups()[slot]) : s.lineup.groups()[slot] == CourtEnvoys.SPIED ? (envoy ? "court.spymaster" : "court.agent") // the king's people: they report, not plead
                        : roll == 1 ? "court.push_faction" : envoy ? "court.push_envoy" : "court.push_follower";
                line = Dialogue.say(key, "faction", faction, "city", s.city, "ruler", player.getName().getString());
                if (line.equals(key)) { // no aims written for this faction
                    line = Dialogue.say("court.push_faction", "faction", faction, "city", s.city, "ruler", player.getName().getString());
                }
            }
            page = new Talk.View(who.getId(), name, CourtEnvoys.title(s.lineup, slot, envoy),
                    s.lineup.groups()[slot] == CourtEnvoys.SPIED ? 0x1D1D21 : s.lineup.dyes()[slot], s.lineup.groups()[slot] == CourtEnvoys.SPIED ? 0xC9A24A : s.lineup.group(slot).trim(), List.of(line), List.of());
        }
        s.say(player, null, List.of(page));
        s.chatting = true;
    }

    // --- Pages ---

    private Talk.View herald(ServerLevel court, String line) {
        Entity h = CourtEnvoys.herald(court, o, size);
        return new Talk.View(h == null ? -1 : h.getId(), h == null ? Dialogue.say("court.herald_name") : h.getName().getString(), Dialogue.say("court.herald_title", "city", city),
                0x7A1E18, 0xC9A24A, List.of(line), List.of());
    }

    private Talk.View petitioner(int i, String line) {
        CourtIssues.Petitioner p = issue().petitioners().get(i);
        return new Talk.View(petitioners.get(i).getId(), names.get(i), p.role(), 0x5A4A3A, 0x8A7A5A, List.of(line), List.of());
    }

    private Talk.View envoyPage(Entity envoy, int slot, String line) {
        return new Talk.View(envoy.getId(), envoy.getName().getString(), CourtEnvoys.title(lineup, slot, true), lineup.groups()[slot] == CourtEnvoys.SPIED ? 0x1D1D21 : lineup.dyes()[slot],
                lineup.groups()[slot] == CourtEnvoys.SPIED ? 0xC9A24A : lineup.group(slot).trim(), List.of(line), List.of());
    }

    /** How long the dialogue takes over a page, as it paces lines (a line no sooner than 2.5 s, and 25 letters a second). */
    private static double seconds(Talk.View page) {
        double t = 0;
        for (String line : page.lines()) {
            t += Math.max(2.5, line.length() / 25.0 + 0.8);
        }
        return t;
    }

    private String fill(String text) {
        String s = text.replace("{city}", city);
        for (int i = 0; i < names.size(); i++) {
            s = s.replace("{petitioner" + (i + 1) + "}", names.get(i));
        }
        return s;
    }

    private void say(ServerPlayer player, ServerLevel court, List<Talk.View> pages) {
        chatting = false;
        ConquestNetwork.sendTalk(player, pages);
    }
}
