package com.example.catmarket.client;

import com.example.catmarket.network.CatActionPayload;
import com.example.catmarket.network.CatSyncPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.lwjgl.glfw.GLFW;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 交易市场：在售列表 / 上架 / 交易记录。
 * 买家用积分付钱、点收货直接进背包；卖家的钱进「记录」，点领取才到账。
 */
public class MarketScreen extends Screen {
    private static final Map<String, String> TR = new HashMap<>();
    private static final SimpleDateFormat HHMM = new SimpleDateFormat("HH:mm");

    private static final int MODE_LIST = 0;
    private static final int MODE_SELL = 1;
    private static final int MODE_RECORDS = 2;

    private final Screen parent;
    private int mode = MODE_LIST;
    private int left;
    private int top;

    private final List<Hot> hots = new ArrayList<>();
    private EditBox priceBox;
    private EditBox focused;

    private CatSyncPayload built;
    private int builtMode = -1;
    private String[] rowNames = new String[0];
    private String[] rowSubs = new String[0];
    private String[] rowPrices = new String[0];
    private boolean[] rowMine = new boolean[0];
    private ItemStack[] rowIcons = new ItemStack[0];
    private long[] rowIds = new long[0];
    /** 在售页一屏 6 行，多了就翻页。 */
    private int listPage;
    private int listPages = 1;
    /** 上架页选中的背包格：-1 表示不选格子、直接卖副手（快捷）。 */
    private int selSlot = -1;

    private record Hot(int id, int x, int y, int w, int h, String label, int style, boolean enabled,
                       boolean selected) {
    }

    private static final int S_PILL = 0;
    private static final int S_PRIMARY = 1;
    private static final int S_SECONDARY = 2;
    /** 只做点击判定，不画按钮：背包格自己已经有底槽，再叠 36 个圆角按钮会白白多刷上千个面。 */
    private static final int S_HITBOX = 3;

