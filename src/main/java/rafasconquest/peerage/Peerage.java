package rafasconquest.peerage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The players' standing, saved with the world: each player's noble title and renown on both ladders, the county they
 * hold (if any) and their liege, the nobles who know them (whom they have done a quest for), the quests they have read
 * and taken, and their merits in battle; and which counties players hold, and what became of the characters they
 * replaced ("died", "dismissed").
 */
public final class Peerage extends SavedData {
    private static final String NAME = "rafasconquest_peerage";

    /** A merit in battle: a battle the player's side won, with them in it; spent when it earns them land. */
    public record Merit(String battle, int x, int z, String nation, List<String> officers) {
    }

    /** A quest taken, with how far along it is. */
    public static final class Taken {
        public final Quest quest;
        public int kills;
        public boolean reached;

        Taken(Quest quest) {
            this.quest = quest;
        }

        /** Whether it only wants reporting to its giver. */
        public boolean ready() {
            return switch (quest.type()) {
                case DELIVER -> reached;
                case SCOUT -> reached;
                case CLEAR -> kills >= quest.need();
            };
        }
    }

    /** A player's standing. */
    public static final class Peer {
        public String name = "";
        public NobleTitle title = NobleTitle.NONE;
        public int nobleRenown;
        public int militaryRenown;
        /** The county held (its seat province), and the character they serve as vassal (-1: none). */
        public int hold = -1;
        public int liege = -1;
        /** The character whose place they took (-1: none): that character's traits and bonds are the player's. */
        public int persona = -1;
        /** Their own bank account, in copper ({@link Treasury}). */
        public long bank;
        public final Set<Integer> known = new HashSet<>();
        /** The characters sworn to them as vassals. */
        public final Set<Integer> vassals = new HashSet<>();
        /** Each vassal's job in battle, as the player assigned it (heavy infantry if none). */
        public final Map<Integer, rafasconquest.character.Job> vassalJobs = new HashMap<>();
        /** Their retinue: the recruits they hired who became characters, following them (entity, name). */
        public final Map<UUID, String> retinue = new java.util.LinkedHashMap<>();
        /** The quests read on a board, not yet taken, by id. */
        public final Map<Long, Quest> read = new HashMap<>();
        public final List<Taken> taken = new ArrayList<>();
        public final List<Merit> merits = new ArrayList<>();

        public Taken taken(long id) {
            for (Taken t : taken) {
                if (t.quest.id() == id) {
                    return t;
                }
            }
            return null;
        }
    }

    private final Map<UUID, Peer> peers = new HashMap<>();
    private final Map<Integer, UUID> heldBy = new HashMap<>();
    private final Map<Integer, String> fates = new HashMap<>();
    /** Each city's army, by its seat province: raised (at random) the first time it is asked for. */
    final Map<Integer, Garrison> garrisons = new HashMap<>();
    /** Each port city's fleet, by its seat province, a force apart from its army: raised the first time it is asked for. */
    final Map<Integer, Garrison> fleets = new HashMap<>();
    /** Armies spawned on the grand strategy map in creative; an army's id is its index here. */
    final List<Garrison> spawned = new java.util.ArrayList<>();

    public static Peerage get(MinecraftServer server) {
        return rafasconquest.data.SaveGuard.get(server, NAME, Peerage::new, Peerage::load);
    }

    public Peer of(UUID player) {
        return peers.computeIfAbsent(player, k -> new Peer());
    }

    public Map<UUID, Peer> peers() {
        return peers;
    }

    /** The player holding a county (by its seat province), or null. */
    public UUID heldBy(int province) {
        return heldBy.get(province);
    }

    /** What became of a county's character holder, if a player replaced them: "died", "dismissed", or null. */
    public String fate(int province) {
        return fates.get(province);
    }

    public Map<Integer, UUID> holdings() {
        return heldBy;
    }

    public Map<Integer, String> fates() {
        return fates;
    }

    public Garrison garrison(int province, net.minecraft.util.RandomSource random) {
        Garrison g = garrisons.get(province);
        if (g == null) {
            garrisons.put(province, g = Garrison.raise(random));
            setDirty();
        }
        return g;
    }

    /**
     * A port city's fleet, in its harbour off the port at {@code harbour} (x, z) while it has not put to sea (or came
     * back beaten); null for a city with no port ({@code harbour} null).
     */
    @org.jetbrains.annotations.Nullable
    public Garrison fleet(int province, net.minecraft.util.RandomSource random, @org.jetbrains.annotations.Nullable double[] harbour) {
        if (harbour == null) {
            return null;
        }
        Garrison g = fleets.get(province);
        if (g == null) {
            fleets.put(province, g = Garrison.raiseFleet(random, harbour[0], harbour[1]));
            setDirty();
        } else if (g.home()) {
            g.fromX = g.toX = harbour[0]; // a fleet is never home in its city: it lies in harbour
            g.fromZ = g.toZ = harbour[1];
            setDirty();
        }
        return g;
    }

