package dev.marketserve.backend.trade;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest 
@AutoConfigureMockMvc 
public class TradeControllerTest {
    
    @Autowired 
    private MockMvc mockMvc;

    @Test
    void shouldReturnAllTrades() throws Exception{

        mockMvc.perform(get("/api/v1/trades"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$", hasSize(3)));
    }

    @Test 
    void shouldReturnOnlyAppleTrades() throws Exception{

        mockMvc.perform(get("/api/v1/trades")
                .param("symbol", "AAPL")
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].symbol").value("AAPL"))
            .andExpect(jsonPath("$[1].symbol").value("AAPL"));
    }

    @Test 
    void shouldReturnEmptyArrayForUnknownSymbol() throws Exception {

        mockMvc.perform(
            get("/api/v1/trades").param("symbol", "GOOG")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }
}
