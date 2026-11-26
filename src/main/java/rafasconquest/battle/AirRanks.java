package rafasconquest.battle;

import rafasconquest.character.Rank;

/**
 * Rising through the ranks in the air (the user's ladder, 2026-11-25): a soldier serves a gun or flies a fighter;
 * corporals, serjeants and captains captain corvettes, frigates and cruisers; a major leads a squadron (their ship and
 * two more), a colonel several; a marshal commands a fleet from the battle table, a grand marshal several from the
 * Grand Strategy map.
 */
public final class AirRanks {
    private AirRanks() {
    }

    /** The least rank that may captain a ship of {@code card}: its size's (light, medium, large). */
    public static Rank captains(AirCard card) {
        return switch (AirGuns.size(card)) {
            case "large" -> Rank.CAPTAIN;
            case "medium" -> Rank.SERJEANT;
            default -> Rank.CORPORAL;
        };
    }

    public static boolean mayCaptain(Rank rank, AirCard card) {
        return rank.compareTo(captains(card)) >= 0;
    }

    /** How many other ships answer to a captain of {@code rank} at their helm: a major's squadron two, a colonel's six, more above. */
    public static int wingmen(Rank rank) {
        return switch (rank) {
            case MAJOR -> 2;
            case COLONEL -> 6;
            case MARSHAL, GRAND_MARSHAL -> 12;
            default -> 0;
        };
    }

    /** Whether {@code rank} may order airships from a battle table (the battle screen): a colonel and up. */
    public static boolean commandsFromTable(Rank rank) {
        return rank.compareTo(Rank.COLONEL) >= 0;
    }

    /** What {@code rank} does in the air, for telling the player. */
    public static String role(Rank rank) {
        return switch (rank) {
            case SOLDIER -> "a gunner or fighter pilot";
            case CORPORAL -> "captain of a corvette";
            case SERJEANT -> "captain of a frigate or smaller";
            case CAPTAIN -> "captain of a cruiser or carrier";
            case MAJOR -> "leader of a squadron: your ship and two more";
            case COLONEL -> "commander of squadrons, from your ship or the battle table";
            case MARSHAL -> "admiral of a fleet, from the battle table";
            case GRAND_MARSHAL -> "admiral of fleets, from the Grand Strategy map";
        };
    }
}
