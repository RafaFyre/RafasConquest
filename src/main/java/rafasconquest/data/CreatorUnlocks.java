package rafasconquest.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import rafasconquest.core.Dojos;

import java.util.EnumSet;
import java.util.Set;

/**
 * What the character creator offers in this world beyond the start: titles and ranks above the start's (after the dev
 * command), and the attunement schools found (the first four are always open).
 */
public final class CreatorUnlocks extends SavedData {
    private static final String NAME = "rafasconquest_creator";
    public static final Set<Dojos.School> START_SCHOOLS = EnumSet.of(Dojos.School.WATER, Dojos.School.FIRE, Dojos.School.WIND, Dojos.School.STONE);
    private boolean titles;
    private final Set<Dojos.School> schools = EnumSet.copyOf(START_SCHOOLS);

    public static CreatorUnlocks get(MinecraftServer server) {
        return SaveGuard.get(server, NAME, CreatorUnlocks::new, CreatorUnlocks::load);
    }

    public boolean titles() {
        return titles;
    }

    public void unlockTitles() {
        titles = true;
        setDirty();
    }

    public Set<Dojos.School> schools() {
        return schools;
    }

    public void unlock(Dojos.School school) {
        schools.add(school);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        tag.putBoolean("titles", titles);
        tag.putIntArray("schools", schools.stream().mapToInt(Enum::ordinal).toArray());
        return tag;
    }

    private static CreatorUnlocks load(CompoundTag tag) {
        CreatorUnlocks u = new CreatorUnlocks();
        u.titles = tag.getBoolean("titles");
        for (int s : tag.getIntArray("schools")) {
            if (s >= 0 && s < Dojos.School.values().length) {
                u.schools.add(Dojos.School.values()[s]);
            }
        }
        return u;
    }
}
