package dev.marketserve.backend.trade;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class LiveTradeController {

    private final LiveTradeStore store;

    LiveTradeController(LiveTradeStore store) {
        this.store = store;
    }

    @GetMapping("/api/v1/live/trades")
    List<Trade> recent(@RequestParam(required = false) String symbol,
                       @RequestParam(defaultValue = "10") int limit) {
        if (limit < 1 || limit > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Limit must be between 1 and 1000");
        }
        return store.recent(symbol, limit);
    }
}