    public MarketScreen(Screen parent) {
        super(Component.translatable("catmarket.app.market"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        this.left = Math.max(0, (this.width - CatSkin.PANEL_W) / 2);
        this.top = Math.max(0, (this.height - CatSkin.PANEL_H) / 2);
        priceBox = new EditBox(this.font, 0, 0, 140, 18, Component.empty());
        priceBox.setBordered(false);
        priceBox.setTextColor(CatSkin.TEXT);
        priceBox.setMaxLength(12);
        priceBox.setFilter(s -> s.matches("\\d{0,12}"));
        priceBox.setHint(Component.translatable("catmarket.hint.price"));
        priceBox.setVisible(false);
        send("refresh", "", 0, 0);
    }

    // ------------------------------------------------------------ 布局

    private void rebuild() {
        hots.clear();
        priceBox.setVisible(mode == MODE_SELL);
        hot(9050, 12, 34, 22, 20, "‹", S_PILL, true, false);
        hot(9060, 12, 62, 72, 16, tr("catmarket.market.tab.list"), S_PILL, true, mode == MODE_LIST);
        hot(9061, 88, 62, 72, 16, tr("catmarket.market.tab.sell"), S_PILL, true, mode == MODE_SELL);
        hot(9062, 164, 62, 72, 16, tr("catmarket.market.tab.records"), S_PILL, true, mode == MODE_RECORDS);

        CatSyncPayload s = CatClientState.snapshot;
        if (mode == MODE_LIST) {
            for (int i = 0; i < rowIds.length; i++) {
                hot(9700 + i, 288, 87 + i * 24, 40, 16,
                        rowMine[i] ? tr("catmarket.market.takeoff") : tr("catmarket.market.buy"),
                        rowMine[i] ? S_SECONDARY : S_PRIMARY, true, false);
            }
            if (listPages > 1) {
                hot(9070, 12, 230, 40, 13, tr("catmarket.page.prev"), S_PILL, listPage > 0, false);
                hot(9071, 276, 230, 40, 13, tr("catmarket.page.next"), S_PILL,
                        listPage < listPages - 1, false);
            }
        } else if (mode == MODE_SELL) {
            hot(9080, 160, 178, 90, 18, tr("catmarket.market.list"), S_PRIMARY, true, false);
            // 背包 36 格：点一格就卖那一整组，不点就卖副手
            for (int i = 0; i < 36; i++) {
                hot(7700 + i, 136 + (i % 9) * 19, 84 + (i / 9) * 19, 18, 18, "", S_HITBOX, true, selSlot == i);
            }
        } else {
            if (s != null && s.unclaimed() > 0) {
                hot(9090, 240, 62, 82, 16, tr("catmarket.market.claim_all"), S_PRIMARY, true, false);
            }
            for (int i = 0; i < rowIds.length; i++) {
                // 只有真能领的才挂按钮；已经领过的用文字，别和按钮叠在一起
                if (rowMine[i] && rowClaimable[i]) {
                    hot(9800 + i, 284, 84 + i * 15, 44, 13, tr("catmarket.market.claim"),
                            S_SECONDARY, true, false);
                }
            }
        }
    }

    private boolean[] rowClaimable = new boolean[0];

    private void hot(int id, int x, int y, int w, int h, String label, int style, boolean enabled, boolean selected) {
        hots.add(new Hot(id, this.left + x, this.top + y, w, h, label, style, enabled, selected));
    }

    // ------------------------------------------------------------ 绘制

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, CatSkin.DIM);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        CatSyncPayload s = CatClientState.snapshot;
        ensureCache(s);

        int x = left;
        int y = top;
        CatSkin.shell(g, x, y, this.font, tr("catmarket.app.market"));

        CatSkin.roundFill(g, x + 12, y + 34, x + 34, y + 54, 0x14FFFFFF, 7);
        CatSkin.roundBorder(g, x + 12, y + 34, x + 34, y + 54, 0x1EFFFFFF, 7);
        g.drawString(this.font, "‹", x + 20, y + 39, CatSkin.GOLD_TEXT, false);
        String name = switch (mode) {
            case MODE_LIST -> tr("catmarket.market.tab.list");
            case MODE_SELL -> tr("catmarket.market.tab.sell");
            default -> tr("catmarket.market.tab.records");
        };
        g.drawString(this.font, name, x + 44, y + 39, CatSkin.TEXT, false);
        String mine = (s == null ? 0 : s.myListings()) + " / " + 5;
        CatSkin.right(g, this.font, tr("catmarket.market.mine") + " " + mine, x + 322, y + 39, CatSkin.MUTE);

        switch (mode) {
            case MODE_LIST -> drawList(g, x, y, s);
            case MODE_SELL -> drawSell(g, x, y, s);
            default -> drawRecords(g, x, y, s);
        }

        if (mode == MODE_SELL) {
            priceBox.setX(left + 18);
            priceBox.setY(top + 181);
            priceBox.setWidth(128);
            priceBox.render(g, 0, 0, 0);
        }
        drawHots(g, mx, my);

        String foot = switch (mode) {
            case MODE_LIST -> tr("catmarket.foot.market");
            case MODE_SELL -> tr("catmarket.foot.sell");
            default -> tr("catmarket.foot.records");
        };
        g.drawString(this.font, foot, x + 14, y + 247, CatSkin.MUTE, false);
    }

    private void drawList(GuiGraphics g, int x, int y, CatSyncPayload s) {
        if (rowIds.length == 0) {
            CatSkin.centered(g, this.font, tr("catmarket.market.empty"), x + 170, y + 130, CatSkin.MUTE);
            return;
        }
        int n = Math.min(6, rowIds.length);
        for (int i = 0; i < n; i++) {
            int row = y + 84 + i * 24;
            CatSkin.card(g, x + 12, row, 316, 22);
            ItemStack stack = rowIcons[i];
            if (stack != null && !stack.isEmpty()) {
                g.renderItem(stack, x + 16, row + 3);
            }
            g.drawString(this.font, CatSkin.clip(this.font,
                    rowNames[i] + (rowSubs[i].isEmpty() ? "" : " " + rowSubs[i]), 150),
                    x + 36, row + 7, CatSkin.TEXT, false);
            CatSkin.right(g, this.font, rowPrices[i], x + 226, row + 7, CatSkin.GOLD_TEXT);
            g.drawString(this.font, CatSkin.clip(this.font, rowSeller[i], 54), x + 232, row + 7, CatSkin.MUTE, false);
        }
        if (listPages > 1) {
            CatSkin.centered(g, this.font, (listPage + 1) + " / " + listPages, x + 170, y + 234, CatSkin.MUTE);
        }
    }

    private String[] rowSeller = new String[0];

