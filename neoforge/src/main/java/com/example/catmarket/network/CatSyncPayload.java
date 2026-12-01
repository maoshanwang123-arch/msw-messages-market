package com.example.catmarket.network;

import com.example.catmarket.CatMarketMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** 服务器 -> 客户端：猫信 / 市场一个界面的全部数据。 */
public record CatSyncPayload(
        List<Chat> messages,
        List<Chat> moments,
        List<Person> contacts,
        List<ListingView> listings,
        List<RecordView> records,
        long points,
        long savings,
        int unread,
        int myListings,
        int unclaimed,
        String dmPeer,
        List<DmView> dms,
        int dmUnread,
        int packets,
        /** 自己的信用分 1~100（猫信「我的」页要看）。 */
        int credit,
        /** 当前私聊对象的信用分，没开私聊时是 0。 */
        int dmPeerCredit,
        /** 最近一条未读私聊是谁发的，没未读就是空串。 */
        String dmFrom) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CatSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CatMarketMod.MODID, "sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CatSyncPayload> STREAM_CODEC =
            StreamCodec.of(CatSyncPayload::write, CatSyncPayload::read);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 一条群聊或一条猫友圈。 */
    public record Chat(String author, String text, long time, int credit) {
    }

    /** 联系人：名字 + 是否在线（在线画彩色头像，离线画黑的）。 */
    public record Person(String name, boolean online) {
    }

    /** 一条在售商品。 */
    public record ListingView(long id, ItemStack stack, int count, long price, String seller, boolean mine) {
    }

    /** 一条交易记录：income 是卖东西收的钱，要领取。 */
    public record RecordView(long id, boolean income, String other, ItemStack stack, int count, long price,
                             boolean claimed, long time) {
    }

    /** 私聊窗口里的一条：mine = 自己发的；packet = 红包（amount 是钱）。 */
    public record DmView(long id, boolean mine, String text, long amount, boolean packet, boolean claimed,
                         long time) {
    }

    private static void write(RegistryFriendlyByteBuf buf, CatSyncPayload v) {
        buf.writeVarInt(v.messages.size());
        for (Chat c : v.messages) writeChat(buf, c);
        buf.writeVarInt(v.moments.size());
        for (Chat c : v.moments) writeChat(buf, c);
        buf.writeVarInt(v.contacts.size());
        for (Person p : v.contacts) {
            buf.writeUtf(p.name, 48);
            buf.writeBoolean(p.online);
        }
        buf.writeVarInt(v.listings.size());
        for (ListingView l : v.listings) {
            buf.writeLong(l.id);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, l.stack);
            buf.writeVarInt(l.count);
            buf.writeLong(l.price);
            buf.writeUtf(l.seller, 48);
            buf.writeBoolean(l.mine);
        }
        buf.writeVarInt(v.records.size());
        for (RecordView r : v.records) {
            buf.writeLong(r.id);
            buf.writeBoolean(r.income);
            buf.writeUtf(r.other, 48);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, r.stack);
            buf.writeVarInt(r.count);
            buf.writeLong(r.price);
            buf.writeBoolean(r.claimed);
            buf.writeLong(r.time);
        }
        buf.writeLong(v.points);
        buf.writeLong(v.savings);
        buf.writeVarInt(v.unread);
        buf.writeVarInt(v.myListings);
        buf.writeVarInt(v.unclaimed);
        buf.writeUtf(v.dmPeer == null ? "" : v.dmPeer, 48);
        buf.writeVarInt(v.dms.size());
        for (DmView d : v.dms) {
            buf.writeLong(d.id);
            buf.writeBoolean(d.mine);
            buf.writeUtf(d.text, 256);
            buf.writeLong(d.amount);
            buf.writeBoolean(d.packet);
            buf.writeBoolean(d.claimed);
            buf.writeLong(d.time);
        }
        buf.writeVarInt(v.dmUnread);
        buf.writeVarInt(v.packets);
        buf.writeVarInt(v.credit);
        buf.writeVarInt(v.dmPeerCredit);
        buf.writeUtf(v.dmFrom == null ? "" : v.dmFrom, 48);
    }

    private static CatSyncPayload read(RegistryFriendlyByteBuf buf) {
        List<Chat> messages = new ArrayList<>();
        int m = buf.readVarInt();
        for (int i = 0; i < m; i++) messages.add(readChat(buf));
        List<Chat> moments = new ArrayList<>();
        int pm = buf.readVarInt();
        for (int i = 0; i < pm; i++) moments.add(readChat(buf));
        List<Person> contacts = new ArrayList<>();
        int cn = buf.readVarInt();
        for (int i = 0; i < cn; i++) contacts.add(new Person(buf.readUtf(48), buf.readBoolean()));
        List<ListingView> listings = new ArrayList<>();
        int ln = buf.readVarInt();
        for (int i = 0; i < ln; i++) {
            listings.add(new ListingView(buf.readLong(),
                    ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readLong(),
                    buf.readUtf(48), buf.readBoolean()));
        }
        List<RecordView> records = new ArrayList<>();
        int rn = buf.readVarInt();
        for (int i = 0; i < rn; i++) {
            records.add(new RecordView(buf.readLong(), buf.readBoolean(), buf.readUtf(48),
                    ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readLong(),
                    buf.readBoolean(), buf.readLong()));
        }
        long points = buf.readLong();
        long savings = buf.readLong();
        int unread = buf.readVarInt();
        int myListings = buf.readVarInt();
        int unclaimed = buf.readVarInt();
        String dmPeer = buf.readUtf(48);
        List<DmView> dms = new ArrayList<>();
        int dn = buf.readVarInt();
        for (int i = 0; i < dn; i++) {
            dms.add(new DmView(buf.readLong(), buf.readBoolean(), buf.readUtf(256), buf.readLong(),
                    buf.readBoolean(), buf.readBoolean(), buf.readLong()));
        }
        int dmUnread = buf.readVarInt();
        int packets = buf.readVarInt();
        int credit = buf.readVarInt();
        int dmPeerCredit = buf.readVarInt();
        String dmFrom = buf.readUtf(48);
        return new CatSyncPayload(messages, moments, contacts, listings, records,
                points, savings, unread, myListings, unclaimed, dmPeer, dms, dmUnread, packets,
                credit, dmPeerCredit, dmFrom);
    }

    private static void writeChat(RegistryFriendlyByteBuf buf, Chat c) {
        buf.writeUtf(c.author, 48);
        buf.writeUtf(c.text, 256);
        buf.writeLong(c.time);
        buf.writeVarInt(c.credit);
    }

    private static Chat readChat(RegistryFriendlyByteBuf buf) {
        return new Chat(buf.readUtf(48), buf.readUtf(256), buf.readLong(), buf.readVarInt());
    }
}
