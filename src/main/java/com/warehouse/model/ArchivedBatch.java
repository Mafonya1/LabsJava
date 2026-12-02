package com.warehouse.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.io.Serial;

public class ArchivedBatch extends Batch {

    // Зафиксирован явно (значение как у этого класса в лабе 3), чтобы старые .bin оставались читаемыми
    @Serial
    private static final long serialVersionUID = 7314683475770400076L;

    /** Основной конструктор (v2), он же для Jackson: ровно один @JsonCreator на класс. */
    @JsonCreator
    public ArchivedBatch(@JsonProperty("article") int article,
                         @JsonProperty("name") String name,
                         @JsonProperty("quantity") int quantity,
                         @JsonProperty("cell") int cell,
                         @JsonProperty("arrivalDate") String arrivalDate,
                         @JsonProperty("changeDate") String changeDate) {
        super(article, name, quantity, cell, arrivalDate, changeDate);
    }

    /** Для данных без даты изменения (v1). */
    public ArchivedBatch(int article, String name, int quantity, int cell, String arrivalDate) {
        this(article, name, quantity, cell, arrivalDate, null);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ArchivedBatch other)) return false;
        return super.equals(other);
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }
}
