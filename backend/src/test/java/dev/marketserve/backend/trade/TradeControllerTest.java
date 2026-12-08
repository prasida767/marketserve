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
    @Test
    void shouldRejectInvalidHistoricalParameters() throws Exception {
        String endpoint = "/api/v1/historical/trades";
        mockMvc.perform(get(endpoint).param("symbol", "AAPL").param("date", "2026-02-30"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(endpoint).param("symbol", "AAPL").param("date", "2026-01-05")
                        .param("limit", "1001"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(endpoint).param("symbol", "AAPL/MSFT").param("date", "2026-01-05"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(endpoint + "/page").param("symbol", "AAPL")
                        .param("from", "2026-01-05").param("to", "2026-01-06").param("after", "!!!"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReturnFundingShortfallForGbpOnly() throws Exception {
        mockMvc.perform(get("/api/v1/liquidity/summary").param("date", "2026-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].currency").value("GBP"))
                .andExpect(jsonPath("$[0].fundingShortfall").value(1_000_000))
                .andExpect(jsonPath("$[1].currency").value("USD"))
                .andExpect(jsonPath("$[1].projectedClosingCash").value(125.45));
    }
}
