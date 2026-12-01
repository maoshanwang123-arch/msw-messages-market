package com.example.catmarket.client;

import com.example.catmarket.network.CatSyncPayload;

public final class CatClientState {
    public static volatile CatSyncPayload snapshot;
    /** 从平板「你有一条消息」点进来时置位：打开猫信后直接跳到那个人最近一条未读私聊。 */
    public static volatile boolean jumpToDm;

    private CatClientState() {
    }
}
