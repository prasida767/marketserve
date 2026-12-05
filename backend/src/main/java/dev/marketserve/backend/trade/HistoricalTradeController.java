package dev.marketserve.backend.trade;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController 
@RequestMapping ("/api/v1/historical/trades")
public class HistoricalTradeController {
    
    private final HistoricalTradeService service;

    public HistoricalTradeController(
        HistoricalTradeService service
    ){
        this.service = service;
    }

    @GetMapping 
    public List<Trade> getTrades(
        @RequestParam String symbol,

        @RequestParam(required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate date,

        @RequestParam(required = false)
        @DateTimeFormat (iso = DateTimeFormat.ISO.DATE)
        LocalDate from,

        @RequestParam (required = false)
        @DateTimeFormat (iso = DateTimeFormat.ISO.DATE)
        LocalDate to,

        @RequestParam(defaultValue = "10") int limit
    ){
        if (symbol.isBlank()){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Symbol must not be empty"
            );
        }
        if (limit < 1 || limit > 1000){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Limit must be between 1 and 1000"
            );
        }

        // Support the original single-date endpoint
        if(date != null){
            if(from != null || to != null){
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Use either date or from/to, not both"
                );
            }
            from = date;
            to = date;
        }else{
            if(from == null || to == null){
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Both from and to must be provided"
                );
            }
        }

        // Validate date ordering
        if(from.isAfter(to)){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "From date must not be after to date"
            );
        }

        return service.getTrades(symbol, from, to, limit);
    }

    // New paginated API
    @GetMapping("/page")
    public TradePage getTradesPage(
        @RequestParam String symbol,

        @RequestParam(name = "from")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate from,

        @RequestParam(name = "to")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate to,

        @RequestParam(defaultValue = "10") int limit,
        @RequestParam(required = false) String after
    ){

        validateSymbolAndLimit(symbol, limit);
        validateDateRange(from, to);

        try{
            return service.getTradesPage(symbol, from, to, limit, after);
        } catch(IllegalArgumentException e){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                e.getMessage(),
                e
            );
        }
    }

    private void validateSymbolAndLimit(String symbol, int limit){
        if(symbol.isBlank()){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Symbol must not be empty"
            );
        }
        if(limit < 1 || limit > 1000){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Limit must be between 1 and 1000"
            ); 
        }
    }

    private void validateDateRange(LocalDate from, LocalDate to){
        if(from.isAfter(to)){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "From date must not be after to date"
            );
        }
    }
    
}
