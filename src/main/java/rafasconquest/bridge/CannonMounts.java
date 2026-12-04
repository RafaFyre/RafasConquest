package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCannonPropellantBlock;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

import java.lang.reflect.Method;
import java.util.List;

/** {@link CannonLink}'s side that touches Big Cannons; only called once it is known to be installed. */
final class CannonMounts {
    private static Method ballistics;

    private CannonMounts() {
    }

    private static net.minecraft.world.level.block.state.BlockState block(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", id)).defaultBlockState();
    }

    /**
     * A steel Big Cannon's blocks, in a hull's frame: its mount at (x, y, z) facing {@code along}, and two above it (as
     * the mount looks for it) the cannon laid along {@code along}: a quick-firing breech behind, the chamber over the
     * mount, two barrels before it.
     */
    static List<rafasconquest.style.ShipHulls.Part> bigCannon(int x, int y, int z, net.minecraft.core.Direction along) {
        var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        var mount = block("cannon_mount")
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, along)
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.VERTICAL_DIRECTION, net.minecraft.core.Direction.DOWN);
        int dx = along.getStepX(), dz = along.getStepZ(), cy = y + 2;
        return List.of(new rafasconquest.style.ShipHulls.Part(x, y, z, mount),
                new rafasconquest.style.ShipHulls.Part(x - dx, cy, z - dz, block("steel_quickfiring_breech").setValue(facing, along)),
                new rafasconquest.style.ShipHulls.Part(x, cy, z, block("steel_cannon_chamber").setValue(facing, along)),
                new rafasconquest.style.ShipHulls.Part(x + dx, cy, z + dz, block("steel_cannon_barrel").setValue(facing, along)),
                new rafasconquest.style.ShipHulls.Part(x + 2 * dx, cy, z + 2 * dz, block("steel_cannon_barrel").setValue(facing, along)));
    }

    /**
     * A steel autocannon's blocks, as {@link #bigCannon}'s: its mount at (x, y, z) facing {@code along}, and two above it
     * the gun laid along {@code along}: the breech behind, the recoil spring over the mount, two barrels before it.
     */
    static List<rafasconquest.style.ShipHulls.Part> autocannon(int x, int y, int z, net.minecraft.core.Direction along) {
        var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        var mount = block("cannon_mount")
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, along)
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.VERTICAL_DIRECTION, net.minecraft.core.Direction.DOWN);
        int dx = along.getStepX(), dz = along.getStepZ(), cy = y + 2;
        return List.of(new rafasconquest.style.ShipHulls.Part(x, y, z, mount),
                new rafasconquest.style.ShipHulls.Part(x - dx, cy, z - dz, block("steel_autocannon_breech").setValue(facing, along)),
                new rafasconquest.style.ShipHulls.Part(x, cy, z, block("steel_autocannon_recoil_spring").setValue(facing, along)),
                new rafasconquest.style.ShipHulls.Part(x + dx, cy, z + dz, block("steel_autocannon_barrel").setValue(facing, along)),
                new rafasconquest.style.ShipHulls.Part(x + 2 * dx, cy, z + 2 * dz, block("steel_autocannon_barrel").setValue(facing, along)));
    }

    /** An autocannon's fire rate once fitted (Big Cannons' 1–15, as a redstone signal sets it): the crew fire each round themselves. */
    private static final int AUTO_FIRE_RATE = 15;
    /** Rounds an autocannon's breech is filled with when fitted. */
    private static final int AUTO_ROUNDS = 4;

    /** A fuzed flak round in its cartridge, a tracer, as an autocannon takes it. */
    private static net.minecraft.world.item.ItemStack autoRound() {
        net.minecraft.world.item.ItemStack cartridge = new net.minecraft.world.item.ItemStack(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "autocannon_cartridge")));
        // Flak with a proximity fuze: it bursts by a hull it passes, or at the end of its flight (an AP round never bursts).
        net.minecraft.world.item.ItemStack round = new net.minecraft.world.item.ItemStack(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "flak_autocannon_round")));
        round.set(rbasamoyai.createbigcannons.index.CBCDataComponents.FUZE, net.minecraft.world.item.component.ItemContainerContents.fromItems(java.util.List.of(
                new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "proximity_fuze"))))));
        rbasamoyai.createbigcannons.munitions.autocannon.AutocannonCartridgeItem.writeProjectile(round, cartridge); // round first: swapped, it silently does nothing
        // Every round a tracer (the user's, 2026-11-25); Big Cannons sets it only on a cartridge with its round in.
        if (cartridge.getItem() instanceof rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem ammo) {
            ammo.setTracer(cartridge, true);
        }
        return cartridge;
    }

    @org.jetbrains.annotations.Nullable
    private static rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity breech(AbstractMountedCannonContraption cannon) {
        for (BlockEntity be : cannon.presentBlockEntities.values()) {
            if (be instanceof rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity b) {
                return b;
            }
        }
        return null;
    }

    /**
     * An assembled autocannon's breech topped up with up to {@code rounds} AP rounds, its spent cases taken out (else
     * Big Cannons drops them on the deck), and its fire rate set so a crew's shot goes off. True with a round in it after.
     */
    private static boolean loadAuto(rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption cannon, int rounds) {
        var breech = breech(cannon);
        if (breech == null) {
            return false;
        }
        breech.setOutputBuffer(net.minecraft.world.item.ItemStack.EMPTY);
        breech.setFireRate(0); // 0 till our gunner fires it (fire): at a rate, Big Cannons fires loaded rounds by itself
        for (int i = 0; i < rounds && !breech.isInputFull(); i++) {
            breech.getInputBuffer().add(autoRound());
        }
        breech.setChanged();
        return !breech.getInputBuffer().isEmpty();
    }

    /**
     * A crew reloads the assembled cannon on the mount at {@code pos}, as its blocks lie in the cannon: the spent case
     * out of its chamber, a full big cartridge in, a solid shot before it, and its quick-firing breech shut (Big Cannons
     * won't fire it open); an autocannon, a round into its breech. True when it is loaded after; false when there is no
     * cannon or it couldn't be loaded.
     */
    static boolean reload(ServerLevel level, BlockPos pos) {
        return reload(level, pos, "createbigcannons:solid_shot");
    }

    /**
     * The calibre class of the cannon on the mount at {@code pos}, from its blocks' ids (Calibre.of): a thick chamber
     * super-heavy, a built-up one heavy, an autocannon light.
     */
    static rafasconquest.battle.Calibre calibre(ServerLevel level, BlockPos pos) {
        PitchOrientedContraptionEntity entity = cannon(level, pos);
        if (entity == null || !(entity.getContraption() instanceof AbstractMountedCannonContraption cannon)) {
            return rafasconquest.battle.Calibre.MEDIUM;
        }
        List<String> ids = new java.util.ArrayList<>();
        for (var info : cannon.getBlocks().values()) {
            ids.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(info.state().getBlock()).toString());
        }
        return rafasconquest.battle.Calibre.of(ids);
    }

    /** As {@link #reload(ServerLevel, BlockPos)}, the shot before the cartridge {@code shell}, fuzed to burst on impact. */
    static boolean reload(ServerLevel level, BlockPos pos, String shell) {
        PitchOrientedContraptionEntity entity = cannon(level, pos);
        if (entity == null || !(entity.getContraption() instanceof AbstractMountedCannonContraption cannon)) {
            return false;
        }
        if (cannon instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption auto) {
            return loadAuto(auto, 1);
        }
        var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        var filled = rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock.FILLED;
        // The chamber its breech opens into, loaded away from the breech: chambers may be built facing either way (the
        // Tolstyak's face their breech, 2026-11-30), so a chamber's own facing is only used with no breech by any.
        BlockPos at = null;
        net.minecraft.core.Direction along = null;
        for (java.util.Map.Entry<BlockPos, BlockEntity> e : cannon.presentBlockEntities.entrySet()) {
            if (!(e.getValue() instanceof IBigCannonBlockEntity)
                    || !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(e.getValue().getBlockState().getBlock()).getPath().endsWith("cannon_chamber")) {
                continue;
            }
            net.minecraft.core.Direction f = e.getValue().getBlockState().getValue(facing);
            if (isBreech(cannon, e.getKey().relative(f)) || isBreech(cannon, e.getKey().relative(f.getOpposite()))) {
                at = e.getKey();
                along = isBreech(cannon, at.relative(f)) ? f.getOpposite() : f;
                break;
            }
            if (at == null) {
                at = e.getKey();
                along = f;
            }
        }
        if (at != null && cannon.presentBlockEntities.get(at) instanceof IBigCannonBlockEntity chamber) {
            BlockPos front = at.relative(along);
            if (!(cannon.presentBlockEntities.get(front) instanceof IBigCannonBlockEntity barrel)) {
                return false;
            }
            var charge = (rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior) chamber.cannonBehavior();
            var slot = (rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior) barrel.cannonBehavior();
            // Firing burns the cartridge but leaves its case in the chamber: that comes out first.
            var in = charge.block().state();
            if (!in.isAir() && !(in.hasProperty(filled) && in.getValue(filled))) {
                charge.removeBlock();
            }
            net.minecraft.nbt.CompoundTag power = new net.minecraft.nbt.CompoundTag();
            power.putInt("Power", CARTRIDGE_POWER);
            if (charge.block().state().isAir()) {
                charge.tryLoadingBlock(new StructureTemplate.StructureBlockInfo(at,
                        block("big_cartridge").setValue(facing, along).setValue(filled, true), power));
            }
            if (slot.block().state().isAir()) {
                slot.tryLoadingBlock(new StructureTemplate.StructureBlockInfo(front, shellBlock(shell).setValue(facing, along), fuzed(level, shell)));
            }
            for (BlockEntity be : cannon.presentBlockEntities.values()) {
                if (be instanceof rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity breech
                        && breech.getOpenProgress() > 0 && breech.getOpenDirection() >= 0) {
                    breech.toggleOpening(); // shut it again
                }
            }
            var now = charge.block().state();
            return now.hasProperty(filled) && now.getValue(filled) && !slot.block().state().isAir();
        }
        return false;
    }

    /** Whether the cannon's block at {@code pos} is a breech (quick-firing, sliding or screw). */
    private static boolean isBreech(AbstractMountedCannonContraption cannon, BlockPos pos) {
        BlockEntity be = cannon.presentBlockEntities.get(pos);
        return be != null && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath().contains("breech");
    }

    /** A shell's block by id (createbigcannons:he_shell); solid shot when it isn't one. */
    private static net.minecraft.world.level.block.state.BlockState shellBlock(String id) {
        var b = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse(id));
        var state = b.map(net.minecraft.world.level.block.Block::defaultBlockState).orElse(null);
        return state != null && state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING) ? state : block("solid_shot");
    }

    /**
     * A fuzed shell's block data: an impact fuze in it (an HE or AP shell without one never bursts); none for shot.
     * shortcut: the "Fuze" tag is Big Cannons' fuzed block entity's, as read from its saves; check a heavy gun's shells burst.
     */
    private static net.minecraft.nbt.CompoundTag fuzed(ServerLevel level, String shell) {
        if (shell.endsWith("shot")) {
            return null;
        }
        var fuze = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "impact_fuze")));
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.put("Fuze", fuze.save(level.registryAccess()));
        return tag;
    }

    /** Big cartridge power loaded into a fitted gun. shortcut: a guess (the cartridge's full power), until tested. */
    private static final int CARTRIDGE_POWER = 4;
    private static Method assemble;

    /**
     * Every Cannon Mount between {@code min} and {@code max} (a ship's plot) not yet assembled: its cannon loaded (a big
     * cartridge in the chamber, a solid shot before it) and assembled, as a redstone pulse would, each assembled one added
     * to {@code assembled}. What happened, a line each.
     */
    static List<String> fit(ServerLevel level, BlockPos min, BlockPos max, List<BlockPos> assembled) {
        List<String> said = new java.util.ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!(level.getBlockEntity(pos) instanceof CannonMountBlockEntity mount) || mount.getContraption() != null) {
                continue;
            }
            BlockPos at = pos.immutable();
            net.minecraft.core.Direction along = mount.getBlockState()
                    .getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            BlockPos chamber = at.above(2), front = chamber.relative(along);
            join(level, chamber, along);
            net.minecraft.nbt.CompoundTag power = new net.minecraft.nbt.CompoundTag();
            power.putInt("Power", CARTRIDGE_POWER);
            boolean charged = level.getBlockEntity(chamber) instanceof IBigCannonBlockEntity c && c.cannonBehavior().tryLoadingBlock(
                    new StructureTemplate.StructureBlockInfo(chamber, block("big_cartridge").setValue(
                            net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, along)
                            .setValue(rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock.FILLED, true), power));
            boolean shot = level.getBlockEntity(front) instanceof IBigCannonBlockEntity b && b.cannonBehavior().tryLoadingBlock(
                    new StructureTemplate.StructureBlockInfo(front, block("solid_shot").setValue(
                            net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, along), null));
            String how;
            try {
                if (assemble == null) {
                    assemble = CannonMountBlockEntity.class.getDeclaredMethod("assemble");
                    assemble.setAccessible(true);
                }
                assemble.invoke(mount);
                how = mount.getContraption() != null ? "assembled" : "NOT assembled (no cannon found 2 above?)";
                if (mount.getContraption() != null) {
                    assembled.add(at);
                    if (mount.getContraption().getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption auto) {
                        charged = shot = loadAuto(auto, AUTO_ROUNDS); // an autocannon's rounds go in its breech once assembled
                        how = "autocannon " + how;
                    }
                }
            } catch (java.lang.reflect.InvocationTargetException e) {
                // Big Cannons says why in its own words (the exception's message is null).
                how = "NOT assembled: " + (e.getCause() instanceof com.simibubi.create.content.contraptions.AssemblyException ae
                        && ae.component != null ? ae.component.getString() : String.valueOf(e.getCause()));
            } catch (ReflectiveOperationException | RuntimeException e) {
                how = "NOT assembled: " + e;
            }
            said.add("Gun at " + at.toShortString() + ": " + how + ", cartridge " + (charged ? "in" : "NOT in")
                    + ", shot " + (shot ? "in" : "NOT in"));
        }
        return said;
    }

    /**
     * Joins the cannon blocks in a line through {@code chamber} along {@code along} into one cannon, as placing them by hand
     * does: Big Cannons assembles only blocks each marked as joined to the next, and blocks set in code are joined to none.
     */
    private static void join(ServerLevel level, BlockPos chamber, net.minecraft.core.Direction along) {
        List<BlockPos> line = new java.util.ArrayList<>();
        for (net.minecraft.core.Direction way : new net.minecraft.core.Direction[]{along.getOpposite(), along}) {
            for (BlockPos p = way == along ? chamber.relative(way) : chamber;
                 level.getBlockEntity(p) instanceof rbasamoyai.createbigcannons.cannons.ICannonBlockEntity<?>; p = p.relative(way)) {
                line.add(p);
            }
        }
        for (BlockPos p : line) {
            if (level.getBlockState(p).getBlock() instanceof rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlock) {
                rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlock.onPlace(level, p);
            } else {
                rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock.onPlace(level, p);
            }
        }
        for (BlockPos p : line) {
            for (net.minecraft.core.Direction way : new net.minecraft.core.Direction[]{along, along.getOpposite()}) {
                if (level.getBlockEntity(p) instanceof rbasamoyai.createbigcannons.cannons.ICannonBlockEntity<?> a
                        && level.getBlockEntity(p.relative(way)) instanceof rbasamoyai.createbigcannons.cannons.ICannonBlockEntity<?>) {
                    a.cannonBehavior().setConnectedFace(way, true);
                    level.getBlockEntity(p).setChanged();
                }
            }
        }
    }

    static List<BlockPos> mountsIn(ServerLevel level, BlockPos min, BlockPos max) {
        List<BlockPos> found = new java.util.ArrayList<>();
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos p = be.getBlockPos();
                    if (be instanceof CannonMountBlockEntity mount && mount.getContraption() != null
                            && p.getY() >= min.getY() && p.getY() <= max.getY() && p.getX() >= min.getX() && p.getX() <= max.getX()
                            && p.getZ() >= min.getZ() && p.getZ() <= max.getZ()) {
                        found.add(p.immutable());
                    }
                }
            }
        }
        return found;
    }

    static CannonLink.Gun gun(ServerLevel level, BlockPos pos) {
        PitchOrientedContraptionEntity entity = cannon(level, pos);
        if (entity == null || !(entity.getContraption() instanceof AbstractMountedCannonContraption cannon)) {
            return null;
        }
        if (cannon instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption) {
            return autoGun(level, pos, entity, cannon);
        }
        // A big cannon's muzzle speed is its loaded charges' power plus its shell's (as Create: Radars reads it, MIT).
        double speed = 0, gravity = -0.05, drag = 0.01;
        boolean quadratic = false;
        for (BlockEntity be : cannon.presentBlockEntities.values()) {
            if (!(be instanceof IBigCannonBlockEntity part)) {
                continue;
            }
            StructureTemplate.StructureBlockInfo info = part.cannonBehavior().block();
            Block block = info.state().getBlock();
            if (block instanceof BigCannonPropellantBlock charge) {
                speed += charge.getChargePower(info);
            } else if (block instanceof ProjectileBlock<?> shellBlock) {
                AbstractBigCannonProjectile shell = shellBlock.getProjectile(level, List.of(info));
                speed += shell.addedChargePower();
                BallisticPropertiesComponent flight = flight(shell);
                if (flight != null) {
                    gravity = flight.gravity();
                    drag = flight.drag();
                    quadratic = flight.isQuadraticDrag();
                }
            }
        }
        // shortcut: the dimension's gravity and drag multipliers (1 in the overworld) aren't applied.
        return new CannonLink.Gun(SableLink.outOfPlot(level, Vec3.atCenterOf(pos)), entity.yaw, entity.pitch, speed, gravity, drag, quadratic, false);
    }

    /** An AP autocannon round's flight (gravity, drag, quadratic), read once from a round made for it. */
    private static double[] autoFlight;

    /**
     * An autocannon's gun: its muzzle speed its breech's material's base speed and a step for each barrel (up to its
     * limit), as Big Cannons fires it; its AP round's flight. Speed 0 with an empty breech, as a big cannon unloaded.
     */
    private static CannonLink.Gun autoGun(ServerLevel level, BlockPos pos, PitchOrientedContraptionEntity entity, AbstractMountedCannonContraption cannon) {
        var breech = breech(cannon);
        double speed = 0;
        if (breech != null && !breech.getInputBuffer().isEmpty()
                && breech.getBlockState().getBlock() instanceof rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlock gun) {
            var props = rbasamoyai.createbigcannons.cannons.autocannon.material.AutocannonMaterialPropertiesHandler.getMaterial(gun.getAutocannonMaterial());
            if (props == null) { // material's datapack entry not loaded: treat as unloaded rather than crash the tick
                return new CannonLink.Gun(SableLink.outOfPlot(level, Vec3.atCenterOf(pos)), entity.yaw, entity.pitch, 0, -0.025, 0.01, false, true);
            }
            long barrels = cannon.presentBlockEntities.values().stream()
                    .filter(be -> be.getBlockState().getBlock() instanceof rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBarrelBlock).count();
            speed = (props.baseSpeed() + props.speedIncreasePerBarrel() * Math.min(barrels, props.maxSpeedIncreases())) * AutoRounds.AUTO_SPEED;
        }
        if (autoFlight == null) {
            net.minecraft.world.item.ItemStack round = autoRound();
            AbstractCannonProjectile shell = round.getItem() instanceof rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem ammo
                    ? ammo.getAutocannonProjectile(round, level) : null;
            BallisticPropertiesComponent f = shell == null ? null : flight(shell);
            autoFlight = f == null ? new double[]{-0.025, 0.01, 0} : new double[]{f.gravity(), f.drag(), f.isQuadraticDrag() ? 1 : 0};
        }
        return new CannonLink.Gun(SableLink.outOfPlot(level, Vec3.atCenterOf(pos)), entity.yaw, entity.pitch, speed,
                autoFlight[0], autoFlight[1], autoFlight[2] > 0, true);
    }

    static boolean lay(ServerLevel level, BlockPos pos, float yaw, float pitch) {
        if (!(level.getBlockEntity(pos) instanceof CannonMountBlockEntity mount) || mount.getContraption() == null) {
            return false;
        }
        mount.setYaw(yaw);
        mount.setPitch(pitch);
        mount.notifyUpdate();
        return true;
    }

    static boolean fire(ServerLevel level, BlockPos pos) {
        PitchOrientedContraptionEntity entity = cannon(level, pos);
        if (entity == null || !(entity.getContraption() instanceof AbstractMountedCannonContraption cannon)) {
            return false;
        }
        // The breech's fire rate was found back at 0 between shots (2026-11-25 log), and at 0 it won't fire: set again each shot.
        var auto = cannon instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption a ? breech(a) : null;
        if (auto != null) {
            auto.setFireRate(AUTO_FIRE_RATE);
        }
        cannon.fireShot(level, entity);
        if (auto != null) {
            // Back to 0 at once: left at its rate, Big Cannons fires the breech by itself whenever it holds rounds (the
            // user's bug, 2026-11-27: ships fired as soon as they were loaded in, their saved breeches still at 15).
            auto.setFireRate(0);
        }
        return true;
    }

    /** A fighter's guns' muzzle speed, blocks a tick. shortcut: a guess near a steel autocannon's, to tune in game. */
    static final double FIGHTER_MUZZLE = 6;
    /** Ticks a fighter's round flies before Big Cannons takes it away (some 300 blocks at its speed). */
    private static final int FIGHTER_ROUND_LIFE = 50;

    /** A real AP autocannon round, a tracer, at {@code from} moving {@code v} (blocks a tick); false if it couldn't be made. */
    static boolean autocannonRound(ServerLevel level, Vec3 from, Vec3 v) {
        net.minecraft.world.item.ItemStack round = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "ap_autocannon_round")));
        // A bare round is an AutocannonRoundItem; AutocannonAmmoItem is only the cartridge (this check was why jets never fired).
        if (!(round.getItem() instanceof rbasamoyai.createbigcannons.munitions.autocannon.AutocannonRoundItem ammo)) {
            return false;
        }
        rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile p = ammo.getAutocannonProjectile(round, level);
        if (p == null) {
            return false;
        }
        p.setTracer(true);
        p.setLifetime(FIGHTER_ROUND_LIFE);
        p.setPos(from);
        p.setDeltaMovement(v);
        p.setOrientation(v.normalize());
        return level.addFreshEntity(p);
    }

    /** Muzzle speed (blocks a tick) of an airship's gun firing at the ground. shortcut: a guess, until airships carry real mounts. */
    private static final double AIR_GUN_SPEED = 3;

    /**
     * A real HE shell with an impact fuze from {@code from}, its craft moving at {@code craftVelocity} (blocks a tick):
     * dropped, falling with the craft's way on it, or fired at {@code target} as {@link rafasconquest.battle.Ballistics}
     * solves it. False when it couldn't be (out of range).
     */
    static boolean shell(ServerLevel level, Vec3 from, Vec3 craftVelocity, Vec3 target, boolean drop) {
        rbasamoyai.createbigcannons.munitions.big_cannon.he_shell.HEShellProjectile shell =
                (rbasamoyai.createbigcannons.munitions.big_cannon.he_shell.HEShellProjectile) net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                        .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "he_shell")).create(level);
        if (shell == null) {
            return false;
        }
        Vec3 v;
        if (drop) {
            v = craftVelocity.add(0, -0.2, 0);
        } else {
            BallisticPropertiesComponent f = flight(shell);
            rafasconquest.battle.Ballistics.Solution aim = rafasconquest.battle.Ballistics.aim(
                    new rafasconquest.battle.Ballistics.Shell(AIR_GUN_SPEED, f == null ? -0.05 : f.gravity(), f == null ? 0.01 : f.drag(),
                            f != null && f.isQuadraticDrag()),
                    new org.joml.Vector3d(from.x, from.y, from.z), new org.joml.Vector3d(craftVelocity.x, craftVelocity.y, craftVelocity.z),
                    new org.joml.Vector3d(target.x, target.y, target.z), new org.joml.Vector3d(), false);
            if (aim == null) {
                return false;
            }
            v = new Vec3(aim.bore().x, aim.bore().y, aim.bore().z).scale(AIR_GUN_SPEED).add(craftVelocity);
        }
        shell.setFuze(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", "impact_fuze"))));
        shell.setPos(from);
        shell.setDeltaMovement(v);
        shell.setOrientation(v.normalize());
        return level.addFreshEntity(shell);
    }

    /** Diagnostic: where the gun's entity really is, and its breech's state (fire rate, cooldown, rounds, first round's shell). */
    static String state(ServerLevel level, BlockPos pos) {
        PitchOrientedContraptionEntity entity = cannon(level, pos);
        if (entity == null || !(entity.getContraption() instanceof AbstractMountedCannonContraption cannon)) {
            return "no gun entity";
        }
        String where = "gun entity at " + entity.blockPosition().toShortString();
        var breech = breech(cannon);
        if (breech == null) {
            return where + ", NO breech";
        }
        net.minecraft.world.item.ItemStack next = breech.getInputBuffer().peek();
        boolean shell = next != null && next.getItem() instanceof rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem ammo
                && ammo.getAutocannonProjectile(next, level) != null;
        return where + ", breech canFire " + breech.canFire() + " rate " + breech.getFireRate() + ", rounds " + breech.getInputBuffer().size()
                + ", next round has a shell " + shell;
    }

    private static PitchOrientedContraptionEntity cannon(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CannonMountBlockEntity mount ? mount.getContraption() : null;
    }

    /** The highest the mount's cannon may be laid (degrees, Big Cannons' own pitch range); NaN with no cannon. */
    static float maxElevation(ServerLevel level, BlockPos pos) {
        PitchOrientedContraptionEntity e = cannon(level, pos);
        return e == null ? Float.NaN : e.maximumElevation();
    }

    /** Diagnostic: the mount's standing (DOWN) or hung (UP), its cannon's kind, and the pitch range Big Cannons gives it. */
    static String describe(ServerLevel level, BlockPos pos) {
        PitchOrientedContraptionEntity e = cannon(level, pos);
        if (e == null) {
            return "no cannon";
        }
        var state = level.getBlockState(pos);
        var updown = net.minecraft.world.level.block.state.properties.BlockStateProperties.VERTICAL_DIRECTION;
        Object kind = e.getContraption() instanceof AbstractMountedCannonContraption c ? c.getCannonType() : e.getContraption();
        return "mount " + (state.hasProperty(updown) ? state.getValue(updown) : "?") + ", " + kind
                + ", Big Cannons' range -" + e.maximumDepression() + ".." + e.maximumElevation();
    }

    /** The shell's flight: protected in Big Cannons, so read once found. */
    /**
     * An autocannon or machine-gun round's numbers, as Big Cannons gives them: {gravity, drag (a tick), entity damage,
     * penetration, flak 1/0, tracer 1/0}; null for any other entity. shortcut: penetration by kind from Big Cannons'
     * munition_properties (AP 2, flak and bullets 1), not read from its datapack.
     */
    static double[] autoRoundProps(net.minecraft.world.entity.Entity e) {
        if (!(e instanceof rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile p)) {
            return null;
        }
        BallisticPropertiesComponent f = flight(p);
        String path = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        return new double[]{f == null ? -0.025 : f.gravity(), f == null ? 0.01 : f.drag(), p.getDamageProperties().entityDamage(),
                path.startsWith("ap") ? 2 : 1, path.contains("flak") ? 1 : 0, p.isTracer() ? 1 : 0};
    }

    private static BallisticPropertiesComponent flight(AbstractCannonProjectile shell) {
        try {
            if (ballistics == null) {
                ballistics = AbstractCannonProjectile.class.getDeclaredMethod("getBallisticProperties");
                ballistics.setAccessible(true);
            }
            return (BallisticPropertiesComponent) ballistics.invoke(shell);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
