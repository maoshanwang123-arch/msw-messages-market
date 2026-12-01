package com.example.catmarket;

import com.example.catmarket.data.CatData;
import com.example.catmarket.network.CatNet;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/**
 * 猫山王的聊天和市场（Fabric 版）：平板上的两个新应用——猫信和交易市场。
 * 积分和玩家名单从股市模组（stockmarket）的 API 拿，所以本模组必须和它一起装。
 */
public class CatMarketMod implements ModInitializer {
    public static final String MODID = "catmarket";
    public static final Logger LOGGER = LogUtils.getLogger();
    /** 股市模组注册的“猫王”创造模式分类，本模组的两个物品追加到这里。 */
    private static final ResourceKey<CreativeModeTab> STOCK_TAB = ResourceKey.create(
            Registries.CREATIVE_MODE_TAB,
            ResourceLocation.fromNamespaceAndPath("stockmarket", "catking"));

    private static CatData data;
    private static MinecraftServer server;

    @Override
    public void onInitialize() {
        CatItems.register();
        CatNet.register();

        // 猫王分类是股市模组注册的，这里按 id 认领，不往原版分类里塞
        ItemGroupEvents.modifyEntriesEvent(STOCK_TAB).register(entries -> {
            entries.accept(CatItems.CAT_PHONE.get());
            entries.accept(CatItems.MARKET_BOARD.get());
        });

        ServerLifecycleEvents.SERVER_STARTED.register(srv -> {
            server = srv;
            data = CatData.loadOrCreate(srv.getWorldPath(LevelResource.ROOT).resolve("catmarket.json"));
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(srv -> {
            if (data != null) {
                data.save();
                data = null;
            }
            server = null;
        });

        // 上线先记名字（联系人列表要用），再补一条“有未读消息”的提醒
        ServerPlayConnectionEvents.JOIN.register((handler, sender, srv) -> {
            ServerPlayer player = handler.getPlayer();
            com.example.stockmarket.api.StockApi.touch(player);
            if (data != null) {
                data.onLogin(player);
                // 上线先推一份猫信数据：平板上那个未读角标要靠它才知道有几条私聊
                CatNet.sendSync(player);
            }
        });
    }

    public static CatData data() {
        return data;
    }

    public static MinecraftServer server() {
        return server;
    }

    public static net.minecraft.resources.ResourceLocation id(String path) {
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
