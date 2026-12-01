package com.example.catmarket.client;

import com.example.catmarket.network.CatSyncPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class CatPayloadHandler {
    private CatPayloadHandler() {
    }

    public static void handleSync(CatSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> CatClientState.snapshot = payload);
    }
}