    /** A player takes a county; the character who held it (if any) is gone, as {@code fate} says. */
    public void grant(UUID player, int province, int liege, String fate) {
        Peer peer = of(player);
        peer.hold = province;
        peer.liege = liege;
        peer.title = NobleTitle.COUNT;
        heldBy.put(province, player);
        if (fate != null) {
            fates.put(province, fate);
        }
        setDirty();
    }

    /** A player gives up their county (if any) and their liege; the county stays without its old character. */
    public void release(UUID player) {
        Peer peer = of(player);
        if (peer.hold >= 0) {
            heldBy.remove(peer.hold, player);
        }
        peer.hold = -1;
        peer.liege = -1;
        setDirty();
    }

    /** Whether a hold's character has been replaced by a player, or is gone. */
    public boolean replaced(int province) {
        return heldBy.containsKey(province) || fates.containsKey(province);
    }

    /**
     * Characters have died, each {the dead, their heir or -1}: a player sworn to one is sworn to their heir now, and one
     * sworn to a player is followed by their heir, if any.
     */
    public void inherited(List<int[]> deaths) {
        for (int[] d : deaths) {
            for (Peer p : peers.values()) {
                if (p.liege == d[0]) {
                    p.liege = d[1];
                }
                if (p.vassals.remove(d[0]) && d[1] >= 0) {
                    p.vassals.add(d[1]);
                    rafasconquest.character.Job job = p.vassalJobs.remove(d[0]);
                    if (job != null) {
                        p.vassalJobs.put(d[1], job);
                    }
                }
                if (p.known.contains(d[0]) && d[1] >= 0) {
                    p.known.add(d[1]); // the heir knows what the player did for their family
                }
            }
        }
        if (!deaths.isEmpty()) {
            setDirty();
        }
    }

    public void changed() {
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        CompoundTag list = new CompoundTag();
        peers.forEach((id, p) -> {
            CompoundTag t = new CompoundTag();
            t.putString("name", p.name);
            t.putString("title", p.title.name());
            t.putInt("nobleRenown", p.nobleRenown);
            t.putInt("militaryRenown", p.militaryRenown);
            t.putInt("hold", p.hold);
            t.putInt("liege", p.liege);
            t.putInt("persona", p.persona);
            t.putLong("bank", p.bank);
            t.putIntArray("known", p.known.stream().mapToInt(Integer::intValue).toArray());
            t.putIntArray("vassals", p.vassals.stream().mapToInt(Integer::intValue).toArray());
            CompoundTag retinue = new CompoundTag();
            p.retinue.forEach((member, name) -> retinue.putString(member.toString(), name));
            t.put("retinue", retinue);
            CompoundTag jobs = new CompoundTag();
            p.vassalJobs.forEach((v, job) -> jobs.putString(String.valueOf(v), job.id()));
            t.put("vassalJobs", jobs);
            ListTag read = new ListTag();
            p.read.values().forEach(q -> read.add(q.save()));
            t.put("read", read);
            ListTag taken = new ListTag();
            for (Taken q : p.taken) {
                CompoundTag qt = q.quest.save();
                qt.putInt("kills", q.kills);
                qt.putBoolean("reached", q.reached);
                taken.add(qt);
            }
            t.put("taken", taken);
            ListTag merits = new ListTag();
            for (Merit m : p.merits) {
                CompoundTag mt = new CompoundTag();
                mt.putString("battle", m.battle());
                mt.putInt("x", m.x());
                mt.putInt("z", m.z());
                mt.putString("nation", m.nation());
                mt.putString("officers", String.join("\n", m.officers()));
                merits.add(mt);
            }
            t.put("merits", merits);
            list.put(id.toString(), t);
        });
        tag.put("peers", list);
        CompoundTag held = new CompoundTag();
        heldBy.forEach((province, id) -> held.putUUID(Integer.toString(province), id));
        tag.put("heldBy", held);
        CompoundTag gone = new CompoundTag();
        fates.forEach((province, fate) -> gone.putString(Integer.toString(province), fate));
        tag.put("fates", gone);
        CompoundTag armies = new CompoundTag();
        garrisons.forEach((province, g) -> armies.put(Integer.toString(province), g.save()));
        tag.put("garrisons", armies);
        CompoundTag fleetsTag = new CompoundTag();
        fleets.forEach((province, g) -> fleetsTag.put(Integer.toString(province), g.save()));
        tag.put("fleets", fleetsTag);
        ListTag spawnedTag = new ListTag();
        spawned.forEach(g -> spawnedTag.add(g.save()));
        tag.put("spawned", spawnedTag);
        return tag;
    }

