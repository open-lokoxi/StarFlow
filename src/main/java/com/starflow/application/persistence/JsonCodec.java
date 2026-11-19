package com.starflow.application.persistence;

import com.starflow.domain.model.AppData;

/**
 * 账本快照的 JSON 协议端口。
 */
public interface JsonCodec {
    String serialize(AppData data);

    AppData deserialize(String json);
}