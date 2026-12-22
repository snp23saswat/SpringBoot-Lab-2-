package edu.sst.homerepairservicehub.service;

import edu.sst.homerepairservicehub.dto.BookingResponse;
import edu.sst.homerepairservicehub.entity.Booking;
import edu.sst.homerepairservicehub.entity.BookingStatus;
import edu.sst.homerepairservicehub.entity.NotificationType;
import edu.sst.homerepairservicehub.entity.Role;
import edu.sst.homerepairservicehub.exception.ConflictException;
import edu.sst.homerepairservicehub.exception.ForbiddenException;
import edu.sst.homerepairservicehub.exception.NotFoundException;
import edu.sst.homerepairservicehub.repository.BookingRepository;
import edu.sst.homerepairservicehub.security.AuthenticatedUser;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final NotificationService notificationService;

    public BookingService(BookingRepository bookingRepository, NotificationService notificationService) {
        this.bookingRepository = bookingRepository;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> findMyBookings(AuthenticatedUser currentUser) {
        List<Booking> bookings = currentUser.getRole() == Role.CUSTOMER
                ? bookingRepository.findByCustomerIdOrderByCreatedAtDesc(currentUser.getId())
                : bookingRepository.findByProviderIdOrderByCreatedAtDesc(currentUser.getId());
        return bookings.stream().map(BookingService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public BookingResponse findById(Long bookingId, Long currentUserId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + bookingId));

        boolean isParticipant = booking.getCustomer().getId().equals(currentUserId)
                || booking.getProvider().getId().equals(currentUserId);
        if (!isParticipant) {
            throw new ForbiddenException("You do not have access to this booking");
        }
        return toResponse(booking);
    }

    @Transactional
    public BookingResponse startBooking(Long bookingId, Long providerId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + bookingId));

        if (!booking.getProvider().getId().equals(providerId)) {
            throw new ForbiddenException("Only the booked provider can start this job");
        }
        if (booking.getStatus() != BookingStatus.SCHEDULED) {
            throw new ConflictException("Only scheduled bookings can be started");
        }

        booking.setStatus(BookingStatus.IN_PROGRESS);
        booking.setStartedAt(Instant.now());
        Booking saved = bookingRepository.save(booking);

        notificationService.notify(
                booking.getCustomer(),
                NotificationType.BOOKING_STARTED,
                "Work has started on your booking #" + saved.getId() + " (" + booking.getRepairRequest().getTitle() + ").",
                saved.getId()
        );

        return toResponse(saved);
    }

    @Transactional
    public BookingResponse completeBooking(Long bookingId, Long providerId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + bookingId));

        if (!booking.getProvider().getId().equals(providerId)) {
            throw new ForbiddenException("Only the booked provider can complete this job");
        }
        if (booking.getStatus() != BookingStatus.IN_PROGRESS) {
            throw new ConflictException("Only in-progress bookings can be completed");
        }

        booking.setStatus(BookingStatus.COMPLETED);
        booking.setCompletedAt(Instant.now());
        Booking saved = bookingRepository.save(booking);

        notificationService.notify(
                booking.getCustomer(),
                NotificationType.BOOKING_COMPLETED,
                "Your booking #" + saved.getId() + " (" + booking.getRepairRequest().getTitle() + ") has been completed.",
                saved.getId()
        );

        return toResponse(saved);
    }

    public static BookingResponse toResponse(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getRepairRequest().getId(),
                booking.getRepairRequest().getTitle(),
                booking.getQuote().getId(),
                booking.getCustomer().getId(),
                booking.getCustomer().getName(),
                booking.getProvider().getId(),
                booking.getProvider().getName(),
                booking.getRepairRequest().getExactAddress(),
                booking.getAgreedPrice(),
                booking.getAgreedDate(),
                booking.getStatus(),
                booking.getCreatedAt(),
                booking.getUpdatedAt(),
                booking.getStartedAt(),
                booking.getCompletedAt()
        );
    }
}
