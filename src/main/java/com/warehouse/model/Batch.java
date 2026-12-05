package com.warehouse.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ImportedBatch.class, name = "imported"),
        @JsonSubTypes.Type(value = ArchivedBatch.class, name = "archived")
})

public abstract class Batch implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final int article;
    private final String name;
    private final int quantity;
    private final int cell;
    private final String arrivalDate;

    protected Batch(int article, String name, int quantity, int cell, String arrivalDate) {
        this.article = article;
        this.name = name == null ? "" : name;
        this.quantity = quantity;
        this.cell = cell;
        this.arrivalDate = arrivalDate == null ? "" : arrivalDate;
    }

    public int getArticle() { return article; }
    public String getName() { return name; }
    public int getQuantity() { return quantity; }
    public int getCell() { return cell; }
    public String getArrivalDate() { return arrivalDate; }

    public List<String> validateFields() {
        List<String> errors = new ArrayList<>();
        if (article <= 0) errors.add("Артикул должен быть > 0");
        if (name.isBlank()) errors.add("Название не может быть пустым");
        if (quantity < 0) errors.add("Количество не может быть отрицательным");
        if (cell <= 0) errors.add("Ячейка должна быть > 0");
        if (arrivalDate.isBlank()) errors.add("Дата завоза обязательна");
        return errors;
    }

    @Override
    public String toString() {
        return "Партия{артикул=%d, название='%s', количество=%d, ячейка=%d, дата='%s'}"
                .formatted(article, name, quantity, cell, arrivalDate);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Batch other)) return false;
        return article == other.article
                && quantity == other.quantity
                && cell == other.cell
                && Objects.equals(name, other.name)
                && Objects.equals(arrivalDate, other.arrivalDate);
    }

    @Override
    public int hashCode() {
        return Objects.hash(article, name, quantity, cell, arrivalDate);
    }

}