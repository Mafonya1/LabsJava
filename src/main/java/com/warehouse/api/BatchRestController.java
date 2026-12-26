
package com.warehouse.api;

import com.warehouse.io.serialization.LoadedTable;
import com.warehouse.io.serialization.Serializer;
import com.warehouse.io.serialization.Serializers;
import com.warehouse.model.ArchivedBatch;
import com.warehouse.model.Batch;
import com.warehouse.model.Editable;
import com.warehouse.model.ImportedBatch;
import com.warehouse.service.BatchService;
import com.warehouse.dto.StoreSnapshotDto;
import com.warehouse.structure.HashTable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api")
public class BatchRestController {

    private final BatchService service;

    public BatchRestController(BatchService service) {
        this.service = service;
    }

    @GetMapping("/batches")
    public List<Batch> all(
            @RequestParam(value = "article", required = false) Integer article,
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "quantity", required = false) Integer quantity,
            @RequestParam(value = "cell", required = false) Integer cell,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "arrivalDate", required = false) String arrival,
            @RequestParam(value = "changeDate", required = false) String changed,
            @RequestParam(value = "note", required = false) String note,
            @RequestParam(value = "country", required = false) String country,
            @RequestParam(value = "customsCode", required = false) String code) {

        return service.findAll().stream()
                .filter(b -> article == null || b.getArticle() == article)
                .filter(b -> name == null ||
                        b.getName().toLowerCase(Locale.ROOT)
                                .contains(name.toLowerCase(Locale.ROOT)))
                .filter(b -> quantity == null || b.getQuantity() == quantity)
                .filter(b -> cell == null || b.getCell() == cell)
                .filter(b -> arrival == null || arrival.equals(b.getArrivalDate()))
                .filter(b -> changed == null || changed.equals(b.getChangeDate()))
                .filter(b -> note == null || b.getNote().contains(note))
                .filter(b -> country == null || b instanceof ImportedBatch x && country.equalsIgnoreCase(x.getCountry()))
                .filter(b -> code == null || b instanceof ImportedBatch x && code.equals(x.getCustomsCode()))
                .filter(b -> type == null || typeMatches(b, type))
                .toList();
    }

    @GetMapping("/batches/{article}")
    public Batch one(@PathVariable("article") int article) {
        Batch batch = service.find(article);

        if (batch == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Партия не найдена: " + article
            );
        }

        return batch;
    }

    @PostMapping("/batches")
    public ResponseEntity<Batch> create(@RequestBody Batch batch) {
        service.add(batch);

        return ResponseEntity
                .created(java.net.URI.create("/api/batches/" + batch.getArticle()))
                .body(batch);
    }

    @PutMapping("/batches/{article}")
    public Batch update(
            @PathVariable("article") int article,
            @RequestBody Batch batch) {

        if (batch.getArticle() != article) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Артикул в пути и теле запроса должен совпадать"
            );
        }

        return service.update(batch);
    }

    @DeleteMapping("/batches/{article}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("article") int article) {
        service.delete(article);
    }

    @PostMapping("/batches/bulk")
    public ResponseEntity<Void> createBulk(@RequestBody List<Batch> batches) {
        service.addAll(batches);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @GetMapping("/store/snapshot")
    public StoreSnapshotDto snapshot() {
        HashTable<Integer, Batch> table = service.getTable();
        synchronized (table) {
            List<StoreSnapshotDto.SlotDto> slots = new java.util.ArrayList<>();
            for (int i = 0; i < table.getCapacity(); i++) {
                HashTable.SlotState state = table.getSlotState(i);
                Integer key = state == HashTable.SlotState.OCCUPIED ? table.getKeyAt(i) : null;
                slots.add(new StoreSnapshotDto.SlotDto(i, state.name(), key));
            }
            return new StoreSnapshotDto(table.getCapacity(), table.size(), table.getDeletedCount(),
                    table.getTotalProbes(), table.getOperationCount(), table.getLastResultIndex(),
                    table.getLastPath(), table.wasLastRehashed(), slots);
        }
    }

    @GetMapping("/store/statistics")
    public HashTableStatisticsDto statistics() {
        HashTable<Integer, Batch> table = service.getTable();

        synchronized (table) {
            return new HashTableStatisticsDto(
                    table.size(),
                    table.getCapacity(),
                    table.getDeletedCount(),
                    table.getTotalProbes(),
                    table.getOperationCount(),
                    table.getLastResultIndex(),
                    table.getLastPath().length,
                    table.getLastPath(),
                    table.wasLastRehashed()
            );
        }
    }

    @PostMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam("format") String format,
            @RequestParam(value = "version", defaultValue = "3") int version) throws IOException {

        String normalized = format.toLowerCase(Locale.ROOT);

        if (!normalized.equals("json") && !normalized.equals("bin")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Поддерживаются только json и bin"
            );
        }

        if (version < 1 || version > Batch.CURRENT_VERSION) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неподдерживаемая версия схемы");
        }
        Path temp = Files.createTempFile("batches-export-", "." + normalized);

        try {
            Serializer serializer = Serializers.forFile(temp);
            serializer.save(service.getTable(), temp, version);

            byte[] data = Files.readAllBytes(temp);

            return ResponseEntity.ok()
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"batches." + normalized + "\""
                    )
                    .contentType(
                            normalized.equals("json")
                                    ? MediaType.APPLICATION_JSON
                                    : MediaType.APPLICATION_OCTET_STREAM
                    )
                    .body(data);

        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @PostMapping(
            value = "/import",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<List<Batch>> importFile(
            @RequestPart("file") MultipartFile file) throws IOException {

        if (file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Файл пуст"
            );
        }

        String original = file.getOriginalFilename() == null
                ? "import.json"
                : file.getOriginalFilename();

        if (!original.toLowerCase(Locale.ROOT).matches(".*[.](json|bin)"))
            throw new IllegalArgumentException("Нужен файл JSON или BIN");
        String suffix = original.toLowerCase(Locale.ROOT).endsWith(".bin")
                ? ".bin"
                : ".json";

        Path temp = Files.createTempFile("batches-import-", suffix);

        try {
            file.transferTo(temp);

            LoadedTable loaded = Serializers.forFile(temp)
                    .loadWithVersion(temp);

            var result = service.setStorageValidated(loaded.table());

            if (result.hasErrors()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Импорт отклонён: " +
                                result.errors().stream()
                                        .map(e -> e.message())
                                        .toList()
                );
            }

            return ResponseEntity.ok(result.loaded());

        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private boolean typeMatches(Batch batch, String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "imported" -> batch instanceof ImportedBatch;
            case "archived" -> batch instanceof ArchivedBatch;
            default -> false;
        };
    }
}
