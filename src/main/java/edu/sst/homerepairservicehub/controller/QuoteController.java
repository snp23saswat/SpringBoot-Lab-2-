package edu.sst.homerepairservicehub.controller;

import edu.sst.homerepairservicehub.dto.BookingResponse;
import edu.sst.homerepairservicehub.dto.QuoteCreateRequest;
import edu.sst.homerepairservicehub.dto.QuoteResponse;
import edu.sst.homerepairservicehub.security.AuthenticatedUser;
import edu.sst.homerepairservicehub.service.QuoteService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api")
public class QuoteController {

    private final QuoteService quoteService;

    public QuoteController(QuoteService quoteService) {
        this.quoteService = quoteService;
    }

    @PostMapping("/requests/{requestId}/quotes")
    @PreAuthorize("hasRole('PROVIDER')")
    public ResponseEntity<QuoteResponse> submitQuote(
            @PathVariable Long requestId,
            @Valid @RequestBody QuoteCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        QuoteResponse created = quoteService.submitQuote(requestId, request, currentUser.getId());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/quotes/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/requests/{requestId}/quotes")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<QuoteResponse>> findQuotesForRequest(
            @PathVariable Long requestId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(quoteService.findQuotesForRequest(requestId, currentUser.getId()));
    }

    @GetMapping("/quotes/mine")
    @PreAuthorize("hasRole('PROVIDER')")
    public ResponseEntity<List<QuoteResponse>> findMyQuotes(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(quoteService.findMyQuotes(currentUser.getId()));
    }

    @PostMapping("/quotes/{quoteId}/withdraw")
    @PreAuthorize("hasRole('PROVIDER')")
    public ResponseEntity<QuoteResponse> withdrawQuote(
            @PathVariable Long quoteId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(quoteService.withdrawQuote(quoteId, currentUser.getId()));
    }

    @PostMapping("/quotes/{quoteId}/accept")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<BookingResponse> acceptQuote(
            @PathVariable Long quoteId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        BookingResponse booking = quoteService.acceptQuote(quoteId, currentUser.getId());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/bookings/{id}")
                .buildAndExpand(booking.id())
                .toUri();
        return ResponseEntity.created(location).body(booking);
    }
}
