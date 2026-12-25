# Лабораторная работа 5 — Spring Boot REST API

## Запуск

Запускайте JavaFX-приложение стандартно через Maven JavaFX plugin:

```bash
mvn javafx:run
```

При запуске JavaFX в том же процессе поднимается Spring Boot сервер на `http://localhost:8082`. GUI вызывает общий singleton `BatchService` напрямую, REST-контроллер использует тот же сервис. Изменения сервиса публикуют событие и автоматически обновляют GUI.

## REST endpoints

- `GET /api/batches` — все партии; необязательные фильтры `article`, `name` (contains), `quantity`, `cell`, `type=imported|archived`.
- `GET /api/batches/{article}` — получение партии.
- `POST /api/batches` — добавление JSON партии (для полиморфной модели указывать `type: imported`, архивные партии загружаются из файла); ответ `201 Created`, `Location`.
- `PUT /api/batches/{article}` — обновление существующей Editable партии.
- `DELETE /api/batches/{article}` — удаление, ответ `204`.
- `GET /api/store/statistics` — размер/ёмкость, количество проб, накопленные статистические значения, путь последней операции и флаг рехеша.
- `POST /api/export?format=json|bin` — скачивание сериализованного файла.
- `POST /api/import` — multipart upload с параметром `file`, атомарная замена хранилища после проверки данных.

Ошибки API возвращаются в формате ProblemDetail (RFC 9457). Для ручной проверки GET можно открыть URL в браузере; POST/PUT/DELETE и загрузку файла удобно проверить curl/Postman.

## Примеры

```bash
curl http://localhost:8082/api/batches
curl 'http://localhost:8082/api/batches?type=imported&name=чай'
curl http://localhost:8082/api/store/statistics

curl -i -X POST http://localhost:8082/api/batches \
  -H 'Content-Type: application/json' \
  -d '{"type":"imported","article":123,"name":"Чай","quantity":10,"cell":2,"arrivalDate":"13.12.2026","changeDate":"Не изменялась","note":"Без заметки","country":"Китай","customsCode":"0902"}'

curl -X POST 'http://localhost:8082/api/export?format=json' -o batches.json
curl -X POST http://localhost:8082/api/import -F 'file=@batches.json'
```

## Перед демонстрацией

JDK 21 или 25 и Maven 3.9. Откройте pom.xml в IDEA. Рабочая папка — каталог pom.xml.
Запуск в Windows через run-lab5.cmd.
Оба сервера используют порт 8082. Остановите ЛР5 перед ЛР6. Данные в памяти. Экспортируйте их до остановки.
В demo.http запросы выполняются по очереди. errors.csv оставлен для проверки ошибок на пустом складе.
Фильтры GET /api/batches можно сочетать: article, name, quantity, cell, type, country, customsCode, arrivalDate, changeDate, note.
Версию экспорта задаёт version=1, 2 или 3. Импорт заменяет весь склад.
Swagger UI вынесен в необязательный профиль Maven swagger. Для основной работы он не нужен.
Запуск тестов с JavaFX на рабочем столе: mvn "-Dfx=true" test. Без этого параметра пропускается тест FXML.
