package com.example.catmarket.network;

import com.example.catmarket.CatMarketMod;
import com.example.catmarket.data.CatData;
import com.example.stockmarket.api.StockApi;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;

/** 猫信 / 市场的网络：一个同步包 + 一个动作包。 */
public final class CatNet {
    /** 一次同步带多少条群聊，够填满列表就行。 */
    private static final int CHAT_WINDOW = 20;
    private static final int MOMENT_WINDOW = 12;

    private CatNet() {
    }

    public static CatSyncPayload build(ServerPlayer player) {
        CatData d = CatMarketMod.data();
        if (d == null) return empty();
        List<CatSyncPayload.Chat> msgs = new ArrayList<>();
        int from = Math.max(0, d.messages.size() - CHAT_WINDOW);
        for (int i = from; i < d.messages.size(); i++) {
            CatData.Msg m = d.messages.get(i);
            msgs.add(new CatSyncPayload.Chat(m.author, m.text, m.time,
                    creditOfName(m.author)));
        }
        List<CatSyncPayload.Chat> moments = new ArrayList<>();
        for (int i = 0; i < d.moments.size() && i < MOMENT_WINDOW; i++) {
            CatData.Post p = d.moments.get(i);
            moments.add(new CatSyncPayload.Chat(p.author, p.text, p.time,
                    creditOfName(p.author)));
        }
        List<CatSyncPayload.Person> contacts = new ArrayList<>();
        for (StockApi.Contact c : StockApi.contacts()) {
            // 联系人里不列自己，免得点开一个只能自说自话的私聊
            if (c.uuid().equals(player.getUUID())) continue;
            contacts.add(new CatSyncPayload.Person(c.name(), c.online()));
        }
        List<CatSyncPayload.ListingView> listings = new ArrayList<>();
        String me = player.getUUID().toString();
        for (CatData.Listing l : d.listings) {
            ItemStack stack = d.decodeItem(l.item);
            listings.add(new CatSyncPayload.ListingView(l.id, stack, l.count, l.price, l.sellerName,
                    me.equals(l.sellerUuid)));
        }
        List<CatSyncPayload.RecordView> records = new ArrayList<>();
        for (CatData.Record r : d.recordsOf(player.getUUID())) {
            records.add(new CatSyncPayload.RecordView(r.id, r.income, r.other, d.decodeItem(r.item),
                    r.count, r.price, r.claimed, r.time));
        }
        // 私聊：只带当前打开的那个窗口，别把全服私聊一起塞进包里
        String peer = d.peerOf(player.getUUID());
        List<CatSyncPayload.DmView> dms = new ArrayList<>();
        for (CatData.Dm m : d.dmsWith(player.getUUID(), peer)) {
            dms.add(new CatSyncPayload.DmView(m.id, me.equals(m.fromUuid), m.text, m.amount, m.packet,
                    m.claimed, m.time));
        }
        return new CatSyncPayload(msgs, moments, contacts, listings, records,
                StockApi.points(player.getUUID()), StockApi.cardTotal(player.getUUID()),
                d.unread(player.getUUID()), d.listingCount(player.getUUID()), d.unclaimed(player),
                peer, dms, d.unreadDm(player.getUUID()), d.packetsFor(player.getUUID()),
                StockApi.creditScore(player.getUUID()), peer.isEmpty() ? 0 : creditOfName(peer),
                d.latestUnreadFrom(player.getUUID()));
    }

    /** 群聊每条都带作者的信用分，看名字就能查到人。 */
    private static int creditOfName(String name) {
        java.util.UUID id = name == null || name.isEmpty() ? null : StockApi.find(name);
        return id == null ? 1 : StockApi.creditScore(id);
    }

    private static CatSyncPayload empty() {
        return new CatSyncPayload(List.of(), List.of(), List.of(), List.of(), List.of(), 0, 0, 0, 0, 0,
                "", List.of(), 0, 0, 1, 0, "");
    }

