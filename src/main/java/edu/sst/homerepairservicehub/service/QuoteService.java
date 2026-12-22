package edu.sst.homerepairservicehub.service;

import edu.sst.homerepairservicehub.dto.BookingResponse;
import edu.sst.homerepairservicehub.dto.QuoteCreateRequest;
import edu.sst.homerepairservicehub.dto.QuoteResponse;
import edu.sst.homerepairservicehub.entity.Booking;
import edu.sst.homerepairservicehub.entity.BookingStatus;
import edu.sst.homerepairservicehub.entity.NotificationType;
import edu.sst.homerepairservicehub.entity.Quote;
import edu.sst.homerepairservicehub.entity.QuoteStatus;
import edu.sst.homerepairservicehub.entity.RepairRequest;
import edu.sst.homerepairservicehub.entity.RequestStatus;
import edu.sst.homerepairservicehub.entity.User;
import edu.sst.homerepairservicehub.exception.ConflictException;
import edu.sst.homerepairservicehub.exception.ForbiddenException;
import edu.sst.homerepairservicehub.exception.NotFoundException;
import edu.sst.homerepairservicehub.repository.BookingRepository;
import edu.sst.homerepairservicehub.repository.QuoteRepository;
import edu.sst.homerepairservicehub.repository.RepairRequestRepository;
import edu.sst.homerepairservicehub.repository.UserRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuoteService {

    private final QuoteRepository quoteRepository;
    private final RepairRequestRepository repairRequestRepository;
    private final UserRepository userRepository;
    private final BookingRepository bookingRepository;
    private final NotificationService notificationService;

    public QuoteService(
            QuoteRepository quoteRepository,
            RepairRequestRepository repairRequestRepository,
            UserRepository userRepository,
            BookingRepository bookingRepository,
            NotificationService notificationService
    ) {
        this.quoteRepository = quoteRepository;
        this.repairRequestRepository = repairRequestRepository;
        this.userRepository = userRepository;
        this.bookingRepository = bookingRepository;
        this.notificationService = notificationService;
    }

    @Transactional
    public QuoteResponse submitQuote(Long requestId, QuoteCreateRequest dto, Long providerId) {
        RepairRequest request = repairRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new NotFoundException("Repair request not found: " + requestId));

        if (request.getStatus() != RequestStatus.OPEN) {
            throw new ConflictException("Cannot submit a quote for a closed repair request");
        }
        if (quoteRepository.existsByRepairRequestIdAndProviderIdAndStatus(requestId, providerId, QuoteStatus.PENDING)) {
            throw new ConflictException("You already have an active quote on this repair request");
        }

        User provider = userRepository.findById(providerId)
                .orElseThrow(() -> new NotFoundException("Provider not found: " + providerId));

        Quote quote = new Quote();
        quote.setRepairRequest(request);
        quote.setProvider(provider);
        quote.setPrice(dto.price());
        quote.setProposedDate(dto.proposedDate());
        quote.setNotes(dto.notes() != null && !dto.notes().isBlank() ? dto.notes().trim() : null);
        quote.setStatus(QuoteStatus.PENDING);

        return toResponse(quoteRepository.save(quote));
    }

    @Transactional(readOnly = true)
    public List<QuoteResponse> findQuotesForRequest(Long requestId, Long customerId) {
        RepairRequest request = repairRequestRepository.findById(requestId)
                .orElseThrow(() -> new NotFoundException("Repair request not found: " + requestId));

        if (!request.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("You can only view quotes for your own repair requests");
        }

        return quoteRepository.findByRepairRequestIdOrderByCreatedAtDesc(requestId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<QuoteResponse> findMyQuotes(Long providerId) {
        return quoteRepository.findByProviderIdOrderByCreatedAtDesc(providerId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public QuoteResponse withdrawQuote(Long quoteId, Long providerId) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new NotFoundException("Quote not found: " + quoteId));

        if (!quote.getProvider().getId().equals(providerId)) {
            throw new ForbiddenException("You can only withdraw your own quotes");
        }
        if (quote.getStatus() != QuoteStatus.PENDING) {
            throw new ConflictException("Only pending quotes can be withdrawn");
        }

        quote.setStatus(QuoteStatus.WITHDRAWN);
        return toResponse(quoteRepository.save(quote));
    }

    @Transactional
    public BookingResponse acceptQuote(Long quoteId, Long customerId) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new NotFoundException("Quote not found: " + quoteId));

        RepairRequest request = repairRequestRepository.findByIdForUpdate(quote.getRepairRequest().getId())
                .orElseThrow(() -> new NotFoundException("Repair request not found"));

        if (!request.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("You can only accept quotes on your own repair requests");
        }
        if (request.getStatus() != RequestStatus.OPEN) {
            throw new ConflictException("Repair request is no longer open for booking");
        }
        if (quote.getStatus() != QuoteStatus.PENDING) {
            throw new ConflictException("Only pending quotes can be accepted");
        }

        request.setStatus(RequestStatus.BOOKED);
        repairRequestRepository.save(request);

        quote.setStatus(QuoteStatus.ACCEPTED);
        quoteRepository.save(quote);

        List<Quote> competingQuotes = quoteRepository.findByRepairRequestIdAndStatus(request.getId(), QuoteStatus.PENDING);
        for (Quote competing : competingQuotes) {
            if (!competing.getId().equals(quote.getId())) {
                competing.setStatus(QuoteStatus.REJECTED);
            }
        }
        quoteRepository.saveAll(competingQuotes);

        Booking booking = new Booking();
        booking.setRepairRequest(request);
        booking.setQuote(quote);
        booking.setCustomer(request.getCustomer());
        booking.setProvider(quote.getProvider());
        booking.setAgreedPrice(quote.getPrice());
        booking.setAgreedDate(quote.getProposedDate());
        booking.setStatus(BookingStatus.SCHEDULED);
        Booking savedBooking = bookingRepository.save(booking);

        notificationService.notify(
                quote.getProvider(),
                NotificationType.QUOTE_ACCEPTED,
                "Your quote for '" + request.getTitle() + "' was accepted. Booking #" + savedBooking.getId() + " is scheduled.",
                savedBooking.getId()
        );

        return BookingService.toResponse(savedBooking);
    }

    private QuoteResponse toResponse(Quote quote) {
        return new QuoteResponse(
                quote.getId(),
                quote.getRepairRequest().getId(),
                quote.getProvider().getId(),
                quote.getProvider().getName(),
                quote.getPrice(),
                quote.getProposedDate(),
                quote.getNotes(),
                quote.getStatus(),
                quote.getCreatedAt(),
                quote.getUpdatedAt()
        );
    }
}
