package com.nosm.elearning.ariadne;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "ariadne.store=inmemory")
@AutoConfigureMockMvc
class HealthContractTest {

    @Autowired
    MockMvc mvc;

    @Test
    void health_answers_on_the_mapping_without_the_context_prefix() throws Exception {
        mvc.perform(get("/api/node/health"))
           .andExpect(status().isOk())
           .andExpect(content().string("Ariadne backend is running"));
    }

    @Test
    void health_allows_a_cross_origin_caller() throws Exception {
        mvc.perform(get("/api/node/health").header("Origin", "http://opensim.example:9000"))
           .andExpect(status().isOk())
           .andExpect(header().string("Access-Control-Allow-Origin", "*"));
    }
}
