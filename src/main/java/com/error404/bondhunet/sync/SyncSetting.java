package com.error404.bondhunet.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One admin setting (e.g. the login mode or the campus code), as it travels between laptops.
 * The newest change wins, the same way as for channels.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SyncSetting(String key, String value, String updatedByName, long updatedAt,
                          String originNodeId, long lamport) {
}
