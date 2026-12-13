package com.warehouse.api;

public record HashTableStatisticsDto(
        int size,
        int capacity,
        int deletedCount,
        long totalProbes,
        long operationCount,
        int lastResultIndex,
        int lastPathLength,
        int[] lastPath,
        boolean lastRehashed) { }
