package rafasconquest.politics;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;
import rafasconquest.battle.BattleType;
import rafasconquest.people.Person;
import rafasconquest.people.Personality;
import rafasconquest.people.Stat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The nations' politics. Each day every ruler not at war makes one decision: a war, an alliance, or (mostly) nothing.
 * A war is for a title ({@link Goal}: a county or a duchy), chosen to make the attacker's land whole: to fill a hole in
 * it, take an enclave, join its pieces, or finish a title it partly holds. Both sides raise an army from their manpower,
 * muster it a day at their capital, and march it to the battle site, on the border of the next county to be taken; when
 * both have arrived they fight (for real if a player is near, else by strength). Each attacker victory takes that county.
 * After every battle each ruler may sue for peace: a defender beaten gives up the rest of the title rather than raise
 * another army and lose more of their people; an attacker beaten goes home with what they have. The dead are lost to
 * the nation's manpower, which recovers slowly. Everything goes in the chronicle, which heralds read out a day late.
 */
public final class Politics {
    /** How likely doing nothing is, against each other choice's weight. */
    static final double NOTHING = 40;
    /** How far an army marches in a day, in blocks. */
    static final double MARCH = 20000;
    /** How long an army musters at its capital before it marches, in days. */
    static final double MUSTER = 1;
    /** How long a victorious army rests before marching on, in days. */
    static final double REST = 0.25;
    /** An army smaller than this can't be raised: the nation has no one left to send. */
    static final int MIN_ARMY = 50;
    /** Of each day's dead, this share of a nation's levy returns to its manpower each day (the young grown, the wounded healed). */
    static final double RECOVERY = 0.02;
    /** A war this old ends: each side keeps what it holds. */
    static final int LONGEST_WAR = 120;
    static final int TRUCE_DAYS = 15;
    static final int CHRONICLE = 200;

    /** What the world does with the politics: battles fought for real, and armies called up. */
    public interface Front {
        /**
         * Whether this battle is fought for real (someone is near the site); its result then comes later by
         * {@link #realBattle}.
         */
        boolean fightForReal(War war, int attackers, int defenders);

        /** A side raises an army (at the start of a war, or another after a defeat): its people muster. */
        void raised(War war, boolean attacking);

        // ---- feuds ----

        /** The counties players hold: seat province → player. */
        /**
         * Whether this air battle is fought live (someone is near the site): the front then flies {@code sky} and hands
         * it back by {@link Politics#airBattleOver} once it is over.
         */
        default boolean airForReal(War war, rafasconquest.battle.Sky sky) {
            return false;
        }

        /** The ground's height under (x, z), for an air battle's height above it; sea level where it isn't known. */
        default double ground(double x, double z) {
            return 64;
        }

        default Map<Integer, java.util.UUID> playerCounties() {
            return Map.of();
        }

        default String playerName(java.util.UUID player) {
            return say("a_lord");
        }

        default int playerTroops(java.util.UUID player) {
            return MIN_ARMY;
        }

        /**
         * Whether a feud's skirmish or duel is fought for real (someone is near); its result then comes later by
         * {@link #realSkirmish} or {@link #realDuel}.
         */
        default boolean feudForReal(Feud feud, int troopsA, int troopsB) {
            return false;
        }

        /** A feud's skirmish or duel has been called, for midday. */
        default void clashSet(Feud feud, String text) {
        }

        /** One lord pays another (a player's emeralds change hands; characters' are only told of). */
        default void pay(Feud.Lord from, Feud.Lord to, int emeralds) {
        }
    }

    /** Something that happened, on a day. */
    public record Event(long day, String text) {
    }

    final List<War> wars = new ArrayList<>();
    final Set<Long> alliances = new HashSet<>();
    final Map<Long, Long> truces = new HashMap<>();
    /** Provinces that changed hands, and to whom. */
    final Map<Integer, Integer> conquered = new TreeMap<>();
    /** Each nation's dead not yet made good: its manpower is its levy, less these, less its armies in the field. */
    final Map<Integer, Integer> dead = new HashMap<>();
    final List<Event> chronicle = new ArrayList<>();
    /** Each airfield's air fleet, by the county whose seat city it stands in. */
    final Map<Integer, AirFleet> airfields = new HashMap<>();
    /**
     * Each nation not a player's builds an airfield this often (days) in the Steam age, its largest city without one first.
     * shortcut: a guess at the pace, to be tuned.
     */
    static final int AIRFIELD_DAYS = 6;
    /** Blocks an air wing flies a day: twice an army's march. shortcut: a guess, from the air cards once stage 6 flies them. */
    static final double FLY = MARCH * 2;
    /** The lords' feuds, and the land feuds gave them. */
    Feuds feuds = new Feuds();
    /** Who has grown old, died and inherited. */
    rafasconquest.people.Succession succession = new rafasconquest.people.Succession();
    /** Wars whose battle is being fought for real. */
    private final Set<Long> awaiting = new HashSet<>();
    private long nextWar = 1;
    /** The time (in days) the armies were last moved. */
    private double moved = -1;

    public List<War> wars() {
        return Collections.unmodifiableList(wars);
    }

    public Map<Integer, Integer> conquered() {
        return Collections.unmodifiableMap(conquered);
    }

    public rafasconquest.people.Succession succession() {
        return succession;
    }

    /**
     * A character dies ({@code how}: "died, aged 71", "fell in a duel"): the news if they held a hold, and their heir takes
     * it; feuds they were in end with them, and land a feud gave them goes to their heir.
     */
    void died(int d, long day, Lands lands, Random random, String how) {
        rafasconquest.people.Realm realm = lands.realm();
        if (realm == null || d < 0 || d >= realm.people().size()) {
            return;
        }
        Person dead = lands.person(d);
        String hold = realm.holdName(dead.hold().province());
        boolean held = dead.noble() && !dead.hold().kind().heir();
        int h = succession.died(realm, d, random);
        if (held) {
            log(day, h >= 0 ? say("deaths.died_heir", "name", dead.name(), "how", how, "heir", lands.person(h).name(), "hold", hold.isEmpty() ? say("deaths.their_lands") : hold)
                    : say("deaths.died", "name", dead.name(), "how", how));
        }
        feuds.list.removeIf(f -> f.a.person() == d || f.b.person() == d);
        if (h >= 0) {
            feuds.lords.replaceAll((p, lord) -> lord.person() == d ? Feud.Lord.of(h) : lord);
        }
    }

    public List<Event> chronicle() {
        return Collections.unmodifiableList(chronicle);
    }

    public List<Feud> feuds() {
        return Collections.unmodifiableList(feuds.list);
    }

    /** Who holds a province: its county's lord, or whoever a feud gave it to; null if no one. */
    @Nullable
    public Feud.Lord lord(int province, Lands lands, Map<Integer, java.util.UUID> players) {
        return feuds.lord(province, lands, players);
    }

    /** Starts a feud between two lords now (for {@code /pve politics feud}); null if either can't. */
    @Nullable
    public Feud feud(Feud.Lord a, Feud.Lord b, long day, Lands lands, Front front) {
        return feuds.force(this, a, b, day, lands, front);
    }

    /** Calls a skirmish or duel in a feud now, to be fought {@code in} days from {@code now} (for the command). */
    public boolean callClash(Feud f, Feud.Kind kind, double now, double in, Lands lands, Front front) {
        if (f.clash != null) {
            return false;
        }
        Map<Feud.Lord, Set<Integer>> land = feuds.holdings(lands, front.playerCounties());
        List<Integer> targets = Feuds.border(land.getOrDefault(f.b, Set.of()), land.getOrDefault(f.a, Set.of()), lands);
        int[] c = lands.centre(targets.isEmpty() ? land.getOrDefault(f.b, Set.of(0)).iterator().next() : targets.get(0));
        double[] site = onLand(new double[]{c[0], c[1]}, lands);
        int ca = f.a.isPlayer() ? -1 : lands.champion(f.a.person(), feuds.fallen);
        int cb = f.b.isPlayer() ? -1 : lands.champion(f.b.person(), feuds.fallen);
        boolean duel = kind == Feud.Kind.DUEL;
        f.clash = new Feud.Clash(kind, now + in, site[0], site[1], true, ca, cb, duel && feuds.toTheDeath(ca, f.a, f.b, lands),
                duel && feuds.toTheDeath(cb, f.b, f.a, lands));
        return true;
    }

