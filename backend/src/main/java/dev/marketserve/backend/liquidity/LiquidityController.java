package dev.marketserve.backend.liquidity;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LiquidityController {

    private final LiquidityService service;

    LiquidityController(LiquidityService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/liquidity/summary")
    List<LiquiditySummary> summaries(@RequestParam
                                     @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.summaries(date);
    }
}
