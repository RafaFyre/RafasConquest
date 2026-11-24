package rafasconquest.people;

import net.minecraft.world.item.DyeColor;
import rafasconquest.client.map.ClientMapCache;
import rafasconquest.core.SeatCities;
import rafasconquest.map.BaseMap;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The city factions, as Frostpunk 2's: six zeitgeists on three opposing axes (Invention / The Land, Commonweal / Fortune,
 * Reason / Custom), six communities holding one each and ten factions holding one from each axis. A city shows four or
 * five of them ({@link #lineup}), their names filled in for it ("Banks of Weshaven", "Red Shield Oath"). Each has its
 * colours, its symbol (rafasconquest.client.FactionEmblem), its story, and what its people wear (Epic Knights, its Addon and Antique
 * Legacy pieces by name): everyone the same outfit, the leader (the front figure) with an accessory or two more.
 */
public final class CityFactions {
    private static final String A = "magistuarmoryaddon:";
    private static final String AL = "antiquelegacy:";
    private static final String CAP = "minecraft:leather_helmet"; // under hoods, crowns and wreaths: decorations need a piece to sit on
    private static final String LEGS = "minecraft:leather_leggings";
    /** In a hand: Armoury's musket (from the gunpowder mod), not an item by name. */
    public static final String MUSKET = "@musket";

    /**
     * What one figure wears, by item name (Epic Knights' plain, others as mod:name; null leaves the slot empty), and the
     * decorations put on whichever worn piece takes each. "{colour}" in a name is the city's colour for its Shield Oath.
     */
    public record Outfit(String head, String chest, String legs, String feet, String hand, String... decorations) {
    }

    /**
     * A group: its name (with {City}, {Abbr}, {Colour}, {Faith}, {Culture} filled in for the city), a line on who they are,
     * its main colour and trim (the decorations' colour; -1 dye for the Shield Oath, coloured per city), its symbol, how it
     * feels (a word, fervour 0 to 3, liking of the steward 0 to 1: demo values), its leader's skin, its story, and the
     * outfits of its people and its leader.
     */
    public record Group(String name, String about, int dye, int trim, int symbol, String relation, int fervour, float liking, int skin,
                 String[] story, Outfit wear, Outfit lead) {
    }

    // shortcut: mood, liking and shares are demo values until factions have real data; then read them from the city's state
    public static final List<Group> ALL = List.of(
            // --- The communities ---
            new Group("The Peasantry", "The common folk of the city: labourers, craftsmen, the poor",
                    0x5A4A3A, 0x8A7A5A, 13, "Content", 0, 0.55F, 6,
                    new String[]{"Sprung from the fields that fed the first walls, the Peasantry are the hands that raise the city: its labourers, "
                            + "carters and millers, and the poor of its lanes. They ask little of the steward but bread at a fair price, "
                            + "roofs that hold, and a law that falls on all alike.",
                            "Custom is their law: the old rights to common pasture, to glean the fields after harvest, to feast on holy days. "
                                    + "They remember who taxed them in the lean years and who opened the granaries.",
                            "They have bent for generations. Nobody remembers what happens when they stop."},
                    new Outfit(A + "straw_hat", A + "tunic", LEGS, A + "tunic_boots", "minecraft:iron_hoe"),
                    new Outfit(A + "straw_hat", A + "tunic", LEGS, A + "tunic_boots", "minecraft:iron_hoe", A + "leather_gloves_decoration")),
            new Group("The Merchant Guilds", "The guilds of traders and makers who run the city's markets",
                    0x3A4048, 0xC9A24A, 6, "Restless", 1, 0.3F, 1,
                    new String[]{"Born of the market charters that first drew traders to the city's gates, the Guilds bind its merchants, smiths, "
                            + "weavers and moneylenders under their seals. Every weight in the market and every bale leaving the city "
                            + "passes through their hands.",
                            "They hold that coin is the city's true blood: open roads, honest scales and low tolls make a city strong, and a "
                                    + "steward's first duty is to keep trade flowing. They lend to a steward they trust, and remember every penny.",
                            "Loyalty can be bought. The Guilds simply prefer to know the price in advance."},
                    new Outfit(A + "fancy_hat", A + "doublet", LEGS, A + "shoes", "minecraft:writable_book", A + "leather_gloves_decoration"),
                    new Outfit(A + "fancy_hat", A + "doublet", LEGS, A + "shoes", "minecraft:writable_book", A + "leather_gloves_decoration",
                            A + "golden_necklace_decoration", A + "giornea_decoration")),
            new Group("The Great Houses", "The families of standing in the city, old blood and new money",
                    0x7A1E18, 0xC9A24A, 5, "Loyal", 0, 0.8F, 11,
                    new String[]{"Descended from the knights who first held the city for its lords, the Great Houses are its old blood and its new "
                            + "money: families whose names are carved over its gates and whose sons fill its garrison.",
                            "They believe the city was raised by the sword and is held by it. Rank is earned in service and passed down in "
                                    + "blood; order comes from the top, and every man has his station. They stand beside a strong steward "
                                    + "to the last, and circle a weak one like crows.",
                            "They do not ask for power. They remember that it was theirs."},
                    new Outfit(CAP, "ceremonial_chestplate", "knight_leggings", "knight_boots", "steel_bastardsword",
                            "torse_and_mantle_decoration", A + "giornea_decoration"),
                    new Outfit(CAP, "ceremonial_chestplate", "knight_leggings", "knight_boots", "steel_bastardsword",
                            "torse_and_mantle_decoration", A + "giornea_decoration", "minicrown_decoration", A + "hanging_cloth_decoration")),
            new Group("The Artificers", "Millwrights, smiths and engine-builders: the hands behind every wheel and siege engine",
                    0x2A2826, 0xB08D57, 0, "Eager", 0, 0.6F, 3,
                    new String[]{"The Artificers came up from the forges and the mill-races, where a clever hand was worth more than a good name. "
                            + "They build the city's wheels and cranes, and the engines that batter down other cities' walls.",
                            "They believe every hardship is a problem not yet solved: the right gear, the right furnace, the right design. "
                                    + "A steward who funds the workshops will see the city do in a season what once took a generation.",
                            "Give them iron and fire, and they will give you the future. Whether you want it or not."},
                    new Outfit(CAP, "gambeson_chestplate", LEGS, "gambeson_boots", "minecraft:iron_pickaxe",
                            A + "leather_gloves_decoration", A + "shoulder_pads_decoration"),
                    new Outfit(CAP, "gambeson_chestplate", LEGS, "gambeson_boots", "minecraft:clock",
                            A + "leather_gloves_decoration", A + "shoulder_pads_decoration", A + "golden_pince_nez_decoration")),
            new Group("The Learned", "Scholars, physicians, lawyers and scriveners: the city's lettered folk",
                    0x1E2A4A, 0xC0C8D8, 1, "Watchful", 0, 0.5F, 8,
                    new String[]{"The Learned gathered first around the cathedral school and the courts of law, copying, arguing, healing. Today "
                            + "they keep the city's records, draw up its charters and bleed its sick.",
                            "They hold that law and learning, not the dead hand of the past, should guide a city. Ask them why things are done "
                                    + "as they are, and they will tell you; ask them whether they should be, and they will not stop.",
                            "A steward may rule without them. Few have ruled well."},
                    new Outfit(CAP, A + "tunic", LEGS, A + "shoes", "minecraft:book", "hood_decoration", A + "puff_and_slash_robe_decoration"),
                    new Outfit(CAP, A + "tunic", LEGS, A + "shoes", "minecraft:book", AL + "laurel_wreath_decoration",
                            A + "puff_and_slash_robe_decoration", A + "silver_necklace_decoration", A + "golden_pince_nez_decoration")),
            new Group("The Hedgefolk", "Foresters, hunters, herbwives and charcoal burners from the city's edges",
                    0x4A5A2A, 0x7A6A4A, 2, "Wary", 0, 0.45F, 12,
                    new String[]{"The Hedgefolk live where the city's fields give way to the forest: foresters and hunters, herbwives and "
                            + "charcoal burners. Their grandparents were there before the walls, and they mean their grandchildren to be.",
                            "They believe the land gives what is needed to those who know how to ask, and that every new mill and furnace "
                                    + "takes something from it that does not come back.",
                            "The forest was here before the city. They intend it to be here after."},
                    new Outfit(CAP, AL + "celtic_tunic", LEGS, AL + "celtic_tunic_boots", "minecraft:iron_axe",
                            "hood_decoration", AL + "fur_cloak_decoration"),
                    new Outfit(CAP, AL + "celtic_tunic", LEGS, AL + "celtic_tunic_boots", "minecraft:bow",
                            "hood_decoration", AL + "fur_cloak_decoration", "feathers_decoration")),
            // --- The factions ---
            new Group("Banks of {City}", "The city's bankers and their clerks: credit, ledgers and loans to the crown",
                    0x4A2A5A, 0xC9A24A, 3, "Cordial", 0, 0.6F, 2,
                    new String[]{"The Banks of {City} began as a moneychanger's bench in the market square. Now half the city's houses are "
                            + "pledged to them, and the crown itself has learned to knock on their doors.",
                            "They believe wealth is earned by wit and kept by reason, and that new ventures, properly financed, lift the whole "
                                    + "city. Every promise is written down. Every debt comes due.",
                            "They will gladly fund your reign. The interest is negotiable."},
                    new Outfit(A + "fancy_hat", A + "doublet", LEGS, A + "shoes", "minecraft:gold_ingot", A + "giornea_decoration"),
                    new Outfit(A + "fancy_hat", A + "doublet", LEGS, A + "shoes", "minecraft:gold_ingot", A + "giornea_decoration",
                            A + "puff_and_slash_robe_decoration", A + "golden_necklace_decoration", A + "golden_pince_nez_decoration")),
            new Group("The Chartered Company", "Merchant adventurers sailing under royal charter to far markets",
                    0x1E2A44, 0xE8E8E8, 4, "Ambitious", 0, 0.5F, 4,
                    new String[]{"The Chartered Company was founded by a handful of captains who bought a royal charter with borrowed gold. "
                            + "Their ships now carry the city's goods to coasts its founders never heard of.",
                            "They believe the world is wide and the bold should have it: new routes, new instruments, new markets, and the "
                                    + "profits to whoever dares the voyage. A city that will not sail will be bought by one that does.",
                            "Every horizon is a promise. They mean to collect on all of them."},
                    new Outfit(A + "tilted_puff_and_slash_hat", A + "doublet", LEGS, A + "puff_and_slash_boots", "minecraft:compass",
                            A + "blue_puff_and_slash_sleeves_decoration"),
                    new Outfit(A + "tilted_puff_and_slash_hat", A + "doublet", LEGS, A + "puff_and_slash_boots", "minecraft:spyglass",
                            A + "blue_puff_and_slash_sleeves_decoration", A + "golden_necklace_decoration")),
            new Group("{Abbr} Schools of Progress", "Engineers and teachers who mean machines to free the common folk from toil",
                    0x6A6E74, 0xD8741E, 7, "Hopeful", 0, 0.55F, 9,
                    new String[]{"The {Abbr} Schools of Progress grew out of the night classes the Artificers held for apprentices. They teach "
                            + "reading, reckoning and mechanics to anyone who will sit still long enough to learn.",
                            "They believe the mill and the pump should serve everyone, that no child should break their back at a task a "
                                    + "wheel could do, and that a city run by reason needs citizens who can reason.",
                            "Teach a city to think, they say, and it will never kneel again."},
                    new Outfit(CAP, "gambeson_chestplate", LEGS, A + "shoes", "minecraft:book",
                            A + "{colour:orange}_puff_and_slash_sleeves_decoration", A + "leather_gloves_decoration"),
                    new Outfit(CAP, "gambeson_chestplate", LEGS, A + "shoes", "minecraft:book",
                            A + "{colour:orange}_puff_and_slash_sleeves_decoration", A + "leather_gloves_decoration",
                            A + "golden_pince_nez_decoration", A + "plackart_decoration")),
            new Group("The Gun Barons", "Old nobles who took up cannon and powder: the newest arms for the oldest order",
                    0x1A1A1A, 0xE07A1A, 8, "Proud", 1, 0.4F, 10,
                    new String[]{"The Gun Barons are the sons of old houses who saw the first cannon breach a castle wall and understood what "
                            + "it meant. They traded their lances for powder and kept their titles.",
                            "They believe the strong are meant to rule and the old order is worth keeping, but only by whoever has the "
                                    + "newest guns. A lord who will not modernise is a lord waiting to be replaced.",
                            "Tradition, they say, is best defended at a range of three hundred paces."},
                    new Outfit("cuirassier_helmet", "cuirassier_chestplate", A + "black_puff_and_slash_leggings", "cuirassier_boots", MUSKET,
                            A + "orange_puff_and_slash_sleeves_decoration"),
                    new Outfit("cuirassier_helmet", A + "engraved_chestplate", A + "black_puff_and_slash_leggings", "cuirassier_boots", MUSKET,
                            A + "orange_puff_and_slash_sleeves_decoration", A + "royal_plume_decoration", A + "gorget_decoration")),
            new Group("{Colour} Shield Oath", "Citizen soldiers sworn to the city's ancient oath, drilling with pike and musket",
                    -1, 0xE8E8E8, 9, "Steadfast", 0, 0.65F, 5,
                    new String[]{"The {Colour} Shield Oath is older than any house in the city: the oath every free citizen once swore to "
                            + "stand on the walls when the bells rang. Its members still drill every feast day, with pikes and now muskets.",
                            "They believe the city belongs to those who defend it, all of them equally, and that the old oath binds the "
                                    + "steward as much as the sworn. New weapons, old loyalties.",
                            "When the bells ring, they come. They expect the same of you."},
                    new Outfit(A + "late_kettlehat", A + "pikeman_chestplate", LEGS, "gambeson_boots", "iron_pike",
                            A + "{colour}_puff_and_slash_sleeves_decoration"),
                    new Outfit(A + "late_kettlehat", A + "pikeman_chestplate", LEGS, "gambeson_boots", "iron_pike",
                            A + "{colour}_puff_and_slash_sleeves_decoration", A + "landsknecht_{colour}_hat_decoration",
                            A + "landsknecht_feathers_decoration", A + "gorget_decoration")),
            new Group("{Faith}, {City} chapter", "A holy order running hospitals, granaries and mills for the poor",
                    0xE8E4DA, 0x8A2A22, 10, "Devoted", 0, 0.6F, 7,
                    new String[]{"The {City} chapter was founded by a handful of the faithful who turned a mill and a granary over to the poor. "
                            + "Today it keeps the city's hospitals, feeds its hungry and buries its dead.",
                            "They believe charity is a sacred duty and that new ways can serve old faith: a better mill feeds more mouths, a "
                                    + "cleaner hospital saves more souls for the gods. All are equal at the table of the faithful.",
                            "They ask nothing for themselves. They ask a great deal for everyone else."},
                    new Outfit(CAP, A + "tunic", LEGS, A + "shoes", "minecraft:book", "hood_decoration", A + "medieval_cloak_decoration"),
                    new Outfit(CAP, A + "tunic", LEGS, A + "shoes", "minecraft:bread", "hood_decoration", A + "red_cross_medieval_cloak_decoration")),
            new Group("{Culture} Roots", "Wandering faithful and healers who live off the land and share all they have",
                    0xC8BC9A, 0x4A7A2A, 11, "Serene", 0, 0.5F, 13,
                    new String[]{"The {Culture} Roots walk the old pilgrim paths between shrines, healing the sick and sleeping under hedges. "
                            + "They keep the songs and rites of the {Culture} people as they were before the cities.",
                            "They believe the land provides for all who share it, that no one should own what the earth gives freely, and "
                                    + "that the old ways remember what the new ones forget.",
                            "Cut a tree to its stump, they say, and the roots still remember the shape of it."},
                    new Outfit(CAP, AL + "celtic_tunic", LEGS, AL + "celtic_tunic_boots", "minecraft:wheat",
                            "flowercrown_decoration", AL + "antique_cloak_decoration"),
                    new Outfit(CAP, AL + "celtic_tunic", LEGS, AL + "celtic_tunic_boots", "minecraft:oak_sapling",
                            AL + "laurel_wreath_decoration", AL + "antique_cloak_decoration")),
            new Group("Trapping Guilds", "Hardy border hunters and fur traders who keep the old rites of the wilds",
                    0x5A4026, 0x8A8A86, 12, "Gruff", 0, 0.45F, 14,
                    new String[]{"The Trapping Guilds bring the furs and hides of the far woods to the city's markets, and the news of the "
                            + "frontier with them. Their lodges keep rites older than any temple in the city.",
                            "They believe the wilds teach the only lesson that matters: the strong eat and the weak are eaten. They respect "
                                    + "skill, endurance and the old customs, and little else.",
                            "A city is only a camp that forgot it is in the woods."},
                    new Outfit(CAP, A + "chained_gambeson", LEGS, A + "chained_gambeson_boots", "minecraft:crossbow",
                            "hood_decoration", AL + "fur_cloak_decoration"),
                    new Outfit(CAP, A + "chained_gambeson", LEGS, A + "chained_gambeson_boots", "minecraft:rabbit_hide",
                            "hood_decoration", AL + "fur_cloak_decoration", "bear_decoration")),
            new Group("The College of the Winding Rose", "Wandering student-poets and players: free thought, and mockery of lords and priests",
                    0x2E5A32, 0xB0242A, 14, "Mischievous", 1, 0.35F, 0,
                    new String[]{"The College of the Winding Rose has no walls and no charter: only students who left their schools for the "
                            + "road, singing for their supper and writing verses no lord wants to hear. The city calls them Winders.",
                            "They believe every soul is equal, that reason should test every law, and that the land and the open road teach "
                                    + "more than any lecture hall. Nothing is sacred to them except the right to laugh at it.",
                            "Every throne they have mocked still stands. They are patient."},
                    new Outfit(A + "tilted_puff_and_slash_hat", A + "green_puff_and_slash_chestplate", A + "green_puff_and_slash_leggings",
                            A + "puff_and_slash_boots", "minecraft:writable_book", A + "red_puff_and_slash_sleeves_decoration"),
                    new Outfit(A + "tilted_puff_and_slash_hat", A + "green_puff_and_slash_chestplate", A + "green_puff_and_slash_leggings",
                            A + "puff_and_slash_boots", "minecraft:feather", A + "red_puff_and_slash_sleeves_decoration",
                            A + "landsknecht_green_hat_decoration", A + "landsknecht_feathers_decoration", A + "frontal_feather_decoration")),
            new Group("Thornwood Apothecary", "Alchemists and herbalists who harden the body with tinctures, for those who earn them",
                    0x5A3E26, 0x6A3A8A, 15, "Aloof", 0, 0.4F, 15,
                    new String[]{"The Thornwood Apothecariat began in a herb garden behind a ruined priory, where a few physicians studied what "
                            + "the forest's plants could do to the body. Their tinctures now sell for more than silver.",
                            "They believe the body can be made stronger, as a blade is tempered, and that nature holds the means. But such "
                                    + "gifts are not for everyone: only for those with the strength and the wit to earn them.",
                            "The weak call it poison. The Thornwood call it a test."},
                    new Outfit(CAP, A + "tunic", LEGS, A + "shoes", "minecraft:potion",
                            "hood_decoration", A + "puff_and_slash_robe_decoration", A + "leather_gloves_decoration"),
                    new Outfit(CAP, A + "tunic", LEGS, A + "shoes", "minecraft:potion",
                            "hood_decoration", A + "puff_and_slash_robe_decoration", A + "leather_gloves_decoration",
                            A + "golden_pince_nez_decoration")),
            new Group("The Brotherhood of the Wheel", "A sworn lodge of master builders who raise bridges, roads and mills for any crown that pays",
                    0x2F7F74, 0xB0753A, 16, "Guarded", 1, 0.45F, 3,
                    new String[]{"The Brotherhood of the Wheel began as a handful of bridge-wrights who swore to keep their reckonings to "
                            + "themselves. Now its lodges stand in every great city, and no crown builds big without one of its masters.",
                            "They believe the world is made by those who measure it, that a secret kept is a fee earned, and that an oath "
                                    + "binds tighter than any charter. Their rites are old; their numbers are always right.",
                            "Every road you walk, they were paid for. Twice."},
                    // shortcut: no apron piece exists in the Epic Knights mods; the silver necklace stands in for the wheel pendant
                    new Outfit(CAP, A + "tunic", LEGS, A + "tunic_boots", "minecraft:iron_pickaxe", A + "leather_gloves_decoration"),
                    new Outfit(CAP, A + "doublet", LEGS, A + "shoes", "minecraft:compass", A + "leather_gloves_decoration",
                            A + "silver_necklace_decoration")),
            new Group("The BreechWardens", "Divers into other worlds, who build strange engines to learn the secrets of this one",
                    0x1B1525, 0x5FD3D6, 17, "Distant", 1, 0.4F, 12,
                    new String[]{"The BreechWardens raised their first ring in a quarry nobody else would work, and sent a diver through it. "
                            + "She came back with a stone that sang. They have been going through ever since.",
                            "They believe the world is a door with other rooms behind it, that whoever maps them first will understand "
                                    + "everything, and that such knowledge is too dear to give away. They sell what they bring back, never how.",
                            "Not every diver comes back. Not everything that comes back is a diver."},
                    // rank 1–2 look; the leader is rank 5: full dark Maximilian plate, a soul lantern and a black cloak
                    new Outfit(A + "late_greathelm", A + "dark_crusader_chestplate", A + "dark_crusader_leggings", A + "dark_crusader_boots",
                            "minecraft:soul_lantern"),
                    new Outfit(A + "dark_maximilian_helmet", A + "dark_maximilian_chestplate", A + "dark_maximilian_leggings",
                            A + "dark_maximilian_boots", "minecraft:soul_lantern", A + "medieval_cloak_decoration")));

    private static final int CHARTERED_COMPANY = 7;

    /** How far a group reaches: a few provinces, a nation and its neighbours, or the whole world. */
    public enum Scope { REGIONAL, NATIONAL, INTERNATIONAL }

    public static final int BREECHWARDENS = 17;

    /**
     * What a member of {@code group} of faction rank {@code rank} wears: the leader's outfit at rank 5, else the members'.
     * The BreechWardens' plate goes up by rank: 1–2 dark crusader, 3 dark cuirassier, 4 darkblued gothic, 5 dark Maximilian;
     * a cloak from rank 3 (cyan, the group's trim; black on the leader).
     */
    public static Outfit outfit(int group, int rank) {
        Group g = ALL.get(group);
        if (group == BREECHWARDENS && rank == 3) {
            return new Outfit(A + "dark_late_sallet", A + "dark_heavy_cuirassier_chestplate", "cuirassier_leggings",
                    A + "dark_heavy_cuirassier_boots", "minecraft:soul_lantern", A + "medieval_cloak_decoration");
        }
        if (group == BREECHWARDENS && rank == 4) {
            return new Outfit(A + "close_helmet", A + "darkblued_gothic_chestplate", A + "darkblued_gothic_leggings",
                    A + "darkblued_gothic_boots", "minecraft:soul_lantern", A + "medieval_cloak_decoration");
        }
        return rank >= 5 ? g.lead() : g.wear();
    }

    /** The decorations' colour on a member of {@code group} of rank {@code rank}: the group's trim, black on the BreechWardens' leader. */
    public static int trim(int group, int rank) {
        return group == BREECHWARDENS && rank >= 5 ? 0x1D1D21 : ALL.get(group).trim();
    }

    /** Group {@code group}'s scope (an index into {@link #ALL}), as the user set them. */
    public static Scope scope(int group) {
        return switch (group) {
            case 2, 9, 10, 12, 14 -> Scope.NATIONAL; // Great Houses, Gun Barons, Shield Oath, Culture Roots, Winding Rose
            case 7, 11, 16, 17 -> Scope.INTERNATIONAL; // Chartered Company, faith chapters, Brotherhood of the Wheel, BreechWardens
            default -> Scope.REGIONAL;
        };
    }

    /**
     * The groups a city shows, in the order they stand on the rail: their indexes into {@link #ALL}, their names, colours
     * and shares of the city, and the city's colour for its Shield Oath (a dye's name, as "light_blue").
     */
    public record Lineup(int province, String city, int[] groups, String[] names, int[] dyes, int[] shares, String colour) {
        public Group group(int slot) {
            return ALL.get(groups[slot]);
        }

        public int size() {
            return groups.length;
        }

        /** {@code name} with the city's colour for "{colour}", and "{colour:x}" as x (a fixed colour). */
        public String piece(String name) {
            return name == null ? null : name.replaceAll("\\{colour:([a-z_]+)}", "$1").replace("{colour}", colour);
        }
    }

    private CityFactions() {
    }

    /**
     * A city's four or five groups, picked at random by its province (the Chartered Company only in a port).
     * shortcut: no other rule yet (age, piety, frontier); add them when the city's state carries those.
     */
    public static Lineup lineup(SeatCities.City city, String cityName) {
        Random r = new Random(city.province() * 7_919L + 104_729L);
        List<Integer> pool = new ArrayList<>();
        for (int i = 0; i < ALL.size(); i++) {
            if (i != CHARTERED_COMPANY || city.harbour() >= 0) {
                pool.add(i);
            }
        }
        java.util.Collections.shuffle(pool, r);
        int n = 4 + r.nextInt(2);
        int[] groups = pool.subList(0, n).stream().mapToInt(Integer::intValue).toArray();
        DyeColor colour = DyeColor.values()[r.nextInt(DyeColor.values().length)];
        String[] names = new String[n];
        int[] dyes = new int[n];
        int[] weights = new int[n];
        int total = 0;
        for (int i = 0; i < n; i++) {
            Group g = ALL.get(groups[i]);
            names[i] = fill(g.name(), city.province(), cityName, colour);
            dyes[i] = g.dye() >= 0 ? g.dye() : colour.getTextureDiffuseColor() & 0xFFFFFF;
            weights[i] = 5 + r.nextInt(30);
            total += weights[i];
        }
        int[] shares = new int[n];
        int left = 100;
        for (int i = 0; i < n; i++) {
            shares[i] = i == n - 1 ? left : Math.round(100F * weights[i] / total);
            left -= shares[i];
        }
        return new Lineup(city.province(), cityName, groups, names, dyes, shares, colour.getName());
    }

    /** A name or story with the city's {City}, {Abbr}, {Colour}, {Faith} and {Culture} filled in. */
    public static String fill(String text, int province, String cityName, DyeColor colour) {
        if (text.indexOf('{') < 0) {
            return text;
        }
        BaseMap base = rafasconquest.worldgen.ConquestRuntime.map() != null ? rafasconquest.worldgen.ConquestRuntime.map() : ClientMapCache.map();
        Realm realm = base == null ? null : base.realm();
        int nation = base == null ? -1 : base.holders()[province];
        String faith = realm != null && nation >= 0 && nation < realm.nationFaith().length
                ? realm.faiths().get(realm.nationFaith()[nation]).name() : "The Faith";
        String culture = realm != null && nation >= 0 && nation < realm.nationCulture().length
                ? realm.cultures().get(realm.nationCulture()[nation]).name() : "Old";
        String words = colour.getName().replace('_', ' ');
        StringBuilder colourName = new StringBuilder();
        for (String w : words.split(" ")) {
            colourName.append(colourName.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return text.replace("{City}", cityName).replace("{Abbr}", abbreviated(cityName)).replace("{Colour}", colourName)
                .replace("{Faith}", faith).replace("{Culture}", culture);
    }

    /** "Port Aldric" as "P.A.", "Weshaven" as "Wesh.". */
    public static String abbreviated(String name) {
        String[] words = name.trim().split("\\s+");
        if (words.length > 1) {
            StringBuilder b = new StringBuilder();
            for (String w : words) {
                b.append(Character.toUpperCase(w.charAt(0))).append('.');
            }
            return b.toString();
        }
        return name.length() > 5 ? name.substring(0, 4) + "." : name;
    }

    /** The story's paragraphs for slot {@code slot} of {@code lineup}, filled in for the city. */
    public static String[] story(Lineup lineup, int slot) {
        String[] story = lineup.group(slot).story().clone();
        DyeColor colour = DyeColor.byName(lineup.colour(), DyeColor.WHITE);
        for (int i = 0; i < story.length; i++) {
            story[i] = fill(story[i], lineup.province(), lineup.city(), colour);
        }
        return story;
    }

    static {
        assert ALL.stream().map(Group::symbol).distinct().count() == ALL.size() : "each group its own symbol";
        assert abbreviated("Port Aldric").equals("P.A.") && abbreviated("Weshaven").equals("Wesh.");
    }
}