    /** A feud's skirmish fought for real is over. */
    public void realSkirmish(long feudId, boolean aWon, double aLeft, double bLeft, double now, Lands lands, Random random, Front front) {
        Feud f = feuds.find(feudId);
        if (f != null) {
            feuds.skirmished(this, f, aWon, aLeft, bLeft, (long) Math.floor(now), lands, random, front);
        }
    }

    /** A feud's duel fought for real is over. */
    public void realDuel(long feudId, boolean aWon, boolean loserDied, double now, Lands lands, Random random, Front front) {
        Feud f = feuds.find(feudId);
        if (f != null) {
            feuds.dueled(this, f, aWon, loserDied, (long) Math.floor(now), lands, random, front);
        }
    }

    /** A feud's real fight came to nothing: it is fought again soon, by strength. */
    public void realClashCancelled(long feudId) {
        feuds.cancelled(feudId);
    }

    /** Whether any feud has a fight called or being fought. */
    public boolean clashing() {
        return feuds.list.stream().anyMatch(f -> f.clash != null);
    }

    /** The alliances, as pairs of nations. */
    public List<int[]> alliances() {
        List<int[]> pairs = new ArrayList<>();
        for (long key : new TreeSet<>(alliances)) {
            pairs.add(new int[]{(int) (key >> 16), (int) (key & 0xFFFF)});
        }
        return pairs;
    }

    public boolean allied(int a, int b) {
        return alliances.contains(pair(a, b));
    }

    public boolean atWar(int nation) {
        return wars.stream().anyMatch(w -> w.involves(nation));
    }

    /** The soldiers a nation could raise now: its levy, less its dead not yet made good, less its armies and fleets in the field. */
    public int manpower(int nation, Lands lands) {
        int field = 0;
        for (War w : wars) {
            for (boolean attacking : new boolean[]{true, false}) {
                if ((attacking ? w.attacker : w.defender) == nation && w.land(attacking) != null) {
                    field += w.land(attacking).soldiers;
                }
            }
        }
        return Math.max(0, lands.levy(nation) - dead.getOrDefault(nation, 0) - field);
    }

    /** Each nation's sailors lost at sea not yet made good: its fleet strength is its ports' crews, less these, less its fleets at sea. */
    final Map<Integer, Integer> drowned = new HashMap<>();

    /** The most a nation's ports can crew: each of their ships a {@link Lands.Fort#FLEET_CREW}. */
    static int seaLevy(int nation, Lands lands) {
        return lands.ports(nation).stream().mapToInt(p -> p.harbourShips() * Lands.Fort.FLEET_CREW).sum();
    }

    /** The sailors a nation could put to sea now: a fleet is a force of its own, apart from its armies' manpower. */
    public int fleetStrength(int nation, Lands lands) {
        int field = 0;
        for (War w : wars) {
            for (boolean attacking : new boolean[]{true, false}) {
                if ((attacking ? w.attacker : w.defender) == nation && w.fleet(attacking) != null) {
                    field += w.fleet(attacking).soldiers;
                }
            }
        }
        return Math.max(0, seaLevy(nation, lands) - drowned.getOrDefault(nation, 0) - field);
    }

    // ---- each day ----

    /** One day: the dead made good a little, the truces run down, then each ruler's decision. */
    public void day(long day, Lands lands, Random random, Front front) {
        for (int n : new ArrayList<>(dead.keySet())) {
            int left = dead.get(n) - (int) Math.ceil(lands.levy(n) * RECOVERY);
            if (left > 0) {
                dead.put(n, left);
            } else {
                dead.remove(n);
            }
        }
        for (int n : new ArrayList<>(drowned.keySet())) {
            int left = drowned.get(n) - (int) Math.ceil(seaLevy(n, lands) * RECOVERY);
            if (left > 0) {
                drowned.put(n, left);
            } else {
                drowned.remove(n);
            }
        }
        airfields.values().forEach(AirFleet::rebuild);
        if (lands.steamAge() && day % AIRFIELD_DAYS == 0) {
            buildAirfields(lands, front.playerCounties().keySet(), random);
        }
        truces.values().removeIf(until -> until <= day);
        for (War w : new ArrayList<>(wars)) {
            if (day - w.started >= LONGEST_WAR) {
                peace(w, day, lands, say("nations.weary_peace", "a", lands.nationName(w.attacker), "d", lands.nationName(w.defender)));
            }
        }
        List<Integer> order = new ArrayList<>();
        for (int n = 0; n < lands.nations(); n++) {
            order.add(n);
        }
        Collections.shuffle(order, random);
        for (int n : order) {
            if (lands.canWage(n) && !atWar(n)) {
                decide(n, day, lands, random, front);
            }
        }
        feuds.day(this, day, lands, random, front);
        rafasconquest.people.Realm realm = lands.realm();
        if (realm != null) {
            for (int d : succession.day(day, realm, random, front.playerCounties().keySet())) {
                died(d, day, lands, random, say("deaths.old_age", "age", lands.person(d).age()));
            }
            for (int[] w : succession.drainWeddings()) {
                wedded(w[0], w[1], w[2], w[3], day, lands);
            }
        }
        while (chronicle.size() > CHRONICLE) {
            chronicle.remove(0);
        }
    }

    /** Extra want for an average province's levitite vein; a rich one (purity 4, large) is worth about four times this. */
    static final double LEVITITE_WANT = 0.5;
    /** An average vein's raw levitite (about 1,200 ore blocks at purity 2). */
    static final double LEVITITE_AVERAGE = 2400;

    /** A title worth fighting for: whose it mostly is, and how much the attacker wants it. */
    record Claim(Goal goal, int defender, double want) {
    }

