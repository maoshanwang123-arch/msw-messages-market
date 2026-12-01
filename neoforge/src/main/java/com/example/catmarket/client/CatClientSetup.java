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
            TabletAppRegistry.register("catmarket.app.catmail", "catmarket.app.catmail.sub",
                    () -> new ItemStack(CatItems.CAT_PHONE.get()), true, CatScreen::new);
            TabletAppRegistry.register("catmarket.app.market", "catmarket.app.market.sub",
                    () -> new ItemStack(CatItems.MARKET_BOARD.get()), false, MarketScreen::new);
        });
    }
}
