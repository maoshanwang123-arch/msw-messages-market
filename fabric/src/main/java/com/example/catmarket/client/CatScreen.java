package com.example.catmarket.client;

import com.example.catmarket.network.CatActionPayload;
import com.example.catmarket.network.CatSyncPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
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
 * 猫信：四个页签——聊天 / 联系人 / 猫友圈 / 我的。
 * 全服一个群聊；点联系人进私聊，转账和红包都在私聊里发（群聊只发文字）。
 */
public class CatScreen extends Screen {
    private static final Map<String, String> TR = new HashMap<>();
    private static final SimpleDateFormat HHMM = new SimpleDateFormat("HH:mm");

    private static final int TAB_CHAT = 0;
    private static final int TAB_CONTACTS = 1;
    private static final int TAB_MOMENTS = 2;
    private static final int TAB_ME = 3;

    private final Screen parent;
    private int tab = TAB_CHAT;
    private int page;
    /** 正在跟谁私聊；空串表示还在联系人列表上。 */
    private String peer = "";

    private int left;
    private int top;

    private final List<Hot> hots = new ArrayList<>();
    private final List<EditBox> boxes = new ArrayList<>();
    private EditBox chatBox;
    private EditBox postBox;
    private EditBox amountBox;
    private EditBox focused;

    private CatSyncPayload snap;
    private CatSyncPayload built;
    private String[] chatLines = new String[0];
    /** 猫友圈分两段存：上面一行是作者和时间，下面是正文，正文里有竖线也不会串行。 */
    private String[] momentHead = new String[0];
    private String[] momentBody = new String[0];
    private String[] contactNames = new String[0];
    private boolean[] contactOnline = new boolean[0];

    private String[] dmText = new String[0];
    private String[] dmTag = new String[0];
    private long[] dmIds = new long[0];
    private boolean[] dmPacket = new boolean[0];
    private boolean[] dmClaimed = new boolean[0];
    private boolean[] dmMine = new boolean[0];

    /** 一个点击热区。 */
    private record Hot(int id, int x, int y, int w, int h, String label, int style, boolean enabled,
                       boolean selected) {
    }

    private static final int S_PILL = 0;
    private static final int S_PRIMARY = 1;
    private static final int S_SECONDARY = 2;
    private static final int S_QUIET = 3;
    private static final int S_DANGER = 4;

    public CatScreen(Screen parent) {
        super(Component.translatable("catmarket.app.catmail"));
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

        // init 会被重复调用（改窗口大小、从别的界面回来），旧输入框要丢掉，否则会有两份重叠
        boxes.clear();
        focused = null;
        peer = "";
        chatBox = makeBox(232, 18, 60, "catmarket.hint.chat");
        postBox = makeBox(232, 18, 80, "catmarket.hint.moment");
        amountBox = makeBox(100, 18, 12, "catmarket.hint.amount");
        amountBox.setFilter(s -> s.matches("\\d{0,12}"));

        send("dmopen", "", 0, 0);
        send("open", "", 0, 0);
    }

    private EditBox makeBox(int w, int h, int maxLen, String hint) {
        EditBox box = new EditBox(this.font, 0, 0, w, h, Component.empty());
        box.setBordered(false);
        box.setTextColor(CatSkin.TEXT);
        box.setTextColorUneditable(CatSkin.MUTE);
        box.setMaxLength(maxLen);
        box.setHint(Component.translatable(hint));
        box.setVisible(false);
        box.setCanLoseFocus(true);
        boxes.add(box);
        return box;
    }

    /** 在私聊窗口里（联系人页 + 选中了某个人）。 */
    private boolean inDm() {
        return tab == TAB_CONTACTS && !peer.isEmpty();
    }

    // ------------------------------------------------------------ 布局

