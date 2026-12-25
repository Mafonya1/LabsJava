package com.warehouse.api;

import com.warehouse.io.serialization.MigrationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(com.warehouse.service.BatchService.Conflict.class)
    public ResponseEntity<ProblemDetail> conflict(IllegalArgumentException ex) {
        return response(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(com.warehouse.service.BatchService.Missing.class)
    public ResponseEntity<ProblemDetail> missing(IllegalArgumentException ex) {
        return response(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> status(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        return response(status, ex.getReason() == null ? status.getReasonPhrase() : ex.getReason());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> invalid(IllegalArgumentException ex) {
        String message = ex.getMessage() == null ? "Некорректный запрос" : ex.getMessage();

        return response(HttpStatus.BAD_REQUEST, message);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ProblemDetail> state(IllegalStateException ex) {
        return response(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
    }

    @ExceptionHandler(MigrationException.class)
    public ResponseEntity<ProblemDetail> migration(MigrationException ex) {
        HttpStatus status = ex.getCode() == MigrationException.Code.VERSION_TOO_NEW
                ? HttpStatus.UNPROCESSABLE_ENTITY : HttpStatus.BAD_REQUEST;
        var answer = response(status, ex.getMessage());
        answer.getBody().setProperty("code", ex.getCode().name());
        return answer;
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<ProblemDetail> io(IOException ex) {
        return response(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Ошибка чтения/записи файла" : ex.getMessage());
    }

    private ResponseEntity<ProblemDetail> response(HttpStatus status, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail == null ? "Ошибка" : detail);
        problem.setType(URI.create("about:blank"));
        problem.setTitle(status.getReasonPhrase());
        return ResponseEntity.status(status).body(problem);
    }
}
