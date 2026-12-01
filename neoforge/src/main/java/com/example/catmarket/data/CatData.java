package com.example.catmarket.data;

import com.example.catmarket.CatMarketMod;
import com.example.stockmarket.api.StockApi;
import com.example.stockmarket.item.GuideBook;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 猫信和市场的全部存档：群聊消息、猫友圈、上架商品、交易记录、每个人看到哪儿了。
 * 物品用 SNBT 字符串存，读的时候再按注册表还原，省得自己拼物品结构。
 */
public class CatData {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** 聊天与市场册的 Patchouli 书 id；没装 Patchouli 就发不出去。 */
    private static final ResourceLocation GUIDE_BOOK =
            ResourceLocation.fromNamespaceAndPath("catmarket", "guide");

    /** 群聊只留最近 120 条，猫友圈 60 条，交易记录每人 10 条，私聊一共留 240 条。 */
    public static final int MAX_MESSAGES = 120;
    public static final int MAX_MOMENTS = 60;
    public static final int MAX_RECORDS = 10;
    public static final int MAX_DMS = 240;
    /** 一个人最多同时挂 5 件。 */
    public static final int MAX_LISTINGS = 5;
    public static final int CHAT_LEN = 60;
    public static final int POST_LEN = 80;
    public static final int DM_LEN = 60;
    /** 同一个人 15 秒内只提醒一次，免得刷屏。 */
    public static final long NOTICE_MS = 15_000L;

    public int version = 1;
    public long nextMsgId = 1;
    public long nextPostId = 1;
    public long nextListingId = 1;
    public long nextRecordId = 1;
    public long nextDmId = 1;

    public List<Msg> messages = new ArrayList<>();
    public List<Post> moments = new ArrayList<>();
    public List<Listing> listings = new ArrayList<>();
    /** 私聊：两个人的来回，红包也在里面。 */
    public List<Dm> dms = new ArrayList<>();
    /** 每个玩家最后看到的消息 id。 */
    public Map<String, Long> seen = new HashMap<>();
    /** 每个玩家最后看到的私聊 id。 */
    public Map<String, Long> dmSeen = new HashMap<>();
    /** 每个玩家的交易记录，最多 10 条。 */
    public Map<String, List<Record>> records = new HashMap<>();
    /** 已经发过第几版聊天与市场册；没有 Patchouli 时不写，装好后再补发。 */
    public Map<String, Integer> guideVer = new HashMap<>();

    private transient Path savePath;
    private transient MinecraftServer server;
    private transient final Map<UUID, Long> lastNotice = new HashMap<>();
    /** 每个人现在开着哪个私聊窗口，发消息就发给它。 */
    private transient final Map<UUID, String> peer = new HashMap<>();

    public static class Msg {
        public long id;
        public String author = "";
        public String text = "";
        public long time;
    }

    public static class Post {
        public long id;
        public String author = "";
        public String text = "";
        public long time;
    }

    public static class Listing {
        public long id;
        public String sellerUuid = "";
        public String sellerName = "";
        /** 物品的 SNBT 字符串。 */
        public String item = "";
        public int count;
        public long price;
        public long time;
    }

    /** income = 卖家收钱（要领取）；否则是买家买东西的记录（只看不领）。 */
    public static class Record {
        public long id;
        public boolean income;
        public String other = "";
        public String item = "";
        public int count;
        public long price;
        public long time;
        public boolean claimed;
    }

    /** 一条私聊。packet = true 时是红包，amount 是红包里的钱，没领就留在这儿。 */
    public static class Dm {
        public long id;
        public String fromUuid = "";
        public String fromName = "";
        public String toUuid = "";
        public String toName = "";
        public String text = "";
        public long amount;
        public boolean packet;
        public boolean claimed;
        public long time;
    }

    // ------------------------------------------------------------ 存取

    public static CatData loadOrCreate(Path path) {
        CatData data = load(path);
        if (data == null) {
            data = new CatData();
        }
        data.savePath = path;
        data.ensure();
        return data;
    }