    private void rebuild() {
        hots.clear();
        chatBox.setVisible(tab == TAB_CHAT || inDm());
        postBox.setVisible(tab == TAB_MOMENTS);
        amountBox.setVisible(inDm());
        hot(9050, 12, 34, 22, 20, "‹", S_PILL, true, false);
        if (!inDm()) {
            for (int i = 0; i < 4; i++) {
                hot(9060 + i, 12 + i * 78, 62, 76, 16, tr(tabKey(i)), S_PILL, true, tab == i);
            }
        }
        if (tab == TAB_CHAT) {
            hot(9080, 250, 192, 74, 18, tr("catmarket.chat.send"), S_PRIMARY, true, false);
        } else if (tab == TAB_MOMENTS) {
            hot(9081, 250, 204, 74, 18, tr("catmarket.moment.post"), S_PRIMARY, true, false);
        } else if (tab == TAB_CONTACTS && inDm()) {
            hot(9084, 12, 60, 84, 16, tr("catmarket.dm.back"), S_PILL, true, false);
            hot(9086, 126, 192, 66, 18, tr("catmarket.dm.transfer"), S_SECONDARY, true, false);
            hot(9087, 198, 192, 66, 18, tr("catmarket.dm.packet"), S_PRIMARY, true, false);
            hot(9085, 250, 216, 74, 18, tr("catmarket.dm.send"), S_PRIMARY, true, false);
            // 只给看得见的那几条挂领取按钮，索引跟绘制保持一致
            int shown = Math.min(9, dmIds.length);
            int start = dmIds.length - shown;
            for (int i = 0; i < shown; i++) {
                int idx = start + i;
                if (dmPacket[idx] && !dmMine[idx] && !dmClaimed[idx]) {
                    hot(7500 + idx, 268, 190 - shown * 12 + i * 12 - 1, 52, 12,
                            tr("catmarket.dm.claim"), S_SECONDARY, true, false);
                }
            }
        } else if (tab == TAB_CONTACTS) {
            int pages = Math.max(1, (contactNames.length + 6) / 7);
            hot(9070, 12, 204, 64, 16, tr("catmarket.page.prev"), S_PILL, page > 0, false);
            hot(9071, 264, 204, 64, 16, tr("catmarket.page.next"), S_PILL, page < pages - 1, false);
            for (int i = 0; i < 7; i++) {
                if (page * 7 + i >= contactNames.length) break;
                hot(7000 + i, 12, 82 + i * 17, 316, 16, "", S_QUIET, true, false);
            }
        }
    }

    private void hot(int id, int x, int y, int w, int h, String label, int style, boolean enabled, boolean selected) {
        hots.add(new Hot(id, this.left + x, this.top + y, w, h, label, style, enabled, selected));
    }

    private static String tabKey(int tab) {
        return switch (tab) {
            case 0 -> "catmarket.tab.chat";
            case 1 -> "catmarket.tab.contacts";
            case 2 -> "catmarket.tab.moments";
            default -> "catmarket.tab.me";
        };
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
        this.snap = s;
        ensureCache(s);

        int x = left;
        int y = top;
        CatSkin.shell(g, x, y, this.font, tr("catmarket.app.catmail"));

        // 顶栏：返回胶囊 + 页签名 + 右边未读数
        CatSkin.roundFill(g, x + 12, y + 34, x + 34, y + 54, 0x14FFFFFF, 7);
        CatSkin.roundBorder(g, x + 12, y + 34, x + 34, y + 54, 0x1EFFFFFF, 7);
        g.drawString(this.font, "‹", x + 20, y + 39, CatSkin.GOLD_TEXT, false);
        g.drawString(this.font, tr(tabKey(tab)), x + 44, y + 39, CatSkin.TEXT, false);
        String right = s != null && (s.unread() > 0 || s.dmUnread() > 0)
                ? tr("catmarket.header.unread") + " " + (s == null ? 0 : s.unread()) + " · "
                        + tr("catmarket.header.dm") + " " + (s == null ? 0 : s.dmUnread())
                : tr("catmarket.header.online_hint");
        CatSkin.right(g, this.font, right, x + 322, y + 39, CatSkin.MUTE);

        switch (tab) {
            case TAB_CHAT -> drawChat(g, x, y, s);
            case TAB_CONTACTS -> {
                if (inDm()) drawDm(g, x, y, s);
                else drawContacts(g, x, y);
            }
            case TAB_MOMENTS -> drawMoments(g, x, y);
            default -> drawMe(g, x, y, s);
        }

        drawBoxes(g);
        drawHots(g, mx, my);

        String foot = switch (tab) {
            case TAB_CHAT -> tr("catmarket.foot.chat");
            case TAB_CONTACTS -> inDm() ? tr("catmarket.foot.dm") : tr("catmarket.foot.contacts");
            case TAB_MOMENTS -> tr("catmarket.foot.moments");
            default -> tr("catmarket.foot.me");
        };
        g.drawString(this.font, foot, x + 14, y + 247, CatSkin.MUTE, false);
    }