    /** 上架页：左边是当前选中的东西，右边是背包 36 格，不选格子就直接卖副手。 */
    private void drawSell(GuiGraphics g, int x, int y, CatSyncPayload s) {
        ItemStack show = picked();
        CatSkin.card(g, x + 12, y + 84, 118, 56);
        CatSkin.right(g, this.font,
                selSlot < 0 ? tr("catmarket.market.offhand") : tr("catmarket.market.slot", selSlot + 1),
                x + 124, y + 88, CatSkin.SUB);
        if (show.isEmpty()) {
            CatSkin.centered(g, this.font, tr("catmarket.market.hand_empty"), x + 71, y + 108, CatSkin.MUTE);
        } else {
            g.renderItem(show, x + 18, y + 90);
            g.drawString(this.font, CatSkin.clip(this.font, show.getHoverName().getString(), 92),
                    x + 18, y + 108, CatSkin.TEXT, false);
            g.drawString(this.font, "× " + show.getCount(), x + 18, y + 122, CatSkin.SUB, false);
        }

        // 背包格子：亮的是选中那格，空的留个底槽。36 个格子用直角单面，省掉圆角逐行刷。
        for (int i = 0; i < 36; i++) {
            int cx = x + 136 + (i % 9) * 19;
            int cy = y + 84 + (i / 9) * 19;
            g.fill(cx, cy, cx + 18, cy + 18, CatSkin.SURFACE);
            if (selSlot == i) {
                g.fill(cx, cy, cx + 18, cy + 1, CatSkin.GOLD);
                g.fill(cx, cy + 17, cx + 18, cy + 18, CatSkin.GOLD);
                g.fill(cx, cy, cx + 1, cy + 18, CatSkin.GOLD);
                g.fill(cx + 17, cy, cx + 18, cy + 18, CatSkin.GOLD);
            }
            ItemStack it = slotStack(i);
            if (!it.isEmpty()) g.renderItem(it, cx + 1, cy + 1);
        }

        g.drawString(this.font, tr("catmarket.market.price"), x + 14, y + 166, CatSkin.SUB, false);
        CatSkin.card(g, x + 12, y + 178, 140, 18);
        g.drawString(this.font, tr("catmarket.market.limit"), x + 14, y + 204, CatSkin.MUTE, false);
        g.drawString(this.font, tr("catmarket.market.whole_stack"), x + 14, y + 216, CatSkin.MUTE, false);
        if (s != null && s.myListings() >= 5) {
            g.drawString(this.font, tr("catmarket.market.limit_hit"), x + 14, y + 228, CatSkin.DOWN, false);
        }
    }

    /** 当前要卖的那组东西：选了背包格就用那格，没选就是副手。 */
    private ItemStack picked() {
        if (this.minecraft == null || this.minecraft.player == null) return ItemStack.EMPTY;
        if (selSlot >= 0 && selSlot < 36) return this.minecraft.player.getInventory().items.get(selSlot);
        return this.minecraft.player.getOffhandItem();
    }

    private ItemStack slotStack(int i) {
        if (this.minecraft == null || this.minecraft.player == null) return ItemStack.EMPTY;
        return this.minecraft.player.getInventory().items.get(i);
    }

    private void drawRecords(GuiGraphics g, int x, int y, CatSyncPayload s) {
        if (rowIds.length == 0) {
            CatSkin.centered(g, this.font, tr("catmarket.market.no_records"), x + 170, y + 130, CatSkin.MUTE);
            return;
        }
        int n = Math.min(10, rowIds.length);
        for (int i = 0; i < n; i++) {
            int row = y + 82 + i * 15;
            if (i % 2 == 0) CatSkin.roundFill(g, x + 12, row, x + 328, row + 14, CatSkin.ZEBRA, 6);
            int color = rowMine[i] ? CatSkin.UP : CatSkin.SUB;
            g.drawString(this.font, CatSkin.clip(this.font, rowNames[i], 200), x + 16, row + 3, color, false);
            CatSkin.right(g, this.font, rowPrices[i], x + 278, row + 3, CatSkin.GOLD_TEXT);
            if (rowMine[i] && !rowClaimable[i]) {
                g.drawString(this.font, tr("catmarket.records.claimed"), x + 284, row + 3, CatSkin.MUTE, false);
            }
        }
    }

