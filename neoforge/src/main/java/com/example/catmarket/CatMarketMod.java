package com.example.catmarket;

import com.example.catmarket.data.CatData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

/**
 * 猫山王的聊天和市场：平板上的两个新应用——猫信（全服群聊 / 联系人 / 猫友圈 / 我的）和交易市场。
 * 这个模组只负责聊天与市场本身，积分和玩家名单从股市模组（stockmarket）的 API 拿。
 */
@Mod(CatMarketMod.MODID)
public class CatMarketMod {
    public static final String MODID = "catmarket";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static CatData data;
    private static MinecraftServer server;

    public CatMarketMod(IEventBus modEventBus) {
        CatItems.ITEMS.register(modEventBus);
    }

    public static CatData data() {
        return data;
    }

    public static MinecraftServer server() {
        return server;
    }

    @EventBusSubscriber(modid = MODID)
    public static final class ServerEvents {
        @SubscribeEvent
        public static void onServerStarted(ServerStartedEvent event) {
            server = event.getServer();
            data = CatData.loadOrCreate(
                    event.getServer().getWorldPath(LevelResource.ROOT).resolve("catmarket.json"));
        }

        @SubscribeEvent
        public static void onServerStopping(ServerStoppingEvent event) {
            if (data != null) {
                data.save();
                data = null;
            }
            server = null;
        }

        /** 上线先记名字（联系人列表要用），再补一条“有未读消息”的提醒。 */
        @SubscribeEvent
        public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            com.example.stockmarket.api.StockApi.touch(player);
            if (data != null) {
                data.onLogin(player);
                // 上线先推一份猫信数据：平板上那个未读角标要靠它才知道有几条私聊
                com.example.catmarket.network.CatNet.sendSync(player);
            }
        }
    }
}
