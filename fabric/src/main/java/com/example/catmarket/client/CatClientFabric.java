package com.example.catmarket.client;

import com.example.catmarket.CatItems;
import com.example.catmarket.network.CatSyncPayload;
import com.example.stockmarket.client.TabletAppRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.item.ItemStack;

/**
 * 装上这个模组，平板桌面上就多两个图标：
 * 猫信（平板和 ATM 上都有，随时看消息），市场（只在猫王平板上）。
 */
public final class CatClientFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        TabletAppRegistry.register("catmarket.app.catmail", "catmarket.app.catmail.sub",
                () -> new ItemStack(CatItems.CAT_PHONE.get()), true, CatScreen::new);
        TabletAppRegistry.register("catmarket.app.market", "catmarket.app.market.sub",
                () -> new ItemStack(CatItems.MARKET_BOARD.get()), false, MarketScreen::new);

        ClientPlayNetworking.registerGlobalReceiver(CatSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> CatClientState.snapshot = payload));
    }
}
