package com.warehouse.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.io.Serial;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class ImportedBatch extends Batch implements Editable {

    // Номер зафиксирован явно, чтобы любая правка класса не делала старые .bin нечитаемыми.
    // Значение совпадает с тем, которое Java вычислила для этого класса в лабе 3 (так читаются и файлы лабы 3).
    @Serial
    private static final long serialVersionUID = -4542845139714675796L;

    private final String country;
    private final String customsCode;

    /** Основной конструктор (v3). Только он помечен для Jackson: у класса должен быть ОДИН такой конструктор. */
    @JsonCreator
    public ImportedBatch(@JsonProperty("article") int article,
                         @JsonProperty("name") String name,
                         @JsonProperty("quantity") int quantity,
                         @JsonProperty("cell") int cell,
                         @JsonProperty("arrivalDate") String arrivalDate,
                         @JsonProperty("changeDate") String changeDate,
                         @JsonProperty("note") String note,
                         @JsonProperty("country") String country,
                         @JsonProperty("customsCode") String customsCode) {
        super(article, name, quantity, cell, arrivalDate, changeDate, note);
        this.country = country == null ? "" : country;
        this.customsCode = customsCode == null ? "" : customsCode;
    }

    /** Для данных без заметки (v2): note получит значение по умолчанию. */
    public ImportedBatch(int article, String name, int quantity, int cell,
                         String arrivalDate, String changeDate, String country, String customsCode) {
        this(article, name, quantity, cell, arrivalDate, changeDate, null, country, customsCode);
    }

    /** Для данных без даты изменения (v1): changeDate получит значение по умолчанию. */
    public ImportedBatch(int article, String name, int quantity, int cell,
                         String arrivalDate, String country, String customsCode) {
        this(article, name, quantity, cell, arrivalDate, null, null, country, customsCode);
    }

    public String getCountry() { return country; }
    public String getCustomsCode() { return customsCode; }

    /** Партии неизменяемы, поэтому «изменить дату» значит создать копию с новой датой. */
    public ImportedBatch withChangeDate(String newChangeDate) {
        return new ImportedBatch(getArticle(), getName(), getQuantity(), getCell(),
                getArrivalDate(), newChangeDate, getNote(), country, customsCode);
    }

    @Override
    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (getArticle() <= 0) errors.add("Артикул должен быть > 0");
        if (getName().isBlank()) errors.add("Название не может быть пустым");
        if (getQuantity() < 0) errors.add("Количество не может быть отрицательным");
        if (getCell() <= 0) errors.add("Ячейка должна быть > 0");
        if (getArrivalDate().isBlank()) errors.add("Дата завоза обязательна");
        if (country.isBlank()) errors.add("Страна обязательна");
        if (customsCode.isBlank()) errors.add("Таможенный код обязателен");
        return errors;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ImportedBatch other)) return false;
        if (!super.equals(o)) return false;
        return Objects.equals(country, other.country)
                && Objects.equals(customsCode, other.customsCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), country, customsCode);
    }
}
