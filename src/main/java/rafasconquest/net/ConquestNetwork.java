package rafasconquest.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rafasconquest.net.SimpleChannel.NetworkDirection;
import rafasconquest.RafasConquest;
import net.minecraft.world.item.ItemStack;
import rafasconquest.battle.FormationSnapshot;
import rafasconquest.client.BackBanners;
import rafasconquest.client.DistantArmies;
import rafasconquest.client.ClientScreens;
import rafasconquest.sim.ConquestServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * The mod's network channel. The Faction Info screen and the world map ask the server for faction data; the map also
 * asks for the base map, which comes back compressed and in parts (a single packet to a client is limited to 1 MB).
 * Battles tell clients which soldiers wear a banner on their back, and where every formation stands so it can be drawn
 * beyond the range at which soldiers are seen.
 */
public final class ConquestNetwork {
    private static final String VERSION = "6"; // 6: far ship shapes and feed (FarShipsNet)
    private static final int MAP_PART_BYTES = 256 * 1024;
    private static final SimpleChannel CHANNEL = new SimpleChannel(VERSION);

    private ConquestNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        CHANNEL.register(event);
    }

    static {
        LevititeNet.register(CHANNEL);
        FarShipsNet.register(CHANNEL);
        CHANNEL.messageBuilder(RequestFactionInfo.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                })
                .decoder(buf -> new RequestFactionInfo())
                .consumerMainThread(ConquestNetwork::handleRequest)
                .add();
        CHANNEL.messageBuilder(FactionInfoReply.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FactionInfoReply::write)
                .decoder(FactionInfoReply::read)
                .consumerMainThread(ConquestNetwork::handleReply)
                .add();
        CHANNEL.messageBuilder(RequestBaseMap.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                })
                .decoder(buf -> new RequestBaseMap())
                .consumerMainThread(ConquestNetwork::handleMapRequest)
                .add();
        CHANNEL.messageBuilder(BaseMapPart.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BaseMapPart::write)
                .decoder(BaseMapPart::read)
                .consumerMainThread(ConquestNetwork::handleMapPart)
                .add();
        CHANNEL.messageBuilder(BackBanner.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BackBanner::write)
                .decoder(BackBanner::read)
                .consumerMainThread(ConquestNetwork::handleBackBanner)
                .add();
        CHANNEL.messageBuilder(BattleSnapshot.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BattleSnapshot::write)
                .decoder(BattleSnapshot::read)
                .consumerMainThread(ConquestNetwork::handleBattleSnapshot)
                .add();
        CHANNEL.messageBuilder(BattleSpot.class, 6, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BattleSpot::write)
                .decoder(BattleSpot::read)
                .consumerMainThread(ConquestNetwork::handleBattleSpot)
                .add();
        CHANNEL.messageBuilder(Volleys.class, 7, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Volleys::write)
                .decoder(Volleys::read)
                .consumerMainThread(ConquestNetwork::handleVolleys)
                .add();
        CHANNEL.messageBuilder(UnitsRequest.class, 8, NetworkDirection.PLAY_TO_SERVER)
                .encoder(UnitsRequest::write)
                .decoder(UnitsRequest::read)
                .consumerMainThread(ConquestNetwork::handleUnitsRequest)
                .add();
        CHANNEL.messageBuilder(UnitsState.class, 9, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(UnitsState::write)
                .decoder(UnitsState::read)
                .consumerMainThread(ConquestNetwork::handleUnitsState)
                .add();
        CHANNEL.messageBuilder(HornOrders.class, 10, NetworkDirection.PLAY_TO_SERVER)
                .encoder(HornOrders::write)
                .decoder(HornOrders::read)
                .consumerMainThread(ConquestNetwork::handleHornOrders)
                .add();
        CHANNEL.messageBuilder(FigureStrike.class, 11, NetworkDirection.PLAY_TO_SERVER)
                .encoder(FigureStrike::write)
                .decoder(FigureStrike::read)
                .consumerMainThread(ConquestNetwork::handleFigureStrike)
                .add();
        CHANNEL.messageBuilder(WorldStretch.class, 12, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WorldStretch::write)
                .decoder(WorldStretch::read)
                .consumerMainThread(ConquestNetwork::handleWorldStretch)
                .add();
        CHANNEL.messageBuilder(TalkView.class, 13, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TalkView::write)
                .decoder(TalkView::read)
                .consumerMainThread(ConquestNetwork::handleTalkView)
                .add();
        CHANNEL.messageBuilder(TalkChoice.class, 14, NetworkDirection.PLAY_TO_SERVER)
                .encoder(TalkChoice::write)
                .decoder(TalkChoice::read)
                .consumerMainThread(ConquestNetwork::handleTalkChoice)
                .add();
        CHANNEL.messageBuilder(BoardView.class, 15, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BoardView::write)
                .decoder(BoardView::read)
                .consumerMainThread(ConquestNetwork::handleBoardView)
                .add();
        CHANNEL.messageBuilder(BoardAction.class, 16, NetworkDirection.PLAY_TO_SERVER)
                .encoder(BoardAction::write)
                .decoder(BoardAction::read)
                .consumerMainThread(ConquestNetwork::handleBoardAction)
                .add();
        CHANNEL.messageBuilder(PeerageView.class, 17, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PeerageView::write)
                .decoder(PeerageView::read)
                .consumerMainThread(ConquestNetwork::handlePeerageView)
                .add();
        CHANNEL.messageBuilder(PoliticsView.class, 18, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PoliticsView::write)
                .decoder(PoliticsView::read)
                .consumerMainThread(ConquestNetwork::handlePoliticsView)
                .add();
        CHANNEL.messageBuilder(TeleportTo.class, 19, NetworkDirection.PLAY_TO_SERVER)
                .encoder(TeleportTo::write)
                .decoder(TeleportTo::read)
                .consumerMainThread(ConquestNetwork::handleTeleportTo)
                .add();
        CHANNEL.messageBuilder(StatsRequest.class, 20, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                })
                .decoder(b -> new StatsRequest())
                .consumerMainThread(ConquestNetwork::handleStatsRequest)
                .add();
        CHANNEL.messageBuilder(StatsView.class, 21, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StatsView::write)
                .decoder(StatsView::read)
                .consumerMainThread(ConquestNetwork::handleStatsView)
                .add();
        CHANNEL.messageBuilder(SetSetting.class, 22, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetSetting::write)
                .decoder(SetSetting::read)
                .consumerMainThread(ConquestNetwork::handleSetSetting)
                .add();
        CHANNEL.messageBuilder(SetBand.class, 144, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetBand::write)
                .decoder(SetBand::read)
                .consumerMainThread(ConquestNetwork::handleSetBand)
                .add();
        CHANNEL.messageBuilder(MarkerView.class, 23, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MarkerView::write)
                .decoder(MarkerView::read)
                .consumerMainThread(ConquestNetwork::handleMarkerView)
                .add();
        CHANNEL.messageBuilder(MarkerSet.class, 24, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> new MarkerView(m.pos(), m.spec()).write(b))
                .decoder(b -> { MarkerView v = MarkerView.read(b); return new MarkerSet(v.pos(), v.spec()); })
                .consumerMainThread(ConquestNetwork::handleMarkerSet)
                .add();
        CHANNEL.messageBuilder(GrandStrategyView.class, 25, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GrandStrategyView::write)
                .decoder(GrandStrategyView::read)
                .consumerMainThread(ConquestNetwork::handleGrandStrategyView)
                .add();
        CHANNEL.messageBuilder(CityView.class, 26, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeInt(m.province()))
                .decoder(b -> new CityView(b.readInt()))
                .consumerMainThread(ConquestNetwork::handleCityView)
                .add();
        CHANNEL.messageBuilder(CityClose.class, 27, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                })
                .decoder(b -> new CityClose())
                .consumerMainThread((m, c) -> rafasconquest.client.ClientScreens.closeCityManager())
                .add();
        CHANNEL.messageBuilder(Bark.class, 28, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeCollection(m.names(), FriendlyByteBuf::writeUtf);
                    b.writeCollection(m.lines(), FriendlyByteBuf::writeUtf);
                })
                .decoder(b -> new Bark(b.readList(FriendlyByteBuf::readUtf), b.readList(FriendlyByteBuf::readUtf)))
                .consumerMainThread((m, c) -> rafasconquest.client.ClientBarks.add(m.names(), m.lines()))
                .add();
        CHANNEL.messageBuilder(Place.class, 29, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeByte(m.music());
                    b.writeBoolean(m.city());
                })
                .decoder(b -> new Place(b.readByte(), b.readBoolean()))
                .consumerMainThread((m, c) -> rafasconquest.client.PlaceMusicClient.set(m.music(), m.city()))
                .add();
        CHANNEL.messageBuilder(SeaSwell.class, 30, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeBoolean(m.on()))
                .decoder(b -> new SeaSwell(b.readBoolean()))
                .consumerMainThread((m, c) -> rafasconquest.core.Swell.calm(!m.on()))
                .add();
        CHANNEL.messageBuilder(Unhindered.class, 43, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeBoolean(m.strong());
                    b.writeBoolean(m.hardy());
                })
                .decoder(b -> new Unhindered(b.readBoolean(), b.readBoolean()))
                .consumerMainThread((m, c) -> {
                    rafasconquest.peerage.WeaponSkills.localUnhindered = m.strong();
                    rafasconquest.peerage.WeaponSkills.localHardy = m.hardy();
                })
                .add();
        CHANNEL.messageBuilder(GateView.class, 31, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GateView::write)
                .decoder(GateView::read)
                .consumerMainThread((m, c) -> rafasconquest.client.ClientScreens.openGate(m.pos(), m.left(), m.right()))
                .add();
        CHANNEL.messageBuilder(GateSet.class, 32, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> new GateView(m.pos(), m.left(), m.right()).write(b))
                .decoder(b -> { GateView v = GateView.read(b); return new GateSet(v.pos(), v.left(), v.right()); })
                .consumerMainThread(ConquestNetwork::handleGateSet)
                .add();
        CHANNEL.messageBuilder(CameraAt.class, 33, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeBoolean(m.has());
                    b.writeDouble(m.x());
                    b.writeDouble(m.z());
                })
                .decoder(b -> new CameraAt(b.readBoolean(), b.readDouble(), b.readDouble()))
                .consumerMainThread(ConquestNetwork::handleCameraAt)
                .add();
        CHANNEL.messageBuilder(OpenBattleScreen.class, 35, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                })
                .decoder(b -> new OpenBattleScreen())
                .consumerMainThread((m, c) -> rafasconquest.client.BattleScreen.openForDeployment())
                .add();
        CHANNEL.messageBuilder(ChargeHits.class, 34, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeVarIntArray(m.cavalry());
                    b.writeVarIntArray(m.struck());
                })
                .decoder(b -> new ChargeHits(b.readVarIntArray(), b.readVarIntArray()))
                .consumerMainThread((m, context) -> rafasconquest.client.ThrownFigures.receive(m.cavalry(), m.struck()))
                .add();
        CHANNEL.messageBuilder(CycleSwing.class, 38, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                })
                .decoder(b -> new CycleSwing())
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null && rafasconquest.bridge.SwingModes.installed()) {
                        rafasconquest.bridge.SwingModes.cycle(player);
                    }
                })
                .add();
        CHANNEL.messageBuilder(Deflect.class, 44, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                })
                .decoder(b -> new Deflect())
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null) {
                        rafasconquest.peerage.Deflects.start(player);
                    }
                })
                .add();
        CHANNEL.messageBuilder(GarrisonOrder.class, 39, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.army());
                    b.writeVarInt(m.op());
                    b.writeVarInt(m.arg());
                    b.writeDouble(m.x());
                    b.writeDouble(m.z());
                })
                .decoder(b -> new GarrisonOrder(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble()))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null) {
                        rafasconquest.peerage.GrandStrategy.order(player, m.army(), m.op(), m.arg(), m.x(), m.z());
                    }
                })
                .add();
        CHANNEL.messageBuilder(SpawnArmy.class, 40, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.nation());
                    b.writeUtf(m.general(), 64);
                    b.writeVarInt(m.soldiers());
                    b.writeBoolean(m.autofill());
                    b.writeDouble(m.x());
                    b.writeDouble(m.z());
                })
                .decoder(b -> new SpawnArmy(b.readVarInt(), b.readUtf(64), b.readVarInt(), b.readBoolean(), b.readDouble(), b.readDouble()))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null) {
                        rafasconquest.peerage.GrandStrategy.spawn(player, m.nation(), m.general(), m.soldiers(), m.autofill(), m.x(), m.z());
                    }
                })
                .add();
        CHANNEL.messageBuilder(Streets.class, 37, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeCollection(m.walks(), (o, w) -> {
                    o.writeDouble(w.x0());
                    o.writeDouble(w.z0());
                    o.writeDouble(w.x1());
                    o.writeDouble(w.z1());
                }))
                .decoder(b -> new Streets(b.readList(i -> new rafasconquest.core.StreetWalks.Walk(i.readDouble(), i.readDouble(),
                        i.readDouble(), i.readDouble(), false))))
                .consumerMainThread((m, context) -> rafasconquest.client.ClientTownsfolk.set(m.walks()))
                .add();
        CHANNEL.messageBuilder(UnitCardFiles.class, 42, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeVarInt(m.files().size());
                    for (String[] f : m.files()) {
                        b.writeUtf(f[0]);
                        b.writeUtf(f[1]);
                        writeBig(b, f[2]);
                    }
                })
                .decoder(b -> {
                    int n = b.readVarInt();
                    java.util.List<String[]> files = new java.util.ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        files.add(new String[]{b.readUtf(), b.readUtf(), readBig(b)});
                    }
                    return new UnitCardFiles(files);
                })
                .consumerMainThread((m, context) -> rafasconquest.client.ClientScreens.unitCards(m.files()))
                .add();
        CHANNEL.messageBuilder(FarBanners.class, 41, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeVarInt(m.where().size());
                    for (int i = 0; i < m.where().size(); i++) {
                        b.writeBlockPos(m.where().get(i));
                        b.writeVarInt(net.minecraft.world.level.block.Block.getId(m.what().get(i).state()));
                        java.util.UUID nation = m.what().get(i).nation();
                        b.writeBoolean(nation != null);
                        if (nation != null) {
                            b.writeUUID(nation);
                        }
                    }
                })
                .decoder(b -> {
                    int n = b.readVarInt();
                    List<net.minecraft.core.BlockPos> where = new ArrayList<>(n);
                    List<rafasconquest.content.PlacedBanners.Banner> what = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        where.add(b.readBlockPos());
                        what.add(new rafasconquest.content.PlacedBanners.Banner(net.minecraft.world.level.block.Block.stateById(b.readVarInt()),
                                b.readBoolean() ? b.readUUID() : null));
                    }
                    return new FarBanners(where, what);
                })
                .consumerMainThread((m, context) -> rafasconquest.client.FarFlags.banners(m.where(), m.what()))
                .add();
        CHANNEL.messageBuilder(FarBlast.class, 121, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeDouble(m.x()).writeDouble(m.y()).writeDouble(m.z()).writeFloat(m.radius()).writeByte(m.kind()))
                .decoder(b -> new FarBlast(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readByte()))
                .consumerMainThread((m, context) -> rafasconquest.client.FarSmoke.blast(m.x(), m.y(), m.z(), m.radius(), m.kind()))
                .add();
        CHANNEL.messageBuilder(FarShell.class, 122, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeDouble(m.x()).writeDouble(m.y()).writeDouble(m.z()).writeFloat((float) m.vx()).writeFloat((float) m.vy()).writeFloat((float) m.vz()).writeBoolean(m.tracer()))
                .decoder(b -> new FarShell(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(), b.readBoolean()))
                .consumerMainThread((m, context) -> rafasconquest.client.FarSmoke.shell(m.x(), m.y(), m.z(), m.vx(), m.vy(), m.vz(), m.tracer()))
                .add();
        CHANNEL.messageBuilder(CannonShot.class, 45, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeDouble(m.x()).writeDouble(m.y()).writeDouble(m.z());
                    b.writeFloat((float) m.vx()).writeFloat((float) m.vy()).writeFloat((float) m.vz());
                    b.writeByte(m.shot());
                })
                .decoder(b -> new CannonShot(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(), b.readByte()))
                .consumerMainThread((m, context) -> rafasconquest.client.ArrowVolleys.cannonShot(m.x(), m.y(), m.z(), m.vx(), m.vy(), m.vz(), m.shot()))
                .add();
        CHANNEL.messageBuilder(CannonTaken.class, 46, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeBlockPos(m.pos()))
                .decoder(b -> new CannonTaken(b.readBlockPos()))
                .consumerMainThread((m, context) -> rafasconquest.client.CannonControl.take(m.pos()))
                .add();
        CHANNEL.messageBuilder(CannonLay.class, 47, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeBlockPos(m.pos()).writeFloat(m.yaw()).writeFloat(m.pitch()))
                .decoder(b -> new CannonLay(b.readBlockPos(), b.readFloat(), b.readFloat()))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null) {
                        rafasconquest.content.MediumCannonEntity.layBy(player, m.pos(), m.yaw(), m.pitch());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CannonFire.class, 48, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeBlockPos(m.pos()))
                .decoder(b -> new CannonFire(b.readBlockPos()))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null) {
                        rafasconquest.content.MediumCannonEntity.fireBy(player, m.pos());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CannonLeave.class, 49, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeBlockPos(m.pos()))
                .decoder(b -> new CannonLeave(b.readBlockPos()))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null) {
                        rafasconquest.content.MediumCannonEntity.leaveBy(player, m.pos());
                    }
                })
                .add();
        CHANNEL.messageBuilder(GameSpeedState.class, 50, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeVarInt(m.speed()).writeBoolean(m.voting()).writeBoolean(m.canPropose()).writeVarLong(m.slowIn() + 1))
                .decoder(b -> new GameSpeedState(b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readVarLong() - 1))
                .consumerMainThread((m, context) -> rafasconquest.client.map.GrandStrategyScreen.gameSpeed(m.speed(), m.voting(), m.canPropose(), m.slowIn()))
                .add();
        CHANNEL.messageBuilder(GameSpeedRequest.class, 51, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeVarInt(m.speed()).writeVarInt(m.seconds()))
                .decoder(b -> new GameSpeedRequest(b.readVarInt(), b.readVarInt()))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null) {
                        rafasconquest.sim.GameSpeed.request(player, m.speed(), m.seconds());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CityState.class, 52, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CityState::write)
                .decoder(CityState::read)
                .consumerMainThread((m, context) -> rafasconquest.client.CityManagerScreen.state(m))
                .add();
        CHANNEL.messageBuilder(CityFlatten.class, 53, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.province());
                    b.writeCollection(m.plates(), FriendlyByteBuf::writeLong);
                })
                .decoder(b -> new CityFlatten(b.readVarInt(), b.readList(FriendlyByteBuf::readLong)))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null && m.plates().size() <= 256) {
                        rafasconquest.peerage.CityStock.flatten(player, m.province(), m.plates());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CityDistrict.class, 54, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.province());
                    b.writeVarInt(m.kind());
                    b.writeCollection(m.plates(), FriendlyByteBuf::writeLong);
                })
                .decoder(b -> new CityDistrict(b.readVarInt(), b.readVarInt(), b.readList(FriendlyByteBuf::readLong)))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null && m.plates().size() <= 64) {
                        rafasconquest.peerage.CityStock.placeDistricts(player, m.province(), m.kind(), m.plates());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CourtCall.class, 57, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeVarInt(m.province()))
                .decoder(b -> new CourtCall(b.readVarInt()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.Court.call(player, m.province());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CourtFade.class, 58, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                })
                .decoder(b -> new CourtFade())
                .consumerMainThread((m, c) -> rafasconquest.client.CourtFade.start())
                .add();
        CHANNEL.messageBuilder(CourtView.class, 59, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeBoolean(m.back()))
                .decoder(b -> new CourtView(b.readBoolean()))
                .consumerMainThread((m, c) -> rafasconquest.client.ClientScreens.openCourtView(m.back()))
                .add();
        CHANNEL.messageBuilder(CourtEntrance.class, 65, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeBlockPos(m.throne());
                    b.writeDouble(m.view().x);
                    b.writeDouble(m.view().y);
                    b.writeDouble(m.view().z);
                })
                .decoder(b -> new CourtEntrance(b.readBlockPos(), new net.minecraft.world.phys.Vec3(b.readDouble(), b.readDouble(), b.readDouble())))
                .consumerMainThread((m, c) -> rafasconquest.client.CourtEntrance.start(m.throne(), m.view()))
                .add();
        CHANNEL.messageBuilder(CourtSeated.class, 66, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                })
                .decoder(b -> new CourtSeated())
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.Court.seat(player);
                    }
                })
                .add();
        CHANNEL.messageBuilder(CreatorOpen.class, 72, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeBoolean(m.titles());
                    b.writeBoolean(m.magic());
                    b.writeVarIntArray(m.schools());
                    b.writeBlockPos(m.room());
                })
                .decoder(b -> new CreatorOpen(b.readBoolean(), b.readBoolean(), b.readVarIntArray(32), b.readBlockPos()))
                .consumerMainThread((m, c) -> rafasconquest.client.ClientScreens.openCreator(m.titles(), m.magic(), m.schools(), m.room()))
                .add();
        CHANNEL.messageBuilder(CreatorLooks.class, 74, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeUUID(m.player());
                    b.writeVarIntArray(m.looks());
                })
                .decoder(b -> new CreatorLooks(b.readUUID(), b.readVarIntArray(16)))
                .consumerMainThread((m, c) -> {
                    if (m.looks().length == 0) {
                        rafasconquest.client.CharacterSkins.LOOKS.remove(m.player());
                    } else {
                        rafasconquest.client.CharacterSkins.LOOKS.put(m.player(), m.looks());
                    }
                })
                .add();
        CHANNEL.messageBuilder(SpawnLoading.class, 75, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeVarInt(m.stage()))
                .decoder(b -> new SpawnLoading(b.readVarInt()))
                .consumerMainThread((m, c) -> rafasconquest.client.LoadingSpawnScreen.stage(m.stage()))
                .add();
        CHANNEL.messageBuilder(DockView.class, 77, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DockView::write)
                .decoder(DockView::read)
                .consumerMainThread((m, c) -> rafasconquest.client.ClientScreens.openDock(m.pos(), m.sky(), m.box()))
                .add();
        CHANNEL.messageBuilder(DockSet.class, 78, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> new DockView(m.pos(), false, m.box()).write(b))
                .decoder(b -> { DockView v = DockView.read(b); return new DockSet(v.pos(), v.box()); })
                .consumerMainThread(ConquestNetwork::handleDockSet)
                .add();
        CHANNEL.messageBuilder(SpawnReady.class, 76, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                })
                .decoder(b -> new SpawnReady())
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.SpawnHold.ready(player);
                    }
                })
                .add();
        CHANNEL.messageBuilder(TreasuryView.class, 81, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeInt(m.province());
                    b.writeUtf(m.name());
                    b.writeBoolean(m.atBlock()).writeBoolean(m.owner());
                    b.writeVarLong(m.bank()).writeLong(m.city());
                })
                .decoder(b -> new TreasuryView(b.readInt(), b.readUtf(), b.readBoolean(), b.readBoolean(), b.readVarLong(), b.readLong()))
                .consumerMainThread((m, c) -> rafasconquest.client.TreasuryScreen.show(m))
                .add();
        CHANNEL.messageBuilder(TreasuryAct.class, 82, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeInt(m.province()).writeChar(m.action()).writeVarLong(m.copper()))
                .decoder(b -> new TreasuryAct(b.readInt(), b.readChar(), b.readVarLong()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.Treasury.act(player, m.province(), m.action(), m.copper());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CityGoods.class, 79, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeVarInt(m.province()).writeVarInt(m.good()).writeChar(m.action()))
                .decoder(b -> new CityGoods(b.readVarInt(), b.readVarInt(), b.readChar()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.CityStock.goods(player, m.province(), m.good(), m.action());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CityMethod.class, 80, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeVarInt(m.province()).writeLong(m.plate()).writeVarInt(m.method()))
                .decoder(b -> new CityMethod(b.readVarInt(), b.readLong(), b.readVarInt()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.CityStock.method(player, m.province(), m.plate(), m.method());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CreatorFinalize.class, 73, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> m.picks().write(b))
                .decoder(b -> new CreatorFinalize(rafasconquest.peerage.CharacterPicks.read(b)))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.CharacterCreation.finish(player, m.picks());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CourtAct.class, 60, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeBoolean(m.hold()))
                .decoder(b -> new CourtAct(b.readBoolean()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null && m.hold()) {
                        rafasconquest.peerage.Court.hold(player);
                    } else if (player != null) {
                        rafasconquest.peerage.Court.leaveView(player);
                    }
                })
                .add();
        // 120, well clear of the others' numbers, so other branches adding messages don't take it.
        CHANNEL.messageBuilder(SkyView.class, 120, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeLong(m.battle());
                    b.writeBytes(m.dyes());
                    b.writeVarInt(m.row().length);
                    for (int i = 0; i < m.row().length; i++) {
                        b.writeShort(m.row()[i]);
                        b.writeByte(m.kind()[i]);
                        b.writeFloat(m.at()[i * 3]);
                        b.writeFloat(m.at()[i * 3 + 1]);
                        b.writeFloat(m.at()[i * 3 + 2]);
                    }
                })
                .decoder(b -> {
                    long battle = b.readLong();
                    byte[] dyes = new byte[4];
                    b.readBytes(dyes);
                    int n = b.readVarInt();
                    short[] row = new short[n];
                    byte[] kind = new byte[n];
                    float[] at = new float[n * 3];
                    for (int i = 0; i < n; i++) {
                        row[i] = b.readShort();
                        kind[i] = b.readByte();
                        at[i * 3] = b.readFloat();
                        at[i * 3 + 1] = b.readFloat();
                        at[i * 3 + 2] = b.readFloat();
                    }
                    return new SkyView(battle, dyes, row, kind, at);
                })
                .consumerMainThread((m, c) -> rafasconquest.client.SkyFigures.receive(m))
                .add();
        CHANNEL.messageBuilder(FirstStoneView.class, 61, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeBlockPos(m.pos());
                    b.writeUtf(m.title());
                    b.writeUtf(m.problem());
                    b.writeUtf(m.owner());
                    b.writeCollection(m.close(), FriendlyByteBuf::writeUtf);
                })
                .decoder(b -> new FirstStoneView(b.readBlockPos(), b.readUtf(), b.readUtf(), b.readUtf(), b.readList(FriendlyByteBuf::readUtf)))
                .consumerMainThread((m, c) -> rafasconquest.client.ClientScreens.openFirstStone(m))
                .add();
        CHANNEL.messageBuilder(FirstStoneFound.class, 62, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeBlockPos(m.pos()))
                .decoder(b -> new FirstStoneFound(b.readBlockPos()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.FirstStone.found(player, m.pos());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CityOpen.class, 63, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeInt(m.x());
                    b.writeInt(m.z());
                    b.writeVarInt(m.province());
                    b.writeUtf(m.name());
                })
                .decoder(b -> new CityOpen(b.readInt(), b.readInt(), b.readVarInt(), b.readUtf()))
                .consumerMainThread((m, c) -> rafasconquest.client.ClientScreens.openFoundedCity(m))
                .add();
        CHANNEL.messageBuilder(CityIdea.class, 67, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.province());
                    b.writeChar(m.action());
                    b.writeUtf(m.key());
                })
                .decoder(b -> new CityIdea(b.readVarInt(), b.readChar(), b.readUtf(256)))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.CityIdeas.act(player, m.province(), m.action(), m.key());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CityStaff.class, 64, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.province());
                    b.writeLong(m.plate());
                    b.writeInt(m.special());
                    b.writeInt(m.delta());
                })
                .decoder(b -> new CityStaff(b.readVarInt(), b.readLong(), b.readInt(), b.readInt()))
                .consumerMainThread((m, c) -> {
                    ServerPlayer player = SimpleChannel.sender(c);
                    if (player != null) {
                        rafasconquest.peerage.CityStock.staff(player, m.province(), m.plate(), m.special(), m.delta());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CitySpecial.class, 56, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.province());
                    b.writeCollection(m.orders(), (buf, o) -> {
                        buf.writeUtf(o.file());
                        buf.writeInt(o.x());
                        buf.writeInt(o.z());
                        buf.writeByte(o.turns());
                    });
                })
                .decoder(b -> new CitySpecial(b.readVarInt(), b.readList(buf -> new SpecialOrder(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readByte()))))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null && m.orders().size() <= 16) {
                        rafasconquest.peerage.CityStock.placeSpecials(player, m.province(), m.orders());
                    }
                })
                .add();
        CHANNEL.messageBuilder(CityRoads.class, 55, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.province());
                    b.writeCollection(m.roads(), FriendlyByteBuf::writeVarIntArray);
                })
                .decoder(b -> new CityRoads(b.readVarInt(), b.readList(FriendlyByteBuf::readVarIntArray)))
                .consumerMainThread((m, context) -> {
                    ServerPlayer player = SimpleChannel.sender(context);
                    if (player != null && m.roads().size() <= 32) {
                        rafasconquest.peerage.CityStock.placeRoads(player, m.province(), m.roads());
                    }
                })
                .add();
    }

    /**
     * Server → client: a city's stockpile (by {@link rafasconquest.peerage.CityStock.Resource} ordinal), its workers
     * busy flattening, its plate grid, its flat plates, those still being levelled, and its districts (plate to
     * {@link rafasconquest.peerage.CityStock.District} ordinal).
     */
    public record CityState(int province, int[] res, int capacity, int busy, rafasconquest.core.CityPlates plates, List<Long> flat, List<Long> pending,
                            Map<Long, Integer> districts, Map<Long, Integer> heights, List<int[]> roads,
                            List<String> specialFiles, List<int[]> specialSizes, List<int[]> specials,
                            List<String> specialNames, Map<Long, Integer> building, Map<Long, Integer> staff,
                            List<Integer> specialBuilding, List<Integer> specialStaff,
                            List<String> developed, List<String> researched, List<String> decreed, String task, int taskLeft, int taskTotal, int ideaSpeed,
                            int[] approval, int[] fervour, int trust, int tension, int ultimatum, boolean riots,
                            int[] goods, int auto, int copper, int upkeep, Map<Long, Integer> methods, int[] land, int[] daily, int[] people, int[] sol) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(province);
            b.writeVarIntArray(res);
            b.writeVarInt(capacity);
            b.writeVarInt(busy);
            b.writeInt(plates.ax()).writeInt(plates.az()).writeVarInt(plates.boxSize()).writeInt(plates.plateY());
            for (int[] box : new int[][]{plates.walled(), plates.harbour(), plates.annex()}) {
                b.writeBoolean(box != null);
                if (box != null) {
                    b.writeVarIntArray(box);
                }
            }
            b.writeCollection(flat, FriendlyByteBuf::writeLong);
            b.writeCollection(pending, FriendlyByteBuf::writeLong);
            b.writeMap(districts, FriendlyByteBuf::writeLong, FriendlyByteBuf::writeVarInt);
            b.writeMap(heights, FriendlyByteBuf::writeLong, FriendlyByteBuf::writeInt);
            b.writeCollection(roads, FriendlyByteBuf::writeVarIntArray);
            b.writeCollection(specialFiles, FriendlyByteBuf::writeUtf);
            b.writeCollection(specialSizes, FriendlyByteBuf::writeVarIntArray);
            b.writeCollection(specials, FriendlyByteBuf::writeVarIntArray);
            b.writeCollection(specialNames, FriendlyByteBuf::writeUtf);
            b.writeMap(building, FriendlyByteBuf::writeLong, FriendlyByteBuf::writeVarInt);
            b.writeMap(staff, FriendlyByteBuf::writeLong, FriendlyByteBuf::writeVarInt);
            b.writeCollection(specialBuilding, FriendlyByteBuf::writeVarInt);
            b.writeCollection(specialStaff, FriendlyByteBuf::writeVarInt);
            b.writeCollection(developed, FriendlyByteBuf::writeUtf);
            b.writeCollection(researched, FriendlyByteBuf::writeUtf);
            b.writeCollection(decreed, FriendlyByteBuf::writeUtf);
            b.writeUtf(task);
            b.writeVarInt(taskLeft).writeVarInt(taskTotal).writeVarInt(ideaSpeed);
            b.writeVarIntArray(approval);
            b.writeVarIntArray(fervour);
            b.writeVarInt(trust).writeVarInt(tension).writeInt(ultimatum).writeBoolean(riots);
            b.writeVarIntArray(goods);
            b.writeVarInt(auto).writeVarInt(copper).writeVarInt(upkeep);
            b.writeMap(methods, FriendlyByteBuf::writeLong, FriendlyByteBuf::writeVarInt);
            b.writeVarIntArray(land);
            b.writeInt(daily.length);
            for (int d : daily) {
                b.writeInt(d); // may be negative
            }
            b.writeVarIntArray(people);
            b.writeInt(sol.length);
            for (int v : sol) {
                b.writeInt(v); // -1: no one
            }
        }

        static CityState read(FriendlyByteBuf b) {
            int province = b.readVarInt();
            int[] res = b.readVarIntArray();
            int capacity = b.readVarInt();
            int busy = b.readVarInt();
            int ax = b.readInt();
            int az = b.readInt();
            int size = b.readVarInt();
            int plateY = b.readInt();
            int[][] boxes = new int[3][];
            for (int i = 0; i < 3; i++) {
                boxes[i] = b.readBoolean() ? b.readVarIntArray() : null;
            }
            return new CityState(province, res, capacity, busy,new rafasconquest.core.CityPlates(ax, az, size, plateY, boxes[0], boxes[1], boxes[2]),
                    b.readList(FriendlyByteBuf::readLong), b.readList(FriendlyByteBuf::readLong), b.readMap(FriendlyByteBuf::readLong, FriendlyByteBuf::readVarInt), b.readMap(FriendlyByteBuf::readLong, FriendlyByteBuf::readInt),
                    b.readList(FriendlyByteBuf::readVarIntArray), b.readList(FriendlyByteBuf::readUtf), b.readList(FriendlyByteBuf::readVarIntArray),
                    b.readList(FriendlyByteBuf::readVarIntArray), b.readList(FriendlyByteBuf::readUtf),
                    b.readMap(FriendlyByteBuf::readLong, FriendlyByteBuf::readVarInt), b.readMap(FriendlyByteBuf::readLong, FriendlyByteBuf::readVarInt),
                    b.readList(FriendlyByteBuf::readVarInt), b.readList(FriendlyByteBuf::readVarInt),
                    b.readList(FriendlyByteBuf::readUtf), b.readList(FriendlyByteBuf::readUtf), b.readList(FriendlyByteBuf::readUtf),
                    b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readVarIntArray(), b.readVarIntArray(), b.readVarInt(), b.readVarInt(), b.readInt(), b.readBoolean(),
                    b.readVarIntArray(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readMap(FriendlyByteBuf::readLong, FriendlyByteBuf::readVarInt), b.readVarIntArray(), readInts(b), b.readVarIntArray(), readInts(b));
        }

        private static int[] readInts(FriendlyByteBuf b) {
            int[] a = new int[Math.min(b.readInt(), 64)];
            for (int i = 0; i < a.length; i++) {
                a[i] = b.readInt();
            }
            return a;
        }
    }

    /** A special building wanted: its style file, centred on (x, z), turned {@code turns} quarter turns. */
    public record SpecialOrder(String file, int x, int z, int turns) {
    }

    /** Client → server: put down these special buildings round the city seating {@code province}. */
    public record CitySpecial(int province, List<SpecialOrder> orders) {
    }

    public static void citySpecial(int province, List<SpecialOrder> orders) {
        CHANNEL.sendToServer(new CitySpecial(province, orders));
    }

    /** Client → server: lay these main roads ({x1, z1, x2, z2}) round the city seating {@code province}. */
    public record CityRoads(int province, List<int[]> roads) {
    }

    public static void cityRoads(int province, List<int[]> roads) {
        CHANNEL.sendToServer(new CityRoads(province, roads));
    }

    /** Client → server: districts of one kind ({@link rafasconquest.peerage.CityStock.District} ordinal) on these plates. */
    public record CityDistrict(int province, int kind, List<Long> plates) {
    }

    public static void cityDistrict(int province, int kind, List<Long> plates) {
        CHANNEL.sendToServer(new CityDistrict(province, kind, plates));
    }

    public static void cityState(ServerPlayer player, CityState state) {
        CHANNEL.send(player, state);
    }

    /** Client → server: flatten these plates round the city seating {@code province}. */
    public record CityFlatten(int province, List<Long> plates) {
    }

    public static void cityFlatten(int province, List<Long> plates) {
        CHANNEL.sendToServer(new CityFlatten(province, plates));
    }

    /** Server → client: the game speed (0-4), whether it is voted on, whether this player may propose, ticks until the top speed may be slowed (-1: not at it). */
    public record GameSpeedState(int speed, boolean voting, boolean canPropose, long slowIn) {
    }

    /** Client → server: set, or propose, game speed {@code speed} for {@code seconds}. */
    public record GameSpeedRequest(int speed, int seconds) {
    }

    public static void sendGameSpeed(ServerPlayer player, int speed, boolean voting, boolean canPropose, long slowIn) {
        CHANNEL.send(player, new GameSpeedState(speed, voting, canPropose, slowIn));
    }

    public static void requestGameSpeed(int speed, int seconds) {
        CHANNEL.sendToServer(new GameSpeedRequest(speed, seconds));
    }

    /** Server → client: a Medium Cannon or ship engine fired from (x, y, z) at (vx, vy, vz) blocks a tick; {@code shot}: its engine card's ordinal (Machine). */
    public record CannonShot(double x, double y, double z, double vx, double vy, double vz, int shot) {
    }

    /** Server → client: a Big Cannons explosion (kind 1: flak), for {@code client.FarSmoke} to draw from afar. */
    public record FarBlast(double x, double y, double z, float radius, int kind) {
    }

    /** Server → client: a big shell fired, too far off for the player to track it ({@code client.FarSmoke} flies its trail). */
    /** A shell fired, for a player too far off to track it; {@code tracer}: an autocannon tracer round, drawn as a streak, not smoke. */
    public record FarShell(double x, double y, double z, double vx, double vy, double vz, boolean tracer) {
    }

    public static void sendFarBlast(ServerPlayer player, FarBlast msg) {
        CHANNEL.send(player, msg);
    }

    public static void sendFarShell(ServerPlayer player, FarShell msg) {
        CHANNEL.send(player, msg);
    }

    /** Server → client: the player now works the Medium Cannon at {@code pos}. */
    public record CannonTaken(net.minecraft.core.BlockPos pos) {
    }

    /** Client → server: the player lays the cannon they work; fires it; lets it go. */
    public record CannonLay(net.minecraft.core.BlockPos pos, float yaw, float pitch) {
    }

    public record CannonFire(net.minecraft.core.BlockPos pos) {
    }

    public record CannonLeave(net.minecraft.core.BlockPos pos) {
    }

    public static void sendCannonShot(List<ServerPlayer> players, net.minecraft.world.phys.Vec3 at, double vx, double vy, double vz, int shot) {
        CannonShot msg = new CannonShot(at.x, at.y, at.z, vx, vy, vz, shot);
        for (ServerPlayer p : players) {
            CHANNEL.send(p, msg);
        }
    }

    public static void sendCannonTaken(ServerPlayer player, net.minecraft.core.BlockPos pos) {
        CHANNEL.send(player, new CannonTaken(pos));
    }

    public static void sendCannonLay(net.minecraft.core.BlockPos pos, float yaw, float pitch) {
        CHANNEL.sendToServer(new CannonLay(pos, yaw, pitch));
    }

    public static void sendCannonFire(net.minecraft.core.BlockPos pos) {
        CHANNEL.sendToServer(new CannonFire(pos));
    }

    public static void sendCannonLeave(net.minecraft.core.BlockPos pos) {
        CHANNEL.sendToServer(new CannonLeave(pos));
    }

    /** Server → client: the battle banners and flags about the player's camera, out past its own chunks ({@link rafasconquest.content.PlacedBanners}). */
    public record FarBanners(List<net.minecraft.core.BlockPos> where, List<rafasconquest.content.PlacedBanners.Banner> what) {
    }

    public static void sendFarBanners(ServerPlayer player, List<net.minecraft.core.BlockPos> where, List<rafasconquest.content.PlacedBanners.Banner> what) {
        CHANNEL.send(player, new FarBanners(where, what));
    }

    /** Server → client: the townsfolk's stretches of road in the districts near the player, which the client walks and draws. */
    public record Streets(List<rafasconquest.core.StreetWalks.Walk> walks) {
    }

    public static void sendStreets(ServerPlayer player, List<rafasconquest.core.StreetWalks.Walk> walks) {
        CHANNEL.send(player, new Streets(walks));
    }

    /** Client → server: switch the swing mode of the halberd or glaive in my hand ({@link rafasconquest.bridge.SwingModes}). */
    public record CycleSwing() {
    }

    public static void cycleSwing() {
        CHANNEL.sendToServer(new CycleSwing());
    }

    /** Client → server: a quick click in combat mode, a deflect ({@link rafasconquest.peerage.Deflects}). */
    public record Deflect() {
    }

    public static void deflect() {
        CHANNEL.sendToServer(new Deflect());
    }

    /** Server → client: cavalry formation {@code cavalry[i]} tore into formation {@code struck[i]} this second. */
    public record ChargeHits(int[] cavalry, int[] struck) {
    }

    public static void sendChargeHits(List<ServerPlayer> players, ChargeHits hits) {
        for (ServerPlayer player : players) {
            CHANNEL.send(player, hits);
        }
    }

    /** Client → server: where the strategy view's camera is (has false: closed), to load the world about it. */
    public record CameraAt(boolean has, double x, double z) {
    }

    public static void cameraAt(boolean has, double x, double z) {
        CHANNEL.sendToServer(new CameraAt(has, x, z));
    }

    private static void handleCameraAt(CameraAt msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null) {
            rafasconquest.bridge.CameraView.set(player, msg.has() ? new net.minecraft.world.phys.Vec3(msg.x(), player.getY(), msg.z()) : null);
        }
    }

    /** Server → client: whether the sea swells (the seaSwell game rule), for the water drawn. */
    /** Server → client: its unit card and engine files ({@link rafasconquest.battle.UnitCards}), so the client numbers them alike. */
    public record UnitCardFiles(java.util.List<String[]> files) {
        /** A chunk's characters at most: a hull .nbt goes as base64, in {@link #writeBig} chunks since a big one (the Anterres, 2026-12-01) passes this alone. */
        static final int MAX = 262144;
    }

    /** A string of any length, in {@link UnitCardFiles#MAX}-character chunks (one {@code writeUtf} can't hold a big hull's base64). */
    private static void writeBig(FriendlyByteBuf b, String s) {
        int chunks = (s.length() + UnitCardFiles.MAX - 1) / UnitCardFiles.MAX;
        b.writeVarInt(chunks);
        for (int i = 0; i < chunks; i++) {
            b.writeUtf(s.substring(i * UnitCardFiles.MAX, Math.min(s.length(), (i + 1) * UnitCardFiles.MAX)), UnitCardFiles.MAX);
        }
    }

    private static String readBig(FriendlyByteBuf b) {
        int chunks = b.readVarInt();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < chunks; i++) {
            out.append(b.readUtf(UnitCardFiles.MAX));
        }
        return out.toString();
    }

    public static void sendUnitCards(ServerPlayer player) {
        CHANNEL.send(player, new UnitCardFiles(java.util.stream.Stream.concat(rafasconquest.battle.UnitCards.texts().stream(),
                rafasconquest.style.ShipHulls.texts().stream()).toList()));
    }

    public record SeaSwell(boolean on) {
    }

    public static void sendSeaSwell(ServerPlayer player, boolean on) {
        CHANNEL.send(player, new SeaSwell(on));
    }

    /** Server → client: whether the player is strong enough to ignore Epic Knights' penalties ({@link rafasconquest.peerage.WeaponSkills#unhindered}). */
    public record Unhindered(boolean strong, boolean hardy) {
    }

    public static void sendUnhindered(ServerPlayer player) {
        CHANNEL.send(player, new Unhindered(rafasconquest.peerage.WeaponSkills.unhindered(player),
                rafasconquest.peerage.WeaponSkills.joustUnslowed(player)));
    }

    /** Server → client: the music of the place the player stands in, and whether it is a city ({@link rafasconquest.PlaceMusic}). */
    public record Place(int music, boolean city) {
    }

    public static void sendPlace(ServerPlayer player, int music, boolean city) {
        CHANNEL.send(player, new Place(music, city));
    }

    /** Server → client: a scene overheard ({@link rafasconquest.npc.Barks}), each line with who says it. */
    public record Bark(List<String> names, List<String> lines) {
    }

    public static void sendBark(ServerPlayer player, List<String> names, List<String> lines) {
        CHANNEL.send(player, new Bark(names, lines));
    }

    // ---- talking, quest boards, and the players' land ----

    /**
     * Server → client: what is said, page by page (each page one speaker, {@link rafasconquest.peerage.Talk}, the war
     * council), and the player's choices on the last.
     */
    public record TalkView(List<rafasconquest.peerage.Talk.View> pages) {
        void write(FriendlyByteBuf buf) {
            buf.writeCollection(pages, (b, view) -> {
                b.writeVarInt(view.entity());
                b.writeUtf(view.name());
                b.writeUtf(view.title());
                b.writeInt(view.colour());
                b.writeInt(view.accent());
                b.writeCollection(view.lines(), FriendlyByteBuf::writeUtf);
                b.writeCollection(view.options(), (o, option) -> {
                    o.writeUtf(option.key());
                    o.writeUtf(option.label());
                });
            });
        }

        static TalkView read(FriendlyByteBuf buf) {
            return new TalkView(buf.readList(b -> new rafasconquest.peerage.Talk.View(b.readVarInt(), b.readUtf(), b.readUtf(), b.readInt(),
                    b.readInt(), b.readList(FriendlyByteBuf::readUtf), b.readList(o -> new rafasconquest.peerage.Talk.Option(o.readUtf(), o.readUtf())))));
        }
    }

    public static void sendTalk(ServerPlayer player, List<rafasconquest.peerage.Talk.View> pages) {
        if (!pages.isEmpty()) {
            CHANNEL.send(player, new TalkView(pages));
        }
    }

    private static void handleTalkView(TalkView msg, IPayloadContext context) {
        rafasconquest.client.ClientScreens.openTalk(msg.pages());
    }

    /** Client → server: the player's choice in a conversation. */
    public record TalkChoice(int entity, String key) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(entity);
            buf.writeUtf(key);
        }

        static TalkChoice read(FriendlyByteBuf buf) {
            return new TalkChoice(buf.readVarInt(), buf.readUtf());
        }
    }

    public static void choose(int entity, String key) {
        CHANNEL.sendToServer(new TalkChoice(entity, key));
    }

    private static void handleTalkChoice(TalkChoice msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null) {
            rafasconquest.peerage.Talk.choose(player, msg.entity(), msg.key());
        }
    }

    /** Server → client: a quest board's quests, as the player sees them ({@link rafasconquest.peerage.Boards}). */
    public record BoardView(rafasconquest.peerage.Boards.View view) {
        void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(view.board());
            buf.writeUtf(view.place());
            buf.writeCollection(view.entries(), (b, e) -> {
                b.writeLong(e.id());
                b.writeUtf(e.title());
                b.writeUtf(e.giver());
                b.writeInt(e.giverX());
                b.writeInt(e.giverZ());
                b.writeUtf(e.reward());
                b.writeUtf(e.state());
                b.writeBoolean(e.general());
            });
        }

        static BoardView read(FriendlyByteBuf buf) {
            return new BoardView(new rafasconquest.peerage.Boards.View(buf.readBlockPos(), buf.readUtf(), buf.readList(b ->
                    new rafasconquest.peerage.Boards.Entry(b.readLong(), b.readUtf(), b.readUtf(), b.readInt(), b.readInt(), b.readUtf(),
                            b.readUtf(), b.readBoolean()))));
        }
    }

    public static void sendBoard(ServerPlayer player, rafasconquest.peerage.Boards.View view) {
        CHANNEL.send(player, new BoardView(view));
    }

    private static void handleBoardView(BoardView msg, IPayloadContext context) {
        rafasconquest.client.ClientScreens.openBoard(msg.view());
    }

    /** Client → server: reading a quest on a board, or taking or reporting a general one there. */
    public record BoardAction(net.minecraft.core.BlockPos board, long quest, String action) {
        void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(board);
            buf.writeLong(quest);
            buf.writeUtf(action);
        }

        static BoardAction read(FriendlyByteBuf buf) {
            return new BoardAction(buf.readBlockPos(), buf.readLong(), buf.readUtf());
        }
    }

    public static void boardAction(net.minecraft.core.BlockPos board, long quest, String action) {
        CHANNEL.sendToServer(new BoardAction(board, quest, action));
    }

    private static void handleBoardAction(BoardAction msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null) {
            rafasconquest.peerage.Boards.act(player, msg.board(), msg.quest(), msg.action());
        }
    }

    /** Server → client: the counties players hold (seat province → "Count Steve"), and what befell those they replaced. */
    public record PeerageView(java.util.Map<Integer, String> holders, java.util.Map<Integer, String> fates,
                              java.util.Map<Integer, java.util.UUID> ids) {
        void write(FriendlyByteBuf buf) {
            buf.writeMap(holders, (b, k) -> b.writeVarInt(k), (b, v) -> b.writeUtf(v));
            buf.writeMap(fates, (b, k) -> b.writeVarInt(k), (b, v) -> b.writeUtf(v));
            buf.writeMap(ids, (b, k) -> b.writeVarInt(k), (b, v) -> b.writeUUID(v));
        }

        static PeerageView read(FriendlyByteBuf buf) {
            return new PeerageView(buf.readMap(b -> b.readVarInt(), b -> b.readUtf()),
                    buf.readMap(b -> b.readVarInt(), b -> b.readUtf()), buf.readMap(b -> b.readVarInt(), b -> b.readUUID()));
        }
    }

    public static void sendPeerage(ServerPlayer player, java.util.Map<Integer, String> holders, java.util.Map<Integer, String> fates,
                                   java.util.Map<Integer, java.util.UUID> ids) {
        CHANNEL.send(player, new PeerageView(holders, fates, ids));
    }

    private static void handlePeerageView(PeerageView msg, IPayloadContext context) {
        rafasconquest.client.ClientPeerage.set(msg.holders(), msg.fates(), msg.ids());
    }

    /**
     * Server → client: the nations' politics: each war (attacker, defender, duchy? 1 : 0, the title, the county fought for
     * next, counties taken, counties in all, the battle site x and z), the armies in the field (nation, soldiers, x, z,
     * mustering? 1 : 0, which war, heading x, z), the alliances (pairs), the provinces conquered and by whom, the latest
     * news, and the feuds' fights called (duel? 1 : 0, x, z) with what each is (a line).
     */
    public record PoliticsView(java.util.List<int[]> wars, java.util.List<int[]> armies, java.util.List<int[]> alliances, java.util.Map<Integer, Integer> conquered,
                               java.util.List<String> news, java.util.List<int[]> clashes, java.util.List<String> clashNames,
                               byte[] succession) {
        void write(FriendlyByteBuf buf) {
            buf.writeCollection(wars, FriendlyByteBuf::writeVarIntArray);
            buf.writeCollection(armies, FriendlyByteBuf::writeVarIntArray);
            buf.writeCollection(alliances, FriendlyByteBuf::writeVarIntArray);
            buf.writeMap(conquered, FriendlyByteBuf::writeVarInt, FriendlyByteBuf::writeVarInt);
            buf.writeCollection(news, FriendlyByteBuf::writeUtf);
            buf.writeCollection(clashes, FriendlyByteBuf::writeVarIntArray);
            buf.writeCollection(clashNames, FriendlyByteBuf::writeUtf);
            buf.writeByteArray(succession);
        }

        static PoliticsView read(FriendlyByteBuf buf) {
            return new PoliticsView(buf.readList(FriendlyByteBuf::readVarIntArray), buf.readList(FriendlyByteBuf::readVarIntArray),
                    buf.readList(FriendlyByteBuf::readVarIntArray),
                    buf.readMap(FriendlyByteBuf::readVarInt, FriendlyByteBuf::readVarInt), buf.readList(FriendlyByteBuf::readUtf),
                    buf.readList(FriendlyByteBuf::readVarIntArray), buf.readList(FriendlyByteBuf::readUtf), buf.readByteArray());
        }
    }

    // ---- Gate Blocks ----

    /** Both ways: a Gate Block's door boxes (to the client, to edit; back to the server, to keep); null: no door. */
    public record GateView(net.minecraft.core.BlockPos pos, @org.jetbrains.annotations.Nullable int[] left, @org.jetbrains.annotations.Nullable int[] right) {
        void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(pos);
            for (int[] box : new int[][]{left, right}) {
                buf.writeBoolean(box != null);
                if (box != null) {
                    for (int v : box) {
                        buf.writeVarInt(v);
                    }
                }
            }
        }

        static GateView read(FriendlyByteBuf buf) {
            net.minecraft.core.BlockPos pos = buf.readBlockPos();
            int[][] boxes = new int[2][];
            for (int i = 0; i < 2; i++) {
                if (buf.readBoolean()) {
                    boxes[i] = new int[6];
                    for (int k = 0; k < 6; k++) {
                        boxes[i][k] = buf.readVarInt();
                    }
                }
            }
            return new GateView(pos, boxes[0], boxes[1]);
        }
    }

    public static void openGate(ServerPlayer player, net.minecraft.core.BlockPos pos, int[] left, int[] right) {
        CHANNEL.send(player, new GateView(pos, left, right));
    }

    public static void setGate(net.minecraft.core.BlockPos pos, int[] left, int[] right) {
        CHANNEL.sendToServer(new GateSet(pos, left, right));
    }

    /** Client → server: a Gate Block's new door boxes (creative, within reach). */
    public record GateSet(net.minecraft.core.BlockPos pos, int[] left, int[] right) {
    }

    private static void handleGateSet(GateSet msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null && player.isCreative() && player.blockPosition().closerThan(msg.pos(), 16)
                && player.level().getBlockEntity(msg.pos()) instanceof rafasconquest.content.GateBlockEntity gate) {
            String why = rafasconquest.bridge.SableLink.saveGate(gate, msg.left(), msg.right());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(why));
        }
    }

    // ---- Dock Blocks ----

    /** Server → client: a Dock Block's box, to edit (offset x y z, size x y z). */
    public record DockView(net.minecraft.core.BlockPos pos, boolean sky, int[] box) {
        void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(pos);
            buf.writeBoolean(sky);
            buf.writeVarIntArray(box);
        }

        static DockView read(FriendlyByteBuf buf) {
            return new DockView(buf.readBlockPos(), buf.readBoolean(), buf.readVarIntArray(6));
        }
    }

    /** Client → server: a Dock Block's new box. */
    public record DockSet(net.minecraft.core.BlockPos pos, int[] box) {
    }

    public static void openDock(ServerPlayer player, net.minecraft.core.BlockPos pos, boolean sky, int[] box) {
        CHANNEL.send(player, new DockView(pos, sky, box));
    }

    public static void setDock(net.minecraft.core.BlockPos pos, int[] box) {
        CHANNEL.sendToServer(new DockSet(pos, box));
    }

    private static void handleDockSet(DockSet msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null && player.blockPosition().closerThan(msg.pos(), 16)
                && player.level().getBlockEntity(msg.pos()) instanceof rafasconquest.content.DockBlockEntity dock) {
            dock.setBox(msg.box()); // clamped there
        }
    }

    // ---- Character Markers ----

    /** Both ways: a Character Marker's settings (to the client, to edit; back to the server, to keep). */
    public record MarkerView(net.minecraft.core.BlockPos pos, rafasconquest.style.MarkerSpec spec) {
        void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(pos);
            buf.writeNbt(spec.save());
        }

        static MarkerView read(FriendlyByteBuf buf) {
            net.minecraft.core.BlockPos pos = buf.readBlockPos();
            net.minecraft.nbt.CompoundTag tag = buf.readNbt();
            return new MarkerView(pos, tag == null ? rafasconquest.style.MarkerSpec.DEFAULT : rafasconquest.style.MarkerSpec.load(tag));
        }
    }

    public static void openMarker(ServerPlayer player, net.minecraft.core.BlockPos pos, rafasconquest.style.MarkerSpec spec) {
        CHANNEL.send(player, new MarkerView(pos, spec));
    }

    public static void setMarker(net.minecraft.core.BlockPos pos, rafasconquest.style.MarkerSpec spec) {
        CHANNEL.sendToServer(new MarkerSet(pos, spec));
    }

    private static void handleMarkerView(MarkerView msg, IPayloadContext context) {
        rafasconquest.client.ClientScreens.openMarker(msg.pos(), msg.spec());
    }

    /** Client → server: a Character Marker's settings, to keep (creative, within reach). */
    public record MarkerSet(net.minecraft.core.BlockPos pos, rafasconquest.style.MarkerSpec spec) {
    }

    private static void handleMarkerSet(MarkerSet msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null && player.isCreative() && player.blockPosition().closerThan(msg.pos(), 16)
                && player.level().getBlockEntity(msg.pos()) instanceof rafasconquest.style.MarkerBlockEntity marker) {
            marker.setSpec(msg.spec());
            rafasconquest.style.MarkerBlock.LAST.put(player.getUUID(), msg.spec());
        }
    }

    /** Server → client: the player's fief, for the grand strategy screen ({@link rafasconquest.peerage.GrandStrategy}). */
    public record GrandStrategyView(rafasconquest.peerage.GrandStrategy.View view) {
        void write(FriendlyByteBuf buf) {
            buf.writeInt(view.seat());
            buf.writeInt(view.nation());
            buf.writeLong(view.day());
            buf.writeCollection(view.armies(), (b, a) -> {
                b.writeInt(a.id());
                b.writeInt(a.nation());
                b.writeUtf(a.general());
                b.writeVarInt(a.cap());
                b.writeVarIntArray(a.units());
                b.writeVarIntArray(a.men());
                b.writeDouble(a.fromX());
                b.writeDouble(a.fromZ());
                b.writeDouble(a.toX());
                b.writeDouble(a.toZ());
                b.writeLong(a.start());
                b.writeInt(a.target());
                b.writeBoolean(a.fleet());
                b.writeVarIntArray(a.locked());
                b.writeInt(a.gold());
            });
        }

        static GrandStrategyView read(FriendlyByteBuf buf) {
            return new GrandStrategyView(new rafasconquest.peerage.GrandStrategy.View(buf.readInt(), buf.readInt(), buf.readLong(),
                    buf.readList(b -> new rafasconquest.peerage.GrandStrategy.Army(b.readInt(), b.readInt(), b.readUtf(), b.readVarInt(),
                            b.readVarIntArray(), b.readVarIntArray(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readLong(), b.readInt(), b.readBoolean(),
                            b.readVarIntArray(), b.readInt()))));
        }
    }

    /** Client → server: the player orders an army ({@link rafasconquest.peerage.GrandStrategy#order}). */
    public record GarrisonOrder(int army, int op, int arg, double x, double z) {
    }

    public static void orderGarrison(int army, int op, int arg, double x, double z) {
        CHANNEL.sendToServer(new GarrisonOrder(army, op, arg, x, z));
    }

    /** Client → server: creative spawns an army on the grand strategy map ({@link rafasconquest.peerage.GrandStrategy#spawn}). */
    public record SpawnArmy(int nation, String general, int soldiers, boolean autofill, double x, double z) {
    }

    public static void spawnArmy(int nation, String general, int soldiers, boolean autofill, double x, double z) {
        CHANNEL.sendToServer(new SpawnArmy(nation, general, soldiers, autofill, x, z));
    }

    public static void sendGrandStrategy(ServerPlayer player, rafasconquest.peerage.GrandStrategy.View view) {
        rafasconquest.sim.GameSpeed.sync(player); // first: the screen's speed buttons are right as it opens
        CHANNEL.send(player, new GrandStrategyView(view));
    }

    private static void handleGrandStrategyView(GrandStrategyView msg, IPayloadContext context) {
        rafasconquest.client.ClientScreens.openGrandStrategy(msg.view());
    }

    /**
     * Client → server: the city manager. A province (≥ 0) opens it on the city seating it; {@link #CITY_LEAVE} leaves it
     * for the game, {@link #CITY_BACK} back to the fief menu.
     */
    public record CityView(int province) {
    }

    public static final int CITY_LEAVE = -1;
    public static final int CITY_BACK = -2;

    /** Server → client: shut the city manager (a battle muster called the player away). */
    public record CityClose() {
    }

    /** Client → server: call the court of the city seating {@code province} into session ({@link rafasconquest.peerage.Court}). */
    public record CourtCall(int province) {
    }

    public static void courtCall(int province) {
        CHANNEL.sendToServer(new CourtCall(province));
    }

    /** Server → client: fade to black and back, over a teleport into or out of court. */
    public record CourtFade() {
    }

    public static void courtFade(ServerPlayer player) {
        CHANNEL.send(player, new CourtFade());
    }

    /**
     * Server → client: the player is in the hall, out of session: open the Court View; or ({@code back}) they have left it
     * for the city manager again: open that.
     */
    public record CourtView(boolean back) {
    }

    /**
     * Server → client: The First Stone UI for the stone at {@code pos}: the county it stands in, why a city can't be
     * founded there ("" if it can), the nation owning the land ("" if none) and the cities too close.
     */
    /**
     * Server → client: an air battle's craft in the fight now ({@code politics.SkyBattles}), each side in its banner's
     * dyes as its ships' sails are ({@code dyes}: side 0's base and stripe, then side 1's); each craft's row (to follow
     * it between sendings), its shape and side ({@code kind}: shape in bits 0–1, side in bit 2) and where it is
     * ({@code at}: x, y, z each). No craft: the battle is over.
     */
    public record SkyView(long battle, byte[] dyes, short[] row, byte[] kind, float[] at) {
    }

    public static void skyView(ServerPlayer player, SkyView view) {
        CHANNEL.send(player, view);
    }

    public record FirstStoneView(net.minecraft.core.BlockPos pos, String title, String problem, String owner, List<String> close) {
    }

    public static void firstStone(ServerPlayer player, FirstStoneView view) {
        CHANNEL.send(player, view);
    }

    /**
     * Client → server: staff the district joined to {@code plate} (when {@code special} is -1) or the special building
     * {@code special} with {@code delta} more workers ({@link Integer#MAX_VALUE}: fill, {@link Integer#MIN_VALUE}: empty).
     */
    /** Client → server: develop an idea, or research or decree a way ({@link rafasconquest.peerage.CityIdeas}), in the city seating {@code province}. */
    public record CityIdea(int province, char action, String key) {
    }

    public static void cityIdea(int province, char action, String key) {
        CHANNEL.sendToServer(new CityIdea(province, action, key));
    }

    public record CityStaff(int province, long plate, int special, int delta) {
    }

    /**
     * Server → client: a treasury's window. The city seating {@code province} (-1: none) and its name; whether the
     * player stands at a Treasury block (bank and pay) and holds the city (its treasury, {@code city}, in copper).
     */
    public record TreasuryView(int province, String name, boolean atBlock, boolean owner, long bank, long city) {
    }

    public static void treasuryView(ServerPlayer player, TreasuryView view) {
        CHANNEL.send(player, view);
    }

    /** Client → server: a {@link rafasconquest.peerage.Treasury} action, {@code copper} for paying or taking out. */
    public record TreasuryAct(int province, char action, long copper) {
    }

    public static void treasuryAct(int province, char action, long copper) {
        CHANNEL.sendToServer(new TreasuryAct(province, action, copper));
    }

    /** Client → server: convert a good ({@link rafasconquest.peerage.CityStock.Good} ordinal) now, or switch it converting each morning. */
    public record CityGoods(int province, int good, char action) {
    }

    public static void cityGoods(int province, int good, char action) {
        CHANNEL.sendToServer(new CityGoods(province, good, action));
    }

    /** Client → server: the district holding {@code plate} works by this {@link rafasconquest.peerage.Production.Method} (ordinal). */
    public record CityMethod(int province, long plate, int method) {
    }

    public static void cityMethod(int province, long plate, int method) {
        CHANNEL.sendToServer(new CityMethod(province, plate, method));
    }

    public static void cityStaff(int province, long plate, int special, int delta) {
        CHANNEL.sendToServer(new CityStaff(province, plate, special, delta));
    }

    /** Client → server: found a city at the first stone at {@code pos}. */
    public record FirstStoneFound(net.minecraft.core.BlockPos pos) {
    }

    public static void foundCity(net.minecraft.core.BlockPos pos) {
        CHANNEL.sendToServer(new FirstStoneFound(pos));
    }

    /** Server → client: open the city manager over a founded city (one not on the client's world map). */
    public record CityOpen(int x, int z, int province, String name) {
    }

    public static void cityOpen(ServerPlayer player, CityOpen open) {
        CHANNEL.send(player, open);
    }

    public static void courtView(ServerPlayer player, boolean back) {
        CHANNEL.send(player, new CourtView(back));
    }

    /** Server → client: open the character creator. */
    public record CreatorOpen(boolean titles, boolean magic, int[] schools, net.minecraft.core.BlockPos room) {
    }

    /**
     * {@code titles}: the dev command opened titles and ranks above the start's; {@code magic}: the world has the magic system (else no attunement); {@code schools}: attunements found in the
     * world; {@code room}: the player's spawn room ({@link rafasconquest.peerage.SpawnRoom}).
     */
    public static void openCreator(ServerPlayer player, boolean titles, boolean magic, int[] schools, net.minecraft.core.BlockPos room) {
        CHANNEL.send(player, new CreatorOpen(titles, magic, schools, room));
    }

    /** Server → client: a player's looks ({@link rafasconquest.peerage.CharacterPicks#looks}; empty: none made). */
    public record CreatorLooks(java.util.UUID player, int[] looks) {
    }

    public static void sendLooks(ServerPlayer to, java.util.UUID player, int[] looks) {
        CHANNEL.send(to, new CreatorLooks(player, looks));
    }

    public static void sendLooks(net.minecraft.server.MinecraftServer server, java.util.UUID player, int[] looks) {
        for (ServerPlayer to : server.getPlayerList().getPlayers()) {
            sendLooks(to, player, looks);
        }
    }

    /** Server → client: the spawn is loading (1: black screen up), the player is there (2: say when its world is in), or done (0). */
    public record SpawnLoading(int stage) {
    }

    public static void spawnLoading(ServerPlayer player, int stage) {
        CHANNEL.send(player, new SpawnLoading(stage));
    }

    /** Client → server: the world around the player's new place has loaded. */
    public record SpawnReady() {
    }

    public static void spawnReady() {
        CHANNEL.sendToServer(new SpawnReady());
    }

    /** Client → server: the creator's Finalize Character, with every pick. */
    public record CreatorFinalize(rafasconquest.peerage.CharacterPicks picks) {
    }

    public static void finalizeCreator(rafasconquest.peerage.CharacterPicks picks) {
        CHANNEL.sendToServer(new CreatorFinalize(picks));
    }

    /** Client → server, from the Court View: Hold Court ({@code hold}), or leave back to the city manager. */
    public record CourtAct(boolean hold) {
    }

    public static void courtAct(boolean hold) {
        CHANNEL.sendToServer(new CourtAct(hold));
    }

    /** Server → client: Hold Court: walk in from the doors to the throne at {@code throne}, the camera starting at {@code view}. */
    public record CourtEntrance(net.minecraft.core.BlockPos throne, net.minecraft.world.phys.Vec3 view) {
    }

    public static void courtEntrance(ServerPlayer player, net.minecraft.core.BlockPos throne, net.minecraft.world.phys.Vec3 view) {
        CHANNEL.send(player, new CourtEntrance(throne, view));
    }

    /** Client → server: the walk-in reached the throne. */
    public record CourtSeated() {
    }

    public static void courtSeated() {
        CHANNEL.sendToServer(new CourtSeated());
    }

    public static void closeCityView(ServerPlayer player) {
        CHANNEL.send(player, new CityClose());
    }

    public static void cityView(int province) {
        CHANNEL.sendToServer(new CityView(province));
    }

    private static void handleCityView(CityView msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player == null) {
            return;
        }
        if (msg.province() >= 0) {
            rafasconquest.peerage.CityManager.open(player, msg.province());
        } else {
            rafasconquest.peerage.CityManager.close(player);
            if (msg.province() == CITY_BACK) {
                rafasconquest.peerage.GrandStrategy.open(player);
            }
        }
    }

    // ---- the player's stats and settings (from the inventory) ----

    /** Client → server: show me my stats. */
    public record StatsRequest() {
    }

    public static void requestStats() {
        CHANNEL.sendToServer(new StatsRequest());
    }

    private static void handleStatsRequest(StatsRequest msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null) {
            CHANNEL.send(player, new StatsView(rafasconquest.peerage.PlayerStats.view(player)));
        }
    }

    /** Server → client: the player's stats and settings ({@link rafasconquest.peerage.PlayerStats}). */
    public record StatsView(rafasconquest.peerage.PlayerStats.View view) {
        void write(FriendlyByteBuf buf) {
            for (List<String[]> rows : List.of(view.rows(), view.attributes(), view.weapons())) {
                buf.writeCollection(rows, (b, row) -> {
                    b.writeUtf(row[0]);
                    b.writeUtf(row[1]);
                });
            }
            buf.writeBoolean(view.teleportAtMuster());
        }

        static StatsView read(FriendlyByteBuf buf) {
            return new StatsView(new rafasconquest.peerage.PlayerStats.View(buf.readList(b -> new String[]{b.readUtf(), b.readUtf()}),
                    buf.readList(b -> new String[]{b.readUtf(), b.readUtf()}), buf.readList(b -> new String[]{b.readUtf(), b.readUtf()}),
                    buf.readBoolean()));
        }
    }

    private static void handleStatsView(StatsView msg, IPayloadContext context) {
        rafasconquest.client.ClientScreens.openStats(msg.view());
    }

    /** The {@link SetSetting} key that turns the world's sea swell on or off. */
    public static final String SEA_SWELL = "seaSwell";

    /** Client → server: change one of my settings (or, for its host or an op, the world's {@link #SEA_SWELL}). */
    public record SetSetting(String key, boolean value) {
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(key);
            buf.writeBoolean(value);
        }

        static SetSetting read(FriendlyByteBuf buf) {
            return new SetSetting(buf.readUtf(64), buf.readBoolean());
        }
    }

    public static void setSetting(String key, boolean value) {
        CHANNEL.sendToServer(new SetSetting(key, value));
    }

    private static void handleSetSetting(SetSetting msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player == null) {
            return;
        }
        if (msg.key().equals(SEA_SWELL)) {
            // The world's, not the player's: only its host or an op changes it.
            if (player.hasPermissions(2) || player.server.isSingleplayerOwner(player.getGameProfile())) {
                player.server.getGameRules().getRule(rafasconquest.ConquestGameRules.SEA_SWELL).set(msg.value(), player.server);
            }
            return;
        }
        rafasconquest.peerage.PlayerStats.set(player, msg.key(), msg.value());
    }

    /** Client → server: my Medium Band (blocks), on joining and whenever I change it. */
    public record SetBand(int blocks) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(blocks);
        }

        static SetBand read(FriendlyByteBuf buf) {
            return new SetBand(buf.readVarInt());
        }
    }

    public static void setBand(int blocks) {
        CHANNEL.sendToServer(new SetBand(blocks));
    }

    private static void handleSetBand(SetBand msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null) {
            rafasconquest.MediumBand.told(player, msg.blocks());
        }
    }

    /** Client → server: teleport me to the ground at (x, z), from the world map's menu. Creative mode only. */
    public record TeleportTo(int x, int z) {
        void write(FriendlyByteBuf buf) {
            buf.writeInt(x);
            buf.writeInt(z);
        }

        static TeleportTo read(FriendlyByteBuf buf) {
            return new TeleportTo(buf.readInt(), buf.readInt());
        }
    }

    public static void teleport(int x, int z) {
        CHANNEL.sendToServer(new TeleportTo(x, z));
    }

    private static void handleTeleportTo(TeleportTo msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player == null || !player.isCreative()) {
            return; // only in creative
        }
        net.minecraft.server.level.ServerLevel level = player.server.overworld();
        // Onto the top block, trees and roofs included.
        rafasconquest.politics.Wars.toSurface(player, level, msg.x(), msg.z(), net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING);
    }

    public static void sendPolitics(ServerPlayer player, PoliticsView view) {
        CHANNEL.send(player, view);
    }

    private static void handlePoliticsView(PoliticsView msg, IPayloadContext context) {
        rafasconquest.client.ClientPolitics.set(msg);
    }

    /** Server → client: how far the world is stretched (1: not at all), for the client's far-terrain quality. */
    public record WorldStretch(int factor) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(factor);
        }

        static WorldStretch read(FriendlyByteBuf buf) {
            return new WorldStretch(buf.readVarInt());
        }
    }

    public static void sendWorldStretch(ServerPlayer player, int factor) {
        CHANNEL.send(player, new WorldStretch(factor));
    }

    private static void handleWorldStretch(WorldStretch msg, IPayloadContext context) {
        rafasconquest.client.DistantHorizonsLink.worldStretch(msg.factor());
    }

    // ---- the war horn: a player's units ----

    /**
     * One of a player's units (a block's worth), as the battle screen shows it: how many stand of how many it had, where
     * its middle is, its mode ({@code RecruitsBattle.UnitMode}), its card's formation, id and whether that card split off
     * another, its wing, its arm ({@code BattlePlan.Arm}), and whether it is fighting, or tired; its soldiers (entity ids);
     * for a unit that flies (an airship) its deck's height, NaN for one on the ground, its name on its card ("" for its
     * arm's), and its hull as the screen outlines it when selected, {length, width, bow x, bow z} (none on the ground).
     */
    public record UnitInfo(int number, int soldiers, int started, double x, double z, int mode, int shape, boolean shields, int rgb,
                           int card, boolean split, int wing, int arm, boolean fighting, boolean tired, int[] ids, int block,
                           @org.jetbrains.annotations.Nullable rafasconquest.battle.FieldBattle.Morale morale, double y, String name, float[] hull) {
    }

    /** Server → client: an officer's deployment begins; open the strategy view with their whole army selected. */
    public record OpenBattleScreen() {
    }

    public static void openBattleScreen(ServerPlayer player) {
        CHANNEL.send(player, new OpenBattleScreen());
    }

    /** Client → server: the war horn's screen wants the player's units. */
    public record UnitsRequest() {
        void write(FriendlyByteBuf buf) {
        }

        static UnitsRequest read(FriendlyByteBuf buf) {
            return new UnitsRequest();
        }
    }

    public static void requestUnits() {
        CHANNEL.sendToServer(new UnitsRequest());
    }

    private static void handleUnitsRequest(UnitsRequest msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null) {
            CHANNEL.send(player, new UnitsState(rafasconquest.bridge.RecruitsBattle.unitInfo(player), rafasconquest.bridge.RecruitsBattle.wind(),
                    rafasconquest.bridge.AirshipLink.foes(player)));
        }
    }

    /**
     * Server → client: the player's units, the wind's way at sea (toward, as an angle; NaN ashore or out of battle), and
     * the enemy airships about them, to be right-clicked as targets: x, y, z of each one's deck middle.
     */
    public record UnitsState(List<UnitInfo> units, float wind, float[] foes) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(units.size());
            for (UnitInfo u : units) {
                buf.writeVarInt(u.number());
                buf.writeVarInt(u.soldiers());
                buf.writeVarInt(u.started());
                buf.writeDouble(u.x());
                buf.writeDouble(u.z());
                buf.writeVarInt(u.mode());
                buf.writeVarInt(u.shape());
                buf.writeBoolean(u.shields());
                buf.writeInt(u.rgb());
                buf.writeVarInt(u.card());
                buf.writeBoolean(u.split());
                buf.writeVarInt(u.wing());
                buf.writeVarInt(u.arm());
                buf.writeBoolean(u.fighting());
                buf.writeBoolean(u.tired());
                buf.writeVarIntArray(u.ids());
                buf.writeVarInt(u.block());
                writeMorale(buf, u.morale());
                buf.writeDouble(u.y());
                buf.writeUtf(u.name());
                buf.writeVarInt(u.hull().length);
                for (float f : u.hull()) {
                    buf.writeFloat(f);
                }
            }
            buf.writeFloat(wind);
            buf.writeVarInt(foes.length);
            for (float f : foes) {
                buf.writeFloat(f);
            }
        }

        static UnitsState read(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            List<UnitInfo> units = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                units.add(new UnitInfo(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(),
                        buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readInt(), buf.readVarInt(), buf.readBoolean(),
                        buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarIntArray(256), buf.readVarInt(), readMorale(buf),
                        buf.readDouble(), buf.readUtf(64), readFloats(buf)));
            }
            float wind = buf.readFloat();
            float[] foes = new float[Math.min(buf.readVarInt(), 3 * 256)];
            for (int i = 0; i < foes.length; i++) {
                foes[i] = buf.readFloat();
            }
            return new UnitsState(units, wind, foes);
        }

        private static float[] readFloats(FriendlyByteBuf buf) {
            float[] f = new float[Math.min(buf.readVarInt(), 8)];
            for (int i = 0; i < f.length; i++) {
                f[i] = buf.readFloat();
            }
            return f;
        }

        private static void writeMorale(FriendlyByteBuf buf, @org.jetbrains.annotations.Nullable rafasconquest.battle.FieldBattle.Morale m) {
            buf.writeBoolean(m != null);
            if (m != null) {
                for (double v : new double[]{m.losses(), m.captain(), m.flanked(), m.rear(), m.fright(), m.army(), m.breaksAt()}) {
                    buf.writeFloat((float) v);
                }
                buf.writeEnum(m.state());
            }
        }

        @org.jetbrains.annotations.Nullable
        private static rafasconquest.battle.FieldBattle.Morale readMorale(FriendlyByteBuf buf) {
            if (!buf.readBoolean()) {
                return null;
            }
            return new rafasconquest.battle.FieldBattle.Morale(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readEnum(rafasconquest.battle.FieldBattle.Morale.State.class));
        }
    }

    private static void handleUnitsState(UnitsState msg, IPayloadContext context) {
        rafasconquest.client.BattleScreen.receive(msg.units(), msg.wind(), msg.foes());
    }

    /** Client → server: the orders given in the war horn's screen, each to some units, with a place for a move. */
    public record HornOrders(List<int[]> units, int[] orders, double[] xs, double[] zs) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(orders.length);
            for (int i = 0; i < orders.length; i++) {
                buf.writeVarIntArray(units.get(i));
                buf.writeVarInt(orders[i]);
                buf.writeDouble(xs[i]);
                buf.writeDouble(zs[i]);
            }
        }

        static HornOrders read(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 256);
            List<int[]> units = new ArrayList<>(n);
            int[] orders = new int[n];
            double[] xs = new double[n];
            double[] zs = new double[n];
            for (int i = 0; i < n; i++) {
                units.add(buf.readVarIntArray(1024)); // a Grand Marshal's 10,000 are 500 units
                orders[i] = buf.readVarInt();
                xs[i] = buf.readDouble();
                zs[i] = buf.readDouble();
            }
            return new HornOrders(units, orders, xs, zs);
        }
    }

    public static void sendHornOrders(HornOrders orders) {
        CHANNEL.sendToServer(orders);
    }

    private static void handleHornOrders(HornOrders msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player == null) {
            return;
        }
        rafasconquest.bridge.RecruitsBattle.UnitOrder[] all = rafasconquest.bridge.RecruitsBattle.UnitOrder.values();
        List<int[]> units = new ArrayList<>();
        List<rafasconquest.bridge.RecruitsBattle.UnitOrder> orders = new ArrayList<>();
        List<net.minecraft.world.phys.Vec3> places = new ArrayList<>();
        for (int i = 0; i < msg.orders().length; i++) {
            if (msg.orders()[i] < 0 || msg.orders()[i] >= all.length) {
                continue;
            }
            units.add(msg.units().get(i));
            orders.add(all[msg.orders()[i]]);
            places.add(new net.minecraft.world.phys.Vec3(msg.xs()[i], player.getY(), msg.zs()[i]));
        }
        rafasconquest.bridge.RecruitsBattle.hornOrders(player, units, orders, places);
    }

    /** Client → server: the player's swing met a figure of formation {@code formation}, at (x, z). */
    public record FigureStrike(int formation, double x, double z) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(formation);
            buf.writeDouble(x);
            buf.writeDouble(z);
        }

        static FigureStrike read(FriendlyByteBuf buf) {
            return new FigureStrike(buf.readVarInt(), buf.readDouble(), buf.readDouble());
        }
    }

    public static void sendFigureStrike(int formation, double x, double z) {
        CHANNEL.sendToServer(new FigureStrike(formation, x, z));
    }

    private static void handleFigureStrike(FigureStrike msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        if (player != null) {
            rafasconquest.bridge.RecruitsBattle.playerStrikesFigure(player, msg.formation(), msg.x(), msg.z());
        }
    }

    /** Tells an enlisted player where they should stand in their block (shown as a ring), or that they have no spot. */
    public static void sendBattleSpot(ServerPlayer player, boolean has, double x, double y, double z) {
        sendBattleSpot(player, has, x, y, z, false, 0, 0, 0);
    }

    /** The same, with a beacon beam at ({@code bx}, {@code by}, {@code bz}): where an order sends the player. */
    public static void sendBattleSpot(ServerPlayer player, boolean has, double x, double y, double z, boolean beacon, double bx,
                                      double by, double bz) {
        CHANNEL.send(player, new BattleSpot(has, x, y, z, beacon, bx, by, bz));
    }

    /** Server → client: where the player should stand in their block, if anywhere. */
    public record BattleSpot(boolean has, double x, double y, double z, boolean beacon, double bx, double by, double bz) {
        void write(FriendlyByteBuf buf) {
            buf.writeBoolean(has);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
            buf.writeBoolean(beacon);
            buf.writeDouble(bx);
            buf.writeDouble(by);
            buf.writeDouble(bz);
        }

        static BattleSpot read(FriendlyByteBuf buf) {
            return new BattleSpot(buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble());
        }
    }

    private static void handleBattleSpot(BattleSpot msg, IPayloadContext context) {
        rafasconquest.client.BattleSpotRing.set(msg.has(), msg.x(), msg.y(), msg.z(), msg.beacon(), msg.bx(), msg.by(), msg.bz());
    }

    /** Tells players of the arrows archers loosed as numbers this second, for drawing in flight. */
    public static void sendVolleys(List<ServerPlayer> players, Volleys volleys) {
        for (ServerPlayer player : players) {
            CHANNEL.send(player, volleys);
        }
    }

    /**
     * Server → client: volleys, each from formation {@code from[i]} at formation {@code to[i]}, {@code shots[i]} shots,
     * by shooters of arm {@code arms[i]} ({@link rafasconquest.battle.BattlePlan.Arm} ordinal: arrows, shot, stones...).
     */
    public record Volleys(int[] from, int[] to, int[] shots, int[] arms) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarIntArray(from);
            buf.writeVarIntArray(to);
            buf.writeVarIntArray(shots);
            buf.writeVarIntArray(arms);
        }

        static Volleys read(FriendlyByteBuf buf) {
            return new Volleys(buf.readVarIntArray(), buf.readVarIntArray(), buf.readVarIntArray(), buf.readVarIntArray());
        }
    }

    private static void handleVolleys(Volleys msg, IPayloadContext context) {
        rafasconquest.client.ArrowVolleys.receive(msg.from(), msg.to(), msg.shots(), msg.arms());
    }

    /** Tells players where every formation of the battle stands now; an empty list means the battle is gone. */
    public static void sendBattleSnapshot(List<ServerPlayer> players, List<FormationSnapshot> formations) {
        sendBattleSnapshot(players, formations, Map.of());
    }

    /** As above, with what each formation's soldiers wear ({@link BattleSnapshot#gear}), by formation id. */
    public static void sendBattleSnapshot(List<ServerPlayer> players, List<FormationSnapshot> formations, Map<Integer, int[]> gear) {
        BattleSnapshot msg = new BattleSnapshot(formations, gear);
        for (ServerPlayer player : players) {
            CHANNEL.send(player, msg);
        }
    }

    /**
     * Server → client: every formation of the battle still standing, and what its soldiers wear: by formation id, for
     * each of head, chest, legs, feet, main hand, off hand and horse, the item's registry id (-1 for nothing) and its
     * tint (-1 for none; see {@code GearColours}). Only a few kits differ, so each is sent once and formations name it.
     */
    public record BattleSnapshot(List<FormationSnapshot> formations, Map<Integer, int[]> gear) {
        private static final FormationSnapshot.Kind[] KINDS = FormationSnapshot.Kind.values();

        void write(FriendlyByteBuf buf) {
            writeFormations(buf);
            List<int[]> kits = new ArrayList<>();
            int[] kitOf = new int[formations.size()];
            for (int i = 0; i < kitOf.length; i++) {
                int[] g = gear.get(formations.get(i).id());
                if (g == null) {
                    kitOf[i] = -1;
                    continue;
                }
                int k = 0;
                while (k < kits.size() && !java.util.Arrays.equals(kits.get(k), g)) {
                    k++;
                }
                if (k == kits.size()) {
                    kits.add(g);
                }
                kitOf[i] = k;
            }
            buf.writeVarInt(kits.size());
            for (int[] kit : kits) {
                buf.writeVarInt(kit.length);
                for (int v : kit) {
                    buf.writeVarInt(v + 1); // -1 (nothing) as 0
                }
            }
            for (int k : kitOf) {
                buf.writeVarInt(k + 1);
            }
        }

        private void writeFormations(FriendlyByteBuf buf) {
            buf.writeVarInt(formations.size());
            for (FormationSnapshot f : formations) {
                buf.writeVarInt(f.id());
                buf.writeByte(f.kind().ordinal());
                buf.writeInt(f.rgb());
                buf.writeInt(f.mark());
                buf.writeVarInt(f.alive());
                buf.writeDouble(f.x());
                buf.writeFloat((float) f.y());
                buf.writeDouble(f.z());
                buf.writeFloat((float) f.facingX());
                buf.writeFloat((float) f.facingZ());
                buf.writeFloat((float) f.halfWidth());
                buf.writeFloat((float) f.halfDepth());
                FormationSnapshot.Ship ship = f.ship();
                FormationSnapshot.Engine engine = f.engine();
                buf.writeByte((f.fighting() ? 1 : 0) | (f.leader() ? 2 : 0) | (ship != null ? 4 : 0) | (ship != null && ship.sub() != null ? 8 : 0) | (engine != null ? 16 : 0) | (engine != null && engine.up() ? 32 : 0) | (ship != null && ship.riding() ? 64 : 0));
                buf.writeVarIntArray(f.soldierIds());
                buf.writeVarInt(f.leaderId() + 1);
                if (ship != null) {
                    buf.writeByte(ship.sail());
                    buf.writeByte(ship.stripe());
                    buf.writeByte(ship.hull());
                    buf.writeByte(ship.gun());
                    buf.writeByte(ship.berth());
                    buf.writeByte(ship.parked());
                    buf.writeByte(ship.damage());
                    if (ship.sub() != null) {
                        buf.writeUUID(ship.sub());
                    }
                }
                if (engine != null) {
                    buf.writeByte(engine.kind());
                    buf.writeDouble(engine.x());
                    buf.writeFloat((float) engine.y());
                    buf.writeDouble(engine.z());
                    buf.writeFloat((float) engine.facingX());
                    buf.writeFloat((float) engine.facingZ());
                }
            }
        }

        /** A formation's ship, after the rest of it; null if its flags say it is ashore. */
        @org.jetbrains.annotations.Nullable
        private static FormationSnapshot.Ship readShip(FriendlyByteBuf buf, int flags) {
            if ((flags & 4) == 0) {
                return null;
            }
            int sail = buf.readByte(), stripe = buf.readByte(), hull = buf.readByte(), gun = buf.readByte(), berth = buf.readByte(), parked = buf.readByte(), damage = buf.readByte();
            return new FormationSnapshot.Ship(sail, stripe, hull, gun, berth, (flags & 8) == 0 ? null : buf.readUUID(), (flags & 64) != 0, parked, damage);
        }

        static BattleSnapshot read(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            List<FormationSnapshot> formations = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int id = buf.readVarInt();
                FormationSnapshot.Kind kind = KINDS[buf.readByte()];
                int rgb = buf.readInt();
                int mark = buf.readInt();
                int alive = buf.readVarInt();
                double x = buf.readDouble();
                double y = buf.readFloat();
                double z = buf.readDouble();
                double facingX = buf.readFloat();
                double facingZ = buf.readFloat();
                double halfWidth = buf.readFloat();
                double halfDepth = buf.readFloat();
                int flags = buf.readByte();
                int[] soldierIds = buf.readVarIntArray();
                int leaderId = buf.readVarInt() - 1;
                FormationSnapshot.Ship ship = readShip(buf, flags);
                FormationSnapshot.Engine engine = (flags & 16) == 0 ? null : new FormationSnapshot.Engine(buf.readByte(), buf.readDouble(),
                        buf.readFloat(), buf.readDouble(), buf.readFloat(), buf.readFloat(), (flags & 32) != 0);
                formations.add(new FormationSnapshot(id, kind, rgb, mark, alive, x, y, z, facingX, facingZ, halfWidth, halfDepth,
                        (flags & 1) != 0, (flags & 2) != 0, soldierIds, leaderId, ship, engine));
            }
            int[][] kits = new int[buf.readVarInt()][];
            for (int k = 0; k < kits.length; k++) {
                kits[k] = new int[buf.readVarInt()];
                for (int j = 0; j < kits[k].length; j++) {
                    kits[k][j] = buf.readVarInt() - 1;
                }
            }
            Map<Integer, int[]> gear = new java.util.HashMap<>();
            for (FormationSnapshot f : formations) {
                int k = buf.readVarInt() - 1;
                if (k >= 0) {
                    gear.put(f.id(), kits[k]);
                }
            }
            return new BattleSnapshot(formations, gear);
        }
    }

    private static void handleBattleSnapshot(BattleSnapshot msg, IPayloadContext context) {
        DistantArmies.receive(msg.formations(), msg.gear());
    }

    /** Tells a player that an entity they now see wears this banner on its back (a battle's general). */
    public static void sendBackBanner(ServerPlayer player, int entityId, ItemStack banner) {
        CHANNEL.send(player, new BackBanner(entityId, banner));
    }

    /** Server → client: entity {@code entityId} wears {@code banner} on its back. */
    public record BackBanner(int entityId, ItemStack banner) {
        void write(RegistryFriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, banner);
        }

        static BackBanner read(RegistryFriendlyByteBuf buf) {
            return new BackBanner(buf.readVarInt(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
        }
    }

    private static void handleBackBanner(BackBanner msg, IPayloadContext context) {
        BackBanners.put(msg.entityId(), msg.banner());
    }

    public static void requestFactionInfo() {
        CHANNEL.sendToServer(new RequestFactionInfo());
    }

    public static void requestBaseMap() {
        CHANNEL.sendToServer(new RequestBaseMap());
    }

    /** Sends an encoded base map ({@link rafasconquest.map.BaseMap#encode}) to a player, in parts. */
    public static void sendBaseMap(ServerPlayer player, byte[] encoded) {
        int parts = Math.max(1, (encoded.length + MAP_PART_BYTES - 1) / MAP_PART_BYTES);
        for (int i = 0; i < parts; i++) {
            byte[] part = Arrays.copyOfRange(encoded, i * MAP_PART_BYTES, Math.min(encoded.length, (i + 1) * MAP_PART_BYTES));
            CHANNEL.send(player, new BaseMapPart(i, parts, part));
        }
    }

    /** Client → server: send me the factions. */
    public record RequestFactionInfo() {
    }

    /** Server → client: the known factions, nearest first. */
    public record FactionInfoReply(List<FactionInfo> factions) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(factions.size());
            factions.forEach(f -> f.write(buf));
        }

        static FactionInfoReply read(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            List<FactionInfo> factions = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                factions.add(FactionInfo.read(buf));
            }
            return new FactionInfoReply(factions);
        }
    }

    /** Client → server: send me the base map. */
    public record RequestBaseMap() {
    }

    /** Server → client: part {@code index} of {@code count} of the encoded base map. */
    public record BaseMapPart(int index, int count, byte[] bytes) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(index);
            buf.writeVarInt(count);
            buf.writeByteArray(bytes);
        }

        static BaseMapPart read(FriendlyByteBuf buf) {
            return new BaseMapPart(buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAP_PART_BYTES));
        }
    }

    private static void handleRequest(RequestFactionInfo msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        ConquestServer server = ConquestServer.get();
        if (player == null) {
            return;
        }
        List<FactionInfo> factions = server == null ? List.of()
                : FactionInfo.collect(server.data(), player.blockPosition(), server.overworld().getSeed());
        CHANNEL.send(player, new FactionInfoReply(factions));
    }

    private static void handleReply(FactionInfoReply msg, IPayloadContext context) {
        ClientScreens.receiveFactionInfo(msg.factions());
    }

    private static void handleMapRequest(RequestBaseMap msg, IPayloadContext context) {
        ServerPlayer player = SimpleChannel.sender(context);
        ConquestServer server = ConquestServer.get();
        if (player != null && server != null) {
            server.mapStore().request(player);
        }
    }

    private static void handleMapPart(BaseMapPart msg, IPayloadContext context) {
        ClientScreens.receiveBaseMapPart(msg.index(), msg.count(), msg.bytes());
    }
}
