package com.warehouse.dto;

import java.util.List;

/** Снимок для визуализации. Не является клиентским хранилищем. */
public record StoreSnapshotDto(int capacity, int size, int deletedCount,
                               long totalProbes, long operationCount,
                               int lastResultIndex, int[] lastPath, boolean lastRehashed,
                               List<SlotDto> slots) {
    public record SlotDto(int index, String state, Integer key) { }
}
