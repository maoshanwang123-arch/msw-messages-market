package com.example.catmarket;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.util.function.Supplier;

/** 两个图标物品：猫信的手机、市场的牌子。只当图标和物品，没有别的用途。 */
public class CatItems {
    public static final Supplier<Item> CAT_PHONE = register("cat_phone",
            () -> new Item(new Item.Properties().stacksTo(1)));

    public static final Supplier<Item> MARKET_BOARD = register("market_board",
            () -> new Item(new Item.Properties().stacksTo(1)));

    private static <T extends Item> Supplier<T> register(String name, Supplier<T> factory) {
        T item = Registry.register(BuiltInRegistries.ITEM, CatMarketMod.id(name), factory.get());
        return () -> item;
    }

    /** 触发类加载，让静态字段在 mod 初始化时完成注册。 */
    public static void register() {
    }
}