    public static void sendSync(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, build(player));
    }

    /** 群聊和市场变了，所有开着界面的人都刷新一下。 */
    public static void broadcast(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PacketDistributor.sendToPlayer(p, build(p));
        }
    }

    public static void handleAction(CatActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            CatData d = CatMarketMod.data();
            MinecraftServer server = player.getServer();
            if (d == null || server == null) return;
            d.attachServer(server);
            String kind = payload.kind() == null ? "" : payload.kind();
            switch (kind) {
                case "open" -> {
                    d.markSeen(player.getUUID());
                    sendSync(player);
                }
                case "refresh" -> sendSync(player);
                case "chat" -> {
                    d.addMessage(server, player, payload.text());
                    broadcast(server);
                }
                case "post" -> {
                    d.addPost(player, payload.text());
                    // 猫友圈是全服的，别人开着界面也要看到
                    broadcast(server);
                }
                case "transfer" -> {
                    String target = payload.text() == null || payload.text().isBlank()
                            ? d.peerOf(player.getUUID()) : payload.text();
                    boolean ok = StockApi.transfer(player.getUUID(), target, payload.amount());
                    player.sendSystemMessage(Component.translatable(
                                    ok ? "catmarket.msg.transfer_ok" : "catmarket.msg.transfer_bad",
                                    target, CatData.fmt(payload.amount()))
                            .withStyle(ok ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
                    if (ok) {
                        // 转账在私聊里留一条记录，收信的人离线也能在聊天里看到
                        d.addTransferNote(server, player, target, payload.amount());
                        java.util.UUID to = StockApi.find(target);
                        ServerPlayer other = to == null ? null : server.getPlayerList().getPlayer(to);
                        if (other != null) {
                            other.sendSystemMessage(Component.translatable("catmarket.msg.transfer_in",
                                    player.getScoreboardName(), CatData.fmt(payload.amount()))
                                    .withStyle(net.minecraft.ChatFormatting.GREEN));
                        }
                    }
                    broadcast(server);
                }
                case "dmopen" -> {
                    d.setPeer(player.getUUID(), payload.text());
                    d.markDmSeen(player.getUUID(), payload.text());
                    sendSync(player);
                }
                case "dm" -> {
                    String peer = d.peerOf(player.getUUID());
                    if (peer.isEmpty()) {
                        player.sendSystemMessage(Component.translatable("catmarket.msg.dm_nopeer")
                                .withStyle(net.minecraft.ChatFormatting.RED));
                        return;
                    }
                    d.addDm(server, player, peer, payload.text(), 0, false);
                    broadcast(server);
                }
                case "packet" -> {
                    String peer = d.peerOf(player.getUUID());
                    if (peer.isEmpty()) {
                        player.sendSystemMessage(Component.translatable("catmarket.msg.dm_nopeer")
                                .withStyle(net.minecraft.ChatFormatting.RED));
                        return;
                    }
                    d.addDm(server, player, peer, payload.text(), payload.amount(), true);
                    broadcast(server);
                }
                case "dclaim" -> {
                    d.claimPacket(player, payload.id());
                    broadcast(server);
                }
                case "list" -> {
                    // payload.id 是背包格子号，-1 表示卖副手
                    d.addListing(player, payload.amount(), (int) payload.id());
                    broadcast(server);
                }
                case "buy" -> {
                    d.buy(player, payload.id());
                    broadcast(server);
                }
                case "takeoff" -> {
                    d.takeOff(player, payload.id());
                    broadcast(server);
                }
                case "claim" -> {
                    d.claim(player, payload.id());
                    sendSync(player);
                }
                case "claimall" -> {
                    d.claimAll(player);
                    sendSync(player);
                }
                default -> {
                }
            }
        });
    }

    @EventBusSubscriber(modid = CatMarketMod.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registrar {
        @SubscribeEvent
        public static void register(final RegisterPayloadHandlersEvent event) {
            final PayloadRegistrar registrar = event.registrar("1");
            registrar.playToClient(CatSyncPayload.TYPE, CatSyncPayload.STREAM_CODEC,
                    com.example.catmarket.client.CatPayloadHandler::handleSync);
            registrar.playToServer(CatActionPayload.TYPE, CatActionPayload.STREAM_CODEC,
                    CatNet::handleAction);
        }
    }
}