    private void drawHots(GuiGraphics g, int mx, int my) {
        for (Hot b : hots) {
            boolean hover = b.enabled && mx >= b.x && mx <= b.x + b.w && my >= b.y && my <= b.y + b.h;
            switch (b.style) {
                case S_PILL -> {
                    int fill = b.selected ? 0x2AE7BC68 : (hover ? CatSkin.HOVER : CatSkin.SURFACE);
                    CatSkin.roundFill(g, b.x, b.y, b.x + b.w, b.y + b.h, fill, CatSkin.R_PILL);
                    CatSkin.roundBorder(g, b.x, b.y, b.x + b.w, b.y + b.h,
                            b.selected ? 0x66E7BC68 : CatSkin.SURFACE_EDGE, CatSkin.R_PILL);
                    CatSkin.centered(g, this.font, b.label, b.x + b.w / 2, b.y + (b.h - 9) / 2,
                            b.selected ? CatSkin.GOLD_TEXT : (hover ? CatSkin.TEXT : CatSkin.SUB));
                }
                case S_PRIMARY -> {
                    if (!b.enabled) {
                        CatSkin.roundFill(g, b.x, b.y, b.x + b.w, b.y + b.h, 0x22E7BC68, CatSkin.R_BTN);
                        CatSkin.centered(g, this.font, b.label, b.x + b.w / 2, b.y + (b.h - 9) / 2, CatSkin.MUTE);
                    } else {
                        CatSkin.roundFill(g, b.x, b.y, b.x + b.w, b.y + b.h,
                                hover ? 0xFFF3CE86 : CatSkin.GOLD, CatSkin.R_BTN);
                        CatSkin.centered(g, this.font, b.label, b.x + b.w / 2, b.y + (b.h - 9) / 2, 0xFF1A1410);
                    }
                }
                case S_HITBOX -> {
                    // 背包格的底槽和选中框已经在 drawSell 里画过，这里只保留点击判定
                }
                default -> {
                    CatSkin.roundFill(g, b.x, b.y, b.x + b.w, b.y + b.h,
                            hover && b.enabled ? CatSkin.HOVER : CatSkin.SURFACE, CatSkin.R_BTN);
                    CatSkin.roundBorder(g, b.x, b.y, b.x + b.w, b.y + b.h, CatSkin.SURFACE_EDGE, CatSkin.R_BTN);
                    CatSkin.centered(g, this.font, b.label, b.x + b.w / 2, b.y + (b.h - 9) / 2,
                            hover && b.enabled ? CatSkin.GOLD_TEXT : CatSkin.SUB);
                }
            }
        }
    }

    // ------------------------------------------------------------ 缓存

    private void ensureCache(CatSyncPayload s) {
        if (s == built && mode == builtMode) return;
        built = s;
        builtMode = mode;
        if (s == null) {
            rowIds = new long[0];
            rowNames = new String[0];
            rowSubs = new String[0];
            rowPrices = new String[0];
            rowMine = new boolean[0];
            rowClaimable = new boolean[0];
            rowIcons = new ItemStack[0];
            rowSeller = new String[0];
            rebuild();
            return;
        }
        if (mode == MODE_LIST) {
            // 一屏 6 行，超过就翻页；不然挂出去的东西根本点不到
            int pages = Math.max(1, (s.listings().size() + 5) / 6);
            if (listPage > pages - 1) listPage = pages - 1;
            if (listPage < 0) listPage = 0;
            listPages = pages;
            int start = listPage * 6;
            int n = Math.min(6, s.listings().size() - start);
            rowIds = new long[n];
            rowNames = new String[n];
            rowSubs = new String[n];
            rowPrices = new String[n];
            rowSeller = new String[n];
            rowIcons = new ItemStack[n];
            rowMine = new boolean[n];
            for (int i = 0; i < n; i++) {
                CatSyncPayload.ListingView l = s.listings().get(start + i);
                rowIds[i] = l.id();
                rowIcons[i] = l.stack();
                rowNames[i] = l.stack().isEmpty() ? tr("catmarket.market.unknown")
                        : l.stack().getHoverName().getString();
                rowSubs[i] = "×" + l.count();
                rowPrices[i] = fmt(l.price());
                rowSeller[i] = l.seller();
                rowMine[i] = l.mine();
            }
            rowClaimable = new boolean[n];
        } else {
            int n = Math.min(10, s.records().size());
            rowIds = new long[n];
            rowNames = new String[n];
            rowSubs = new String[n];
            rowPrices = new String[n];
            rowMine = new boolean[n];
            rowClaimable = new boolean[n];
            rowIcons = new ItemStack[n];
            rowSeller = new String[n];
            for (int i = 0; i < n; i++) {
                CatSyncPayload.RecordView r = s.records().get(i);
                rowIds[i] = r.id();
                String item = r.stack().isEmpty() ? "?" : r.stack().getHoverName().getString();
                rowNames[i] = (r.income()
                        ? tr("catmarket.records.sold") + " " + r.other()
                        : tr("catmarket.records.bought") + " " + r.other())
                        + "  " + item + "×" + r.count();
                rowSubs[i] = r.claimed() ? tr("catmarket.records.claimed") : tr("catmarket.records.claim");
                rowPrices[i] = (r.income() ? "+" : "-") + fmt(r.price());
                rowMine[i] = r.income();
                rowClaimable[i] = r.income() && !r.claimed();
            }
        }
        rebuild();
    }

