package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class TableLookupApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void getsATable() throws Exception {
        mockMvc.perform(get("/api/tables/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.label").value("T2"))
                .andExpect(jsonPath("$.seats").value(4))
                .andExpect(jsonPath("$.area").value("Main floor"));
    }

    @Test
    void anUnknownTableIsNotFound() throws Exception {
        mockMvc.perform(get("/api/tables/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Table 99 not found"));
    }
}
