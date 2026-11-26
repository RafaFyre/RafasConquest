package rafasconquest.politics;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import rafasconquest.map.BaseMap;
import rafasconquest.worldgen.ConquestRuntime;

import java.util.Random;

/**
 * The Airfield block's doings: set in a city its placer holds, in the Steam age, it gives that county's city an airfield
 * and so an air fleet ({@link Politics#addAirfield}); broken, the airfield goes. AI nations' cities get theirs by
 * themselves ({@link Politics#buildAirfields}).
 */
public final class Airfields {
    private Airfields() {
    }

    /** A player set an Airfield block at {@code pos}. */
    public static void placed(ServerPlayer player, BlockPos pos) {
        BaseMap map = ConquestRuntime.map();
        if (map == null) {
            return;
        }
        MapLands lands = MapLands.of(map);
        int province = map.provinceIndexAt(pos.getX(), pos.getZ());
        if (!lands.steamAge()) {
            player.sendSystemMessage(Component.literal("Airfields belong to the Steam age, which this world doesn't reach."));
            return;
        }
        int hold = rafasconquest.peerage.Peerage.get(player.server).of(player.getUUID()).hold;
        if (province < 0 || hold < 0 || lands.county(province) != lands.county(hold)) {
            player.sendSystemMessage(Component.literal("An airfield must be set in a city you hold."));
            return;
        }
        int county = lands.county(province);
        if (map.cities().stream().noneMatch(c -> lands.county(c.province()) == county)) {
            player.sendSystemMessage(Component.literal("Your hold has no city for an airfield."));
            return;
        }
        PoliticsData data = PoliticsData.get(player.server);
        if (!data.politics.addAirfield(county, new Random(player.server.overworld().getSeed() ^ pos.asLong()))) {
            player.sendSystemMessage(Component.literal("This city has an airfield already."));
            return;
        }
        data.setDirty();
        AirFleet f = data.politics.airfields().get(county);
        player.sendSystemMessage(Component.literal("Airfield built. Its air fleet: " + f.has[AirFleet.LARGE] + " large, " + f.has[AirFleet.MEDIUM]
                + " medium and " + f.has[AirFleet.LIGHT] + " light airships, " + f.fighters() + " fighters and " + f.bombers() + " bombers"
                + (f.carriers() + f.missileBoats() > 0 ? ", " + f.carriers() + " carriers and " + f.missileBoats() + " missile boats." : ".")));
    }

    /** An Airfield block at {@code pos} was broken: its county's airfield is gone. */
    public static void broken(MinecraftServer server, BlockPos pos) {
        BaseMap map = ConquestRuntime.map();
        int province = map == null ? -1 : map.provinceIndexAt(pos.getX(), pos.getZ());
        if (province >= 0) {
            PoliticsData data = PoliticsData.get(server);
            if (data.politics.removeAirfield(MapLands.of(map).county(province))) {
                data.setDirty();
            }
        }
    }
}
