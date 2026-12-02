package com.warehouse.io.serialization;

import java.io.IOException;

/**
 * Ошибка чтения файла с кодом причины. Наследник IOException, поэтому весь существующий код,
 * который ловит IOException или показывает сообщение задачи, продолжает работать.
 */
public class MigrationException extends IOException {

    public enum Code {
        VERSION_TOO_NEW,   // файл создан более новой версией программы
        BROKEN_FILE,       // файл повреждён, пуст или не нашего формата
        BAD_FIELD          // в записи неверное значение поля
    }

    private final Code code;

    public MigrationException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public MigrationException(Code code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public Code getCode() {
        return code;
    }
}
