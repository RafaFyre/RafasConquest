package rafasconquest.client;

import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rafasconquest.RafasConquest;

@EventBusSubscriber(modid = RafasConquest.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {
    private ClientModEvents() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(DistantHorizonsLink::link);
        if (net.neoforged.fml.ModList.get().isLoaded("curios")) {
            event.enqueueWork(rafasconquest.client.cloth.CapeCurio::register);
        }
    }

    /** Fresh Friends (recruits, workers, guards) and FA+Player animations, downloaded once and always on. */
    @SubscribeEvent
    public static void onAddPacks(net.neoforged.neoforge.event.AddPackFindersEvent event) {
        AnimationPacks.add(event);
    }

    /** Battle banners, the standard and the cape draw their cloth as items too. */
    @SubscribeEvent
    public static void onClientExtensions(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event) {
        net.neoforged.neoforge.client.extensions.common.IClientItemExtensions cloth = new net.neoforged.neoforge.client.extensions.common.IClientItemExtensions() {
            private rafasconquest.client.cloth.ClothItemRenderer renderer;

            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new rafasconquest.client.cloth.ClothItemRenderer();
                }
                return renderer;
            }
        };
        event.registerItem(cloth, rafasconquest.content.ConquestContent.BATTLE_BANNER_ITEM.get(),
                rafasconquest.content.ConquestContent.BIG_BATTLE_BANNER_ITEM.get(),
                rafasconquest.content.ConquestContent.BATTLE_STANDARD.get());
        rafasconquest.content.ConquestContent.capes().forEach(cape -> event.registerItem(cloth, cape));
        for (var flag : rafasconquest.content.ConquestContent.FLAG_ITEMS) {
            event.registerItem(cloth, flag.get());
        }
    }

    @SubscribeEvent
    public static void onRegisterShaders(net.neoforged.neoforge.client.event.RegisterShadersEvent event) throws java.io.IOException {
        DistantOcclusion.registerShaders(event);
        PosterLight.registerShaders(event);
    }

    /** The Medium Cannon's carriage and barrel, drawn apart (OarFigures). */
    @SubscribeEvent
    public static void onRegisterModels(net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional event) {
        event.register(OarFigures.CARRIAGE);
        event.register(OarFigures.BARREL);
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(rafasconquest.npc.ConquestEntities.RECRUITER.get(), RecruiterRenderer::new);
        event.registerEntityRenderer(rafasconquest.npc.ConquestEntities.THRONE_SEAT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerBlockEntityRenderer(rafasconquest.content.ConquestContent.MARKER_ENTITY.get(), MarkerRenderer::new);
        event.registerBlockEntityRenderer(rafasconquest.content.ConquestContent.GATE_ENTITY.get(), GateRenderer::new);
        event.registerBlockEntityRenderer(rafasconquest.content.ConquestContent.DOCK_ENTITY.get(), DockRenderer::new);
        event.registerBlockEntityRenderer(rafasconquest.content.ConquestContent.BATTLE_BANNER_ENTITY.get(),
                rafasconquest.client.cloth.BattleBannerRenderer::new);
    }

    /** Generals are Recruits' plain recruits; their back banner is a layer on that renderer (either look). */
    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        if (event.getRenderer(ModEntityTypes.RECRUIT.get()) instanceof LivingEntityRenderer renderer && renderer.getModel() instanceof HumanoidModel) {
            renderer.addLayer(new BackBannerLayer(renderer, event.getContext().getItemInHandRenderer()));
            renderer.addLayer(new MouthLayer(renderer)); // the war council, as they speak
        }
        for (net.minecraft.client.resources.PlayerSkin.Model model : event.getSkins()) {
            if (event.getSkin(model) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer) {
                renderer.addLayer(new EyesLayer<>(renderer));
            }
        }
    }
}