    private void drawChat(GuiGraphics g, int x, int y, CatSyncPayload s) {
        CatSkin.card(g, x + 12, y + 82, 316, 104);
        if (chatLines.length == 0) {
            CatSkin.centered(g, this.font, tr("catmarket.chat.empty"), x + 170, y + 132, CatSkin.MUTE);
        }
        int n = Math.min(8, chatLines.length);
        // 最新一条贴底，空的时候不飘在顶上
        int top = y + 180 - n * 12;
        for (int i = 0; i < n; i++) {
            int row = top + i * 12;
            String line = chatLines[chatLines.length - n + i];
            g.drawString(this.font, CatSkin.clip(this.font, line, 304), x + 18, row, CatSkin.TEXT, false);
        }
        CatSkin.card(g, x + 12, y + 192, 232, 18);
        g.drawString(this.font, tr("catmarket.chat.tip"), x + 14, y + 218, CatSkin.MUTE, false);
    }

    private void drawContacts(GuiGraphics g, int x, int y) {
        if (contactNames.length == 0) {
            CatSkin.centered(g, this.font, tr("catmarket.contacts.empty"), x + 170, y + 132, CatSkin.MUTE);
            return;
        }
        int pages = Math.max(1, (contactNames.length + 6) / 7);
        page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < 7; i++) {
            int idx = page * 7 + i;
            if (idx >= contactNames.length) break;
            int row = y + 82 + i * 17;
            if (i % 2 == 0) CatSkin.roundFill(g, x + 12, row, x + 328, row + 16, CatSkin.ZEBRA, 6);
            boolean online = contactOnline[idx];
            int color = online ? faceColor(contactNames[idx]) : 0xFF2A2E36;
            CatSkin.roundFill(g, x + 16, row + 3, x + 26, row + 13, color, 3);
            CatSkin.roundBorder(g, x + 16, row + 3, x + 26, row + 13, 0x22FFFFFF, 3);
            g.drawString(this.font, CatSkin.clip(this.font, contactNames[idx], 170), x + 32, row + 4,
                    online ? CatSkin.TEXT : CatSkin.SUB, false);
            CatSkin.right(g, this.font, online ? tr("catmarket.state.online") : tr("catmarket.state.offline"),
                    x + 296, row + 4, online ? CatSkin.UP : CatSkin.MUTE);
            g.drawString(this.font, "›", x + 314, row + 4, CatSkin.SUB, false);
        }
        CatSkin.centered(g, this.font, (page + 1) + " / " + pages, x + 170, y + 208, CatSkin.MUTE);
    }

    private void drawMoments(GuiGraphics g, int x, int y) {
        if (momentHead.length == 0) {
            CatSkin.centered(g, this.font, tr("catmarket.moment.empty"), x + 170, y + 132, CatSkin.MUTE);
        }
        int n = Math.min(4, momentHead.length);
        for (int i = 0; i < n; i++) {
            int row = y + 82 + i * 30;
            CatSkin.roundFill(g, x + 12, row, x + 328, row + 28, CatSkin.ZEBRA, 8);
            g.drawString(this.font, CatSkin.clip(this.font, momentHead[i], 300), x + 18, row + 3,
                    CatSkin.GOLD_TEXT, false);
            g.drawString(this.font, CatSkin.clip(this.font, momentBody[i], 300), x + 18, row + 14,
                    CatSkin.TEXT, false);
        }
        CatSkin.card(g, x + 12, y + 204, 232, 20);
    }

    /** 私聊窗口：对方名字 + 消息列表 + 金额行（转账/红包）+ 输入行。 */
    private void drawDm(GuiGraphics g, int x, int y, CatSyncPayload s) {
        CatSkin.right(g, this.font, peer, x + 322, y + 65, CatSkin.GOLD_TEXT);
        CatSkin.card(g, x + 12, y + 78, 316, 112);
        if (dmText.length == 0) {
            CatSkin.centered(g, this.font, tr("catmarket.dm.empty"), x + 170, y + 130, CatSkin.MUTE);
        }
        int n = Math.min(9, dmText.length);
        int top = y + 190 - n * 12;
        for (int i = 0; i < n; i++) {
            int idx = dmText.length - n + i;
            int row = top + i * 12;
            int color = dmPacket[idx] ? CatSkin.GOLD_TEXT : CatSkin.TEXT;
            g.drawString(this.font, CatSkin.clip(this.font, dmText[idx], 240), x + 16, row, color, false);
            if (dmPacket[idx]) {
                if (dmMine[idx] || dmClaimed[idx]) {
                    CatSkin.right(g, this.font, dmTag[idx], x + 322, row,
                            dmClaimed[idx] ? CatSkin.MUTE : CatSkin.GOLD_TEXT);
                }
            } else if (!dmTag[idx].isEmpty()) {
                CatSkin.right(g, this.font, dmTag[idx], x + 322, row, CatSkin.MUTE);
            }
        }
        CatSkin.card(g, x + 12, y + 192, 108, 18);
        CatSkin.card(g, x + 12, y + 216, 232, 18);
    }

    private void drawMe(GuiGraphics g, int x, int y, CatSyncPayload s) {
        CatSkin.card(g, x + 12, y + 82, 316, 54);
        g.drawString(this.font, tr("catmarket.me.points"), x + 22, y + 88, CatSkin.MUTE, false);
        g.drawString(this.font, s == null ? "—" : fmt(s.points()), x + 22, y + 100, CatSkin.GOLD_TEXT, false);
        CatSkin.right(g, this.font,
                tr("catmarket.me.card") + (s == null ? "—" : fmt(s.savings())), x + 318, y + 100, CatSkin.SUB);
        if (s != null && s.unclaimed() > 0) {
            g.drawString(this.font, tr("catmarket.me.unclaimed") + " " + s.unclaimed(), x + 22, y + 118,
                    CatSkin.UP, false);
        } else {
            g.drawString(this.font, tr("catmarket.me.no_unclaimed"), x + 22, y + 118, CatSkin.MUTE, false);
        }
        g.drawString(this.font, tr("catmarket.me.transfer_title"), x + 16, y + 152, CatSkin.SUB, false);
        g.drawString(this.font, tr("catmarket.me.transfer_tip"), x + 16, y + 168, CatSkin.MUTE, false);
        if (s != null && s.packets() > 0) {
            g.drawString(this.font, tr("catmarket.me.packets") + " " + s.packets(), x + 16, y + 184,
                    CatSkin.GOLD_TEXT, false);
        }
    }

    private void drawBoxes(GuiGraphics g) {
        if (tab == TAB_CHAT) {
            chatBox.setX(left + 18);
            chatBox.setY(top + 195);
            chatBox.setWidth(220);
            chatBox.render(g, 0, 0, 0);
        } else if (tab == TAB_MOMENTS) {
            postBox.setX(left + 18);
            postBox.setY(top + 207);
            postBox.setWidth(220);
            postBox.render(g, 0, 0, 0);
        } else if (inDm()) {
            amountBox.setX(left + 18);
            amountBox.setY(top + 195);
            amountBox.setWidth(96);
            amountBox.render(g, 0, 0, 0);
            chatBox.setX(left + 18);
            chatBox.setY(top + 219);
            chatBox.setWidth(220);
            chatBox.render(g, 0, 0, 0);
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
                    CatSkin.roundFill(g, b.x, b.y, b.x + b.w, b.y + b.h,
                            hover ? 0xFFF3CE86 : CatSkin.GOLD, CatSkin.R_BTN);
                    CatSkin.centered(g, this.font, b.label, b.x + b.w / 2, b.y + (b.h - 9) / 2, 0xFF1A1410);
                }
                case S_QUIET -> {
                    if (hover) {
                        CatSkin.roundFill(g, b.x, b.y, b.x + b.w, b.y + b.h, CatSkin.HOVER, 6);
                    }
                }
                default -> {
                    CatSkin.roundFill(g, b.x, b.y, b.x + b.w, b.y + b.h,
                            hover ? CatSkin.HOVER : CatSkin.SURFACE, CatSkin.R_BTN);
                    CatSkin.roundBorder(g, b.x, b.y, b.x + b.w, b.y + b.h, CatSkin.SURFACE_EDGE, CatSkin.R_BTN);
                    CatSkin.centered(g, this.font, b.label, b.x + b.w / 2, b.y + (b.h - 9) / 2,
                            hover ? CatSkin.GOLD_TEXT : CatSkin.SUB);
                }
            }
        }
    }

    // ------------------------------------------------------------ 缓存

    private void ensureCache(CatSyncPayload s) {
        if (s == built) return;
        built = s;
        if (s == null) {
            chatLines = new String[0];
            momentHead = new String[0];
            momentBody = new String[0];
            contactNames = new String[0];
            contactOnline = new boolean[0];
            dmText = new String[0];
            dmTag = new String[0];
            dmIds = new long[0];
            dmPacket = new boolean[0];
            dmClaimed = new boolean[0];
            dmMine = new boolean[0];
            rebuild();
            return;
        }
        List<String> lines = new ArrayList<>();
        for (CatSyncPayload.Chat c : s.messages()) {
            lines.add(c.author() + "：" + c.text());
        }
        chatLines = lines.toArray(new String[0]);
        int mn = s.moments().size();
        momentHead = new String[mn];
        momentBody = new String[mn];
        for (int i = 0; i < mn; i++) {
            CatSyncPayload.Chat c = s.moments().get(i);
            momentHead[i] = c.author() + "  " + HHMM.format(new Date(c.time()));
            momentBody[i] = c.text();
        }
        contactNames = s.contacts().stream().map(CatSyncPayload.Person::name).toArray(String[]::new);
        contactOnline = new boolean[s.contacts().size()];
        for (int i = 0; i < contactOnline.length; i++) contactOnline[i] = s.contacts().get(i).online();

        int dn = s.dms().size();
        dmText = new String[dn];
        dmTag = new String[dn];
        dmIds = new long[dn];
        dmPacket = new boolean[dn];
        dmClaimed = new boolean[dn];
        dmMine = new boolean[dn];
        for (int i = 0; i < dn; i++) {
            CatSyncPayload.DmView d = s.dms().get(i);
            dmIds[i] = d.id();
            dmPacket[i] = d.packet();
            dmClaimed[i] = d.claimed();
            dmMine[i] = d.mine();
            String who = d.mine() ? tr("catmarket.dm.me") : peer;
            if (d.packet()) {
                dmText[i] = who + "：" + tr("catmarket.dm.packet") + " " + fmt(d.amount())
                        + (d.text().isEmpty() ? "" : " " + d.text());
                dmTag[i] = d.claimed() ? tr("catmarket.dm.claimed") : tr("catmarket.dm.wait");
            } else if (d.amount() > 0) {
                // 转账记录：钱已经到账，不是红包，没有领取这一步
                dmText[i] = who + "：" + tr("catmarket.dm.transfer") + " " + fmt(d.amount());
                dmTag[i] = HHMM.format(new Date(d.time()));
            } else {
                dmText[i] = who + "：" + d.text();
                dmTag[i] = HHMM.format(new Date(d.time()));
            }
        }
        rebuild();
    }

    // ------------------------------------------------------------ 输入

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (EditBox box : boxes) {
                if (!box.isVisible()) continue;
                if (mx >= box.getX() && mx <= box.getX() + box.getWidth()
                        && my >= box.getY() && my <= box.getY() + box.getHeight()) {
                    focusOn(box);
                    box.mouseClicked(mx, my, button);
                    return true;
                }
            }
            for (Hot b : hots) {
                if (!b.enabled || mx < b.x || mx > b.x + b.w || my < b.y || my > b.y + b.h) continue;
                focusOn(null);
                handle(b.id);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void focusOn(EditBox box) {
        for (EditBox b : boxes) b.setFocused(b == box);
        focused = box;
    }

    private void handle(int id) {
        if (id == 9050) {
            onClose();
            return;
        }
        if (id >= 9060 && id < 9064) {
            tab = id - 9060;
            if (tab == TAB_CONTACTS) page = 0;
            leaveDm(true);
            focusOn(null);
            rebuild();
            send("refresh", "", 0, 0);
            return;
        }
        if (id >= 7000 && id < 7100) {
            int idx = page * 7 + (id - 7000);
            if (idx >= contactNames.length) return;
            peer = contactNames[idx];
            chatBox.setHint(Component.translatable("catmarket.hint.dm"));
            chatBox.setValue("");
            amountBox.setValue("");
            send("dmopen", peer, 0, 0);
            focusOn(chatBox);
            rebuild();
            return;
        }
        if (id == 9084) {
            leaveDm(true);
            return;
        }
        if (id >= 7500 && id < 7600) {
            int i = id - 7500;
            if (i < dmIds.length) send("dclaim", "", 0, dmIds[i]);
            return;
        }
        if (id == 9070) {
            page = Math.max(0, page - 1);
            rebuild();
            return;
        }
        if (id == 9071) {
            page = page + 1;
            rebuild();
            return;
        }
        if (id == 9080) {
            submitChat();
            return;
        }
        if (id == 9081) {
            submitPost();
            return;
        }
        if (id == 9085) {
            submitDm();
            return;
        }
        if (id == 9086) {
            submitTransfer();
            return;
        }
        if (id == 9087) {
            submitPacket();
        }
    }

    private void leaveDm(boolean notify) {
        if (peer.isEmpty()) return;
        peer = "";
        chatBox.setHint(Component.translatable("catmarket.hint.chat"));
        chatBox.setValue("");
        amountBox.setValue("");
        if (notify) send("dmopen", "", 0, 0);
        focusOn(null);
        rebuild();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 回车和 ESC 先处理：EditBox 有可能把这两个键吃掉，那就永远发不出去了
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (inDm()) {
                leaveDm(true);
                return true;
            }
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (inDm()) submitDm();
            else if (tab == TAB_CHAT) submitChat();
            else if (tab == TAB_MOMENTS) submitPost();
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

    private void submitChat() {
        String text = chatBox.getValue().trim();
        if (text.isEmpty()) return;
        chatBox.setValue("");
        send("chat", text, 0, 0);
    }

    private void submitPost() {
        String text = postBox.getValue().trim();
        if (text.isEmpty()) return;
        postBox.setValue("");
        send("post", text, 0, 0);
    }

    private void submitDm() {
        String text = chatBox.getValue().trim();
        if (text.isEmpty() || peer.isEmpty()) return;
        chatBox.setValue("");
        send("dm", text, 0, 0);
    }

    private void submitTransfer() {
        long amount = parseLong(amountBox.getValue().trim());
        if (amount <= 0 || peer.isEmpty()) return;
        amountBox.setValue("");
        send("transfer", peer, amount, 0);
    }

    /** 红包先把钱从自己身上扣走，对方在私聊里点领取才到账。 */
    private void submitPacket() {
        long amount = parseLong(amountBox.getValue().trim());
        if (amount <= 0 || peer.isEmpty()) return;
        String note = chatBox.getValue().trim();
        // 金额和留言都要清掉，不然连点两下就发出去两个一样的红包
        amountBox.setValue("");
        chatBox.setValue("");
        send("packet", note, amount, 0);
    }

    private static long parseLong(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (Exception e) {
            return 0;
        }
    }

    private void send(String kind, String text, long amount, long id) {
        ClientPlayNetworking.send(new CatActionPayload(kind, text, amount, id));
    }

    @Override
    public void onClose() {
        // 关掉界面就不能再算“正开着谁的私聊”，否则那个人再发消息你永远收不到未读
        if (!peer.isEmpty()) send("dmopen", "", 0, 0);
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    // ------------------------------------------------------------ 工具

    static String tr(String key) {
        return TR.computeIfAbsent(key, k -> Component.translatable(k).getString());
    }

    static String fmt(long v) {
        return String.format(Locale.ROOT, "%,d", v);
    }

    /** 在线头像按名字散列挑一个颜色，离线用深灰。 */
    private static int faceColor(String name) {
        int[] palette = {0xFFE2785E, 0xFF6FB7E8, 0xFF8FD06F, 0xFFE0B75A, 0xFFB98BE0, 0xFF5FD0C0, 0xFFE07FA6};
        int h = name == null ? 0 : (name.hashCode() & 0x7FFFFFFF);
        return palette[h % palette.length];
    }
}
