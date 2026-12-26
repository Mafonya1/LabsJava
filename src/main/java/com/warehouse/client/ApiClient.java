package com.warehouse.client;

import com.warehouse.client.dto.BatchDto;
import com.warehouse.dto.StoreSnapshotDto;
import java.io.IOException;
import java.util.List;
import java.util.Optional;

/** Контракт взаимодействия GUI с сервером. */
public interface ApiClient {
    Runnable subscribe(Runnable refresh, Runnable offline);
    List<BatchDto> findAll() throws IOException, InterruptedException;
    Optional<BatchDto> findByArticle(int article) throws IOException, InterruptedException;
    BatchDto create(BatchDto dto) throws IOException, InterruptedException;
    BatchDto update(int article, BatchDto dto) throws IOException, InterruptedException;
    void delete(int article) throws IOException, InterruptedException;
    void addAll(List<BatchDto> batches) throws IOException, InterruptedException;
    byte[] export(String format, int version) throws IOException, InterruptedException;
    List<BatchDto> importFile(byte[] bytes, String filename) throws IOException, InterruptedException;
    StoreSnapshotDto snapshot() throws IOException, InterruptedException;
}
