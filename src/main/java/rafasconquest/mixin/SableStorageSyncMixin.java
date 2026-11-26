package rafasconquest.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.nio.file.OpenOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * Sable opens its sub-level storage files with DSYNC, so every header and ship write waits on the disk; an autosave
 * after an air battle (each missile, fighter and wreck gone since rewrites the 16 KB header) froze the server 2.8 s
 * (Spark HKT8MgOFMu, 2026-11-26). Without it the writes are buffered as vanilla singleplayer region files are, and
 * Sable's saveAll still ends in {@code flush} (FileChannel.force) for each file, so a save is on disk when it ends.
 */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.storage.region.SubLevelStorageFile", remap = false)
public class SableStorageSyncMixin {
    @ModifyArg(method = "<init>(Ljava/nio/file/Path;Ljava/nio/file/Path;I)V",
            at = @At(value = "INVOKE", target = "Ljava/nio/channels/FileChannel;open(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/nio/channels/FileChannel;"),
            index = 1)
    private OpenOption[] rafasconquest$noDsync(OpenOption[] options) {
        return Arrays.stream(options).filter(o -> o != StandardOpenOption.DSYNC).toArray(OpenOption[]::new);
    }
}