    private static CatData load(Path path) {
        if (path == null || !Files.exists(path)) return null;
        try (Reader reader = Files.newBufferedReader(path)) {
            CatData data = GSON.fromJson(reader, CatData.class);
            if (data == null || data.version <= 0) return null;
            return data;
        } catch (Exception e) {
            CatMarketMod.LOGGER.error("读取猫信数据失败", e);
            return null;
        }
    }

    private void ensure() {
        if (messages == null) messages = new ArrayList<>();
        if (moments == null) moments = new ArrayList<>();
        if (listings == null) listings = new ArrayList<>();
        if (dms == null) dms = new ArrayList<>();
        if (seen == null) seen = new HashMap<>();
        if (dmSeen == null) dmSeen = new HashMap<>();
        if (records == null) records = new HashMap<>();
        if (guideVer == null) guideVer = new HashMap<>();
    }

    public void save() {
        if (savePath == null) return;
        Path tmp = savePath.resolveSibling(savePath.getFileName() + ".tmp");
        try {
            Files.createDirectories(savePath.getParent());
            try (Writer writer = Files.newBufferedWriter(tmp)) {
                GSON.toJson(this, writer);
            }
            try {
                Files.move(tmp, savePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception unsupported) {
                Files.move(tmp, savePath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            CatMarketMod.LOGGER.error("保存猫信数据失败", e);
        }
    }

    public void attachServer(MinecraftServer server) {
        this.server = server;
    }

    // ------------------------------------------------------------ 群聊

    public long lastMsgId() {
        return messages.isEmpty() ? 0L : messages.get(messages.size() - 1).id;
    }

    public void addMessage(MinecraftServer server, ServerPlayer sender, String raw) {
        String text = cut(raw, CHAT_LEN);
        if (text.isEmpty()) return;
        Msg m = new Msg();
        m.id = nextMsgId++;
        m.author = sender.getScoreboardName();
        m.text = text;
        m.time = System.currentTimeMillis();
        messages.add(m);
        while (messages.size() > MAX_MESSAGES) messages.remove(0);
        save();
        notifyOthers(server, sender);
    }

    /** 别人正在挂机也提醒一句：你有新的信息，请打开猫信查看。 */
    private void notifyOthers(MinecraftServer server, ServerPlayer sender) {
        long now = System.currentTimeMillis();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(sender.getUUID())) continue;
            Long last = lastNotice.get(p.getUUID());
            if (last != null && now - last < NOTICE_MS) continue;
            lastNotice.put(p.getUUID(), now);
            p.sendSystemMessage(Component.translatable("catmarket.notify.new").withStyle(ChatFormatting.GOLD));
        }
    }

    public void markSeen(UUID uuid) {
        seen.put(uuid.toString(), lastMsgId());
        save();
    }

    public int unread(UUID uuid) {
        long last = seen.getOrDefault(uuid.toString(), 0L);
        int n = 0;
        for (Msg m : messages) {
            if (m.id > last) n++;
        }
        return n;
    }

    public void onLogin(ServerPlayer player) {
        if (unread(player.getUUID()) > 0) {
            player.sendSystemMessage(Component.translatable("catmarket.notify.new").withStyle(ChatFormatting.GOLD));
        }
        if (unclaimed(player) > 0) {
            player.sendSystemMessage(Component.translatable("catmarket.notify.claim").withStyle(ChatFormatting.GREEN));
        }
        grantGuide(player);
    }

    /** 发《MSW的消息与市场》册；没装 Patchouli 就不发，股市模组会在进服时统一提醒。 */
    private void grantGuide(ServerPlayer player) {
        String key = player.getUUID().toString();
        if (guideVer.getOrDefault(key, 0) >= 1) return;
        // 背包里已经有这本，只补记版本，不再发第二本
        if (GuideBook.hasBook(player, GUIDE_BOOK)) {
            guideVer.put(key, 1);
            save();
            return;
        }
        ItemStack book = GuideBook.createStack(GUIDE_BOOK);
        if (book.isEmpty()) return;
        if (!player.getInventory().add(book)) {
            player.drop(book, false);
        }
        guideVer.put(key, 1);
        save();
    }

    // ------------------------------------------------------------ 猫友圈

    public void addPost(ServerPlayer player, String raw) {
        String text = cut(raw, POST_LEN);
        if (text.isEmpty()) return;
        Post p = new Post();
        p.id = nextPostId++;
        p.author = player.getScoreboardName();
        p.text = text;
        p.time = System.currentTimeMillis();
        moments.add(0, p);
        while (moments.size() > MAX_MOMENTS) moments.remove(moments.size() - 1);
        save();
    }

    // ------------------------------------------------------------ 私聊 / 红包

    /** 现在开着谁的私聊窗口；没开就是空串。 */
    public String peerOf(UUID uuid) {
        return peer.getOrDefault(uuid, "");
    }

    public void setPeer(UUID uuid, String name) {
        if (name == null || name.isEmpty()) peer.remove(uuid);
        else peer.put(uuid, name);
    }

    public void markDmSeen(UUID uuid, String peerName) {
        if (peerName == null || peerName.isEmpty()) return;
        dmSeen.put(seenKey(uuid, peerName), nextDmId - 1);
        save();
    }

    /** 未读私聊按每个人分别记，开了小张的窗口不该把小王的未读也擦掉。 */
    public int unreadDm(UUID uuid) {
        String me = uuid.toString();
        String open = peerOf(uuid);
        int n = 0;
        for (Dm m : dms) {
            if (!me.equals(m.toUuid)) continue;
            // 正开着这个人的窗口就不算未读，不然自己看着还在涨
            if (!open.isEmpty() && open.equalsIgnoreCase(m.fromName)) continue;
            if (m.id > dmSeen.getOrDefault(seenKey(uuid, m.fromName), 0L)) n++;
        }
        return n;
    }

    /** 最近一条未读私聊是谁发的；私聊全看完了就是空串。平板提示点进去要直接开这个人的窗口。 */
    public String latestUnreadFrom(UUID uuid) {
        String me = uuid.toString();
        String open = peerOf(uuid);
        String from = "";
        for (Dm m : dms) {
            if (!me.equals(m.toUuid)) continue;
            if (!open.isEmpty() && open.equalsIgnoreCase(m.fromName)) continue;
            if (m.id > dmSeen.getOrDefault(seenKey(uuid, m.fromName), 0L)) from = m.fromName;
        }
        return from;
    }

    private static String seenKey(UUID uuid, String peerName) {        return uuid + "|" + (peerName == null ? "" : peerName.toLowerCase(Locale.ROOT));
    }

    /** 跟某个人的私聊，只取最新 20 条，够铺满一屏。 */
    public List<Dm> dmsWith(UUID uuid, String name) {
        List<Dm> out = new ArrayList<>();
        if (name == null || name.isEmpty()) return out;
        String me = uuid.toString();
        for (Dm m : dms) {
            if (me.equals(m.fromUuid) && name.equalsIgnoreCase(m.toName)) out.add(m);
            else if (me.equals(m.toUuid) && name.equalsIgnoreCase(m.fromName)) out.add(m);
        }
        int from = Math.max(0, out.size() - 20);
        return new ArrayList<>(out.subList(from, out.size()));
    }

    /** 发给我的、还没领的红包有几份。 */
    public int packetsFor(UUID uuid) {
        String me = uuid.toString();
        int n = 0;
        for (Dm m : dms) {
            if (m.packet && !m.claimed && me.equals(m.toUuid)) n++;
        }
        return n;
    }

    /**
     * 发一条私聊。红包先把钱从发送者身上扣走，收的人在私聊里点「领」才到账；
     * 一直不领就一直留在消息里。
     */
    public boolean addDm(MinecraftServer server, ServerPlayer sender, String peerName, String raw,
                         long amount, boolean packet) {
        String name = peerName == null ? "" : peerName.trim();
        if (name.isEmpty()) {
            msg(sender, "catmarket.msg.dm_noone", name);
            return false;
        }
        UUID to = StockApi.find(name);
        if (to == null) {
            msg(sender, "catmarket.msg.dm_noone", name);
            return false;
        }
        if (to.equals(sender.getUUID())) {
            msg(sender, "catmarket.msg.dm_self");
            return false;
        }
        String text = cut(raw, DM_LEN);
        if (packet) {
            if (amount <= 0) {
                msg(sender, "catmarket.msg.packet_amount");
                return false;
            }
            if (!StockApi.take(sender.getUUID(), amount)) {
                msg(sender, "catmarket.msg.packet_poor");
                return false;
            }
        } else if (text.isEmpty()) {
            return false;
        }
        Dm m = new Dm();
        m.id = nextDmId++;
        m.fromUuid = sender.getUUID().toString();
        m.fromName = sender.getScoreboardName();
        m.toUuid = to.toString();
        m.toName = displayName(to, name);
        m.text = text;
        m.amount = packet ? amount : 0;
        m.packet = packet;
        m.time = System.currentTimeMillis();
        dms.add(m);
        pruneDms();
        save();
        notifyOne(server, to, packet);
        return true;
    }

    /**
     * 私聊只留最近 240 条，但没领的红包一条都不能删——删了钱就没了。
     * 全剩红包时宁可让列表超一点，也不清。
     */
    private void pruneDms() {
        while (dms.size() > MAX_DMS) {
            int drop = -1;
            for (int i = 0; i < dms.size(); i++) {
                Dm m = dms.get(i);
                if (m.packet && !m.claimed) continue;
                drop = i;
                break;
            }
            if (drop < 0) return;
            dms.remove(drop);
        }
    }

    /** 转账已经由 StockApi 走完账，这里只补一条聊天记录，离线的人也看得到。 */
    public void addTransferNote(MinecraftServer server, ServerPlayer sender, String peerName, long amount) {
        if (amount <= 0 || peerName == null || peerName.isEmpty()) return;
        UUID to = StockApi.find(peerName);
        if (to == null || to.equals(sender.getUUID())) return;
        Dm m = new Dm();
        m.id = nextDmId++;
        m.fromUuid = sender.getUUID().toString();
        m.fromName = sender.getScoreboardName();
        m.toUuid = to.toString();
        m.toName = displayName(to, peerName);
        m.text = "";
        m.amount = amount;
        m.packet = false;
        m.claimed = true;
        m.time = System.currentTimeMillis();
        dms.add(m);
        pruneDms();
        save();
        notifyOne(server, to, false);
    }

    /** 只提醒收信的那一个人。 */
    private void notifyOne(MinecraftServer server, UUID to, boolean packet) {
        if (server == null) return;
        ServerPlayer p = server.getPlayerList().getPlayer(to);
        if (p == null) return;
        long now = System.currentTimeMillis();
        Long last = lastNotice.get(p.getUUID());
        if (last != null && now - last < NOTICE_MS) return;
        lastNotice.put(p.getUUID(), now);
        p.sendSystemMessage(Component.translatable(packet ? "catmarket.notify.packet" : "catmarket.notify.dm")
                .withStyle(ChatFormatting.GOLD));
    }

    public boolean claimPacket(ServerPlayer player, long id) {
        for (Dm m : dms) {
            if (m.id != id || !m.packet || m.claimed) continue;
            if (!m.toUuid.equals(player.getUUID().toString())) return false;
            m.claimed = true;
            StockApi.give(player.getUUID(), m.amount);
            save();
            msg(player, "catmarket.msg.packet_ok", fmt(m.amount));
            return true;
        }
        return false;
    }

    private static String displayName(UUID id, String fallback) {
        for (StockApi.Contact c : StockApi.contacts()) {
            if (c.uuid().equals(id)) return c.name();
        }
        return fallback;
    }

    // ------------------------------------------------------------ 市场

    public int listingCount(UUID uuid) {
        String key = uuid.toString();
        int n = 0;
        for (Listing l : listings) {
            if (key.equals(l.sellerUuid)) n++;
        }
        return n;
    }

    /**
     * 上架背包里的某格：slot 是主背包 0~35；slot < 0 表示用副手（快捷上架）。
     * 主手和装备栏不给卖，免得把身上正用的东西挂出去。
     */
    public boolean addListing(ServerPlayer player, long price, int slot) {
        ItemStack hand;
        if (slot >= 0 && slot < 36) {
            hand = player.getInventory().items.get(slot);
        } else {
            hand = player.getOffhandItem();
        }
        if (hand.isEmpty()) {
            msg(player, "catmarket.msg.list_empty");
            return false;
        }
        if (price <= 0) {
            msg(player, "catmarket.msg.list_price");
            return false;
        }
        if (listingCount(player.getUUID()) >= MAX_LISTINGS) {
            msg(player, "catmarket.msg.list_full", MAX_LISTINGS);
            return false;
        }
        HolderLookup.Provider regs = player.getServer() == null
                ? player.registryAccess() : player.getServer().registryAccess();
        Listing l = new Listing();
        l.id = nextListingId++;
        l.sellerUuid = player.getUUID().toString();
        l.sellerName = player.getScoreboardName();
        l.item = hand.save(regs).toString();
        l.count = hand.getCount();
        l.price = price;
        l.time = System.currentTimeMillis();
        listings.add(l);
        if (slot >= 0 && slot < 36) {
            player.getInventory().items.set(slot, ItemStack.EMPTY);
        } else {
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        save();
        msg(player, "catmarket.msg.list_ok", l.count, fmt(price));
        return true;
    }

    public Listing findListing(long id) {
        for (Listing l : listings) {
            if (l.id == id) return l;
        }
        return null;
    }

    public boolean buy(ServerPlayer buyer, long id) {
        Listing l = findListing(id);
        if (l == null) {
            msg(buyer, "catmarket.msg.buy_gone");
            return false;
        }
        if (l.sellerUuid.equals(buyer.getUUID().toString())) {
            msg(buyer, "catmarket.msg.buy_self");
            return false;
        }
        ItemStack stack = decodeItem(l.item);
        if (stack.isEmpty()) {
            listings.remove(l);
            save();
            msg(buyer, "catmarket.msg.buy_gone");
            return false;
        }
        stack.setCount(Math.max(1, l.count));
        if (buyer.getInventory().getFreeSlot() == -1) {
            msg(buyer, "catmarket.msg.buy_space");
            return false;
        }
        if (!StockApi.take(buyer.getUUID(), l.price)) {
            msg(buyer, "catmarket.msg.buy_poor");
            return false;
        }
        if (!buyer.getInventory().add(stack)) {
            buyer.drop(stack, false);
        }
        buyer.getInventory().setChanged();
        buyer.inventoryMenu.broadcastChanges();

        addRecord(l.sellerUuid, record(true, buyer.getScoreboardName(), l.item, l.count, l.price));
        addRecord(buyer.getUUID().toString(), record(false, l.sellerName, l.item, l.count, l.price));
        listings.remove(l);
        save();

        msg(buyer, "catmarket.msg.buy_ok", fmt(l.price), stack.getHoverName().getString());
        MinecraftServer server = buyer.getServer();
        if (server != null) {
            ServerPlayer seller = server.getPlayerList().getPlayer(StockApi.parseUuid(l.sellerUuid));
            if (seller != null) {
                seller.sendSystemMessage(
                        Component.translatable("catmarket.msg.sold", buyer.getScoreboardName(), fmt(l.price))
                                .withStyle(ChatFormatting.GREEN));
            }
        }
        return true;
    }

    /** 下架：东西还在就退回背包。 */
    public boolean takeOff(ServerPlayer seller, long id) {
        Listing l = findListing(id);
        if (l == null) return false;
        if (!l.sellerUuid.equals(seller.getUUID().toString())) return false;
        if (seller.getInventory().getFreeSlot() == -1) {
            msg(seller, "catmarket.msg.buy_space");
            return false;
        }
        ItemStack stack = decodeItem(l.item);
        listings.remove(l);
        save();
        if (!stack.isEmpty()) {
            stack.setCount(Math.max(1, l.count));
            if (!seller.getInventory().add(stack)) seller.drop(stack, false);
            seller.getInventory().setChanged();
            seller.inventoryMenu.broadcastChanges();
        }
        msg(seller, "catmarket.msg.takeoff");
        return true;
    }

    private Record record(boolean income, String other, String item, int count, long price) {
        Record r = new Record();
        r.id = nextRecordId++;
        r.income = income;
        r.other = other;
        r.item = item;
        r.count = count;
        r.price = price;
        r.time = System.currentTimeMillis();
        return r;
    }

    /** 交易记录只留 10 条：先挤掉旧的已领取记录，实在不行才丢最旧的——没领的钱不能丢。 */
    private void addRecord(String uuid, Record r) {
        List<Record> list = records.computeIfAbsent(uuid, k -> new ArrayList<>());
        list.add(0, r);
        while (list.size() > MAX_RECORDS) {
            int drop = -1;
            for (int i = list.size() - 1; i >= 0; i--) {
                Record x = list.get(i);
                if (x.claimed || !x.income) {
                    drop = i;
                    break;
                }
            }
            // 全是没领的货款：宁可不删，也不能把玩家的钱删掉
            if (drop < 0) return;
            list.remove(drop);
        }
    }

    public List<Record> recordsOf(UUID uuid) {
        return records.computeIfAbsent(uuid.toString(), k -> new ArrayList<>());
    }

    public boolean claim(ServerPlayer player, long recordId) {
        List<Record> list = recordsOf(player.getUUID());
        for (Record r : list) {
            if (r.id == recordId && r.income && !r.claimed) {
                r.claimed = true;
                StockApi.give(player.getUUID(), r.price);
                save();
                msg(player, "catmarket.msg.claim_ok", fmt(r.price));
                return true;
            }
        }
        return false;
    }

    public int claimAll(ServerPlayer player) {
        List<Record> list = recordsOf(player.getUUID());
        long total = 0;
        int n = 0;
        for (Record r : list) {
            if (r.income && !r.claimed) {
                r.claimed = true;
                total += r.price;
                n++;
            }
        }
        if (n > 0) {
            StockApi.give(player.getUUID(), total);
            save();
            msg(player, "catmarket.msg.claim_all", n, fmt(total));
        }
        return n;
    }

    public int unclaimed(ServerPlayer player) {
        int n = 0;
        for (Record r : recordsOf(player.getUUID())) {
            if (r.income && !r.claimed) n++;
        }
        return n;
    }

    // ------------------------------------------------------------ 工具

    public ItemStack decodeItem(String snbt) {
        if (snbt == null || snbt.isEmpty()) return ItemStack.EMPTY;
        try {
            CompoundTag tag = TagParser.parseTag(snbt);
            MinecraftServer s = server != null ? server : CatMarketMod.server();
            HolderLookup.Provider regs = s == null ? null : s.registryAccess();
            if (regs == null) return ItemStack.EMPTY;
            return ItemStack.parseOptional(regs, tag);
        } catch (Exception e) {
            return ItemStack.EMPTY;
        }
    }

    private static String cut(String raw, int max) {
        if (raw == null) return "";
        String t = raw.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static void msg(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.translatable(key, args).withStyle(ChatFormatting.YELLOW));
    }

    public static String fmt(long v) {
        return String.format(Locale.ROOT, "%,d", v);
    }
}
