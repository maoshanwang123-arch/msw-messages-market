package com.example.catmarket.client;

import com.example.catmarket.network.CatSyncPayload;

public final class CatClientState {
    public static volatile CatSyncPayload snapshot;

    private CatClientState() {
    }
}
