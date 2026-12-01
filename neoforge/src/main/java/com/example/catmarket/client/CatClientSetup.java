package com.example.catmarket.client;

import com.example.catmarket.CatItems;
import com.example.stockmarket.client.TabletAppRegistry;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 装上这个模组，平板桌面上就多两个图标：
 * 猫信（平板和 ATM 上都有，随时看消息），市场（只在猫王平板上）。
 */
@EventBusSubscriber(modid = "catmarket", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CatClientSetup {
    private CatClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            // 猫信挂一个角标：未读私聊（含红包和转账）几条，平板上就显示几
            // 平板桌面点「你有一条消息」时，猫信走「直接进那个人私聊」这条路
        TabletAppRegistry.messageJump = () -> CatClientState.jumpToDm = true;
        TabletAppRegistry.register("catmarket.app.catmail", "catmarket.app.catmail.sub",
                    () -> new ItemStack(CatItems.CAT_PHONE.get()), true, CatScreen::new,
                    () -> {
                        com.example.catmarket.network.CatSyncPayload s =
                                CatClientState.snapshot;
                        return s == null ? 0 : s.dmUnread();
                    });
            TabletAppRegistry.register("catmarket.app.market", "catmarket.app.market.sub",
                    () -> new ItemStack(CatItems.MARKET_BOARD.get()), false, MarketScreen::new);
        });
    }
}
