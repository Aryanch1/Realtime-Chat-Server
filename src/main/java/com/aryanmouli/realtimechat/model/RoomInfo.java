package com.aryanmouli.realtimechat.model;

import java.util.List;

/**
 * Snapshot of a room for the REST API.
 *
 * @param name          room name
 * @param memberCount   number of sessions currently in the room
 * @param members       display names currently present (sorted)
 * @param historySize   number of messages currently kept in history
 */
public record RoomInfo(String name, int memberCount, List<String> members, int historySize) {
}
