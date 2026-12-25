package com.warehouse.structure;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class HashTable<K, V> implements Serializable {
    private static final long serialVersionUID = 1L;

    public enum SlotState { FREE, OCCUPIED, DELETED }

    private static final int START_CAPACITY = 16;
    private static final double MAX_LOAD = 0.75;   // если заполнено больше - делаем рехеш

    private Object[] keys;
    private Object[] values;
    private SlotState[] states;
    private int capacity;
    private int size;      // сколько ячеек занято
    private int deleted;   // сколько ячеек DELETED

    // статистика последней операции
    private int[] lastPath = new int[0];   // номера осмотренных ячеек по порядку
    private int lastPathLength;            // сколько ячеек осмотрели (= число проб)
    private int lastResultIndex = -1;      // итоговая ячейка (-1 - ничего не нашли)
    private boolean lastRehashed;          // был ли рехеш в этой операции

    // статистика за всё время
    private long totalProbes;
    private long operationCount;

    @java.io.Serial
    private void readObject(java.io.ObjectInputStream input)
            throws java.io.IOException, ClassNotFoundException {
        input.defaultReadObject();
        if (capacity < START_CAPACITY || Integer.bitCount(capacity) != 1 ||
                keys == null || values == null || states == null || lastPath == null ||
                keys.length != capacity || values.length != capacity || states.length != capacity ||
                lastPath.length != capacity || lastPathLength < 0 || lastPathLength > capacity ||
                lastResultIndex < -1 || lastResultIndex >= capacity || keys == values)
            throw new java.io.InvalidObjectException("Некорректная структура таблицы");
        int occupied = 0, removed = 0;
        for (int i = 0; i < capacity; i++) {
            if (states[i] == null || (states[i] == SlotState.OCCUPIED) != (keys[i] != null))
                throw new java.io.InvalidObjectException("Некорректная ячейка");
            if (states[i] == SlotState.OCCUPIED) occupied++;
            if (states[i] == SlotState.DELETED) removed++;
        }
        if (occupied != size || removed != deleted || occupied + removed > MAX_LOAD * capacity)
            throw new java.io.InvalidObjectException("Некорректные счётчики таблицы");
        for (int i = 0; i < lastPathLength; i++)
            if (lastPath[i] < 0 || lastPath[i] >= capacity)
                throw new java.io.InvalidObjectException("Некорректный путь проб");
    }

    public HashTable() {
        allocate(START_CAPACITY);
    }

    // ---------- операции ----------

    /** Вставка. Если такой ключ уже есть - значение заменяется. */
    public synchronized void put(K key, V value) {
        checkKey(key);

        int index = find(key);
        if (index >= 0) {                               // ключ уже есть
            values[index] = value;
            finishOperation(index, false);
            return;
        }

        boolean rehashed = false;
        if (size + deleted + 1 > MAX_LOAD * capacity) { // таблица слишком заполнена
            rehash();
            rehashed = true;
            find(key);                                  // ищем заново: в новой таблице другие номера ячеек
        }

        int slot = freeSlotFor(key);
        if (states[slot] == SlotState.DELETED) {
            deleted--;
        }
        keys[slot] = key;
        values[slot] = value;
        states[slot] = SlotState.OCCUPIED;
        size++;
        finishOperation(slot, rehashed);
    }

    /** Поиск. Возвращает значение или null, если такого ключа нет. */
    @SuppressWarnings("unchecked")
    public synchronized V get(K key) {
        checkKey(key);
        int index = find(key);
        finishOperation(index, false);
        if (index >= 0) {
            return (V) values[index];
        }
        return null;
    }

    /** Удаление. Ячейка помечается DELETED. */
    public synchronized void remove(K key) {
        checkKey(key);
        int index = find(key);
        if (index >= 0) {
            keys[index] = null;
            values[index] = null;
            states[index] = SlotState.DELETED;
            size--;
            deleted++;
        }
        finishOperation(index, false);
    }

    /** Ищет ключ. Возвращает номер ячейки или -1. Записывает путь проб. */
    private int find(Object key) {
        lastPathLength = 0;
        int i = indexFor(key);
        for (int step = 0; step < capacity; step++) {
            lastPath[lastPathLength] = i;
            lastPathLength++;
            if (states[i] == SlotState.FREE) {
                return -1;
            }
            if (states[i] == SlotState.OCCUPIED && keys[i].equals(key)) {
                return i;
            }
            i = (i + 1) % capacity;
        }
        return -1;
    }

    /** Первая не занятая ячейка (FREE или DELETED). */
    private int freeSlotFor(Object key) {
        int i = indexFor(key);
        while (states[i] == SlotState.OCCUPIED) {
            i = (i + 1) % capacity;
        }
        return i;
    }

    private int indexFor(Object key) {
        return Math.abs(key.hashCode() % capacity);
    }

    /** Таблица становится вдвое больше, все элементы вставляются заново. */
    private void rehash() {
        Object[] oldKeys = keys;
        Object[] oldValues = values;
        SlotState[] oldStates = states;
        int oldCapacity = capacity;

        allocate(capacity * 2);
        deleted = 0;
        for (int i = 0; i < oldCapacity; i++) {
            if (oldStates[i] == SlotState.OCCUPIED) {
                int slot = freeSlotFor(oldKeys[i]);
                keys[slot] = oldKeys[i];
                values[slot] = oldValues[i];
                states[slot] = SlotState.OCCUPIED;
            }
        }
    }

    private void allocate(int newCapacity) {
        capacity = newCapacity;
        keys = new Object[newCapacity];
        values = new Object[newCapacity];
        states = new SlotState[newCapacity];
        for (int i = 0; i < newCapacity; i++) {
            states[i] = SlotState.FREE;
        }
        lastPath = new int[newCapacity];
    }

    private void finishOperation(int resultIndex, boolean rehashed) {
        lastResultIndex = resultIndex;
        lastRehashed = rehashed;
        totalProbes = totalProbes + lastPathLength;
        operationCount++;
    }

    private void checkKey(Object key) {
        if (key == null) {
            throw new IllegalArgumentException("Ключ не может быть null");
        }
    }

    @SuppressWarnings("unchecked")
    public synchronized List<V> values() {
        List<V> result = new ArrayList<>(size);
        for (int i = 0; i < values.length; i++) {
            if (values[i] != null && states[i] == SlotState.OCCUPIED) {
                result.add((V) values[i]);
            }
        }
        return result;
    }

    @Override
    public synchronized boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof HashTable<?, ?> other)) return false;
        if (this.size != other.size) return false;

        List<V> mine = values();
        List<?> theirs = other.values();
        return new java.util.HashSet<>(mine).equals(new java.util.HashSet<>(theirs));
    }

    @Override
    public synchronized int hashCode() {
        return new java.util.HashSet<>(values()).hashCode();
    }

    public synchronized int size() { return size; }
    public synchronized int getCapacity() { return capacity; }
    public synchronized int getDeletedCount() { return deleted; }
    public synchronized SlotState getSlotState(int index) { return states[index]; }

    @SuppressWarnings("unchecked")
    public synchronized K getKeyAt(int index) { return (K) keys[index]; }

    @SuppressWarnings("unchecked")
    public synchronized V getValueAt(int index) { return (V) values[index]; }

    public synchronized int getLastResultIndex() { return lastResultIndex; }
    public synchronized boolean wasLastRehashed() { return lastRehashed; }
    public synchronized  long getTotalProbes() { return totalProbes; }
    public synchronized long getOperationCount() { return operationCount; }

    /** Номера ячеек */
    public synchronized int[] getLastPath() {
        int[] copy = new int[lastPathLength];
        for (int i = 0; i < lastPathLength; i++) {
            copy[i] = lastPath[i];
        }
        return copy;
    }
}
