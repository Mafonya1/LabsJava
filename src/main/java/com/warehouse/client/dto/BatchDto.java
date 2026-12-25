package com.warehouse.client.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.warehouse.model.ArchivedBatch;
import com.warehouse.model.Batch;
import com.warehouse.model.ImportedBatch;

/** Сетевое представление партии. Не содержит бизнес-логики и отделено от GUI. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BatchDto(String type, int article, String name, int quantity, int cell,
                       String arrivalDate, String changeDate, String note,
                       String country, String customsCode) {
    public BatchDto {
        if (!"imported".equals(type) && !"archived".equals(type))
            throw new IllegalArgumentException("Неизвестный тип партии");
    }

    public static BatchDto from(Batch b) {
        if (b instanceof ImportedBatch x)
            return new BatchDto("imported", b.getArticle(), b.getName(), b.getQuantity(), b.getCell(),
                    b.getArrivalDate(), b.getChangeDate(), b.getNote(), x.getCountry(), x.getCustomsCode());
        return new BatchDto("archived", b.getArticle(), b.getName(), b.getQuantity(), b.getCell(),
                b.getArrivalDate(), b.getChangeDate(), b.getNote(), null, null);
    }
    public Batch toModel() {
        if ("imported".equalsIgnoreCase(type))
            return new ImportedBatch(article, name, quantity, cell, arrivalDate, changeDate, note,
                    country == null ? "" : country, customsCode == null ? "" : customsCode);
        return new ArchivedBatch(article, name, quantity, cell, arrivalDate, changeDate, note);
    }
}
