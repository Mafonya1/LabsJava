
package com.warehouse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.api.ServerApp;
import com.warehouse.model.Batch;
import com.warehouse.service.BatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = ServerApp.class)
@AutoConfigureMockMvc
class BatchApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    BatchService service;

    @Autowired
    ObjectMapper objectMapper;

    @BeforeEach
    void clearStore() {
        service.setStorage(null);
    }

    @Test
    void createGetAndDeleteEditableBatch() throws Exception {
        String json = "{\"type\":\"imported\",\"article\":123,\"name\":\"Чай\",\"quantity\":10,\"cell\":2,\"arrivalDate\":\"13.12.2026\",\"changeDate\":\"Не изменялась\",\"note\":\"Без заметки\",\"country\":\"Китай\",\"customsCode\":\"0902\"}";

        mvc.perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/batches/123"));

        mvc.perform(get("/api/batches/123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.article").value(123));

        mvc.perform(delete("/api/batches/123"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/batches/123"))
                .andExpect(status().isNotFound());
    }

    @Test
    void archivedBatchCannotBeUpdated() throws Exception {
        String archived = "{\"type\":\"archived\",\"article\":321,\"name\":\"Архив\",\"quantity\":5,\"cell\":3,\"arrivalDate\":\"13.12.2026\",\"changeDate\":\"Не изменялась\",\"note\":\"Без заметки\"}";

        // Десериализуем архивную партию через настроенный Jackson
        Batch archivedBatch = objectMapper.readValue(archived, Batch.class);

        // Помещаем её напрямую в хранилище, минуя BatchService.add()
        service.getTable().put(archivedBatch.getArticle(), archivedBatch);

        // Проверяем, что архивную партию нельзя изменить через REST API
        mvc.perform(put("/api/batches/321")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(archived))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }
}