    private static Peerage load(CompoundTag tag) {
        Peerage data = new Peerage();
        CompoundTag list = tag.getCompound("peers");
        for (String key : list.getAllKeys()) {
            CompoundTag t = list.getCompound(key);
            Peer p = new Peer();
            p.name = t.getString("name");
            p.title = NobleTitle.valueOf(t.getString("title").isEmpty() ? "NONE" : t.getString("title"));
            p.nobleRenown = t.getInt("nobleRenown");
            p.militaryRenown = t.getInt("militaryRenown");
            p.hold = t.getInt("hold");
            p.liege = t.getInt("liege");
            p.persona = t.contains("persona") ? t.getInt("persona") : -1; // older saves have none
            p.bank = t.getLong("bank");
            for (int v : t.getIntArray("vassals")) {
                p.vassals.add(v);
            }
            CompoundTag jobs = t.getCompound("vassalJobs");
            for (String v : jobs.getAllKeys()) {
                p.vassalJobs.put(Integer.parseInt(v), rafasconquest.character.Job.byId(jobs.getString(v)));
            }
            CompoundTag retinue = t.getCompound("retinue");
            for (String id : retinue.getAllKeys()) {
                p.retinue.put(UUID.fromString(id), retinue.getString(id));
            }
            for (int k : t.getIntArray("known")) {
                p.known.add(k);
            }
            for (Tag rt : t.getList("read", Tag.TAG_COMPOUND)) {
                Quest q = Quest.load((CompoundTag) rt);
                p.read.put(q.id(), q);
            }
            for (Tag qt : t.getList("taken", Tag.TAG_COMPOUND)) {
                Taken q = new Taken(Quest.load((CompoundTag) qt));
                q.kills = ((CompoundTag) qt).getInt("kills");
                q.reached = ((CompoundTag) qt).getBoolean("reached");
                p.taken.add(q);
            }
            for (Tag mt : t.getList("merits", Tag.TAG_COMPOUND)) {
                CompoundTag m = (CompoundTag) mt;
                String officers = m.getString("officers");
                p.merits.add(new Merit(m.getString("battle"), m.getInt("x"), m.getInt("z"), m.getString("nation"),
                        officers.isEmpty() ? List.of() : List.of(officers.split("\n"))));
            }
            data.peers.put(UUID.fromString(key), p);
        }
        CompoundTag held = tag.getCompound("heldBy");
        for (String key : held.getAllKeys()) {
            data.heldBy.put(Integer.parseInt(key), held.getUUID(key));
        }
        CompoundTag gone = tag.getCompound("fates");
        for (String key : gone.getAllKeys()) {
            data.fates.put(Integer.parseInt(key), gone.getString(key));
        }
        CompoundTag armies = tag.getCompound("garrisons");
        for (String key : armies.getAllKeys()) {
            data.garrisons.put(Integer.parseInt(key), Garrison.load(armies.getCompound(key)));
        }
        CompoundTag fleetsTag = tag.getCompound("fleets");
        for (String key : fleetsTag.getAllKeys()) {
            data.fleets.put(Integer.parseInt(key), Garrison.load(fleetsTag.getCompound(key)));
        }
        // Older saves mixed ships into a city's army: they go to its fleet, which puts to sea from its harbour once asked for.
        data.garrisons.forEach((province, g) -> {
            g.fleet = false;
            List<int[]> ships = g.strip();
            if (!ships.isEmpty()) {
                Garrison f = data.fleets.computeIfAbsent(province, p -> {
                    Garrison n = new Garrison();
                    n.fleet = true;
                    return n;
                });
                ships.forEach(s -> {
                    f.units.add(s[0]);
                    f.men.add(s[1]);
                });
            }
        });
        for (Tag st : tag.getList("spawned", Tag.TAG_COMPOUND)) {
            Garrison g = Garrison.load((CompoundTag) st);
            int dropped = g.strip().size();
            if (dropped > 0) {
                rafasconquest.RafasConquest.LOGGER.warn("Grand strategy: a spawned {} held {} card(s) of the other kind; they are dropped",
                        g.fleet ? "fleet" : "army", dropped);
            }
            data.spawned.add(g);
        }
        return data;
    }

    /** Taking a quest. */
    public Taken take(UUID player, Quest quest) {
        Peer peer = of(player);
        Taken t = new Taken(quest);
        peer.taken.add(t);
        setDirty();
        return t;
    }
}
