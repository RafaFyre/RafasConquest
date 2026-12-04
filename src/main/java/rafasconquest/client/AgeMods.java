package rafasconquest.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import rafasconquest.core.Age;

/**
 * The mods each age needs, pinned to their 1.21.1 NeoForge files with hashes (a mod's own required mods listed after it).
 * "Download all" puts the missing ones in the mods folder; they load after a restart.
 */
final class AgeMods {
    /** {@code url} null: nothing to download (always installed, or no 1.21.1 build yet). */
    record Mod(String id, String name, String url, String sha1, String file) {
    }

    private static final String MR = "https://cdn.modrinth.com/data/";
    private static final Mod SIEGEWORKS = new Mod("siegeworks", "Siegeworks", null, null, null); // required in mods.toml
    private static final Mod CREATE = new Mod("create", "Create", MR + "LNytGWDc/versions/UjX6dr61/create-1.21.1-6.0.10.jar",
            "0e97e49837bed766e6f28a4c95b04885d6acc353", "create-1.21.1-6.0.10.jar");

    /** By age id, so ages from other branches (LEVITITE = Apocalypse) find their list once they exist. Add new ones here. */
    private static final Map<String, List<Mod>> BY_AGE = Map.of(
            "BRONZE", List.of(SIEGEWORKS,
                    new Mod("antiquelegacy", "Epic Knights: Antique Legacy",
                            MR + "xODj7fc3/versions/OQOu8iBP/epic-knights-antique-legacy-1.21.1-neoforge-1.14.jar",
                            "b7001cbc20c3865f7596e4a4f6cc69b1b5f7836e", "epic-knights-antique-legacy-1.21.1-neoforge-1.14.jar")),
            "STEEL", List.of(SIEGEWORKS,
                    new Mod("magistuarmoryaddon", "Epic Knights: Addon", null, null, null)), // required in mods.toml
            "GUNPOWDER", List.of(SIEGEWORKS,
                    new Mod("musketmod", "Euweke's Musket Mod", MR + "967vM4zw/versions/hro6S6DK/musketmod-1.21.1-neoforge-1.5.4.jar",
                            "1ba2e36a016afa739eae4e036f24791fd0f91cd3", "musketmod-1.21.1-neoforge-1.5.4.jar"),
                    new Mod("cloth_config", "Cloth Config (for the Musket Mod)", MR + "9s6osm5g/versions/izKINKFg/cloth-config-15.0.140-neoforge.jar",
                            "c3e5733ba4503b102589a026000fd5ce0212f6f2", "cloth-config-15.0.140-neoforge.jar")),
            "STEAM", List.of(CREATE),
            "LEVITITE", List.of(CREATE,
                    new Mod("createbigcannons", "Create Big Cannons", MR + "GWp4jCJj/versions/bOiDu0LS/createbigcannons-5.11.7%2Bmc.1.21.1.jar",
                            "c90ee0b2142e2c58d233e150cb3a24c7cb07eb2d", "createbigcannons-5.11.7+mc.1.21.1.jar"),
                    new Mod("ritchiesprojectilelib", "Ritchie's Projectile Library (for Big Cannons)",
                            MR + "B3pb093D/versions/hZ6B2Z0x/ritchiesprojectilelib-2.1.2%2Bmc.1.21.1-neoforge.jar",
                            "ec2e4996f8bee8714173e603e379fef8a6901765", "ritchiesprojectilelib-2.1.2+mc.1.21.1-neoforge.jar"),
                    // shortcut: only a 1.20.1 build exists; give it a url once it has a 1.21.1 one
                    new Mod("createprotectionpixel", "Create: Protection Pixel", null, null, null),
                    new Mod("aeronautics_bundled", "Create Aeronautics",
                            MR + "oWaK0Q19/versions/demX2roU/create-aeronautics-bundled-1.21.1-1.3.3.jar",
                            "fc2757dad6ac888fc7624865d8ad2d2e02fad8f3", "create-aeronautics-bundled-1.21.1-1.3.3.jar")));

    /** Downloaded this session (or earlier, not yet loaded): waiting for a restart. */
    private static final Set<String> downloaded = ConcurrentHashMap.newKeySet();

    private AgeMods() {
    }

    /** The mods the ticked ages need, each once, in age order. */
    static List<Mod> forAges(Age.Range ages) {
        Map<String, Mod> mods = new LinkedHashMap<>();
        for (Age age : Age.values()) {
            if (ages.has(age)) {
                BY_AGE.getOrDefault(age.name(), List.of()).forEach(m -> mods.putIfAbsent(m.id(), m));
            }
        }
        return new ArrayList<>(mods.values());
    }

    static boolean loaded(Mod m) {
        return ModList.get().isLoaded(m.id());
    }

    static boolean downloaded(Mod m) {
        return downloaded.contains(m.id()) || (m.file() != null && Files.exists(modsDir().resolve(m.file())));
    }

    /** Can be had but isn't here: these block Save settings. */
    static boolean missing(Mod m) {
        return m.url() != null && !loaded(m) && !downloaded(m);
    }

    /** Downloads every missing mod the ages need (blocks: run off the render thread); returns how many came. */
    static int downloadAll(Age.Range ages) {
        int got = 0;
        for (Mod m : forAges(ages)) {
            if (missing(m) && AnimationPacks.fetch(m.name(), m.url(), m.sha1(), modsDir().resolve(m.file()))) {
                downloaded.add(m.id());
                got++;
            }
        }
        return got;
    }

    private static Path modsDir() {
        return FMLPaths.MODSDIR.get();
    }
}
