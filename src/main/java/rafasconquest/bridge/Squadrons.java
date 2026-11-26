package rafasconquest.bridge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import rafasconquest.battle.AirRanks;
import rafasconquest.character.Rank;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A major or above at a helm leads a squadron: up to {@link AirRanks#wingmen} of the nearest ships no one flies keep
 * station off their wing, and fire on whatever their leader's monitor shows as the target. Let go of the helm, and they
 * are their own again.
 */
final class Squadrons {
    private static final int EVERY = 20;
    /** How near (blocks) a ship must be to join a leader, and how far off its wing it keeps station. */
    private static final double JOIN = 250, STATION = 40;

    private Squadrons() {
    }

    static void tick(ServerLevel level) {
        if (level.getGameTime() % EVERY != 0) {
            return;
        }
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            if (c.leader != null && AirshipLink.pilotOf(c.leader) == null) {
                c.leader = null; // their leader let go
                c.goal = null;
            }
        }
        for (AirshipLink.Craft lead : AirshipLink.crafts.values()) {
            if (lead.pilot == null || lead.last == null || !(level.getPlayerByUUID(lead.pilot) instanceof ServerPlayer p)) {
                continue;
            }
            int most = AirRanks.wingmen(rank(p));
            List<AirshipLink.Craft> wing = new ArrayList<>();
            for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
                if (lead.pilot.equals(c.leader)) {
                    wing.add(c);
                }
            }
            while (wing.size() > most) {
                wing.remove(wing.size() - 1).leader = null;
            }
            for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
                if (wing.size() >= most) {
                    break;
                }
                if (c != lead && c.pilot == null && c.leader == null && !c.dummy && c.last != null
                        && !c.id.equals(lead.target) && c.last.distanceTo(lead.last) < JOIN) {
                    c.leader = lead.pilot;
                    wing.add(c);
                }
            }
            UUID foe = HelmView.target(lead);
            for (int k = 0; k < wing.size(); k++) {
                AirshipLink.Craft c = wing.get(k);
                if (foe != null && !foe.equals(c.id)) {
                    c.target = foe; // engage the leader's target
                    c.goal = null;
                } else {
                    int slot = k / 2 + 1, side = k % 2 == 0 ? 1 : -1;
                    Vec3 bow = Airships.bow(level, lead.body);
                    Vec3 b = bow == null ? new Vec3(0, 0, 1) : bow;
                    // in echelon off the leader's quarters
                    c.goal = new double[]{lead.last.x - b.x * STATION * slot + b.z * STATION * slot * side, lead.last.y,
                            lead.last.z - b.z * STATION * slot - b.x * STATION * slot * side};
                    c.target = null;
                }
            }
        }
    }

    /** A player's rank; in creative, any ship and any command. */
    static Rank rank(ServerPlayer p) {
        return p.isCreative() ? Rank.GRAND_MARSHAL : rafasconquest.data.Ranks.get(p.server).of(p.getUUID());
    }
}
