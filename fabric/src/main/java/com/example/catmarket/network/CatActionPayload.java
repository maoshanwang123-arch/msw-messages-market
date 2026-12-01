package com.example.catmarket.network;

import com.example.catmarket.CatMarketMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 -> 服务器的一条动作。
 * kind: open/refresh/chat/post/dmopen/dm/packet/dclaim/transfer/list/buy/takeoff/claim/claimall
 * text: 聊天内容、猫友圈内容、私聊内容、私聊对象名
 * amount: 转账金额、红包金额或上架价格
 * id: 商品 / 交易记录 / 私聊红包的 id
 */
public record CatActionPayload(String kind, String text, long amount, long id) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CatActionPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CatMarketMod.MODID, "action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CatActionPayload> STREAM_CODEC =
            StreamCodec.of(CatActionPayload::write, CatActionPayload::read);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void write(RegistryFriendlyByteBuf buf, CatActionPayload v) {
        buf.writeUtf(v.kind, 16);
        buf.writeUtf(v.text == null ? "" : v.text, 128);
        buf.writeLong(v.amount);
        buf.writeLong(v.id);
    }

    private static CatActionPayload read(RegistryFriendlyByteBuf buf) {
        return new CatActionPayload(buf.readUtf(16), buf.readUtf(128), buf.readLong(), buf.readLong());
    }
}
