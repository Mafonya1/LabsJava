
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

        mvc.perform(post("/api/batches").contentType(MediaType.APPLICATION_JSON).content(archived))
                .andExpect(status().isBadRequest());
        service.addAll(java.util.List.of(objectMapper.readValue(archived, Batch.class)));
        mvc.perform(put("/api/batches/321")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(archived))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    private static final String SAMPLE = """
            {"type":"imported","article":17,"name":"Чай","quantity":4,"cell":2,
             "arrivalDate":"01.02.2026","country":"Китай","customsCode":"0902"}
            """;

    private void createSample() throws Exception {
        mvc.perform(post("/api/batches").contentType(MediaType.APPLICATION_JSON).content(SAMPLE))
                .andExpect(status().isCreated());
    }

    @Test void duplicateIsConflict() throws Exception {
        createSample();
        mvc.perform(post("/api/batches").contentType(MediaType.APPLICATION_JSON).content(SAMPLE))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test void filtersAreCombined() throws Exception {
        createSample();
        mvc.perform(get("/api/batches").param("name","ча").param("country","Китай"))
                .andExpect(jsonPath("$[0].article").value(17));
        mvc.perform(get("/api/batches").param("country","Индия"))
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test void impossibleDate() throws Exception {
        mvc.perform(post("/api/batches").contentType(MediaType.APPLICATION_JSON)
                .content(SAMPLE.replace("01.02","31.02")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
    }

    @Test void badBody() throws Exception {
        mvc.perform(post("/api/batches").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
    }

    @Test void updateEditable() throws Exception {
        createSample();
        mvc.perform(put("/api/batches/17").contentType(MediaType.APPLICATION_JSON)
                .content(SAMPLE.replace("Чай","Кофе")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Кофе"))
                .andExpect(jsonPath("$.changeDate").isNotEmpty());
    }

    @Test void mismatchedArticle() throws Exception {
        mvc.perform(put("/api/batches/18").contentType(MediaType.APPLICATION_JSON).content(SAMPLE))
                .andExpect(status().isBadRequest());
    }

    @Test void missingDelete() throws Exception {
        mvc.perform(delete("/api/batches/18")).andExpect(status().isNotFound());
    }

    @Test void futureVersionPreservesStore() throws Exception {
        createSample();
        var file = new org.springframework.mock.web.MockMultipartFile("file","new.json","application/json",
                """
                {"schema_version":99,"items":[]}
                """.getBytes());
        mvc.perform(multipart("/api/import").file(file)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VERSION_TOO_NEW"));
        mvc.perform(get("/api/batches/17")).andExpect(status().isOk());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"json","bin"})
    void roundTrip(String format) throws Exception {
        createSample();
        byte[] bytes = mvc.perform(post("/api/export").param("format",format))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        service.setStorage(null);
        var file = new org.springframework.mock.web.MockMultipartFile("file","saved."+format,null,bytes);
        mvc.perform(multipart("/api/import").file(file)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].article").value(17))
                .andExpect(jsonPath("$[0].type").value("imported"));
    }

    @Test void collisionAndDeletion() throws Exception {
        createSample();
        mvc.perform(post("/api/batches").contentType(MediaType.APPLICATION_JSON)
                .content(SAMPLE.replace("17","33"))).andExpect(status().isCreated());
        mvc.perform(delete("/api/batches/17")).andExpect(status().isNoContent());
        mvc.perform(get("/api/batches/33")).andExpect(status().isOk());
        mvc.perform(get("/api/store/statistics")).andExpect(jsonPath("$.lastPath[0]").value(1))
                .andExpect(jsonPath("$.lastPath[1]").value(2));
    }

    @Test void concurrentCreateHasOneWinner() throws Exception {
        var sample = objectMapper.readValue(SAMPLE, Batch.class);
        var winners = new java.util.concurrent.atomic.AtomicInteger();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var jobs = java.util.stream.IntStream.range(0,32).mapToObj(i -> pool.submit(() -> {
                try { service.add(sample); winners.incrementAndGet(); }
                catch (BatchService.Conflict expected) { return; }
            })).toList();
            for (var job : jobs) job.get();
        }
        org.junit.jupiter.api.Assertions.assertEquals(1,winners.get());
    }
}
