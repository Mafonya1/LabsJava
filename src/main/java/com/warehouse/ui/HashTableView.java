package com.warehouse.ui;

import com.warehouse.structure.HashTable;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

public class HashTableView extends Canvas {

    private static final int COLUMNS = 8;           // ячеек в строке
    private static final int MAX_CELLS = 128;       // больше ячеек не рисуем
    private static final double CELL_WIDTH = 64;
    private static final double CELL_HEIGHT = 30;
    private static final double TOP = 100;          // сверху место под текст

    public HashTableView() {
        super(COLUMNS * CELL_WIDTH + 16, TOP + (MAX_CELLS / COLUMNS) * CELL_HEIGHT + 8);
    }

    public void draw(HashTable<?, ?> table, String operation) {
        GraphicsContext g = getGraphicsContext2D();
        g.setFill(Color.WHITE);
        g.fillRect(0, 0, getWidth(), getHeight());

        int[] path = table.getLastPath();
        int cells = Math.min(table.getCapacity(), MAX_CELLS);

        // какие из рисуемых ячеек вошли в путь проб
        boolean[] visited = new boolean[MAX_CELLS];
        for (int i = 0; i < path.length; i++) {
            if (path[i] < MAX_CELLS) {
                visited[path[i]] = true;
            }
        }

        // текст сверху
        double average = 0;
        if (table.getOperationCount() > 0) {
            average = (double) table.getTotalProbes() / table.getOperationCount();
        }
        String pathText = "";
        for (int i = 0; i < path.length && i < 10; i++) {
            pathText = pathText + path[i] + " ";
        }
        if (path.length > 10) {
            pathText = pathText + "... (всего " + path.length + ")";
        }

        g.setFill(Color.BLACK);
        g.setFont(Font.font(12));
        g.fillText("Операция: " + operation, 8, 18);
        g.fillText("Ёмкость: " + table.getCapacity() + "   Элементов: " + table.size()
                + "   Удалённых: " + table.getDeletedCount(), 8, 36);
        g.fillText("Проб в операции: " + path.length + "   Среднее: " + String.format("%.2f", average), 8, 54);
        String rehashText = "";
        if (table.wasLastRehashed()) {
            rehashText = "   [был рехеш]";
        }
        g.fillText("Путь: " + pathText + rehashText, 8, 72);
        if (table.getCapacity() > MAX_CELLS) {
            g.fillText("Показаны первые " + MAX_CELLS + " ячеек из " + table.getCapacity(), 8, 90);
        } else {
            g.fillText("Голубой - занято, серый - удалено, жёлтый - путь, зелёный - итог", 8, 90);
        }

        // ячейки
        for (int i = 0; i < cells; i++) {
            double x = 8 + (i % COLUMNS) * CELL_WIDTH;
            double y = TOP + (i / COLUMNS) * CELL_HEIGHT;

            Color color = Color.WHITE;
            if (table.getSlotState(i) == HashTable.SlotState.OCCUPIED) {
                color = Color.LIGHTSKYBLUE;
            }
            if (table.getSlotState(i) == HashTable.SlotState.DELETED) {
                color = Color.LIGHTGRAY;
            }
            if (visited[i]) {
                color = Color.GOLD;
            }
            if (i == table.getLastResultIndex()) {
                color = Color.LIMEGREEN;
            }

            g.setFill(color);
            g.fillRect(x, y, CELL_WIDTH, CELL_HEIGHT);
            g.setStroke(Color.BLACK);
            g.strokeRect(x, y, CELL_WIDTH, CELL_HEIGHT);

            g.setFill(Color.DIMGRAY);
            g.setFont(Font.font(9));
            g.fillText(String.valueOf(i), x + 3, y + 10);          // номер ячейки

            g.setFill(Color.BLACK);
            g.setFont(Font.font(11));
            if (table.getSlotState(i) == HashTable.SlotState.OCCUPIED) {
                g.fillText(String.valueOf(table.getKeyAt(i)), x + 4, y + CELL_HEIGHT - 6);
            }
            if (table.getSlotState(i) == HashTable.SlotState.DELETED) {
                g.fillText("удалено", x + 4, y + CELL_HEIGHT - 6);
            }
        }
    }

    /** Рисует полученный по REST снимок. Клиент ничего не изменяет в этой структуре. */
    public void draw(com.warehouse.dto.StoreSnapshotDto snapshot, String operation) {
        GraphicsContext g = getGraphicsContext2D();
        g.setFill(Color.WHITE);
        g.fillRect(0, 0, getWidth(), getHeight());
        int[] path = snapshot.lastPath() == null ? new int[0] : snapshot.lastPath();
        int cells = Math.min(snapshot.capacity(), MAX_CELLS);
        boolean[] visited = new boolean[MAX_CELLS];
        for (int p : path) if (p >= 0 && p < MAX_CELLS) visited[p] = true;
        double average = snapshot.operationCount() == 0 ? 0
                : (double) snapshot.totalProbes() / snapshot.operationCount();
        StringBuilder pathText = new StringBuilder();
        for (int i = 0; i < Math.min(path.length, 10); i++) pathText.append(path[i]).append(' ');
        if (path.length > 10) pathText.append("... (всего ").append(path.length).append(')');
        g.setFill(Color.BLACK); g.setFont(Font.font(12));
        g.fillText("Операция: " + operation, 8, 18);
        g.fillText("Ёмкость: " + snapshot.capacity() + "   Элементов: " + snapshot.size()
                + "   Удалённых: " + snapshot.deletedCount(), 8, 36);
        g.fillText("Проб в операции: " + path.length + "   Среднее: " + String.format("%.2f", average), 8, 54);
        g.fillText("Путь: " + pathText + (snapshot.lastRehashed() ? "   [был рехеш]" : ""), 8, 72);
        g.fillText("Снимок структуры, полученный с сервера (только визуализация)", 8, 90);
        com.warehouse.dto.StoreSnapshotDto.SlotDto[] byIndex =
                new com.warehouse.dto.StoreSnapshotDto.SlotDto[snapshot.capacity()];
        for (var slot : snapshot.slots()) if (slot.index() >= 0 && slot.index() < byIndex.length) byIndex[slot.index()] = slot;
        for (int i = 0; i < cells; i++) {
            double x = 8 + (i % COLUMNS) * CELL_WIDTH;
            double y = TOP + (i / COLUMNS) * CELL_HEIGHT;
            var slot = byIndex[i];
            String state = slot == null ? "FREE" : slot.state();
            Color color = "OCCUPIED".equals(state) ? Color.LIGHTSKYBLUE
                    : "DELETED".equals(state) ? Color.LIGHTGRAY : Color.WHITE;
            if (visited[i]) color = Color.GOLD;
            if (i == snapshot.lastResultIndex()) color = Color.LIMEGREEN;
            g.setFill(color); g.fillRect(x, y, CELL_WIDTH, CELL_HEIGHT);
            g.setStroke(Color.BLACK); g.strokeRect(x, y, CELL_WIDTH, CELL_HEIGHT);
            g.setFill(Color.DIMGRAY); g.setFont(Font.font(9)); g.fillText(String.valueOf(i), x + 3, y + 10);
            g.setFill(Color.BLACK); g.setFont(Font.font(11));
            if ("OCCUPIED".equals(state) && slot != null) g.fillText(String.valueOf(slot.key()), x + 4, y + CELL_HEIGHT - 6);
            if ("DELETED".equals(state)) g.fillText("удалено", x + 4, y + CELL_HEIGHT - 6);
        }
    }

}
