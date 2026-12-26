package com.warehouse.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.io.*;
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

    public static final int CURRENT_VERSION = 3;

    public static final String DEFAULT_CHANGE_DATE = "Не изменялась";
    public static final String DEFAULT_NOTE = "Без заметки";

    private final int article;
    private final String name;
    private final int quantity;
    private final int cell;
    private final String arrivalDate;
    private final String changeDate;
    private final String note;

    // Основной конструктор (v3)
    protected Batch(int article, String name, int quantity, int cell, String arrivalDate,
                    String changeDate, String note) {
        this.article = article;
        this.name = name == null ? "" : name;
        this.quantity = quantity;
        this.cell = cell;
        this.arrivalDate = arrivalDate == null ? "" : arrivalDate;
        this.changeDate = (changeDate == null || changeDate.isBlank()) ? DEFAULT_CHANGE_DATE : changeDate;
        this.note = (note == null || note.isBlank()) ? DEFAULT_NOTE : note;
    }

    // Конструктор для данных версии v2 (поля note нет)
    protected Batch(int article, String name, int quantity, int cell, String arrivalDate, String changeDate) {
        this(article, name, quantity, cell, arrivalDate, changeDate, DEFAULT_NOTE);
    }

    // Конструктор для данных версии v1 (поля changeDate нет)
    protected Batch(int article, String name, int quantity, int cell, String arrivalDate) {
        this(article, name, quantity, cell, arrivalDate, DEFAULT_CHANGE_DATE);
    }

    public List<String> validateFields() {
        List<String> errors = new ArrayList<>();
        if (article <= 0) errors.add("Артикул должен быть > 0");
        if (name.isBlank()) errors.add("Название не может быть пустым");
        if (quantity < 0) errors.add("Количество не может быть отрицательным");
        if (cell <= 0) errors.add("Ячейка должна быть > 0");
        try {
            java.time.LocalDate.parse(arrivalDate, java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT));
        } catch (java.time.format.DateTimeParseException ex) {
            errors.add("Нужна существующая дата завоза в формате ДД.ММ.ГГГГ");
        }
        return errors;
    }

    public int getArticle() { return article; }
    public String getName() { return name; }
    public int getQuantity() { return quantity; }
    public int getCell() { return cell; }
    public String getArrivalDate() { return arrivalDate; }
    public String getChangeDate() { return changeDate; }
    public String getNote() { return note; }

    @Override
    public String toString() {
        return "Партия{артикул=%d, название='%s', количество=%d, ячейка=%d, дата='%s', изменено='%s', заметка='%s'}"
                .formatted(article, name, quantity, cell, arrivalDate, changeDate, note);
    }

    // ---------- бинарная сериализация с версией ----------

    // Поля, которые попадают в бинарный поток. schemaVersion - заголовок версии
    @Serial
    private static final ObjectStreamField[] serialPersistentFields = {
            new ObjectStreamField("schemaVersion", int.class),
            new ObjectStreamField("article", int.class),
            new ObjectStreamField("name", String.class),
            new ObjectStreamField("quantity", int.class),
            new ObjectStreamField("cell", int.class),
            new ObjectStreamField("arrivalDate", String.class),
            new ObjectStreamField("changeDate", String.class),
            new ObjectStreamField("note", String.class)
    };

    // Версия, в которую сейчас сохраняем. Её выставляет BinaryBatchSerializer
    public static final ThreadLocal<Integer> SERIALIZATION_VERSION =
            ThreadLocal.withInitial(() -> CURRENT_VERSION);

    @Serial
    private void writeObject(ObjectOutputStream out) throws IOException {
        int version = SERIALIZATION_VERSION.get();
        ObjectOutputStream.PutField fields = out.putFields();
        fields.put("schemaVersion", version);                // пишем ту версию, в которую сохраняем
        fields.put("article", article);
        fields.put("name", name);
        fields.put("quantity", quantity);
        fields.put("cell", cell);
        fields.put("arrivalDate", arrivalDate);
        if (version >= 2) {                                  // поле v2 пишем только для v2 и выше
            fields.put("changeDate", changeDate);
        }
        if (version >= 3) {                                  // поле v3 пишем только для v3
            fields.put("note", note);
        }
        out.writeFields();
    }

    @Serial
    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        ObjectInputStream.GetField fields = in.readFields();
        // В старом файле (v1) поля schemaVersion не было: get вернёт значение по умолчанию 1
        int version = fields.get("schemaVersion", 1);
        if (version < 1 || version > CURRENT_VERSION) {
            throw new InvalidObjectException("Некорректная версия записи: " + version);
        }
        // Версию «из будущего» отсекает BinaryBatchSerializer по заголовку файла (BinaryEnvelope)

        int readArticle = fields.get("article", 0);
        String readName = (String) fields.get("name", "");
        int readQuantity = fields.get("quantity", 0);
        int readCell = fields.get("cell", 0);
        String readArrivalDate = (String) fields.get("arrivalDate", "");

        String readChangeDate = DEFAULT_CHANGE_DATE;         // миграция v1 -> v2: значение по умолчанию
        if (version >= 2) {
            String raw = (String) fields.get("changeDate", DEFAULT_CHANGE_DATE);
            if (raw != null && !raw.isBlank()) {
                readChangeDate = raw;
            }
        }

        String readNote = DEFAULT_NOTE;                      // миграция v2 -> v3: значение по умолчанию
        if (version >= 3) {
            String raw = (String) fields.get("note", DEFAULT_NOTE);
            if (raw != null && !raw.isBlank()) {
                readNote = raw;
            }
        }

        // Поля final, поэтому заполняем их через рефлексию
        setFinalField("article", readArticle);
        setFinalField("name", readName == null ? "" : readName);
        setFinalField("quantity", readQuantity);
        setFinalField("cell", readCell);
        setFinalField("arrivalDate", readArrivalDate == null ? "" : readArrivalDate);
        setFinalField("changeDate", readChangeDate);
        setFinalField("note", readNote);
    }

    private void setFinalField(String fieldName, Object value) throws IOException {
        try {
            var field = Batch.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(this, value);
        } catch (ReflectiveOperationException e) {
            throw new IOException("Ошибка десериализации поля " + fieldName, e);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        if (!(o instanceof Batch other)) return false;
        return article == other.article
                && quantity == other.quantity
                && cell == other.cell
                && Objects.equals(name, other.name)
                && Objects.equals(arrivalDate, other.arrivalDate)
                && Objects.equals(changeDate, other.changeDate)
                && Objects.equals(note, other.note);
    }

    @Override
    public int hashCode() {
        return Objects.hash(article, name, quantity, cell, arrivalDate, changeDate, note);
    }
}
