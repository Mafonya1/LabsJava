package com.warehouse.ui.task;

import com.warehouse.model.Batch;
import com.warehouse.model.ImportedBatch;
import com.warehouse.client.dto.BatchDto;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Генерация нужного числа партий в фоновом потоке */
public class GenerateTask  {

    private static final String[] NAMES = {"Болт", "Гайка", "Шайба", "Кабель", "Подшипник", "Фильтр"};
    private static final String[] COUNTRIES = {"Китай", "Германия", "Турция", "Индия", "Япония"};

    private final int count;

    private final java.util.Set<Integer> used = new java.util.HashSet<>();

    public GenerateTask(int count, List<Batch> existing) {
        for (Batch batch : existing) used.add(batch.getArticle());
        this.count = count;
    }

    public List<BatchDto> callForClient() {
        Random random = new Random();
        List<Batch> result = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new java.util.concurrent.CancellationException();                 // пользователь нажал "Отмена"
            }
            int article;
            do { article = 100000 + random.nextInt(100000000); } while (!used.add(article));
            String name = NAMES[random.nextInt(NAMES.length)] + "-" + (article % 1000);
            int quantity = random.nextInt(1000);
            int cell = 1 + random.nextInt(500);
            String date = String.format("%02d.%02d.2026", 1 + random.nextInt(28), 1 + random.nextInt(12));
            String country = COUNTRIES[random.nextInt(COUNTRIES.length)];
            String customsCode = String.format("%04d.%02d", 1000 + random.nextInt(9000), random.nextInt(100));

            result.add(new ImportedBatch(article, name, quantity, cell, date, country, customsCode));
        }
        return result.stream().map(BatchDto::from).toList();
    }
}