    // ------------------------------------------------------------ 输入

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (priceBox.isVisible() && mx >= priceBox.getX() && mx <= priceBox.getX() + priceBox.getWidth()
                    && my >= priceBox.getY() && my <= priceBox.getY() + priceBox.getHeight()) {
                priceBox.setFocused(true);
                focused = priceBox;
                priceBox.mouseClicked(mx, my, button);
                return true;
            }
            for (Hot b : hots) {
                if (!b.enabled || mx < b.x || mx > b.x + b.w || my < b.y || my > b.y + b.h) continue;
                if (priceBox != null) priceBox.setFocused(false);
                focused = null;
                handle(b.id);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void handle(int id) {
        if (id == 9050) {
            onClose();
            return;
        }
        if (id >= 9060 && id < 9063) {
            mode = id - 9060;
            selSlot = -1;
            // 换页签得重算行数据（ensureCache 会发现 mode 变了）
            ensureCache(CatClientState.snapshot);
            send("refresh", "", 0, 0);
            return;
        }
        if (id == 9070) {
            if (listPage > 0) {
                listPage--;
                built = null;
                ensureCache(CatClientState.snapshot);
                rebuild();
            }
            return;
        }
        if (id == 9071) {
            if (listPage < listPages - 1) {
                listPage++;
                built = null;
                ensureCache(CatClientState.snapshot);
                rebuild();
            }
            return;
        }
        if (id == 9080) {
            submitListing();
            return;
        }
        if (id >= 7700 && id < 7736) {
            // 点一下选中/取消，右键那种“再点就换一格”的手感不做，点同一格取消
            int i = id - 7700;
            selSlot = selSlot == i ? -1 : i;
            rebuild();
            return;
        }
        if (id == 9090) {
            send("claimall", "", 0, 0);
            return;
        }
        if (id >= 9700 && id < 9800) {
            int i = id - 9700;
            CatSyncPayload s = CatClientState.snapshot;
            if (s == null || i >= rowIds.length) return;
            send(rowMine[i] ? "takeoff" : "buy", "", 0, rowIds[i]);
            return;
        }
        if (id >= 9800 && id < 9900) {
            int i = id - 9800;
            if (i >= rowIds.length) return;
            send("claim", "", 0, rowIds[i]);
        }
    }

    private void submitListing() {
        String raw = priceBox.getValue().trim();
        long price = 0;
        try {
            price = Long.parseLong(raw);
        } catch (Exception ignored) {
        }
        if (price <= 0) return;
        priceBox.setValue("");
        // id 带背包格子号，-1 就是副手
        send("list", "", price, selSlot);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 回车和 ESC 先处理，别让价格框把它们吃掉
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (mode == MODE_SELL) submitListing();
            return true;
        }
        if (focused != null && focused.isFocused() && focused.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (focused != null && focused.isFocused() && focused.charTyped(c, modifiers)) return true;
        return super.charTyped(c, modifiers);
    }

    private void send(String kind, String text, long amount, long id) {
        ClientPlayNetworking.send(new CatActionPayload(kind, text, amount, id));
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    private static String tr(String key) {
        return TR.computeIfAbsent(key, k -> Component.translatable(k).getString());
    }

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private static String fmt(long v) {
        return String.format(Locale.ROOT, "%,d", v);
    }
}
