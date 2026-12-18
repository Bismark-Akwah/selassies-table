package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// A restaurant far from UTC: at 2026-12-20 12:00 UTC it is already 01:00 on 21 December in Auckland (UTC+13).
// "In the past" must follow the restaurant's date, so these answers differ from what a UTC-based check would give.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RestaurantTimeZoneApiTest {

    @TestConfiguration
    static class AucklandClockConfig {
        @Bean
        @Primary
        Clock aucklandClock() {
            return Clock.fixed(FixedClockConfig.NOW, ZoneId.of("Pacific/Auckland"));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Clock clock;

    private ResultActions reserve(String date, String time) throws Exception {
        return mockMvc.perform(post("/api/tables/2/reservations")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"date":"%s","time":"%s","partySize":2,"guestName":"Yaa Boateng","phone":"0209988776"}
                        """.formatted(date, time)));
    }

    @Test
    void theRestaurantIsAlreadyOnTheNextDay() {
        assertThat(LocalDateTime.now(clock)).isEqualTo(LocalDateTime.of(2026, 12, 21, 1, 0));
    }

    @Test
    void aDateThatIsStillTodayInUtcButOverAtTheRestaurantIsRejected() throws Exception {
        reserve("2026-12-20", "19:00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").value("must not be in the past"));
    }

    @Test
    void anEarlierTimeOnTheRestaurantsCurrentDayIsRejected() throws Exception {
        reserve("2026-12-21", "00:30")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.time").value("must be later than the current time"));
    }

    @Test
    void aLaterTimeOnTheRestaurantsCurrentDayIsAccepted() throws Exception {
        reserve("2026-12-21", "02:00").andExpect(status().isCreated());
    }

    @Test
    void availabilityJudgesThePastByTheRestaurantClockToo() throws Exception {
        mockMvc.perform(get("/api/availability")
                        .param("date", "2026-12-20").param("time", "19:00").param("partySize", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.date").value("must not be in the past"));
    }
}
