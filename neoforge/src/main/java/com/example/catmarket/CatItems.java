package com.example.catmarket;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** 两个图标物品：猫信的手机、市场的牌子。只当图标和物品，没有别的用途。 */
public class CatItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CatMarketMod.MODID);

    public static final Supplier<Item> CAT_PHONE =
            ITEMS.register("cat_phone", () -> new Item(new Item.Properties().stacksTo(1)));

    public static final Supplier<Item> MARKET_BOARD =
            ITEMS.register("market_board", () -> new Item(new Item.Properties().stacksTo(1)));

    @EventBusSubscriber(modid = CatMarketMod.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class CreativeTab {
        /** 猫王分类是股市模组注册的，这里按 id 认领，不往原版分类里塞。 */
        private static final ResourceLocation STOCK_TAB =
                ResourceLocation.fromNamespaceAndPath("stockmarket", "catking");

        @SubscribeEvent
        public static void onBuildContents(BuildCreativeModeTabContentsEvent event) {
            if (event.getTabKey().location().equals(STOCK_TAB)) {
                event.accept(CAT_PHONE.get());
                event.accept(MARKET_BOARD.get());
            }
        }
    }
}
