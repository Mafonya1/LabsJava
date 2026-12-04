package com.warehouse.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.io.Serial;
import java.util.List;

public class ArchivedBatch extends Batch {

    // Зафиксирован явно (значение как у этого класса в лабе 3), чтобы старые .bin оставались читаемыми
    @Serial
    private static final long serialVersionUID = 1L;

    /** Основной конструктор (v3), он же для Jackson: ровно один @JsonCreator на класс. */
    @JsonCreator
    public ArchivedBatch(@JsonProperty("article") int article,
                         @JsonProperty("name") String name,
                         @JsonProperty("quantity") int quantity,
                         @JsonProperty("cell") int cell,
                         @JsonProperty("arrivalDate") String arrivalDate,
                         @JsonProperty("changeDate") String changeDate,
                         @JsonProperty("note") String note) {
        super(article, name, quantity, cell, arrivalDate, changeDate, note);
    }

    /** Для данных без заметки (v2): note получит значение по умолчанию. */
    public ArchivedBatch(int article, String name, int quantity, int cell, String arrivalDate, String changeDate) {
        this(article, name, quantity, cell, arrivalDate, changeDate, null);
    }

    /** Для данных без даты изменения (v1). */
    public ArchivedBatch(int article, String name, int quantity, int cell, String arrivalDate) {
        this(article, name, quantity, cell, arrivalDate, null, null);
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

    public List<String> validate() {
        return validateFields();
    }
}