    /** A ruler's choice for the day: war for a title, an alliance, or nothing. */
    void decide(int n, long day, Lands lands, Random random, Front front) {
        int ruler = lands.ruler(n);
        if (ruler < 0) {
            return;
        }
        Person p = lands.person(ruler);
        List<Object> choices = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double total = NOTHING;
        double aggression = aggression(p);
        int strength = manpower(n, lands);
        for (Claim claim : claims(n, lands)) {
            int m = claim.defender();
            if (truces.containsKey(pair(n, m)) || allied(n, m) || atWar(m)) {
                continue;
            }
            double odds = Math.max(0.25, Math.min(3, strength / (double) Math.max(1, manpower(m, lands))));
            double w = aggression * odds * claim.want() * (lands.opinion(ruler, lands.ruler(m)) < 0 ? 1.5 : 1);
            choices.add(claim);
            weights.add(w);
            total += w;
        }
        for (int m : neighbourNations(n, lands)) {
            int other = lands.ruler(m);
            if (!lands.canWage(m) || other < 0 || allied(n, m) || atWar(m) || lands.opinion(ruler, other) <= 0) {
                continue;
            }
            double w = p.stat(Stat.DIPLOMACY) / 20.0 * (lands.opinion(ruler, other) + 50) / 100.0;
            choices.add(m);
            weights.add(w);
            total += w;
        }
        // A feud between two of their own lords, to order ended: the diplomatic and the just more readily.
        for (Feud f : feuds.list) {
            if (f.nationA == n && f.nationB == n && f.clash == null && f.a.person() != ruler && f.b.person() != ruler) {
                double w = 2 + p.stat(Stat.DIPLOMACY) / 5.0 + (p.has(Personality.JUST) ? 3 : 0);
                choices.add(f);
                weights.add(w);
                total += w;
            }
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < choices.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) {
                if (choices.get(i) instanceof Feud f) {
                    feuds.settle(this, f, ruler, day, lands, front);
                } else if (choices.get(i) instanceof Claim claim) {
                    declare(n, claim.defender(), claim.goal(), day, lands, random, front);
                } else {
                    propose(n, (Integer) choices.get(i), day, lands);
                }
                return;
            }
        }
    }

    /** How warlike a ruler is: their martial skill and their temper. */
    static double aggression(Person p) {
        double a = 0.2 + p.stat(Stat.MARTIAL) / 20.0 * 0.4;
        for (Personality t : p.traits()) {
            a += switch (t) {
                case AMBITIOUS -> 0.4;
                case WRATHFUL -> 0.3;
                case BRAVE -> 0.2;
                case ARROGANT -> 0.15;
                case IMPATIENT, ZEALOUS, CALLOUS -> 0.1;
                case CONTENT -> -0.4;
                case CRAVEN -> -0.3;
                case CALM, COMPASSIONATE -> -0.15;
                case PATIENT, FORGIVING -> -0.1;
                default -> 0;
            };
        }
        return Math.max(0.02, a);
    }

    /**
     * A wedding: one of a ruling house marrying into another nation's ruling house binds the two nations in alliance
     * (unless they are at war); a ruler's own wedding is news either way.
     */
    void wedded(int moved, int stayed, int from, int to, long day, Lands lands) {
        Person m = lands.person(moved);
        Person s = lands.person(stayed);
        int rf = from >= 0 ? lands.ruler(from) : -1;
        int rt = to >= 0 ? lands.ruler(to) : -1;
        boolean royal = from != to && rf >= 0 && rt >= 0 && m.family().equals(lands.person(rf).family())
                && s.family().equals(lands.person(rt).family());
        if (royal && !atWar(from) && !atWar(to) && alliances.add(pair(from, to))) {
            log(day, say("nations.marriage_alliance", "groom", s.name(), "to", lands.nationName(to), "bride", m.name(), "from", lands.nationName(from)));
        } else if (stayed == rt) {
            log(day, say("nations.ruler_married", "groom", s.name(), "to", lands.nationName(to), "bride", m.name()));
        }
    }

    /** An offer of alliance; taken if the other ruler doesn't think too ill of the one asking. */
    void propose(int n, int m, long day, Lands lands) {
        if (lands.opinion(lands.ruler(m), lands.ruler(n)) < -10) {
            return;
        }
        alliances.add(pair(n, m));
        log(day, say("nations.alliance", "a", lands.nationName(n), "b", lands.nationName(m)));
    }

    // ---- what is worth a war ----

    /**
     * The titles a nation might fight for: each county and duchy beside or within its land, held (mostly) by another
     * nation that can fight, not holding that nation's seat; with how much it wants each, the more the title would make
     * its land whole: a hole or enclave in it (the title's other land surrounded by its own), a bridge between its
     * separate pieces, or a title it already partly holds.
     */
    static List<Claim> claims(int n, Lands lands) {
        List<Claim> claims = new ArrayList<>();
        int[] piece = pieces(n, lands);
        for (int c = 0; c < lands.counties(); c++) {
            Claim claim = claim(n, new Goal(false, c), lands, piece);
            if (claim != null) {
                claims.add(claim);
            }
        }
        Set<Integer> duchies = new TreeSet<>();
        for (int c = 0; c < lands.counties(); c++) {
            duchies.add(lands.duchy(c));
        }
        for (int d : duchies) {
            Claim claim = claim(n, new Goal(true, d), lands, piece);
            if (claim != null && claim.goal().counties(lands).size() > 1) {
                claims.add(claim);
            }
        }
        return claims;
    }

    @Nullable
    static Claim claim(int n, Goal goal, Lands lands, int[] piece) {
        List<Integer> provinces = goal.provinces(lands);
        Map<Integer, Integer> held = new HashMap<>();
        int mine = 0;
        for (int p : provinces) {
            int o = lands.owner(p);
            if (o == n) {
                mine++;
            } else if (o >= 0) {
                held.merge(o, 1, Integer::sum);
            }
        }
        if (held.isEmpty()) {
            return null;
        }
        int defender = held.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
        if (!lands.canWage(defender) || provinces.contains(lands.seat(defender))) {
            return null;
        }
        // Their land in the title: what touches it, and how much of that is ours; which of our pieces it touches.
        int border = 0;
        int ours = 0;
        Set<Integer> touched = new TreeSet<>();
        for (int p : provinces) {
            if (lands.owner(p) != defender) {
                continue;
            }
            for (int q : lands.neighbours(p)) {
                if (provinces.contains(q) && lands.owner(q) == defender) {
                    continue;
                }
                border++;
                if (lands.owner(q) == n) {
                    ours++;
                    touched.add(piece[q]);
                }
            }
        }
        if (ours == 0 && mine == 0) {
            return null; // nowhere near us
        }
        double enclosed = border == 0 ? 0 : ours / (double) border;
        double share = mine / (double) provinces.size();
        double bridge = touched.size() > 1 ? 1 : 0;
        double want = 0.3 + 2.0 * enclosed + 1.5 * bridge + 1.0 * share;
        if (lands.steamAge()) {
            // levitite lifts airships: in the Steam and Levitite ages rich veins are worth a war
            double levitite = 0;
            for (int p : provinces) {
                if (lands.owner(p) == defender) {
                    levitite += lands.levitite(p);
                }
            }
            want += LEVITITE_WANT * levitite / LEVITITE_AVERAGE;
        }
        return new Claim(goal, defender, want);
    }

    /** Which piece of a nation's land each of its provinces is in (others: -1): its land is whole if it has one piece. */
    static int[] pieces(int n, Lands lands) {
        int[] piece = new int[lands.provinces()];
        java.util.Arrays.fill(piece, -1);
        int count = 0;
        for (int start = 0; start < lands.provinces(); start++) {
            if (lands.owner(start) != n || piece[start] >= 0) {
                continue;
            }
            ArrayDeque<Integer> open = new ArrayDeque<>(List.of(start));
            piece[start] = count;
            while (!open.isEmpty()) {
                for (int q : lands.neighbours(open.poll())) {
                    if (lands.owner(q) == n && piece[q] < 0) {
                        piece[q] = count;
                        open.add(q);
                    }
                }
            }
            count++;
        }
        return piece;
    }

    /** The nations whose land touches a nation's. */
    static Set<Integer> neighbourNations(int n, Lands lands) {
        Set<Integer> found = new TreeSet<>();
        for (int p = 0; p < lands.provinces(); p++) {
            if (lands.owner(p) != n) {
                continue;
            }
            for (int q : lands.neighbours(p)) {
                int o = lands.owner(q);
                if (o >= 0 && o != n) {
                    found.add(o);
                }
            }
        }
        return found;
    }

    // ---- war ----

    /** Declares war for a title: the allies are called, and both sides raise their armies. */
    @Nullable
    public War declare(int n, int m, Goal goal, long day, Lands lands, Random random, Front front) {
        War w = new War(nextWar++, n, m, goal, day);
        StringBuilder text = new StringBuilder(say("nations.declared", "a", lands.nationName(n), "d", lands.nationName(m), "title", lands.titleName(goal)));
        for (int a = 0; a < lands.nations(); a++) {
            if (a == n || a == m || !lands.canWage(a) || atWar(a) || lands.ruler(a) < 0) {
                continue;
            }
            int ruler = lands.ruler(a);
            if (allied(a, m) && !allied(a, n) && lands.opinion(ruler, lands.ruler(m)) >= -20) {
                w.defenderAllies.add(a);
                text.append(say("nations.came_to_defence", "ally", lands.nationName(a), "d", lands.nationName(m)));
            } else if (allied(a, n) && !allied(a, m) && lands.opinion(ruler, lands.ruler(n)) >= 0 && random.nextBoolean()) {
                w.attackerAllies.add(a);
                text.append(say("nations.joined", "ally", lands.nationName(a), "a", lands.nationName(n)));
            }
        }
        double now = Math.max(day, moved);
        if (!aim(w, lands) || (w.attackerArmy = raise(w, true, now, lands)) == null) {
            return null; // nothing to fight over, or no one to fight with
        }
        wars.add(w);
        log(day, text.toString());
        front.raised(w, true);
        w.defenderArmy = raise(w, false, now, lands);
        if (w.defenderArmy == null) {
            ceded(w, day, lands, random, front); // no one to defend it
            return w;
        }
        front.raised(w, false);
        putToSea(w, now, lands);
        return w;
    }

    /**
     * A battle at sea next: each side's fleet put to sea, if it has none there. An attacker with no fleet to send can't
     * contest the sea and marches on the county by land instead; a defender with none can't stop it, and its army lands.
     */
    void putToSea(War w, double now, Lands lands) {
        if (w.type != BattleType.OCEAN) {
            return;
        }
        if (w.attackerFleet == null) {
            w.attackerFleet = raiseFleet(w, true, now, lands);
        }
        if (w.attackerFleet == null) {
            w.defenderFleet = null;
            aim(w, lands, false);
            return;
        }
        if (w.defenderFleet == null) {
            w.defenderFleet = raiseFleet(w, false, now, lands);
        }
        if (w.defenderFleet == null) {
            seaWon(w, lands.fort(w.target), now);
        }
    }

    /** The attacker holds the sea off the target's port: its fleet goes home, its army lands under the walls next. */
    private static void seaWon(War w, Lands.Fort fort, double now) {
        w.attackerFleet = null;
        w.defenderFleet = null;
        w.seaWon = w.target;
        w.type = BattleType.AMPHIBIOUS;
        w.siteX = fort.x();
        w.siteZ = fort.z();
        if (w.attackerArmy != null) {
            w.attackerArmy.readyAt = Math.max(w.attackerArmy.readyAt, now + REST);
        }
    }

    /**
     * Raises a side's fleet from its ports' ships, all its leader's and half its allies'; null if too few. It puts to sea
     * from the leader's port nearest the battle, off its harbour.
     */
    @Nullable
    Army raiseFleet(War w, boolean attacking, double now, Lands lands) {
        List<Integer> side = w.side(attacking);
        int sailors = 0;
        for (int i = 0; i < side.size(); i++) {
            int available = fleetStrength(side.get(i), lands);
            sailors += i == 0 ? available : available / 2;
        }
        List<Lands.Fort> ports = lands.ports(side.get(0));
        if (sailors < MIN_ARMY || ports.isEmpty()) {
            return null;
        }
        Lands.Fort port = ports.stream().min(java.util.Comparator.comparingDouble(p -> Math.hypot(p.sea()[0] - w.siteX, p.sea()[1] - w.siteZ)))
                .orElseThrow();
        return new Army(sailors, port.sea()[0], port.sea()[1], now + MUSTER, port.name());
    }

    /** Sets the next county to fight for (the defender's in the title nearest our land) and the battle site on its border. */
    static boolean aim(War w, Lands lands) {
        return aim(w, lands, true);
    }

    /** As above; {@code bySea}: a port may be fought for at sea first, else always by land. */
    static boolean aim(War w, Lands lands, boolean bySea) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        double[] bestSite = null;
        for (int c : w.goal.counties(lands)) {
            for (int p = 0; p < lands.provinces(); p++) {
                if (lands.county(p) != c || lands.owner(p) != w.defender) {
                    continue;
                }
                int[] centre = lands.centre(p);
                for (int q : lands.neighbours(p)) {
                    if (w.side(true).contains(lands.owner(q))) {
                        int[] from = lands.centre(q);
                        double[] site = {(centre[0] + from[0]) / 2.0, (centre[1] + from[1]) / 2.0};
                        double d = w.attackerArmy == null ? 0 : Math.hypot(site[0] - w.attackerArmy.x, site[1] - w.attackerArmy.z);
                        if (d < bestDistance) {
                            bestDistance = d;
                            best = c;
                            bestSite = site;
                        }
                    }
                }
            }
        }
        if (best < 0) {
            // None of it borders us any more (an island of the title): march on the nearest of its counties' land.
            for (int p = 0; p < lands.provinces(); p++) {
                if (w.goal.counties(lands).contains(lands.county(p)) && lands.owner(p) == w.defender) {
                    best = lands.county(p);
                    int[] centre = lands.centre(p);
                    bestSite = new double[]{centre[0], centre[1]};
                    break;
                }
            }
        }
        if (best < 0) {
            return false;
        }
        w.target = best;
        w.seaWon = -1;
        Lands.Fort fort = lands.fort(best);
        if (bySea && fort != null && fort.port() && lands.hasPort(w.attacker)) {
            // Port against port: the fleets meet at sea first, off its harbour.
            w.type = BattleType.OCEAN;
            w.siteX = fort.sea()[0];
            w.siteZ = fort.sea()[1];
            return true;
        }
        w.type = BattleType.LAND; // a siege instead, if its holder keeps behind its walls when the armies meet (fight)
        double[] land = onLand(bestSite, lands);
        w.siteX = land[0];
        w.siteZ = land[1];
        return true;
    }

    /**
     * Whether a county's holder keeps behind its walls rather than ride out to meet the attacker: they ride out only when
     * their army is a match for the attacker's in the field, the bold sooner, the careful later.
     */
    static boolean holdsOut(int defenders, int attackers, Person holder) {
        double caution = 0;
        for (Personality trait : holder.traits()) {
            caution += switch (trait) {
                case BRAVE, WRATHFUL, ARROGANT, IMPATIENT -> -0.25;
                case CRAVEN, PATIENT, CALM, PARANOID -> 0.25;
                default -> 0;
            };
        }
        return defenders * BattleType.LAND.defenderEdge() < attackers * (1 + caution);
    }

    /** How far about a battle site the ground must be dry, how far to look for such a site, and in what steps. */
    static final int SITE_ROOM = 96;
    static final int SITE_SEARCH = 1024;
    static final int SITE_STEP = 32;

    /**
     * The nearest place to a site with dry land all about it ({@link #SITE_ROOM}), by the world map's sea and rivers; the
     * site itself if it is dry, or if no such place is within {@link #SITE_SEARCH}.
     */
    static double[] onLand(double[] site, Lands lands) {
        for (int r = 0; r <= SITE_SEARCH; r += SITE_STEP) {
            double[] best = null;
            double bestD = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx += SITE_STEP) {
                for (int dz = -r; dz <= r; dz += SITE_STEP) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r || Math.hypot(dx, dz) >= bestD) {
                        continue; // this ring only, nearest first
                    }
                    if (dryAbout(site[0] + dx, site[1] + dz, lands)) {
                        bestD = Math.hypot(dx, dz);
                        best = new double[]{site[0] + dx, site[1] + dz};
                    }
                }
            }
            if (best != null) {
                return best;
            }
        }
        return site;
    }

    private static boolean dryAbout(double x, double z, Lands lands) {
        for (int dx = -SITE_ROOM; dx <= SITE_ROOM; dx += 16) {
            for (int dz = -SITE_ROOM; dz <= SITE_ROOM; dz += 16) {
                if (dx * dx + dz * dz <= SITE_ROOM * SITE_ROOM && lands.wet(x + dx, z + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Raises a side's army as this world musters them, all the manpower its leader has and half its allies'; null if too few. */
    @Nullable
    Army raise(War w, boolean attacking, double now, Lands lands) {
        return raise(w, attacking, now, lands, MUSTERING);
    }

    @Nullable
    Army raise(War w, boolean attacking, double now, Lands lands, Muster mustering) {
        List<Integer> side = w.side(attacking);
        int soldiers = 0;
        for (int i = 0; i < side.size(); i++) {
            int available = manpower(side.get(i), lands);
            soldiers += i == 0 ? available : available / 2;
        }
        if (soldiers < MIN_ARMY) {
            return null;
        }
        List<Lands.Stronghold> holds = lands.strongholds(side.get(0));
        Lands.Stronghold capital = holds.get(0);
        Lands.Stronghold nearest = capital;
        for (Lands.Stronghold h : holds) {
            if (Math.hypot(h.x() - w.siteX, h.z() - w.siteZ) < Math.hypot(nearest.x() - w.siteX, nearest.z() - w.siteZ)) {
                nearest = h;
            }
        }
        if (mustering == Muster.OFFENSIVE) {
            return new Army(soldiers, nearest.x(), nearest.z(), now + MUSTER, nearest.name());
        }
        // Ceremonial: at the capital, then by the city nearest the field.
        Army army = new Army(soldiers, capital.x(), capital.z(), now + MUSTER, capital.name());
        if (nearest != capital) {
            army.stops.add(new double[]{nearest.x(), nearest.z()});
        }
        return army;
    }

    /**
     * How an army musters. <b>Ceremonial</b>: at the capital, then marching by the nation's city or capital nearest the
     * battle site, then to the battle (in straight lines for now; along the roads is to come). <b>Offensive</b>: at the
     * nation's city or castle nearest the battle site, marching straight to it.
     */
    public enum Muster {
        CEREMONIAL, OFFENSIVE
    }

    /** How every army musters, for now. */
    static final Muster MUSTERING = Muster.OFFENSIVE;

    /** Moves the armies to now (in days), and fights the battles of those that have both arrived. */
    public void advance(double now, Lands lands, Random random, Front front) {
        double dt = moved < 0 ? 0 : Math.max(0, Math.min(1, now - moved));
        moved = now;
        for (War w : new ArrayList<>(wars)) {
            fly(w, now, dt, lands, random, front);
            // At sea only the fleets move: the armies wait where they mustered for the sea to be won.
            if (awaiting.contains(w.id) || w.army(true) == null || w.army(false) == null) {
                continue;
            }
            boolean here = march(w.army(true), w, now, dt) & march(w.army(false), w, now, dt);
            if (here) {
                fight(w, now, lands, random, front);
            }
        }
        feuds.advance(this, now, lands, random, front);
    }

    /** Moves an army toward the battle site; true once it is there. */
    private static boolean march(Army army, War w, double now, double dt) {
        if (army.mustering(now)) {
            return false;
        }
        double step = MARCH * Math.min(dt, now - army.readyAt); // not the time it spent mustering
        // Through its stops, then to the field, as far as the day's march carries it.
        while (step > 0) {
            double[] to = army.heading(w);
            double dx = to[0] - army.x;
            double dz = to[1] - army.z;
            double left = Math.hypot(dx, dz);
            if (left > step) {
                army.x += dx / left * step;
                army.z += dz / left * step;
                return false;
            }
            army.x = to[0];
            army.z = to[1];
            step -= left;
            if (army.stops.isEmpty()) {
                return true;
            }
            army.stops.remove(0);
        }
        return army.stops.isEmpty() && army.x == w.siteX && army.z == w.siteZ;
    }

    /** Both armies are at the site: they fight, for real if someone is near, else by strength. */
    void fight(War w, double now, Lands lands, Random random, Front front) {
        int attackers = w.army(true).soldiers;
        int defenders = w.army(false).soldiers;
        if ((w.type == BattleType.LAND || w.type == BattleType.SIEGE) && lands.fort(w.target) != null) {
            w.type = holdsOut(defenders, attackers, lands.person(lands.ruler(w.defender))) ? BattleType.SIEGE : BattleType.LAND;
        }
        if (front.fightForReal(w, attackers, defenders)) {
            awaiting.add(w.id);
            return;
        }
        Lands.Fort fort = lands.fort(w.target);
        int crews = w.type == BattleType.AMPHIBIOUS && fort != null ? fort.harbourShips() * Lands.Fort.HARBOUR_CREW : 0;
        double a = Math.pow(attackers + airSupport(w, true, lands, random), 1.2);
        double d = Math.pow((defenders + crews) * w.type.defenderEdge() + airSupport(w, false, lands, random), 1.2);
        boolean attackerWon = random.nextDouble() < a / (a + d);
        double winnerLoss = 0.10 + random.nextDouble() * 0.15;
        double loserLoss = 0.35 + random.nextDouble() * 0.30;
        after(w, attackerWon, 1 - (attackerWon ? winnerLoss : loserLoss), 1 - (attackerWon ? loserLoss : winnerLoss), now, lands, random, front);
    }

    /** Seconds a battle fought out of sight is reckoned to last, for the strikes an air wing over it makes. shortcut: a guess. */
    static final double AIR_SUPPORT_SECONDS = 120;
    /**
     * At sea, once the world is in the Steam age, ships' guns shoot at craft over them: the share of strikes that still
     * land, and each striking craft's chance of being shot down. shortcut: guesses, until steam ships carry real guns.
     */
    static final double SHIP_AA_LETS_THROUGH = 0.6, SHIP_AA_DOWNS = 0.1;

    /**
     * What a side's air wing over the battle is worth, in soldiers: its strikes over the battle, each as many soldiers
     * as its damage fells. Only a wing holding the sky there: with the foe's wing over the site too, they fight it out
     * first ({@link #fly}). At sea, ships' guns shoot some down ({@link #SHIP_AA_DOWNS}), lost from the wing.
     */
    double airSupport(War w, boolean attacking, Lands lands, Random random) {
        War.Wing wing = w.air(attacking), foe = w.air(!attacking);
        if (wing == null || w.airLive || !over(w, wing) || foe != null && over(w, foe)) {
            return 0;
        }
        boolean shipGuns = lands.steamAge() && (w.type == BattleType.OCEAN || w.type == BattleType.AMPHIBIOUS);
        double soldiers = 0;
        for (int k = 0; k < AirFleet.KINDS; k++) {
            // shortcut: the Levitite medium slot strikes as all Karvels (Borey hits softer); count each card if it matters.
            rafasconquest.battle.AirCard card = airCards()[k];
            if (card.groundDamage <= 0) {
                continue;
            }
            int craft = wing.fleet().has[k];
            if (shipGuns) {
                for (int c = craft; c > 0; c--) {
                    if (random.nextDouble() < SHIP_AA_DOWNS) {
                        wing.fleet().has[k]--;
                    }
                }
            }
            double strikes = AIR_SUPPORT_SECONDS / card.groundReload;
            soldiers += craft * strikes * card.groundDamage / rafasconquest.battle.FieldRules.SOLDIER_HEALTH;
        }
        return shipGuns ? soldiers * SHIP_AA_LETS_THROUGH : soldiers;
    }

    /** Whether a wing is over the war's battle site. */
    static boolean over(War w, War.Wing wing) {
        return wing.x == w.siteX && wing.z == w.siteZ;
    }

    /**
     * A battle fought for real is over: who won, and what share of each army still stands (scaled from the battle to the
     * armies).
     */
    public void realBattle(long warId, boolean attackerWon, double attackersLeft, double defendersLeft, double now, Lands lands,
                           Random random, Front front) {
        awaiting.remove(warId);
        for (War w : new ArrayList<>(wars)) {
            if (w.id == warId) {
                after(w, attackerWon, attackersLeft, defendersLeft, now, lands, random, front);
                return;
            }
        }
    }

    /** A real battle that came to nothing (stopped before it ended): the armies stay, and will fight again. */
    public void realBattleCancelled(long warId) {
        awaiting.remove(warId);
    }

    /** After a battle: the dead counted, a county taken if the attacker won, then each side's choice to fight on or not. */
    void after(War w, boolean attackerWon, double attackersLeft, double defendersLeft, double now, Lands lands, Random random, Front front) {
        long day = (long) Math.floor(now);
        w.battles++;
        boolean atSea = w.type == BattleType.OCEAN;
        bury(w.attacker, w.army(true), attackersLeft, atSea);
        bury(w.defender, w.army(false), defendersLeft, atSea);
        String county = lands.titleName(new Goal(false, w.target));
        Lands.Fort fort = lands.fort(w.target);
        String where = fort == null ? say("battles.where.field")
                : say("battles.where." + w.type.name().toLowerCase(java.util.Locale.ROOT), "fort", fort.name());
        if (attackerWon && w.type == BattleType.OCEAN && fort != null) {
            // The sea is theirs: the attacker's army lands under the port's walls next.
            log(day, say("battles.fleet_beaten", "a", lands.nationName(w.attacker), "d", lands.nationName(w.defender), "where", where));
            seaWon(w, fort, now);
            return;
        }
        if (attackerWon) {
            take(w, w.target, lands, day, random, front, true);
            log(day, say("battles.attacker_won", "a", lands.nationName(w.attacker), "d", lands.nationName(w.defender), "where", where, "county", county));
            if (!aim(w, lands)) {
                peace(w, day, lands, say("battles.won_war", "a", lands.nationName(w.attacker), "title", lands.titleName(w.goal)));
                return;
            }
            if (sues(w, false, lands, random)) {
                ceded(w, day, lands, random, front);
                return;
            }
            if (random.nextDouble() < content(lands.person(lands.ruler(w.attacker)))) {
                peace(w, day, lands, say("battles.content", "a", lands.nationName(w.attacker), "county", county));
                return;
            }
            // The beaten army goes home; another is raised, if the people can be found.
            w.defenderArmy = null;
            w.defenderArmy = raise(w, false, now, lands);
            if (w.defenderArmy == null) {
                ceded(w, day, lands, random, front);
                return;
            }
            front.raised(w, false);
            w.attackerArmy.readyAt = now + REST;
            putToSea(w, now, lands);
        } else {
            log(day, say("battles.defender_won", "d", lands.nationName(w.defender), "a", lands.nationName(w.attacker), "where", where, "county", county));
            if (sues(w, true, lands, random)) {
                peace(w, day, lands, say(w.taken.isEmpty() ? "battles.sued_nothing" : "battles.sued_keeping", "a", lands.nationName(w.attacker)));
                return;
            }
            if (w.type == BattleType.OCEAN) {
                // The fleet beaten goes home; another puts to sea, if the ports can crew one, else the army goes by land.
                w.attackerFleet = null;
                putToSea(w, now, lands);
                return;
            }
            w.attackerArmy = null;
            w.attackerArmy = raise(w, true, now, lands);
            if (w.attackerArmy == null) {
                peace(w, day, lands, say("battles.no_army", "a", lands.nationName(w.attacker)));
                return;
            }
            front.raised(w, true);
        }
    }

    /** A force's dead go on its nation's count: an army's on its people's, a fleet's on its ports'. */
    private void bury(int nation, Army army, double left, boolean fleet) {
        int fell = (int) Math.round(army.soldiers * (1 - Math.max(0, Math.min(1, left))));
        army.soldiers -= fell;
        (fleet ? drowned : dead).merge(nation, fell, Integer::sum);
    }

    /**
     * Whether a side beaten in battle sues for peace rather than raise another army: likelier the less manpower it has
     * left (the more of its people it would risk), the stronger the enemy, the less there is left to lose (a defender),
     * and the meeker its ruler. A side that can't raise an army at all must.
     */
    boolean sues(War w, boolean attacking, Lands lands, Random random) {
        int nation = attacking ? w.attacker : w.defender;
        int levy = Math.max(1, lands.levy(nation));
        int manpower = manpower(nation, lands);
        Army enemy = attacking ? w.defenderArmy : w.attackerArmy;
        if (manpower < MIN_ARMY || enemy != null && manpower < enemy.soldiers / 3) {
            return true;
        }
        double p = 0.15 + 0.5 * (1 - manpower / (double) levy);
        if (enemy != null) {
            p += Math.max(-0.15, Math.min(0.3, 0.15 * (enemy.soldiers / (double) manpower - 1)));
        }
        if (!attacking) {
            int left = 0;
            for (int c : w.goal.counties(lands)) {
                if (!w.taken.contains(c)) {
                    left++;
                }
            }
            p += 0.15 / Math.max(1, left); // the last county is the cheapest to give up
        } else {
            p += 0.1; // a beaten attacker has only their pride to lose
        }
        p += temper(lands.person(lands.ruler(nation)));
        return random.nextDouble() < Math.max(0.02, Math.min(0.95, p));
    }

    /** How readily a ruler gives up a fight: the meek more, the proud and the angry less. */
    static double temper(Person p) {
        double t = 0;
        for (Personality trait : p.traits()) {
            t += switch (trait) {
                case CRAVEN -> 0.2;
                case COMPASSIONATE -> 0.15;
                case CALM, CONTENT -> 0.1;
                case WRATHFUL, ARROGANT -> -0.15;
                case VENGEFUL, BRAVE -> -0.1;
                default -> 0;
            };
        }
        return t;
    }

    /** How likely a winning attacker is to stop with what it has taken. */
    static double content(Person p) {
        double c = 0.03;
        for (Personality trait : p.traits()) {
            c += switch (trait) {
                case CONTENT -> 0.2;
                case CALM, PATIENT -> 0.05;
                case AMBITIOUS, GREEDY -> -0.03;
                default -> 0;
            };
        }
        return Math.max(0, c);
    }

    /** The defender gives up the rest of the title. */
    private void ceded(War w, long day, Lands lands, Random random, Front front) {
        for (int c : w.goal.counties(lands)) {
            take(w, c, lands, day, random, front, false);
        }
        peace(w, day, lands, say("battles.ceded", "d", lands.nationName(w.defender), "title", lands.titleName(w.goal), "a", lands.nationName(w.attacker)));
    }

    /**
     * The defender's provinces in a county go to the attacker; where one is the hold of a higher title, the rest of that
     * title the defender holds goes with it.
     */
    private void take(War w, int county, Lands lands, long day, Random random, Front front, boolean battle) {
        Set<Integer> taking = new TreeSet<>();
        for (int p = 0; p < lands.provinces(); p++) {
            if (lands.county(p) == county && lands.owner(p) == w.defender) {
                taking.add(p);
            }
        }
        for (int seat : new ArrayList<>(taking)) {
            for (int q : lands.fief(seat)) {
                if (lands.owner(q) == w.defender) {
                    taking.add(q);
                }
            }
        }
        // The holds among them, as they stood before (the greatest first): who took each, and how they compare.
        rafasconquest.people.Realm realm = lands.realm();
        int conqueror = lands.ruler(w.attacker);
        List<rafasconquest.people.Succession.Taking> holds = new ArrayList<>();
        List<Integer> ranks = new ArrayList<>();
        if (realm != null && conqueror >= 0) {
            int own = lands.person(conqueror).hold().province();
            for (int p : taking) {
                int rank = lands.rank(p);
                if (rank < 0 || front.playerCounties().containsKey(p)) {
                    continue; // no hold, or a player's (theirs to lose by their own lights)
                }
                int[] at = lands.holdAt(p);
                holds.add(new rafasconquest.people.Succession.Taking(p, at[0], at[1], conqueror, lands.holdSize(p) > lands.holdSize(own),
                        lands.rank(own) > rank, lands.holdKind(p), lands.holdKind(own), null, false));
                ranks.add(rank);
            }
        }
        for (int p : taking) {
            lands.transfer(p, w.attacker);
            conquered.put(p, w.attacker);
            feuds.lords.remove(p); // the conqueror's now, by its own lords
        }
        if (!w.taken.contains(county)) {
            w.taken.add(county);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < holds.size(); i++) {
            order.add(i);
        }
        order.sort((a, b) -> ranks.get(b) - ranks.get(a));
        for (int i : order) {
            rafasconquest.people.Succession.Taking t = holds.get(i);
            String what = succession.conquer(realm, new rafasconquest.people.Succession.Taking(t.hold(), t.x(), t.z(), t.conqueror(), t.greater(),
                    t.higher(), t.holdKind(), t.oldHoldKind(), lands.owners(), fell(t.hold(), battle, day, lands, random)), random);
            if (what != null) {
                log(day, what);
            }
        }
    }

    /** A hold's holder, taken in battle, falls defending it this often (by peace terms they yield). */
    static final double FALL_DEFENDING = 0.3;

    /** Whether a hold's family is gone: its holder fell defending it (and so died). */
    private boolean fell(int hold, boolean battle, long day, Lands lands, Random random) {
        int holder = lands.holder(hold);
        if (!battle || holder < 0 || random.nextDouble() >= FALL_DEFENDING) {
            return false;
        }
        String name = lands.realm().holdName(hold);
        died(holder, day, lands, random, say("deaths.defending", "place", name.isEmpty() ? lands.provinceName(hold) : name));
        return true;
    }

    private void peace(War w, long day, Lands lands, String text) {
        wars.remove(w);
        land(w, true);
        land(w, false);
        awaiting.remove(w.id);
        log(day, text);
        for (int a : w.side(true)) {
            for (int b : w.side(false)) {
                truces.put(pair(a, b), day + TRUCE_DAYS);
            }
        }
    }

    // ---- air fleets ----

    /** Each airfield's air fleet, by county. */
    public Map<Integer, AirFleet> airfields() {
        return Collections.unmodifiableMap(airfields);
    }

    /** An airfield in {@code county}'s city, its air fleet raised at random; false if it has one. */
    public boolean addAirfield(int county, Random random) {
        return airfields.putIfAbsent(county, AirFleet.raise(random)) == null;
    }

    /** The airfield in {@code county}'s city gone, and its air fleet (any craft out come home to nothing); false if none. */
    public boolean removeAirfield(int county) {
        return airfields.remove(county) != null;
    }

    /** Each nation, not in a player's counties, builds one airfield: in its largest city without one. */
    void buildAirfields(Lands lands, Set<Integer> players, Random random) {
        for (int n = 0; n < lands.nations(); n++) {
            for (int county : lands.cityCounties(n)) {
                if (!airfields.containsKey(county) && !players.contains(county)) {
                    addAirfield(county, random);
                    break;
                }
            }
        }
    }

    /**
     * A war's air wings: each side without one flies out its leader's air fleet from the airfield nearest the battle,
     * if it has craft there; they fly to the site, and two there fight it out by the numbers.
     * shortcut: air wings fight only each other; over the armies (bombing, cover) is stage 7.
     */
    void fly(War w, double now, double dt, Lands lands, Random random, Front front) {
        if (w.airLive) {
            return; // its air battle is being fought live: the wings hold until it is over
        }
        for (boolean attacking : new boolean[]{true, false}) {
            if (w.air(attacking) == null) {
                w.air(attacking, sortie(w, attacking, now, lands));
            }
            War.Wing wing = w.air(attacking);
            if (wing == null || wing.mustering(now)) {
                continue;
            }
            double step = FLY * Math.min(dt, now - wing.readyAt);
            double dx = w.siteX - wing.x, dz = w.siteZ - wing.z, left = Math.hypot(dx, dz);
            if (left > step) {
                wing.x += dx / left * step;
                wing.z += dz / left * step;
            } else {
                wing.x = w.siteX;
                wing.z = w.siteZ;
            }
        }
        War.Wing a = w.attackerAir, d = w.defenderAir;
        if (a != null && d != null && a.x == w.siteX && a.z == w.siteZ && d.x == w.siteX && d.z == w.siteZ) {
            rafasconquest.battle.Sky sky = sky(a.fleet(), d.fleet(), rafasconquest.battle.Sky.altitude(front.ground(w.siteX, w.siteZ), AirFleet.levitite()),
                    random.nextLong(), w.siteX, w.siteZ);
            if (front.airForReal(w, sky)) {
                w.airLive = true;
                return;
            }
            while (!sky.over() && sky.time() < AIR_BATTLE_SECONDS) {
                sky.step(AIR_STEP);
            }
            airBattle(w, sky, (long) Math.floor(now), lands);
        }
    }

    /** An air battle fought live ({@link Front#airForReal}) is over: its craft left go back to the wings. */
    public void airBattleOver(long warId, rafasconquest.battle.Sky sky, double now, Lands lands) {
        for (War w : wars) {
            if (w.id == warId && w.airLive) {
                w.airLive = false;
                if (w.attackerAir != null && w.defenderAir != null) {
                    airBattle(w, sky, (long) Math.floor(now), lands);
                }
                return;
            }
        }
    }

    /** A side's leader's air fleet from its airfield nearest the battle, flown out; null with none to send. */
    @Nullable
    War.Wing sortie(War w, boolean attacking, double now, Lands lands) {
        int leader = w.side(attacking).get(0);
        Integer best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Map.Entry<Integer, AirFleet> e : airfields.entrySet()) {
            Lands.Fort fort = lands.fort(e.getKey());
            if (fort == null || e.getValue().empty() || lands.owner(lands.countySeat(e.getKey())) != leader) {
                continue;
            }
            double d = Math.hypot(fort.x() - w.siteX, fort.z() - w.siteZ);
            if (d < bestDistance) {
                bestDistance = d;
                best = e.getKey();
            }
        }
        if (best == null) {
            return null;
        }
        Lands.Fort fort = lands.fort(best);
        return new War.Wing(best, airfields.get(best).sortie(), fort.x(), fort.z(), now + MUSTER);
    }

    /** An air battle's longest (seconds) and its step, fought out of sight: coarse, cheap and still fair. */
    static final double AIR_BATTLE_SECONDS = 600, AIR_STEP = 0.5;
    /** The card each of an air fleet's kinds flies as. */
    static final rafasconquest.battle.AirCard[] AIR_CARDS = {rafasconquest.battle.AirCard.LARGE, rafasconquest.battle.AirCard.MEDIUM,
            rafasconquest.battle.AirCard.LIGHT, rafasconquest.battle.AirCard.FIGHTER, rafasconquest.battle.AirCard.BOMBER,
            rafasconquest.battle.AirCard.LEVITITE_MISSILE_BOAT, rafasconquest.battle.AirCard.LEVITITE_CARRIER}; // none of the last two outside a Levitite world (AirFleet.raise)
    /** In the Levitite Age an air fleet's airships are levitite gunships: cruiser, frigate, corvette. */
    static final rafasconquest.battle.AirCard[] LEVITITE_AIR_CARDS = {rafasconquest.battle.AirCard.LEVITITE_CRUISER,
            rafasconquest.battle.AirCard.LEVITITE_FRIGATE, rafasconquest.battle.AirCard.LEVITITE_CORVETTE, rafasconquest.battle.AirCard.FIGHTER,
            rafasconquest.battle.AirCard.BOMBER, rafasconquest.battle.AirCard.LEVITITE_MISSILE_BOAT, rafasconquest.battle.AirCard.LEVITITE_CARRIER};

    /**
     * The cards an air fleet's kinds fly as: levitite gunships in a world with the Levitite Age, else Steam's airships.
     * shortcut: by the world, not by each nation's research (the tech tree doesn't gate yet).
     */
    static rafasconquest.battle.AirCard[] airCards() {
        return rafasconquest.core.WorldFeatures.ages().has(rafasconquest.core.Age.LEVITITE) ? LEVITITE_AIR_CARDS : AIR_CARDS;
    }

    /** The slot's card (airCards) craft of {@code card} count in: a Borey V1 in the Levitite medium slot, the Karvel's. */
    static rafasconquest.battle.AirCard slotCard(rafasconquest.battle.AirCard card) {
        return rafasconquest.battle.AirCard.LEVITITE_MEDIUMS.contains(card) ? rafasconquest.battle.AirCard.LEVITITE_FRIGATE : card;
    }

    /** The card slot {@code card}'s craft {@code c} flies as: the Levitite mediums Karvel and Borey in turn. */
    static rafasconquest.battle.AirCard flies(rafasconquest.battle.AirCard card, int c) {
        return card == rafasconquest.battle.AirCard.LEVITITE_FRIGATE ? rafasconquest.battle.AirCard.levititeMedium(c) : card;
    }

    /** Side {@code s}'s craft of slot card {@code card} still flying in {@code sky}, Borey V1s in the Karvel's slot. */
    static int alive(rafasconquest.battle.Sky sky, int s, rafasconquest.battle.AirCard card) {
        if (card != rafasconquest.battle.AirCard.LEVITITE_FRIGATE) {
            return sky.alive(s, card);
        }
        int n = 0;
        for (rafasconquest.battle.AirCard medium : rafasconquest.battle.AirCard.LEVITITE_MEDIUMS) {
            n += sky.alive(s, medium);
        }
        return n;
    }

    /**
     * Two air wings fought it out in {@code sky}, craft by craft: the side left holding the sky (or the stronger, if both
     * hold on) wins, each keeps the craft it has left, and the beaten one flies home.
     */
    void airBattle(War w, rafasconquest.battle.Sky sky, long day, Lands lands) {
        boolean attackerWon = sky.fighting(1) == 0 || sky.fighting(0) > 0 && sky.strength(0) >= sky.strength(1);
        for (int k = 0; k < AirFleet.KINDS; k++) {
            w.attackerAir.fleet().has[k] = alive(sky, 0, airCards()[k]);
            w.defenderAir.fleet().has[k] = alive(sky, 1, airCards()[k]);
        }
        w.attackerAir.fleet().berthFighters(); // a lost carrier's fighters home only as there is room on the rest
        w.defenderAir.fleet().berthFighters();
        log(day, say("battles.air_won", "w", lands.nationName(attackerWon ? w.attacker : w.defender),
                "l", lands.nationName(attackerWon ? w.defender : w.attacker), "county", lands.titleName(new Goal(false, w.target))));
        land(w, !attackerWon);
        if (w.air(attackerWon) != null && w.air(attackerWon).fleet().empty()) {
            land(w, attackerWon);
        }
    }

    /**
     * Two air fleets met at {@code altitude}, 800 blocks apart about (x, z), facing each other: side 0 the first, from
     * the west. Each kind in ranks, heaviest leading.
     */
    public static rafasconquest.battle.Sky sky(AirFleet a, AirFleet d, double altitude, long seed, double x, double z) {
        return sky(a, d, altitude, seed, x, z, airCards());
    }

    /**
     * A Levitite fleet's deployment in three dimensions (the user's, 2026-11-26): each kind its own layer, {back from the
     * front, up from the battle's height} in blocks, by AirFleet kind: cruisers the middle line, frigates over them,
     * corvettes forward and low, fighters on top, bombers over the frigates, missile boats behind and higher, carriers
     * furthest back and highest. Within a kind, columns {@link #DEEP_ACROSS} apart, three deep in height {@link #DEEP_UP} apart.
     * shortcut: the layers are ours, the user gave none.
     */
    static final double[][] DEEP = {{0, 0}, {60, 35}, {-60, -40}, {80, 110}, {120, 75}, {180, 50}, {320, 95}};
    static final double DEEP_ACROSS = 60, DEEP_UP = 16;
    /** A parked fighter's height over its carrier's row (its keel's): the carrier's deck over its levitite cores, and one more. */
    static final double ON_DECK = rafasconquest.style.CarrierDeck.Y + 2;
    /** The order kinds are added in: as their index; a Levitite fleet's carriers before the fighters parked on them. */
    static final int[] KIND_ORDER = {0, 1, 2, 3, 4, 5, 6}, DEEP_ORDER = {AirFleet.LARGE, AirFleet.MEDIUM, AirFleet.LIGHT,
            AirFleet.CARRIERS, AirFleet.MISSILE_BOATS, AirFleet.BOMBERS, AirFleet.FIGHTERS};
    /** Seconds into a battle a carrier's first squad launches, and between its squads. */
    static final double LAUNCH_FIRST = 2, SQUAD_GAP = 3;

    /** As above, each of an air fleet's kinds flying as {@code cards} says (a test battle's broadside ships, say). */
    public static rafasconquest.battle.Sky sky(AirFleet a, AirFleet d, double altitude, long seed, double x, double z,
                                              rafasconquest.battle.AirCard[] cards) {
        rafasconquest.battle.Sky sky = new rafasconquest.battle.Sky(seed, x, z);
        boolean deep = cards[AirFleet.LARGE].levitite(); // a Levitite fleet deploys in three dimensions
        for (int s = 0; s < 2; s++) {
            AirFleet f = s == 0 ? a : d;
            int row = 0;
            List<Integer> carrierRows = new ArrayList<>(); // its carriers' places in the battle, added before their fighters
            for (int k : deep ? DEEP_ORDER : KIND_ORDER) {
                if (deep && k == AirFleet.FIGHTERS && f.has[AirFleet.CARRIERS] > 0) {
                    // Its fighters start on its carriers' decks (the user's, 2026-11-26), six to a carrier at their parking
                    // places, and launch from there: real near players, as the carrier's own fighters are.
                    int carriers = f.has[AirFleet.CARRIERS];
                    double[] at = DEEP[AirFleet.CARRIERS];
                    double facing = s == 0 ? 1 : -1;
                    for (int c = 0; c < f.has[k]; c++) {
                        int on = Math.min(carriers - 1, c / AirFleet.FIGHTERS_A_CARRIER);
                        int[] slot = rafasconquest.style.CarrierDeck.SLOTS[c % rafasconquest.style.CarrierDeck.SLOTS.length];
                        double across = (on / 3 - (carriers - 1) / 3 / 2.0) * DEEP_ACROSS + slot[0];
                        double deck = altitude + at[1] + (on % 3) * DEEP_UP + ON_DECK;
                        int i = sky.add(s, cards[k], x - facing * (400 + at[0]) + facing * slot[1], deck, z + across, facing, 0);
                        if (on < carrierRows.size()) { // parked on it until its squad launches, three at a time
                            sky.park(i, carrierRows.get(on), LAUNCH_FIRST + (c % AirFleet.FIGHTERS_A_CARRIER) / 3 * SQUAD_GAP);
                        }
                    }
                    continue;
                }
                if (deep) {
                    for (int c = 0; c < f.has[k]; c++) {
                        double[] at = DEEP[k];
                        double across = (c / 3 - (f.has[k] - 1) / 3 / 2.0) * DEEP_ACROSS, up = (c % 3) * DEEP_UP;
                        int i = sky.add(s, flies(cards[k], c), x + (s == 0 ? -1 : 1) * (400 + at[0]), altitude + at[1] + up, z + across, s == 0 ? 1 : -1, 0);
                        if (k == AirFleet.CARRIERS) {
                            carrierRows.add(i);
                        }
                    }
                    continue;
                }
                for (int c = 0; c < f.has[k]; c++, row++) {
                    double across = (row / 5 - 2) * 50, up = (row % 5) * 12; // doubled for the tripled hulls (user, 2026-11-25)
                    sky.add(s, cards[k], x + (s == 0 ? -400 : 400), altitude + up, z + across, s == 0 ? 1 : -1, 0);
                }
            }
        }
        sky.formUp();
        return sky;
    }

    /** A side's air wing flies home: what is left of it back to its airfield (if that still stands). */
    private void land(War w, boolean attacking) {
        War.Wing wing = w.air(attacking);
        if (wing != null && airfields.containsKey(wing.county)) {
            airfields.get(wing.county).land(wing.fleet());
        }
        w.air(attacking, null);
    }

    void log(long day, String text) {
        chronicle.add(new Event(day, text));
    }

    static long pair(int a, int b) {
        return ((long) Math.min(a, b) << 16) | Math.max(a, b);
    }

    // ---- kept with the world ----

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (War w : wars) {
            list.add(w.save());
        }
        tag.put("wars", list);
        tag.putLongArray("alliances", alliances.stream().mapToLong(Long::longValue).toArray());
        CompoundTag t = new CompoundTag();
        truces.forEach((k, v) -> t.putLong(Long.toString(k), v));
        tag.put("truces", t);
        CompoundTag c = new CompoundTag();
        conquered.forEach((p, n) -> c.putInt(Integer.toString(p), n));
        tag.put("conquered", c);
        CompoundTag d = new CompoundTag();
        dead.forEach((n, count) -> d.putInt(Integer.toString(n), count));
        tag.put("dead", d);
        CompoundTag sea = new CompoundTag();
        drowned.forEach((n, count) -> sea.putInt(Integer.toString(n), count));
        tag.put("drowned", sea);
        CompoundTag air = new CompoundTag();
        airfields.forEach((county, fleet) -> air.put(Integer.toString(county), fleet.save()));
        tag.put("airfields", air);
        ListTag events = new ListTag();
        for (Event e : chronicle) {
            CompoundTag et = new CompoundTag();
            et.putLong("day", e.day());
            et.putString("text", e.text());
            events.add(et);
        }
        tag.put("chronicle", events);
        tag.putLong("nextWar", nextWar);
        tag.putDouble("moved", moved);
        tag.put("feuds", feuds.save());
        tag.putByteArray("succession", succession.encode());
        return tag;
    }

    public static Politics load(CompoundTag tag) {
        Politics p = new Politics();
        for (Tag t : tag.getList("wars", Tag.TAG_COMPOUND)) {
            p.wars.add(War.load((CompoundTag) t));
        }
        for (long a : tag.getLongArray("alliances")) {
            p.alliances.add(a);
        }
        CompoundTag t = tag.getCompound("truces");
        for (String k : t.getAllKeys()) {
            p.truces.put(Long.parseLong(k), t.getLong(k));
        }
        CompoundTag c = tag.getCompound("conquered");
        for (String k : c.getAllKeys()) {
            p.conquered.put(Integer.parseInt(k), c.getInt(k));
        }
        CompoundTag d = tag.getCompound("dead");
        for (String k : d.getAllKeys()) {
            p.dead.put(Integer.parseInt(k), d.getInt(k));
        }
        CompoundTag sea = tag.getCompound("drowned");
        for (String k : sea.getAllKeys()) {
            p.drowned.put(Integer.parseInt(k), sea.getInt(k));
        }
        CompoundTag air = tag.getCompound("airfields");
        for (String k : air.getAllKeys()) {
            p.airfields.put(Integer.parseInt(k), AirFleet.load(air.getCompound(k)));
        }
        for (Tag e : tag.getList("chronicle", Tag.TAG_COMPOUND)) {
            CompoundTag et = (CompoundTag) e;
            p.chronicle.add(new Event(et.getLong("day"), et.getString("text")));
        }
        p.nextWar = Math.max(1, tag.getLong("nextWar"));
        p.moved = tag.contains("moved") ? tag.getDouble("moved") : -1;
        p.feuds = Feuds.load(tag.getCompound("feuds"));
        p.succession = rafasconquest.people.Succession.decode(tag.getByteArray("succession"));
        return p;
    }

    /** A chronicle line from {@code dialogue/chronicle.toml}. */
    static String say(String key, Object... vars) {
        return rafasconquest.data.Dialogue.say("chronicle." + key, vars);
    }
}
