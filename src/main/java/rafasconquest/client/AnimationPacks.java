package rafasconquest.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The NPC and player animation packs, fetched from their creators' Modrinth pages on first launch
 * (never shipped in our jar) and switched on for good. Order matters: FA+Player loads above Fresh Friends.
 */
final class AnimationPacks {
    private static final Logger LOG = LoggerFactory.getLogger("RafasConquest");

    private record Download(String id, String title, String url, String sha1) {
    }

    private static final Download[] PACKS = {
            new Download("fresh_friends", "Fresh Friends Humans Only",
                    "https://cdn.modrinth.com/data/gLs2VL1h/versions/dMiqzLxZ/Fresh%20Friends%20Humans%20Only%201.2.zip",
                    "8d7534888a955cb1f8c220bd33d4c462f0c78afc"),
            new Download("fa_player", "FA+Player",
                    "https://cdn.modrinth.com/data/TAIMVZCL/versions/Wj7NeGjP/FA%2BPlayer-v1.1.zip",
                    "122e397af111e3dc5fb6b60004aad9464980f13a"),
    };

    private AnimationPacks() {
    }

    static void add(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        // Our own folder, not resourcepacks/, so the packs don't also show up as loose copies.
        Path dir = FMLPaths.GAMEDIR.get().resolve("mods/RafasConquest/resourcepacks");
        for (Download d : PACKS) {
            Path zip = dir.resolve(d.id() + ".zip");
            if (!fetch(d.title(), d.url(), d.sha1(), zip)) {
                continue;
            }
            PackLocationInfo info = new PackLocationInfo("rafasconquest/" + d.id(), Component.literal(d.title()),
                    PackSource.BUILT_IN, Optional.empty());
            Pack pack = Pack.readMetaAndCreate(info, new FilePackResources.FileResourcesSupplier(zip), PackType.CLIENT_RESOURCES,
                    new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) {
                event.addRepositorySource(add -> add.accept(pack));
            }
        }
    }

    /** True when the file is on disk with the right hash, downloading it first if needed (blocks: call off the render thread once in game). */
    static boolean fetch(String what, String url, String sha1, Path zip) {
        try {
            if (Files.exists(zip) && sha1(Files.readAllBytes(zip)).equals(sha1)) {
                return true;
            }
            LOG.info("Downloading {}", what);
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                    .header("User-Agent", "RafasConquest").build();
            byte[] body = http.send(req, HttpResponse.BodyHandlers.ofByteArray()).body();
            if (!sha1(body).equals(sha1)) {
                LOG.warn("{} download didn't match its hash; skipped", what);
                return false;
            }
            Files.createDirectories(zip.getParent());
            Path tmp = zip.resolveSibling(zip.getFileName() + ".tmp");
            Files.write(tmp, body);
            Files.move(tmp, zip, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            LOG.warn("Couldn't get {} ({})", what, e.toString());
            return false;
        }
    }

    private static String sha1(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
    }
}
